import { after } from "next/server";
import { errorResponse, json } from "@/lib/auth";
import { loggedOut, needStore, phoneAccount } from "@/lib/accountweb";
import { KEEP_DB_BACKUPS } from "@/lib/store";
import { decode } from "@/lib/syncfile";
import { runWinTurns } from "@/lib/winturns";

export const dynamic = "force-dynamic";
// The win turns of changed decks are worked out after the answer, for up to about four and a half minutes.
export const maxDuration = 300;

/** The largest sync file accepted (the owner's is a few hundred KB). */
const MAX_BYTES = 20 * 1024 * 1024;

const tag = (version: number) => `"v${version}"`;
const versionOf = (header: string | null) => {
  const m = /^(?:W\/)?"v(\d+)"$/.exec((header ?? "").trim());
  return m ? Number(m[1]) : null;
};

/**
 * The account's sync file for the app, like the file on Nextcloud: the same gzip bytes, an ETag that changes with
 * every save, 304 for If-None-Match with the current ETag, 404 when the account has none yet.
 */
export async function GET(req: Request) {
  const p = await phoneAccount(req);
  if (!p) return loggedOut();
  try {
    const store = needStore();
    // The phone that has the current file (most checks) gets 304 from the version alone, without the file being read.
    const has = versionOf(req.headers.get("if-none-match"));
    if (has !== null && (await store.syncVersion(p.account.id)) === has)
      return new Response(null, { status: 304, headers: { ETag: tag(has), "Cache-Control": "no-store" } });
    const got = await store.getSync(p.account.id);
    if (!got) return json({ error: "No sync file yet." }, 404);
    const headers = { ETag: tag(got.version), "Cache-Control": "no-store" };
    if (has === got.version) return new Response(null, { status: 304, headers });
    return new Response(Buffer.from(got.bytes), { headers: { ...headers, "Content-Type": "application/gzip" } });
  } catch (e) {
    return errorResponse(e);
  }
}

/**
 * Saves the app's file: with If-Match only if it's still that version, with If-None-Match: * only if there's none
 * yet (412 otherwise, as on Nextcloud, so the app reads it again and merges); 428 with neither. Answers the new ETag.
 */
export async function PUT(req: Request) {
  const p = await phoneAccount(req);
  if (!p) return loggedOut();
  try {
    const bytes = new Uint8Array(await req.arrayBuffer());
    if (bytes.length === 0 || bytes.length > MAX_BYTES) return json({ error: "That isn't a sync file." }, 400);
    try {
      decode(bytes);
    } catch {
      return json({ error: "That isn't a sync file." }, 400);
    }
    const store = needStore();
    const ifMatch = req.headers.get("if-match");
    const onlyNew = (req.headers.get("if-none-match") ?? "").trim() === "*";
    const currentVersion = await store.syncVersion(p.account.id);
    let expected: number | null;
    if (ifMatch !== null) {
      expected = versionOf(ifMatch);
      if (expected === null) return json({ error: "Changed meanwhile." }, 412);
    } else if (onlyNew) expected = null;
    // Neither: refused (428) rather than saved over whatever a phone saved meanwhile. The app always sends one of the two.
    else return json({ error: "Send If-Match or If-None-Match: *." }, 428);
    const now = Date.now();
    // The day's safety copy (the last 3 days with changes, under Settings → Backups), before the first save of a day.
    // The file is read only when that day has no copy yet.
    const day = new Date(now).toISOString().slice(0, 10);
    if (currentVersion !== null && currentVersion === expected && !(await store.backups(p.account.id)).includes(day)) {
      const current = await store.getSync(p.account.id);
      if (current && current.version === expected) await store.backupOnce(p.account.id, day, current.bytes, KEEP_DB_BACKUPS);
    }
    const version = await store.putSync(p.account.id, bytes, expected, now);
    if (version === null) return json({ error: "Changed meanwhile." }, 412);
    // The decks whose list changed get their win turn worked out now, without making the phone wait (lib/winturns.ts).
    const started = Date.now();
    after(() => runWinTurns(p.account.id, started + 270_000).catch((e) => console.warn(`Win turns: ${e instanceof Error ? e.message : e}`)));
    return new Response(null, { status: expected === null ? 201 : 204, headers: { ETag: tag(version), "Cache-Control": "no-store" } });
  } catch (e) {
    return errorResponse(e);
  }
}
