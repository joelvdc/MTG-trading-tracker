// A deck's swaps, suggested by AI: the server side of the deck page's "Upgrades from my cards" dialog. The deck comes
// from the account's own sync file, so the dialog sends only the options; nothing is changed here, the page applies the
// swaps it is asked to with the deck's own edit actions. The work itself is shared with the phone's /api/app/aiupgrades.
import { accountStore } from "@/lib/accounts";
import { finishAiUse, startAiUse } from "@/lib/ailimits";
import { chatRequest } from "@/lib/aiprimer";
import { REASONING_EFFORT } from "@/lib/aiprimershared";
import { aiRunFor, deckIdOf } from "@/lib/airouteshared";
import { defaultUpgradeDeps, suggestUpgrades } from "@/lib/aiupgrades";
import { currentAccount, errorResponse, fromOurPages, json } from "@/lib/auth";
import { syncDecks } from "@/lib/decks";
import { isUser } from "@/lib/session";
import { loadSync } from "@/lib/store";

export const dynamic = "force-dynamic";
// The candidates are worked out first, and the AI's answer may then take up to 100 s (lib/aiprimer.ts).
export const maxDuration = 180;

type Params = { params: Promise<{ id: string }> };

/** The answer when this account's sync file has no such deck. */
const NO_DECK = "That deck isn't in the sync file (any more).";

/** {binders, skipOtherDecks, swaps, keepBracket, wishes, provider?, model?} → the swaps for the deck the address names. */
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
    const answer = await suggestUpgrades(file, id, body, {
      ...defaultUpgradeDeps(),
      chat: (messages, o) => chatRequest(access, messages, { maxTokens: o.maxTokens, temperature: o.temperature, model, reasoningEffort: REASONING_EFFORT.upgrades, warnLabel: "upgrades", sessionLabel: "upgrades" }),
    });
    const left = await finishAiUse(store, use.key, use.used);
    return json({ swaps: answer.swaps, model, left, seconds: answer.seconds, outputTokens: answer.outputTokens, reasoningTokens: answer.reasoningTokens });
  } catch (e) {
    return errorResponse(e);
  }
}
