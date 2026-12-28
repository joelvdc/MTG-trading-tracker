// The AI deck primer's options, the text it is written from and the prompt sent to an AI service (OpenCode Go, Mistral
// or, with an account's own key, OpenRouter). Shared with the browser (the "Write with AI" dialog on a deck page), so
// nothing server-only goes here.

export type AiFocus = "CASUAL" | "UPGRADED" | "HIGH" | "CEDH";
export type AiLength = "SHORT" | "FULL";
export type AiSection = "plan" | "mulligan" | "keycards" | "howto" | "weak" | "upgrades" | "rulezero";

/** What the dialog calls each section, and the heading the AI writes for it. */
export const SECTION_LABELS: Record<AiSection, string> = {
  plan: "Game plan",
  mulligan: "Mulligan guide",
  keycards: "Key cards and combos",
  howto: "How to play it",
  weak: "Weak spots",
  upgrades: "Upgrade ideas",
  rulezero: "Rule-zero talk",
};

/** What the dialog calls each focus. */
export const FOCUS_LABELS: Record<AiFocus, string> = {
  CASUAL: "Casual",
  UPGRADED: "Upgraded",
  HIGH: "High power",
  CEDH: "cEDH",
};

/** What each focus means for the advice, in one sentence. */
const FOCUS_MEANING: Record<AiFocus, string> = {
  CASUAL: "fun and fair games",
  UPGRADED: "a tuned but social deck",
  HIGH: "strong and efficient play",
  CEDH: "the fastest wins and interaction",
};

/** Every section but the upgrade ideas, which only make sense when the owner asks for them. */
export const DEFAULT_SECTIONS: AiSection[] = ["plan", "mulligan", "keycards", "howto", "weak", "rulezero"];

/** The model OpenCode Go lists first, and the one its dialog starts on when nothing else is picked. */
export const DEFAULT_MODEL = "deepseek-v4.1-flash";

/** The AI services an account can save its own key for. */
export type AiProvider = "opencode-go" | "mistral" | "openrouter";

/** The services an account can bring its own key for; the default model is the one the dialog starts on. */
export const AI_PROVIDERS: Record<AiProvider, { label: string; defaultModel: string }> = {
  "opencode-go": { label: "OpenCode Go", defaultModel: DEFAULT_MODEL },
  mistral: { label: "Mistral", defaultModel: "deepseek-v4-1-flash-1017" },
  openrouter: { label: "OpenRouter", defaultModel: "deepseek/deepseek-v4.1-flash" },
};

export function isAiProvider(value: unknown): value is AiProvider {
  return typeof value === "string" && Object.prototype.hasOwnProperty.call(AI_PROVIDERS, value);
}

/**
 * A model id a service could know: letters, digits and . _ : / + - (OpenRouter's ids may start with ~), at most 100
 * characters; anything else, or nothing, is [fallback] (the service's own default). The service decides what it serves.
 */
export function modelOf(value: unknown, fallback: string): string {
  const s = typeof value === "string" ? value.trim() : "";
  return s !== "" && s.length <= 100 && /^~?[A-Za-z0-9][A-Za-z0-9._:/+-]*$/.test(s) ? s : fallback;
}

/** How many primers one account may write with AI in a UTC day until it sets its own limit (lib/ailimits.ts). */
export const MAX_PER_DAY = 20;

export interface AiOptions {
  focus: AiFocus;
  length: AiLength;
  sections: AiSection[];
  /** The owner's primer as it is now, to improve instead of starting from nothing; null when there is none. */
  startFrom: string | null;
}

/** One line of the decklist the prompt shows. */
export interface PrimerCard {
  name: string;
  quantity: number;
}

/** A deck's own words, with no prices and nothing about the collection. */
export interface PrimerInput {
  deckName: string;
  commanders: string[];
  /** The main deck by category, the commander section first (lib/deckshared.ts sections). */
  sections: { title: string; cards: PrimerCard[] }[];
  /** "Lands 37 · Ramp 11 · Draw 9". */
  roles: string;
  bracket: string | null;
  /** Power levels are gone from the website: always null (kept for the prompt's shape). */
  power: string | null;
  /** One line each, like "Sol Ring + X: infinite mana". */
  combos: string[];
  notes: { name: string; note: string }[];
  /**
   * What each card does, one line a card: "{2}{W}{U} | Legendary Creature — Human Wizard | 3/4 | its rules text". Without
   * them a model guesses from a card's name, and gets newer cards wrong (2026-12-28). Left out when none could be had.
   */
  cardTexts?: { name: string; text: string }[];
}

