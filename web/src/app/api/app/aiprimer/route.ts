// A phone's "Write with AI" (app 1.125): the same primer the deck page writes, from the website's copy of the account's
// sync file, so the phone sends only the deck id and the options. The app syncs before it asks, so the deck it has is
// the deck this reads.
import { loggedOut, needStore, phoneAccount } from "@/lib/accountweb";
import { PHONE_PRIMER_TIMEOUT_MS } from "@/lib/aiprimer";
import { runPrimer } from "@/lib/aiprimerrun";
import { errorResponse, json } from "@/lib/auth";
import { decode } from "@/lib/syncfile";

export const dynamic = "force-dynamic";
// The card texts come first, and the AI's answer may then take up to 115 s (lib/aiprimer.ts).
export const maxDuration = 180;

/** The answer when the deck isn't in the website's copy of the sync file. */
const NO_DECK = "That deck isn't on the website yet. Sync first.";

/** {deckId, focus, length, sections, startFrom, provider?, model?} → the deck page's answer for that deck. */
export async function POST(req: Request) {
  const p = await phoneAccount(req);
  if (!p) return loggedOut();
  try {
    const store = needStore();
    const body = (await req.json().catch(() => ({}))) as Record<string, unknown>;
    const got = await store.getSync(p.account.id);
    if (!got) return json({ error: NO_DECK }, 404);
    const answer = await runPrimer({ accountId: p.account.id, admin: p.account.admin }, store, decode(got.bytes), body.deckId, body, fetch, PHONE_PRIMER_TIMEOUT_MS);
    if (!answer) return json({ error: NO_DECK }, 404);
    return json(answer);
  } catch (e) {
    return errorResponse(e);
  }
}
