import { describe, expect, it } from "vitest";
import {
  buildRecsMessages,
  cleanRecsRequest,
  parseRecSections,
  suggestRecs,
  validateRecs,
  type ParsedRecSection,
  type RecOptions,
  type RecSeed,
  type RecsDeps,
} from "@/lib/airecs";
import type { AiChat, AiMessage, UpgradeDeck } from "@/lib/aiupgrades";
import type { CardFact } from "@/lib/cardfacts";
import type { LookedUp } from "@/lib/scryfall";
import { EditError } from "@/lib/wishlist";
import type { SyncFile } from "@/lib/syncfile";

// AI recommendations: the request's options, the prompt, the answer's parsing and the checks against Scryfall, the
// deck's colours, the legality, the Game Changers and the prices. Everything outside the module is faked.

const idOf = (name: string) => "id-" + name.toLowerCase().replace(/[^a-z0-9]+/g, "-");

const cardRef = (name: string) => ({
  scryfallId: idOf(name),
  name,
  setCode: "tst",
  setName: "Test Set",
  collectorNumber: "1",
  rarity: "common",
  imageUrl: null,
  cardmarketId: null,
  fallbackEur: null,
  fallbackEurFoil: null,
  hasNonFoil: true,
  hasFoil: false,
  foilType: null,
  hasEtched: false,
  flavorName: null,
  cardmarketFoilId: null,
});

const line = (name: string, over: Record<string, unknown> = {}) => ({
  id: 0,
  deckId: 0,
  card: cardRef(name),
  quantity: 1,
  category: "Creatures",
  types: "Creature",
  cmc: 2,
  commander: false,
  foil: false,
  etched: false,
  gameChanger: false,
  addedInApp: false,
  maybeboard: false,
  categories: "",
  archidektCardId: null,
  relationId: null,
  label: null,
  lineUid: `line-${name}`,
  ...over,
});

const deckOf = (id: number, over: Record<string, unknown> = {}) => ({
  archidektId: id,
  name: "My deck",
  owner: "me",
  commanders: "Cmdr",
  commanderScryfallId: null,
  artUrl: null,
  colorIdentity: "UB",
  cardCount: 3,
  importedAt: 1,
  saltId: null,
  powerLevel: null,
  bracketRealistic: null,
  bracketBaseline: null,
  saltPercent: null,
  archetype: null,
  scoredAt: null,
  scoreError: null,
  archidektUpdatedAt: null,
  updatedAt: 1,
  edhPowerLevel: null,
  edhPowerAt: null,
  edhPowerError: null,
  saltCard: null,
  svPowerLevel: null,
  scrollVault: null,
  svAt: null,
  svError: null,
  folderId: null,
  folderName: null,
  visibility: null,
  categoryInfo: null,
  origin: null,
  ...over,
});

/** A deck the website rated into [bracket]. */
const rated = (bracket: number) => JSON.stringify({ source: "app", bracket, gameChangers: [] });

const fileOf = (parts: Record<string, unknown> = {}): SyncFile =>
  ({
    format: 17,
    app: "test",
    writtenAt: 0,
    writtenBy: "test",
    data: { prefs: { values: { ownArchidektUser: "me" } }, binders: [], collection: [], decks: [], ...parts },
  }) as unknown as SyncFile;

/** A deck of a commander, a creature, a ramp spell and three Game Changers. */
const smallFile = (bracket: number | null = null) =>
  fileOf({
    decks: [
      {
        deck: deckOf(-1, { saltCard: bracket === null ? null : rated(bracket) }),
        cards: [
          line("Cmdr", { commander: true, category: "Commander" }),
          line("Bear"),
          line("Ramp Spell", { category: "Ramp", categories: "Ramp" }),
          ...["GC One", "GC Two", "GC Three"].map((n) => line(n, { gameChanger: true, category: "Artifacts" })),
        ],
      },
    ],
  });

const opts = (over: Partial<RecOptions> = {}): RecOptions => ({ deckId: -1, wishes: "", maxPrice: null, keepBracket: true, ...over });

