import { describe, expect, it } from "vitest";
import { browseMax, browseQuery, fromRow, imageOf, nameFirst, NO_FILTERS, orderDir, sortedBy, toRow, withMax, type BrowseCard } from "../src/lib/browse";

const q = (change: Partial<typeof NO_FILTERS>) => browseQuery({ ...NO_FILTERS, ...change });

describe("the highest price", () => {
  it("is typed in the account's currency and asked for in euros", () => {
    const max = (maxPrice: string) => browseMax({ ...NO_FILTERS, maxPrice });
    expect(max("2,5")).toBe(2.5);
    expect(max("1.234")).toBe(1234);
    expect(max("")).toBeNull();
    expect(max("lots")).toBeNull();
    expect(withMax("r:mythic", 2.5, 1)).toBe("r:mythic eur<=2.5");
    expect(withMax("", 74.6, 7.46)).toBe("eur<=10");
    expect(withMax("r:mythic", null, 7.46)).toBe("r:mythic");
  });
});

describe("browseQuery", () => {
  it("is empty without a search or filter", () => {
    expect(q({})).toBe("");
    expect(q({ text: "   " })).toBe("");
  });
  it("looks for plain words in the name or the rules text", () => {
    expect(q({ text: "sol ring" })).toBe("(name:sol or o:sol) (name:ring or o:ring)");
    expect(q({ text: '"draw a card"' })).toBe('(name:"draw a card" or o:"draw a card")');
  });
  it("passes Scryfall's own search words as they are", () => {
    expect(q({ text: "t:dragon mv<=4" })).toBe("(t:dragon mv<=4)");
  });
  it("turns the filters into Scryfall words", () => {
    expect(q({ colors: ["U", "W"] })).toBe("c>=wu");
    expect(q({ colors: ["B", "G"], colorMode: "identity" })).toBe("id<=bg");
    expect(q({ colors: ["R"], colorMode: "exactly" })).toBe("c=r");
    expect(q({ colors: ["C", "R"] })).toBe("c:c");
    expect(q({ colors: ["C"], colorMode: "identity" })).toBe("id:c");
    expect(q({ type: "legendary creature" })).toBe("t:legendary t:creature");
    expect(q({ mv: "3" })).toBe("mv=3");
    expect(q({ mv: "7" })).toBe("mv>=7");
    expect(q({ rarity: "mythic", set: "MH3", format: "commander" })).toBe("r:mythic s:mh3 f:commander");
  });
  it("leaves out filters it can't read", () => {
    expect(q({ type: "goblin", mv: "9", rarity: "x", set: "a b", format: "chess" })).toBe("");
  });
  it("sorts newest first and everything else from the bottom", () => {
    expect(orderDir("released")).toBe("desc");
    expect(orderDir("eur")).toBe("asc");
  });
  it("picks an order's usual direction, which can be turned round", () => {
    expect(sortedBy(NO_FILTERS, "released")).toMatchObject({ order: "released", desc: true });
    expect(sortedBy({ ...NO_FILTERS, desc: true }, "eur")).toMatchObject({ order: "eur", desc: false });
    expect(NO_FILTERS.desc).toBe(false);
  });
});

describe("nameFirst", () => {
  const names = ["City of Solitude", "Sol Ring", "Solemn Offering", "Sol Talisman"];
  it("puts the cards whose name has every word first", () => {
    expect(nameFirst(names, "sol ring", (n) => n)).toEqual(["Sol Ring", "Solemn Offering", "City of Solitude", "Sol Talisman"]);
  });
  it("leaves Scryfall searches and empty text as they are", () => {
    expect(nameFirst(names, "t:artifact ring", (n) => n)).toEqual(names);
    expect(nameFirst(names, "", (n) => n)).toEqual(names);
  });
});

describe("compact rows", () => {
  const card: BrowseCard = {
    card: {
      scryfallId: "fea89ca0-8070-4f28-9851-994314f9d248",
      name: "Front // Back",
      setCode: "mh3",
      setName: "Modern Horizons 3",
      collectorNumber: "12",
      rarity: "rare",
      imageUrl: imageOf("fea89ca0-8070-4f28-9851-994314f9d248"),
      cardmarketId: 7,
      fallbackEur: 1.5,
      fallbackEurFoil: null,
      hasNonFoil: true,
      hasFoil: false,
      foilType: null,
      hasEtched: true,
      flavorName: null,
      cardmarketFoilId: null,
    },
    typeLine: "Creature — Elf",
    manaCost: "{G}",
    cmc: 1,
    owned: 2,
    wished: true,
  };
  it("come back as the same card", () => {
    expect(fromRow(toRow(card))).toEqual(card);
    expect(card.card.imageUrl).toBe("https://cards.scryfall.io/normal/front/f/e/fea89ca0-8070-4f28-9851-994314f9d248.jpg");
  });
});
