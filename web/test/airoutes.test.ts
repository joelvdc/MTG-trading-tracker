import { readFileSync } from "node:fs";
import path from "node:path";
import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// The AI routes of app 1.125 besides the primer: the rules chat, the swaps from the cards the owner owns and the AI's
// recommendations, on the phone and on the deck page. Each one decides whose key it runs on, counts the answer against
// the account's day and answers the model and what is left of today. No test talks to the network: the AI service is a
// fake fetch, and Scryfall, the card details, the recommendations, the legality and the Comprehensive Rules are handed
// in.

type Session = { kind: "user"; accountId: number; username: string; admin: boolean; device: string };
/** Who the routes think is logged in; a test sets it to the owner, to another account, or to nobody. */
const who = vi.hoisted(() => ({ current: { kind: "user", accountId: 1, username: "owner", admin: true, device: "test" } as Session | null }));

/** What the tests hand in where the website would ask Scryfall or read its own tables. */
const fx = vi.hoisted(() => {
  const ref = (name: string, id: string, extra: Record<string, unknown> = {}) => ({
    scryfallId: id,
    name,
    setCode: "c21",
    setName: "Set c21",
    collectorNumber: "263",
    rarity: "rare",
    imageUrl: null,
    cardmarketId: 556001,
    fallbackEur: 1.5,
    fallbackEurFoil: null,
    hasNonFoil: true,
    hasFoil: false,
    foilType: null,
    hasEtched: false,
    flavorName: null,
    cardmarketFoilId: null,
    ...extra,
  });
  const detail = (typeLine: string, cmc: number, identity: string, rank: number) => ({
    c: identity,
    i: identity,
    t: typeLine,
    v: cmc,
    r: rank,
    d: "2021-04-23",
    g: false,
    u: [null, null, null],
    tu: null,
    at: 1_700_000_000_000,
  });
  return {
    /** The deck's own card, as the fixture has it. */
    solId: "11111111-1111-1111-1111-111111111111",
    drawer: ref("Rhystic Study", "22222222-2222-2222-2222-222222222222"),
    counter: ref("Arcane Denial", "33333333-3333-3333-3333-333333333333"),
    /** Scryfall's details of the two cards the owner has spare. */
    details: {
      "22222222-2222-2222-2222-222222222222": detail("Enchantment", 3, "U", 120),
      "33333333-3333-3333-3333-333333333333": detail("Instant", 2, "U", 900),
    },
    /** Scryfall's own answer for the card the rules chat asks about. */
    rules: {
      faces: [
        {
          name: "Sol Ring",
          manaCost: "{1}",
          typeLine: "Artifact",
          oracleText: "{T}: Add {C}{C}.",
          power: null,
          toughness: null,
          loyalty: null,
          defense: null,
        },
      ],
      legalities: { commander: "legal", vintage: "restricted" },
      rulings: [{ date: "2020-01-01", text: "Its mana can be spent on anything." }],
    },
    /** The kept Comprehensive Rules, as much of them as one answer quotes. */
    compRules: {
      effective: "November 6, 2026",
      url: "https://media.wizards.com/2026/downloads/MagicCompRules%2020261106.txt",
      fetchedAt: 1_794_000_000_000,
      rules: [
        ["110.4", "There are five permanent types: artifact, creature, enchantment, land and planeswalker."],
        ["403.3", "If a permanent would leave the battlefield, its ability doesn't resolve."],
      ] as [string, string][],
      headings: [] as [string, string][],
      glossary: [] as [string, string][],
    },
  };
});

vi.mock("@/lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/auth")>();
  return { ...actual, currentAccount: async () => who.current };
});

// Scryfall and the website's own tables, handed in: the rules of the one card the chat asks about, and the cards the
// AI suggests (with their words, colours and Commander legality).
vi.mock("@/lib/scryfall", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/scryfall")>();
  return {
    ...actual,
    rulesOf: async (id: string) => (id === fx.solId ? fx.rules : null),
    fuzzyNamed: async (name: string) => (name.trim().toLowerCase() === "sol ring" ? { card: { ...fx.drawer, name: "Sol Ring" }, typeLine: "Artifact", layout: "normal", cmc: 1, colorIdentity: [] } : null),
    lookupCollectionFull: async (identifiers: object[]) =>
      identifiers.flatMap((i) => {
        const name = (i as { name?: string }).name ?? "";
        const card = name === "Rhystic Study" ? fx.drawer : name === "Arcane Denial" ? fx.counter : null;
        // Only the cards Scryfall knows come back, and the rules chat's card is never "suggested".
        return card ? [{ card, typeLine: card.name === "Rhystic Study" ? "Enchantment" : "Instant", layout: "normal", cmc: 3, colorIdentity: ["U"], legalities: { commander: "legal" } }] : [];
      }),
  };
});

vi.mock("@/lib/comprules", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/comprules")>();
  return { ...actual, loadCompRules: async () => fx.compRules };
});

vi.mock("@/lib/carddetails", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/carddetails")>();
  return {
    ...actual,
    loadDetails: async () => ({ madeAt: 0, cards: {} }),
    addDetails: async (ids: string[]) => Object.fromEntries(Object.entries(fx.details).filter(([id]) => ids.includes(id))),
  };
});