const SYSTEM_PROMPT = [
  "You write a Commander deck primer for the deck's owner.",
  "Write plain text with only these marks: lines starting with # or ## for headings, lines starting with - for bullets, and **bold** inside a line.",
  "No tables, no web links, no HTML and no code blocks.",
  "Write in English.",
  "Be concrete about these cards: name them and say what they do in this deck.",
  // The primer's own mark for a deck card: the page and the app turn it into a clickable link.
  "Write the name of every card from the decklist in double square brackets, exactly as it is written in the list, like [[Sol Ring]]; cards that aren't in the list (upgrade ideas) go without brackets.",
  "Don't invent cards that aren't in the list (upgrade ideas excepted).",
].join(" ");

/** Added to the system text when the prompt has the cards' texts. */
export const CARD_TEXT_RULES = [
  "Under \"What the cards do\" you get the cards' official text. Rely only on that text for what a card does, never on memory or on what its name suggests; if a card has no text there, don't say what it does.",
  "Work out the game plan from the commander's text first, then from the cards that work with it.",
  // The rules Mistral 5 Flash got wrong with the texts in hand. As plain facts on purpose: asked to check every claim or
  // to leave out what it isn't sure of, it often thought past two minutes (2026-12-28).
  "A permanent that becomes a copy of a creature hasn't entered the battlefield, so \"when this enters\" abilities don't trigger for it. A token that is exiled doesn't come back.",
  "Name a card only where it matters to the advice.",
].join(" ");

/** Added instead when no card text could be had. */
export const NO_CARD_TEXT_RULE = "You don't get the cards' texts: say what a card does only when you are sure of it, and never guess from its name.";

