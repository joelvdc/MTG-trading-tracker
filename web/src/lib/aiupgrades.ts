// Upgrades from my cards: the cards the owner already owns that could go into a Commander deck, ranked, and the AI's
// swaps among them. Server only. Everything that goes to the network or a store (Scryfall's card details, the
// recommendation services, the automatic categories, the card facts and the legality) comes in through [UpgradeDeps],
// so the routes wire the website's own functions and the tests fake them.
import { categoriesByName } from "./autocategories";
import { addDetails, loadDetails, type CardInfo, type DetailsFile } from "./carddetails";
import { cardFactsByName, type CardFact } from "./cardfacts";
import { GC_FAST_MANA_TAG } from "./localratings";
import { activeDecksOf, frontName } from "./collview";
import { deckView, syncDecks } from "./decks";
import { bracketName, deckBracket, isBasicName, sections } from "./deckshared";
import { parseCardTags, ROLES, tagsOf, type Role, type RoleCount } from "./deckroles";
import { ruleKey, type LegalRule } from "./legality";
import { rulesFor, type RuleCard } from "./legalstore";
import { inclusionPct, type RecResult, type RecSource } from "./recshared";
import { recommendations } from "./recommend";
import { binders as bindersOf, collection, prefs, type CardRef, type SyncFile } from "./syncfile";
import { EditError } from "./wishlist";

// ---- The chat request ----------------------------------------------------------------------------------------------

/** One message of a chat request (lib/aiprimer.ts's chatRequest). */
export interface AiMessage {
  role: "system" | "user" | "assistant";
  content: string;
}

/** What one AI answer gives back: the text and the numbers the page shows beside it. */
export interface AiAnswer {
  text: string;
  /** Seconds from the request to the whole answer being read, to one decimal. */
  seconds: number;
  /** The answer's completion tokens; null when the service sent no usage. */
  outputTokens: number | null;
  /** The tokens spent thinking, when the model reports them; null otherwise. */
  reasoningTokens: number | null;
  /** Why the answer ended ("stop", "length"…); null (or absent) when the service didn't say. */
  finishReason?: string | null;
}

/** One chat request: the messages and how much room the answer gets. */
export type AiChat = (messages: AiMessage[], options: { maxTokens: number; temperature: number }) => Promise<AiAnswer>;

// ---- The request ---------------------------------------------------------------------------------------------------

/** The swaps the dialog offers. */
export type SwapCount = 5 | 10 | 15;

/** The value of [UpgradeOptions.binders] that means the cards in no binder. */
export const UNSORTED_BINDER = "unsorted";
/** How the binder of the cards in no binder is shown. */
export const UNSORTED_NAME = "Unsorted";
/** The most characters the wishes may have. */
export const MAX_WISHES = 500;
/** The most candidates the prompt lists, best first. */
export const MAX_CANDIDATES = 250;
/** How long the answer may be: a thinking model's reasoning counts against max_tokens too. */
const MAX_ANSWER_TOKENS = 8000;
/** How long the legality lookup may take: the AI's answer needs the rest of the function's two minutes. */
const LEGALITY_MS = 8_000;
/** What the page says when the answer isn't JSON it can read. */
const UNREADABLE = "The AI's answer couldn't be read; try again.";

/** The options one Upgrades request is asked with, checked. */
export interface UpgradeOptions {
  /** The deck asked about; null when the body didn't name one (a route then uses its own deck id). */
  deckId: number | null;
  /** The binder uids to look in, plus "unsorted" for the cards in no binder; null for every binder. */
  binders: string[] | null;
  /** Leave out the copies other decks play. */
  skipOtherDecks: boolean;
  /** How many swaps the AI suggests. */
  swaps: SwapCount;
  /** Keep the deck's bracket: no Game Changers past what it allows, no two-card infinite combos or extra turns. */
  keepBracket: boolean;
  /** What the owner wants from the swaps, in their own words (at most 500 characters). */
  wishes: string;
}

/** A whole number, or null. */
function wholeOrNull(value: unknown): number | null {
  return typeof value === "number" && Number.isSafeInteger(value) ? value : null;
}

/**
 * The options of one Upgrades request, checked: the binders by uid ("unsorted" for the cards in no binder, null for
 * every binder), whether to skip the cards other decks play, 5, 10 or 15 swaps (10 otherwise), whether to keep the
 * bracket, and the wishes (at most 500 characters). A value that can't be read falls back to its default, never an
 * error: the dialog only sends what it offers.
 */
