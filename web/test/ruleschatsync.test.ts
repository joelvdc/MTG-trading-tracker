import { afterAll, beforeEach, describe, expect, it, vi } from "vitest";

// The kept rules chats an account shares between its phones and the website (since 2026-12-02, app 1.126): checking a
// chat before it is kept, the newest-copy rule, the 50-chat limit, and the two routes (the website's pages with a
// session, a phone with its device token), which answer the same list.

type Session = { kind: "user"; accountId: number; username: string; admin: boolean; device: string };
const who = vi.hoisted(() => ({ current: null as Session | null }));

vi.mock("@/lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/auth")>();
  return { ...actual, currentAccount: async () => who.current };
});

import { accountStore, resetMemoryStore, type AccountStore } from "@/lib/accounts";
import { KEPT_CHATS } from "@/lib/ruleschats";
import { changeChats, chatById, chatList, cleanSyncedChat, MAX_CHAT_CHARS } from "@/lib/ruleschatsync";
import { addDevice } from "@/lib/users";
import { GET as webGet, POST as webPost } from "@/app/api/ruleschats/route";
import { GET as phoneGet, POST as phonePost } from "@/app/api/app/ruleschats/route";

const NOW = 1_794_000_000_000;
const env = { DATABASE_URL: process.env.DATABASE_URL, SESSION_SECRET: process.env.SESSION_SECRET };

let store: AccountStore;
let ownerId: number;
let kidId: number;
let ownerToken: string;

const sol = { name: "Sol Ring", scryfallId: "11111111-1111-1111-1111-111111111111", zone: "battlefield", controller: "me" };
const chat = (id: string, updated: number, text = "Can I respond?") => ({
  id,
  created: updated - 1000,
  updated,
  cards: [sol],
  messages: [
    { role: "user", text, cards: [sol] },
    { role: "assistant", text: "Yes.", model: "m", seconds: 2.5, left: 98 },
  ],
});

beforeEach(async () => {
  process.env.SESSION_SECRET = Buffer.alloc(32, 7).toString("base64");
  process.env.DATABASE_URL = "memory";
  resetMemoryStore();
  store = accountStore()!;
  const owner = (await store.create("owner", "x", true, NOW))!;
  const kid = (await store.create("kid", "x", false, NOW))!;
  ownerId = owner.id;
  kidId = kid.id;
  ownerToken = (await addDevice(store, owner, "Phone", NOW)).token;
  who.current = { kind: "user", accountId: ownerId, username: "owner", admin: true, device: "test" };
});

afterAll(() => {
  for (const [name, value] of Object.entries(env)) {
    if (value === undefined) delete process.env[name];
    else process.env[name] = value;
  }
});

describe("cleanSyncedChat", () => {
  it("keeps what a chat may hold and drops what it may not", () => {
    const clean = cleanSyncedChat({ ...chat("a", NOW), extra: 1, messages: [...chat("a", NOW).messages, { role: "system", text: "x" }, "junk"] });
    expect(clean).toEqual({
      id: "a",
      created: NOW - 1000,
      updated: NOW,
      cards: [sol],
      messages: [
        { role: "user", text: "Can I respond?", cards: [sol] },
        { role: "assistant", text: "Yes.", model: "m", seconds: 2.5, left: 98 },
      ],
    });
  });

  it("refuses a chat without an id or a date", () => {
    expect(() => cleanSyncedChat({ ...chat("a", NOW), id: "" })).toThrow("no id");
    expect(() => cleanSyncedChat({ ...chat("a", NOW), created: "x", updated: null })).toThrow("no date");
  });

  it("drops the oldest messages of a chat that is too big", () => {
    const long = "x".repeat(7_000);
    const messages = Array.from({ length: 40 }, (_, i) => ({ role: i % 2 === 0 ? "user" : "assistant", text: `${i} ${long}` }));
    const clean = cleanSyncedChat({ ...chat("a", NOW), messages });
    expect(JSON.stringify(clean.messages).length).toBeLessThanOrEqual(MAX_CHAT_CHARS);
    expect(clean.messages.at(-1)!.text.startsWith("39 ")).toBe(true);
    expect(clean.messages[0].role).toBe("user");
  });
});

