// The Claude connector (lib/connector.ts): a read-only MCP server over Streamable HTTP, answered as plain JSON, no
// sessions. The address itself holds the account's connector key (Settings → Claude connector).
import { NextResponse } from "next/server";
import { needStore } from "@/lib/accountweb";
import { connectorHash, handleRpc, validConnectorKey } from "@/lib/connector";
import { decode, type SyncFile } from "@/lib/syncfile";

export const dynamic = "force-dynamic";

type Params = { params: Promise<{ key: string }> };

const SERVER_VERSION = "1.0.0";
const NO_STORE = { "Cache-Control": "no-store" };

const rpcError = (status: number, message: string) => NextResponse.json({ jsonrpc: "2.0", id: null, error: { code: -32001, message } }, { status, headers: NO_STORE });

/** Which account the key belongs to, or null (an unknown or removed key). */
async function accountOf(key: string): Promise<number | null> {
  if (!validConnectorKey(key)) return null;
  return needStore().connectorAccount(connectorHash(key));
}

export async function POST(req: Request, { params }: Params) {
  const { key } = await params;
  try {
    const accountId = await accountOf(key);
    if (accountId == null) return rpcError(404, "Unknown connector address. Make a new one under Settings → Claude connector on the MTG Trader website.");
    let body: unknown;
    try {
      body = await req.json();
    } catch {
      return NextResponse.json({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "Parse error." } }, { status: 400, headers: NO_STORE });
    }
    const store = needStore();
    let file: Promise<SyncFile> | null = null;
    const load = () =>
      (file ??= store.getSync(accountId).then((got) => {
        if (!got) throw new Error("This account has no synced data yet. Sync the app once first.");
        return decode(got.bytes);
      }));
    const messages = Array.isArray(body) ? body : [body];
    if (messages.length === 0 || messages.length > 20) return rpcError(400, "Send between 1 and 20 messages.");
    const answers = (await Promise.all(messages.map((m) => handleRpc(m, load, SERVER_VERSION)))).filter((a): a is object => a !== null);
    if (messages.some((m) => typeof m === "object" && m !== null && (m as { method?: unknown }).method === "tools/call")) {
      await store.usedConnector(connectorHash(key), Date.now()).catch(() => undefined);
    }
    if (answers.length === 0) return new NextResponse(null, { status: 202, headers: NO_STORE });
    return NextResponse.json(Array.isArray(body) ? answers : answers[0], { headers: NO_STORE });
  } catch (e) {
    console.warn(`Connector: ${e instanceof Error ? e.message : e}`);
    return rpcError(500, "Something went wrong on the MTG Trader website.");
  }
}

/** No server-to-client stream: everything is answered on the POST. */
export async function GET() {
  return new NextResponse(null, { status: 405, headers: { Allow: "POST", ...NO_STORE } });
}

export async function DELETE() {
  return new NextResponse(null, { status: 405, headers: { Allow: "POST", ...NO_STORE } });
}
