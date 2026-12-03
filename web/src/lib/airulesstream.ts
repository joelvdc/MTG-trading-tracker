// A rules answer that streams to the page (since app 1.127): instead of one JSON body at the end, the route answers one
// JSON object per line (NDJSON) as the work goes on, so the page can say what is happening and show the answer as it is
// written. The lines, in order:
//   {"stage":"cards"} → {"stage":"rules"} → {"stage":"thinking"} → {"stage":"writing"}, then {"text":"…"} pieces;
//   the current stage again every 10 s while nothing else is said (so a phone's read timeout never fires);
//   last {"done":{…the answer as the non-streamed route gives it…}} or {"error":"…"}.
// A request that fails its checks (login, key, the day's limit, the question) still gets the ordinary JSON error with
// its status before any line is sent. Server only.
import type { ChatStreamEvent } from "./aiprimer";
import type { RulesAnswer, RulesStage } from "./airules";
import { EditError } from "./wishlist";

/** A stage a streamed answer reports: the rules chat's own steps, then the AI writing its answer. */
export type RulesStreamStage = RulesStage | "writing";

/** One line of a streamed rules answer. */
export type RulesStreamLine = { stage: RulesStreamStage } | { text: string } | { done: Record<string, unknown> } | { error: string };

/** How often the current stage is said again while nothing else comes. */
const HEARTBEAT_MS = 10_000;

/** What the streamed work gets: the stage and AI events to report, and the signal that says the page went away. */
export interface RulesStreamHooks {
  onStage: (stage: RulesStage) => void;
  onEvent: (event: ChatStreamEvent) => void;
  signal: AbortSignal;
}

/** The answer as the rules routes send it, streamed (in the "done" line) or not. */
export function rulesReply(answer: RulesAnswer, model: string, left: number): Record<string, unknown> {
  return {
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
  };
}

/** The line text a failure sends: an EditError's own words, anything else the website's general message. */
function failureText(e: unknown): string {
  if (e instanceof EditError) return e.message;
  console.error(e);
  return "Something went wrong on the website. Try again.";
}

/**
 * The streamed response for one rules answer: [work] does the answer (looking up the cards, quoting the rules, asking the
 * AI) and reports through its hooks; its result goes out as the "done" line, its error as the "error" line. When the page
 * goes away ([requestSignal], or the stream is cancelled) the hooks' signal stops the AI request.
 */
export function streamRulesAnswer(work: (hooks: RulesStreamHooks) => Promise<Record<string, unknown>>, requestSignal?: AbortSignal): Response {
  const encoder = new TextEncoder();
  const stop = new AbortController();
  requestSignal?.addEventListener("abort", () => stop.abort());
  const body = new ReadableStream<Uint8Array>({
    start(out) {
      let closed = false;
      let stage: RulesStreamStage | null = null;
      const send = (line: RulesStreamLine) => {
        if (closed) return;
        try {
          out.enqueue(encoder.encode(`${JSON.stringify(line)}\n`));
        } catch {
          closed = true;
        }
      };
      const setStage = (next: RulesStreamStage) => {
        if (next === stage) return;
        stage = next;
        send({ stage: next });
      };
      const beat = setInterval(() => {
        if (stage !== null) send({ stage });
      }, HEARTBEAT_MS);
      const hooks: RulesStreamHooks = {
        onStage: setStage,
        onEvent: (event) => {
          if (event.kind === "thinking") {
            // Thinking that comes between pieces of the answer doesn't take the page back to "Thinking…".
            if (stage !== "writing") setStage("thinking");
            return;
          }
          setStage("writing");
          send({ text: event.text });
        },
        signal: stop.signal,
      };
      work(hooks)
        .then((done) => send({ done }))
        .catch((e: unknown) => send({ error: failureText(e) }))
        .finally(() => {
          clearInterval(beat);
          if (closed) return;
          closed = true;
          try {
            out.close();
          } catch {
            // Already gone.
          }
        });
    },
    cancel() {
      stop.abort();
    },
  });
  return new Response(body, {
    status: 200,
    headers: { "Content-Type": "application/x-ndjson; charset=utf-8", "Cache-Control": "no-cache, no-transform", "X-Accel-Buffering": "no" },
  });
}
