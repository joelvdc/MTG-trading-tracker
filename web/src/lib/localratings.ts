// The website's own rating of a deck, local or from Archidekt: the same kind of rule-zero card the app makes
// (SaltCard, deckshared.ts) — brackets with their reasons, the effects, the combos and the salt. Pure functions: the
// caller fetches the facts and the combos (spellbook.ts) and calls rateDeck. Every tunable number is in RATING, so the
// rules can be tuned without touching the logic.
//
// The four axes (interaction, consistency, efficiency, manabase) were tried and didn't predict the power level, so
// they're no longer worked out: axes stays empty and the "how it plays" bars stay hidden.
import { isBasic, type StatsCard } from "./deckstats";
import { comboPieces, comboPiecesText, comboRating, comboStrength, saltKey, type SaltCard, type SaltCombo } from "./deckshared";
import { reentering, type SpellbookCombo } from "./spellbook";

// Version 7 (2027-01-01): Commander Spellbook's verdict per combo (the brackets it rules out or leaves to a judgement
// call) in place of its tags, which are gone.
// Version 6 (2026-12-17): the Commander brackets of 14 Dec 2026 (Game Changers 0-3 for bracket 3, 4-6 for 4; fast mana
// Game Changers; two-card combos only; no tutor rule; bracket 5 reachable).
export const RATING_VERSION = 7;

/** The app's SaltCard.CURRENT: a salt card without it is treated as old data. */
export const SALT_CARD_VERSION = 4;

export const RATING = {
  // The brackets of 14 Dec 2026: bracket 3 allows 0-3 Game Changers and none from the fast mana category, bracket 4
  // 0-6 with at most three fast mana, and no mass land denial; brackets 1-3 allow 0-1 extra turns.
  bracket: { gcFor4: 4, gcFor5: 7, fastManaGcFor5: 4, extraTurnsFor4: 2 },
  salt: { mild: 30, high: 45 }, // deck total below → "Mild", below "High" → "Moderate", else "High" (the app's labels)
};

/** The card fact tag of a Game Changer in Scryfall's fast mana category (cardfacts.ts keeps the category as "gc-<category>"). */
export const GC_FAST_MANA_TAG = "gc-fastmana";

/** What the deck's cards are known to be (Scryfall's tags, Game Changer, salt; accounts.ts keeps the same shape). */
export interface CardFact {
  tags: string[];
  gameChanger: boolean;
  salt: number | null;
}

// Mass land denial in the bracket's sense: a card that destroys lands, not a planeswalker tagged for it (Liliana,
// Dreadhorde General).
const MLD_EXCLUDED = /Planeswalker/;
// Infinite damage, life loss, mill, turns, mana, life, lifegain or creature tokens win the game; a hyphenated word may
// come before the result ("Infinite self-mill").
const WINS =
  /win the game|lose the game|infinite (?:[\w-]+ )*(?:[\w-]+-)?(?:damage|life ?loss|mill|turns?|combat|mana|life|lifegain|creature tokens?)\b/i;

const round1 = (x: number) => Math.round(x * 10) / 10;
const typeLine = (c: StatsCard) => c.typeLine ?? c.types;

/** The card's fact (a card missing from the map has none). */
function factOf(c: StatsCard, facts: Map<string, CardFact>): CardFact {
  return facts.get(c.name) ?? { tags: [], gameChanger: false, salt: null };
}

function has(c: StatsCard, tag: string, facts: Map<string, CardFact>): boolean {
  return factOf(c, facts).tags.includes(tag);
}

const fastManaCopy = (c: StatsCard, facts: Map<string, CardFact>) => c.cmc <= 1 && (has(c, "mana-rock", facts) || has(c, "mana-dork", facts));

/** A card that denies lands for the bracket: everything tagged for it except planeswalkers. */
const mldCopy = (c: StatsCard, facts: Map<string, CardFact>) => has(c, "mass-land-denial", facts) && !MLD_EXCLUDED.test(typeLine(c));

/** A tutor for the bracket and the effects: not a ramp spell (Cultivate) nor a land tutor (Evolving Wilds, a fetch). */
const tutorCopy = (c: StatsCard, facts: Map<string, CardFact>) =>
  has(c, "tutor", facts) && !has(c, "ramp", facts) && !has(c, "tutor-land", facts) && !/\bLand\b/.test(typeLine(c));

// ---- Combos -------------------------------------------------------------------------------------------------------

/** The words of a feature name, lowercased, one per hyphen ("Infinite colorless mana" → ["infinite", "colorless", "mana"]). */
const words = (name: string) => name.toLowerCase().split(/[^a-z0-9]+/).filter(Boolean);

