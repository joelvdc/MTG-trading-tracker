// Magic's Comprehensive Rules: Wizards' page links the current text file, which is parsed once and kept in a private
// Vercel Blob file (rules/comprules.json.gz) so the rules chat can quote it. The copy is used for a week; after that it
// is downloaded again and replaced (the nightly job does that, and a page asks for it when it is old). Server only.
import { gzipSync } from "node:zlib";
import { put } from "@vercel/blob";
import type { RulesZone } from "./airulesshared";
import { blobCache } from "./blobcache";
import { USER_AGENT } from "./config";

/** Wizards' page that links the current rules text file. */
export const RULES_PAGE = "https://magic.wizards.com/en/rules";

/** The private Blob file the parsed rules are kept in. */
export const RULES_BLOB = "rules/comprules.json.gz";

/** How long a kept copy is used before the file is downloaded again. */
export const RULES_TTL_MS = 7 * 86_400_000;

/** How much of the rules one answer may quote (about 7,500 words). */
export const MAX_PICK_CHARS = 30_000;

/** The parsed rules file: what the chat quotes, and where and when the copy came from. */
export interface CompRules {
  /** "November 6, 2026", as the file says it ("These rules are effective as of …"). */
  effective: string;
  /** The address the text file was downloaded from (a space in it written as %20). */
  url: string;
  /** When the copy was made (ms since 1970). */
  fetchedAt: number;
  /** Every rule in the file's order: its number ("603.6a") and its text, examples included. */
  rules: [number: string, text: string][];
  /** The numbered rules that only carry a name ("702.19", "Trample"): the keyword abilities and keyword actions. */
  headings: [number: string, title: string][];
  /** The glossary's terms and their definitions. */
  glossary: [term: string, text: string][];
}

/** One quoted rule: its number and its text. */
export interface RuleExcerpt {
  number: string;
  text: string;
}

/** The address of the rules text file in Wizards' page, or null when the page has none; a space becomes %20. */
export function findRulesUrl(html: string): string | null {
  const m = /https:\/\/media\.wizards\.com\/[^"'<>\n]+?\.txt/.exec(html);
  return m ? m[0].replace(/ /g, "%20") : null;
}

/** A rule line: "603.6a Enters-the-battlefield …", or a heading's "702.19. Trample" (its number then a dot). */
const RULE = /^(\d{3}\.\d+[a-z]?)(\.?) (.+)$/;
/** A section heading: "702. Keyword Abilities", "1. Game Concepts". */
const SECTION = /^(\d{3})\. (.+)$/;
/** A rule heading's text is a short name ("702.19. Trample"); a rule's own text is a sentence. */
const HEADING_MAX_CHARS = 60;
/** A name doesn't end like a sentence: closed by a stop, a bracket, a colon or a closing quote. */
const SENTENCE_END = /[.):\u201d]$/;

/** Where the rules themselves start: the contents list repeats the sections' names, so after the second "1. Game Concepts". */
function rulesStart(lines: string[]): number {
  const starts = lines.flatMap((l, i) => (l.trim() === "1. Game Concepts" ? [i] : []));
  return starts.length > 1 ? starts[1] : (starts[0] ?? -1);
}

/** The glossary's entries ([term, definition]) from the lines after [from], up to "Credits". */
function glossaryEntries(lines: string[], from: number): [string, string][] {
  const after = lines.slice(from + 1);
  const end = after.findIndex((l) => l.trim() === "Credits");
  const region = end < 0 ? after : after.slice(0, end);
  // A term line, its definition's line(s), then a blank line: one entry per block.
  const out: [string, string][] = [];
  let block: string[] = [];
  for (const line of [...region, ""]) {
    if (line.trim() !== "") {
      block.push(line.trim());
      continue;
    }
    if (block.length > 1) out.push([block[0], block.slice(1).join(" ")]);
    block = [];
  }
  return out;
}

/**
 * Parses the downloaded text file (UTF-8 with a BOM, Windows line ends): the date it is effective from, its rules with
 * their examples, the rule headings that name a keyword, and the glossary.
 */
