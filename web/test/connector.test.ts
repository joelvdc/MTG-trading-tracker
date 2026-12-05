import { readFileSync } from "node:fs";
import path from "node:path";
import { beforeEach, describe, expect, it, vi } from "vitest";

// The Claude connector: a read-only MCP server at /api/mcp/<key>, and Settings → Claude connector to make the key.

const NOW = Date.UTC(2026, 11, 5, 10);
let cookie: string | undefined;

vi.mock("next/headers", () => ({ cookies: async () => ({ get: (n: string) => (n === "mtgt_session" && cookie ? { value: cookie } : undefined) }) }));

import { accountStore, resetMemoryStore } from "@/lib/accounts";
import { addDevice } from "@/lib/users";
import { encode, parse } from "@/lib/syncfile";
import { seal, type UserSession } from "@/lib/session";
import { CONNECTOR_TOOLS, handleRpc } from "@/lib/connector";
import { GET as getSetting, POST as postSetting } from "@/app/api/account/connector/route";
import { GET as getMcp, POST as postMcp } from "@/app/api/mcp/[key]/route";

const text = () => readFileSync(path.join(__dirname, "fixtures", "app-sync.json"), "utf8");
const setting = (body: object) =>
  postSetting(new Request("https://mtgtrader.vercel.app/api/account/connector", { method: "POST", headers: { "x-requested-with": "mtgtrader" }, body: JSON.stringify(body) }));
const mcp = (key: string, body: unknown) =>
  postMcp(new Request(`https://mtgtrader.vercel.app/api/mcp/${key}`, { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body) }), {
    params: Promise.resolve({ key }),
  });
const call = (id: number, name: string, args: object = {}) => ({ jsonrpc: "2.0", id, method: "tools/call", params: { name, arguments: args } });
const toolText = async (r: Response) => ((await r.json()) as { result: { content: { text: string }[] } }).result.content[0].text;

beforeEach(async () => {
  process.env.DATABASE_URL = "memory";
  resetMemoryStore();
  process.env.SESSION_SECRET = Buffer.alloc(32, 7).toString("base64");
  const store = accountStore()!;
  const account = (await store.create("joel", "x", true, NOW))!;
  await store.putSync(account.id, encode(parse(text())), null, NOW);
  const device = await addDevice(store, account, "Website", NOW);
  const session: UserSession = { kind: "user", accountId: account.id, username: "joel", admin: true, device: device.id };
  cookie = seal(session, 30 * 86_400_000);
});

async function newKey(): Promise<string> {
  const r = await setting({ action: "new" });
  expect(r.status).toBe(200);
  const url = ((await r.json()) as { url: string }).url;
  expect(url).toMatch(/^https:\/\/mtgtrader\.vercel\.app\/api\/mcp\/[A-Za-z0-9_-]{43}$/);
  return url.split("/").pop()!;
}

describe("Settings → Claude connector", () => {
  it("needs a login and the website's own pages", async () => {
    cookie = undefined;
    expect((await getSetting()).status).toBe(401);
    expect((await postSetting(new Request("https://x/api/account/connector", { method: "POST", body: "{}" }))).status).toBe(403);
  });

  it("makes, replaces and removes the address; only the newest works", async () => {
    expect(await (await getSetting()).json()).toEqual({ on: false });
    const first = await newKey();
    expect((await mcp(first, { jsonrpc: "2.0", id: 1, method: "ping" })).status).toBe(200);
    const second = await newKey();
    expect((await mcp(first, { jsonrpc: "2.0", id: 1, method: "ping" })).status).toBe(404);
    expect((await mcp(second, { jsonrpc: "2.0", id: 1, method: "ping" })).status).toBe(200);
    expect(await setting({ action: "remove" })).toHaveProperty("status", 200);
    expect((await mcp(second, { jsonrpc: "2.0", id: 1, method: "ping" })).status).toBe(404);
  });
});