// One label per feature, the first match winning, as the app's results read them.
const RESULT_LABELS: [RegExp, string][] = [
  [/^win the game$/i, "win-game"],
  [/creature tokens?/i, "infinite-tokens"],
  [/damage/i, "infinite-damage"],
  [/enters? the battlefield|(?<![\w-])ETB\b/i, "infinite-etb"],
  [/death|dies|(?<![\w-])LTB\b/i, "infinite-ltb"],
];

/** The feature's label: its words hyphenated as they are ("Infinite lifeloss" → infinite-lifeloss …). */
export function featureLabel(name: string): string {
  const w = words(name);
  const known = RESULT_LABELS.find(([re]) => re.test(name.trim()));
  return known ? known[1] : w.join("-");
}

/** The labels a combo's features give it, each once, in the order the features come. */
export function comboResults(combo: SpellbookCombo): string[] {
  return [...new Set(combo.features.map(featureLabel).filter((l) => l))];
}

/** Whether a combo's features win the game by themselves. */
export function comboWins(combo: SpellbookCombo): boolean {
  return combo.features.some((f) => WINS.test(f));
}

const lines = (text: string) =>
  text
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l);

/**
 * Whether a combo counts for the bracket (the brackets of 14 Dec 2026, which bar two-card combos that loop, lock or win
 * below bracket 4): exactly two pieces (two cards; two cards plus "any card of a type" is three), and Commander Spellbook
 * rules it out of bracket 3 or leaves that to a judgement call (owner, 2027-01-01: those count too). When Spellbook
 * didn't say, it counts when it wins the game. Combos of three or more pieces never count.
 */
export function comboCounts(combo: SpellbookCombo): boolean {
  if (combo.cards.length + combo.templates.length !== 2) return false;
  if (combo.bracketFrom === null) return comboWins(combo);
  return combo.bracketFrom > 3;
}

function saltCombo(combo: SpellbookCombo, cmc: Map<string, number>): SaltCombo {
  const reenters = reentering(combo.cards, combo.zones, combo.steps);
  return {
    cards: combo.cards,
    ...(combo.templates.length > 0 ? { extras: combo.templates } : {}),
    counts: comboCounts(combo),
    results: comboResults(combo),
    needsBoard: false,
    spellbookUri: `https://commanderspellbook.com/combo/${combo.id}/`,
    prerequisites: [...lines(combo.notablePrerequisites), ...lines(combo.easyPrerequisites)],
    manaValue: combo.cards.reduce((s, n) => s + (cmc.get(saltKey(n)) ?? 0), 0),
    wins: comboWins(combo),
    ...(combo.bracketFrom !== null ? { bracketFrom: combo.bracketFrom } : {}),
    ...(combo.judgementFrom !== null ? { judgementFrom: combo.judgementFrom } : {}),
    ...(combo.zones.some((z) => z) ? { zones: combo.zones } : {}),
    ...(combo.manaNeeded ? { manaNeeded: combo.manaNeeded } : {}),
    // The cards whose entering starts the combo (rating version 5), so the simulator knows it can blink them.
    ...(reenters.length > 0 ? { reenters } : {}),
    ...(combo.exiledBy.some((e) => e) ? { exiledBy: combo.exiledBy } : {}),
  };
}

// ---- Bracket ------------------------------------------------------------------------------------------------------

const comboName = (c: SaltCombo) => comboPiecesText(c);
const ratingLine = (c: SaltCombo) => `${comboName(c)}: ${comboRating(c) ?? "no Spellbook rating"}`;
/** A combo bracket 4 doesn't allow either (it denies lands, for example). Only ruled out: a judgement call there stays 4. */
const onlyIn5 = (c: SaltCombo) => (c.judgementFrom ?? c.bracketFrom ?? 0) >= 5;

/** The first three lines, then "and <k> more …" (only when the third isn't the last). */
function atMostThree(combos: SaltCombo[], line: (c: SaltCombo) => string, more: string): string[] {
  const shown = combos.slice(0, 3).map(line);
  if (combos.length > 3) shown.push(`and ${combos.length - 3} more ${more}`);
  return shown;
}

interface BracketPlan {
  bracket: number;
  /** The lines of the rules that reached it, strongest first. */
  why: string[];
}

const listed = (n: number, one: string, many: string, names: string[]) => `${n} ${n === 1 ? one : many}: ${names.join(", ")}`;