export function parseCompRules(text: string, url: string, fetchedAt: number): CompRules {
  const lines = text.replace(/^\uFEFF/, "").split(/\r?\n/);
  const effective = lines.map((l) => /These rules are effective as of\s+(.+?)\.?\s*$/.exec(l)?.[1]).find((d) => d != null) ?? "";
  const start = rulesStart(lines);
  const glossaryAt = start < 0 ? -1 : lines.findIndex((l, i) => i > start && l.trim() === "Glossary");
  const rules: [string, string][] = [];
  const headings: [string, string][] = [];
  // A rule's text can run over several lines and carry examples: both go to the rule before them.
  let current: [string, string] | null = null;
  let last: [string, string] | null = null;
  let blank = false;
  const region = start < 0 ? [] : lines.slice(start + 1, glossaryAt < 0 ? undefined : glossaryAt);
  for (const raw of region) {
    const line = raw.trim();
    if (line === "") {
      blank = true;
      continue;
    }
    const rule = RULE.exec(line);
    if (rule) {
      current = [rule[1], rule[3].trim()];
      last = current;
      rules.push(current);
      // A heading is a number followed by a dot and a space, with no subrule's letter, and then a short name that isn't
      // a sentence ("702.19. Trample"); an ordinary rule ("100.1. These Magic rules apply …") is no heading.
      const name = current[1];
      if (rule[2] === "." && !/[a-z]$/.test(rule[1]) && name.length <= HEADING_MAX_CHARS && !SENTENCE_END.test(name)) headings.push([rule[1], name]);
      blank = false;
      continue;
    }
    if (SECTION.test(line)) {
      current = null;
      blank = false;
      continue;
    }
    // An example belongs to the rule before it, even over a blank line; other lines continue the rule's text.
    const target: [string, string] | null = line.startsWith("Example:") ? last : blank ? null : current;
    if (target) {
      target[1] = `${target[1]} ${line}`;
      current = target;
    }
    blank = false;
  }
  return { effective, url, fetchedAt, rules, headings, glossary: glossaryAt < 0 ? [] : glossaryEntries(lines, glossaryAt) };
}

/** The rules of one pack: "603.6" is the rule with its subrules, "603" a whole section, "510.1-510.4" a range. */
function rulesIn(cr: CompRules, pack: string): [string, string][] {
  const range = pack.split("-");
  if (range.length === 2) {
    const from = cr.rules.findIndex((r) => r[0] === range[0]);
    if (from < 0) return [];
    // The rules are in the file's order, so everything between the two numbers is the range — the last rule's own
    // subrules (510.4a…, and 603.10a for a "603.10" end) included, since they follow it there.
    const first = cr.rules.findIndex((r) => inPack(r[0], range[1]));
    if (first < from) return [];
    let to = first;
    while (to + 1 < cr.rules.length && inPack(cr.rules[to + 1][0], range[1])) to++;
    return cr.rules.slice(from, to + 1);
  }
  return cr.rules.filter((r) => inPack(r[0], pack));
}

/** Whether rule [number] is [pack] itself or one of its subrules (and not just a longer number starting the same). */
function inPack(number: string, pack: string): boolean {
  if (number === pack) return true;
  if (!number.startsWith(pack)) return false;
  const next = number.charAt(pack.length);
  return pack.includes(".") ? /[a-z]/.test(next) : next === ".";
}

/** The rules each place on the table needs, narrow enough that combat damage and the rest still fit beside them. */
const ZONE_PACKS: Record<RulesZone, string[]> = {
  none: [],
  battlefield: ["110.1-110.5", "403"],
  hand: ["402"],
  "stack-cast": ["405.1-405.6", "601.2", "608.2"],
  "stack-ability": ["405.1-405.6", "602.1-602.2", "603.1-603.3", "608.2"],
  entering: ["603.6a", "603.6b", "603.6d", "614.12", "614.1c"],
  leaving: ["603.6c", "603.10a"],
  dying: ["700.4", "603.6c", "603.10a"],
  graveyard: ["404"],
  exile: ["406"],
  library: ["401"],
  command: ["408", "903.3", "903.9"],
  attacking: ["508.1", "506.4", "510.1-510.4"],
  blocking: ["509.1", "509.2", "510.1-510.4"],
  facedown: ["708"],
};

/** The words in the cards' text or the question that make a pack of rules matter, and the packs they mean. */
const TOPIC_PACKS: { words: string[]; packs: string[] }[] = [
  { words: ["copy"], packs: ["707"] },
  { words: ["token"], packs: ["111"] },
  { words: ["counter"], packs: ["122"] },
  { words: ["gets +", "gets -", "becomes", "lose all abilities"], packs: ["613"] },
  { words: ["instead"], packs: ["614", "616"] },
  { words: ["prevent"], packs: ["615"] },
  { words: ["control"], packs: ["108.4"] },
  { words: ["commander"], packs: ["903"] },
  { words: ["can't"], packs: ["101.2"] },
  { words: ["sacrifice"], packs: ["701.21"] },
  { words: ["target"], packs: ["115.1-115.4", "608.2b"] },
];

/** The rules every answer rests on: what the game's rules do, priority, and the state-based actions. */
const ALWAYS_PACKS = ["101.1-101.4", "117.3", "117.4", "704.5"];

/** The pattern that finds [word] in [text] (already in lower case) as a whole word. */
function wordPattern(word: string): RegExp {
  const escaped = word.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  return new RegExp(`(^|[^a-z])${escaped}([^a-z]|$)`);
}

/** How much of the room the rules the AI asked for may take, so the rules every answer rests on still fit. */
export const MAX_ASKED_CHARS = 15_000;

/**
 * The rule numbers in [text] (the AI's first step, lib/airules.ts) that the kept copy has, each once, in the order
 * written and at most [max]: a number it doesn't have (made up, or a whole section like "614") is left out.
 */