// The services' recommendations and the website's own tables are empty here: the routes under test are the point, and
// the AI's answer must not depend on them.
vi.mock("@/lib/recommend", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/recommend")>();
  return {
    ...actual,
    recommendations: async () => {
      throw new Error("EDHREC is down for this test.");
    },
  };
});
vi.mock("@/lib/autocategories", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/autocategories")>();
  return { ...actual, categoriesByName: async () => ({}) };
});
vi.mock("@/lib/cardfacts", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/cardfacts")>();
  return { ...actual, cardFactsByName: async () => new Map() };
});
vi.mock("@/lib/legalstore", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/legalstore")>();
  // No rule known for these cards: an unknown legality keeps the card, as the app does.
  return { ...actual, rulesFor: async () => new Map() };
});

// What the cards do: a primer looks it up first, and no test asks Scryfall for it.
vi.mock("@/lib/deckdetails", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/deckdetails")>();
  return { ...actual, ensureDeckDetails: async () => ({}) };
});

import { accountStore, resetMemoryStore, type AccountStore } from "@/lib/accounts";
import { DEFAULT_AI_LIMITS } from "@/lib/ailimits";
import { sealAiKey } from "@/lib/aiprimer";
import { AI_PROVIDERS } from "@/lib/aiprimershared";
import { encode, type SyncFile } from "@/lib/syncfile";
import { addDevice } from "@/lib/users";
import { GET as keyGet } from "@/app/api/account/aikey/route";
import { POST as rulesPost } from "@/app/api/app/airules/route";
import { POST as upgradesPost } from "@/app/api/app/aiupgrades/route";
import { POST as recsPost } from "@/app/api/app/airecs/route";
import { POST as deckUpgradesPost } from "@/app/api/decks/[id]/aiupgrades/route";
import { POST as deckRecsPost } from "@/app/api/decks/[id]/airecs/route";

const NOW = 1_794_300_000_000;
const OWNER_ID = 1;
const KID_ID = 2;
const DECK_ID = 10710772;
/** The website's own key, as OPENCODE_API_KEY holds it. */
const WEBSITE_KEY = "website-key-not-real-000";
const OR_KEY = "sk-or-v1-0000000000000000000002";
const FIXTURE = path.join(__dirname, "fixtures");

/** A collection stack of one card, as the sync file keeps it. */
function stack(card: Record<string, unknown>, binder: string, i: number) {
  return {
    binder,
    item: {
      id: i,
      card,
      foil: false,
      condition: "NM",
      language: "EN",
      quantity: 1,
      addedAt: 1_700_000_000_000,
      etched: false,
      binderId: 0,
      uid: `c000000000000000000000000000000${i}`,
      updatedAt: 1_700_000_000_000,
      notes: null,
      purchasePrice: null,
      signed: false,
      altered: false,
      paidTyped: null,
      paidCurrency: null,
    },
  };
}

/** The fixture's sync file, with two cards spare in the collection for the swaps to choose from. */
function syncFile(spare = true): SyncFile {
  const file = JSON.parse(readFileSync(path.join(FIXTURE, "app-sync.json"), "utf8")) as SyncFile;
  const data = file.data as unknown as { collection: unknown[]; binders: { uid: string }[] };
  if (spare) {
    const binder = data.binders[0].uid;
    data.collection.push(stack(fx.drawer, binder, 2), stack(fx.counter, binder, 3));
  }
  return file;
}

const env = {
  SESSION_SECRET: process.env.SESSION_SECRET,
  OPENCODE_API_KEY: process.env.OPENCODE_API_KEY,
  MISTRAL_API_KEY: process.env.MISTRAL_API_KEY,
  DATABASE_URL: process.env.DATABASE_URL,
};

let store: AccountStore;
let ownerToken: string;
let kidToken: string;

const jsonBody = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
const chatAnswer = (content: unknown) => jsonBody({ choices: [{ message: { content } }], usage: { completion_tokens: 50, reasoning_tokens: 10 } });

type Call = { url: string; init: RequestInit };
/** A fake fetch that records its calls; the handler gives each answer. */
function fakeFetch(handler: (url: string, init: RequestInit) => Response | Promise<Response>): { fn: typeof fetch; calls: Call[]; spy: ReturnType<typeof vi.fn> } {
  const calls: Call[] = [];
  const spy = vi.fn(async (url: RequestInfo | URL, init?: RequestInit) => {
    calls.push({ url: String(url), init: init ?? {} });
    return handler(String(url), init ?? {});
  });
  return { fn: spy as unknown as typeof fetch, calls, spy };
}

const never = () => fakeFetch(() => {
  throw new Error("must not be asked");
});
const authOf = (token: string | null): Record<string, string> => (token ? { authorization: `Bearer ${token}` } : {});
const headerOf = (c: Call, name: string) => (c.init.headers as Record<string, string>)[name];
const sent = (c: Call) => JSON.parse(String(c.init.body)) as { model: string; max_tokens: number; temperature: number; messages: { role: string; content: string }[] };
/** The jobs row a route counts in today (the routes use the real clock, so the real UTC day). */
const dayKey = (feature: string, accountId: number, now = Date.now()) => `${feature}:${accountId}:${new Date(now).toISOString().slice(0, 10)}`;

// ---- The five routes' calls ------------------------------------------------------------------------------------------