/**
 * The deck's bracket by the brackets of 14 Dec 2026 (rating version 7), between 2 and 5: 1-3 Game Changers make 3, 4-6
 * make 4, 7 or more 5; a Game Changer from the fast mana category makes 4, four of them 5; a two-card combo that counts
 * ([comboCounts]) makes 4, or 5 when Commander Spellbook rules it out of bracket 4 too; mass land denial 5; two or more extra-turn cards 4. Bracket 1 is a deck's theme, not its
 * cards, so it is never estimated.
 */
function bracketOf(all: SaltCombo[], gameChangers: string[], fastManaGc: string[], mld: string[], extraTurns: string[]): BracketPlan {
  const b = RATING.bracket;
  const reasons: { level: number; lines: string[] }[] = [];
  const reason = (level: number, ...lines: string[]) => reasons.push({ level, lines });
  const gc = gameChangers.length;
  if (gc > 0) reason(gc >= b.gcFor5 ? 5 : gc >= b.gcFor4 ? 4 : 3, listed(gc, "Game Changer", "Game Changers", gameChangers));
  if (fastManaGc.length > 0) {
    reason(fastManaGc.length >= b.fastManaGcFor5 ? 5 : 4, listed(fastManaGc.length, "fast mana Game Changer", "fast mana Game Changers", fastManaGc));
  }
  const counted = all.filter((c) => c.counts);
  for (const [level, combos] of [[5, counted.filter(onlyIn5)], [4, counted.filter((c) => !onlyIn5(c))]] as const) {
    if (combos.length > 0) reason(level, ...atMostThree(combos, ratingLine, "two-card combos"));
  }
  if (mld.length > 0) reason(5, `Mass land denial: ${mld.join(", ")}`);
  if (extraTurns.length >= b.extraTurnsFor4) reason(4, listed(extraTurns.length, "extra-turn card", "extra-turn cards", extraTurns));
  const bracket = Math.min(5, Math.max(2, ...reasons.map((r) => r.level)));
  if (bracket < 3) return { bracket, why: ["No Game Changers or two-card combos"] };
  // Strongest first; equal ones in the order above (a stable sort).
  const why = [...reasons].sort((x, y) => y.level - x.level).flatMap((r) => r.lines);
  return { bracket, why };
}

// ---- Salt ---------------------------------------------------------------------------------------------------------

/** The basic lands by name, for pages whose cards have no Scryfall type line (Archidekt's "Land" only). */
const BASIC_NAMES = new Set(["Plains", "Island", "Swamp", "Mountain", "Forest", "Wastes"].flatMap((n) => [n, `Snow-Covered ${n}`]));

/** A deck's salt (Archidekt's "Salt sum"): the total, its level and the saltiest cards. */
export interface SaltSum {
  /** Σ copies × salt over every card of the deck, lands and commander included; null when no card has a score. */
  total: number | null;
  /** "Mild", "Moderate" or "High" (saltIntensity); null without a total. */
  level: string | null;
  /** Up to 5 cards with a score, highest first (basic lands left out). */
  saltiest: { name: string; salt: number }[];
}

/**
 * The salt of [cards] with [facts]: every card counts its copies × its salt (lands, basic lands and the commander
 * included; a card without a score adds nothing), and null when no card has a score.
 */
export function saltSumOf(cards: StatsCard[], facts: Map<string, CardFact>): SaltSum {
  let total: number | null = null;
  const rated: { name: string; salt: number }[] = [];
  for (const c of cards) {
    const s = factOf(c, facts).salt;
    if (s === null) continue;
    total = (total ?? 0) + c.quantity * s;
    if (!isBasic(c) && !BASIC_NAMES.has(c.name)) rated.push({ name: c.name, salt: s });
  }
  if (total === null) return { total: null, level: null, saltiest: [] };
  const rounded = round1(total);
  const saltiest = rated.sort((a, b) => b.salt - a.salt || (a.name < b.name ? -1 : a.name > b.name ? 1 : 0)).slice(0, 5);
  return { total: rounded, level: saltIntensity(rounded), saltiest };
}

/** The app's salt labels: "Mild" below 30, "Moderate" below 45, else "High" (null: no total). */
export function saltIntensity(total: number | null): string | null {
  if (total === null) return null;
  const t = RATING.salt;
  return total < t.mild ? "Mild" : total < t.high ? "Moderate" : "High";
}

// ---- The list key -------------------------------------------------------------------------------------------------

