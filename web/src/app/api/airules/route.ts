// The website's own rules question (the /rules page, and "Ask a rules question" in every card window): the cards it is
// about and where they are, the situation and the earlier messages. The answer quotes the Comprehensive Rules the
// website keeps (lib/comprules.ts); one answer counts as one "rules" use of the account's day. The work itself is the
// phone's (/api/app/airules).
import { needStore } from "@/lib/accountweb";
import { finishAiUse, startAiUse } from "@/lib/ailimits";
import { chatRequest } from "@/lib/aiprimer";
import { aiRunFor } from "@/lib/airouteshared";
import { answerRules, cleanRulesRequest } from "@/lib/airules";
import { currentAccount, errorResponse, fromOurPages, json } from "@/lib/auth";
import { loadCompRules } from "@/lib/comprules";
import { fuzzyNamed, rulesOf } from "@/lib/scryfall";
import { isUser } from "@/lib/session";

export const dynamic = "force-dynamic";
// One AI answer may take up to 100 s (lib/aiprimer.ts), so the function may run a little longer.
export const maxDuration = 120;

/** {cards, situation, history, provider?, model?} → the answer, the rules it quotes and the numbers beside it. */
export async function POST(req: Request) {
  if (!fromOurPages(req)) return json({ error: "Not allowed." }, 403);
  const a = await currentAccount();
  if (!a || !isUser(a)) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const store = needStore();
    const body = ((await req.json().catch(() => ({}))) ?? {}) as Record<string, unknown>;
    const { access, model } = await aiRunFor(a, store, body, "rules");
    // The question is checked before the day's count is looked at, so a wrong one costs nothing.
    const request = cleanRulesRequest(body);
    const use = await startAiUse(store, a.accountId, "rules");
    const answer = await answerRules(request, {
      rulesOf,
      fuzzyNamed,
      compRules: () => loadCompRules(),
      chat: (messages, o) => chatRequest(access, messages, { maxTokens: o.maxTokens, temperature: o.temperature, model, warnLabel: "rules", sessionLabel: "rules" }),
    });
    const left = await finishAiUse(store, use.key, use.used);
    return json({
      text: answer.text,
      model,
      left,
      seconds: answer.seconds,
      outputTokens: answer.outputTokens,
      reasoningTokens: answer.reasoningTokens,
      // The rule numbers quoted, the date they are effective from, and whether the copy was missing.
      rules: answer.rules,
      effective: answer.effective,
      rulesMissing: answer.rulesMissing,
    });
  } catch (e) {
    return errorResponse(e);
  }
}
