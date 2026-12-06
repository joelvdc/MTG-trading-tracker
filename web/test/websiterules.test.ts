import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// The website's own rules chat (POST /api/airules, since 2026-12-02): the same answer the phone's /api/app/airules
// gives, but only from the website's own pages and only with a login. Scryfall, the Comprehensive Rules and the AI
// service are handed in, as in airoutes.test.ts, so no test talks to the network.

type Session = { kind: "user"; accountId: number; username: string; admin: boolean; device: string };
/** Who the route thinks is logged in; a test sets it to the owner or to nobody. */
const who = vi.hoisted(() => ({ current: { kind: "user", accountId: 1, username: "owner", admin: true, device: "test" } as Session | null }));

/** What the tests hand in where the website would ask Scryfall or read its own copy of the rules. */
const fx = vi.hoisted(() => ({
  solId: "11111111-1111-1111-1111-111111111111",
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
}));

vi.mock("@/lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/auth")>();
  return { ...actual, currentAccount: async () => who.current };
});

vi.mock("@/lib/scryfall", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/scryfall")>();
  return {
    ...actual,
    rulesOf: async (id: string) => (id === fx.solId ? fx.rules : null),
    fuzzyNamed: async (name: string) => (name.trim().toLowerCase() === "sol ring" ? { card: { scryfallId: fx.solId, name: "Sol Ring" }, typeLine: "Artifact", layout: "normal", cmc: 1, colorIdentity: [] } : null),
  };
});

vi.mock("@/lib/comprules", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/comprules")>();
  return { ...actual, loadCompRules: async () => fx.compRules };
});

import { accountStore, resetMemoryStore, type AccountStore } from "@/lib/accounts";
import { DEFAULT_AI_LIMITS } from "@/lib/ailimits";
import { AI_PROVIDERS } from "@/lib/aiprimershared";
import { POST as rulesPost } from "@/app/api/airules/route";

const NOW = 1_794_300_000_000;
const OWNER_ID = 1;
/** The website's own key, as OPENCODE_API_KEY holds it. */
const WEBSITE_KEY = "website-key-not-real-000";

const env = {
  SESSION_SECRET: process.env.SESSION_SECRET,
  OPENCODE_API_KEY: process.env.OPENCODE_API_KEY,
  MISTRAL_API_KEY: process.env.MISTRAL_API_KEY,
  DATABASE_URL: process.env.DATABASE_URL,
};

let store: AccountStore;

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

const never = () =>
  fakeFetch(() => {
    throw new Error("must not be asked");
  });
const jsonBody = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
const chatAnswer = (content: unknown) => jsonBody({ choices: [{ message: { content } }], usage: { completion_tokens: 50, reasoning_tokens: 10 } });

/** One question as the page sends it; [withHeader] off is a request from somewhere other than the website's pages. */
const ask = (body: unknown, withHeader = true) =>
  rulesPost(
    new Request("https://mtgtrader.vercel.app/api/airules", {
      method: "POST",
      headers: { "content-type": "application/json", ...(withHeader ? { "x-requested-with": "mtgtrader" } : {}) },
      body: JSON.stringify(body),
    }),
  );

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

/** The jobs row the route counts in today (the route uses the real clock, so the real UTC day). */
const dayKey = (feature: string, accountId: number, now = Date.now()) => `${feature}:${accountId}:${new Date(now).toISOString().slice(0, 10)}`;

beforeEach(async () => {
  process.env.SESSION_SECRET = Buffer.alloc(32, 7).toString("base64");
  process.env.OPENCODE_API_KEY = WEBSITE_KEY;
  // The website's own key is Mistral's only when this is set: no test starts with one.
  delete process.env.MISTRAL_API_KEY;
  process.env.DATABASE_URL = "memory";
  resetMemoryStore();
  store = accountStore()!;
  await store.create("owner", "x", true, NOW);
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

describe("the website's rules chat", () => {
  it("answers 403 to a request that doesn't come from the website's own pages, and asks nothing", async () => {
    const ask0 = never();
    vi.stubGlobal("fetch", ask0.fn);
    const answer = await ask(question(), false);
    expect(answer.status).toBe(403);
    expect(((await answer.json()) as { error: string }).error).toBe("Not allowed.");
    expect(ask0.spy).not.toHaveBeenCalled();
  });

  it("answers 401 without a login, and asks nothing", async () => {
    const ask0 = never();
    vi.stubGlobal("fetch", ask0.fn);
    who.current = null;
    const answer = await ask(question());
    expect(answer.status).toBe(401);
    expect(((await answer.json()) as { loggedOut: boolean }).loggedOut).toBe(true);
    expect(ask0.spy).not.toHaveBeenCalled();
  });

  it("is answered from the cards, the kept rules, the rules the AI names and two chat requests, and counts against the day", async () => {
    // The first step (it names the rules) has the small room; it names 403.3 here.
    const isPick = (init: RequestInit) => (JSON.parse(String(init.body)) as { max_tokens?: number }).max_tokens === 8000;
    const { fn, calls } = fakeFetch((_url, init) => (isPick(init) ? chatAnswer("403.3") : chatAnswer("**Yes.** Two Sol Rings make four mana.\n\nRules: 110.4")));
    vi.stubGlobal("fetch", fn);

    const answer = await ask(question());
    expect(answer.status).toBe(200);
    const body = (await answer.json()) as RulesAnswer;
    expect(body).toMatchObject({
      text: "**Yes.** Two Sol Rings make four mana.\n\nRules: 110.4",
      model: AI_PROVIDERS["opencode-go"].defaultModel,
      left: DEFAULT_AI_LIMITS.rules - 1,
      outputTokens: 50,
      reasoningTokens: 10,
      // The battlefield pack the question's zone asks for, quoted from the kept copy.
      rules: ["403.3"],
      effective: "November 6, 2026",
      rulesMissing: false,
    });
    expect(body.seconds).toBeGreaterThanOrEqual(0);

    // Two requests to the website's own key (the rules, then the answer), the card and the situation in the answer's.
    expect(calls).toHaveLength(2);
    expect(isPick(calls[0].init)).toBe(true);
    calls.shift();
    expect(calls[0].url).toBe("https://opencode.ai/inference/go/openai/v1/chat/completions");
    expect((calls[0].init.headers as Record<string, string>).Authorization).toBe(`Bearer ${WEBSITE_KEY}`);
    const sent = JSON.parse(String(calls[0].init.body)) as { messages: { role: string; content: string }[] };
    expect(sent.messages.map((m) => m.role)).toEqual(["system", "user"]);
    expect(sent.messages[1].content).toContain("Card: Sol Ring — where: Battlefield, controller: Mine");
    expect(sent.messages[1].content).toContain("{T}: Add {C}{C}.");
    expect(sent.messages[1].content).toContain("Situation: Two Sol Rings and a mana sink.");

    // It is the day's first rules question.
    expect((await store.job(dayKey("airules", OWNER_ID)))!.info).toEqual({ count: 1 });
  });

  it("takes the cards alone, asking the default question", async () => {
    const { fn, calls } = fakeFetch(() => chatAnswer("**They don't.**"));
    vi.stubGlobal("fetch", fn);

    const answer = await ask(question({ situation: "" }));
    expect(answer.status).toBe(200);
    const sent = JSON.parse(String(calls[0].init.body)) as { messages: { role: string; content: string }[] };
    expect(sent.messages[1].content).toContain("Situation: How do these cards interact?");
  });
});
