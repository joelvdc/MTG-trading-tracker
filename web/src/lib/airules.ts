// The AI rules chat: the checked request, the cards looked up on Scryfall, the prompt (the cards' Oracle texts, their
// rulings and the Comprehensive Rules the question touches) and the answer. Since 2026-12-06 in two steps: the AI first
// names the rule numbers the question needs, and those rules are quoted before the fixed picks (lib/comprules.ts). The chat request itself is handed in, so
// this file never sees a key and the tests never touch the network. Server only.
import { num } from "./money";
import { CONTROLLER_LABELS, DEFAULT_QUESTION, isRulesController, isRulesZone, MAX_CARDS, MAX_HISTORY, MAX_HISTORY_MESSAGE, MAX_SITUATION, ZONE_LABELS, type RulesCardQuestion, type RulesController, type RulesMessage, type RulesRequest, type RulesZone } from "./airulesshared";
import { cleanPrimer, REASONING_EFFORT, type ReasoningEffort } from "./aiprimershared";
import type { CardRules } from "./cardrules";
import { askedRuleNumbers, pickRules, type CompRules, type RuleExcerpt } from "./comprules";
import type { LookedUp } from "./scryfall";
import { EditError } from "./wishlist";

/** How much room one answer gets (a thinking model's reasoning counts against it too; 8,000 ran out on 2026-12-03). */
export const RULES_MAX_TOKENS = 16_000;
/** Rules answers stick to the cards and the quoted rules: little room for invention. */
export const RULES_TEMPERATURE = 0.2;

/** The first step (the AI names the rules the question needs, 2026-12-06): at most this many rule numbers… */
export const PICK_MAX_RULES = 12;
/** …in an answer of at most this many tokens (a thinking model's reasoning counts too; DeepSeek thought past 4,000 at
 * "low" on 2026-12-06, and 8,000 is about what it writes within the time below)… */
export const PICK_MAX_TOKENS = 8_000;
/** …within this time; after it the request is stopped and the answer is written with the usual picks only. */
export const PICK_TIMEOUT_MS = 12_000;
/** How many of the newest earlier messages the first step sees, so a follow-up question finds its rules too. */
export const PICK_HISTORY = 4;

/** One message in a chat request. */
export interface RulesChatMessage {
  role: "system" | "user" | "assistant";
  content: string;
}

/** What one chat request gave back: the answer's text and the numbers the screen shows beside it. */
export interface RulesChatResult {
  text: string;
  /** Seconds from the request leaving to the whole answer being read. */
  seconds: number;
  /** The answer's completion tokens; null when the service sent no usage. */
  outputTokens: number | null;
  /** The tokens spent thinking, when the model reports them; null otherwise. */
  reasoningTokens: number | null;
  /** Seconds until the answer's first word, when it streamed. */
  firstTextSeconds?: number;
}

/** What the rules chat needs from outside, handed in so the tests can fake it. */
export interface RulesDeps {
  /** A card's rules text, legalities and rulings by Scryfall id (lib/scryfall.ts). */
  rulesOf: (id: string) => Promise<CardRules | null>;
  /** Scryfall's best guess for a card name (lib/scryfall.ts). */
  fuzzyNamed: (name: string) => Promise<LookedUp | null>;
  /** The kept Comprehensive Rules copy (lib/comprules.ts); null when there is none. */
  compRules: () => Promise<CompRules | null>;
  /** One chat request, as lib/aiprimer.ts's chatRequest (or chatStream) makes it. */
  chat: (messages: RulesChatMessage[], options: { maxTokens: number; temperature: number; reasoningEffort: ReasoningEffort }) => Promise<RulesChatResult>;
  /**
   * The first step's request, never streamed to the screen (lib/aiprimer.ts's chatRequest); without it the rules are
   * picked from the fixed lists only. Its signal stops it when the answer no longer waits for it.
   */
  pick?: (messages: RulesChatMessage[], options: { maxTokens: number; temperature: number; reasoningEffort: ReasoningEffort; signal: AbortSignal }) => Promise<RulesChatResult>;
  /** Hears each step as it starts, for a streamed answer's status line; nothing listens when undefined. */
  onStage?: (stage: RulesStage) => void;
}

/** The steps of one answer a page can show while it waits: the cards, the rules, then the AI (lib/airulesstream.ts). */
export type RulesStage = "cards" | "rules" | "thinking";

