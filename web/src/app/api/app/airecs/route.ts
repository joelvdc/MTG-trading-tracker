// A phone's AI recommendations (app 1.125): cards the AI suggests adding to one of its decks, looked up and checked
// against the deck before they are answered. The deck comes from the website's copy of the account's sync file, so the
// phone sends only the deck id and the options. One answer counts as one "upgrades" use.
import { loggedOut, needStore, phoneAccount } from "@/lib/accountweb";
import { finishAiUse, startAiUse } from "@/lib/ailimits";
import { chatRequest } from "@/lib/aiprimer";
import { REASONING_EFFORT } from "@/lib/aiprimershared";
import { defaultRecsDeps, suggestRecs } from "@/lib/airecs";
import { aiRunFor, deckIdOf } from "@/lib/airouteshared";
import { errorResponse, json } from "@/lib/auth";
import { syncDecks } from "@/lib/decks";
import { decode } from "@/lib/syncfile";

export const dynamic = "force-dynamic";
// The starting list and the Scryfall lookups come first, and the AI's answer may then take up to 100 s (lib/aiprimer.ts).
export const maxDuration = 180;

/** The answer when the deck isn't in the website's copy of the sync file. */
const NO_DECK = "That deck isn't on the website yet. Sync first.";

/** {deckId, wishes, maxPrice, keepBracket, provider?, model?} → the recommendations and the numbers beside them. */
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
    const answer = await suggestRecs(file, id, body, {
      ...defaultRecsDeps(),
      chat: (messages, o) => chatRequest(access, messages, { maxTokens: o.maxTokens, temperature: o.temperature, model, reasoningEffort: REASONING_EFFORT.upgrades, warnLabel: "upgrades", sessionLabel: "upgrades" }),
      // The sync file the prices are read from: the account's currency and price source.
      file,
    });
    const left = await finishAiUse(store, use.key, use.used);
    return json({ result: answer.result, model, left, seconds: answer.seconds, outputTokens: answer.outputTokens, reasoningTokens: answer.reasoningTokens });
  } catch (e) {
    return errorResponse(e);
  }
}