/** The prompt for one primer: the system text fixes the format, the user text says what to write about. */
export function buildPrompt(input: PrimerInput, options: AiOptions): { system: string; user: string } {
  const parts: string[] = [];
  parts.push(`Focus: ${FOCUS_LABELS[options.focus]} — write the advice for ${FOCUS_MEANING[options.focus]}.`);
  parts.push(options.length === "SHORT" ? "Length: about 250–400 words." : "Length: about 700–1200 words.");
  const wanted = options.sections.length > 0 ? options.sections : DEFAULT_SECTIONS;
  parts.push(`Write these sections in this order:\n${wanted.map((s) => `## ${SECTION_LABELS[s]}`).join("\n")}`);

  const deck: string[] = [`Deck: ${input.deckName}`];
  if (input.commanders.length > 0) deck.push(`Commanders: ${input.commanders.join(", ")}`);
  if (input.bracket) deck.push(`Bracket: ${input.bracket}`);
  if (input.power) deck.push(`Power: ${input.power}`);
  if (input.roles) deck.push(`Roles: ${input.roles}`);
  if (input.combos.length > 0) deck.push(`Combos:\n${input.combos.map((c) => `- ${c}`).join("\n")}`);
  if (input.notes.length > 0) deck.push(`The owner's card notes:\n${input.notes.map((n) => `- ${n.name}: ${n.note}`).join("\n")}`);
  const list = input.sections.map((s) => `### ${s.title}\n${s.cards.map((c) => `${c.quantity} ${c.name}`).join("\n")}`).join("\n\n");
  deck.push(`Decklist:\n${list}`);
  parts.push(deck.join("\n"));

  const texts = input.cardTexts ?? [];
  if (texts.length > 0) {
    parts.push(`What the cards do (name | mana cost | type | power/toughness or loyalty | text):\n${texts.map((c) => `- ${c.name} | ${c.text}`).join("\n")}`);
  }

  if (options.startFrom && options.startFrom.trim() !== "") {
    parts.push(`Start from the owner's current primer below: keep what's right, improve and fill in the rest.${texts.length > 0 ? " Correct or drop everything in it that the cards' texts contradict, the game plan included." : ""}\n\n${options.startFrom.trim()}`);
  }
  if (texts.length > 0) parts.push("Write the primer now, without going through the cards one by one first.");
  return { system: `${SYSTEM_PROMPT} ${texts.length > 0 ? CARD_TEXT_RULES : NO_CARD_TEXT_RULE}`, user: parts.join("\n\n") };
}

/**
 * An AI answer cleaned for the primer editor: no code fences or HTML, the primer's bullet and heading marks, no
 * trailing spaces, no long blank runs, at most 20,000 characters. Null when nothing is left.
 */
export function cleanPrimer(text: string): string | null {
  // Fences are how chat models wrap text in a code block; a primer has no code.
  let out = text
    .split("\n")
    .filter((line) => !/^\s*```/.test(line))
    .map((line) => line.replace(/^(\s*)[*+] /, "$1- ").replace(/^(\s*)#{4,}\s*/, "$1### "))
    .join("\n");
  // Models sometimes wrap a word in HTML tags; the primer has no HTML.
  out = out
    .replace(/<[^>]*>/g, "")
    .split("\n")
    .map((line) => line.trimEnd())
    .join("\n");
  out = out.replace(/\n{3,}/g, "\n\n").trim();
  if (out === "") return null;
  return out.slice(0, 20_000);
}

/**
 * How hard a thinking model may think (`reasoning_effort`). Thinking models start on "high" when a request says
 * nothing, and then spent all the room on thinking (2026-12-03: mistral-large-4 and glm-5.3-flash wrote nothing in
 * the rules chat), so every feature names a lower level.
 */
export type ReasoningEffort = "low" | "medium" | "high" | "max";

/** Every thinking level, lowest first; which of them a picker offers depends on the model and the feature (effortLevels). */
export const REASONING_EFFORT_LEVELS: ReasoningEffort[] = ["low", "medium", "high", "max"];

/** What the pickers call each thinking level. */
export const REASONING_EFFORT_LABELS: Record<ReasoningEffort, string> = { low: "Low", medium: "Medium", high: "High", max: "Max" };

/** Whether [value] is one of the thinking levels a request may name. */
export function isReasoningEffort(value: unknown): value is ReasoningEffort {
  return typeof value === "string" && (REASONING_EFFORT_LEVELS as string[]).includes(value);
}

/**
 * The thinking level each feature starts on when the account hasn't picked one: a rules answer is worth some thought;
 * a primer and a list of upgrades are mostly writing. Checked on the live services 2026-12-03 (answers within the
 * routes' time).
 */
export const REASONING_EFFORT: Record<"primer" | "rules" | "upgrades", ReasoningEffort> = { primer: "low", rules: "medium", upgrades: "low" };

/** What the website knows about a model's settings; a model it doesn't know gets [UNKNOWN_MODEL]'s. */
export interface ModelSettings {
  /** The thinking levels it takes, lowest first. */
  levels: ReasoningEffort[];
  /** The only temperature to ask it for; undefined leaves each feature's own. */
  temperature?: number;
  /** It thinks on "high" when a request names no level, so a retry must never leave the level out. */
  highByDefault?: boolean;
  /** Its rules answers skip the first step that names the rules (lib/airules.ts). */
  skipRulePick?: boolean;
}

const UNKNOWN_MODEL: ModelSettings = { levels: ["low", "medium", "high"] };

/**
 * The models whose settings differ, by what their id holds at any service ("mistral-5-flash", "mistral-5-0-flash",
 * "deepseek/deepseek-v4.1-flash"). Mistral's and DeepSeek's own model pages say low, high (the default) and max, and
 * temperature 1.0 (2026-12-18). Mistral 5 Flash spent 24 s on average naming the rules, and its answers were as good
 * without that step. GLM-5.3 Flash takes low, high and max (2026-12-03).
 */
const MODEL_SETTINGS: { id: RegExp; settings: ModelSettings }[] = [
  { id: /mistral-(5(-0)?-flash|flash-5)/, settings: { levels: ["low", "high", "max"], temperature: 1, highByDefault: true, skipRulePick: true } },
  { id: /mistral-(5(-0)?-nano|nano-5)/, settings: { levels: ["low", "high", "max"], temperature: 1, highByDefault: true } },
  { id: /deepseek-v4[.-]1-flash/, settings: { levels: ["low", "high", "max"], temperature: 1, highByDefault: true } },
  { id: /glm-5[.-]3-flash/, settings: { levels: ["low", "high", "max"], highByDefault: true } },
];

/** The settings of [model], whichever service's id it is. */
export function modelSettings(model: string): ModelSettings {
  return MODEL_SETTINGS.find((m) => m.id.test(model.toLowerCase()))?.settings ?? UNKNOWN_MODEL;
}

/**
 * The thinking levels a picker offers for [model] in [feature]. Max is for rules questions only: their answers stream
 * for up to 270 s, while a primer must be whole within 240 s (115 s for a phone) and a list of upgrades within 100 s.
 */
export function effortLevels(model: string, feature: keyof typeof REASONING_EFFORT): ReasoningEffort[] {
  const levels = modelSettings(model).levels;
  return feature === "rules" ? levels : levels.filter((level) => level !== "max");
}

/** [effort] when it is one of [levels], else the nearest lower one they have: Max becomes High, Medium becomes Low. */
export function fitEffort(effort: ReasoningEffort, levels: ReasoningEffort[]): ReasoningEffort {
  const upTo = REASONING_EFFORT_LEVELS.slice(0, REASONING_EFFORT_LEVELS.indexOf(effort) + 1);
  return upTo.reverse().find((level) => levels.includes(level)) ?? levels[0] ?? "low";
}
