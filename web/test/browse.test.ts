import { describe, expect, it } from "vitest";
import { browseQuery, nameFirst, NO_FILTERS, orderDir } from "../src/lib/browse";

const q = (change: Partial<typeof NO_FILTERS>) => browseQuery({ ...NO_FILTERS, ...change });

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
    expect(q({ rarity: "mythic", set: "MH3", format: "commander", maxEur: "2,5" })).toBe("r:mythic s:mh3 f:commander eur<=2.5");
    expect(q({ maxEur: "3" })).toBe("eur<=3");
  });
  it("leaves out filters it can't read", () => {
    expect(q({ type: "goblin", mv: "9", rarity: "x", set: "a b", format: "chess", maxEur: "lots" })).toBe("");
  });
  it("sorts newest first and everything else from the bottom", () => {
    expect(orderDir("released")).toBe("desc");
    expect(orderDir("eur")).toBe("asc");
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
