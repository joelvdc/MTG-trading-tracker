import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// Daily AI limits per account (2026-12-01): the cleaning of the three numbers, the defaults, one use taken and finished,
// the messages a refused request gets, and Settings → AI key's own action for saving them. No test talks to the network.

type Session = { kind: "user"; accountId: number; username: string; admin: boolean; device: string };
/** Who the routes think is logged in; a test sets it to the owner or to another account. */
const who = vi.hoisted(() => ({ current: { kind: "user", accountId: 1, username: "owner", admin: true, device: "test" } as Session | null }));

vi.mock("@/lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/auth")>();
  return { ...actual, currentAccount: async () => who.current };
});

import { accountStore, resetMemoryStore, type AccountStore } from "@/lib/accounts";
import { DEFAULT_AI_LIMITS, finishAiUse, leftToday, limitsFor, MAX_AI_LIMIT, cleanAiLimits, startAiUse, utcDay } from "@/lib/ailimits";
import { MAX_PER_DAY } from "@/lib/aiprimershared";
import { GET as keyGet, POST as keyPost } from "@/app/api/account/aikey/route";

const NOW = 1_794_300_000_000;
const OWNER_ID = 1;
const USER_ID = 2;
/** The UTC day the counts belong to. */
const DAY = new Date(NOW).toISOString().slice(0, 10);
const keyOf = (feature: string, accountId = USER_ID, day = DAY) => `${feature}:${accountId}:${day}`;

let store: AccountStore;

const asOwner = () => {
  who.current = { kind: "user", accountId: OWNER_ID, username: "owner", admin: true, device: "test" };
};
const asUser = () => {
  who.current = { kind: "user", accountId: USER_ID, username: "kid", admin: false, device: "test" };
};

const body = (b: unknown, headers: Record<string, string> = { "content-type": "application/json", "x-requested-with": "mtgtrader" }) =>
  keyPost(new Request("https://mtgtrader.vercel.app/api/account/aikey", { method: "POST", headers, body: JSON.stringify(b) }));

const keyInfo = async () => (await (await keyGet()).json()) as { limits: unknown; maxLimit: unknown; error?: string };

beforeEach(async () => {
  process.env.SESSION_SECRET = Buffer.alloc(32, 7).toString("base64");
  process.env.DATABASE_URL = "memory";
  resetMemoryStore();
  store = accountStore()!;
  await store.create("owner", "x", true, NOW);
  await store.create("kid", "x", false, NOW);
  asUser();
});

afterEach(() => {
  vi.restoreAllMocks();
});

// ---- The three numbers --------------------------------------------------------------------------------------------

describe("cleanAiLimits", () => {
  it("takes a whole number from 0 to the most allowed each, and the default where one is missing", () => {
    expect(DEFAULT_AI_LIMITS).toEqual({ primer: MAX_PER_DAY, rules: 100, upgrades: 20 });
    expect(DEFAULT_AI_LIMITS.primer).toBe(20);
    expect(MAX_AI_LIMIT).toBe(1000);

    // Nothing, or nothing usable, is the default: a feature the owner never set stays as it was.
    expect(cleanAiLimits(null)).toEqual(DEFAULT_AI_LIMITS);
    expect(cleanAiLimits(undefined)).toEqual(DEFAULT_AI_LIMITS);
    expect(cleanAiLimits("nonsense")).toEqual(DEFAULT_AI_LIMITS);
    expect(cleanAiLimits({})).toEqual(DEFAULT_AI_LIMITS);
    expect(cleanAiLimits({ primer: "abc", rules: Number.NaN, upgrades: null })).toEqual(DEFAULT_AI_LIMITS);

    expect(cleanAiLimits({ primer: 0, rules: 1000, upgrades: 12.4 })).toEqual({ primer: 0, rules: 1000, upgrades: 12 });
    // Out of range: clamped, never refused.
    expect(cleanAiLimits({ primer: -5, rules: 9999, upgrades: 1000.7 })).toEqual({ primer: 0, rules: 1000, upgrades: 1000 });
    // A number as text is still a number (a form or a phone may send it that way).
    expect(cleanAiLimits({ primer: " 7 ", rules: "0", upgrades: "30" })).toEqual({ primer: 7, rules: 0, upgrades: 30 });
  });
});

