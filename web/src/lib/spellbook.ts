// Commander Spellbook (backend.commanderspellbook.com), for a deck's local rating: the combos whose cards are all in the
// list (find-my-combos) and the brackets each of them is allowed in (estimate-bracket). Only the fields the rating and
// the rule-zero card need are kept.
const BASE = "https://backend.commanderspellbook.com";
const USER_AGENT = "MTGTrader/1.0 (+https://mtgtrader.vercel.app)";

/** One combo Commander Spellbook found in the deck. */
export interface SpellbookCombo {
  id: string;
  /** Its cards' names, in the order the combo lists them. */
  cards: string[];
  /**
   * Where each card must be when the combo starts, one entry per card of cards and in the same order: its zone codes
   * joined ("H" hand, "B" battlefield, "C" command zone, "G" graveyard, "L" library, "E" exile), so "HB" means either.
   */
  zones: string[];
  /**
   * The pieces it needs besides its cards, as Commander Spellbook names them ("Man-Land that Enters Untapped"): one
   * entry per piece, so a template needed twice is listed twice.
   */
  templates: string[];
  /** What it produces, as Commander Spellbook names it ("Win the game", "Infinite lifeloss"…). */
  features: string[];
  notablePrerequisites: string;
  easyPrerequisites: string;
  /**
   * The lowest bracket Commander Spellbook allows the combo in without reserve (1 when it has nothing against it, 6 when
   * no bracket allows it); null when it didn't say. Since rating version 7.
   */
  bracketFrom: number | null;
  /** The lowest bracket it leaves to a judgement call, when that's below bracketFrom; else null. Since rating version 7. */
  judgementFrom: number | null;
  /** The mana the whole combo needs, as Commander Spellbook writes it ("{4}{W}"); empty when it needs none. */
  manaNeeded: string;
  /** The combo's steps as Commander Spellbook writes them, usually one step per line. */
  steps: string;
  /**
   * The card each card has to be exiled by, one entry per card of cards and in the same order ("Isochron Scepter"),
   * or "" when it doesn't need exiling.
   */
  exiledBy: string[];
  salt: number | null;
}

type J = Record<string, unknown>;
const obj = (v: unknown): J => (v && typeof v === "object" && !Array.isArray(v) ? (v as J) : {});
const list = (v: unknown): unknown[] => (Array.isArray(v) ? v : []);
const str = (v: unknown): string => (typeof v === "string" ? v : "");
const num = (v: unknown): number | null => (typeof v === "number" && Number.isFinite(v) ? v : null);

// A use's exile state when the combo needs that card in exile: "exiled by Isochron Scepter" (or "exiled with").
const EXILED_BY = /^exiled (?:by|with) (.+?)\.?$/i;

/** The card a use's exile state names, or "" when it names none. */
const exiledByOf = (v: unknown): string => (EXILED_BY.exec(str(v).trim())?.[1] ?? "").trim();

/** The brackets a combo is allowed in, as SpellbookCombo keeps them. */
export type ComboVerdict = Pick<SpellbookCombo, "bracketFrom" | "judgementFrom">;

/** The brackets (1 to 5) in a list, or null when it isn't a list of brackets. */
function brackets(v: unknown): number[] | null {
  if (!Array.isArray(v)) return null;
  return v.every((b) => Number.isInteger(b) && b >= 1 && b <= 5) ? (v as number[]) : null;
}

/**
 * What an "estimate bracket" answer holds against each combo, by the combo's id: its reasons name the combos they're
 * about, the brackets those rule out and the brackets they leave to a judgement call. A combo that isn't in it is fine in
 * every bracket. null when the answer no longer looks like that.
 */
export function parseVerdicts(body: unknown): Map<string, ComboVerdict> | null {
  const reasons = obj(body).reasons;
  if (!Array.isArray(reasons)) return null;
  const no = new Map<string, Set<number>>();
  const maybe = new Map<string, Set<number>>();
  for (const v of reasons) {
    const r = obj(v);
    const out = brackets(r.notAllowed);
    const judged = brackets(r.judgementCall);
    if (!out || !judged || !Array.isArray(r.variants)) return null;
    for (const id of r.variants.map(str)) {
      if (!id) return null;
      no.set(id, new Set([...(no.get(id) ?? []), ...out]));
      maybe.set(id, new Set([...(maybe.get(id) ?? []), ...judged]));
    }
  }
  const verdicts = new Map<string, ComboVerdict>();
  for (const [id, out] of no) {
    const judged = maybe.get(id)!;
    // One above the highest bracket with anything against it.
    const bracketFrom = Math.max(0, ...out, ...judged) + 1;
    // A judgement call only where nothing else rules the bracket out.
    const calls = [...judged].filter((b) => !out.has(b));
    verdicts.set(id, { bracketFrom, judgementFrom: calls.length > 0 ? Math.min(...calls) : null });
  }
  return verdicts;
}

/**
 * The variants of a "find my combos" answer mapped to SpellbookCombo, with what [verdicts] (parseVerdicts) says of each;
 * without them the brackets stay unknown.
 */