/** The deck as the recommendations code sees it, with a fixed roles line. */
const deckAs = (over: Partial<UpgradeDeck> = {}): UpgradeDeck => ({
  id: -1,
  name: "My deck",
  commanders: ["Cmdr"],
  colorIdentity: "UB",
  bracket: 3,
  roles: "Lands 1 · Ramp 1",
  sections: [
    {
      title: "Commander",
      cards: [{ name: "Cmdr", scryfallId: idOf("Cmdr"), quantity: 1, commander: true, types: "Creature", category: "Commander", roles: [], gameChanger: false }],
    },
    {
      title: "Creatures",
      cards: [
        { name: "Bear", scryfallId: idOf("Bear"), quantity: 1, commander: false, types: "Creature", category: "Creatures", roles: [], gameChanger: false },
        { name: "Ramp Spell", scryfallId: idOf("Ramp Spell"), quantity: 1, commander: false, types: "Sorcery", category: "Ramp", roles: ["Ramp"], gameChanger: false },
      ],
    },
    {
      title: "Artifacts",
      cards: ["GC One", "GC Two", "GC Three"].map((name) => ({
        name,
        scryfallId: idOf(name),
        quantity: 1,
        commander: false,
        types: "Artifact",
        category: "Artifacts",
        roles: [],
        gameChanger: true,
      })),
    },
  ],
  ...over,
});

interface Found {
  identity?: string[];
  typeLine?: string;
  cmc?: number;
  legalities?: Record<string, string>;
}

/** Scryfall's answers, by name: only the names given are known. */
const lookupOf = (byName: Record<string, Found>) => async (identifiers: object[]) =>
  (identifiers as { name: string }[]).flatMap(({ name }) => {
    const found = byName[name];
    return found === undefined
      ? []
      : [
          {
            card: cardRef(name),
            typeLine: found.typeLine ?? "Artifact",
            layout: "normal",
            cmc: found.cmc ?? 2,
            colorIdentity: found.identity ?? [],
            legalities: found.legalities,
          },
        ];
  });

function depsOf(over: Partial<RecsDeps> = {}): RecsDeps {
  return {
    chat: async () => ({ text: "{}", seconds: 1, outputTokens: null, reasoningTokens: null }),
    lookup: lookupOf({}),
    priceOf: async () => null,
    recommendations: async (source) => ({ source, fetchedAt: 0, sections: [], note: null }),
    categories: async () => ({}),
    facts: async () => new Map<string, CardFact>(),
    legality: async () => new Map(),
    file: smallFile(),
    ...over,
  };
}

/** A recommendation of one card, for the services' answers. */
const recCard = (name: string, over: Record<string, unknown> = {}) => ({
  name,
  card: cardRef(name),
  typeLine: "Creature",
  cmc: 2,
  manaCost: null,
  score: null,
  synergy: null,
  decks: null,
  potentialDecks: null,
  isNew: false,
  releasedAt: null,
  ...over,
});

const section = (title: string, ...names: string[]): ParsedRecSection => ({ title, cards: names.map((name) => ({ name, reason: `for ${name}` })) });

describe("cleanRecsRequest", () => {
  it("takes the dialog's options and falls back to the defaults", () => {
    expect(cleanRecsRequest({})).toEqual({ deckId: null, wishes: "", maxPrice: null, keepBracket: true });
    expect(cleanRecsRequest({ deckId: 7, wishes: "  tokens ", maxPrice: 4.999, keepBracket: false })).toEqual({ deckId: 7, wishes: "tokens", maxPrice: 5, keepBracket: false });
  });

  it("cuts the wishes at 500 characters and reads no price it can't use", () => {
    expect(cleanRecsRequest({ wishes: "x".repeat(600) }).wishes).toHaveLength(500);
    expect(cleanRecsRequest({ wishes: null }).wishes).toBe("");
    expect(cleanRecsRequest({ maxPrice: 0 }).maxPrice).toBeNull();
    expect(cleanRecsRequest({ maxPrice: -3 }).maxPrice).toBeNull();
    expect(cleanRecsRequest({ maxPrice: "2.5" }).maxPrice).toBe(2.5);
    expect(cleanRecsRequest({ maxPrice: "lots" }).maxPrice).toBeNull();
    expect(cleanRecsRequest({ deckId: "7" }).deckId).toBeNull();
  });
});