describe("limitsFor", () => {
  it("answers the defaults until the account saves its own, and cleans what was saved", async () => {
    expect(await limitsFor(store, USER_ID)).toEqual(DEFAULT_AI_LIMITS);
    // No database at all: still the defaults, never an error.
    expect(await limitsFor(null, USER_ID)).toEqual(DEFAULT_AI_LIMITS);

    await store.setAiLimits(USER_ID, { primer: 5, rules: 0, upgrades: 40 });
    expect(await store.aiLimits(USER_ID)).toEqual({ primer: 5, rules: 0, upgrades: 40 });
    expect(await limitsFor(store, USER_ID)).toEqual({ primer: 5, rules: 0, upgrades: 40 });
    // One account's limits are its own.
    expect(await limitsFor(store, OWNER_ID)).toEqual(DEFAULT_AI_LIMITS);

    // Whatever is in the table is cleaned on the way out.
    await store.setAiLimits(USER_ID, { primer: -3, rules: 5000, upgrades: 2.6 });
    expect(await limitsFor(store, USER_ID)).toEqual({ primer: 0, rules: 1000, upgrades: 3 });

    // The memory store keeps a copy, so a reader can't change it by accident.
    const got = (await store.aiLimits(USER_ID))!;
    got.primer = 999;
    expect((await store.aiLimits(USER_ID))!.primer).toBe(-3);
  });
});

// ---- One use of a feature -----------------------------------------------------------------------------------------

describe("startAiUse and finishAiUse", () => {
  it("takes a use, counts only a finished one, and says what's left", async () => {
    const first = await startAiUse(store, USER_ID, "primer", NOW);
    expect(first).toEqual({ key: keyOf("aiprimer"), used: 0, limit: 20 });
    // The key is the one the deck page has always counted with, so the counts already there stay valid.
    expect(first.key).toBe(`aiprimer:${USER_ID}:${DAY}`);
    expect(DAY).toBe(utcDay(NOW));

    // Nothing is counted until the answer came back.
    expect(await store.job(first.key)).toBeNull();
    expect(await finishAiUse(store, first.key, first.used, NOW)).toBe(19);
    expect((await store.job(first.key))!.info).toEqual({ count: 1 });

    // The next look at the same day sees that count.
    expect(await startAiUse(store, USER_ID, "primer", NOW)).toMatchObject({ used: 1, limit: 20 });
    expect(await leftToday(store, USER_ID, NOW)).toEqual({ primer: 19, rules: 100, upgrades: 20 });

    // Each feature has its own count and its own name.
    expect((await startAiUse(store, USER_ID, "rules", NOW)).key).toBe(keyOf("airules"));
    expect((await startAiUse(store, USER_ID, "upgrades", NOW)).key).toBe(keyOf("aiupgrades"));
    expect((await startAiUse(store, USER_ID, "rules", NOW)).limit).toBe(100);
    expect((await startAiUse(store, USER_ID, "upgrades", NOW)).limit).toBe(20);

    // A new UTC day starts at nothing again.
    const tomorrow = NOW + 86_400_000;
    expect((await startAiUse(store, USER_ID, "primer", tomorrow)).used).toBe(0);
    expect((await leftToday(store, USER_ID, tomorrow)).primer).toBe(20);
  });

  it("counts up to the account's own limit, and answers what's left after the last one", async () => {
    await store.setAiLimits(USER_ID, { primer: 2, rules: 1, upgrades: 3 });
    const key = keyOf("aiprimer");

    expect(await startAiUse(store, USER_ID, "primer", NOW)).toMatchObject({ used: 0, limit: 2 });
    expect(await finishAiUse(store, key, 0, NOW)).toBe(1);
    expect(await startAiUse(store, USER_ID, "primer", NOW)).toMatchObject({ used: 1, limit: 2 });
    expect(await finishAiUse(store, key, 1, NOW)).toBe(0);
    // The room is gone now, and the message says how many were written.
    await expect(startAiUse(store, USER_ID, "primer", NOW)).rejects.toThrow("You've written 2 primers with AI today; more tomorrow.");
    expect(await leftToday(store, USER_ID, NOW)).toEqual({ primer: 0, rules: 1, upgrades: 3 });

    await store.setJob(keyOf("airules"), NOW, { count: 1 });
    await expect(startAiUse(store, USER_ID, "rules", NOW)).rejects.toThrow("You've asked 1 rules questions today; more tomorrow.");

    await store.setJob(keyOf("aiupgrades"), NOW, { count: 3 });
    await expect(startAiUse(store, USER_ID, "upgrades", NOW)).rejects.toThrow("You've used 3 AI suggestions today; more tomorrow.");
  });

  it("says a feature is turned off when its limit is 0, whatever the count", async () => {
    await store.setAiLimits(USER_ID, { primer: 0, rules: 0, upgrades: 0 });
    for (const feature of ["primer", "rules", "upgrades"] as const) {
      await expect(startAiUse(store, USER_ID, feature, NOW)).rejects.toThrow("This AI feature is turned off under Settings → AI key.");
    }
    expect(await leftToday(store, USER_ID, NOW)).toEqual({ primer: 0, rules: 0, upgrades: 0 });
    // Nothing was counted by the refused looks.
    expect(await store.job(keyOf("aiprimer"))).toBeNull();
  });

  it("never throws away an answer when the count can't be saved", async () => {
    const down: AccountStore = {
      ...store,
      setJob: async () => {
        throw new Error("the database is down");
      },
    };
    const use = await startAiUse(down, USER_ID, "primer", NOW);
    expect(await finishAiUse(down, use.key, use.used, NOW)).toBe(19);
    // A count that can't be read is no count at all, so the request goes ahead.
    const blind: AccountStore = {
      ...store,
      job: async () => {
        throw new Error("the database is down");
      },
    };
    expect(await startAiUse(blind, USER_ID, "primer", NOW)).toMatchObject({ used: 0, limit: 20 });
    expect(await leftToday(blind, USER_ID, NOW)).toEqual({ primer: 20, rules: 100, upgrades: 20 });
  });
});