const rulesCall = (body: unknown, token: string | null) =>
  rulesPost(
    new Request("https://mtgtrader.vercel.app/api/app/airules", {
      method: "POST",
      headers: { "content-type": "application/json", ...authOf(token) },
      body: JSON.stringify(body),
    }),
  );

const upgradesCall = (body: unknown, token: string | null) =>
  upgradesPost(
    new Request("https://mtgtrader.vercel.app/api/app/aiupgrades", {
      method: "POST",
      headers: { "content-type": "application/json", ...authOf(token) },
      body: JSON.stringify(body),
    }),
  );

const recsCall = (body: unknown, token: string | null) =>
  recsPost(
    new Request("https://mtgtrader.vercel.app/api/app/airecs", {
      method: "POST",
      headers: { "content-type": "application/json", ...authOf(token) },
      body: JSON.stringify(body),
    }),
  );

/** A deck page request: the website's own header is refused unless [ours] (the browser sends it). */
const deckCall = (route: typeof deckUpgradesPost | typeof deckRecsPost, id: string, body: unknown, ours = true) =>
  route(
    new Request(`https://mtgtrader.vercel.app/api/decks/${id}/aiupgrades`, {
      method: "POST",
      headers: { "content-type": "application/json", ...(ours ? { "x-requested-with": "mtgtrader" } : {}) },
      body: JSON.stringify(body),
    }),
    { params: Promise.resolve({ id }) },
  );

const deckUpgrades = (id: string | number, body: unknown, ours = true) => deckCall(deckUpgradesPost, String(id), body, ours);
const deckRecs = (id: string | number, body: unknown, ours = true) => deckCall(deckRecsPost, String(id), body, ours);

/** The question the rules chat asks: Sol Ring, on the battlefield, and what it does with two of them. */
const question = (extra: Record<string, unknown> = {}) => ({
  cards: [{ name: "Sol Ring", scryfallId: fx.solId, zone: "battlefield", controller: "me" }],
  situation: "Two Sol Rings and a mana sink.",
  history: [],
  ...extra,
});

type RulesAnswer = {
  text: string;
  model: string;
  left: number;
  seconds: number;
  outputTokens: number | null;
  reasoningTokens: number | null;
  rules: string[];
  effective: string | null;
  rulesMissing: boolean;
};
type SwapsAnswer = {
  swaps: { cut: { name: string; roles: string[] }; add: { name: string; binder: string; free: number; roles: string[]; card: { name: string } }; reason: string }[];
  model: string;
  left: number;
  seconds: number;
  outputTokens: number | null;
  reasoningTokens: number | null;
};
type RecsAnswer = {
  result: { source: string; sections: { key: string; title: string; cards: { name: string; reason?: string }[] }[]; listKey?: string };
  model: string;
  left: number;
  seconds: number;
};

