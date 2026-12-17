// AI recommendations for a deck: the cards to add, in the AI's own sections, with a reason each. Server only. What goes
// to the network or a store (Scryfall's lookups, the prices, the recommendation services, the automatic categories, the
// card facts and the legality) comes in through [RecsDeps], so the routes wire the website's own functions and the tests
// fake them.
import {
  BRACKET_RULE,
  bracketText,
  gameChangerLimit,
  noFastManaGameChangers,
  MAX_WISHES,
  upgradeDeck,
  type AiAnswer,
  type AiChat,
  type AiMessage,
  type UpgradeDeck,
} from "./aiupgrades";
import { categoriesByName } from "./autocategories";
import { loadCardKingdom } from "./cardkingdom";
import { loadDetails } from "./carddetails";
import { cardFactsByName, type CardFact } from "./cardfacts";
import { GC_FAST_MANA_TAG } from "./localratings";
import { frontName, setupFor } from "./collview";
import { syncDecks } from "./decks";
import { ruleKey, type LegalRule } from "./legality";
import { rulesFor, type RuleCard } from "./legalstore";
import { currency, rate } from "./money";
import { cardmarketPrice, unitPrice } from "./pricing";
import { loadPrices } from "./pricestore";
import { recommendations } from "./recommend";
import { inclusionPct, recListKey, type RecCard, type RecResult, type RecSection, type RecSource } from "./recshared";
import { lookupCollectionFull, type LookedUp } from "./scryfall";
import { prefs, type CardRef, type SyncFile } from "./syncfile";
import { EditError } from "./wishlist";

/** The most names the starting list gives the AI. */
const MAX_SEED = 150;
/** Scryfall's collection lookup takes at most this many names per request. */
const BATCH = 75;
/** How long the answer may be: a thinking model's reasoning counts against max_tokens too. */
const MAX_ANSWER_TOKENS = 8000;
/** What the page says when the answer isn't JSON it can read. */
const UNREADABLE = "The AI's answer couldn't be read; try again.";
/** What the page says when nothing the AI suggested passed the checks. */
const NOTHING_FITS = "The AI's suggestions didn't check out; try again.";

/** The options one AI recommendations request is asked with, checked. */
export interface RecOptions {
  /** The deck asked about; null when the body didn't name one (a route then uses its own deck id). */
  deckId: number | null;
  /** What the owner wants, in their own words (at most 500 characters). */
  wishes: string;
  /** The most one card may cost, in the account's currency; null for no limit. */
  maxPrice: number | null;
  /** Keep the deck's bracket: no Game Changers past what it allows, no two-card infinite combos or extra turns. */
  keepBracket: boolean;
}

/** A whole number, or null. */
function wholeOrNull(value: unknown): number | null {
  return typeof value === "number" && Number.isSafeInteger(value) ? value : null;
}

/**
 * The options of one AI recommendations request, checked: the wishes (at most 500 characters), the most one card may
 * cost in the account's currency (null for no limit, and when it can't be read) and whether to keep the bracket. A
 * value that can't be read falls back to its default, never an error: the dialog only sends what it offers.
 */
export function cleanRecsRequest(body: unknown): RecOptions {
  const b = (body ?? {}) as Record<string, unknown>;
  const price = typeof b.maxPrice === "number" ? b.maxPrice : Number(b.maxPrice);
  return {
    deckId: wholeOrNull(b.deckId),
    wishes: typeof b.wishes === "string" ? b.wishes.trim().slice(0, MAX_WISHES) : "",
    maxPrice: Number.isFinite(price) && price > 0 ? Math.round(price * 100) / 100 : null,
    keepBracket: b.keepBracket !== false,
  };
}

// ---- The starting point --------------------------------------------------------------------------------------------

/** One card of the starting list: a service's suggestion, with what that service says about it. */
export interface RecSeed {
  name: string;
  /** EDHREC: in how many percent of the commander's decks it plays; null when EDHREC didn't list it. */
  inclusion: number | null;
  /** recommander.cards' score (0.7 and up), or null. */
  score: number | null;
}

