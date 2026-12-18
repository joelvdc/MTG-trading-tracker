import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// A default AI model per feature and account (2026-12-02): the table's round trip, the cleaning of a choice, the model a
// request writes with when it names none (only on the service the saved choice belongs to, and only while the service
// still offers it), and Settings → AI key's own action for saving and resetting one. No test talks to the network.

type Session = { kind: "user"; accountId: number; username: string; admin: boolean; device: string };
/** Who the routes think is logged in; a test sets it to the owner or to another account. */
const who = vi.hoisted(() => ({ current: { kind: "user", accountId: 1, username: "owner", admin: true, device: "test" } as Session | null }));

vi.mock("@/lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/auth")>();
  return { ...actual, currentAccount: async () => who.current };
});

import { accountStore, resetMemoryStore, type AccountStore } from "@/lib/accounts";
import { cleanAiModelChoice, effortOf, levelsByModel, savedChoice, startingEffort, withEffort, type AiModelChoice } from "@/lib/aimodels";
import { forgetModelLists, sealAiKey } from "@/lib/aiprimer";
import { AI_PROVIDERS, DEFAULT_MODEL, effortLevels, fitEffort, modelSettings } from "@/lib/aiprimershared";
import { aiRunFor } from "@/lib/airouteshared";
import { GET as keyGet, POST as keyPost } from "@/app/api/account/aikey/route";
import { GET as modelsGet } from "@/app/api/ai/models/route";
import { GET as phoneModelsGet } from "@/app/api/app/ai/models/route";
import { GET as statusGet } from "@/app/api/app/ai/route";
import { addDevice } from "@/lib/users";

const NOW = 1_794_300_000_000;
const OWNER_ID = 1;
const USER_ID = 2;
/** The website's own key, as OPENCODE_API_KEY holds it. */
const WEBSITE_KEY = "website-key-not-real-000";
const OR_KEY = "sk-or-v1-0000000000000000000002";

const env = {
  SESSION_SECRET: process.env.SESSION_SECRET,
  OPENCODE_API_KEY: process.env.OPENCODE_API_KEY,
  MISTRAL_API_KEY: process.env.MISTRAL_API_KEY,
  DATABASE_URL: process.env.DATABASE_URL,
};

let store: AccountStore;
let ownerToken: string;
let kidToken: string;

const asOwner = () => {
  who.current = { kind: "user", accountId: OWNER_ID, username: "owner", admin: true, device: "test" };
};
const asUser = () => {
  who.current = { kind: "user", accountId: USER_ID, username: "kid", admin: false, device: "test" };
};

const jsonBody = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

type Call = { url: string; init: RequestInit };
/** A fake fetch that records its calls; the handler gives each answer. */
function fakeFetch(handler: (url: string) => Response): { fn: typeof fetch; calls: Call[] } {
  const calls: Call[] = [];
  const fn = vi.fn(async (url: RequestInfo | URL, init?: RequestInit) => {
    calls.push({ url: String(url), init: init ?? {} });
    return handler(String(url));
  });
  return { fn: fn as unknown as typeof fetch, calls };
}

/** The fake service's model list: the models it offers, read by listModels. */
const modelList = (ids: string[]) => fakeFetch((url) => (url.endsWith("/models") ? jsonBody({ data: ids.map((id) => ({ id })) }) : jsonBody({ choices: [{ message: { content: "ok" } }] })));

const keyPostCall = (b: unknown) =>
  keyPost(new Request("https://mtgtrader.vercel.app/api/account/aikey", { method: "POST", headers: { "content-type": "application/json", "x-requested-with": "mtgtrader" }, body: JSON.stringify(b) }));

/** The website's model list, as Settings → AI key reads it for one row (with no service named). */
const modelsCall = (provider?: string) =>
  modelsGet(new Request(`https://mtgtrader.vercel.app/api/ai/models${provider ? `?provider=${encodeURIComponent(provider)}` : ""}`));

type KeyAnswer = {
  models?: Partial<Record<string, AiModelChoice>>;
  modelServices?: { id: string; label: string }[];
  error?: string;
  note?: string;
};
const keyInfo = async () => (await (await keyGet()).json()) as KeyAnswer;
const statusCall = (token: string) => statusGet(new Request("https://mtgtrader.vercel.app/api/app/ai", { headers: { authorization: `Bearer ${token}` } }));