export function cleanUpgradesRequest(body: unknown): UpgradeOptions {
  const b = (body ?? {}) as Record<string, unknown>;
  const binders = Array.isArray(b.binders)
    ? [...new Set(b.binders.filter((x): x is string => typeof x === "string").map((x) => x.trim()).filter((x) => x !== ""))]
    : null;
  const wanted = typeof b.swaps === "number" ? b.swaps : Number(b.swaps);
  const wishes = typeof b.wishes === "string" ? b.wishes.trim().slice(0, MAX_WISHES) : "";
  return {
    deckId: wholeOrNull(b.deckId),
    binders,
    skipOtherDecks: b.skipOtherDecks !== false,
    swaps: wanted === 5 ? 5 : wanted === 15 ? 15 : 10,
    keepBracket: b.keepBracket !== false,
    wishes,
  };
}

// ---- Free copies ---------------------------------------------------------------------------------------------------

/** One collection stack that holds free copies: the card to add, how many, the binder's name and its finish. */
export interface FreeStack {
  card: CardRef;
  quantity: number;
  /** The binder's name, "Unsorted" for the cards in no binder. */
  binder: string;
  foil: boolean;
}

/** What the collection has free of one card name. */
export interface FreeCopies {
  /** Copies in the chosen binders, minus the copies other decks play when those are skipped. */
  free: number;
  /** The stacks the copies are in, the biggest first (one of them is the card to add). */
  stacks: FreeStack[];
  /** The binder holding most free copies ("Unsorted" for none). */
  binder: string | null;
}

/**
 * The copies of each card name (lower case full name) that are free to use: the collection's stacks in [binders] (uid
 * list, "unsorted" for the cards in no binder, null for every binder) added up, minus, when [skipOtherDecks], what
 * every other active deck plays of it (their main deck only; retired decks and maybeboards don't count, and [deckId]
 * itself is left out). Names with nothing free are left out of the map.
 */
export function freeCopies(file: SyncFile, deckId: number, binders: string[] | null, skipOtherDecks: boolean): Map<string, FreeCopies> {
  const names = new Map(bindersOf(file).flatMap((b) => (b.uid ? ([[b.uid, b.name]] as [string, string][]) : [])));
  const chosen = binders === null ? null : new Set(binders.map((b) => b.trim().toLowerCase()));
  const used = new Map<string, number>();
  if (skipOtherDecks) {
    for (const d of activeDecksOf(file)) {
      if (d.id === deckId) continue;
      for (const [name, copies] of Object.entries(d.cards)) used.set(name, (used.get(name) ?? 0) + copies);
    }
  }
  const out = new Map<string, FreeCopies>();
  for (const s of collection(file)) {
    const card = s.item?.card;
    if (!card?.name) continue;
    const uid = s.binder && names.has(s.binder) ? s.binder : null;
    if (chosen && !chosen.has((uid ?? UNSORTED_BINDER).toLowerCase())) continue;
    const key = card.name.toLowerCase();
    const held = out.get(key) ?? { free: 0, stacks: [], binder: null };
    held.stacks.push({ card, quantity: s.item.quantity, binder: uid ? names.get(uid)! : UNSORTED_NAME, foil: s.item.foil });
    out.set(key, held);
  }
  for (const [key, held] of out) {
    const copies = held.stacks.reduce((n, s) => n + s.quantity, 0);
    held.free = Math.max(0, copies - (used.get(frontName(key)) ?? 0));
    const per = new Map<string, number>();
    for (const s of held.stacks) per.set(s.binder, (per.get(s.binder) ?? 0) + s.quantity);
    held.binder = [...per.entries()].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]))[0]?.[0] ?? null;
    held.stacks.sort((a, b) => b.quantity - a.quantity || a.binder.localeCompare(b.binder));
    if (held.free <= 0) out.delete(key);
  }
  return out;
}

// ---- The deck ------------------------------------------------------------------------------------------------------

/** One line of the deck's main deck, as the swaps see it. */
export interface UpgradeCard {
  name: string;
  scryfallId: string;
  quantity: number;
  commander: boolean;
  /** Archidekt's types, until Scryfall's type line is known (it groups the deck by category here anyway). */
  types: string;
  category: string;
  /** The role names the deck page's roles line counts (Ramp, Draw, Removal…). */
  roles: string[];
  /** On Wizards' Game Changers list. */
  gameChanger: boolean;
}