beforeEach(async () => {
  process.env.SESSION_SECRET = Buffer.alloc(32, 7).toString("base64");
  process.env.OPENCODE_API_KEY = WEBSITE_KEY;
  // The website's own key is Mistral's only when this is set: no test starts with one.
  delete process.env.MISTRAL_API_KEY;
  process.env.DATABASE_URL = "memory";
  resetMemoryStore();
  store = accountStore()!;
  const owner = (await store.create("owner", "x", true, NOW))!;
  const kid = (await store.create("kid", "x", false, NOW))!;
  ownerToken = (await addDevice(store, owner, "Phone", NOW)).token;
  kidToken = (await addDevice(store, kid, "Phone", NOW)).token;
  who.current = { kind: "user", accountId: OWNER_ID, username: "owner", admin: true, device: "test" };
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

afterAll(() => {
  for (const [name, value] of Object.entries(env)) {
    if (value === undefined) delete process.env[name];
    else process.env[name] = value;
  }
});

// ---- Who may ask ----------------------------------------------------------------------------------------------------

describe("without a login", () => {
  it("answers 401 to every AI route, and asks no AI service", async () => {
    const ask = never();
    vi.stubGlobal("fetch", ask.fn);
    who.current = null;

    for (const answer of [await rulesCall(question(), null), await upgradesCall({ deckId: DECK_ID }, null), await recsCall({ deckId: DECK_ID }, null), await deckUpgrades(DECK_ID, {}), await deckRecs(DECK_ID, {})]) {
      expect(answer.status).toBe(401);
      expect(((await answer.json()) as { loggedOut: boolean }).loggedOut).toBe(true);
    }
    // A token the website doesn't know is no login either.
    expect((await rulesCall(question(), "not-a-real-device-token-000000")).status).toBe(401);
    expect(ask.spy).not.toHaveBeenCalled();
  });

  it("answers 403 to a deck page request that doesn't come from the website's own pages", async () => {
    const ask = never();
    vi.stubGlobal("fetch", ask.fn);
    const bare = await deckUpgrades(DECK_ID, {}, false);
    expect(bare.status).toBe(403);
    expect(((await bare.json()) as { error: string }).error).toBe("Not allowed.");
    expect((await deckRecs(DECK_ID, {}, false)).status).toBe(403);
    expect(ask.spy).not.toHaveBeenCalled();
  });
});

// ---- The rules chat -------------------------------------------------------------------------------------------------


/** Whether a request is the rules chat's first step (it names the rules; 2026-12-06), told apart by its small room. */
const isPick = (init: RequestInit) => (JSON.parse(String(init.body)) as { max_tokens?: number }).max_tokens === 8000;

describe("a rules question", () => {
  it("is answered from the cards, the kept rules, the rules the AI names and two chat requests, and counts against the day", async () => {
    const { fn, calls } = fakeFetch((_url, init) => (isPick(init) ? chatAnswer("110.4, 999.9") : chatAnswer("**Yes.** Two Sol Rings make four mana.\n\nRules: 110.4")));
    vi.stubGlobal("fetch", fn);

    const answer = await rulesCall(question(), ownerToken);
    expect(answer.status).toBe(200);
    const body = (await answer.json()) as RulesAnswer;
    expect({ ...body, seconds: 0 }).toEqual({
      text: "**Yes.** Two Sol Rings make four mana.\n\nRules: 110.4",
      model: AI_PROVIDERS["opencode-go"].defaultModel,
      left: DEFAULT_AI_LIMITS.rules - 1,
      seconds: 0,
      outputTokens: 50,
      reasoningTokens: 10,
      // The rule the AI named first (999.9 isn't in the kept copy), then the battlefield pack the question's zone asks for.
      rules: ["110.4", "403.3"],
      effective: "November 6, 2026",
      rulesMissing: false,
    });
    expect(body.seconds).toBeGreaterThanOrEqual(0);

    // First the AI names the rules: a small room, no invention, a little thinking, the card but no excerpts.
    expect(calls).toHaveLength(2);
    const pick = sent(calls[0]);
    expect(pick.max_tokens).toBe(8000);
    // DeepSeek is asked for at its own temperature, whatever the feature would like (1.138).
    expect(pick.temperature).toBe(1);
    expect((pick as unknown as Record<string, unknown>).reasoning_effort).toBe("low");
    expect(headerOf(calls[0], "x-opencode-session")).toMatch(/^rules-/);
    expect(pick.messages[1].content).toContain("Card: Sol Ring");
    expect(pick.messages[1].content).not.toContain("Comprehensive Rules excerpts");
    calls.shift();

    // Then the answer, with the rules chat's own room, and the card and the excerpts in it.
    expect(calls[0].url).toBe("https://opencode.ai/inference/go/openai/v1/chat/completions");
    expect(headerOf(calls[0], "Authorization")).toBe(`Bearer ${WEBSITE_KEY}`);
    expect(headerOf(calls[0], "x-opencode-session")).toMatch(/^rules-/);
    const request = sent(calls[0]);
    expect(request.model).toBe(AI_PROVIDERS["opencode-go"].defaultModel);
    expect(request.max_tokens).toBe(16000);
    expect(request.temperature).toBe(1);
    // DeepSeek has no medium level, so the rules chat's default is low on it (1.138).
    expect((request as unknown as Record<string, unknown>).reasoning_effort).toBe("low");
    expect(request.messages.map((m) => m.role)).toEqual(["system", "user"]);
    expect(request.messages[1].content).toContain("Card: Sol Ring — where: Battlefield, controller: Mine");
    expect(request.messages[1].content).toContain("{T}: Add {C}{C}.");
    expect(request.messages[1].content).toContain("Situation: Two Sol Rings and a mana sink.");
    expect(request.messages[1].content).toContain("Comprehensive Rules excerpts (effective November 6, 2026):");

    // It is the day's first rules question.
    expect((await store.job(dayKey("airules", OWNER_ID)))!.info).toEqual({ count: 1 });
  });

  it("streams the steps and the answer as NDJSON lines when asked to (1.127)", async () => {
    // Mistral's way: thinking parts first, then the answer in text pieces, the usage in the last chunk.
    const sse = [
      { choices: [{ delta: { role: "assistant", content: [{ type: "thinking", thinking: [{ type: "text", text: "Hmm" }] }] } }] },
      { choices: [{ delta: { content: "**Yes.** Two " } }] },
      { choices: [{ delta: { content: "Sol Rings.\n\nRules: 110.4" }, finish_reason: "stop" }], usage: { completion_tokens: 40 } },
    ]
      .map((c) => `data: ${JSON.stringify(c)}\n\n`)
      .join("")
      .concat("data: [DONE]\n\n");
    const { fn, calls } = fakeFetch((_url, init) => (isPick(init) ? chatAnswer("403.3") : new Response(sse, { status: 200, headers: { "content-type": "text/event-stream" } })));
    vi.stubGlobal("fetch", fn);

    const answer = await rulesCall(question({ stream: true }), ownerToken);
    expect(answer.status).toBe(200);
    expect(answer.headers.get("content-type")).toContain("application/x-ndjson");
    const lines = (await answer.text())
      .trim()
      .split("\n")
      .map((l) => JSON.parse(l) as Record<string, unknown>);
    expect(lines.slice(0, 4)).toEqual([{ stage: "cards" }, { stage: "rules" }, { stage: "thinking" }, { stage: "writing" }]);
    expect(lines.filter((l) => "text" in l).map((l) => l.text)).toEqual(["**Yes.** Two ", "Sol Rings.\n\nRules: 110.4"]);
    const done = lines[lines.length - 1].done as RulesAnswer;
    expect(done.text).toBe("**Yes.** Two Sol Rings.\n\nRules: 110.4");
    expect(done.left).toBe(DEFAULT_AI_LIMITS.rules - 1);
    expect(done.outputTokens).toBe(40);
    expect(done.rules).toEqual(["403.3"]);
    // The first step was not streamed to the screen; the answer was asked for as a stream.
    expect((sent(calls[0]) as unknown as Record<string, unknown>).stream).not.toBe(true);
    expect((sent(calls[1]) as unknown as Record<string, unknown>).stream).toBe(true);
    expect((await store.job(dayKey("airules", OWNER_ID)))!.info).toEqual({ count: 1 });
  });

  it("streams an empty answer as an error line, and counts nothing", async () => {
    const sse = `data: ${JSON.stringify({ choices: [{ delta: { content: [{ type: "thinking", thinking: [] }] }, finish_reason: "length" }] })}\n\n`;
    vi.stubGlobal("fetch", fakeFetch(() => new Response(sse, { status: 200, headers: { "content-type": "text/event-stream" } })).fn);
    vi.spyOn(console, "warn").mockImplementation(() => undefined);

    const lines = (await (await rulesCall(question({ stream: true }), ownerToken)).text()).trim().split("\n").map((l) => JSON.parse(l) as Record<string, unknown>);
    expect(lines[lines.length - 1]).toEqual({ error: "The AI used all its room for thinking and wrote nothing; try again, or pick another model." });
    expect(await store.job(dayKey("airules", OWNER_ID))).toBeNull();
  });

  it("still answers a failed check with an ordinary JSON error, even when a stream is asked for", async () => {
    vi.stubGlobal("fetch", never().fn);
    const answer = await rulesCall({ cards: [], stream: true }, ownerToken);
    expect(answer.status).toBe(400);
    expect(((await answer.json()) as { error: string }).error).toBe("Add the card you're asking about.");
  });

  it("thinks at the level the picker named, with twice the room on high, while the first step stays low (1.136)", async () => {
    const { fn, calls } = fakeFetch((_url, init) => (isPick(init) ? chatAnswer("110.4") : chatAnswer("**Yes.** Fine.\n\nRules: 110.4")));
    vi.stubGlobal("fetch", fn);

    expect((await rulesCall(question({ effort: "high" }), ownerToken)).status).toBe(200);
    expect(calls).toHaveLength(2);
    const [pick, answer] = calls.map((c) => sent(c) as unknown as Record<string, unknown>);
    expect(pick).toMatchObject({ max_tokens: 8000, reasoning_effort: "low" });
    expect(answer).toMatchObject({ max_tokens: 32_000, reasoning_effort: "high" });
    // The level is remembered with the model, so the next question starts on it.
    expect((await store.aiModels(OWNER_ID)).rules).toMatchObject({ effort: "high" });
    calls.length = 0;
    expect((await rulesCall(question(), ownerToken)).status).toBe(200);
    // (It reads the service's model list first, to check the remembered model is still offered.)
    const second = calls.filter((c) => c.url.endsWith("/chat/completions") && !isPick(c.init));
    expect(second).toHaveLength(1);
    expect(sent(second[0]) as unknown as Record<string, unknown>).toMatchObject({ max_tokens: 32_000, reasoning_effort: "high" });
  });

  it("steps down to a low thinking level when an unknown model refuses medium", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => undefined);
    const { fn, calls } = fakeFetch((_url, init) =>
      (JSON.parse(String(init.body)) as Record<string, unknown>).reasoning_effort === "medium" ? jsonBody({ message: "reasoning_effort 'medium' is not supported" }, 400) : chatAnswer("**Yes.** Fine.\n\nRules: 110.4"),
    );
    vi.stubGlobal("fetch", fn);

    expect((await rulesCall(question({ model: "some-model" }), ownerToken)).status).toBe(200);
    // The first step asks for low from the start; the answer asks for medium, then low.
    expect(calls).toHaveLength(3);
    expect((sent(calls[1]) as unknown as Record<string, unknown>).reasoning_effort).toBe("medium");
    expect((sent(calls[2]) as unknown as Record<string, unknown>).reasoning_effort).toBe("low");
  });

  it("answers straight away on Mistral 5 Flash, at its own temperature and the level asked for (1.138)", async () => {
    const { fn, calls } = fakeFetch(() => chatAnswer("**Yes.** Fine.\n\nRules: 110.4"));
    vi.stubGlobal("fetch", fn);
    const info = vi.spyOn(console, "info").mockImplementation(() => undefined);

    expect((await rulesCall(question({ model: "mistral-5-flash", effort: "max" }), ownerToken)).status).toBe(200);
    expect(calls).toHaveLength(1);
    expect(sent(calls[0]) as unknown as Record<string, unknown>).toMatchObject({ model: "mistral-5-flash", temperature: 1, reasoning_effort: "max", max_tokens: 32_000 });
    // One line in the logs says where the time went, without a word of the question or the answer.
    const line = info.mock.calls.map((c) => String(c[0])).find((l) => l.startsWith("rules steps: "))!;
    expect(JSON.parse(line.slice("rules steps: ".length))).toMatchObject({ model: "mistral-5-flash", effort: "max", firstText: null });
    expect(line).not.toContain("Sol Ring");
  });

  it("never asks a model that thinks high by default without a level", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => undefined);
    const { fn, calls } = fakeFetch(() => jsonBody({ message: "no" }, 400));
    vi.stubGlobal("fetch", fn);

    expect((await rulesCall(question({ model: "mistral-5-flash", effort: "high" }), ownerToken)).status).toBe(400);
    const tried = calls.map((c) => sent(c) as unknown as Record<string, unknown>).map((b) => [b.reasoning_effort, b.temperature]);
    expect(tried).toEqual([["high", 1], ["low", 1], ["high", undefined], ["low", undefined]]);
  });

  it("keeps the thinking level when the model refuses the temperature", async () => {
    const warn = vi.spyOn(console, "warn").mockImplementation(() => undefined);
    const { fn, calls } = fakeFetch((_url, init) =>
      "temperature" in (JSON.parse(String(init.body)) as Record<string, unknown>) ? jsonBody({ message: "temperature is not supported" }, 400) : chatAnswer("**Yes.** Fine.\n\nRules: 110.4"),
    );
    vi.stubGlobal("fetch", fn);

    const answer = await rulesCall(question({ model: "mistral-5-flash", effort: "high" }), ownerToken);
    expect(answer.status).toBe(200);
    expect(((await answer.json()) as RulesAnswer).text).toBe("**Yes.** Fine.\n\nRules: 110.4");
    expect(calls).toHaveLength(2);
    const last = sent(calls[calls.length - 1]) as unknown as Record<string, unknown>;
    expect(last).not.toHaveProperty("temperature");
    expect(last.reasoning_effort).toBe("high");
    // The logs say why the service refused.
    expect(warn.mock.calls.some((c) => String(c[0]).includes("temperature is not supported"))).toBe(true);
  });

  it("asks without a thinking level when the service refuses every level", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => undefined);
    const { fn, calls } = fakeFetch((_url, init) =>
      "reasoning_effort" in (JSON.parse(String(init.body)) as Record<string, unknown>) ? jsonBody({ message: "unknown field" }, 422) : chatAnswer("**Yes.** Fine.\n\nRules: 110.4"),
    );
    vi.stubGlobal("fetch", fn);

    const answer = await rulesCall(question({ model: "some-model" }), ownerToken);
    expect(answer.status).toBe(200);
    expect(((await answer.json()) as RulesAnswer).text).toBe("**Yes.** Fine.\n\nRules: 110.4");
    // The first step: low, then none; the answer: medium, low, then none.
    expect(calls).toHaveLength(5);
    expect("reasoning_effort" in (sent(calls[1]) as unknown as Record<string, unknown>)).toBe(false);
    expect((sent(calls[3]) as unknown as Record<string, unknown>).reasoning_effort).toBe("low");
    expect("reasoning_effort" in (sent(calls[4]) as unknown as Record<string, unknown>)).toBe(false);
  });

  it("remembers the model it was asked to write with for the next question, on any device", async () => {
    vi.stubGlobal("fetch", fakeFetch(() => chatAnswer("**Yes.** Fine.\n\nRules: 110.4")).fn);
    await rulesCall(question({ model: "picked-model" }), ownerToken);
    expect((await store.aiModels(OWNER_ID)).rules).toEqual({ provider: "opencode-go", model: "picked-model" });
  });

  it("is refused when the feature is turned off, and no service is asked", async () => {
    await store.setAiLimits(OWNER_ID, { primer: 20, rules: 0, upgrades: 20 });
    const ask = never();
    vi.stubGlobal("fetch", ask.fn);

    const answer = await rulesCall(question(), ownerToken);
    expect(answer.status).toBe(400);
    expect(((await answer.json()) as { error: string }).error).toBe("This AI feature is turned off under Settings → AI key.");
    expect(ask.spy).not.toHaveBeenCalled();
  });

  it("counts down from the account's own limit, and says so once it is used up", async () => {
    await store.setAiLimits(OWNER_ID, { primer: 20, rules: 2, upgrades: 20 });
    const { fn, calls } = fakeFetch(() => chatAnswer("**No.**"));
    vi.stubGlobal("fetch", fn);

    expect(((await (await rulesCall(question(), ownerToken)).json()) as RulesAnswer).left).toBe(1);
    expect(((await (await rulesCall(question(), ownerToken)).json()) as RulesAnswer).left).toBe(0);
    const third = await rulesCall(question(), ownerToken);
    expect(third.status).toBe(400);
    expect(((await third.json()) as { error: string }).error).toBe("You've asked 2 rules questions today; more tomorrow.");
    // Two requests per question (the rules first, then the answer), none for the refused one.
    expect(calls).toHaveLength(4);
  });

  it("says which card it couldn't find, and asks nothing", async () => {
    const ask = never();
    vi.stubGlobal("fetch", ask.fn);
    const answer = await rulesCall({ cards: [{ name: "Not A Card", zone: "hand", controller: "opponent" }], situation: "?", history: [] }, ownerToken);
    expect(answer.status).toBe(400);
    expect(((await answer.json()) as { error: string }).error).toBe("Couldn't find Not A Card.");
    expect(ask.spy).not.toHaveBeenCalled();
  });
});