describe("buildRecsMessages", () => {
  const seed: RecSeed[] = [
    { name: "Mana Rock", inclusion: 42, score: null },
    { name: "Score Card", inclusion: null, score: 0.83 },
    { name: "Unknown Card", inclusion: null, score: null },
  ];

  it("says who the deck is, what it holds, what the services suggest and what the owner wants", () => {
    const [system, user] = buildRecsMessages(deckAs(), seed, opts({ wishes: "more tokens", maxPrice: 5 }));
    expect(system.role).toBe("system");
    expect(system.content).toContain("30 to 40 cards");
    expect(system.content).toContain("two-card infinite combo");
    expect(user.role).toBe("user");
    expect(user.content).toContain("Deck: My deck");
    expect(user.content).toContain("Commanders: Cmdr");
    expect(user.content).toContain("Bracket: Bracket 3 (Upgraded)");
    expect(user.content).toContain("Roles: Lands 1 · Ramp 1");
    expect(user.content).toContain("1 Ramp Spell (Ramp)");
    expect(user.content).toContain("Mana Rock | in 42% of decks");
    expect(user.content).toContain("Score Card | score 0.83");
    expect(user.content).toContain("Unknown Card\n");
    expect(user.content).toContain("Wishes: more tokens");
    expect(user.content).toContain("No card above 5 in the owner's currency.");
  });

  it("adds the bracket rule only when the bracket must be kept, and says when there are no wishes", () => {
    expect(buildRecsMessages(deckAs(), [], opts({ keepBracket: false }))[0].content).not.toContain("two-card infinite combo");
    expect(buildRecsMessages(deckAs(), [], opts())[1].content).toContain("Wishes: none");
    expect(buildRecsMessages(deckAs(), [], opts())[1].content).not.toContain("No card above");
  });
});

describe("parseRecSections", () => {
  const answer = { sections: [{ title: "Ramp", cards: [{ name: "Mana Rock", reason: "Two mana" }] }, { title: "Card draw", cards: [{ name: "Draw Spell", reason: "Draws" }] }] };

  it("reads the JSON in an answer wrapped in prose or code fences, in the AI's order", () => {
    const json = JSON.stringify(answer);
    expect(parseRecSections(`Here you go:\n${json}`).map((s) => s.title)).toEqual(["Ramp", "Card draw"]);
    expect(parseRecSections("```json\n" + json + "\n```")).toEqual(answer.sections);
    expect(parseRecSections(`**Sections**\n\n${json}\n\nGood luck`)[0].cards[0]).toEqual({ name: "Mana Rock", reason: "Two mana" });
  });

  it("drops sections without a title or a card and cards without a name", () => {
    const messy = { sections: [{ title: "", cards: [{ name: "A", reason: "" }] }, { title: "Ramp", cards: [{ name: "" }, { name: "B", reason: "" }] }, { title: "Empty", cards: [] }] };
    expect(parseRecSections(JSON.stringify(messy))).toEqual([{ title: "Ramp", cards: [{ name: "B", reason: "" }] }]);
  });

  it("says so when the answer can't be read", () => {
    expect(() => parseRecSections("No JSON here.")).toThrow(EditError);
    expect(() => parseRecSections("{\"sections\": ")).toThrow("The AI's answer couldn't be read; try again.");
    expect(() => parseRecSections("{\"cards\":[]}")).toThrow(EditError);
  });
});