// ---- Settings → AI key: the daily limits --------------------------------------------------------------------------

type LimitsAnswer = { note?: string; limits?: unknown; error?: string };

describe("the AI key route's limits action", () => {
  it("saves the three numbers cleaned, and answers them", async () => {
    const saved = await body({ action: "limits", primer: 5, rules: 0, upgrades: 30 });
    expect(saved.status).toBe(200);
    expect((await saved.json()) as LimitsAnswer).toEqual({ note: "Saved.", limits: { primer: 5, rules: 0, upgrades: 30 } });
    expect(await store.aiLimits(USER_ID)).toEqual({ primer: 5, rules: 0, upgrades: 30 });

    // What isn't a number where a number belongs is the default, and out of range is clamped.
    const cleaned = await body({ action: "limits", primer: "abc", rules: 5000, upgrades: -2 });
    expect((await cleaned.json()) as LimitsAnswer).toEqual({ note: "Saved.", limits: { primer: 20, rules: 1000, upgrades: 0 } });
    expect(await store.aiLimits(USER_ID)).toEqual({ primer: 20, rules: 1000, upgrades: 0 });

    // The panel reads them back with the most allowed.
    const info = await keyInfo();
    expect(info.limits).toEqual({ primer: 20, rules: 1000, upgrades: 0 });
    expect(info.maxLimit).toBe(1000);
  });

  it("keeps every account's limits its own, the owner's too", async () => {
    await body({ action: "limits", primer: 3, rules: 4, upgrades: 5 });
    expect(await store.aiLimits(USER_ID)).toEqual({ primer: 3, rules: 4, upgrades: 5 });
    expect(await store.aiLimits(OWNER_ID)).toBeNull();

    // The owner's account saves them like any other: they are about the website's key use, not about keys.
    asOwner();
    expect((await keyInfo()).limits).toEqual(DEFAULT_AI_LIMITS);
    expect(await body({ action: "limits", primer: 200, rules: 0, upgrades: 50 })).toHaveProperty("status", 200);
    expect(await store.aiLimits(OWNER_ID)).toEqual({ primer: 200, rules: 0, upgrades: 50 });
    expect(await store.aiLimits(USER_ID)).toEqual({ primer: 3, rules: 4, upgrades: 5 });
  });

  it("answers 403 without the website's own header and 401 without a login", async () => {
    const bare = await body({ action: "limits", primer: 1, rules: 1, upgrades: 1 }, { "content-type": "application/json" });
    expect(bare.status).toBe(403);
    expect(((await bare.json()) as LimitsAnswer).error).toBe("Not allowed.");
    expect(await store.aiLimits(USER_ID)).toBeNull();

    who.current = null;
    const out = await body({ action: "limits", primer: 1, rules: 1, upgrades: 1 });
    expect(out.status).toBe(401);
    expect(((await out.json()) as { loggedOut: boolean }).loggedOut).toBe(true);
    expect(await store.aiLimits(USER_ID)).toBeNull();
  });
});
