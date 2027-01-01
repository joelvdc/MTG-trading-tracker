import { describe, expect, it } from "vitest";
import { findCombos, parseCombos, parseVerdicts, reentering } from "@/lib/spellbook";

// Modelled on backend.commanderspellbook.com/find-my-combos: only the fields the rating reads.
const answer = {
  results: {
    identity: "WUBG",
    included: [
      {
        id: "1234-5678",
        uses: [
          { card: { name: "Thopter Foundry" }, zoneLocations: ["B"], exileCardState: "" },
          { card: { name: "Sword of the Meek" }, zoneLocations: ["B"], exileCardState: "" },
        ],
        produces: [{ feature: { name: "Win the game" } }, { feature: { name: "Infinite creature tokens" } }],
        notablePrerequisites: "All permanents on the battlefield.",
        easyPrerequisites: "3 mana available. Thopter Foundry does not have summoning sickness.",
        bracket: 1,
        manaNeeded: "{3}",
        salt: 4.2,
        description:
          "Cast Thopter Foundry by paying {3}.\nActivate Thopter Foundry by sacrificing Sword of the Meek.\nRepeat step 2 using the Thopter token.",
      },
      {
        id: "90ab-cdef",
        uses: [{ card: { name: "Dockside Extortionist" }, zoneLocations: ["H", "B"] }],
        requires: [{ template: { name: "Man-Land that Enters Untapped" }, quantity: 1 }, { template: { name: "Card that Earthbends" }, quantity: 2 }],
        produces: [{ feature: { name: "Infinite colorless mana" } }],
        notablePrerequisites: "",
        easyPrerequisites: "",
        bracket: 1,
        manaNeeded: "",
        salt: null,
      },
      {
        id: "aa11-bb22",
        uses: [
          { card: { name: "Isochron Scepter" }, zoneLocations: ["B"], exileCardState: "" },
          { card: { name: "Dramatic Reversal" }, zoneLocations: ["H", "B", "E"], exileCardState: "exiled by Isochron Scepter." },
        ],
        produces: [{ feature: { name: "Infinite mana" } }],
        notablePrerequisites: "",
        easyPrerequisites: "",
        bracket: 1,
        manaNeeded: "{2}",
        salt: 1.5,
        description: "Cast Isochron Scepter by paying {2}.\nTap Isochron Scepter to copy Dramatic Reversal.",
      },
    ],
    almostIncluded: [],
    includedByAddingCards: [],
  },
};

// Modelled on backend.commanderspellbook.com/estimate-bracket (2027-01-01).
const reason = (rule: string, notAllowed: number[], judgementCall: number[], variants: string[], cards: string[] = []) => ({ rule, notAllowed, judgementCall, cards, variants });
const judged = {
  bracket: 4,
  verdicts: [],
  reasons: [
    reason("game_changers", [1, 2], [], [], ["Thopter Foundry"]),
    reason("two_card_combo", [1, 2, 3], [], ["1234-5678"]),
    reason("win_from_one_permanent", [], [1, 2, 3], ["1234-5678"]),
    reason("contextual_two_card_combo", [], [1, 2, 3], ["aa11-bb22"]),
  ],
};

type Answer = { status?: number; body: unknown };

/** Answers find-my-combos with [found] and estimate-bracket with [brackets]. */
function fakeFetch(found: Answer, brackets: Answer, seen: { url: string; init?: RequestInit }[] = []): typeof fetch {
  return (async (url: string, init?: RequestInit) => {
    seen.push({ url, init });
    const { status = 200, body } = url.endsWith("/estimate-bracket") ? brackets : found;
    return { ok: status >= 200 && status < 300, status, json: async () => body } as Response;
  }) as unknown as typeof fetch;
}

