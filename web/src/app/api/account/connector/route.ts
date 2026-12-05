// Settings → Claude connector: make, replace or remove the account's connector address (lib/connector.ts). The key is
// shown once, when it is made; only its SHA-256 is kept.
import { needStore } from "@/lib/accountweb";
import { currentAccount, errorResponse, fromOurPages, json } from "@/lib/auth";
import { connectorHash, newConnectorKey } from "@/lib/connector";
import { isUser } from "@/lib/session";

export const dynamic = "force-dynamic";

const SITE = (process.env.SITE_URL ?? "https://mtgtrader.vercel.app").replace(/\/+$/, "");

/** Whether there is a connector address, when it was made, how often and when it was last used. */
export async function GET() {
  const a = await currentAccount();
  if (!a || !isUser(a)) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const k = await needStore().connector(a.accountId);
    return json(k ? { on: true, createdAt: k.createdAt, uses: k.uses, lastUsed: k.lastUsed } : { on: false });
  } catch (e) {
    return errorResponse(e);
  }
}

/** {action: "new"}: a new address (the old one stops working) → {url}; {action: "remove"}: no address any more. */
export async function POST(req: Request) {
  if (!fromOurPages(req)) return json({ error: "Not allowed." }, 403);
  const a = await currentAccount();
  if (!a || !isUser(a)) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const body = (await req.json().catch(() => ({}))) as { action?: unknown };
    const store = needStore();
    if (body.action === "new") {
      const key = newConnectorKey();
      await store.setConnector(a.accountId, { keyHash: connectorHash(key), createdAt: Date.now(), uses: 0, lastUsed: null });
      return json({ url: `${SITE}/api/mcp/${key}` });
    }
    if (body.action === "remove") {
      await store.setConnector(a.accountId, null);
      return json({ ok: true });
    }
    return json({ error: "What should be done?" }, 400);
  } catch (e) {
    return errorResponse(e);
  }
}
