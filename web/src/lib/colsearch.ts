// The collection's search box with Scryfall's search words (app 1.133, CollectionSearch.kt): text with :, <, >, = or !
// is read by cardquery (as the decks' search is), with is:foil, is:nonfoil and is:etched about the copy and eur about
// the copy's price. Rules text, mana cost, power, toughness and loyalty come from /api/cards/text; terms only Scryfall
// knows (otag:, art:, f:…) are looked up there one term at a time through /api/cards/query. Runs in the browser.
import type { CollRow } from "./collview";
import type { QueryCard } from "./cardquery";

/** Up to this many different cards, a term is checked against their names; above, it's searched alone. */
export const MAX_NAMES = 250;

/** What the search needs from a printing beyond the collection row (deckdetails' DeckInfo, short keys). */
export interface CardText {
  /** Rules text, faces joined with FACE_BREAK. */
  o: string | null;
  /** Mana cost. */
  m: string;
  /** Power/toughness of the front face. */
  pt: string | null;
  /** Starting loyalty. */
  l: string | null;
}

/** deckstats' FACE_BREAK: between the faces' rules text. */
const FACE_BREAK = "\n//\n";

const letters = (s: string | undefined): string[] => [...(s ?? "")];

/** A collection row as the search sees it; with [textWanted], a card without its [text] yet has textKnown false. */
export function collQueryCard(r: CollRow, text: CardText | undefined, textWanted = false): QueryCard {
  const info = r.info;
  const typeLine = info?.t ?? "";
  const oracle = (text?.o ?? "").split(FACE_BREAK).join("\n");
  const pt = text?.pt?.split("/");
  const front = typeLine.split(" // ")[0];
  return {
    name: r.card.name,
    typeLine,
    oracleText: oracle,
    manaCost: text?.m ?? "",
    mv: info?.v ?? 0,
    colors: letters(info?.c),
    colorIdentity: letters(info?.i),
    power: pt?.[0]?.trim() || null,
    toughness: pt?.[1]?.trim() || null,
    loyalty: text?.l?.trim() || null,
    rarity: r.card.rarity || null,
    setCode: r.card.setCode,
    // Could lead a Commander deck: a legendary creature, or a card that says so.
    commander: (front.includes("Legendary") && front.includes("Creature")) || oracle.includes("can be your commander"),
    gameChanger: info?.g ?? false,
    priceEur: r.unitEur,
    category: "",
    finish: r.finish === "NONFOIL" ? "nonfoil" : r.finish === "ETCHED" ? "etched" : "foil",
    // While the text is on its way, o:, m:, pow:… ask Scryfall for this card instead.
    textKnown: textWanted ? text !== undefined : undefined,
  };
}

/** Where the browser keeps the card text it fetched, so a later visit doesn't download it again. */
const TEXTS_KEY = "mtgtrader.cardtext.v1";

/** The card text kept in this browser; empty when none (or on the server). */
export function readCardTexts(): Record<string, CardText> {
  if (typeof window === "undefined") return {};
  try {
    const raw = window.localStorage.getItem(TEXTS_KEY);
    return raw ? (JSON.parse(raw) as Record<string, CardText>) : {};
  } catch {
    return {};
  }
}

/** Keeps the card text in this browser (silently skipped when storage is full or off). */
export function keepCardTexts(texts: Record<string, CardText>): void {
  try {
    window.localStorage.setItem(TEXTS_KEY, JSON.stringify(texts));
  } catch {
    // Storage full or blocked: the text is fetched again next time.
  }
}