/** A short stable fingerprint of a deck's list (its cards with quantities, sorted), for "rate this list". */
export function ratingListKey(cards: StatsCard[]): string {
  const text = cards
    .map((c) => `${c.quantity} ${saltKey(c.name).replace(/\s+/g, " ")}${c.commander ? "*" : ""}`)
    .sort()
    .join("\n");
  let h = 0x811c9dc5;
  for (let i = 0; i < text.length; i++) {
    h ^= text.charCodeAt(i);
    h = Math.imul(h, 0x01000193) >>> 0;
  }
  return h.toString(16).padStart(8, "0");
}

// ---- The rating ---------------------------------------------------------------------------------------------------

/** The deck's rating as the app's SaltCard, with the website's own fields (source, bracket, salt…). */
export function rateDeck(cards: StatsCard[], facts: Map<string, CardFact>, combos: SpellbookCombo[], identity: string | null): SaltCard {
  void identity; // Kept for the caller's sake: the axes were the only thing that needed it.
  const nameOf = (c: StatsCard) => c.name;
  const tagged = (tag: string) => cards.filter((c) => has(c, tag, facts)).map(nameOf);

  const gameChangers = cards.filter((c) => factOf(c, facts).gameChanger).map(nameOf).sort();
  const extraTurns = tagged("extra-turn");
  const massLandDenial = cards.filter((c) => mldCopy(c, facts)).map(nameOf);
  const tutors = cards.filter((c) => tutorCopy(c, facts)).map(nameOf);
  const fastMana = cards.filter((c) => fastManaCopy(c, facts)).map(nameOf);

  const copies = (tag: string, keep: (c: StatsCard) => boolean = () => true) =>
    cards.filter((c) => keep(c) && has(c, tag, facts)).reduce((s, c) => s + c.quantity, 0);
  const counters = copies("counterspell");
  const spotRemoval = copies("removal", (c) => !has(c, "sweeper", facts));
  const boardWipes = copies("sweeper");
  const extraTurnCopies = copies("extra-turn");
  const mldCopies = cards.filter((c) => mldCopy(c, facts)).reduce((s, c) => s + c.quantity, 0);
  const tutorCopies = cards.filter((c) => tutorCopy(c, facts)).reduce((s, c) => s + c.quantity, 0);
  const fastManaCopies = cards.filter((c) => fastManaCopy(c, facts)).reduce((s, c) => s + c.quantity, 0);

  const cmc = new Map<string, number>();
  for (const c of cards) {
    const k = saltKey(c.name);
    if (!cmc.has(k)) cmc.set(k, c.cmc);
  }
  // Those that count first, then the strictest verdict, then the fewest pieces, then as Commander Spellbook listed them.
  const all = combos
    .map((c, i) => ({ c: saltCombo(c, cmc), i }))
    .sort(
      (x, y) =>
        Number(y.c.counts) - Number(x.c.counts) || comboStrength(y.c) - comboStrength(x.c) || comboPieces(x.c) - comboPieces(y.c) || x.i - y.i,
    )
    .map((x) => x.c);
  const twoCardCombos = all.filter((c) => c.counts).map((c) => c.cards);
  const earlyCombos = all.filter((c) => c.bracketFrom != null && c.bracketFrom >= 4 && c.judgementFrom == null).map((c) => c.cards);
  const winningTwo = all.filter((c) => c.counts && c.wins === true);

  const fastManaGc = cards.filter((c) => factOf(c, facts).gameChanger && has(c, GC_FAST_MANA_TAG, facts)).map(nameOf).sort();
  const { bracket, why } = bracketOf(all, gameChangers, fastManaGc, massLandDenial, extraTurns);

  const effects: Record<string, number> = {};
  const put = (key: string, n: number) => {
    if (n > 0) effects[key] = n;
  };
  put("fastmana", fastManaCopies);
  put("tutors", tutorCopies);
  put("counters", counters);
  put("spotRemoval", spotRemoval);
  put("boardWipes", boardWipes);
  put("extraTurns", extraTurnCopies);
  put("mld", mldCopies);
  put("combos", winningTwo.length);

  const salt = saltSumOf(cards, facts);

  return {
    version: SALT_CARD_VERSION,
    gameChangers,
    twoCardCombos,
    earlyCombos,
    extraTurns,
    massLandDenial,
    axes: {},
    notes: [],
    playStyle: null,
    saltIntensity: salt.level,
    saltDriver: salt.saltiest[0]?.name ?? null,
    manaFixing: null,
    onCurve: null,
    manaQuality: null,
    effects,
    wincons: [],
    tutors,
    fastMana,
    combos: all,
    source: "app",
    bracket,
    bracketWhy: why,
    salt: salt.total,
    saltiest: salt.saltiest,
    listKey: ratingListKey(cards),
    ratingVersion: RATING_VERSION,
  };
}