describe("Commander Spellbook's combos", () => {
  it("posts the deck and maps the answer", async () => {
    const seen: { url: string; init?: RequestInit }[] = [];
    const notes: (string | null)[] = [];
    const combos = await findCombos(["Saffi Eriksdotter"], [{ name: "Thopter Foundry", quantity: 1 }, { name: "Sword of the Meek", quantity: 1 }], fakeFetch({ body: answer }, { body: judged }, seen), (p) => notes.push(p));
    expect(notes).toEqual([null]);
    expect(seen.map((x) => x.url)).toEqual(["https://backend.commanderspellbook.com/find-my-combos", "https://backend.commanderspellbook.com/estimate-bracket"]);
    for (const { init } of seen) {
      expect(init?.method).toBe("POST");
      expect(init?.cache).toBe("no-store");
      const headers = init?.headers as Record<string, string>;
      expect(headers["Content-Type"]).toBe("application/json");
      expect(headers.Accept).toBe("application/json");
      expect(headers["User-Agent"]).toBe("MTGTrader/1.0 (+https://mtgtrader.vercel.app)");
      expect(JSON.parse(String(init?.body))).toEqual({
        commanders: [{ card: "Saffi Eriksdotter" }],
        main: [
          { card: "Thopter Foundry", quantity: 1 },
          { card: "Sword of the Meek", quantity: 1 },
        ],
      });
    }
    expect(combos).toEqual([
      {
        id: "1234-5678",
        cards: ["Thopter Foundry", "Sword of the Meek"],
        zones: ["B", "B"],
        templates: [],
        features: ["Win the game", "Infinite creature tokens"],
        notablePrerequisites: "All permanents on the battlefield.",
        easyPrerequisites: "3 mana available. Thopter Foundry does not have summoning sickness.",
        bracketFrom: 4,
        judgementFrom: null,
        manaNeeded: "{3}",
        steps: "Cast Thopter Foundry by paying {3}.\nActivate Thopter Foundry by sacrificing Sword of the Meek.\nRepeat step 2 using the Thopter token.",
        exiledBy: ["", ""],
        salt: 4.2,
      },
      {
        id: "90ab-cdef",
        cards: ["Dockside Extortionist"],
        // Several zones: any of them works.
        zones: ["HB"],
        templates: ["Man-Land that Enters Untapped", "Card that Earthbends", "Card that Earthbends"],
        features: ["Infinite colorless mana"],
        notablePrerequisites: "",
        easyPrerequisites: "",
        bracketFrom: 1,
        judgementFrom: null,
        manaNeeded: "",
        // No description and no exile state to read.
        steps: "",
        exiledBy: [""],
        salt: null,
      },
      {
        id: "aa11-bb22",
        cards: ["Isochron Scepter", "Dramatic Reversal"],
        zones: ["B", "HBE"],
        templates: [],
        features: ["Infinite mana"],
        notablePrerequisites: "",
        easyPrerequisites: "",
        bracketFrom: 4,
        judgementFrom: 1,
        manaNeeded: "{2}",
        steps: "Cast Isochron Scepter by paying {2}.\nTap Isochron Scepter to copy Dramatic Reversal.",
        // "exiled by Isochron Scepter." without its full stop, and nothing for the Scepter itself.
        exiledBy: ["", "Isochron Scepter"],
        salt: 1.5,
      },
    ]);
  });

  it("has nothing for an empty answer", () => {
    expect(parseCombos({ results: { included: [] } })).toEqual([]);
    expect(parseCombos({})).toEqual([]);
  });

  it("throws when either answer fails for now, or the combos can't be read, and says what was wrong", async () => {
    const notes: (string | null)[] = [];
    const ask = (found: Answer, brackets: Answer) => findCombos(["X"], [], fakeFetch(found, brackets), (p) => notes.push(p));
    await expect(ask({ status: 500, body: {} }, { body: judged })).rejects.toThrow("Commander Spellbook didn't answer (HTTP 500).");
    await expect(ask({ body: answer }, { status: 503, body: {} })).rejects.toThrow("Commander Spellbook didn't answer (HTTP 503).");
    await expect(ask({ body: answer }, { status: 429, body: {} })).rejects.toThrow("HTTP 429");
    await expect(ask({ body: { combos: [] } }, { body: judged })).rejects.toThrow("answer changed");
    expect(notes).toEqual([
      "Commander Spellbook didn't answer (HTTP 500).",
      "Commander Spellbook didn't answer (HTTP 503).",
      "Commander Spellbook didn't answer (HTTP 429).",
      "Commander Spellbook's answer changed: no list of combos.",
    ]);
  });

  it("gives the combos without brackets when only those can't be read any more, and says so", async () => {
    for (const [brackets, problem] of [
      [{ body: { bracketTag: "R" } }, "estimate-bracket: answer changed"],
      [{ status: 404, body: {} }, "estimate-bracket: HTTP 404"],
    ] as [Answer, string][]) {
      const notes: (string | null)[] = [];
      const combos = await findCombos(["X"], [], fakeFetch({ body: answer }, brackets), (p) => notes.push(p));
      expect(combos.map((c) => [c.bracketFrom, c.judgementFrom])).toEqual([[null, null], [null, null], [null, null]]);
      expect(notes).toEqual([problem]);
    }
  });
});