describe("/api/mcp/<key>", () => {
  it("refuses unknown and malformed keys", async () => {
    expect((await mcp("short", { jsonrpc: "2.0", id: 1, method: "ping" })).status).toBe(404);
    expect((await mcp("A".repeat(43), { jsonrpc: "2.0", id: 1, method: "ping" })).status).toBe(404);
    expect((await getMcp()).status).toBe(405);
  });

  it("speaks MCP: initialize, a notification, tools/list", async () => {
    const key = await newKey();
    const init = (await (await mcp(key, { jsonrpc: "2.0", id: 1, method: "initialize", params: { protocolVersion: "2025-06-18", capabilities: {}, clientInfo: { name: "t", version: "1" } } })).json()) as {
      result: { protocolVersion: string; capabilities: object; serverInfo: { name: string } };
    };
    expect(init.result.protocolVersion).toBe("2025-06-18");
    expect(init.result.capabilities).toEqual({ tools: { listChanged: false } });
    expect(init.result.serverInfo.name).toBe("mtg-trader");
    expect((await mcp(key, { jsonrpc: "2.0", method: "notifications/initialized" })).status).toBe(202);
    const list = (await (await mcp(key, { jsonrpc: "2.0", id: 2, method: "tools/list" })).json()) as { result: { tools: { name: string; annotations: { readOnlyHint: boolean } }[] } };
    expect(list.result.tools.map((t) => t.name)).toEqual(CONNECTOR_TOOLS.map((t) => t.name));
    expect(list.result.tools.every((t) => t.annotations.readOnlyHint)).toBe(true);
    const unknown = (await (await mcp(key, { jsonrpc: "2.0", id: 3, method: "resources/list" })).json()) as { error: { code: number } };
    expect(unknown.error.code).toBe(-32601);
  });

  it("reads the decks, the collection and the wishlist, and counts the uses", async () => {
    const key = await newKey();
    expect(await toolText(await mcp(key, call(1, "overview")))).toContain("Collection: 1 copies of 1 different cards");
    expect(await toolText(await mcp(key, call(2, "list_decks")))).toContain("Vohar Danse (id 10710772) · commander: Vohar");
    const deck = await toolText(await mcp(key, call(3, "get_deck", { deck: "vohar" })));
    expect(deck).toContain("## Ramp (1)");
    expect(deck).toContain("1 Sol Ring [own 1]");
    expect(await toolText(await mcp(key, call(4, "get_deck", { deck: "nothing like it" })))).toContain("No deck matches");
    expect(await toolText(await mcp(key, call(5, "search_collection", { text: "sol" })))).toMatch(/^Sol Ring\n {2}1× /);
    expect(await toolText(await mcp(key, call(6, "list_collection")))).toBe("Cards 1–1 of 1 (copies, then name):\n1 Sol Ring");
    expect(await toolText(await mcp(key, call(7, "check_cards", { names: ["Sol Ring", "Rhystic Study"] })))).toBe(
      "Sol Ring: own 1; in Vohar Danse ×1; on the wishlist\nRhystic Study: own 0; in no deck; on the wishlist",
    );
    expect(await toolText(await mcp(key, call(8, "wishlist")))).toContain("Rhystic Study");
    expect(((await (await getSetting()).json()) as { uses: number }).uses).toBe(8);
  });

  it("answers a batch, and an unknown tool as an error", async () => {
    const key = await newKey();
    const r = (await (await mcp(key, [call(1, "overview"), call(2, "nope")])).json()) as { id: number; error?: { code: number } }[];
    expect(r.map((x) => x.id)).toEqual([1, 2]);
    expect(r[1].error?.code).toBe(-32602);
  });
});

describe("handleRpc", () => {
  it("rejects what isn't JSON-RPC 2.0", async () => {
    const file = async () => parse(text());
    expect(await handleRpc({ id: 1, method: "ping" }, file, "1")).toMatchObject({ error: { code: -32600 } });
    expect(await handleRpc({ jsonrpc: "2.0", id: 1, method: "initialize", params: { protocolVersion: "1999-01-01" } }, file, "1")).toMatchObject({ result: { protocolVersion: "2025-11-25" } });
  });
});
