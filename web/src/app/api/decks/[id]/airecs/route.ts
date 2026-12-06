// A deck's AI recommendations: the server side of the deck page's "AI" recommendation source. The deck comes from the
// account's own sync file, so the page sends only the options; what it gets back is a recommendations result like the
// other sources', with a reason on each card. The work itself is shared with the phone's /api/app/airecs.
import { accountStore } from "@/lib/accounts";
import { finishAiUse, startAiUse } from "@/lib/ailimits";
import { chatRequest } from "@/lib/aiprimer";
import { REASONING_EFFORT } from "@/lib/aiprimershared";
import { defaultRecsDeps, suggestRecs } from "@/lib/airecs";
import { aiRunFor, deckIdOf } from "@/lib/airouteshared";
import { currentAccount, errorResponse, fromOurPages, json } from "@/lib/auth";
import { markRecs, syncDecks } from "@/lib/decks";
import { isUser } from "@/lib/session";
import { loadSync } from "@/lib/store";

export const dynamic = "force-dynamic";
// The starting list and the Scryfall lookups come first, and the AI's answer may then take up to 100 s (lib/aiprimer.ts).
export const maxDuration = 180;

type Params = { params: Promise<{ id: string }> };

/** The answer when this account's sync file has no such deck. */
const NO_DECK = "That deck isn't in the sync file (any more).";

/** {wishes, maxPrice, keepBracket, provider?, model?} → the recommendations for the deck the address names. */
export async function POST(req: Request, { params }: Params) {
  if (!fromOurPages(req)) return json({ error: "Not allowed." }, 403);
  const a = await currentAccount();
  if (!a || !isUser(a)) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const store = accountStore();
    const body = ((await req.json().catch(() => ({}))) ?? {}) as Record<string, unknown>;
    const { access, model } = await aiRunFor(a, store, body, "upgrades");
    const { file } = await loadSync(a);
    const id = deckIdOf((await params).id);
    if (id === null || !syncDecks(file).some((d) => d.deck.archidektId === id)) return json({ error: NO_DECK }, 404);
    const use = await startAiUse(store, a.accountId, "upgrades");
    const answer = await suggestRecs(file, id, body, {
      ...defaultRecsDeps(),
      chat: (messages, o) => chatRequest(access, messages, { maxTokens: o.maxTokens, temperature: o.temperature, model, reasoningEffort: REASONING_EFFORT.upgrades, warnLabel: "upgrades", sessionLabel: "upgrades" }),
      // The sync file the prices are read from: the account's currency and price source.
      file,
    });
    const left = await finishAiUse(store, use.key, use.used);
    // What you own and want already, so the page can mark those cards (as the services' lists are marked).
    return json({ result: markRecs(answer.result, file), model, left, seconds: answer.seconds, outputTokens: answer.outputTokens, reasoningTokens: answer.reasoningTokens });
  } catch (e) {
    return errorResponse(e);
  }
}
