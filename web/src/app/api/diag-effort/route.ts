// TEMPORARY (preview only, removed before merging): times one rules answer on the website's Mistral key for a model and
// thinking level, streamed, and answers only numbers (never the key or the text).
import { chatStream, websiteAccess } from "@/lib/aiprimer";
import type { ReasoningEffort } from "@/lib/aiprimershared";
import { answerRules, cleanRulesRequest } from "@/lib/airules";
import { loadCompRules } from "@/lib/comprules";
import { fuzzyNamed, rulesOf } from "@/lib/scryfall";

export const dynamic = "force-dynamic";
export const maxDuration = 300;

export async function GET(req: Request) {
  if (process.env.VERCEL_ENV === "production") return new Response("no", { status: 404 });
  const q = new URL(req.url).searchParams;
  const model = q.get("model") ?? "mistral-large-4";
  const effortParam = q.get("effort") ?? "none";
  const effort = effortParam === "none" ? undefined : (effortParam as ReasoningEffort);
  const access = websiteAccess(q.get("provider") ?? "mistral");
  if (!access) return Response.json({ error: "no key" });
  const request = cleanRulesRequest({
    cards: [
      { name: "Niko, Light of Hope", zone: "battlefield", controller: "me" },
      { name: "Skyhunter Strike Force", zone: "battlefield", controller: "me" },
    ],
    situation:
      "If I have Niko (commander) on the battlefield with 4 shards. Use Niko's ability to turn the shards into copies of the Skyhunter and then attack with them. How does it work with the melee triggers the commander is on the battlefield? Assuming that the lieutenant from shards will apply.",
  });
  const started = Date.now();
  let thinkingEvents = 0;
  let textEvents = 0;
  let firstText: number | null = null;
  try {
    const answer = await answerRules(request, {
      rulesOf,
      fuzzyNamed,
      compRules: () => loadCompRules(),
      chat: (messages, o) =>
        chatStream(access, messages, { ...o, reasoningEffort: effort, model, warnLabel: "diag" }, (e) => {
          if (e.kind === "thinking") thinkingEvents++;
          else {
            textEvents++;
            firstText ??= Date.now() - started;
          }
        }),
    });
    return Response.json({ provider: access.provider, model, effort: effortParam, ok: true, totalMs: Date.now() - started, firstTextMs: firstText, thinkingEvents, textEvents, textLength: answer.text.length, outputTokens: answer.outputTokens, reasoningTokens: answer.reasoningTokens, head: answer.text.slice(0, 300) });
  } catch (e) {
    return Response.json({ provider: access.provider, model, effort: effortParam, ok: false, totalMs: Date.now() - started, error: e instanceof Error ? e.message : String(e), thinkingEvents, textEvents });
  }
}