beforeEach(async () => {
  process.env.SESSION_SECRET = Buffer.alloc(32, 7).toString("base64");
  process.env.OPENCODE_API_KEY = WEBSITE_KEY;
  // The website's own key is Mistral's only when this is set: no test starts with one.
  delete process.env.MISTRAL_API_KEY;
  process.env.DATABASE_URL = "memory";
  resetMemoryStore();
  forgetModelLists();
  store = accountStore()!;
  const owner = (await store.create("owner", "x", true, NOW))!;
  const kid = (await store.create("kid", "x", false, NOW))!;
  ownerToken = (await addDevice(store, owner, "Phone", NOW)).token;
  kidToken = (await addDevice(store, kid, "Phone", NOW)).token;
  // The other account writes with its own OpenRouter key.
  await store.setAiKey(USER_ID, { provider: "openrouter", sealedKey: sealAiKey(OR_KEY, NOW), savedAt: NOW });
  asUser();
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

// ---- Cleaned choices --------------------------------------------------------------------------------------------------

describe("cleanAiModelChoice", () => {
  it("takes a known service and a model id without spaces, and nothing else", () => {
    expect(cleanAiModelChoice({ provider: "opencode-go", model: DEFAULT_MODEL })).toEqual({ provider: "opencode-go", model: DEFAULT_MODEL });
    // The model id is trimmed, so a stray space around it is no mistake.
    expect(cleanAiModelChoice({ provider: "openrouter", model: "  deepseek/deepseek-v4.1-flash " })).toEqual({ provider: "openrouter", model: "deepseek/deepseek-v4.1-flash" });
    for (const raw of [null, undefined, "opencode-go", {}, { provider: "together", model: "m" }, { provider: "opencode-go", model: "" }, { provider: "opencode-go", model: "   " }]) {
      expect(cleanAiModelChoice(raw)).toBeNull();
    }
    // A space inside the id, or a model id beyond the length kept, is refused.
    expect(cleanAiModelChoice({ provider: "opencode-go", model: "two words" })).toBeNull();
    expect(cleanAiModelChoice({ provider: "opencode-go", model: "x".repeat(201) })).toBeNull();
    expect(cleanAiModelChoice({ provider: "opencode-go", model: "x".repeat(200) })).toEqual({ provider: "opencode-go", model: "x".repeat(200) });
  });
});

// ---- The store's table ------------------------------------------------------------------------------------------------

describe("the store's saved models", () => {
  it("keeps one choice per account and feature, replaces it, and deletes it again", async () => {
    // Nothing saved: no entry for any feature.
    expect(await store.aiModels(USER_ID)).toEqual({});
    expect(await savedChoice(store, USER_ID, "primer")).toBeNull();

    await store.setAiModel(USER_ID, "primer", { provider: "openrouter", model: "a/one" }, NOW);
    await store.setAiModel(USER_ID, "upgrades", { provider: "openrouter", model: "a/two" }, NOW);
    expect(await store.aiModels(USER_ID)).toEqual({ primer: { provider: "openrouter", model: "a/one" }, upgrades: { provider: "openrouter", model: "a/two" } });
    // The two features that share the daily limit keep their own model.
    expect(await savedChoice(store, USER_ID, "rules")).toBeNull();
    expect(await savedChoice(store, USER_ID, "primer")).toEqual({ provider: "openrouter", model: "a/one" });

    // One account's rows are its own.
    expect(await store.aiModels(OWNER_ID)).toEqual({});

    // A second save replaces the row instead of adding one.
    await store.setAiModel(USER_ID, "primer", { provider: "openrouter", model: "a/three" }, NOW);
    expect((await store.aiModels(USER_ID)).primer).toEqual({ provider: "openrouter", model: "a/three" });

    // What is handed out is a copy: a reader can't change the table by accident.
    const got = await store.aiModels(USER_ID);
    got.primer!.model = "changed";
    expect((await store.aiModels(USER_ID)).primer!.model).toBe("a/three");

    // Null deletes one row, and the others stay.
    await store.setAiModel(USER_ID, "primer", null, NOW);
    expect(await store.aiModels(USER_ID)).toEqual({ upgrades: { provider: "openrouter", model: "a/two" } });
    expect(await savedChoice(store, USER_ID, "primer")).toBeNull();

    // No store at all is no saved choice, never an error.
    expect(await savedChoice(null, USER_ID, "upgrades")).toBeNull();
  });
});

// ---- Which model a request writes with --------------------------------------------------------------------------------

describe("aiRunFor with a saved model", () => {
  const owner = { accountId: OWNER_ID, admin: true };

  it("uses the account's saved model for the feature, on the service it saved", async () => {
    await store.setAiModel(OWNER_ID, "primer", { provider: "opencode-go", model: "saved-model" }, NOW);
    const { fn, calls } = modelList(["saved-model", "other-model"]);
    vi.stubGlobal("fetch", fn);

    const run = await aiRunFor(owner, store, {}, "primer");
    expect(run.access.provider).toBe("opencode-go");
    expect(run.model).toBe("saved-model");
    // The list was asked for once, with the website's own key.
    expect(calls).toHaveLength(1);
    expect(calls[0].url).toBe("https://opencode.ai/inference/go/v1/models");
    expect((calls[0].init.headers as Record<string, string>).Authorization).toBe(`Bearer ${WEBSITE_KEY}`);

    // The saved model is kept for its own feature: another feature starts on the service's default.
    const rules = await aiRunFor(owner, store, {}, "rules");
    expect(rules.model).toBe(AI_PROVIDERS["opencode-go"].defaultModel);
  });

  it("is ignored when the request names a model or a service", async () => {
    await store.setAiModel(OWNER_ID, "rules", { provider: "opencode-go", model: "saved-model" }, NOW);
    const never = fakeFetch(() => {
      throw new Error("must not be asked");
    });
    vi.stubGlobal("fetch", never.fn);

    // A model of its own is used as it is, and no list is read for it.
    expect((await aiRunFor(owner, store, { model: "my-model" }, "rules")).model).toBe("my-model");
    // A service of its own starts on that service's default.
    expect((await aiRunFor(owner, store, { provider: "opencode-go" }, "rules")).model).toBe(DEFAULT_MODEL);
    expect(never.calls).toHaveLength(0);
    // The model named is remembered as the feature's last choice (since 1.127), so a request that names nothing (an
    // empty name names nothing) writes with it (its list can't be read here, so it is kept).
    expect((await store.aiModels(OWNER_ID)).rules).toEqual({ provider: "opencode-go", model: "my-model" });
    expect((await aiRunFor(owner, store, { model: "" }, "rules")).model).toBe("my-model");
    // Another feature's choice stays as it was.
    expect((await store.aiModels(OWNER_ID)).primer).toBeUndefined();
  });

  it("is ignored for another account when it belongs to another service", async () => {
    const kid = { accountId: USER_ID, admin: false };
    // Its own key is OpenRouter's, so a choice saved for OpenCode Go can't be used: the service's default is written.
    await store.setAiModel(USER_ID, "primer", { provider: "opencode-go", model: "saved-model" }, NOW);
    const { fn, calls } = modelList(["some/model"]);
    vi.stubGlobal("fetch", fn);
    const wrong = await aiRunFor(kid, store, {}, "primer");
    expect(wrong.access.provider).toBe("openrouter");
    expect(wrong.model).toBe(AI_PROVIDERS.openrouter.defaultModel);

    // Saved for its own service, it is the one written with.
    await store.setAiModel(USER_ID, "primer", { provider: "openrouter", model: "some/model" }, NOW);
    const right = await aiRunFor(kid, store, {}, "primer");
    expect(right.access.provider).toBe("openrouter");
    expect(right.model).toBe("some/model");
    // Its own key went to its own service, and the website's key never left for it.
    expect(calls[0].url).toBe("https://openrouter.ai/api/v1/models");
    expect((calls[0].init.headers as Record<string, string>).Authorization).toBe(`Bearer ${OR_KEY}`);
  });

  it("falls back to the service's default when the service no longer offers the model", async () => {
    await store.setAiModel(OWNER_ID, "upgrades", { provider: "opencode-go", model: "gone-model" }, NOW);
    const { fn } = modelList(["still-here", DEFAULT_MODEL]);
    vi.stubGlobal("fetch", fn);
    expect((await aiRunFor(owner, store, {}, "upgrades")).model).toBe(AI_PROVIDERS["opencode-go"].defaultModel);
  });

  it("keeps the saved model when the list can't be read", async () => {
    await store.setAiModel(OWNER_ID, "upgrades", { provider: "opencode-go", model: "kept-model" }, NOW);
    // The service answers 500, or doesn't answer at all.
    vi.stubGlobal("fetch", fakeFetch(() => jsonBody({ error: "down" }, 500)).fn);
    expect((await aiRunFor(owner, store, {}, "upgrades")).model).toBe("kept-model");
    vi.stubGlobal(
      "fetch",
      fakeFetch(() => {
        throw new Error("no network");
      }).fn,
    );
    expect((await aiRunFor(owner, store, {}, "upgrades")).model).toBe("kept-model");
  });

  it("leaves every other request as it was", async () => {
    // The owner's account still refuses a service the website has no key for.
    await expect(aiRunFor(owner, store, { provider: "mistral" }, "primer")).rejects.toThrow("That AI service isn't set up on this website.");
    // An account without a key is still asked for one.
    await store.setAiKey(USER_ID, null);
    await expect(aiRunFor({ accountId: USER_ID, admin: false }, store, {}, "rules")).rejects.toThrow("Add your own AI key under Settings → AI key first.");
  });
});

// ---- Settings → AI key: the default models ----------------------------------------------------------------------------

describe("the AI key route's models action", () => {
  it("saves one feature's model and resets it again", async () => {
    const saved = await keyPostCall({ action: "models", feature: "primer", provider: "openrouter", model: "some/model" });
    expect(saved.status).toBe(200);
    expect((await saved.json()) as KeyAnswer).toEqual({ note: "Saved." });
    expect(await store.aiModels(USER_ID)).toEqual({ primer: { provider: "openrouter", model: "some/model" } });

    // The panel reads it back with the services it may pick from.
    const info = await keyInfo();
    expect(info.models).toEqual({ primer: { provider: "openrouter", model: "some/model" } });
    expect(info.modelServices).toEqual([{ id: "openrouter", label: "OpenRouter" }]);

    // Reset deletes the row and leaves the other features alone.
    await keyPostCall({ action: "models", feature: "rules", provider: "openrouter", model: "another/model" });
    const reset = await keyPostCall({ action: "models", feature: "primer", reset: true });
    expect(reset.status).toBe(200);
    expect(await store.aiModels(USER_ID)).toEqual({ rules: { provider: "openrouter", model: "another/model" } });
  });

  it("refuses an unknown feature, a service the account can't use, and a model that isn't one", async () => {
    const badFeature = await keyPostCall({ action: "models", feature: "image", provider: "openrouter", model: "some/model" });
    expect(badFeature.status).toBe(400);
    expect(((await badFeature.json()) as KeyAnswer).error).toBe("Pick one of the three AI features.");

    // Its key is OpenRouter's, so it can't keep a model for Mistral.
    const badService = await keyPostCall({ action: "models", feature: "primer", provider: "mistral", model: "some/model" });
    expect(badService.status).toBe(400);
    expect(((await badService.json()) as KeyAnswer).error).toBe("That AI service isn't one this account can use.");

    const badModel = await keyPostCall({ action: "models", feature: "primer", provider: "openrouter", model: "two words" });
    expect(badModel.status).toBe(400);
    expect(((await badModel.json()) as KeyAnswer).error).toBe("Pick a model.");

    expect(await store.aiModels(USER_ID)).toEqual({});
  });

  it("keeps the owner's models on the website's own services", async () => {
    asOwner();
    expect((await keyInfo()).modelServices).toEqual([{ id: "opencode-go", label: "OpenCode Go" }]);

    const saved = await keyPostCall({ action: "models", feature: "upgrades", provider: "opencode-go", model: "saved-model" });
    expect(saved.status).toBe(200);
    expect(await store.aiModels(OWNER_ID)).toEqual({ upgrades: { provider: "opencode-go", model: "saved-model" } });

    // The website has no Mistral key, so the owner can't keep a Mistral model either.
    const noKey = await keyPostCall({ action: "models", feature: "rules", provider: "mistral", model: "m" });
    expect(noKey.status).toBe(400);
    expect(await store.aiModels(OWNER_ID)).toEqual({ upgrades: { provider: "opencode-go", model: "saved-model" } });
  });

  it("answers no services, and keeps nothing, for an account without a key", async () => {
    await store.setAiKey(USER_ID, null);
    expect((await keyInfo()).modelServices).toEqual([]);
    const refused = await keyPostCall({ action: "models", feature: "primer", provider: "openrouter", model: "some/model" });
    expect(refused.status).toBe(400);
    expect(await store.aiModels(USER_ID)).toEqual({});
  });
});

// ---- What Settings → AI key reads for its rows ------------------------------------------------------------------------

describe("the website's model list", () => {
  it("answers the service's own default beside the model the dialog starts on", async () => {
    asOwner();
    // The primer is saved on a model that isn't the service's default: the dialog starts on it, the rows don't.
    await store.setAiModel(OWNER_ID, "primer", { provider: "opencode-go", model: "saved-model" }, NOW);
    const { fn } = modelList(["saved-model", "another-model", DEFAULT_MODEL]);
    vi.stubGlobal("fetch", fn);

    const answer = (await (await modelsCall()).json()) as { models: string[]; defaultModel: string; serviceDefault: string };
    // The saved primer model comes first and is what the dialog starts on.
    expect(answer.models[0]).toBe("saved-model");
    expect(answer.defaultModel).toBe("saved-model");
    // The service's own default is what a row of any feature falls back to (saving it resets the row).
    expect(answer.serviceDefault).toBe(DEFAULT_MODEL);
    expect(answer.serviceDefault).toBe(AI_PROVIDERS["opencode-go"].defaultModel);

    // Another account's list answers its own default the same way, on the service its key belongs to.
    asUser();
    await store.setAiModel(USER_ID, "primer", { provider: "openrouter", model: "saved/or" }, NOW);
    vi.stubGlobal("fetch", modelList(["saved/or", AI_PROVIDERS.openrouter.defaultModel]).fn);
    const kid = (await (await modelsCall()).json()) as { defaultModel: string; serviceDefault: string };
    expect(kid.defaultModel).toBe("saved/or");
    expect(kid.serviceDefault).toBe(AI_PROVIDERS.openrouter.defaultModel);
  });

  it("answers the service's default as well when the list can't be read", async () => {
    asOwner();
    await store.setAiModel(OWNER_ID, "primer", { provider: "opencode-go", model: "saved-model" }, NOW);
    vi.stubGlobal("fetch", fakeFetch(() => jsonBody({ error: "down" }, 500)).fn);

    const answer = (await (await modelsCall()).json()) as { models: string[]; defaultModel: string; serviceDefault: string; error?: string };
    expect(answer.models).toEqual([DEFAULT_MODEL]);
    expect(answer.defaultModel).toBe(DEFAULT_MODEL);
    expect(answer.serviceDefault).toBe(DEFAULT_MODEL);
    expect(answer.error).toBe("The AI didn't answer (500).");
  });
});

// ---- What the phone starts on ---------------------------------------------------------------------------------------

describe("the phone's AI status", () => {
  it("starts the primer on the saved model, with its service first", async () => {
    process.env.MISTRAL_API_KEY = "mistral-key-not-real-0000001";
    await store.setAiModel(OWNER_ID, "primer", { provider: "opencode-go", model: "saved-model" }, NOW);
    const answer = (await (await statusCall(ownerToken)).json()) as { services: { id: string }[]; provider: string; defaultModel: string };
    expect(answer.services.map((s) => s.id)).toEqual(["opencode-go", "mistral"]);
    expect(answer.provider).toBe("opencode-go");
    expect(answer.defaultModel).toBe("saved-model");

    // Another account's saved model counts only on its own key's service.
    await store.setAiModel(USER_ID, "primer", { provider: "mistral", model: "saved-model" }, NOW);
    const kid = (await (await statusCall(kidToken)).json()) as { services: { id: string }[]; provider: string; defaultModel: string };
    expect(kid.services.map((s) => s.id)).toEqual(["openrouter"]);
    expect(kid.provider).toBe("openrouter");
    expect(kid.defaultModel).toBe(AI_PROVIDERS.openrouter.defaultModel);
  });
});

// ---- The thinking level (app 1.136) -----------------------------------------------------------------------------------

describe("the thinking level", () => {
  const owner = { accountId: OWNER_ID, admin: true };
  const never = () =>
    fakeFetch(() => {
      throw new Error("must not be asked");
    });

  it("knows low, medium, high and max only", () => {
    expect(["low", "medium", "high", "max"].map(effortOf)).toEqual(["low", "medium", "high", "max"]);
    for (const other of ["none", "HIGH", "", null, undefined, 2]) expect(effortOf(other)).toBeNull();
  });

  it("starts on the feature's last level, else its default", () => {
    expect(startingEffort(null, "rules", "m")).toBe("medium");
    expect(startingEffort(null, "primer", "m")).toBe("low");
    expect(startingEffort(null, "upgrades", "m")).toBe("low");
    expect(startingEffort({ provider: "mistral", model: "m" }, "rules", "m")).toBe("medium");
    expect(startingEffort({ provider: "mistral", model: "m", effort: "high" }, "rules", "m")).toBe("high");
  });

  it("is fitted to the model: no Medium on Mistral 5 Flash and DeepSeek, and Max for rules questions only (1.138)", () => {
    for (const id of ["mistral-5-flash", "mistral-5-0-flash", "mistral-flash-5-0", "deepseek-v4.1-flash", "deepseek-v4-1-flash-1017", "deepseek/deepseek-v4.1-flash", "zai-glm-5-3-flash"]) {
      expect(effortLevels(id, "rules")).toEqual(["low", "high", "max"]);
      expect(effortLevels(id, "primer")).toEqual(["low", "high"]);
      expect(startingEffort(null, "rules", id)).toBe("low");
      expect(startingEffort({ provider: "mistral", model: id, effort: "medium" }, "rules", id)).toBe("low");
      expect(startingEffort({ provider: "mistral", model: id, effort: "max" }, "rules", id)).toBe("max");
    }
    expect(effortLevels("mistral-large-4", "rules")).toEqual(["low", "medium", "high"]);
    expect(fitEffort("max", ["low", "medium", "high"])).toBe("high");
    expect(fitEffort("low", ["high"])).toBe("high");
    expect(levelsByModel(["mistral-5-flash", "mistral-large-4"], "upgrades")).toEqual({ "mistral-5-flash": ["low", "high"], "mistral-large-4": ["low", "medium", "high"] });
  });

  it("skips naming the rules on Mistral 5 Flash only", () => {
    expect(["mistral-5-flash", "mistral-5-0-flash"].map((m) => modelSettings(m).skipRulePick)).toEqual([true, true]);
    for (const id of ["mistral-5-nano", "mistral-large-4", "deepseek-v4-1-flash-1017"]) expect(modelSettings(id).skipRulePick).toBeUndefined();
  });

  it("gives an answer on high twice the room, at most 32,000 tokens", () => {
    expect(withEffort({ maxTokens: 8000, temperature: 0 }, "low")).toEqual({ maxTokens: 8000, temperature: 0, reasoningEffort: "low" });
    expect(withEffort({ maxTokens: 8000 }, "medium")).toEqual({ maxTokens: 8000, reasoningEffort: "medium" });
    expect(withEffort({ maxTokens: 8000 }, "high")).toEqual({ maxTokens: 16_000, reasoningEffort: "high" });
    expect(withEffort({ maxTokens: 16_000 }, "high").maxTokens).toBe(32_000);
    expect(withEffort({ maxTokens: 20_000 }, "high").maxTokens).toBe(32_000);
    expect(withEffort({ maxTokens: 8_000 }, "max")).toEqual({ maxTokens: 32_000, reasoningEffort: "max" });
  });

  it("is kept with a cleaned choice only when it is a level", () => {
    expect(cleanAiModelChoice({ provider: "mistral", model: "m", effort: "high" })).toEqual({ provider: "mistral", model: "m", effort: "high" });
    expect(cleanAiModelChoice({ provider: "mistral", model: "m", effort: "most" })).toEqual({ provider: "mistral", model: "m" });
  });

  it("is the request's own, and is remembered with the model", async () => {
    vi.stubGlobal("fetch", never().fn);
    expect((await aiRunFor(owner, store, { model: "my-model", effort: "high" }, "rules")).effort).toBe("high");
    expect((await store.aiModels(OWNER_ID)).rules).toEqual({ provider: "opencode-go", model: "my-model", effort: "high" });
    // A request that names neither starts on the remembered level; another feature keeps its own default.
    expect((await aiRunFor(owner, store, { model: "my-model" }, "rules")).effort).toBe("high");
    expect((await aiRunFor(owner, store, { model: "my-model" }, "primer")).effort).toBe("low");
  });

  it("stays as it was when an older phone names a model but no level", async () => {
    await store.setAiModel(OWNER_ID, "upgrades", { provider: "opencode-go", model: "old-model", effort: "high" }, NOW);
    vi.stubGlobal("fetch", never().fn);
    const run = await aiRunFor(owner, store, { model: "new-model" }, "upgrades");
    expect(run).toMatchObject({ model: "new-model", effort: "high" });
    expect((await store.aiModels(OWNER_ID)).upgrades).toEqual({ provider: "opencode-go", model: "new-model", effort: "high" });
  });

  it("falls back to the feature's default for a level it doesn't know", async () => {
    vi.stubGlobal("fetch", never().fn);
    expect((await aiRunFor(owner, store, { model: "m", effort: "most" }, "rules")).effort).toBe("medium");
    // Nothing about the level was saved, so the remembered choice has none.
    expect((await store.aiModels(OWNER_ID)).rules).toEqual({ provider: "opencode-go", model: "m" });
  });

  it("is remembered as the level the model really has when an older phone asks for Medium (1.138)", async () => {
    vi.stubGlobal("fetch", never().fn);
    expect((await aiRunFor(owner, store, { model: "deepseek-v4.1-flash", effort: "medium" }, "rules")).effort).toBe("low");
    expect((await store.aiModels(OWNER_ID)).rules).toEqual({ provider: "opencode-go", model: "deepseek-v4.1-flash", effort: "low" });
    expect((await aiRunFor(owner, store, { model: "deepseek-v4.1-flash", effort: "max" }, "primer")).effort).toBe("high");
  });

  it("reaches the pickers with each model's levels, and Max only a phone that knows it (1.138)", async () => {
    asOwner();
    await store.setAiModel(OWNER_ID, "rules", { provider: "opencode-go", model: "deepseek-v4.1-flash", effort: "max" }, NOW);
    vi.stubGlobal("fetch", modelList(["deepseek-v4.1-flash", "other-model"]).fn);
    const levels = { "deepseek-v4.1-flash": ["low", "high", "max"], "other-model": ["low", "medium", "high"] };
    expect(await (await modelsGet(new Request("http://localhost/api/ai/models?feature=rules"))).json()).toMatchObject({ effort: "max", levels });
    const phone = async (query: string) =>
      (await phoneModelsGet(new Request(`http://localhost/api/app/ai/models?feature=rules${query}`, { headers: { Authorization: `Bearer ${ownerToken}` } }))).json();
    expect(await phone("&max=1")).toMatchObject({ effort: "max", levels });
    expect(await phone("")).toMatchObject({ effort: "high" });
  });

  it("is what the website's picker starts on", async () => {
    asOwner();
    await store.setAiModel(OWNER_ID, "rules", { provider: "opencode-go", model: "saved-model", effort: "high" }, NOW);
    vi.stubGlobal("fetch", modelList(["saved-model"]).fn);
    const rules = (await (await modelsGet(new Request("http://localhost/api/ai/models?feature=rules"))).json()) as { effort: string };
    expect(rules.effort).toBe("high");
    const primer = (await (await modelsGet(new Request("http://localhost/api/ai/models?feature=primer"))).json()) as { effort: string };
    expect(primer.effort).toBe("low");
  });
});