/** A deck as the swaps see it: no prices, nothing about the collection. */
export interface UpgradeDeck {
  id: number;
  name: string;
  commanders: string[];
  /** The commander's colours, in WUBRG order. */
  colorIdentity: string;
  /** The website's bracket estimate, or null when the deck has none. */
  bracket: number | null;
  /** "Lands 37 · Ramp 11 · Draw 9". */
  roles: string;
  /** The main deck by category, the commander section first. */
  sections: { title: string; cards: UpgradeCard[] }[];
}

/** "Bracket 3 (Clash)", "Bracket not known" for a deck without an estimate. */
export function bracketText(b: number | null): string {
  return b == null ? "not known" : `Bracket ${b}${bracketName(b) ? ` (${bracketName(b)})` : ""}`;
}

/** The roles line under a deck's header: "Lands 37+2 · Ramp 11 · Draw 9". */
function roleLine(roles: RoleCount[]): string {
  return roles.map((r) => `${r.role} ${r.count}${r.role === "Lands" && r.extra > 0 ? `+${r.extra}` : ""}`).join(" · ");
}

/**
 * A deck as the swaps see it: its name, commanders, colours, bracket, its roles line and its main deck by category with
 * each card's roles. [auto] is the automatic categories by card name (categoriesByName) for the deck's cards; without
 * it the roles come from the deck's own categories and the cards' tags alone.
 */
export function upgradeDeck(file: SyncFile, deckId: number, auto: Record<string, string[]> = {}): UpgradeDeck | null {
  const view = deckView(file, deckId, null, null, null, { cardTags: parseCardTags(prefs(file).cardTags), auto });
  const sd = syncDecks(file).find((d) => d.deck.archidektId === deckId);
  if (!view || !sd) return null;
  const main = view.rows.filter((r) => !r.maybeboard);
  return {
    id: deckId,
    name: view.deck.name,
    commanders: main.filter((r) => r.commander).map((r) => r.name),
    colorIdentity: view.deck.colorIdentity ?? "",
    bracket: deckBracket(sd.deck),
    roles: roleLine(view.roles),
    sections: sections(main, "CATEGORY").map((s) => ({
      title: s.title,
      cards: s.rows.map((r) => ({
        name: r.name,
        scryfallId: r.card.scryfallId,
        quantity: r.quantity,
        commander: r.commander,
        types: r.types,
        category: r.category,
        roles: [...r.roleTags],
        gameChanger: r.gameChanger,
      })),
    })),
  };
}

// ---- The candidates ------------------------------------------------------------------------------------------------

/** One card the owner owns and could add to the deck. */
export interface UpgradeCandidate {
  name: string;
  /** The stack's card to add: a non-foil printing when one is free. */
  card: CardRef;
  /** The binder holding most free copies ("Unsorted" for none). */
  binder: string;
  /** Copies free to add. */
  free: number;
  /** The role names the deck page's roles line counts (Ramp, Draw, Removal…). */
  roles: string[];
  /** Scryfall's type line; "" when the website doesn't know the card yet. */
  typeLine: string;
  manaValue: number;
  /** EDHREC: in how many percent of the commander's decks it plays; null when EDHREC didn't list it. */
  edhrec: number | null;
  /** EDHREC: how much more often it's played with this commander than elsewhere (−1…1), or null. */
  synergy: number | null;
  /** recommander.cards' score (0.7 and up), or null. */
  score: number | null;
  /** EDHREC rank (1 = most played); null when not known. */
  rank: number | null;
  /** On Wizards' Game Changers list. */
  gameChanger: boolean;
}

/** The card fact tags that make a role, under the roles' names (deckroles.ts ROLE_OF). */
const FACT_ROLE: Record<string, Role> = {
  ramp: "Ramp",
  "mana-rock": "Ramp",
  "mana-dork": "Ramp",
  draw: "Draw",
  removal: "Removal",
  counterspell: "Removal",
  sweeper: "Wipes",
  tutor: "Tutor",
};

/** The roles a card's facts give it, in the roles' order. */
function factRoles(tags: string[]): Role[] {
  const found = new Set(tags.map((t) => FACT_ROLE[t]).filter((r): r is Role => !!r));
  return ROLES.filter((r) => found.has(r));
}