describe("validateRecs", () => {
  const all = lookupOf({
    "Mana Rock": { identity: [] },
    "Draw Spell": { identity: ["U"] },
    Outsider: { identity: ["R"] },
    "Banned Card": { legalities: { commander: "banned" } },
    "Not Legal": { legalities: { commander: "not_legal" } },
    "GC Card": { identity: [] },
    Pricey: { identity: [] },
    Priceless: { identity: [] },
    Bear: { identity: ["G"] },
  });

  const deps = (over: Partial<RecsDeps> = {}) =>
    depsOf({
      lookup: all,
      facts: async (names) => new Map(names.filter((n) => n === "GC Card").map((n) => [n, { tags: [], gameChanger: true, salt: null }])),
      legality: async (cards) => new Map(cards.filter((c) => c.name === "Old Rules").map((c) => ["old rules", { ci: "", type: "Artifact", legal: "banned", copies: 1, command: false, pair: [] }])),
      priceOf: async (card) => (card.name === "Pricey" ? 12 : card.name === "Priceless" ? null : 1),
      file: smallFile(),
      ...over,
    });

  it("keeps the sections in the AI's order, with a reason on every card", async () => {
    const got = await validateRecs([section("Card draw", "Draw Spell"), section("Ramp", "Mana Rock")], deckAs(), opts(), deps());
    expect(got.map((s) => [s.key, s.title])).toEqual([
      ["card-draw", "Card draw"],
      ["ramp", "Ramp"],
    ]);
    expect(got[1].cards[0]).toMatchObject({ name: "Mana Rock", reason: "for Mana Rock", card: cardRef("Mana Rock"), typeLine: "Artifact", cmc: 2 });
  });

  it("drops unknown names, cards already in the deck, other colours and cards that aren't legal", async () => {
    const got = await validateRecs(
      [section("Ramp", "Invented Card", "Bear", "Outsider", "Banned Card", "Not Legal", "Old Rules", "Mana Rock")],
      deckAs(),
      opts(),
      deps(),
    );
    expect(got.flatMap((s) => s.cards.map((c) => c.name))).toEqual(["Mana Rock"]);
    // The website's own rules stand in when the lookup says nothing about the card's legality.
    const rules = depsOf({ lookup: lookupOf({ "Old Rules": {} }), legality: async () => new Map([["old rules", { ci: "", type: "Artifact", legal: "banned", copies: 1, command: false, pair: [] }]]) });
    await expect(validateRecs([section("Ramp", "Old Rules")], deckAs(), opts(), rules)).rejects.toThrow(EditError);
  });

  it("uses a name once, whichever section it comes in first", async () => {
    const got = await validateRecs([section("Ramp", "Mana Rock"), section("Artifacts", "Mana Rock", "Draw Spell")], deckAs(), opts(), deps());
    expect(got.map((s) => s.cards.map((c) => c.name))).toEqual([["Mana Rock"], ["Draw Spell"]]);
  });

  it("keeps Game Changers out of a bracket 2 deck and to what bracket 3 allows", async () => {
    const two = await validateRecs([section("Ramp", "Mana Rock")], deckAs({ bracket: 2 }), opts(), deps());
    expect(two.flatMap((s) => s.cards.map((c) => c.name))).toEqual(["Mana Rock"]);
    await expect(validateRecs([section("Bombs", "GC Card")], deckAs({ bracket: 2 }), opts(), deps())).rejects.toThrow("The AI's suggestions didn't check out; try again.");
    expect(await validateRecs([section("Bombs", "GC Card")], deckAs({ bracket: 2 }), opts({ keepBracket: false }), deps())).toHaveLength(1);
    // The deck holds three already at bracket 3: no fourth.
    await expect(validateRecs([section("Bombs", "GC Card")], deckAs(), opts(), deps())).rejects.toThrow(EditError);
    const one = deckAs({
      sections: deckAs().sections.map((s) => ({ ...s, cards: s.cards.map((c) => ({ ...c, gameChanger: c.name === "Ramp Spell" })) })),
    });
    expect(await validateRecs([section("Bombs", "GC Card")], one, opts(), deps())).toHaveLength(1);
  });

  it("drops cards above the price asked for and keeps the ones without a known price", async () => {
    const got = await validateRecs([section("Ramp", "Mana Rock", "Pricey", "Priceless")], deckAs(), opts({ maxPrice: 5 }), deps());
    expect(got.flatMap((s) => s.cards.map((c) => c.name))).toEqual(["Mana Rock", "Priceless"]);
    expect((await validateRecs([section("Ramp", "Pricey")], deckAs(), opts(), deps())).flatMap((s) => s.cards.map((c) => c.name))).toEqual(["Pricey"]);
  });

  it("says so when nothing checks out", async () => {
    await expect(validateRecs([section("Ramp", "Invented Card")], deckAs(), opts(), deps())).rejects.toThrow("The AI's suggestions didn't check out; try again.");
    await expect(validateRecs([], deckAs(), opts(), deps())).rejects.toThrow(EditError);
  });
});

