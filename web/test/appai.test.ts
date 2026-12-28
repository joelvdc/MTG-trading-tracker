import { readFileSync } from "node:fs";
import path from "node:path";
import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// The phone's AI routes (app 1.125): the AI status with the day's limits left, the model list, and one AI-written primer
// from the website's copy of the account's sync file. No test talks to the network (every fetch is a fake), and a key
// never appears in an answer.

// What the cards do: a primer looks it up first, and no test asks Scryfall for it.
vi.mock("@/lib/deckdetails", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/deckdetails")>();
  return { ...actual, ensureDeckDetails: async () => ({}) };
});

import { accountStore, resetMemoryStore, type AccountStore } from "@/lib/accounts";
import { DEFAULT_AI_LIMITS } from "@/lib/ailimits";
import { sealAiKey } from "@/lib/aiprimer";
import { AI_PROVIDERS, DEFAULT_MODEL } from "@/lib/aiprimershared";
import { encode, type SyncFile } from "@/lib/syncfile";
import { addDevice } from "@/lib/users";
import { GET as aiGet } from "@/app/api/app/ai/route";
import { GET as modelsGet } from "@/app/api/app/ai/models/route";
import { POST as primerPost } from "@/app/api/app/aiprimer/route";

const NOW = 1_794_300_000_000;
const OWNER_ID = 1;
const KID_ID = 2;
const DECK_ID = 10710772;
/** The website's own key, as OPENCODE_API_KEY holds it. */
const WEBSITE_KEY = "website-key-not-real-000";
const OR_KEY = "sk-or-v1-0000000000000000000002";
const FIXTURE = path.join(__dirname, "fixtures");
const appFile = (): SyncFile => JSON.parse(readFileSync(path.join(FIXTURE, "app-sync.json"), "utf8")) as SyncFile;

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
const chatAnswer = (content: unknown, status = 200) => jsonBody({ choices: [{ message: { content } }] }, status);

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

const authOf = (token: string | null): Record<string, string> => (token ? { authorization: `Bearer ${token}` } : {});
const statusCall = (token: string | null, provider?: string) =>
  aiGet(new Request(`https://mtgtrader.vercel.app/api/app/ai${provider ? `?provider=${provider}` : ""}`, { headers: authOf(token) }));
const modelsCall = (token: string | null, provider?: string) =>
  modelsGet(new Request(`https://mtgtrader.vercel.app/api/app/ai/models${provider ? `?provider=${provider}` : ""}`, { headers: authOf(token) }));
const primerCall = (body: unknown, token: string | null) =>
  primerPost(
    new Request("https://mtgtrader.vercel.app/api/app/aiprimer", {
      method: "POST",
      headers: { "content-type": "application/json", ...authOf(token) },
      body: JSON.stringify(body),
    }),
  );

const headerOf = (c: Call, name: string) => (c.init.headers as Record<string, string>)[name];
const sent = (c: Call) => JSON.parse(String(c.init.body)) as { model: string; max_tokens: number; temperature: number; messages: { role: string; content: string }[] };
/** The jobs row a route counts in today (the routes use the real clock, so the real UTC day). */
const dayKey = (feature: string, accountId: number, now = Date.now()) => `${feature}:${accountId}:${new Date(now).toISOString().slice(0, 10)}`;

type StatusAnswer = {
  available: boolean;
  services: { id: string; label: string }[];
  provider: string | null;
  defaultModel: string | null;
  limits: { primer: number; rules: number; upgrades: number };
  left: { primer: number; rules: number; upgrades: number };
};
type PrimerAnswer = { text: string; model: string; left: number; seconds: number; outputTokens: number | null; reasoningTokens: number | null };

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

// ---- Who may ask --------------------------------------------------------------------------------------------------

describe("without a phone login", () => {
  it("answers 401 to every AI route, and asks no AI service", async () => {
    const never = fakeFetch(() => {
      throw new Error("must not be asked");
    });
    vi.stubGlobal("fetch", never.fn);

    for (const answer of [await statusCall(null), await modelsCall(null), await primerCall({ deckId: DECK_ID }, null)]) {
      expect(answer.status).toBe(401);
      expect(((await answer.json()) as { loggedOut: boolean }).loggedOut).toBe(true);
    }
    // A token the website doesn't know is no login either.
    expect((await statusCall("not-a-real-device-token-000000")).status).toBe(401);
    expect(never.spy).not.toHaveBeenCalled();
  });
});

// ---- GET /api/app/ai ----------------------------------------------------------------------------------------------