/** One card of the question, found on Scryfall. */
export interface RulesCard {
  /** The card's name as Scryfall writes it (the prompt asks for exactly that), so [[name]] links work. */
  name: string;
  zone: RulesZone;
  controller: RulesController;
  rules: CardRules;
}

/** One answer: the text for the chat, the numbers beside it, and what it was built from. */
export interface RulesAnswer {
  text: string;
  seconds: number;
  outputTokens: number | null;
  reasoningTokens: number | null;
  /** The numbers of the Comprehensive Rules the answer was given, in the order they were quoted. */
  rules: string[];
  /** The date the quoted rules are effective from; null when no copy could be read. */
  effective: string | null;
  /** Whether the answer had to go without the Comprehensive Rules (the copy is missing). */
  rulesMissing: boolean;
  /** How long each step took, for the logs only. */
  steps: RulesSteps;
}

/** How long each step of one answer took, in seconds. */
export interface RulesSteps {
  cards: number;
  /** Reading the kept rules and, for the models that do it, the AI naming the ones it needs. */
  rules: number;
  /** Until the answer's first word; null when it didn't stream. */
  firstText: number | null;
  answer: number;
}

const SYSTEM_PROMPT = [
  "You are a Magic: The Gathering rules expert answering a rules question at the table.",
  "Base your answer on the given Oracle texts, the Scryfall rulings and the Comprehensive Rules excerpts; never invent card text.",
  "When the excerpts don't settle it, say what is uncertain.",
  "Start with a one-line short answer in bold (**Yes.**, **No.**, **It depends.** or a short sentence), then give only the steps that decide it, each in one or two sentences.",
  "Keep it under about 150 words unless the question has several parts, and don't repeat card texts or rules in full.",
  'End with a line "Rules: " listing the rule numbers you relied on.',
  "Write card names from the list in double square brackets exactly as given, like [[Sol Ring]].",
  'Write plain text with only # or ## headings, lines starting with "- " and **bold**; no tables, links, HTML or code blocks.',
  "Write in English.",
].join(" ");

// Firm about not working the question out: DeepSeek thought through Torpor Orb + Clone for all of its 8,000 tokens and
// wrote nothing (2026-12-06). Another step answers the question; this one only points at the rules.
const PICK_PROMPT = [
  "You point at the rules of Magic: The Gathering's Comprehensive Rules that a rules question touches; you don't answer it.",
  "Pick them from what the cards' words and the question are about (for example replacement effects, triggered abilities, copies, combat damage, layers).",
  "Don't work out the answer or check the interaction first: reply at once.",
  `Reply with only the rule numbers, most important first, at most ${PICK_MAX_RULES}, separated by commas, like: 614.12, 603.2, 702.19.`,
  "Name specific rules (like 614.12 or 702.19), not whole sections (like 614).",
  "No other text.",
].join(" ");

/** A place on the table as the cleaner takes it: a known one, or "none" for anything else. */
function zoneOf(value: unknown): RulesZone {
  return isRulesZone(value) ? value : "none";
}

/** An owner as the cleaner takes it: a known one, or "none" for anything else. */
function controllerOf(value: unknown): RulesController {
  return isRulesController(value) ? value : "none";
}

/** The question's cards, checked: each with a name, an optional printing and where it is. */
function cleanCards(raw: unknown): RulesCardQuestion[] {
  const list = Array.isArray(raw) ? raw : [];
  if (list.length === 0) throw new EditError("Add the card you're asking about.");
  if (list.length > MAX_CARDS) throw new EditError(`A question can be about at most ${MAX_CARDS} cards.`);
  return list.map((c) => {
    const o = c !== null && typeof c === "object" ? (c as Record<string, unknown>) : {};
    const name = typeof o.name === "string" ? o.name.trim() : "";
    if (name === "" || name.length > 200) throw new EditError("A card needs a name.");
    const id = typeof o.scryfallId === "string" && o.scryfallId.trim() !== "" ? o.scryfallId.trim() : null;
    return { name, scryfallId: id, zone: zoneOf(o.zone), controller: controllerOf(o.controller) };
  });
}

/** The newest earlier messages of the chat, checked: only questions and answers, at most [MAX_HISTORY] of them. */
function cleanHistory(raw: unknown): RulesMessage[] {
  const list = Array.isArray(raw) ? raw : [];
  const kept: RulesMessage[] = [];
  for (const m of list) {
    const o = m !== null && typeof m === "object" ? (m as Record<string, unknown>) : {};
    const content = typeof o.content === "string" ? o.content.trim() : "";
    if (content === "" || (o.role !== "user" && o.role !== "assistant")) continue;
    kept.push({ role: o.role, content: content.slice(0, MAX_HISTORY_MESSAGE) });
  }
  return kept.slice(-MAX_HISTORY);
}