/** A source's recommendations for the deck, or none when it fails (EDHREC and recommander.cards both come and go). */
async function recsOrNone(
  source: RecSource,
  lines: { name: string; commander: boolean }[],
  commanders: string,
  colorIdentity: string,
  deps: UpgradeDeps,
): Promise<RecResult | null> {
  try {
    return await deps.recommendations(source, lines, commanders, colorIdentity);
  } catch {
    return null;
  }
}

/** The cards the services recommend for the deck, by front-face name: EDHREC's inclusion and synergy, and the score. */
interface Recs {
  inclusion: Map<string, { inclusion: number | null; synergy: number | null }>;
  score: Map<string, number>;
}

/** EDHREC's inclusion and synergy and recommander.cards' score, by front-face name, the first card of a name winning. */
async function recsFor(deck: UpgradeDeck, lines: { name: string; commander: boolean }[], deps: UpgradeDeps): Promise<Recs> {
  const out: Recs = { inclusion: new Map(), score: new Map() };
  const [edhrec, recommander] = await Promise.all([
    recsOrNone("edhrec", lines, deck.commanders.join(" & "), deck.colorIdentity, deps),
    recsOrNone("recommander", lines, deck.commanders.join(" & "), deck.colorIdentity, deps),
  ]);
  for (const s of edhrec?.sections ?? [])
    for (const c of s.cards) {
      const k = frontName(c.name);
      if (!out.inclusion.has(k)) out.inclusion.set(k, { inclusion: inclusionPct(c), synergy: c.synergy });
    }
  for (const s of recommander?.sections ?? [])
    for (const c of s.cards) {
      const k = frontName(c.name);
      if (c.score !== null && !out.score.has(k)) out.score.set(k, c.score);
    }
  return out;
}

/** The deck, and the candidates the prompt chooses swaps from. */
interface UpgradeContext {
  deck: UpgradeDeck;
  candidates: UpgradeCandidate[];
}

/** The deck with its roles, and its ranked candidates; null when the deck isn't in the sync file. */
async function upgradeContext(file: SyncFile, deckId: number, options: UpgradeOptions, deps: UpgradeDeps): Promise<UpgradeContext | null> {
  const sd = syncDecks(file).find((d) => d.deck.archidektId === deckId);
  if (!sd) return null;
  const main = sd.cards.filter((c) => !c.maybeboard);
  const inDeck = new Set(main.map((c) => frontName(c.card.name)));
  const free = freeCopies(file, deckId, options.binders, options.skipOtherDecks);
  // The cheap filters first: basic lands and cards already in the deck are out before anything is looked up. Each card
  // is judged by the one printing it would be added as: a non-foil one when it's free, the biggest stack otherwise.
  const open = [...free.entries()]
    .filter(([name, f]) => f.free > 0 && f.stacks.length > 0 && !isBasicName(name) && !inDeck.has(frontName(name)))
    .map(([, f]) => ({ stack: f.stacks.find((s) => !s.foil) ?? f.stacks[0], free: f.free, binder: f.binder ?? UNSORTED_NAME }));
  // The details read once, then one Scryfall call for the printings they lack (it looks up at most 75 itself). A card
  // the website still can't detail has no colours to check, and an off-colour card must never be suggested: it goes.
  const cards: Record<string, CardInfo> = { ...(await deps.details()).cards };
  const missing = [...new Set(open.map((o) => o.stack.card.scryfallId))].filter((id) => !cards[id]);
  if (missing.length > 0) Object.assign(cards, await deps.addDetails(missing));
  const detailed = open.flatMap((o) => {
    const info = cards[o.stack.card.scryfallId];
    return info && info.t !== "" ? [{ ...o, info }] : [];
  });
  const allowed = new Set((sd.deck.colorIdentity ?? "").split(""));
  const inColours = detailed.filter((o) => [...o.info.i].every((c) => allowed.has(c)));
  // The legality only for what's left, with room left for the AI's answer (a Vercel function runs 120 s).
  const now = Date.now();
  const rules = await deps.legality(
    inColours.map((o) => ({ name: o.stack.card.name, scryfallId: o.stack.card.scryfallId })),
    true,
    now,
    now + LEGALITY_MS,
  );
  const legal = inColours.filter((o) => {
    const rule = rules.get(ruleKey(o.stack.card.name));
    return !rule || rule.legal === "legal";
  });
  // The automatic categories (for the deck's own cards too, for its roles line) and the card facts, only now.
  const names = legal.map((o) => o.stack.card.name);
  const auto = await deps.categories([...new Set([...main.map((c) => c.card.name), ...names])]);
  const deck = upgradeDeck(file, deckId, auto);
  if (!deck) return null;
  const facts = names.length > 0 ? await deps.facts(names) : new Map<string, CardFact>();
  const lines = main.map((c) => ({ name: c.card.name, commander: c.commander }));
  const recs = await recsFor(deck, lines, deps);
  const bracket = deck.bracket;
  const out: UpgradeCandidate[] = [];
  for (const o of legal) {
    const fact = facts.get(o.stack.card.name);
    const gameChanger = fact?.gameChanger === true || o.info.g === true;
    // Bracket 1 and 2 decks never gain a Game Changer, a bracket 3 deck none from the fast mana category; bracket 3
    // allows three and bracket 4 six, which validateSwaps keeps to.
    if (options.keepBracket && bracket !== null && bracket <= 2 && gameChanger) continue;
    if (options.keepBracket && gameChanger && noFastManaGameChangers(bracket) && fact?.tags.includes(GC_FAST_MANA_TAG)) continue;
    out.push({
      name: o.stack.card.name,
      card: o.stack.card,
      binder: o.binder,
      free: o.free,
      roles: tagsOf(o.stack.card.name, auto[o.stack.card.name] ?? [], null, factRoles(fact?.tags ?? [])),
      typeLine: o.info.t,
      manaValue: o.info.v,
      edhrec: recs.inclusion.get(frontName(o.stack.card.name))?.inclusion ?? null,
      synergy: recs.inclusion.get(frontName(o.stack.card.name))?.synergy ?? null,
      score: recs.score.get(frontName(o.stack.card.name)) ?? null,
      rank: o.info.r,
      gameChanger,
    });
  }
  return { deck, candidates: ranked(out) };
}

