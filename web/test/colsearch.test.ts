import { describe, expect, it } from "vitest";
import { isQueryError, matches, parseQuery } from "@/lib/cardquery";
import { collQueryCard, type CardText } from "@/lib/colsearch";
import type { CollRow } from "@/lib/collview";
import type { Finish } from "@/lib/pricing";

// The collection's search box with Scryfall's words (app 1.133): rows read as cards, with the copy's finish and price.

function row(uid: string, name: string, finish: Finish, unitEur: number, info: CollRow["info"]): CollRow {
  return {
    uid,
    card: { scryfallId: uid, name, setCode: "c21", setName: "Commander 2021", collectorNumber: "1", rarity: "rare", imageUrl: null, cardmarketId: 1, fallbackEur: 1, fallbackEurFoil: null, hasNonFoil: true, hasFoil: true, foilType: null, hasEtched: false, flavorName: null, cardmarketFoilId: null },
    finish, condition: "NM", language: "EN", quantity: 1, addedAt: 0, binder: null, notes: null, purchasePrice: null, paidTyped: null, paidCurrency: null,
    signed: false, altered: false, unitEur, cmEur: unitEur, approx: false, condNote: null, changeEur: null, changePct: null,
    srcEur: { cardmarket: unitEur, tcgplayer: null, cardkingdom: null, ckPays: null }, info,
  };
}
const info = (t: string, c: string, v: number, g = false): CollRow["info"] => ({ c, i: c, t, v, r: null, d: "2021-04-23", g, l: "normal" });

const atraxa = row("a", "Atraxa, Praetors' Voice", "FOIL", 30, info("Legendary Creature — Phyrexian Angel Horror", "WUBG", 4, false));
const solRing = row("s", "Sol Ring", "NONFOIL", 1.5, info("Artifact", "", 1, true));
const goblin = row("g", "Goblin Guide", "ETCHED", 3, info("Creature — Goblin Scout", "R", 1));
const texts: Record<string, CardText> = {
  a: { o: "Flying, vigilance, deathtouch, lifelink\nAt the beginning of your end step, proliferate.", m: "{G}{W}{U}{B}", pt: "4/4", l: null },
  s: { o: "{T}: Add {C}{C}.", m: "{1}", pt: null, l: null },
  g: { o: "Haste", m: "{R}", pt: "2/2", l: null },
};
const rows = [atraxa, solRing, goblin];

function run(q: string): string[] {
  const p = parseQuery(q, { copies: true });
  if (isQueryError(p)) throw new Error(p.error);
  return rows.filter((r) => matches(p, collQueryCard(r, texts[r.uid]))).map((r) => r.card.name);
}

describe("collection search with Scryfall's words", () => {
  it("reads type, colour and mana value from the card details", () => {
    expect(run("t:creature mv<=1")).toEqual(["Goblin Guide"]);
    expect(run("c:g")).toEqual(["Atraxa, Praetors' Voice"]);
  });
  it("reads rules text, mana cost and power", () => {
    expect(run("o:proliferate")).toEqual(["Atraxa, Praetors' Voice"]);
    expect(run("m:{C}")).toEqual([]);
    expect(run("o:{C}")).toEqual(["Sol Ring"]);
    expect(run("pow>=4")).toEqual(["Atraxa, Praetors' Voice"]);
  });
  it("asks about the copy's finish and price", () => {
    expect(run("is:foil")).toEqual(["Atraxa, Praetors' Voice", "Goblin Guide"]);
    expect(run("is:etched")).toEqual(["Goblin Guide"]);
    expect(run("is:nonfoil")).toEqual(["Sol Ring"]);
    expect(run("eur>2")).toEqual(["Atraxa, Praetors' Voice", "Goblin Guide"]);
  });
  it("knows commanders and Game Changers", () => {
    expect(run("is:commander")).toEqual(["Atraxa, Praetors' Voice"]);
    expect(run("is:gamechanger")).toEqual(["Sol Ring"]);
  });
  it("marks a card without its text only while text is wanted", () => {
    expect(collQueryCard(goblin, undefined, true).textKnown).toBe(false);
    expect(collQueryCard(goblin, texts.g, true).textKnown).toBe(true);
    expect(collQueryCard(goblin, undefined).textKnown).toBeUndefined();
  });
  it("matches o: once the rules text is there", () => {
    const p = parseQuery("o:haste", { copies: true });
    if (isQueryError(p)) throw new Error(p.error);
    expect(matches(p, collQueryCard(goblin, undefined))).toBe(false);
    expect(matches(p, collQueryCard(goblin, texts.g))).toBe(true);
  });
});