export function askedRuleNumbers(cr: CompRules, text: string, max: number): string[] {
  const known = new Set(cr.rules.map((r) => r[0]));
  const out: string[] = [];
  for (const m of text.matchAll(/(?<![\d.])(\d{3}\.\d+[a-z]?)(?![\d])/g)) {
    if (out.length >= max) break;
    if (known.has(m[1]) && !out.includes(m[1])) out.push(m[1]);
  }
  return out;
}

/**
 * The rules to quote with a question, most useful first and at most [MAX_PICK_CHARS] characters: the rules the AI
 * asked for ([asked], each with its subrules, at most [MAX_ASKED_CHARS] of them), the keyword abilities and actions the
 * cards or the question name, the few rules every answer rests on, the rules of the places the cards are in, and the
 * rules the cards' own words bring in. Each rule once.
 */
export function pickRules(cr: CompRules, cards: string[], zones: RulesZone[], extraText: string, asked: string[] = []): RuleExcerpt[] {
  const out: RuleExcerpt[] = [];
  const seen = new Set<string>();
  let chars = 0;
  /** Adds [packs]' rules while they fit under [cap]; a rule too long for what is left is left out, a shorter one after it may still fit. */
  const add = (packs: string[], cap: number) => {
    for (const pack of packs) {
      for (const [number, rule] of rulesIn(cr, pack)) {
        if (seen.has(number)) continue;
        const size = number.length + rule.length + 1;
        if (chars + size > cap) continue;
        seen.add(number);
        chars += size;
        out.push({ number, text: rule });
      }
    }
  };
  // 0. The rules the AI named for this question (lib/airules.ts), first.
  add(asked, Math.min(MAX_ASKED_CHARS, MAX_PICK_CHARS));
  const text = [...cards, extraText].join("\n").toLowerCase();
  const packs: string[] = [];
  // 1. The keyword abilities (702) and keyword actions (701) whose name the cards' text or the question uses.
  for (const [number, title] of cr.headings) {
    if (!/^70[12]\./.test(number)) continue;
    if (wordPattern(title.toLowerCase()).test(text)) packs.push(number);
  }
  // 2. What every answer rests on, before the packs below can use up the answer's room.
  packs.push(...ALWAYS_PACKS);
  // 3. The rules of where the cards are.
  for (const zone of zones) packs.push(...ZONE_PACKS[zone]);
  // 4. The rules the cards' words and the situation bring in.
  for (const topic of TOPIC_PACKS) if (topic.words.some((w) => text.includes(w))) packs.push(...topic.packs);
  add(packs, MAX_PICK_CHARS);
  return out;
}

// Kept in memory, downloaded again only when it changed (lib/blobcache.ts).
const cache = blobCache<CompRules>(RULES_BLOB);

/** The kept copy as it is, with no download at all; null when there is none (what /api/health reports). */
export async function keptCompRules(): Promise<CompRules | null> {
  return cache.load();
}

/** Downloads [url] as text; an error when the site doesn't answer or answers something else. */
async function fetchText(fetchFn: typeof fetch, url: string): Promise<string> {
  const res = await fetchFn(url, { headers: { "User-Agent": USER_AGENT }, cache: "no-store", signal: AbortSignal.timeout(30_000) });
  if (!res.ok) throw new Error(`${url} answered ${res.status}.`);
  return res.text();
}

/** Keeps [cr] as the copy the rules chat quotes, replacing the one from the week before. */
async function save(cr: CompRules): Promise<void> {
  const body = gzipSync(Buffer.from(JSON.stringify(cr), "utf8"));
  const r = await put(RULES_BLOB, body, { access: "private", allowOverwrite: true, addRandomSuffix: false, contentType: "application/gzip" });
  cache.keep(cr, r.etag ?? null);
}

/**
 * The Comprehensive Rules to quote: the kept copy while it is younger than a week, and a fresh download otherwise (or
 * when there is none yet). A download that fails leaves the older copy in use; null when there is no copy at all.
 */
export async function loadCompRules(now = Date.now(), fetchFn: typeof fetch = fetch): Promise<CompRules | null> {
  const kept = await cache.load();
  if (kept && now - kept.fetchedAt < RULES_TTL_MS) return kept;
  try {
    const url = findRulesUrl(await fetchText(fetchFn, RULES_PAGE));
    if (!url) throw new Error("Wizards' rules page has no text file link.");
    // A file that isn't UTF-8 text would parse to nothing; that is caught here and the older copy stays.
    const parsed = parseCompRules(await fetchText(fetchFn, url), url, now);
    if (parsed.rules.length === 0) throw new Error(`${url} has no rules in it.`);
    // A copy that couldn't be kept is still used now; the next run tries to keep it again.
    await save(parsed).catch((e: unknown) => console.warn("Comprehensive Rules: couldn't keep the copy:", e instanceof Error ? e.message : e));
    return parsed;
  } catch (e) {
    console.warn("Comprehensive Rules: couldn't download a fresh copy:", e instanceof Error ? e.message : e);
    return kept ?? null;
  }
}