describe("the AI status", () => {
  it("names the website's service for the owner, with the day's limits", async () => {
    const answer = await statusCall(ownerToken);
    expect(answer.status).toBe(200);
    expect((await answer.json()) as StatusAnswer).toEqual({
      available: true,
      services: [{ id: "opencode-go", label: "OpenCode Go" }],
      provider: "opencode-go",
      defaultModel: DEFAULT_MODEL,
      limits: DEFAULT_AI_LIMITS,
      left: DEFAULT_AI_LIMITS,
    });
  });

  it("names the one saved service of another account, and nothing while it has no key", async () => {
    const bare = (await (await statusCall(kidToken)).json()) as StatusAnswer;
    expect(bare).toEqual({ available: false, services: [], provider: null, defaultModel: null, limits: DEFAULT_AI_LIMITS, left: DEFAULT_AI_LIMITS });

    await store.setAiKey(KID_ID, { provider: "openrouter", sealedKey: sealAiKey(OR_KEY, NOW), savedAt: NOW });
    const withKey = (await (await statusCall(kidToken)).json()) as StatusAnswer;
    expect(withKey).toMatchObject({
      available: true,
      services: [{ id: "openrouter", label: "OpenRouter" }],
      provider: "openrouter",
      defaultModel: AI_PROVIDERS.openrouter.defaultModel,
    });
    // The owner's services are never offered to another account.
    expect(JSON.stringify(withKey)).not.toContain(WEBSITE_KEY);
  });

  it("shows the account's own limits and what is left of them today", async () => {
    await store.setAiLimits(KID_ID, { primer: 3, rules: 0, upgrades: 10 });
    await store.setJob(dayKey("aiprimer", KID_ID), NOW, { count: 2 });
    const answer = (await (await statusCall(kidToken)).json()) as StatusAnswer;
    expect(answer.limits).toEqual({ primer: 3, rules: 0, upgrades: 10 });
    expect(answer.left).toEqual({ primer: 1, rules: 0, upgrades: 10 });
  });

  it("gives the owner the service it asks for, and its first one for a service the website has no key for", async () => {
    process.env.MISTRAL_API_KEY = "mistral-key-not-real-0000001";
    expect(((await (await statusCall(ownerToken, "mistral")).json()) as StatusAnswer).provider).toBe("mistral");
    expect(((await (await statusCall(ownerToken, "together")).json()) as StatusAnswer).provider).toBe("mistral");
    // A service named by another account changes nothing: its own key decides.
    expect(((await (await statusCall(kidToken, "mistral")).json()) as StatusAnswer).available).toBe(false);
  });
});

// ---- GET /api/app/ai/models ---------------------------------------------------------------------------------------

describe("the model list", () => {
  it("lists the account's service, the default first", async () => {
    await store.setAiKey(KID_ID, { provider: "openrouter", sealedKey: sealAiKey(OR_KEY, NOW), savedAt: NOW });
    const { fn, calls } = fakeFetch((url) => (url.endsWith("/models") ? jsonBody({ data: [{ id: "other/model" }, { id: AI_PROVIDERS.openrouter.defaultModel }] }) : chatAnswer("ok")));
    vi.stubGlobal("fetch", fn);

    const answer = await modelsCall(kidToken);
    expect(answer.status).toBe(200);
    // The primer's picker (no ?feature=) starts on the primer's own thinking level.
    expect(await answer.json()).toEqual({
      models: [AI_PROVIDERS.openrouter.defaultModel, "other/model"],
      effort: "low",
      levels: { [AI_PROVIDERS.openrouter.defaultModel]: ["low", "high"], "other/model": ["low", "medium", "high"] },
    });
    expect(calls[0].url).toBe("https://openrouter.ai/api/v1/models");
    expect(headerOf(calls[0], "Authorization")).toBe(`Bearer ${OR_KEY}`);
  });

  it("asks for a key, or says the website has none, without asking any service", async () => {
    const never = fakeFetch(() => {
      throw new Error("must not be asked");
    });
    vi.stubGlobal("fetch", never.fn);

    const asked = await modelsCall(kidToken);
    expect(asked.status).toBe(400);
    expect(((await asked.json()) as { error: string }).error).toBe("Add your own AI key under Settings → AI key first.");

    delete process.env.OPENCODE_API_KEY;
    const none = await modelsCall(ownerToken);
    expect(none.status).toBe(400);
    expect(((await none.json()) as { error: string }).error).toBe("The AI isn't set up on this website.");
    expect(never.spy).not.toHaveBeenCalled();
  });
});

// ---- POST /api/app/aiprimer ---------------------------------------------------------------------------------------