describe("changeChats", () => {
  it("keeps chats newest first and reads one back with its messages", async () => {
    const list = await changeChats(store, ownerId, { chats: [chat("old", NOW - 5000), chat("new", NOW)] }, NOW);
    expect(list.map((c) => c.id)).toEqual(["new", "old"]);
    expect(list[0]).toEqual({ id: "new", created: NOW - 1000, updated: NOW, cards: [sol] });
    expect((await chatById(store, ownerId, "old"))!.messages).toHaveLength(2);
    // Another account sees none of them.
    expect(await chatList(store, kidId)).toEqual([]);
  });

  it("leaves a chat alone when an older copy of it comes", async () => {
    await changeChats(store, ownerId, { chats: [chat("a", NOW, "newer question")] }, NOW);
    await changeChats(store, ownerId, { chats: [chat("a", NOW - 5000, "older question")] }, NOW);
    expect((await chatById(store, ownerId, "a"))!.messages[0].text).toBe("newer question");
    await changeChats(store, ownerId, { chats: [chat("a", NOW + 5000, "newest question")] }, NOW + 10_000);
    expect((await chatById(store, ownerId, "a"))!.messages[0].text).toBe("newest question");
  });

  it("dates nothing later than now", async () => {
    const [kept] = await changeChats(store, ownerId, { chats: [chat("a", NOW + 99_999)] }, NOW);
    expect(kept.updated).toBe(NOW);
  });

  it(`keeps only the newest ${KEPT_CHATS}`, async () => {
    const chats = Array.from({ length: KEPT_CHATS }, (_, i) => chat(`c${i}`, NOW - 100_000 + i));
    await changeChats(store, ownerId, { chats }, NOW);
    const list = await changeChats(store, ownerId, { chats: [chat("newest", NOW)] }, NOW);
    expect(list).toHaveLength(KEPT_CHATS);
    expect(list[0].id).toBe("newest");
    expect(list.some((c) => c.id === "c0")).toBe(false);
  });

  it("forgets a chat", async () => {
    await changeChats(store, ownerId, { chats: [chat("a", NOW), chat("b", NOW - 1)] }, NOW);
    expect((await changeChats(store, ownerId, { delete: "a" }, NOW)).map((c) => c.id)).toEqual(["b"]);
  });

  it("refuses a request with nothing to do", async () => {
    await expect(changeChats(store, ownerId, {}, NOW)).rejects.toThrow("Nothing to change");
  });
});

describe("the routes", () => {
  const web = (body?: unknown, header = true, query = "") =>
    body === undefined
      ? webGet(new Request(`https://mtgtrader.vercel.app/api/ruleschats${query}`))
      : webPost(
          new Request("https://mtgtrader.vercel.app/api/ruleschats", {
            method: "POST",
            headers: { "content-type": "application/json", ...(header ? { "x-requested-with": "mtgtrader" } : {}) },
            body: JSON.stringify(body),
          }),
        );
  const phone = (token: string | null, body?: unknown, query = "") => {
    const headers: Record<string, string> = { "content-type": "application/json", ...(token ? { authorization: `Bearer ${token}` } : {}) };
    return body === undefined
      ? phoneGet(new Request(`https://mtgtrader.vercel.app/api/app/ruleschats${query}`, { headers }))
      : phonePost(new Request("https://mtgtrader.vercel.app/api/app/ruleschats", { method: "POST", headers, body: JSON.stringify(body) }));
  };

  it("refuses visitors who aren't logged in, and posts from other pages", async () => {
    who.current = null;
    expect((await web()).status).toBe(401);
    expect((await web({ chats: [] })).status).toBe(401);
    who.current = { kind: "user", accountId: ownerId, username: "owner", admin: true, device: "test" };
    expect((await web({ chats: [] }, false)).status).toBe(403);
    expect((await phone(null)).status).toBe(401);
    expect((await phone("not-a-token", { chats: [] })).status).toBe(401);
  });

  it("shares one list between the phone and the website", async () => {
    const saved = await phone(ownerToken, { chats: [chat("from-phone", Date.now() - 1000)] });
    expect(saved.status).toBe(200);
    const list = (await (await web()).json()) as { chats: { id: string }[] };
    expect(list.chats.map((c) => c.id)).toEqual(["from-phone"]);
    const one = (await (await web(undefined, true, "?id=from-phone")).json()) as { chat: { messages: unknown[] } };
    expect(one.chat.messages).toHaveLength(2);
    await web({ chats: [chat("from-web", Date.now())] });
    const fromPhone = (await (await phone(ownerToken)).json()) as { chats: { id: string }[] };
    expect(fromPhone.chats.map((c) => c.id)).toEqual(["from-web", "from-phone"]);
    const deleted = (await (await phone(ownerToken, { delete: "from-web" })).json()) as { chats: { id: string }[] };
    expect(deleted.chats.map((c) => c.id)).toEqual(["from-phone"]);
  });

  it("answers 404 for a chat that isn't kept", async () => {
    expect((await phone(ownerToken, undefined, "?id=gone")).status).toBe(404);
  });
});
