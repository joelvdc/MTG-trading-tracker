import { describe, expect, it } from "vitest";
import {
  buildUpgradesMessages,
  cleanUpgradesRequest,
  freeCopies,
  parseSwaps,
  suggestUpgrades,
  upgradeCandidates,
  upgradeDeck,
  gameChangerLimit,
  validateSwaps,
  type AiChat,
  type AiMessage,
  type SwapCount,
  type UpgradeCandidate,
  type UpgradeDeps,
  type UpgradeOptions,
} from "@/lib/aiupgrades";
import type { CardInfo } from "@/lib/carddetails";
import type { CardFact } from "@/lib/cardfacts";
import { EditError } from "@/lib/wishlist";
import type { SyncFile } from "@/lib/syncfile";

// Upgrades from my cards: the free copies in the collection, the ranked candidates, the prompt, the answer's parsing
// and checking, and the whole request. The card details, the recommendation services, the automatic categories, the
// card facts and the legality are faked, so nothing goes to the network.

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

const stack = (name: string, quantity: number, binder: string | null) => ({
  item: {
    id: 0,
    card: cardRef(name),
    foil: false,
    condition: "NM",
    language: "en",
    quantity,
    addedAt: 1,
    etched: false,
    binderId: 0,
    uid: `stack-${name}-${binder ?? "none"}`,
    updatedAt: 1,
    notes: null,
    purchasePrice: null,
    signed: false,
    altered: false,
    paidTyped: null,
    paidCurrency: null,
  },
  binder,
});