// ---- Upgrades from my cards -----------------------------------------------------------------------------------------

describe("upgrades from my cards", () => {
  it("answers the swaps from the website's copy of the deck, and counts against the day", async () => {
    await store.putSync(OWNER_ID, encode(syncFile()), null, NOW);
    const { fn, calls } = fakeFetch(() =>
      chatAnswer('Here you go: {"swaps":[{"cut":"Sol Ring","add":"Rhystic Study","reason":"Draws cards every turn."},{"cut":"Nope","add":"Rhystic Study","reason":"Not a card of the deck."}]}'),
    );
    vi.stubGlobal("fetch", fn);

    const answer = await upgradesCall({ deckId: DECK_ID, binders: null, skipOtherDecks: true, swaps: 5, keepBracket: true, wishes: "More draw" }, ownerToken);
    expect(answer.status).toBe(200);
    const body = (await answer.json()) as SwapsAnswer;
    expect({ ...body, seconds: 0 }).toEqual({
      // The second swap is dropped (its card isn't in the deck), so the answer holds the one that fits.
      swaps: [
        {
          cut: { name: "Sol Ring", scryfallId: fx.solId, roles: ["Ramp"] },
          add: { name: "Rhystic Study", card: fx.drawer, binder: "Main", free: 1, roles: [] },
          reason: "Draws cards every turn.",
        },
      ],
      model: AI_PROVIDERS["opencode-go"].defaultModel,
      left: DEFAULT_AI_LIMITS.upgrades - 1,
      seconds: 0,
      outputTokens: 50,
      reasoningTokens: 10,
    });

    // One chat request, with the swaps' own room and temperature, naming the deck and the candidate.
    expect(calls).toHaveLength(1);
    const request = sent(calls[0]);
    expect(request.max_tokens).toBe(8000);
    expect(request.temperature).toBe(1);
    expect(request.messages[1].content).toContain("Vohar Danse");
    expect(request.messages[1].content).toContain("Rhystic Study");
    expect(request.messages[1].content).toContain("More draw");
    expect((await store.job(dayKey("aiupgrades", OWNER_ID)))!.info).toEqual({ count: 1 });
  });

  it("answers the same for the deck page, which takes the deck id from the address", async () => {
    await store.putSync(OWNER_ID, encode(syncFile()), null, NOW);
    const { fn } = fakeFetch(() => chatAnswer('{"swaps":[{"cut":"Sol Ring","add":"Arcane Denial","reason":"Counters a spell."}]}'));
    vi.stubGlobal("fetch", fn);

    const answer = await deckUpgrades(DECK_ID, { swaps: 5, keepBracket: true });
    expect(answer.status).toBe(200);
    const body = (await answer.json()) as SwapsAnswer;
    expect(body.swaps[0].add).toMatchObject({ name: "Arcane Denial", binder: "Main", free: 1 });
    expect(body.left).toBe(DEFAULT_AI_LIMITS.upgrades - 1);
  });

  it("answers 404 for a deck the website hasn't got, and counts nothing", async () => {
    const ask = never();
    vi.stubGlobal("fetch", ask.fn);

    // Nothing synced at all, on the phone and on the deck page.
    const empty = await upgradesCall({ deckId: DECK_ID }, ownerToken);
    expect(empty.status).toBe(404);
    expect(((await empty.json()) as { error: string }).error).toBe("That deck isn't on the website yet. Sync first.");
    expect((await deckUpgrades(DECK_ID, {})).status).toBe(404);

    // A sync file that doesn't hold that deck (and an id that can't be one).
    await store.putSync(OWNER_ID, encode(syncFile()), null, NOW);
    for (const deckId of [999, "not-a-deck", null]) {
      const answer = await upgradesCall({ deckId }, ownerToken);
      expect(answer.status).toBe(404);
      expect(((await answer.json()) as { error: string }).error).toBe("That deck isn't on the website yet. Sync first.");
    }
    const unknown = await deckUpgrades(999, {});
    expect(unknown.status).toBe(404);
    expect(((await unknown.json()) as { error: string }).error).toBe("That deck isn't in the sync file (any more).");
    expect(ask.spy).not.toHaveBeenCalled();
    expect(await store.job(dayKey("aiupgrades", OWNER_ID))).toBeNull();
  });

  it("is refused when the feature is turned off", async () => {
    await store.putSync(OWNER_ID, encode(syncFile()), null, NOW);
    await store.setAiLimits(OWNER_ID, { primer: 20, rules: 100, upgrades: 0 });
    const ask = never();
    vi.stubGlobal("fetch", ask.fn);

    const answer = await upgradesCall({ deckId: DECK_ID }, ownerToken);
    expect(answer.status).toBe(400);
    expect(((await answer.json()) as { error: string }).error).toBe("This AI feature is turned off under Settings → AI key.");
    expect(ask.spy).not.toHaveBeenCalled();
  });
});