export function parseCombos(body: unknown, verdicts: Map<string, ComboVerdict> | null = null): SpellbookCombo[] {
  const included = list(obj(obj(body).results).included);
  return included.map((v) => {
    const c = obj(v);
    return {
      id: str(c.id),
      cards: list(c.uses).map((u) => str(obj(obj(u).card).name)),
      zones: list(c.uses).map((u) => list(obj(u).zoneLocations).map((z) => str(z)).join("")),
      templates: list(c.requires).flatMap((r) => {
        const name = str(obj(obj(r).template).name);
        const n = num(obj(r).quantity) ?? 1;
        return name ? Array.from({ length: Math.max(1, Math.round(n)) }, () => name) : [];
      }),
      features: list(c.produces).map((p) => str(obj(obj(p).feature).name)),
      notablePrerequisites: str(c.notablePrerequisites),
      easyPrerequisites: str(c.easyPrerequisites),
      ...(verdicts === null ? { bracketFrom: null, judgementFrom: null } : (verdicts.get(str(c.id)) ?? { bracketFrom: 1, judgementFrom: null })),
      manaNeeded: str(c.manaNeeded),
      steps: str(c.description),
      exiledBy: list(c.uses).map((u) => exiledByOf(obj(u).exileCardState)),
      salt: num(c.salt),
    };
  });
}

/** A card's names to look for in the steps, lowercased: its full name, its front face and that face before a comma. */
function stepNames(card: string): string[] {
  const full = card.toLowerCase();
  const front = full.split(" // ")[0] ?? full;
  const short = front.split(", ")[0] ?? front;
  return [...new Set([full, front, short])].filter((n) => n.length >= 3);
}

/** Whether a step says the card enters ("Ondu Spiritdancer enters", "Kiki-Jiki's ETB", "Kiki-Jiki ETB"). */
const saysEnters = (line: string, name: string) =>
  line.includes(`${name} enters`) || line.includes(`${name}'s etb`) || line.includes(`${name} etb`);

/**
 * The combo's cards whose entering (not casting) starts it, so making them leave and enter again (blinking) also
 * works: only cards that must start off the battlefield (their zones have no "B"), and only when a step says they
 * enter.
 */
export function reentering(cards: string[], zones: string[], steps: string): string[] {
  const lines = steps.toLowerCase().split(/\r?\n/);
  const out: string[] = [];
  cards.forEach((card, i) => {
    const zone = zones[i] ?? "";
    if (!zone || zone.includes("B")) return;
    const names = stepNames(card);
    const enters = names.some((n) => lines.some((l) => saysEnters(l, n)));
    // Casting it and then having it enter counts too, when the "it enters" shares its step or follows in the next.
    const cast = names.some((n) =>
      lines.some((l, j) => l.includes(`cast ${n}`) && (l.includes("it enters") || (lines[j + 1] ?? "").includes("it enters"))),
    );
    if (enters || cast) out.push(card);
  });
  return out;
}

/** Statuses that say the address or the question itself is no longer right, not that the service is down for a moment. */
const GONE = [400, 404, 405, 410, 422];

/**
 * The combos in a deck, each with the brackets it's allowed in: [commanders] are the commander names, [main] the rest with
 * their quantities. Throws when Commander Spellbook doesn't answer, or when its combos can't be read any more, so a deck
 * is never rated from half an answer. When only the brackets can't be read any more, the combos come without them (the
 * rating then uses its own rule). [note] hears how it went: null, or what was wrong.
 */
export async function findCombos(
  commanders: string[],
  main: { name: string; quantity: number }[],
  f: typeof fetch = fetch,
  note: (problem: string | null) => void = () => undefined,
): Promise<SpellbookCombo[]> {
  const body = JSON.stringify({
    commanders: commanders.map((name) => ({ card: name.trim() })),
    main: main.map((m) => ({ card: m.name.trim(), quantity: m.quantity })),
  });
  const ask = (path: string) =>
    f(`${BASE}/${path}`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json", "User-Agent": USER_AGENT },
      body,
      signal: AbortSignal.timeout(20_000),
      cache: "no-store",
    });
  try {
    const [found, judged] = await Promise.all([ask("find-my-combos"), ask("estimate-bracket")]);
    if (!found.ok) throw new Error(`Commander Spellbook didn't answer (HTTP ${found.status}).`);
    if (!judged.ok && !GONE.includes(judged.status)) throw new Error(`Commander Spellbook didn't answer (HTTP ${judged.status}).`);
    const combos: unknown = await found.json();
    if (!Array.isArray(obj(obj(combos).results).included)) throw new Error("Commander Spellbook's answer changed: no list of combos.");
    const verdicts = judged.ok ? parseVerdicts(await judged.json()) : null;
    note(verdicts ? null : judged.ok ? "estimate-bracket: answer changed" : `estimate-bracket: HTTP ${judged.status}`);
    return parseCombos(combos, verdicts);
  } catch (e) {
    note(e instanceof Error ? e.message : String(e));
    throw e;
  }
}
