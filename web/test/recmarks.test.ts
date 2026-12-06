import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { markRecs, ownedByName } from "@/lib/decks";
import type { RecCard, RecResult } from "@/lib/recshared";
import { parse, wishlist } from "@/lib/syncfile";

// Every recommendation source, the AI's included, comes back with what you own and want marked (2026-12-06: a fresh AI
// answer showed no owned ribbons until the list was opened again).

const fixture = () => parse(readFileSync(path.join(__dirname, "fixtures", "app-sync.json"), "utf8"));

const rec = (name: string) => ({ name }) as unknown as RecCard;

const aiResult = (names: string[]): RecResult =>
  ({ source: "ai", fetchedAt: 0, note: null, listKey: "x", sections: [{ title: "Big Splashy Creatures", cards: names.map(rec) }] }) as unknown as RecResult;

describe("markRecs", () => {
  it("marks the copies you own (any case) and the wishlist, and 0 / false for the rest", () => {
    const file = fixture();
    const [ownedName, copies] = [...ownedByName(file)][0];
    const wish = wishlist(file).find((w) => w.receivedAt == null);
    expect(wish).toBeDefined();
    const r = markRecs(aiResult([ownedName.toUpperCase(), wish!.card.name, "No Such Card At All"]), file);
    const [a, b, c] = r.sections[0].cards;
    expect(a.owned).toBe(copies);
    expect(copies).toBeGreaterThan(0);
    expect(b.wished).toBe(true);
    expect(c.owned).toBe(0);
    expect(c.wished).toBe(false);
  });
});