describe("writing a primer from the phone", () => {
  it("writes it from the website's copy of the deck, and counts it for the day", async () => {
    await store.putSync(OWNER_ID, encode(appFile()), null, NOW);
    const { fn, calls } = fakeFetch(() =>
      jsonBody({ choices: [{ message: { content: "```\n# Plan\n- Sol Ring\n```" } }], usage: { completion_tokens: 120, reasoning_tokens: 100 } }),
    );
    vi.stubGlobal("fetch", fn);

    const answer = await primerCall({ deckId: DECK_ID, model: "my-model", focus: "CEDH", length: "SHORT", sections: ["plan", "weak"], startFrom: "Old words" }, ownerToken);
    expect(answer.status).toBe(200);
    const body = (await answer.json()) as PrimerAnswer;
    // The same answer the deck page gets: the cleaned text, the model and the numbers beside it.
    expect({ ...body, seconds: 0 }).toEqual({ text: "# Plan\n- Sol Ring", model: "my-model", left: DEFAULT_AI_LIMITS.primer - 1, seconds: 0, outputTokens: 120, reasoningTokens: 100 });
    expect(body.seconds).toBeGreaterThanOrEqual(0);

    expect(calls).toHaveLength(1);
    expect(calls[0].url).toBe("https://opencode.ai/inference/go/openai/v1/chat/completions");
    const request = sent(calls[0]);
    expect(request.model).toBe("my-model");
    expect(request.max_tokens).toBe(20000);
    expect(request.temperature).toBe(0.7);
    expect(request.messages.map((m) => m.role)).toEqual(["system", "user"]);
    expect(request.messages[1].content).toContain("Focus: cEDH");
    expect(request.messages[1].content).toContain("## Game plan");
    expect(request.messages[1].content).not.toContain("## Upgrade ideas");
    expect(request.messages[1].content).toContain("Old words");
    // The answer is the day's first, and the phone's numbers add up.
    expect((await store.job(dayKey("aiprimer", OWNER_ID)))!.info).toEqual({ count: 1 });
    expect(((await (await statusCall(ownerToken)).json()) as StatusAnswer).left.primer).toBe(DEFAULT_AI_LIMITS.primer - 1);
  });

  it("uses the account's own key and its own limits", async () => {
    await store.setAiKey(KID_ID, { provider: "openrouter", sealedKey: sealAiKey(OR_KEY, NOW), savedAt: NOW });
    await store.setAiLimits(KID_ID, { primer: 1, rules: 100, upgrades: 20 });
    await store.putSync(KID_ID, encode(appFile()), null, NOW);
    const { fn, calls } = fakeFetch(() => chatAnswer("A plan"));
    vi.stubGlobal("fetch", fn);

    const first = await primerCall({ deckId: DECK_ID, length: "FULL" }, kidToken);
    expect(first.status).toBe(200);
    expect(((await first.json()) as PrimerAnswer).left).toBe(0);
    expect(calls[0].url).toBe("https://openrouter.ai/api/v1/chat/completions");
    expect(headerOf(calls[0], "Authorization")).toBe(`Bearer ${OR_KEY}`);
    // Written with the service's own model, tuned for a tuned deck.
    expect(sent(calls[0]).model).toBe(AI_PROVIDERS.openrouter.defaultModel);
    expect(sent(calls[0]).max_tokens).toBe(24000);
    expect(sent(calls[0]).messages[1].content).toContain("Focus: Casual");
    for (const c of calls) expect(JSON.stringify(c.init)).not.toContain(WEBSITE_KEY);

    // Its one primer for the day is used up.
    const second = await primerCall({ deckId: DECK_ID }, kidToken);
    expect(second.status).toBe(400);
    expect(((await second.json()) as { error: string }).error).toBe("You've written 1 primers with AI today; more tomorrow.");
    expect(calls).toHaveLength(1);
  });

  it("answers 404 when the deck isn't in the website's copy of the sync file", async () => {
    const never = fakeFetch(() => {
      throw new Error("must not be asked");
    });
    vi.stubGlobal("fetch", never.fn);

    // Nothing synced at all.
    const empty = await primerCall({ deckId: DECK_ID }, ownerToken);
    expect(empty.status).toBe(404);
    expect(((await empty.json()) as { error: string }).error).toBe("That deck isn't on the website yet. Sync first.");

    // A sync file that doesn't hold that deck (and an id that can't be one).
    await store.putSync(OWNER_ID, encode(appFile()), null, NOW);
    for (const deckId of [999, "not-a-deck", null]) {
      const answer = await primerCall({ deckId }, ownerToken);
      expect(answer.status).toBe(404);
      expect(((await answer.json()) as { error: string }).error).toBe("That deck isn't on the website yet. Sync first.");
    }
    expect(never.spy).not.toHaveBeenCalled();
  });

  it("refuses a service the website has no key for, and a feature that is turned off", async () => {
    await store.putSync(OWNER_ID, encode(appFile()), null, NOW);
    const never = fakeFetch(() => {
      throw new Error("must not be asked");
    });
    vi.stubGlobal("fetch", never.fn);

    const refused = await primerCall({ deckId: DECK_ID, provider: "mistral" }, ownerToken);
    expect(refused.status).toBe(400);
    expect(((await refused.json()) as { error: string }).error).toBe("That AI service isn't set up on this website.");

    await store.setAiLimits(OWNER_ID, { primer: 0, rules: 100, upgrades: 20 });
    const off = await primerCall({ deckId: DECK_ID }, ownerToken);
    expect(off.status).toBe(400);
    expect(((await off.json()) as { error: string }).error).toBe("This AI feature is turned off under Settings → AI key.");
    expect(never.spy).not.toHaveBeenCalled();
  });
});