/** Highest first for two numbers; null last. */
function mostFirst(a: number | null, b: number | null): number {
  if (a === b) return 0;
  if (a === null) return 1;
  if (b === null) return -1;
  return b - a;
}

/** Lowest first for two numbers; null last. */
function leastFirst(a: number | null, b: number | null): number {
  if (a === b) return 0;
  if (a === null) return 1;
  if (b === null) return -1;
  return a - b;
}

const byName = (a: UpgradeCandidate, b: UpgradeCandidate) => a.name.localeCompare(b.name);

/**
 * The candidates best first, at most MAX_CANDIDATES: the cards EDHREC recommends for this deck by inclusion and
 * synergy, then recommander.cards' picks by score, then the cards that fill a role by EDHREC rank, then the rest by
 * EDHREC rank.
 */
function ranked(candidates: UpgradeCandidate[]): UpgradeCandidate[] {
  const bucket = (c: UpgradeCandidate) => (c.edhrec !== null || c.synergy !== null ? 0 : c.score !== null ? 1 : c.roles.length > 0 ? 2 : 3);
  const order = (a: UpgradeCandidate, b: UpgradeCandidate) => {
    const [x, y] = [bucket(a), bucket(b)];
    if (x !== y) return x - y;
    if (x === 0) return mostFirst(a.edhrec, b.edhrec) || mostFirst(a.synergy, b.synergy) || byName(a, b);
    if (x === 1) return mostFirst(a.score, b.score) || byName(a, b);
    return leastFirst(a.rank, b.rank) || byName(a, b);
  };
  return [...candidates].sort(order).slice(0, MAX_CANDIDATES);
}

/**
 * The free cards that could go into the deck, best first (at most 250): the cards already in it, basic lands, cards
 * outside its colours, cards that aren't legal in Commander and cards whose printing the website can't look up are left
 * out, and with [options.keepBracket] a bracket 1 or 2 deck gets no Game Changers. The type line, the mana value and the
 * EDHREC rank come from Scryfall's details, the roles from the automatic categories and the card facts (both through
 * [deps]). The cheap filters come first, so only what can still be added is looked up.
 */
export async function upgradeCandidates(file: SyncFile, deckId: number, options: UpgradeOptions, deps: UpgradeDeps): Promise<UpgradeCandidate[]> {
  const context = await upgradeContext(file, deckId, options, deps);
  if (!context) throw new EditError("That deck isn't in the sync file (any more).");
  return context.candidates;
}

// ---- The prompt ----------------------------------------------------------------------------------------------------