describe("Commander Spellbook's verdicts", () => {
  it("joins every reason about a combo", () => {
    // Karn + Mycosynth Lattice: a lock (out of 1-2, a judgement call in 3) that also denies lands (out of 1-4).
    const v = parseVerdicts({ reasons: [reason("lock", [1, 2], [3], ["karn", "chasm"]), reason("mass_land_denial", [1, 2, 3, 4], [], ["karn"])] })!;
    expect(v.get("karn")).toEqual({ bracketFrom: 5, judgementFrom: null });
    expect(v.get("chasm")).toEqual({ bracketFrom: 4, judgementFrom: 3 });
    expect(v.get("other")).toBeUndefined();
  });

  it("is null when the answer has another shape", () => {
    expect(parseVerdicts({ reasons: [] })).toEqual(new Map());
    for (const bad of [null, {}, { reasons: {} }, { reasons: [{ notAllowed: [1], variants: ["a"] }] }, { reasons: [reason("x", [0], [], ["a"])] }, { reasons: [{ ...reason("x", [1], [], []), variants: [1] }] }]) {
      expect(parseVerdicts(bad)).toBeNull();
    }
  });
});

// The steps, one per line, of the combos whose cards must enter: making those leave and enter again starts them again.
describe("the cards whose entering starts a combo", () => {
  const ondu =
    "Cast Ondu Spiritdancer by paying {4}{W}.\n" +
    "When Ondu Spiritdancer enters the battlefield as an enchantment due to Secret Arcade, Ondu Spiritdancer " +
    "triggers, creating a token copy of itself.\nRepeat step 2 using the Ondu Spiritdancer token.";

  it("takes a card that must come from hand when a step says it enters", () => {
    // One zone per card, so its own is "H" here.
    expect(reentering(["Ondu Spiritdancer"], ["H", "B"], ondu)).toEqual(["Ondu Spiritdancer"]);
  });

  it("never takes a card that may start on the battlefield", () => {
    // "HB" means either works: it may be on the battlefield already, so blinking isn't what starts the combo.
    expect(reentering(["Ondu Spiritdancer"], ["HB"], ondu)).toEqual([]);
    expect(reentering(["Ondu Spiritdancer"], ["B"], ondu)).toEqual([]);
    // No zone at all: not known, so not trusted either.
    expect(reentering(["Ondu Spiritdancer"], [""], ondu)).toEqual([]);
  });

  it("takes a card that is cast and then enters in the next step", () => {
    const steps = "Cast Goblin Recruiter by paying {1}{R}.\nWhen it enters, it triggers, putting your library in any order.";
    expect(reentering(["Goblin Recruiter"], ["H"], steps)).toEqual(["Goblin Recruiter"]);
  });

  it("needs a step that says it enters", () => {
    const steps = "Cast Demonic Consultation by paying {B}.\nName a card, then exile the top six cards of your library.";
    expect(reentering(["Demonic Consultation"], ["H"], steps)).toEqual([]);
    // Another card's "it enters" further on doesn't count.
    const later = `${steps}\nCast Laboratory Maniac.\nWhen it enters, draw a card.`;
    expect(reentering(["Demonic Consultation"], ["H"], later)).toEqual([]);
  });

  it("takes a card whose zone has other letters too", () => {
    const steps = "When High Perfect Morcant enters, its first ability triggers.";
    expect(reentering(["High Perfect Morcant"], ["HC"], steps)).toEqual(["High Perfect Morcant"]);
  });

  it("matches a legendary card by its short name", () => {
    expect(reentering(["Kiki-Jiki, Mirror Breaker"], ["H"], "When Kiki-Jiki enters, untap it.")).toEqual(["Kiki-Jiki, Mirror Breaker"]);
  });

  it("keeps the cards in their order", () => {
    const steps = "Cast Bear by paying {1}{G}.\nWhen Bear enters, draw a card.\nCast Elf by paying {G}.";
    expect(reentering(["Bear", "Elf"], ["H", "G"], steps)).toEqual(["Bear"]);
    expect(reentering(["Elf", "Bear"], ["G", "H"], steps)).toEqual(["Bear"]);
  });
});
