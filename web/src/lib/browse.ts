// Browse cards (/cards): the filters turned into one Scryfall search, shared by the page and the server route.
// The app's BrowseQuery.kt builds the same search; test/browse.test.ts and the app's BrowseQueryTest check both.
import { parseAmount, type Currency } from "./money";
import type { CardRef } from "./syncfile";

export type ColorMode = "includes" | "exactly" | "identity";
export type BrowseOrder = "name" | "eur" | "cmc" | "edhrec" | "released";
export type OwnedFilter = "" | "yes" | "no";

export interface BrowseFilters {
  text: string;
  /** Any of W U B R G C. */
  colors: string[];
  colorMode: ColorMode;
  /** "", or a Scryfall type word (creature, instant, …, "legendary creature"). */
  type: string;
  /** "", "0"…"6", or "7" for 7 and more. */
  mv: string;
  rarity: string;
  /** A set code ("mh3"), as typed. */
  set: string;
  /** "", or a Scryfall format (commander, modern, …). */
  format: string;
  /** Highest price in the account's currency, as typed ("" for no limit); the website turns it into euros. */
  maxPrice: string;
  owned: OwnedFilter;
  order: BrowseOrder;
  /** Highest, last or newest first (since 1.132); picking an order sets its usual direction (orderDir). */
  desc: boolean;
}

export const NO_FILTERS: BrowseFilters = {
  text: "",
  colors: [],
  colorMode: "includes",
  type: "",
  mv: "",
  rarity: "",
  set: "",
  format: "",
  maxPrice: "",
  owned: "",
  order: "name",
  desc: false,
};

export const TYPES = ["creature", "legendary creature", "instant", "sorcery", "artifact", "enchantment", "planeswalker", "land", "battle"];
export const RARITIES = ["common", "uncommon", "rare", "mythic"];
export const FORMATS = ["commander", "standard", "pioneer", "modern", "legacy", "vintage", "pauper", "brawl"];
export const ORDERS: { key: BrowseOrder; label: string }[] = [
  { key: "name", label: "Name" },
  { key: "eur", label: "Price" },
  { key: "cmc", label: "Mana value" },
  { key: "edhrec", label: "Popularity (EDHREC)" },
  { key: "released", label: "Newest" },
];

/** Typed text that already uses Scryfall's search words (t:, o:, mv<=3, !"Name", …) goes to Scryfall as it is. */
const SYNTAX = /[:<>=!]/;