// ---- AI recommendations ---------------------------------------------------------------------------------------------

describe("AI recommendations", () => {
  it("answers checked sections with their reasons, and counts against the day", async () => {
    await store.putSync(OWNER_ID, encode(syncFile()), null, NOW);
    const { fn, calls } = fakeFetch(() => chatAnswer('{"sections":[{"title":"Card draw","cards":[{"name":"Rhystic Study","reason":"Draws cards."},{"name":"Not A Card","reason":"Unknown."}]}]}'));
    vi.stubGlobal("fetch", fn);

    const answer = await recsCall({ deckId: DECK_ID, wishes: "More draw", maxPrice: null, keepBracket: true }, ownerToken);
    expect(answer.status).toBe(200);
    const body = (await answer.json()) as RecsAnswer;
    expect(body.result.source).toBe("ai");
    expect(body.result.sections.map((s) => ({ key: s.key, title: s.title, cards: s.cards.map((c) => ({ name: c.name, reason: c.reason })) }))).toEqual([
      { key: "card-draw", title: "Card draw", cards: [{ name: "Rhystic Study", reason: "Draws cards." }] },
    ]);
    expect(body.model).toBe(AI_PROVIDERS["opencode-go"].defaultModel);
    expect(body.left).toBe(DEFAULT_AI_LIMITS.upgrades - 1);

    expect(calls).toHaveLength(1);
    const request = sent(calls[0]);
    expect(request.max_tokens).toBe(8000);
    expect(request.temperature).toBe(1);
    expect(request.messages[1].content).toContain("More draw");
    expect((await store.job(dayKey("aiupgrades", OWNER_ID)))!.info).toEqual({ count: 1 });
  });

  it("answers the same for the deck page, and 404 for a deck it hasn't got", async () => {
    await store.putSync(OWNER_ID, encode(syncFile()), null, NOW);
    const { fn } = fakeFetch(() => chatAnswer('{"sections":[{"title":"Ramp","cards":[{"name":"Arcane Denial","reason":"Cheap interaction."}]}]}'));
    vi.stubGlobal("fetch", fn);

    const answer = await deckRecs(DECK_ID, { wishes: "", keepBracket: true });
    expect(answer.status).toBe(200);
    expect(((await answer.json()) as RecsAnswer).result.sections[0].cards[0]).toMatchObject({ name: "Arcane Denial", reason: "Cheap interaction." });

    const ask = never();
    vi.stubGlobal("fetch", ask.fn);
    const unknown = await deckRecs(4242, {});
    expect(unknown.status).toBe(404);
    expect(((await unknown.json()) as { error: string }).error).toBe("That deck isn't in the sync file (any more).");
    expect(ask.spy).not.toHaveBeenCalled();
  });
});