/**
 * A rules question as it may be asked: 1–10 cards with a known place and owner, a situation of at most 2,000
 * characters, and at most 12 earlier messages of at most 8,000 characters (the newest ones). Cards without words
 * are asked as "How do these cards interact?". Throws an EditError saying what's wrong.
 */
export function cleanRulesRequest(body: unknown): RulesRequest {
  const b = body !== null && typeof body === "object" ? (body as Record<string, unknown>) : {};
  const cards = cleanCards(b.cards);
  const situation = typeof b.situation === "string" ? b.situation.trim() : "";
  if (situation.length > MAX_SITUATION) throw new EditError(`The situation can be at most ${num(MAX_SITUATION)} characters.`);
  return { cards, situation: situation === "" ? DEFAULT_QUESTION : situation, history: cleanHistory(b.history) };
}

/** Scryfall's answer for one card of a question, or an EditError when the card can't be found. */
async function findCard(question: RulesCardQuestion, deps: Pick<RulesDeps, "rulesOf" | "fuzzyNamed">): Promise<RulesCard> {
  const asked = { zone: question.zone, controller: question.controller };
  try {
    if (question.scryfallId) {
      const rules = await deps.rulesOf(question.scryfallId);
      if (rules) return { name: question.name, ...asked, rules };
    }
    const found = await deps.fuzzyNamed(question.name);
    if (!found) throw new EditError(`Couldn't find ${question.name}.`);
    const rules = await deps.rulesOf(found.card.scryfallId);
    if (!rules) throw new EditError(`Couldn't find ${question.name}.`);
    // Scryfall's own name: the prompt asks for the names exactly as listed, so the links to the cards work.
    return { name: found.card.name, ...asked, rules };
  } catch (e) {
    if (e instanceof EditError) throw e;
    throw new EditError("Scryfall didn't answer; try again.");
  }
}

/** The question's cards with their Oracle texts, P/T and rulings; an EditError when one can't be found. */
export async function rulesCardsFor(request: RulesRequest, deps: Pick<RulesDeps, "rulesOf" | "fuzzyNamed">): Promise<RulesCard[]> {
  const out: RulesCard[] = [];
  // One at a time: Scryfall asks for no more than ten requests a second.
  for (const question of request.cards) out.push(await findCard(question, deps));
  return out;
}

/** A face's power and toughness, loyalty or defense, as one line's ending; nothing for a card with none. */
function statsOf(face: CardRules["faces"][number]): string {
  if (face.power != null && face.toughness != null) return ` \u2014 ${face.power}/${face.toughness}`;
  if (face.loyalty != null) return ` \u2014 loyalty ${face.loyalty}`;
  if (face.defense != null) return ` \u2014 defense ${face.defense}`;
  return "";
}

/**
 * The chat as the AI gets it: the system text, the earlier messages as they came, and one question naming each card
 * with where it is, its Oracle texts and rulings, the situation, and the quoted rules (left out when the copy is
 * missing).
 */
export function buildRulesMessages(cards: RulesCard[], request: RulesRequest, excerpts: RuleExcerpt[], effective: string | null): RulesChatMessage[] {
  const parts = questionParts(cards, request);
  if (excerpts.length > 0) {
    const date = effective && effective !== "" ? effective : "the current rules";
    parts.push(`Comprehensive Rules excerpts (effective ${date}):\n${excerpts.map((e) => `${e.number} ${e.text}`).join("\n")}`);
  }
  return [
    { role: "system", content: SYSTEM_PROMPT },
    ...request.history.map((m): RulesChatMessage => ({ role: m.role, content: m.content })),
    { role: "user", content: parts.join("\n") },
  ];
}

/** The first step's chat: the cards, their rulings and the situation as the answer gets them, and the newest earlier messages. */
export function buildPickMessages(cards: RulesCard[], request: RulesRequest): RulesChatMessage[] {
  return [
    { role: "system", content: PICK_PROMPT },
    ...request.history.slice(-PICK_HISTORY).map((m): RulesChatMessage => ({ role: m.role, content: m.content })),
    { role: "user", content: questionParts(cards, request).join("\n") },
  ];
}