/** A source's recommendations for the deck, or null when it fails (EDHREC and recommander.cards both come and go). */
async function recsOrNone(
  source: RecSource,
  lines: { name: string; commander: boolean }[],
  deck: UpgradeDeck,
  deps: RecsDeps,
): Promise<RecResult | null> {
  try {
    return await deps.recommendations(source, lines, deck.commanders.join(" & "), deck.colorIdentity);
  } catch {
    return null;
  }
}

/**
 * The cards the recommendation services suggest for the deck, at most 150, the ones in the deck left out: EDHREC's
 * picks in its own order with their inclusion and synergy, then recommander.cards' picks with their score.
 */
async function seedOf(deck: UpgradeDeck, lines: { name: string; commander: boolean }[], deps: RecsDeps): Promise<RecSeed[]> {
  const inDeck = new Set(lines.map((l) => frontName(l.name)));
  const [edhrec, recommander] = await Promise.all([recsOrNone("edhrec", lines, deck, deps), recsOrNone("recommander", lines, deck, deps)]);
  const order: string[] = [];
  const names = new Map<string, string>();
  const inclusion = new Map<string, number | null>();
  const scores = new Map<string, number>();
  const meet = (name: string): string => {
    const k = frontName(name);
    if (!names.has(k)) {
      names.set(k, name);
      order.push(k);
    }
    return k;
  };
  for (const s of edhrec?.sections ?? [])
    for (const c of s.cards) {
      const k = meet(c.name);
      if (!inclusion.has(k)) inclusion.set(k, inclusionPct(c));
    }
  for (const s of recommander?.sections ?? [])
    for (const c of s.cards) {
      const k = meet(c.name);
      if (c.score !== null && !scores.has(k)) scores.set(k, c.score);
    }
  return order
    .filter((k) => !inDeck.has(k))
    .slice(0, MAX_SEED)
    .map((k) => ({ name: names.get(k)!, inclusion: inclusion.get(k) ?? null, score: scores.get(k) ?? null }));
}

/** One name of the starting list as the prompt lists it: "Name | in 12% of decks | score 0.83". */
function seedText(s: RecSeed): string {
  const parts = [s.name];
  if (s.inclusion !== null) parts.push(`in ${s.inclusion}% of decks`);
  if (s.score !== null) parts.push(`score ${s.score.toFixed(2)}`);
  return parts.join(" | ");
}

// ---- The prompt ----------------------------------------------------------------------------------------------------

/** What the AI is told to do, once for every request; the format of the answer is part of it. */
const SYSTEM_PROMPT = [
  "You suggest cards to add to a Commander deck, grouped in sections.",
  "The cards come from the starting list of what the recommendation services suggest, or other cards you know well and that fit the deck.",
  "Group them in 4 to 8 sections named by role or theme (for example \"Ramp\", \"Card draw\", \"Removal\", \"Tokens\").",
  "Give a reason of at most 20 words for each card, and follow the owner's wishes.",
  "Prefer cards that fit what the deck is already doing.",
  "Answer only with JSON, in one object and nothing else: {\"sections\":[{\"title\":\"<a role or theme>\",\"cards\":[{\"name\":\"<a card>\",\"reason\":\"<why>\"}]}]}. Suggest 30 to 40 cards in all, and write the card names exactly as the lists write them.",
].join(" ");

/** The messages of one AI recommendations request: what the AI must do, then the deck, the starting list and the wishes. */
export function buildRecsMessages(deck: UpgradeDeck, seed: RecSeed[], options: RecOptions): AiMessage[] {
  const system = options.keepBracket ? `${SYSTEM_PROMPT} ${BRACKET_RULE}` : SYSTEM_PROMPT;
  const parts: string[] = [`Deck: ${deck.name}`];
  if (deck.commanders.length > 0) parts.push(`Commanders: ${deck.commanders.join(", ")}`);
  parts.push(`Bracket: ${bracketText(deck.bracket)}`);
  parts.push(`Roles: ${deck.roles}`);
  const list = deck.sections
    .map((s) => `### ${s.title}\n${s.cards.map((c) => `${c.quantity} ${c.name}${c.roles.length > 0 ? ` (${c.roles.join(", ")})` : ""}`).join("\n")}`)
    .join("\n\n");
  parts.push(`The deck:\n${list}`);
  if (seed.length > 0) parts.push(`The recommendation services suggest:\n${seed.map(seedText).join("\n")}`);
  parts.push(`Wishes: ${options.wishes === "" ? "none" : options.wishes}`);
  if (options.maxPrice !== null) parts.push(`No card above ${options.maxPrice} in the owner's currency.`);
  parts.push("Suggest 30 to 40 cards to add.");
  return [
    { role: "system", content: system },
    { role: "user", content: parts.join("\n\n") },
  ];
}