const deckOf = (id: number, over: Record<string, unknown> = {}) => ({
  archidektId: id,
  name: `Deck ${id}`,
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

const fileOf = (parts: Record<string, unknown>): SyncFile =>
  ({
    format: 17,
    app: "test",
    writtenAt: 0,
    writtenBy: "test",
    data: { prefs: { values: { ownArchidektUser: "me" } }, binders: [], collection: [], decks: [], ...parts },
  }) as unknown as SyncFile;

/** A deck of five main-deck cards, a commander, and a collection with a card of each kind to leave out. */
const smallFile = (bracket: number | null = null) =>
  fileOf({
    binders: [
      { id: 1, name: "Box A", createdAt: 1, uid: "b1", updatedAt: 1 },
      { id: 2, name: "Box B", createdAt: 1, uid: "b2", updatedAt: 1 },
    ],
    decks: [
      {
        deck: deckOf(-1, { saltCard: bracket === null ? null : rated(bracket) }),
        cards: [line("Cmdr", { commander: true, category: "Commander" }), line("Bear"), line("Old Ramp", { category: "Ramp", categories: "Ramp" })],
      },
      // A retired deck and a maybeboard hold nothing.
      { deck: deckOf(-2, { retired: true }), cards: [line("Retired Card"), line("Bear")] },
      { deck: deckOf(-3), cards: [line("Maybe Card", { maybeboard: true })] },
    ],
    collection: [
      stack("Bear", 1, "b1"),
      stack("Plains", 10, null),
      stack("Mana Rock", 2, "b1"),
      stack("Draw Spell", 1, "b2"),
      stack("Outsider", 1, "b1"),
      stack("Banned Card", 1, "b1"),
      stack("Retired Card", 1, "b1"),
      stack("Maybe Card", 1, "b1"),
    ],
  });

const info = (over: Partial<CardInfo> = {}): CardInfo => ({
  c: "",
  i: "",
  t: "Artifact",
  v: 2,
  r: 100,
  d: "2020-01-01",
  g: false,
  l: "normal",
  u: [null, null, null],
  tu: null,
  at: 1,
  ...over,
});

const opts = (over: Partial<UpgradeOptions> = {}): UpgradeOptions => ({
  deckId: -1,
  binders: null,
  skipOtherDecks: true,
  swaps: 10,
  keepBracket: true,
  wishes: "",
  ...over,
});

function depsOf(over: Partial<UpgradeDeps> = {}): UpgradeDeps {
  return {
    chat: async () => ({ text: "{}", seconds: 1, outputTokens: null, reasoningTokens: null }),
    details: async () => ({ madeAt: 0, cards: {} }),
    addDetails: async (ids: string[]) => Object.fromEntries(ids.map((id) => [id, info()])),
    recommendations: async (source) => ({ source, fetchedAt: 0, sections: [], note: null }),
    categories: async () => ({}),
    facts: async () => new Map<string, CardFact>(),
    legality: async () => new Map(),
    ...over,
  };
}

/** What Scryfall answers for these cards' printings, for the ids it's asked about. */
const found = (byName: Record<string, Partial<CardInfo>>) => async (ids: string[]) =>
  Object.fromEntries(
    ids.flatMap((id) => {
      const name = Object.keys(byName).find((n) => idOf(n) === id);
      return name === undefined ? [] : [[id, info(byName[name])]];
    }),
  );

/** What the website's details file already holds for these cards' printings. */
const stored = (byName: Record<string, Partial<CardInfo>>) => async () => ({
  madeAt: 1,
  cards: Object.fromEntries(Object.keys(byName).map((n) => [idOf(n), info(byName[n])])),
});

describe("cleanUpgradesRequest", () => {
  it("takes the dialog's options and falls back to the defaults", () => {
    expect(cleanUpgradesRequest({})).toEqual({ deckId: null, binders: null, skipOtherDecks: true, swaps: 10, keepBracket: true, wishes: "" });
    expect(cleanUpgradesRequest({ deckId: -4, binders: ["b1", " b1", "unsorted", ""], swaps: 5, skipOtherDecks: false, keepBracket: false, wishes: "  more ramp  " })).toEqual({
      deckId: -4,
      binders: ["b1", "unsorted"],
      skipOtherDecks: false,
      swaps: 5,
      keepBracket: false,
      wishes: "more ramp",
    });
  });

  it("keeps 5, 10 or 15 swaps, cuts the wishes at 500 characters and reads nothing else", () => {
    expect(cleanUpgradesRequest({ swaps: 15 }).swaps).toBe(15);
    expect(cleanUpgradesRequest({ swaps: 7 }).swaps).toBe(10);
    expect(cleanUpgradesRequest({ swaps: "5" }).swaps).toBe(5);
    expect(cleanUpgradesRequest({ wishes: "x".repeat(600) }).wishes).toHaveLength(500);
    expect(cleanUpgradesRequest({ wishes: 5 }).wishes).toBe("");
    expect(cleanUpgradesRequest({ deckId: 1.5 }).deckId).toBeNull();
    expect(cleanUpgradesRequest({ binders: "b1" }).binders).toBeNull();
  });
});

describe("freeCopies", () => {
  it("adds up the copies in every binder, naming the binder that holds most", () => {
    const free = freeCopies(smallFile(), -1, null, false);
    expect(free.get("mana rock")).toMatchObject({ free: 2, binder: "Box A" });
    expect(free.get("draw spell")).toMatchObject({ free: 1, binder: "Box B" });
    expect(free.get("plains")).toMatchObject({ free: 10, binder: "Unsorted" });
    expect(free.get("bear")?.free).toBe(1);
  });

  it("counts only the chosen binders, or only the cards in no binder for \"unsorted\"", () => {
    const b2 = freeCopies(smallFile(), -1, ["b2"], false);
    expect([...b2.keys()]).toEqual(["draw spell"]);
    const unsorted = freeCopies(smallFile(), -1, ["unsorted"], false);
    expect([...unsorted.keys()]).toEqual(["plains"]);
    expect(freeCopies(smallFile(), -1, [], false).size).toBe(0);
  });

  it("takes off the copies other active decks play, but not a retired deck's, a maybeboard's or its own", () => {
    const file = fileOf({
      decks: [
        { deck: deckOf(-1), cards: [line("Shared")] },
        { deck: deckOf(-2), cards: [line("Shared", { quantity: 2 })] },
        { deck: deckOf(-3, { retired: true }), cards: [line("Shared", { quantity: 2 })] },
        { deck: deckOf(-4), cards: [line("Shared", { maybeboard: true, quantity: 2 })] },
      ],
      collection: [stack("Shared", 2, null)],
    });
    // Two copies are free of the deck's own line, but the other active deck plays two.
    expect(freeCopies(file, -1, null, true).size).toBe(0);
    expect(freeCopies(file, -1, null, false).get("shared")?.free).toBe(2);
    const fewer = fileOf({
      decks: [
        { deck: deckOf(-1), cards: [line("Shared")] },
        { deck: deckOf(-2), cards: [line("Shared")] },
      ],
      collection: [stack("Shared", 3, null)],
    });
    expect(freeCopies(fewer, -1, null, true).get("shared")?.free).toBe(2);
  });
});

describe("upgradeCandidates", () => {
  const deps = () =>
    depsOf({
      addDetails: found({
        Bear: { i: "UB", t: "Creature — Bear", v: 2, r: 900 },
        Plains: { i: "W", t: "Basic Land — Plains", v: 0, r: 1 },
        "Mana Rock": { i: "", t: "Artifact", v: 2, r: 40 },
        "Draw Spell": { i: "U", t: "Sorcery", v: 3, r: 300 },
        Outsider: { i: "R", t: "Creature — Goblin", v: 1, r: 500 },
        "Banned Card": { i: "B", t: "Sorcery", v: 4, r: 600 },
        "Retired Card": { i: "B", t: "Creature", v: 2, r: 700 },
        "Maybe Card": { i: "B", t: "Enchantment", v: 2, r: 800 },
      }),
      categories: async () => ({ "Mana Rock": ["Ramp"], "Draw Spell": ["Draw"] }),
      legality: async (cards) => new Map(cards.filter((c) => c.name === "Banned Card").map((c) => ["banned card", { ci: "B", type: "Sorcery", legal: "banned", copies: 1, command: false, pair: [] }])),
    });

  it("leaves out the deck's own cards, basic lands, other colours and cards that aren't legal", async () => {
    const names = (await upgradeCandidates(smallFile(), -1, opts({ skipOtherDecks: false }), deps())).map((c) => c.name);
    expect(names).toContain("Mana Rock");
    expect(names).toContain("Draw Spell");
    expect(names).not.toContain("Bear");
    expect(names).not.toContain("Plains");
    expect(names).not.toContain("Outsider");
    expect(names).not.toContain("Banned Card");
  });

  it("skips the cards other decks play when asked, this deck's own copies aside", async () => {
    const names = (await upgradeCandidates(smallFile(), -1, opts({ skipOtherDecks: true }), deps())).map((c) => c.name);
    // The retired deck and the maybeboard don't hold anything, so these three stay free.
    expect(names).toEqual(expect.arrayContaining(["Retired Card", "Maybe Card"]));
    const file = fileOf({
      decks: [
        { deck: deckOf(-1), cards: [line("Cmdr", { commander: true })] },
        { deck: deckOf(-2), cards: [line("Shared")] },
        { deck: deckOf(-3), cards: [line("Shared", { commander: true })] },
      ],
      collection: [stack("Shared", 1, null)],
    });
    expect(await upgradeCandidates(file, -1, opts({ skipOtherDecks: true }), deps())).toHaveLength(0);
    // This deck's own line doesn't count against it.
    const own = fileOf({
      decks: [{ deck: deckOf(-1), cards: [line("Cmdr", { commander: true }), line("Shared")] }],
      collection: [stack("Shared", 2, null)],
    });
    expect(freeCopies(own, -1, null, true).get("shared")?.free).toBe(2);
  });

  it("keeps Game Changers out of a bracket 1 or 2 deck, and lets bracket 3 have them", async () => {
    const gc = depsOf({
      addDetails: found({ "GC Rock": { i: "", t: "Artifact", v: 2, r: 30, g: true } }),
      facts: async (names) => new Map(names.filter((n) => n === "GC Rock").map((n) => [n, { tags: ["ramp"], gameChanger: true, salt: null }])),
    });
    const file = fileOf({
      decks: [{ deck: deckOf(-1, { saltCard: rated(2) }), cards: [line("Cmdr", { commander: true })] }],
      collection: [stack("GC Rock", 1, null)],
    });
    expect(await upgradeCandidates(file, -1, opts(), gc)).toHaveLength(0);
    expect(await upgradeCandidates(file, -1, opts({ keepBracket: false }), gc)).toHaveLength(1);
    const third = fileOf({
      decks: [{ deck: deckOf(-1, { saltCard: rated(3) }), cards: [line("Cmdr", { commander: true })] }],
      collection: [stack("GC Rock", 1, null)],
    });
    expect(await upgradeCandidates(third, -1, opts(), gc)).toHaveLength(1);
    // Bracket 3 takes no Game Changer from the fast mana category; bracket 4 does.
    const fast = depsOf({
      addDetails: found({ "GC Rock": { i: "", t: "Artifact", v: 2, r: 30, g: true } }),
      facts: async (names) => new Map(names.filter((n) => n === "GC Rock").map((n) => [n, { tags: ["ramp", "gc-fastmana"], gameChanger: true, salt: null }])),
    });
    expect(await upgradeCandidates(third, -1, opts(), fast)).toHaveLength(0);
    const fourth = fileOf({
      decks: [{ deck: deckOf(-1, { saltCard: rated(4) }), cards: [line("Cmdr", { commander: true })] }],
      collection: [stack("GC Rock", 1, null)],
    });
    expect(await upgradeCandidates(fourth, -1, opts(), fast)).toHaveLength(1);
  });

  it("ranks the services' picks first, then the cards that fill a role, then by EDHREC rank", async () => {
    const file = fileOf({
      decks: [{ deck: deckOf(-1), cards: [line("Cmdr", { commander: true })] }],
      collection: [stack("Synergy Card", 1, null), stack("Score Card", 1, null), stack("Role Card", 1, null), stack("Plain Card", 1, null)],
    });
    const deps = depsOf({
      addDetails: async (ids) => Object.fromEntries(ids.map((id) => [id, info({ r: id === idOf("Plain Card") ? 20 : id === idOf("Role Card") ? 90 : 500 })])),
      categories: async () => ({ "Role Card": ["Ramp"] }),
      recommendations: async (source) =>
        source === "edhrec"
          ? { source, fetchedAt: 0, sections: [{ key: "top", title: "Top", cards: [{ ...recCard("Synergy Card"), decks: 40, potentialDecks: 100, synergy: 0.2 }] }], note: null }
          : { source, fetchedAt: 0, sections: [{ key: "top", title: "Top", cards: [{ ...recCard("Score Card"), score: 0.9 }] }], note: null },
    });
    expect((await upgradeCandidates(file, -1, opts(), deps)).map((c) => c.name)).toEqual(["Synergy Card", "Score Card", "Role Card", "Plain Card"]);
  });

  it("reads the details once and looks up only the printings it lacks", async () => {
    let reads = 0;
    const asked: string[][] = [];
    const deps = depsOf({
      details: async () => {
        reads++;
        return { madeAt: 1, cards: { [idOf("Mana Rock")]: info({ t: "Artifact", r: 40 }) } };
      },
      addDetails: async (ids) => {
        asked.push(ids);
        return Object.fromEntries(ids.map((id) => [id, info({ t: "Sorcery", r: 100 })]));
      },
    });
    const got = await upgradeCandidates(smallFile(), -1, opts({ skipOtherDecks: false }), deps);
    expect(reads).toBe(1);
    // One call, for the printings the file lacks: the deck's own card and the basic land are out already.
    expect(asked).toHaveLength(1);
    expect(asked[0].sort()).toEqual([idOf("Banned Card"), idOf("Draw Spell"), idOf("Maybe Card"), idOf("Outsider"), idOf("Retired Card")].sort());
    // The known card's details come from the file, not from the lookup.
    expect(got.find((c) => c.name === "Mana Rock")?.rank).toBe(40);
    expect(got.find((c) => c.name === "Draw Spell")).toMatchObject({ typeLine: "Sorcery", rank: 100 });
  });

  it("drops a card whose printing the website can't detail", async () => {
    const file = fileOf({
      decks: [{ deck: deckOf(-1), cards: [line("Cmdr", { commander: true })] }],
      collection: [stack("Mystery Card", 1, null), stack("Known Card", 1, null)],
    });
    const deps = depsOf({ addDetails: async (ids) => Object.fromEntries(ids.filter((id) => id === idOf("Known Card")).map((id) => [id, info()])) });
    expect((await upgradeCandidates(file, -1, opts(), deps)).map((c) => c.name)).toEqual(["Known Card"]);
  });

  it("asks the legality, the categories and the facts for what's left only, with a short deadline", async () => {
    let rules: { names: string[]; now: number; deadline: number } | null = null;
    let cats: string[] = [];
    let facts: string[] = [];
    const file = fileOf({
      decks: [{ deck: deckOf(-1), cards: [line("Cmdr", { commander: true }), line("Bear")] }],
      collection: [stack("Mana Rock", 1, null), stack("Outsider", 1, null), stack("Plains", 1, null), stack("Bear", 1, null), stack("Undetailed", 1, null)],
    });
    const deps = depsOf({
      details: stored({ "Mana Rock": {}, Outsider: { i: "R" } }),
      addDetails: async () => ({}),
      categories: async (names) => {
        cats = names;
        return {};
      },
      facts: async (names) => {
        facts = names;
        return new Map();
      },
      legality: async (cards, lookUp, now, deadline) => {
        rules = { names: cards.map((c) => c.name), now, deadline };
        return new Map();
      },
    });
    await upgradeCandidates(file, -1, opts(), deps);
    // Bear is in the deck, Plains is a basic land, Outsider is red and Undetailed has no details.
    expect(rules!.names).toEqual(["Mana Rock"]);
    expect(rules!.deadline - rules!.now).toBe(8000);
    expect(cats).toEqual(["Cmdr", "Bear", "Mana Rock"]);
    expect(facts).toEqual(["Mana Rock"]);
  });

  it("keeps at most 250 candidates", async () => {
    const collection = Array.from({ length: 260 }, (_, i) => stack(`Card ${String(i).padStart(3, "0")}`, 1, null));
    const file = fileOf({ decks: [{ deck: deckOf(-1), cards: [line("Cmdr", { commander: true })] }], collection });
    const got = await upgradeCandidates(file, -1, opts(), depsOf());
    expect(got).toHaveLength(250);
  });
});

/** A recommendation of one card, for the services' answers. */
const recCard = (name: string) => ({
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
});

describe("buildUpgradesMessages", () => {
  const messages = (options: UpgradeOptions) =>
    buildUpgradesMessages(
      {
        id: -1,
        name: "My deck",
        commanders: ["Cmdr"],
        colorIdentity: "UB",
        bracket: 3,
        roles: "Lands 1 · Ramp 1",
        sections: [{ title: "Commander", cards: [{ name: "Cmdr", scryfallId: idOf("Cmdr"), quantity: 1, commander: true, types: "Creature", category: "Commander", roles: [], gameChanger: false }] }],
      },
      [{ name: "Mana Rock", card: cardRef("Mana Rock"), binder: "Box A", free: 2, roles: ["Ramp"], typeLine: "Artifact", manaValue: 2, edhrec: 40, synergy: null, score: null, rank: 40, gameChanger: false }],
      options,
    );

  it("says who the deck is, what it holds and what may be added", () => {
    const [system, user] = messages(opts({ wishes: "more ramp" }));
    expect(system.role).toBe("system");
    expect(user.content).toContain("Deck: My deck");
    expect(user.content).toContain("Commanders: Cmdr");
    expect(user.content).toContain("Bracket: Bracket 3 (Clash)");
    expect(user.content).toContain("Roles: Lands 1 · Ramp 1");
    expect(user.content).toContain("1 Cmdr");
    expect(user.content).toContain("Mana Rock | Artifact | 2 | Ramp | EDHREC: 40% of decks");
    expect(user.content).toContain("Wishes: more ramp");
    expect(user.content).toContain("Suggest exactly 10 swaps.");
    expect(system.content).toContain("Answer only with JSON");
  });

  it("adds the bracket rule only when the bracket must be kept", () => {
    expect(messages(opts()).at(0)?.content).toContain("two-card infinite combo");
    expect(messages(opts({ keepBracket: false })).at(0)?.content).not.toContain("two-card infinite combo");
  });
});

describe("parseSwaps", () => {
  const swap = { cut: "Old Ramp", add: "Mana Rock", reason: "Better ramp" };

  it("reads the JSON in an answer wrapped in prose or code fences", () => {
    const json = JSON.stringify({ swaps: [swap] });
    expect(parseSwaps(`Here are the swaps:\n${json}\nGood luck!`)).toEqual([swap]);
    expect(parseSwaps("```json\n" + json + "\n```")).toEqual([swap]);
    expect(parseSwaps(` **Swaps**\n\n${json}`)).toEqual([swap]);
  });

  it("drops entries without a cut or an add", () => {
    expect(parseSwaps(JSON.stringify({ swaps: [swap, { cut: "Old Ramp" }, { add: "Mana Rock" }] }))).toEqual([swap]);
  });

  it("says so when the answer can't be read", () => {
    expect(() => parseSwaps("I can't help with that.")).toThrow(EditError);
    expect(() => parseSwaps("{\"swaps\": ")).toThrow("The AI's answer couldn't be read; try again.");
    expect(() => parseSwaps("{\"other\":[]}")).toThrow(EditError);
  });
});

describe("validateSwaps", () => {
  const file = (bracket: number | null = 3) =>
    fileOf({
      binders: [{ id: 1, name: "Box A", createdAt: 1, uid: "b1", updatedAt: 1 }],
      decks: [
        {
          deck: deckOf(-1, { saltCard: bracket === null ? null : rated(bracket) }),
          cards: [
            line("Cmdr", { commander: true, category: "Commander" }),
            line("Old Ramp", { category: "Ramp", categories: "Ramp" }),
            line("Bear", { category: "Creatures" }),
            ...["GC One", "GC Two", "GC Three"].map((n) => line(n, { gameChanger: true, category: "Artifacts" })),
          ],
        },
      ],
      collection: [stack("Mana Rock", 2, "b1"), stack("GC Four", 1, "b1"), stack("Draw Spell", 1, "b1")],
    });

  const candidate = (name: string, over: Partial<UpgradeCandidate> = {}): UpgradeCandidate => ({
    name,
    card: cardRef(name),
    binder: "Unsorted",
    free: 1,
    roles: ["Ramp"],
    typeLine: "Artifact",
    manaValue: 2,
    edhrec: null,
    synergy: null,
    score: null,
    rank: 40,
    gameChanger: false,
    ...over,
  });

  const deck = (f: SyncFile) => upgradeDeck(f, -1, { Ramp: ["Ramp"] })!;

  it("keeps a swap that fits, with the card's roles on both sides", () => {
    const f = file(3);
    const got = validateSwaps([{ cut: "old ramp", add: "mana rock", reason: "Better ramp" }], deck(f), [candidate("Mana Rock")], opts());
    expect(got).toEqual([
      {
        cut: { name: "Old Ramp", scryfallId: idOf("Old Ramp"), roles: ["Ramp"] },
        add: { name: "Mana Rock", card: cardRef("Mana Rock"), binder: "Unsorted", free: 1, roles: ["Ramp"] },
        reason: "Better ramp",
      },
    ]);
  });

  it("drops a commander, a card that isn't in the deck, a card that isn't a candidate and a card used twice", () => {
    const f = file(3);
    const swaps = [
      { cut: "Cmdr", add: "Mana Rock", reason: "x" },
      { cut: "Not In Deck", add: "Mana Rock", reason: "x" },
      { cut: "Old Ramp", add: "Not A Candidate", reason: "x" },
      { cut: "Old Ramp", add: "Mana Rock", reason: "x" },
      { cut: "Bear", add: "Mana Rock", reason: "x" },
    ];
    const got = validateSwaps(swaps, deck(f), [candidate("Mana Rock")], opts());
    expect(got.map((s) => [s.cut.name, s.add.name])).toEqual([["Old Ramp", "Mana Rock"]]);
  });

  it("keeps at most the swaps asked for", () => {
    const f = file(3);
    const swaps = [
      { cut: "Bear", add: "Add A", reason: "x" },
      { cut: "Old Ramp", add: "Add B", reason: "x" },
      { cut: "GC One", add: "Add C", reason: "x" },
    ];
    // The dialog offers 5, 10 or 15; a lower number is what the cap has to hold for.
    const two: UpgradeOptions = { ...opts(), swaps: 2 as SwapCount };
    const got = validateSwaps(swaps, deck(f), [candidate("Add A"), candidate("Add B"), candidate("Add C")], two);
    expect(got).toHaveLength(2);
    expect(got.map((s) => s.add.name)).toEqual(["Add A", "Add B"]);
  });

  it("keeps Game Changers out of a bracket 2 deck and to three in bracket 3", () => {
    const gc = candidate("GC Four", { gameChanger: true });
    expect(() => validateSwaps([{ cut: "Bear", add: "GC Four", reason: "x" }], deck(file(2)), [gc], opts())).toThrow("The AI's suggestions didn't fit your cards; try again.");
    // The deck holds three already, so a fourth doesn't fit; trading one for it does.
    expect(() => validateSwaps([{ cut: "Bear", add: "GC Four", reason: "x" }], deck(file(3)), [gc], opts())).toThrow(EditError);
    const trade = validateSwaps([{ cut: "GC One", add: "GC Four", reason: "x" }], deck(file(3)), [gc], opts());
    expect(trade).toHaveLength(1);
    // Bracket 4 allows six.
    expect(validateSwaps([{ cut: "Bear", add: "GC Four", reason: "x" }], deck(file(4)), [gc], opts())).toHaveLength(1);
    expect([1, 2, 3, 4, 5, null].map((b) => gameChangerLimit(b))).toEqual([0, 0, 3, 6, null, null]);
    // A deck without a bracket estimate is left alone.
    expect(validateSwaps([{ cut: "Bear", add: "GC Four", reason: "x" }], deck(file(null)), [gc], opts())).toHaveLength(1);
  });

  it("says so when nothing fits", () => {
    expect(() => validateSwaps([{ cut: "Cmdr", add: "Mana Rock", reason: "x" }], deck(file(3)), [candidate("Mana Rock")], opts())).toThrow(EditError);
    expect(() => validateSwaps([], deck(file(3)), [candidate("Mana Rock")], opts())).toThrow(EditError);
  });
});

describe("suggestUpgrades", () => {
  const answer = (swaps: unknown[], seconds = 4.2) => ({ text: "```json\n" + JSON.stringify({ swaps }) + "\n```", seconds, outputTokens: 300, reasoningTokens: 12 });

  it("asks once and answers with the checked swaps and the numbers", async () => {
    let seen: { messages: AiMessage[]; options: { maxTokens: number; temperature: number } } | null = null;
    const chat: AiChat = async (messages, options) => {
      seen = { messages, options };
      return answer([{ cut: "Old Ramp", add: "Mana Rock", reason: "Better ramp" }, { cut: "Nobody", add: "Draw Spell", reason: "x" }]);
    };
    const deps = depsOf({
      chat,
      addDetails: found({ "Mana Rock": { i: "", t: "Artifact", v: 2, r: 40 }, "Draw Spell": { i: "U", t: "Sorcery", v: 3, r: 300 }, Bear: { i: "UB", t: "Creature", v: 2 }, "Old Ramp": { i: "U", t: "Sorcery", v: 3 } }),
      categories: async () => ({ "Mana Rock": ["Ramp"], "Draw Spell": ["Draw"] }),
    });
    const got = await suggestUpgrades(smallFile(3), -1, { deckId: -1, wishes: "more ramp", swaps: 5 }, deps);
    expect(got.swaps.map((s) => [s.cut.name, s.add.name, s.add.binder])).toEqual([["Old Ramp", "Mana Rock", "Box A"]]);
    expect(got.seconds).toBe(4.2);
    expect(got.outputTokens).toBe(300);
    expect(got.reasoningTokens).toBe(12);
    expect(seen!.options).toEqual({ maxTokens: 8000, temperature: 0.4 });
    expect(seen!.messages).toHaveLength(2);
  });

  it("says so when the owner has no free card that fits", async () => {
    const file = fileOf({ decks: [{ deck: deckOf(-1), cards: [line("Cmdr", { commander: true })] }], collection: [] });
    await expect(suggestUpgrades(file, -1, {}, depsOf())).rejects.toThrow("You have no free cards that fit this deck.");
  });

  it("asks again when the first answer can't be read, and adds up both calls", async () => {
    let calls = 0;
    const deps = depsOf({
      chat: async () => {
        calls++;
        return calls === 1
          ? { text: "Here is a nice paragraph about your deck.", seconds: 1.5, outputTokens: 100, reasoningTokens: 5 }
          : answer([{ cut: "Old Ramp", add: "Mana Rock", reason: "Better ramp" }]);
      },
      addDetails: found({ "Mana Rock": { i: "", t: "Artifact", v: 2, r: 40 }, "Old Ramp": { i: "U", t: "Sorcery", v: 3 } }),
      categories: async () => ({ "Mana Rock": ["Ramp"] }),
    });
    const got = await suggestUpgrades(smallFile(3), -1, {}, deps);
    expect(calls).toBe(2);
    expect(got.swaps.map((s) => [s.cut.name, s.add.name])).toEqual([["Old Ramp", "Mana Rock"]]);
    expect(got.seconds).toBe(5.7);
    expect(got.outputTokens).toBe(400);
    expect(got.reasoningTokens).toBe(17);
  });

  it("says so when both answers can't be read", async () => {
    let calls = 0;
    const deps = depsOf({
      chat: async () => {
        calls++;
        return { text: "Sorry, still prose.", seconds: 1, outputTokens: null, reasoningTokens: null };
      },
    });
    await expect(suggestUpgrades(smallFile(), -1, {}, deps)).rejects.toThrow("The AI's answer couldn't be read; try again.");
    expect(calls).toBe(2);
  });

  it("says so when the deck isn't in the sync file", async () => {
    await expect(suggestUpgrades(smallFile(), -9, {}, depsOf())).rejects.toThrow("That deck isn't in the sync file (any more).");
  });

  it("says so when the answer can't be read, and when nothing in it fits", async () => {
    const unreadable = depsOf({ chat: async () => ({ text: "Sorry, no.", seconds: 1, outputTokens: null, reasoningTokens: null }) });
    await expect(suggestUpgrades(smallFile(), -1, {}, unreadable)).rejects.toThrow("The AI's answer couldn't be read; try again.");
    const invented = depsOf({ chat: async () => ({ text: JSON.stringify({ swaps: [{ cut: "Bear", add: "Black Lotus", reason: "x" }] }).repeat(1), seconds: 1, outputTokens: null, reasoningTokens: null }) });
    await expect(suggestUpgrades(smallFile(), -1, {}, invented)).rejects.toThrow("The AI's suggestions didn't fit your cards; try again.");
  });
});