/**
 * The rule numbers the AI names for the question, checked against the kept copy; none when it fails, takes longer
 * than [PICK_TIMEOUT_MS] or names nothing usable (the answer then quotes the fixed picks, as before 2026-12-06).
 */
async function askedRules(cards: RulesCard[], request: RulesRequest, cr: CompRules, pick: NonNullable<RulesDeps["pick"]>): Promise<string[]> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const stop = new AbortController();
  try {
    const late = new Promise<never>((_, reject) => {
      timer = setTimeout(() => {
        reject(new Error("late"));
        stop.abort();
      }, PICK_TIMEOUT_MS);
    });
    const reply = await Promise.race([pick(buildPickMessages(cards, request), { maxTokens: PICK_MAX_TOKENS, temperature: 0, reasoningEffort: "low", signal: stop.signal }), late]);
    return askedRuleNumbers(cr, reply.text, PICK_MAX_RULES);
  } catch {
    return [];
  } finally {
    clearTimeout(timer);
  }
}

/** Each card with where it is, its Oracle texts and rulings, then the situation: the question both steps get. */
function questionParts(cards: RulesCard[], request: RulesRequest): string[] {
  const parts: string[] = [];
  for (const c of cards) {
    parts.push(`Card: ${c.name} \u2014 where: ${ZONE_LABELS[c.zone]}, controller: ${CONTROLLER_LABELS[c.controller]}`);
    for (const face of c.rules.faces) {
      parts.push(`${face.name}${face.manaCost === "" ? "" : ` \u2014 ${face.manaCost}`} \u2014 ${face.typeLine}${statsOf(face)}`);
      if (face.oracleText.trim() !== "") parts.push(face.oracleText.trim());
    }
    parts.push(c.rules.rulings.length === 0 ? "Rulings: none." : `Rulings:\n${c.rules.rulings.map((r) => `- ${r.date}: ${r.text}`).join("\n")}`);
  }
  parts.push(`Situation: ${request.situation}`);
  return parts;
}

/** The seconds between two moments, to one decimal. */
function secondsBetween(from: number, to: number): number {
  return Math.round((to - from) / 100) / 10;
}

/** One line in the logs saying where an answer's time went: never the question, the cards or the answer. */
export function logRulesSteps(answer: RulesAnswer, model: string, effort: ReasoningEffort): void {
  console.info(`rules steps: ${JSON.stringify({ model, effort, ...answer.steps, outputTokens: answer.outputTokens, reasoningTokens: answer.reasoningTokens })}`);
}

/**
 * One rules answer: the cards looked up, the rules their texts and the situation touch quoted, the question asked, and
 * the answer cleaned for the chat. Throws an EditError when a card can't be found or the answer comes back empty.
 */
export async function answerRules(request: RulesRequest, deps: RulesDeps): Promise<RulesAnswer> {
  const startedAt = Date.now();
  deps.onStage?.("cards");
  const cards = await rulesCardsFor(request, deps);
  const cardsAt = Date.now();
  deps.onStage?.("rules");
  // A missing copy is not an error: the answer says what it can and the screen says the rules are missing.
  const cr = await deps.compRules().catch(() => null);
  // The first step: the AI names the rules the question needs, quoted before the fixed picks.
  const asked = cr && deps.pick ? await askedRules(cards, request, cr, deps.pick) : [];
  const excerpts = cr ? pickRules(cr, cards.flatMap((c) => c.rules.faces.map((f) => f.oracleText)), [...new Set(request.cards.map((c) => c.zone))], request.situation, asked) : [];
  const messages = buildRulesMessages(cards, request, excerpts, cr?.effective ?? null);
  const rulesAt = Date.now();
  deps.onStage?.("thinking");
  const answer = await deps.chat(messages, { maxTokens: RULES_MAX_TOKENS, temperature: RULES_TEMPERATURE, reasoningEffort: REASONING_EFFORT.rules });
  const text = cleanPrimer(answer.text);
  if (!text) throw new EditError("The AI's answer was empty.");
  return {
    text,
    seconds: answer.seconds,
    outputTokens: answer.outputTokens,
    reasoningTokens: answer.reasoningTokens,
    rules: excerpts.map((e) => e.number),
    effective: cr?.effective ?? null,
    rulesMissing: cr === null,
    steps: { cards: secondsBetween(startedAt, cardsAt), rules: secondsBetween(cardsAt, rulesAt), firstText: answer.firstTextSeconds ?? null, answer: answer.seconds },
  };
}