// ---- The answer ----------------------------------------------------------------------------------------------------

/** One card as the AI wrote it, before it's checked. */
export interface ParsedRecCard {
  name: string;
  reason: string;
}

/** One section as the AI wrote it, before it's checked. */
export interface ParsedRecSection {
  title: string;
  cards: ParsedRecCard[];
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
 * The sections in an AI answer: the JSON object in the text (however the model wrapped it), its "sections" list with a
 * title and its cards (a name and a reason each), in the AI's order. Anything else is an EditError: the answer couldn't
 * be read.
 */
export function parseRecSections(text: string): ParsedRecSection[] {
  const sections = (jsonObject(text) as { sections?: unknown }).sections;
  if (!Array.isArray(sections)) throw new EditError(UNREADABLE);
  return sections.flatMap((entry): ParsedRecSection[] => {
    const o = entry as Record<string, unknown>;
    const title = typeof o?.title === "string" ? o.title.replace(/\s+/g, " ").trim() : "";
    if (title === "" || !Array.isArray(o.cards)) return [];
    const cards = o.cards.flatMap((c): ParsedRecCard[] => {
      const card = c as Record<string, unknown>;
      const name = typeof card?.name === "string" ? card.name.replace(/\s+/g, " ").trim() : "";
      if (name === "") return [];
      return [{ name, reason: typeof card.reason === "string" ? card.reason.replace(/\s+/g, " ").trim().slice(0, 200) : "" }];
    });
    return cards.length > 0 ? [{ title, cards }] : [];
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
function warnUnreadable(answer: AiAnswer): void {
  console.warn(`airecs unreadable: ${JSON.stringify({ finishReason: answer.finishReason ?? null, length: answer.text.length, start: answer.text.slice(0, 300) })}`);
}

/** What one AI recommendations answer gives back: the sections it holds, and the numbers of every call it took. */
interface ReadSections {
  sections: ParsedRecSection[];
  seconds: number;
  outputTokens: number | null;
  reasoningTokens: number | null;
}

/**
 * The sections in the AI's answer: one chat request, and, when its answer can't be read, one more with the same
 * messages and options, since a model that wrote no JSON the first time often writes it the second. The first answer
 * goes to the logs, and the seconds and tokens add up both calls; a second unreadable answer throws as the first would.
 */
async function askSections(chat: AiChat, messages: AiMessage[], options: { maxTokens: number; temperature: number }): Promise<ReadSections> {
  const first = await chat(messages, options);
  try {
    return { sections: parseRecSections(first.text), seconds: first.seconds, outputTokens: first.outputTokens, reasoningTokens: first.reasoningTokens };
  } catch (err) {
    if (!isUnreadable(err)) throw err;
    warnUnreadable(first);
  }
  const second = await chat(messages, options);
  return {
    sections: parseRecSections(second.text),
    seconds: Math.round((first.seconds + second.seconds) * 10) / 10,
    outputTokens: addedTokens(first.outputTokens, second.outputTokens),
    reasoningTokens: addedTokens(first.reasoningTokens, second.reasoningTokens),
  };
}

/** A section's key from its title: "Card draw" → "card-draw", the same title getting the same key. */
function sectionKey(title: string, used: Set<string>): string {
  const base = title.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "") || "section";
  let key = base;
  for (let n = 2; used.has(key); n++) key = `${base}-${n}`;
  used.add(key);
  return key;
}

/** The Scryfall card of a looked-up card, as far as the checks need it (the printable answer may carry it). */
interface WithLegalities extends LookedUp {
  legalities?: Record<string, string>;
}

/**
 * The sections that check out, in the AI's order: every name looked up on Scryfall (75 at a time), cards it doesn't
 * know, cards already in the deck and cards outside its colours dropped, then the ones that aren't legal in Commander,
 * the Game Changers a kept bracket doesn't allow, and the ones above [options.maxPrice] (a card without a known price
 * is kept). A name is used once; a section left empty is dropped, and nothing left at all is an EditError.
 */
export async function validateRecs(sections: ParsedRecSection[], deck: UpgradeDeck, options: RecOptions, deps: RecsDeps): Promise<RecSection[]> {
  const inDeck = new Set(deck.sections.flatMap((s) => s.cards.map((c) => frontName(c.name))));
  const names = [...new Set(sections.flatMap((s) => s.cards.map((c) => c.name)))];
  const found = new Map<string, WithLegalities>();
  for (let i = 0; i < names.length; i += BATCH) {
    for (const card of await deps.lookup(names.slice(i, i + BATCH).map((name) => ({ name })))) {
      found.set(card.card.name.toLowerCase(), card);
      if (card.card.name.includes(" // ") && !found.has(frontName(card.card.name))) found.set(frontName(card.card.name), card);
    }
  }
  const cardOf = (name: string) => found.get(name.toLowerCase()) ?? found.get(frontName(name));
  const rules = new Map<string, LegalRule>();
  const asked = [...new Set([...found.values()].map((c) => c.card.name))].map((name) => {
    const card = cardOf(name)!;
    return { name, scryfallId: card.card.scryfallId };
  });
  // Only the cards Scryfall's lookup said nothing about need the website's own rules.
  const needRules = asked.filter((c) => cardOf(c.name)?.legalities?.commander === undefined);
  if (needRules.length > 0) for (const [k, r] of await deps.legality(needRules, true, Date.now())) rules.set(k, r);
  const facts = await deps.facts([...found.values()].map((c) => c.card.name));
  const allowed = new Set(deck.colorIdentity.split(""));
  const limit = options.keepBracket ? gameChangerLimit(deck.bracket) : null;
  const noFastMana = options.keepBracket && noFastManaGameChangers(deck.bracket);
  let gameChangers = deck.sections.flatMap((s) => s.cards).reduce((n, c) => n + (c.gameChanger ? Math.max(1, c.quantity) : 0), 0);
  const usedNames = new Set<string>();
  const usedKeys = new Set<string>();
  const out: RecSection[] = [];
  for (const section of sections) {
    const cards: RecCard[] = [];
    for (const entry of section.cards) {
      const key = frontName(entry.name);
      const card = cardOf(entry.name);
      if (!card || inDeck.has(key) || usedNames.has(key)) continue;
      if (card.colorIdentity.some((c) => !allowed.has(c))) continue;
      const legal = card.legalities?.commander ?? rules.get(ruleKey(card.card.name))?.legal;
      if (legal !== undefined && legal !== "legal") continue;
      const gameChanger = facts.get(card.card.name)?.gameChanger === true;
      if (gameChanger && noFastMana && facts.get(card.card.name)?.tags.includes(GC_FAST_MANA_TAG)) continue;
      if (limit !== null) {
        if (gameChanger && limit - gameChangers < 1) continue;
        if (gameChanger) gameChangers++;
      }
      if (options.maxPrice !== null) {
        const price = await deps.priceOf(card.card, deps.file);
        if (price !== null && price > options.maxPrice) continue;
      }
      usedNames.add(key);
      cards.push({
        name: card.card.name,
        card: card.card,
        typeLine: card.typeLine,
        cmc: card.cmc,
        manaCost: null,
        score: null,
        synergy: null,
        decks: null,
        potentialDecks: null,
        isNew: false,
        releasedAt: null,
        reason: entry.reason,
      });
    }
    if (cards.length > 0) out.push({ key: sectionKey(section.title, usedKeys), title: section.title, cards });
  }
  if (out.length === 0) throw new EditError(NOTHING_FITS);
  return out;
}

/** What one AI recommendations request answers: the recommendations, and the numbers the page shows beside them. */
export interface RecsAnswer {
  result: RecResult;
  seconds: number;
  outputTokens: number | null;
  reasoningTokens: number | null;
}

/**
 * One AI recommendations request from beginning to end: the request checked, the deck and the services' starting list
 * worked out, the prompt sent as one chat request, and the answer looked up and checked against the deck. The routes add
 * the model and what's left of today's uses themselves.
 */
export async function suggestRecs(file: SyncFile, deckId: number, request: unknown, deps: RecsDeps): Promise<RecsAnswer> {
  const options = cleanRecsRequest(request);
  const sd = syncDecks(file).find((d) => d.deck.archidektId === deckId);
  if (!sd) throw new EditError("That deck isn't in the sync file (any more).");
  const main = sd.cards.filter((c) => !c.maybeboard);
  const auto = await deps.categories([...new Set(main.map((c) => c.card.name))]);
  const deck = upgradeDeck(file, deckId, auto);
  if (!deck) throw new EditError("That deck isn't in the sync file (any more).");
  const lines = main.map((c) => ({ name: c.card.name, commander: c.commander }));
  const messages = buildRecsMessages(deck, await seedOf(deck, lines, deps), options);
  const read = await askSections(deps.chat, messages, { maxTokens: MAX_ANSWER_TOKENS, temperature: 0.5 });
  const sections = await validateRecs(read.sections, deck, options, deps);
  const result: RecResult = { source: "ai", fetchedAt: Date.now(), sections, note: null, listKey: recListKey(lines) };
  return { result, seconds: read.seconds, outputTokens: read.outputTokens, reasoningTokens: read.reasoningTokens };
}

// ---- The website's own functions -----------------------------------------------------------------------------------

/** Everything an AI recommendations request goes to outside the module, so the tests fake it and the routes wire the real ones. */
export interface RecsDeps {
  chat: AiChat;
  /** Scryfall's cards for these identifiers (lib/scryfall.ts lookupCollectionFull). */
  lookup: (identifiers: object[]) => Promise<LookedUp[]>;
  /** One nonfoil copy's price in the account's currency, as the deck page prices a card; null when unknown. */
  priceOf: (card: CardRef, file: SyncFile) => Promise<number | null>;
  /** A source's recommendations for the deck (lib/recommend.ts recommendations). */
  recommendations: (source: RecSource, lines: { name: string; commander: boolean }[], commanders: string, colorIdentity: string, now?: number) => Promise<RecResult>;
  /** The automatic categories by card name (lib/autocategories.ts categoriesByName). */
  categories: (names: string[]) => Promise<Record<string, string[]>>;
  /** The card facts by card name (lib/cardfacts.ts cardFactsByName). */
  facts: (names: string[]) => Promise<Map<string, CardFact>>;
  /** The Commander rules of these cards, by front-face name (lib/legalstore.ts rulesFor). */
  legality: (cards: RuleCard[], lookUp: boolean, now: number) => Promise<Map<string, LegalRule>>;
  /** The sync file the prices are read from (the account's currency and price source); set by priceOf's caller. */
  file: SyncFile;
}

/** Everything but the chat request and the file the prices come from. */
export type RecsDepsWithoutChat = Omit<RecsDeps, "chat" | "file">;

/** One nonfoil copy's price in the account's currency, as the deck page prices a card; null when unknown. */
async function priceOf(card: CardRef, file: SyncFile): Promise<number | null> {
  const [prices, details, ck] = await Promise.all([loadPrices(), loadDetails(), loadCardKingdom()]);
  const setup = setupFor(file, prices, details, ck);
  const eur = unitPrice(setup, card.scryfallId, "NONFOIL", "NM", cardmarketPrice(card, false, setup.type, setup.prices));
  if (eur === null) return null;
  return eur * (rate(currency(prefs(file).currency), prices?.rates ?? null) ?? 1);
}

/** The website's own functions for an AI recommendations request; the route adds its chat request and the sync file. */
export function defaultRecsDeps(): RecsDepsWithoutChat {
  return {
    lookup: lookupCollectionFull,
    priceOf,
    recommendations,
    categories: categoriesByName,
    facts: cardFactsByName,
    legality: (cards, lookUp, now) => rulesFor(cards, lookUp, now),
  };
}
