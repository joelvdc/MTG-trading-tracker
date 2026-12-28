// A deck's primer, written by AI: the server side of the deck page's "Write with AI" dialog. The owner's account uses
// the website's key, any other account its own saved one. It answers with the text only; the page puts it in its editor
// and saves it with the deck's set-primer action. The work itself is shared with the phone's /api/app/aiprimer route.
import { accountStore } from "@/lib/accounts";
import { runPrimer } from "@/lib/aiprimerrun";
import { currentAccount, errorResponse, fromOurPages, json } from "@/lib/auth";
import { isUser } from "@/lib/session";
import { loadSync } from "@/lib/store";

export const dynamic = "force-dynamic";
// The card texts come first, and the AI's answer may then take up to 240 s (lib/aiprimer.ts).
export const maxDuration = 300;

type Params = { params: Promise<{ id: string }> };

/** The answer when this account's sync file has no such deck. */
const NO_DECK = "That deck isn't in the sync file (any more).";

/** Writes one primer for the deck the address names, and counts it for the day; see lib/aiprimerrun.ts. */
export async function POST(req: Request, { params }: Params) {
  if (!fromOurPages(req)) return json({ error: "Not allowed." }, 403);
  const a = await currentAccount();
  if (!a || !isUser(a)) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const body = ((await req.json().catch(() => ({}))) ?? {}) as Record<string, unknown>;
    const { file } = await loadSync(a);
    const answer = await runPrimer(a, accountStore(), file, (await params).id, body);
    if (!answer) return json({ error: NO_DECK }, 404);
    // The numbers beside the text let the dialog show how long the primer took and what it cost in tokens.
    return json(answer);
  } catch (e) {
    return errorResponse(e);
  }
}