/** What the AI is told to do, once for every request; the format of the answer is part of it. */
const SYSTEM_PROMPT = [
  "You suggest swaps for a Commander deck, using only the candidate cards its owner already owns.",
  "Each swap cuts one card from the deck and adds one candidate; never cut a commander, and never add a card that isn't a candidate.",
  "Keep the deck's roles balanced: replace a ramp card with ramp, card draw with card draw, removal with removal, unless the owner's wishes say otherwise.",
  "Prefer clear upgrades that fit what the deck is already doing.",
  "Give a reason of at most 20 words for each swap.",
  "Answer only with JSON, in one object and nothing else: {\"swaps\":[{\"cut\":\"<a card of the deck>\",\"add\":\"<a candidate>\",\"reason\":\"<why>\"}]}. Write the card names exactly as the lists write them.",
].join(" ");

/** The bracket rule the prompt adds when the deck's bracket must be kept. */
export const BRACKET_RULE = "Keep the deck's bracket: don't add cards that would create a two-card infinite combo or give extra turns.";

/** One candidate as the prompt lists it: "Name | type line | mana value | roles | EDHREC: 12% of decks". */
function candidateText(c: UpgradeCandidate): string {
  const parts = [c.name];
  if (c.typeLine) parts.push(c.typeLine);
  parts.push(String(c.manaValue));
  if (c.roles.length > 0) parts.push(c.roles.join(", "));
  if (c.edhrec !== null) parts.push(`EDHREC: ${c.edhrec}% of decks`);
  return parts.join(" | ");
}

/** The messages of one Upgrades request: what the AI must do, then the deck, the candidates and the wishes. */
export function buildUpgradesMessages(deck: UpgradeDeck, candidates: UpgradeCandidate[], options: UpgradeOptions): AiMessage[] {
  const system = options.keepBracket ? `${SYSTEM_PROMPT} ${BRACKET_RULE}` : SYSTEM_PROMPT;
  const parts: string[] = [`Deck: ${deck.name}`];
  if (deck.commanders.length > 0) parts.push(`Commanders: ${deck.commanders.join(", ")}`);
  parts.push(`Bracket: ${bracketText(deck.bracket)}`);
  parts.push(`Roles: ${deck.roles}`);
  const list = deck.sections
    .map((s) => `### ${s.title}\n${s.cards.map((c) => `${c.quantity} ${c.name}${c.roles.length > 0 ? ` (${c.roles.join(", ")})` : ""}`).join("\n")}`)
    .join("\n\n");
  parts.push(`The deck:\n${list}`);
  parts.push(`Candidates (what you may add, best first):\n${candidates.map(candidateText).join("\n")}`);
  parts.push(`Wishes: ${options.wishes === "" ? "none" : options.wishes}`);
  parts.push(`Suggest exactly ${options.swaps} swaps.`);
  return [
    { role: "system", content: system },
    { role: "user", content: parts.join("\n\n") },
  ];
}

// ---- The answer ----------------------------------------------------------------------------------------------------

/** One swap as the AI wrote it, before it's checked against the deck. */
export interface ParsedSwap {
  cut: string;
  add: string;
  reason: string;
}

/** The JSON object in an AI answer: from its first brace to its last, however it wrapped the answer. */
function jsonObject(text: string): unknown {
  const from = text.indexOf("{");
  const to = text.lastIndexOf("}");
  if (from < 0 || to <= from) throw new EditError(UNREADABLE);
  try {
    return JSON.parse(text.slice(from, to + 1));
  } catch {
    throw new EditError(UNREADABLE);
  }
}

/**
 * The swaps in an AI answer: the JSON object in the text (however the model wrapped it), its "swaps" list with a cut,
 * an add and a reason each. Anything else is an EditError: the answer couldn't be read.
 */
export function parseSwaps(text: string): ParsedSwap[] {
  const swaps = (jsonObject(text) as { swaps?: unknown }).swaps;
  if (!Array.isArray(swaps)) throw new EditError(UNREADABLE);
  return swaps.flatMap((entry): ParsedSwap[] => {
    const o = entry as Record<string, unknown>;
    const cut = typeof o?.cut === "string" ? o.cut.trim() : "";
    const add = typeof o?.add === "string" ? o.add.trim() : "";
    if (cut === "" || add === "") return [];
    const reason = typeof o.reason === "string" ? o.reason.replace(/\s+/g, " ").trim().slice(0, 200) : "";
    return [{ cut, add, reason }];
  });
}

/** Whether an error is the unreadable answer, and only that one: the other EditErrors say what went wrong themselves. */
function isUnreadable(err: unknown): boolean {
  return err instanceof EditError && err.message === UNREADABLE;
}

