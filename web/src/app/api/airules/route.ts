// The website's own rules question (the /rules page, and "Ask a rules question" in every card window): the cards it is
// about and where they are, the situation and the earlier messages. The answer quotes the Comprehensive Rules the
// website keeps (lib/comprules.ts); one answer counts as one "rules" use of the account's day. The work itself is the
// phone's (/api/app/airules). With "stream": true the answer streams as NDJSON lines (lib/airulesstream.ts).
import { needStore } from "@/lib/accountweb";
import { finishAiUse, startAiUse } from "@/lib/ailimits";
import { chatRequest, chatStream } from "@/lib/aiprimer";
import { withEffort } from "@/lib/aimodels";
import { aiRunFor } from "@/lib/airouteshared";
import { answerRules, cleanRulesRequest, type RulesDeps } from "@/lib/airules";
import { rulesReply, streamRulesAnswer } from "@/lib/airulesstream";
import { currentAccount, errorResponse, fromOurPages, json } from "@/lib/auth";
import { loadCompRules } from "@/lib/comprules";
import { fuzzyNamed, rulesOf } from "@/lib/scryfall";
import { isUser } from "@/lib/session";

export const dynamic = "force-dynamic";
// A streamed answer may take up to 270 s (lib/aiprimer.ts), a whole one 100 s, so the function may run 300 s.
export const maxDuration = 300;

/** {cards, situation, history, provider?, model?, effort?, stream?} → the answer, the rules it quotes and the numbers beside it. */
export async function POST(req: Request) {
  if (!fromOurPages(req)) return json({ error: "Not allowed." }, 403);
  const a = await currentAccount();
  if (!a || !isUser(a)) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const store = needStore();
    const body = ((await req.json().catch(() => ({}))) ?? {}) as Record<string, unknown>;
    const { access, model, effort } = await aiRunFor(a, store, body, "rules");
    // The question is checked before the day's count is looked at, so a wrong one costs nothing.
    const request = cleanRulesRequest(body);
    const use = await startAiUse(store, a.accountId, "rules");
    const chatOptions = { model, warnLabel: "rules", sessionLabel: "rules" };
    // The first step (the AI names the rules the question needs) is never streamed to the screen, and always thinks
    // "low" whatever level the answer has: more thought there only made it slow and empty (2026-12-06).
    const deps: Omit<RulesDeps, "chat"> = {
      rulesOf,
      fuzzyNamed,
      compRules: () => loadCompRules(),
      pick: (messages, o) => chatRequest(access, messages, { ...o, model, warnLabel: "rulespick", sessionLabel: "rules" }),
    };
    if (body.stream === true) {
      return streamRulesAnswer(async ({ onStage, onEvent, signal }) => {
        const answer = await answerRules(request, { ...deps, onStage, chat: (messages, o) => chatStream(access, messages, { ...withEffort(o, effort), ...chatOptions }, onEvent, signal) });
        return rulesReply(answer, model, await finishAiUse(store, use.key, use.used));
      }, req.signal);
    }
    const answer = await answerRules(request, { ...deps, chat: (messages, o) => chatRequest(access, messages, { ...withEffort(o, effort), ...chatOptions }) });
    return json(rulesReply(answer, model, await finishAiUse(store, use.key, use.used)));
  } catch (e) {
    return errorResponse(e);
  }
}