/** One word or "a quoted phrase" of plain text: in the name or in the rules text. */
function plainPart(w: string): string {
  const v = w.replace(/^"|"$/g, "").replace(/["\\]/g, "");
  if (!v) return "";
  const q = /\s/.test(v) ? `"${v}"` : v;
  return `(name:${q} or o:${q})`;
}

/** The Scryfall search for [f] (without the sort order); "" when nothing is asked for. */
export function browseQuery(f: BrowseFilters): string {
  const parts: string[] = [];
  const text = f.text.trim().slice(0, 300);
  if (text) {
    if (SYNTAX.test(text)) parts.push(`(${text})`);
    else for (const w of text.match(/"[^"]*"|\S+/g) ?? []) {
      const p = plainPart(w);
      if (p) parts.push(p);
    }
  }
  // In WUBRG order, whatever order they were picked in.
  const colors = [..."WUBRGC"].filter((c) => f.colors.includes(c));
  if (colors.length) {
    // Colourless only makes sense on its own.
    const c = colors.join("").toLowerCase();
    if (colors.includes("C")) parts.push(f.colorMode === "identity" ? "id:c" : "c:c");
    else parts.push(f.colorMode === "identity" ? `id<=${c}` : f.colorMode === "exactly" ? `c=${c}` : `c>=${c}`);
  }
  if (f.type && TYPES.includes(f.type)) parts.push(f.type.split(" ").map((t) => `t:${t}`).join(" "));
  if (/^[0-7]$/.test(f.mv)) parts.push(f.mv === "7" ? "mv>=7" : `mv=${f.mv}`);
  if (RARITIES.includes(f.rarity)) parts.push(`r:${f.rarity}`);
  const set = f.set.trim().toLowerCase();
  if (/^[a-z0-9]{2,6}$/.test(set)) parts.push(`s:${set}`);
  if (FORMATS.includes(f.format)) parts.push(`f:${f.format}`);
  return parts.join(" ");
}

/** The highest price asked for, in the account's currency; null for no limit (or no number). */
export function browseMax(f: BrowseFilters): number | null {
  const n = parseAmount(f.maxPrice);
  return Number.isFinite(n) && n >= 0 ? n : null;
}

/** [q] with a highest price of [max] in a currency of which one euro buys [perEuro] (Scryfall's prices are euros). */
export function withMax(q: string, max: number | null, perEuro: number): string {
  if (max === null) return q;
  return `${q} eur<=${Math.round((max / (perEuro || 1)) * 100) / 100}`.trim();
}

/**
 * Plain search words: the cards whose name has every word come first (Scryfall can't rank, and "sol ring" also finds
 * cards that only mention "sol" in their text), each group in the order given. Text with Scryfall's own words is left as it is.
 */
export function nameFirst<T>(cards: T[], text: string, nameOf: (c: T) => string): T[] {
  const t = text.trim().toLowerCase();
  if (!t || SYNTAX.test(t)) return cards;
  const words = (t.match(/"[^"]*"|\S+/g) ?? []).map((w) => w.replace(/"/g, "")).filter(Boolean);
  const hit = (c: T) => words.every((w) => nameOf(c).toLowerCase().includes(w));
  return [...cards.filter(hit), ...cards.filter((c) => !hit(c))];
}

/** Scryfall's sort direction for each order: cheapest, lowest mana value, most popular and newest first. */
export function orderDir(o: BrowseOrder): "asc" | "desc" {
  return o === "released" ? "desc" : "asc";
}

/** [f] sorted by [o] in its usual direction (the app's BrowseFilters.sortedBy). */
export function sortedBy(f: BrowseFilters, o: BrowseOrder): BrowseFilters {
  return { ...f, order: o, desc: orderDir(o) === "desc" };
}

/** One card in the results (one printing per card name: Scryfall's own pick). */
export interface BrowseCard {
  card: CardRef;
  typeLine: string;
  manaCost: string | null;
  cmc: number;
  /** Copies in your collection, any printing. */
  owned: number;
  wished: boolean;
}

/**
 * One card as the server sends it (2026-12-05, to keep Vercel's transfer low: about 40% of the named form):
 * [id, name, set, set name, number, rarity, Cardmarket id, eur, eur foil, flags, type line, mana cost, mana value,
 * owned, foil type]; flags: 1 non-foil, 2 foil, 4 etched, 8 on the wishlist. The picture's address is rebuilt from
 * the id (Scryfall's front image, the same picture the search gives).
 */
export type BrowseRow = [string, string, string, string, string, string, number | null, number | null, number | null, number, string, string | null, number, number, string | null];

export const imageOf = (id: string): string => `https://cards.scryfall.io/normal/front/${id[0]}/${id[1]}/${id}.jpg`;

export function toRow(c: BrowseCard): BrowseRow {
  const r = c.card;
  const flags = (r.hasNonFoil ? 1 : 0) | (r.hasFoil ? 2 : 0) | (r.hasEtched ? 4 : 0) | (c.wished ? 8 : 0);
  return [r.scryfallId, r.name, r.setCode, r.setName, r.collectorNumber, r.rarity, r.cardmarketId, r.fallbackEur, r.fallbackEurFoil, flags, c.typeLine, c.manaCost, c.cmc, c.owned, r.foilType];
}

export function fromRow(x: BrowseRow): BrowseCard {
  const [id, name, setCode, setName, collectorNumber, rarity, cardmarketId, eur, eurFoil, flags, typeLine, manaCost, cmc, owned, foilType] = x;
  return {
    card: {
      scryfallId: id,
      name,
      setCode,
      setName,
      collectorNumber,
      rarity,
      imageUrl: imageOf(id),
      cardmarketId,
      fallbackEur: eur,
      fallbackEurFoil: eurFoil,
      hasNonFoil: (flags & 1) !== 0,
      hasFoil: (flags & 2) !== 0,
      foilType,
      hasEtched: (flags & 4) !== 0,
      flavorName: null,
      cardmarketFoilId: null,
    },
    typeLine,
    manaCost,
    cmc,
    owned,
    wished: (flags & 8) !== 0,
  };
}

export interface BrowseDeck {
  id: number;
  name: string;
  local: boolean;
}

export interface BrowseResult {
  /** The cards in the compact form (fromRow). */
  rows: BrowseRow[];
  /** Scryfall's count of matching cards (before the owned filter). */
  total: number;
  /** The Scryfall page to ask for next, or null at the end. */
  next: number | null;
  currency: Currency;
  perEuro: number;
  readOnly: boolean;
  decks: BrowseDeck[];
}