/** Two answers' token numbers added up: one the service didn't send counts as nothing, and none at all stays null. */
function addedTokens(first: number | null, second: number | null): number | null {
  return first === null && second === null ? null : (first ?? 0) + (second ?? 0);
}

/** One line in the logs saying why an answer couldn't be read: how it ended, how long it was and how it began. */
function warnUnreadable(label: string, answer: AiAnswer): void {
  console.warn(`${label} unreadable: ${JSON.stringify({ finishReason: answer.finishReason ?? null, length: answer.text.length, start: answer.text.slice(0, 300) })}`);
}

/** What one Upgrades answer gives back: the swaps it holds, and the numbers of every call it took to get them. */
interface ReadSwaps {
  swaps: ParsedSwap[];
  seconds: number;
  outputTokens: number | null;
  reasoningTokens: number | null;
}

/**
 * The swaps in the AI's answer: one chat request, and, when its answer can't be read, one more with the same messages
 * and options, since a model that wrote no JSON the first time often writes it the second. The first answer goes to
 * the logs, and the seconds and tokens add up both calls; a second unreadable answer throws as the first would.
 */
async function askSwaps(chat: AiChat, messages: AiMessage[], options: { maxTokens: number; temperature: number }): Promise<ReadSwaps> {
  const first = await chat(messages, options);
  try {
    return { swaps: parseSwaps(first.text), seconds: first.seconds, outputTokens: first.outputTokens, reasoningTokens: first.reasoningTokens };
  } catch (err) {
    if (!isUnreadable(err)) throw err;
    warnUnreadable("aiupgrades", first);
  }
  const second = await chat(messages, options);
  return {
    swaps: parseSwaps(second.text),
    seconds: Math.round((first.seconds + second.seconds) * 10) / 10,
    outputTokens: addedTokens(first.outputTokens, second.outputTokens),
    reasoningTokens: addedTokens(first.reasoningTokens, second.reasoningTokens),
  };
}

/** A swap the deck can take: the card cut from it and the candidate added, with their roles. */
export interface UpgradeSwap {
  cut: { name: string; scryfallId: string; roles: string[] };
  add: { name: string; card: CardRef; binder: string; free: number; roles: string[] };
  reason: string;
}

/** The lowest bracket whose deck may hold Game Changers. */
export const FIRST_GAME_CHANGER_BRACKET = 3;

/**
 * The Game Changers a deck of [bracket] may hold by the brackets of 14 Dec 2026: none in 1 and 2, three in 3, six in 4;
 * null for no limit (bracket 5, or not known).
 */
export function gameChangerLimit(bracket: number | null): number | null {
  if (bracket === null) return null;
  return bracket < FIRST_GAME_CHANGER_BRACKET ? 0 : bracket === 3 ? 3 : bracket === 4 ? 6 : null;
}

/** Whether a Game Changer from the fast mana category is barred from a deck of [bracket] (bracket 3, 14 Dec 2026). */
export const noFastManaGameChangers = (bracket: number | null) => bracket === 3;

/**
 * The swaps that fit the deck: a cut must be a main-deck card of it (not a commander) and an add one of the candidates,
 * matched by its front-face name, neither used twice, and, with [options.keepBracket], no Game Changer in a bracket 1 or
 * 2 deck, no more than three in a bracket 3 deck and six in a bracket 4 deck. Unfit ones are dropped, and at most [options.swaps] are kept; none
 * left is an EditError.
 */