describe("suggestRecs", () => {
  const answer = (sections: unknown, seconds = 5.6) => ({
    text: "```json\n" + JSON.stringify({ sections }) + "\n```",
    seconds,
    outputTokens: 700,
    reasoningTokens: 40,
  });

  it("asks once and answers with the checked sections and the numbers", async () => {
    let seen: { messages: AiMessage[]; options: { maxTokens: number; temperature: number } } | null = null;
    const chat: AiChat = async (messages, options) => {
      seen = { messages, options };
      return answer([
        { title: "Ramp", cards: [{ name: "Mana Rock", reason: "Two mana" }] },
        { title: "Card draw", cards: [{ name: "Draw Spell", reason: "Draws" }, { name: "Invented Card", reason: "x" }] },
      ]);
    };
    const deps = depsOf({
      chat,
      lookup: lookupOf({ "Mana Rock": {}, "Draw Spell": { identity: ["U"] } }),
      recommendations: async (source) =>
        source === "edhrec"
          ? { source, fetchedAt: 0, sections: [{ key: "top", title: "Top", cards: [recCard("Mana Rock", { decks: 40, potentialDecks: 100 })] }], note: null }
          : { source, fetchedAt: 0, sections: [{ key: "top", title: "Top", cards: [recCard("Draw Spell", { score: 0.9 })] }], note: null },
    });
    const got = await suggestRecs(smallFile(3), -1, { deckId: -1, wishes: "more draw", maxPrice: 5 }, deps);
    expect(got.result.source).toBe("ai");
    expect(got.result.note).toBeNull();
    expect(got.result.sections.map((s) => [s.key, s.title, s.cards.map((c) => c.name)])).toEqual([
      ["ramp", "Ramp", ["Mana Rock"]],
      ["card-draw", "Card draw", ["Draw Spell"]],
    ]);
    expect(got.result.sections[0].cards[0].reason).toBe("Two mana");
    expect(got.seconds).toBe(5.6);
    expect(got.outputTokens).toBe(700);
    expect(got.reasoningTokens).toBe(40);
    expect(seen!.options).toEqual({ maxTokens: 8000, temperature: 0.5 });
    // The services' starting list is in the prompt.
    expect(seen!.messages[1].content).toContain("Mana Rock | in 40% of decks");
    expect(seen!.messages[1].content).toContain("Draw Spell | score 0.90");
    expect(seen!.messages[1].content).toContain("Wishes: more draw");
  });

  it("still asks without a starting list when both services fail", async () => {
    const deps = depsOf({
      chat: async () => answer([{ title: "Ramp", cards: [{ name: "Mana Rock", reason: "x" }] }]),
      lookup: lookupOf({ "Mana Rock": {} }),
      recommendations: async () => {
        throw new Error("EDHREC answered 500");
      },
    });
    const got = await suggestRecs(smallFile(3), -1, {}, deps);
    expect(got.result.sections).toHaveLength(1);
  });

  it("asks again when the first answer can't be read, and adds up both calls", async () => {
    let calls = 0;
    const deps = depsOf({
      chat: async () => {
        calls++;
        return calls === 1
          ? { text: "I would rather write prose about the deck.", seconds: 2.1, outputTokens: 300, reasoningTokens: 20 }
          : answer([{ title: "Ramp", cards: [{ name: "Mana Rock", reason: "Two mana" }] }]);
      },
      lookup: lookupOf({ "Mana Rock": {} }),
    });
    const got = await suggestRecs(smallFile(3), -1, {}, deps);
    expect(calls).toBe(2);
    expect(got.result.sections.map((s) => s.cards.map((c) => c.name))).toEqual([["Mana Rock"]]);
    expect(got.seconds).toBe(7.7);
    expect(got.outputTokens).toBe(1000);
    expect(got.reasoningTokens).toBe(60);
  });

  it("says so when both answers can't be read", async () => {
    let calls = 0;
    const deps = depsOf({
      chat: async () => {
        calls++;
        return { text: "Still no JSON here.", seconds: 1, outputTokens: null, reasoningTokens: null };
      },
    });
    await expect(suggestRecs(smallFile(3), -1, {}, deps)).rejects.toThrow("The AI's answer couldn't be read; try again.");
    expect(calls).toBe(2);
  });

  it("says so when the deck isn't in the sync file", async () => {
    await expect(suggestRecs(smallFile(3), -9, {}, depsOf())).rejects.toThrow("That deck isn't in the sync file (any more).");
  });
});
