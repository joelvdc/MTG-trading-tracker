import { describe, expect, it } from "vitest";
import { comboRating, comboRatingShort, decodeSalt, type SaltCombo } from "../src/lib/deckshared";

// 1.120: Commander Spellbook's bracket tags, and the combo fields kept since rating version 4.
describe("combo bracket tags", () => {
  it("still names the tags of ratings from before version 7", () => {
    const c = (bracketTag: string | null) => ({ cards: ["A", "B"], bracketTag }) as SaltCombo;
    expect(comboRating(c("S"))).toBe("Spicy (bracket 3-4)");
    expect(comboRating(c("R"))).toBe("Ruthless (bracket 4+)");
    expect(comboRating(c("E"))).toBe("Exhibition (any bracket)");
    expect(comboRatingShort(c("S"))).toBe("Spicy");
    expect(comboRatingShort(c(null))).toBeNull();
    expect(comboRating(c("X"))).toBeNull();
  });

  it("decodes the new combo fields and leaves them out of older data", () => {
    const card = decodeSalt(
      JSON.stringify({
        combos: [
          {
            cards: ["A", "B"],
            bracketTag: "S",
            zones: ["H", "B"],
            manaNeeded: "{4}{W}",
            reenters: ["A"],
            exiledBy: ["", "Isochron Scepter"],
          },
        ],
      }),
    )!;
    expect(card.combos[0]).toMatchObject({
      bracketTag: "S",
      zones: ["H", "B"],
      manaNeeded: "{4}{W}",
      reenters: ["A"],
      exiledBy: ["", "Isochron Scepter"],
    });
    const old = decodeSalt(JSON.stringify({ combos: [{ cards: ["A", "B"] }] }))!;
    const keys = ["bracketTag", "zones", "manaNeeded", "reenters", "exiledBy"];
    expect(keys.some((k) => k in old.combos[0])).toBe(false);
  });
});