export function validateSwaps(swaps: ParsedSwap[], deck: UpgradeDeck, candidates: UpgradeCandidate[], options: UpgradeOptions): UpgradeSwap[] {
  const main = deck.sections.flatMap((s) => s.cards);
  const cuts = new Map<string, UpgradeCard>();
  for (const c of main) {
    const k = frontName(c.name);
    if (!cuts.has(k)) cuts.set(k, c);
  }
  const adds = new Map<string, UpgradeCandidate>();
  for (const c of candidates) {
    const k = frontName(c.name);
    if (!adds.has(k)) adds.set(k, c);
  }
  const limit = options.keepBracket ? gameChangerLimit(deck.bracket) : null;
  const noGameChangers = limit === 0;
  let gameChangers = main.reduce((n, c) => n + (c.gameChanger ? Math.max(1, c.quantity) : 0), 0);
  const usedCut = new Set<string>();
  const usedAdd = new Set<string>();
  const out: UpgradeSwap[] = [];
  for (const s of swaps) {
    if (out.length >= options.swaps) break;
    const cutKey = frontName(s.cut);
    const addKey = frontName(s.add);
    const cut = cuts.get(cutKey);
    const add = adds.get(addKey);
    if (!cut || !add || cut.commander || cutKey === addKey) continue;
    if (usedCut.has(cutKey) || usedAdd.has(addKey)) continue;
    if (noGameChangers && add.gameChanger) continue;
    if (limit !== null && add.gameChanger && gameChangers - (cut.gameChanger ? Math.max(1, cut.quantity) : 0) + 1 > limit) continue;
    gameChangers += (add.gameChanger ? 1 : 0) - (cut.gameChanger ? Math.max(1, cut.quantity) : 0);
    usedCut.add(cutKey);
    usedAdd.add(addKey);
    out.push({
      cut: { name: cut.name, scryfallId: cut.scryfallId, roles: [...cut.roles] },
      add: { name: add.name, card: add.card, binder: add.binder, free: add.free, roles: [...add.roles] },
      reason: s.reason,
    });
  }
  if (out.length === 0) throw new EditError("The AI's suggestions didn't fit your cards; try again.");
  return out;
}

/** What one Upgrades request answers: the swaps, and the numbers the page shows beside them. */
export interface UpgradeAnswer {
  swaps: UpgradeSwap[];
  seconds: number;
  outputTokens: number | null;
  reasoningTokens: number | null;
}

/**
 * One Upgrades request from beginning to end: the request checked, the deck and its ranked candidates worked out, the
 * prompt sent as one chat request, and the answer parsed and checked against the deck. The routes add the model and
 * what's left of today's uses themselves.
 */
export async function suggestUpgrades(file: SyncFile, deckId: number, request: unknown, deps: UpgradeDeps): Promise<UpgradeAnswer> {
  const options = cleanUpgradesRequest(request);
  const context = await upgradeContext(file, deckId, options, deps);
  if (!context) throw new EditError("That deck isn't in the sync file (any more).");
  if (context.candidates.length === 0) throw new EditError("You have no free cards that fit this deck.");
  const read = await askSwaps(deps.chat, buildUpgradesMessages(context.deck, context.candidates, options), { maxTokens: MAX_ANSWER_TOKENS, temperature: 0.4 });
  const swaps = validateSwaps(read.swaps, context.deck, context.candidates, options);
  return { swaps, seconds: read.seconds, outputTokens: read.outputTokens, reasoningTokens: read.reasoningTokens };
}

// ---- The website's own functions -----------------------------------------------------------------------------------

/** Everything an Upgrades request goes to outside the module, so the tests fake it and the routes wire the real ones. */
export interface UpgradeDeps {
  chat: AiChat;
  /** The card details the website already has, without looking anything up (lib/carddetails.ts loadDetails). */
  details: () => Promise<DetailsFile>;
  /** Scryfall's details for the printings [details] lacks; at most 75 per call (lib/carddetails.ts addDetails). */
  addDetails: (ids: string[]) => Promise<Record<string, CardInfo>>;
  /** A source's recommendations for the deck (lib/recommend.ts recommendations). */
  recommendations: (source: RecSource, lines: { name: string; commander: boolean }[], commanders: string, colorIdentity: string, now?: number) => Promise<RecResult>;
  /** The automatic categories by card name (lib/autocategories.ts categoriesByName). */
  categories: (names: string[]) => Promise<Record<string, string[]>>;
  /** The card facts by card name (lib/cardfacts.ts cardFactsByName). */
  facts: (names: string[]) => Promise<Map<string, CardFact>>;
  /** The Commander rules of these cards, by front-face name (lib/legalstore.ts rulesFor), looked up until [deadline]. */
  legality: (cards: RuleCard[], lookUp: boolean, now: number, deadline: number) => Promise<Map<string, LegalRule>>;
}

/** Everything but the chat request, which the route wires to the service it picked. */
export type UpgradeDepsWithoutChat = Omit<UpgradeDeps, "chat">;

/** The website's own functions for an Upgrades request; the route adds its chat request. */
export function defaultUpgradeDeps(): UpgradeDepsWithoutChat {
  return {
    details: async () => loadDetails(),
    addDetails,
    recommendations,
    categories: categoriesByName,
    facts: cardFactsByName,
    legality: (cards, lookUp, now, deadline) => rulesFor(cards, lookUp, now, deadline),
  };
}