// ---- Whose key, and which service -----------------------------------------------------------------------------------

describe("the service a request runs on", () => {
  it("refuses a service the website has no key for, for the owner's account", async () => {
    await store.putSync(OWNER_ID, encode(syncFile()), null, NOW);
    const ask = never();
    vi.stubGlobal("fetch", ask.fn);

    for (const provider of ["mistral", "together"]) {
      const answer = await deckRecs(DECK_ID, { provider });
      expect(answer.status).toBe(400);
      expect(((await answer.json()) as { error: string }).error).toBe("That AI service isn't set up on this website.");
    }
    expect(ask.spy).not.toHaveBeenCalled();
  });

  it("keeps another account on its own key, whatever service it names", async () => {
    const kid = { kind: "user" as const, accountId: KID_ID, username: "kid", admin: false, device: "test" };
    who.current = kid;
    await store.setAiKey(KID_ID, { provider: "openrouter", sealedKey: sealAiKey(OR_KEY, NOW), savedAt: NOW });
    await store.putSync(KID_ID, encode(syncFile()), null, NOW);
    const { fn, calls } = fakeFetch(() => chatAnswer("**Yes.**"));
    vi.stubGlobal("fetch", fn);

    const answer = await rulesCall(question({ provider: "mistral", model: "other/model" }), kidToken);
    expect(answer.status).toBe(200);
    expect(calls[0].url).toBe("https://openrouter.ai/api/v1/chat/completions");
    expect(headerOf(calls[0], "Authorization")).toBe(`Bearer ${OR_KEY}`);
    // OpenRouter needs no session header; only Go insists on one.
    expect(headerOf(calls[0], "x-opencode-session")).toBeUndefined();
    expect(sent(calls[0]).model).toBe("other/model");
    // Its own key goes to its own service; the website's key never leaves for it.
    for (const c of calls) expect(JSON.stringify(c.init)).not.toContain(WEBSITE_KEY);
  });

  it("asks an account without a key for one, and nobody else", async () => {
    const ask = never();
    vi.stubGlobal("fetch", ask.fn);
    const answer = await recsCall({ deckId: DECK_ID }, kidToken);
    expect(answer.status).toBe(400);
    expect(((await answer.json()) as { error: string }).error).toBe("Add your own AI key under Settings → AI key first.");
    expect(ask.spy).not.toHaveBeenCalled();
  });
});

// ---- The AI key page's own count ------------------------------------------------------------------------------------

describe("GET /api/account/aikey", () => {
  it("says how many uses of each AI feature are left today", async () => {
    await store.setAiLimits(OWNER_ID, { primer: 5, rules: 4, upgrades: 3 });
    await store.setJob(dayKey("airules", OWNER_ID), NOW, { count: 2 });
    const body = (await (await keyGet()).json()) as { limits: Record<string, number>; left: Record<string, number> };
    expect(body.limits).toEqual({ primer: 5, rules: 4, upgrades: 3 });
    expect(body.left).toEqual({ primer: 5, rules: 2, upgrades: 3 });
  });
});
