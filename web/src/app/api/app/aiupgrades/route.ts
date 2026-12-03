// A phone's "Upgrades from my cards" (app 1.125): swaps for one of its decks, made from the cards it owns. The deck
// comes from the website's copy of the account's sync file, so the phone sends only the deck id and the options; the
// app syncs before it asks, so the deck it has is the deck this reads. One answer counts as one "upgrades" use.
import { loggedOut, needStore, phoneAccount } from "@/lib/accountweb";
import { finishAiUse, startAiUse } from "@/lib/ailimits";
import { chatRequest } from "@/lib/aiprimer";
import { REASONING_EFFORT } from "@/lib/aiprimershared";
import { aiRunFor, deckIdOf } from "@/lib/airouteshared";
import { defaultUpgradeDeps, suggestUpgrades } from "@/lib/aiupgrades";
import { errorResponse, json } from "@/lib/auth";
import { syncDecks } from "@/lib/decks";
import { decode } from "@/lib/syncfile";

export const dynamic = "force-dynamic";
// The candidates are worked out first, and the AI's answer may then take up to 100 s (lib/aiprimer.ts).
export const maxDuration = 180;

/** The answer when the deck isn't in the website's copy of the sync file. */
const NO_DECK = "That deck isn't on the website yet. Sync first.";

/** {deckId, binders, skipOtherDecks, swaps, keepBracket, wishes, provider?, model?} → the swaps and the numbers. */
export async function POST(req: Request) {
  const p = await phoneAccount(req);
  if (!p) return loggedOut();
  try {
    const store = needStore();
    const body = ((await req.json().catch(() => ({}))) ?? {}) as Record<string, unknown>;
    const { access, model } = await aiRunFor({ accountId: p.account.id, admin: p.account.admin }, store, body, "upgrades");
    const got = await store.getSync(p.account.id);
    if (!got) return json({ error: NO_DECK }, 404);
    const file = decode(got.bytes);
    const id = deckIdOf(body.deckId);
    if (id === null || !syncDecks(file).some((d) => d.deck.archidektId === id)) return json({ error: NO_DECK }, 404);
    const use = await startAiUse(store, p.account.id, "upgrades");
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
