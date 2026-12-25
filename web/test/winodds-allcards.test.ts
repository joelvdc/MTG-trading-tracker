// Every card the app's tests know (app/src/test/resources/win-sim-cards.json.gz), read and played by the build the
// browser uses. Browsers accept fewer text patterns than Android: a pattern only Android knows throws here, and did so on
// the website for most decks in 1.152 and 1.153 while every Android test passed. A few games per hundred cards; no answers
// are checked.
import { readFileSync } from "node:fs";
import { gunzipSync } from "node:zlib";
import { describe, expect, it } from "vitest";
import { winBatchJson } from "../src/lib/winodds-js/winodds-kt.mjs";

interface Card { name: string; cmc: number; type: string; cost?: string; text?: string; produced?: string; pt?: string; loyalty?: string; back?: string }
const file = new URL("../../app/src/test/resources/win-sim-cards.json.gz", import.meta.url);
const cards = JSON.parse(gunzipSync(readFileSync(file)).toString("utf8")) as Card[];

const input = (c: Card, commander = false) => ({
  name: c.name, scryfallId: c.name, quantity: 1, cmc: c.cmc, types: c.type, commander, typeLine: c.type, manaCost: c.cost ?? null,
  producedMana: c.produced ?? null, oracleText: c.text ?? null, tokens: null, powerToughness: c.pt ?? null, loyalty: c.loyalty ?? null,
  backStats: c.back ?? null,
});
const land = { ...input({ name: "Plain", cmc: 0, type: "Basic Land — Plains", text: "({T}: Add {W}.)", produced: "WUBRG" }), quantity: 35 };
const leader = input({ name: "Figurehead", cmc: 1, type: "Legendary Creature — Human", cost: "{1}", pt: "1/1" }, true);

describe("the browser's win turn reads every card", () => {
  const PARTS = 8;
  for (let part = 0; part < PARTS; part++) {
    it(`part ${part + 1} of ${PARTS}`, () => {
      const failed: string[] = [];
      for (let i = part * 65; i < cards.length; i += 65 * PARTS) {
        const deck = cards.slice(i, i + 65);
        try {
          winBatchJson(JSON.stringify([leader, land, ...deck.map((c) => input(c))]), "WUBRG", null, 0, 2);
        } catch (e) {
          failed.push(`${deck[0]!.name} to ${deck[deck.length - 1]!.name}: ${String(e).slice(0, 120)}`);
        }
      }
      expect(cards.length).toBeGreaterThan(11_000);
      expect(failed).toEqual([]);
    }, 120_000);
  }
});
