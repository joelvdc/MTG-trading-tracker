// The AI side of a deck's primer: the models a service offers and one chat request per primer. Server only: keys never
// leave this file (the website's own, or an account's sealed one), and a failure becomes an EditError the route shows
// as its message.
import type { AccountStore } from "./accounts";
import { withEffort } from "./aimodels";
import { AI_PROVIDERS, buildPrompt, cleanPrimer, isAiProvider, modelSettings, REASONING_EFFORT, type AiOptions, type AiProvider, type PrimerInput, type ReasoningEffort } from "./aiprimershared";
import { USER_AGENT } from "./config";
import type { DeckInfo } from "./deckdetails";
import { FACE_BREAK } from "./deckstats";
import { deckView, syncDecks, type DeckViewExtras } from "./decks";
import { allCombos, bracketName, comboPiecesText, comboResultText, deckBracket, sections } from "./deckshared";
import { seal, unseal } from "./session";
import type { SyncFile } from "./syncfile";
import { EditError } from "./wishlist";

/** Each service's model list and chat addresses, and how its key is checked. */
const SERVICES: Record<AiProvider, { modelsUrl: string; chatUrl: string; keyCheckUrl: string; sessionHeader: boolean }> = {
  "opencode-go": {
    modelsUrl: "https://opencode.ai/inference/go/v1/models",
    chatUrl: "https://opencode.ai/inference/go/openai/v1/chat/completions",
    // Go's model list answers 401 to a wrong key.
    keyCheckUrl: "https://opencode.ai/inference/go/v1/models",
    sessionHeader: true,
  },
  mistral: {
    modelsUrl: "https://api.mistral.ai/v1/models",
    chatUrl: "https://api.mistral.ai/v1/chat/completions",
    // Mistral's model list answers 401 to a wrong key.
    keyCheckUrl: "https://api.mistral.ai/v1/models",
    sessionHeader: false,
  },
  openrouter: {
    modelsUrl: "https://openrouter.ai/api/v1/models",
    chatUrl: "https://openrouter.ai/api/v1/chat/completions",
    // OpenRouter's model list is public, so it says nothing about a key; this address does.
    keyCheckUrl: "https://openrouter.ai/api/v1/key",
    sessionHeader: false,
  },
};

/** The model list rarely changes and the services ask for slow callers to be kind: one look an hour per instance. */
const MODELS_TTL_MS = 3_600_000;
/** The routes' maxDuration is longer than this; the request itself gives up before that. */
const ANSWER_TIMEOUT_MS = 100_000;
/** A primer is thought out from every card's text, which took Mistral 5 Flash up to two minutes, so it gets longer. */
const PRIMER_TIMEOUT_MS = 240_000;
/** The same for a primer a phone asked for: the app stops waiting after 130 s. */
export const PHONE_PRIMER_TIMEOUT_MS = 115_000;
const MODELS_TIMEOUT_MS = 30_000;
/**
 * How much room the answer gets. A thinking model's reasoning counts against max_tokens, so a small budget can end the
 * answer before a word of it is written: generous for both lengths. Reading the cards' texts, Mistral 5 Flash used up to
 * 14,000 on "low" (2026-12-28), most of it thinking, so a short primer needs nearly as much as a full one.
 */
const MAX_TOKENS = { SHORT: 20000, FULL: 24000 } as const;

/** The model list of each service the website has a key for, kept for an hour (the website's own lists only). */
const modelsCache = new Map<AiProvider, { at: number; models: string[] }>();

/** Whose key a request runs on. [shared] is the website's own key, which only the owner's account may use. */
export interface AiAccess {
  provider: AiProvider;
  key: string;
  shared: boolean;
}

/** Every key the website has, the one it starts on first: Mistral's, then OpenCode Go's. */
export function websiteAccesses(): AiAccess[] {
  const mistral = (process.env.MISTRAL_API_KEY ?? "").trim();
  const go = (process.env.OPENCODE_API_KEY ?? "").trim();
  return [
    ...(mistral === "" ? [] : [{ provider: "mistral" as const, key: mistral, shared: true }]),
    ...(go === "" ? [] : [{ provider: "opencode-go" as const, key: go, shared: true }]),
  ];
}

/** The website's key for the [wanted] service; its first key when that one isn't there or none is asked for. */
export function websiteAccess(wanted?: unknown): AiAccess | null {
  const all = websiteAccesses();
  return all.find((a) => a.provider === wanted) ?? all[0] ?? null;
}

/** The services the owner's account can choose between, in the order of websiteAccesses. */
export function websiteServices(): { id: AiProvider; label: string }[] {
  return websiteAccesses().map((a) => ({ id: a.provider, label: AI_PROVIDERS[a.provider].label }));
}

/** Forgets the kept model lists; only the tests use it, so one test's list can't answer the next. */
export function forgetModelLists(): void {
  modelsCache.clear();
}

/** Whether the website has a key at all (the dialog then still offers the default model). */
export function aiConfigured(): boolean {
  return websiteAccesses().length > 0;
}

/** A key as typed, or null when it can't be one: 20 to 300 visible characters without spaces. */
export function cleanAiKey(raw: unknown): string | null {
  const key = typeof raw === "string" ? raw.trim() : "";
  return /^[\x21-\x7E]{20,300}$/.test(key) ? key : null;
}

/** The key stays readable until it is replaced, like the backup password. */
const AI_KEY_SEAL_MS = 100 * 365 * 86_400_000;

/** The key sealed for the database, readable until it is replaced (100 years, like the backup password). */
export function sealAiKey(key: string, now = Date.now()): string {
  return seal(key, AI_KEY_SEAL_MS, now);
}

/** The sealed key, or null when it can't be read (SESSION_SECRET changed). */
export function openAiKey(sealed: string, now = Date.now()): string | null {
  const key = unseal<string>(sealed, now);
  return typeof key === "string" ? key : null;
}

/**
 * The owner's account gets the website's key (the one [wanted] names when the website has it, its first one otherwise);
 * any other account only its own saved key, and [wanted] is ignored completely for it; null when there is none. Only
 * this function decides whose key a request uses, so an account can't end up on the website's key by accident.
 */
export async function accessFor(
  account: { accountId: number; admin: boolean },
  store: AccountStore | null,
  now = Date.now(),
  wanted: unknown = null,
): Promise<AiAccess | null> {
  if (account.admin) return websiteAccess(wanted);
  if (!store) return null;
  const row = await store.aiKey(account.accountId);
  // A row whose service this website doesn't know, or whose key SESSION_SECRET can no longer open, counts as none.
  if (!row || !isAiProvider(row.provider)) return null;
  const key = openAiKey(row.sealedKey, now);
  return key === null ? null : { provider: row.provider, key, shared: false };
}

function headers(key: string): Record<string, string> {
  return { Authorization: `Bearer ${key}`, "User-Agent": USER_AGENT, Accept: "application/json" };
}

function statusError(status: number, access: AiAccess): EditError {
  const label = AI_PROVIDERS[access.provider].label;
  if (status === 401) {
    return new EditError(access.shared ? "The AI key isn't accepted." : `${label} didn't accept your key; check it under Settings → AI key.`);
  }
  if (status === 403) {
    if (access.shared) return new EditError("The AI key isn't accepted.");
    // OpenRouter says 403 when the key's budget or its limits don't allow the model.
    if (access.provider === "openrouter") return new EditError("OpenRouter refused this request; check your key's budget and permissions.");
    return new EditError(`${label} didn't accept your key; check it under Settings → AI key.`);
  }
  if (status === 402) return new EditError(`${label} says there is no credit left on this key.`);
  if (status === 429) return new EditError(`${label}'s usage limit is reached; try again later.`);
  return new EditError(`The AI didn't answer (${status}).`);
}

/** [defaultModel] first, then the rest alphabetically, without duplicates. */
function sortModels(ids: string[], defaultModel: string): string[] {
  return [...new Set(ids)].sort((a, b) => (a === defaultModel ? -1 : b === defaultModel ? 1 : a < b ? -1 : a > b ? 1 : 0));
}

/** The service's text models, the default first (only the website's own list is kept in memory, per service, for an hour). */
export async function listModels(access: AiAccess, fetchFn: typeof fetch = fetch): Promise<string[]> {
  // Another account's list is never kept: one account's models must never be handed to someone else.
  const kept = access.shared ? modelsCache.get(access.provider) : undefined;
  if (kept && Date.now() - kept.at < MODELS_TTL_MS) return [...kept.models];
  let res: Response;
  try {
    res = await fetchFn(SERVICES[access.provider].modelsUrl, { headers: headers(access.key), cache: "no-store", signal: AbortSignal.timeout(MODELS_TIMEOUT_MS) });
  } catch {
    throw new EditError("The AI didn't answer.");
  }
  if (!res.ok) throw statusError(res.status, access);
  let ids: string[] = [];
  try {
    const body = (await res.json()) as {
      data?: { id?: unknown; architecture?: { output_modalities?: unknown }; capabilities?: { completion_chat?: unknown } }[];
    };
    ids = (body.data ?? []).flatMap((m) => {
      const id = typeof m?.id === "string" ? m.id.trim() : "";
      // Batch models can't answer a chat, and an image or audio model writes no primer.
      if (id === "" || id.endsWith(":batch")) return [];
      const outputs = m?.architecture?.output_modalities;
      if (Array.isArray(outputs) && !outputs.includes("text")) return [];
      // Mistral says which of its models chat; the others (embeddings, OCR) can't write a primer.
      if (m?.capabilities?.completion_chat === false) return [];
      return [id];
    });
  } catch {
    // An empty answer is still a reachable service; the health check then says it has no default model.
    ids = [];
  }
  const models = sortModels(ids, AI_PROVIDERS[access.provider].defaultModel);
  if (access.shared) modelsCache.set(access.provider, { at: Date.now(), models });
  return [...models];
}

/** Asks the service whether it takes this key; an EditError saying what's wrong when it doesn't. */
export async function checkAiKey(access: AiAccess, fetchFn: typeof fetch = fetch): Promise<void> {
  const label = AI_PROVIDERS[access.provider].label;
  let res: Response;
  try {
    res = await fetchFn(SERVICES[access.provider].keyCheckUrl, { headers: headers(access.key), cache: "no-store", signal: AbortSignal.timeout(MODELS_TIMEOUT_MS) });
  } catch {
    throw new EditError(`${label} didn't answer; try again later.`);
  }
  if (res.ok) return;
  if (res.status === 401 || res.status === 403) throw new EditError(`${label} didn't accept this key.`);
  if (res.status === 429) throw new EditError(`${label} is busy; try again in a moment.`);
  throw new EditError(`${label} couldn't check this key (${res.status}); try again later.`);
}

/** A message or a stream chunk's delta, as the answer's `choices[0]` carries it. */
type ChatFields = Record<string, unknown>;
type ChatChoice = { message?: ChatFields; delta?: ChatFields; finish_reason?: unknown };
type ChatBody = { choices?: ChatChoice[]; usage?: unknown; model?: unknown };

/** What one chat answer held, whether it came as one JSON body or as streamed chunks. */
type ChatAnswer = {
  text: string;
  finishReason: string | null;
  messageKeys: string[];
  hasReasoning: boolean;
  /** The service sent an `error` field: a problem with the model, said with no text. */
  serviceError: boolean;
  usage: unknown;
  model: string | null;
};

const NO_ANSWER: ChatAnswer = { text: "", finishReason: null, messageKeys: [], hasReasoning: false, serviceError: false, usage: undefined, model: null };

/** Whether a body or chunk carries an `error` field; a service can answer 200 with a problem and no text. */
function hadError(value: unknown): boolean {
  return value !== null && typeof value === "object" && Boolean((value as ChatFields).error);
}

/** The keys a message or delta had, for the diagnostic line; never its text. */
function keysOf(fields: unknown): string[] {
  return fields !== null && typeof fields === "object" ? Object.keys(fields as ChatFields) : [];
}

/** A usage number, or null when the answer carried none (or something else than a number). */
function numberIn(value: unknown): number | null {
  return typeof value === "number" && Number.isFinite(value) ? value : null;
}

/** The answer's completion tokens from `usage`, for the dialog's "took X s, Y tokens" line; null when not told. */
function outputTokensOf(usage: unknown): number | null {
  if (usage === null || typeof usage !== "object") return null;
  return numberIn((usage as ChatFields).completion_tokens);
}

/**
 * The tokens a thinking model spent reasoning: OpenAI's `completion_tokens_details.reasoning_tokens` first, then the
 * plainer `reasoning_tokens` some providers send beside `completion_tokens`; null when the answer said neither.
 */
function reasoningTokensOf(usage: unknown): number | null {
  if (usage === null || typeof usage !== "object") return null;
  const fields = usage as ChatFields;
  const details = fields.completion_tokens_details;
  if (details !== null && typeof details === "object") {
    const nested = numberIn((details as ChatFields).reasoning_tokens);
    if (nested !== null) return nested;
  }
  return numberIn(fields.reasoning_tokens);
}

/** The reasoning a thinking model may put beside the answer, under either name a service uses. */
function reasoningOf(fields: ChatFields | undefined): string {
  if (!fields) return "";
  for (const name of ["reasoning_content", "reasoning"]) {
    const value = fields[name];
    if (typeof value === "string" && value.trim() !== "") return value;
  }
  return "";
}

/** `content` as a string, or as parts (GPT-5 style: `{ type: "text", text }` or `{ text }`) whose texts are joined. */
function contentText(content: unknown): string {
  if (typeof content === "string") return content;
  if (!Array.isArray(content)) return "";
  return content
    .map((part) => {
      if (typeof part === "string") return part;
      if (part === null || typeof part !== "object") return "";
      const text = (part as { text?: unknown }).text;
      return typeof text === "string" ? text : "";
    })
    .join("");
}

/**
 * The answer in a response body: the whole body as one JSON object, or the `data:` lines of a streamed answer whose
 * chunks each carry the next piece in `choices[0].delta.content`.
 */
function readAnswer(raw: string): ChatAnswer {
  if (raw.trim() === "") return NO_ANSWER;
  try {
    const body = JSON.parse(raw) as ChatBody | null;
    if (body !== null && typeof body === "object" && !Array.isArray(body)) {
      const choice = Array.isArray(body.choices) ? body.choices[0] : undefined;
      const message = choice?.message;
      return {
        text: contentText(message?.content),
        finishReason: typeof choice?.finish_reason === "string" ? choice.finish_reason : null,
        messageKeys: keysOf(message),
        hasReasoning: reasoningOf(message) !== "",
        serviceError: hadError(body),
        usage: body.usage,
        model: typeof body.model === "string" ? body.model : null,
      };
    }
  } catch {
    // Not one JSON body: it may be a streamed answer, read below.
  }
  let streamed = false;
  let text = "";
  let finishReason: string | null = null;
  let messageKeys: string[] = [];
  let hasReasoning = false;
  let serviceError = false;
  let usage: unknown;
  let model: string | null = null;
  for (const line of raw.split(/\r?\n/)) {
    const data = /^\s*data:\s?(.*)$/.exec(line);
    if (!data) continue;
    streamed = true;
    const payload = data[1].trim();
    if (payload === "" || payload === "[DONE]") continue;
    let chunk: ChatBody | null;
    try {
      chunk = JSON.parse(payload) as ChatBody | null;
    } catch {
      continue;
    }
    if (chunk === null || typeof chunk !== "object") continue;
    if (hadError(chunk)) serviceError = true;
    const choice = Array.isArray(chunk.choices) ? chunk.choices[0] : undefined;
    // The first chunk's delta names the fields the answer came in, which is what the diagnostic line reports.
    if (messageKeys.length === 0) messageKeys = keysOf(choice?.delta);
    text += contentText(choice?.delta?.content);
    if (reasoningOf(choice?.delta) !== "") hasReasoning = true;
    if (typeof choice?.finish_reason === "string" && choice.finish_reason !== "") finishReason = choice.finish_reason;
    if (chunk.usage !== undefined) usage = chunk.usage;
    if (typeof chunk.model === "string") model = chunk.model;
  }
  return streamed ? { text, finishReason, messageKeys, hasReasoning, serviceError, usage, model } : NO_ANSWER;
}

/** A usage object with only its numbers kept, its shape as it came: no text ever leaves in a diagnostic line. */
function usageNumbers(value: unknown): unknown {
  if (typeof value === "number") return value;
  if (value === null || typeof value !== "object") return undefined;
  if (Array.isArray(value)) {
    const items = value.map(usageNumbers).filter((v) => v !== undefined);
    return items.length > 0 ? items : undefined;
  }
  const out: Record<string, unknown> = {};
  for (const [name, v] of Object.entries(value as Record<string, unknown>)) {
    const n = usageNumbers(v);
    if (n !== undefined) out[name] = n;
  }
  return Object.keys(out).length > 0 ? out : undefined;
}

/**
 * One line saying why an answer came back empty, so a failure on the live site can be read from the logs: the status,
 * the body's type and length, how it ended, which fields it had, whether reasoning was there, the usage numbers and the
 * model. Never the key, the prompt or any of the answer's text. [label] names the feature that asked ("aiprimer").
 */
function warnEmpty(status: number, contentType: string, bodyLength: number, answer: ChatAnswer, label: string): void {
  console.warn(
    `${label} empty: ${JSON.stringify({
      status,
      contentType,
      bodyLength,
      finishReason: answer.finishReason,
      messageKeys: answer.messageKeys,
      hasReasoning: answer.hasReasoning,
      usage: usageNumbers(answer.usage),
      model: answer.model,
    })}`,
  );
}

/** A message as the services take it: the system text first, then the conversation, oldest first. */
export interface ChatMessage {
  role: "system" | "user" | "assistant";
  content: string;
}


/** What one chat request takes: the room the answer gets, how playful it may be, the model, and two words for the logs. */
export interface ChatRequestOptions {
  maxTokens: number;
  temperature?: number;
  /** The model id; the service's default when empty. */
  model: string;
  /** How hard a thinking model may think; left out of the request when undefined. sendChat says what a refusal does. */
  reasoningEffort?: ReasoningEffort;
  /** What an empty answer's warn line starts with ("aiprimer" for the deck page's primer). */
  warnLabel?: string;
  /** What this request's conversation id starts with ("primer" for the deck page's primer). */
  sessionLabel?: string;
  /** How long a chatRequest waits for the whole answer; ANSWER_TIMEOUT_MS when left out. */
  timeoutMs?: number;
  /** Stops a chatRequest when the caller no longer waits for it. */
  signal?: AbortSignal;
}

/** One chat answer as the service sent it, with the numbers the pages show beside it; nothing is cleaned here. */
export interface ChatReply {
  /** The answer text, untouched. */
  text: string;
  /** Seconds from just before the request to the whole answer being read, to one decimal. */
  seconds: number;
  /** The answer's completion tokens; null when the service sent no usage. */
  outputTokens: number | null;
  /** The tokens spent thinking, when the model reports them; null otherwise. */
  reasoningTokens: number | null;
  /** Why the answer ended ("stop", "length"…); null when the service didn't say. */
  finishReason: string | null;
  /** Seconds until the first word of a streamed answer; left out when it wasn't streamed. */
  firstTextSeconds?: number;
}

/**
 * One chat request to the account's service, for any feature: the answer as it came, or an EditError saying what went
 * wrong (no answer, a refused key, an empty one). The clock starts as the request leaves and stops once the whole body
 * has been read, so the wait the caller saw and the number it shows are the same.
 */
export async function chatRequest(
  access: AiAccess,
  messages: ChatMessage[],
  options: ChatRequestOptions,
  fetchFn: typeof fetch = fetch,
): Promise<ChatReply> {
  const controller = new AbortController();
  const stop = () => controller.abort();
  if (options.signal?.aborted) stop();
  options.signal?.addEventListener("abort", stop);
  const timer = setTimeout(stop, options.timeoutMs ?? ANSWER_TIMEOUT_MS);
  const startedAt = Date.now();
  try {
    const res = await sendChat(access, messages, options, false, controller.signal, fetchFn);
    const contentType = res.headers.get("content-type") ?? "";
    let raw: string;
    try {
      raw = await res.text();
    } catch {
      if (controller.signal.aborted) throw new EditError("The AI took too long; try again.");
      throw new EditError("The AI didn't answer.");
    }
    return finishReply(access, readAnswer(raw), res.status, contentType, raw.length, options, startedAt);
  } finally {
    clearTimeout(timer);
    options.signal?.removeEventListener("abort", stop);
  }
}

/** The request body for one chat: with `reasoning_effort` only when [effort] names one. */
function chatBody(access: AiAccess, messages: ChatMessage[], options: ChatRequestOptions, stream: boolean, effort: ReasoningEffort | undefined): string {
  return JSON.stringify({
    model: options.model || AI_PROVIDERS[access.provider].defaultModel,
    messages: messages.map((m) => ({ role: m.role, content: m.content })),
    ...(options.temperature === undefined ? {} : { temperature: options.temperature }),
    max_tokens: options.maxTokens,
    ...(effort ? { reasoning_effort: effort } : {}),
    stream,
  });
}

/**
 * Sends one chat and answers the service's ok response (its body not read yet), or throws the EditError a page shows. A
 * refused request (400 or 422) is asked again: without its temperature but on the same thinking level when the service
 * says the temperature is the reason; else on "low", then without a level, for a model that takes only some levels or a
 * service that doesn't know `reasoning_effort`; and when all that fails, the same levels once more without a
 * temperature. A model that thinks on "high" when no level is named is never asked without one (modelSettings).
 */
async function sendChat(
  access: AiAccess,
  messages: ChatMessage[],
  options: ChatRequestOptions,
  stream: boolean,
  signal: AbortSignal,
  fetchFn: typeof fetch,
): Promise<Response> {
  const service = SERVICES[access.provider];
  const settings = modelSettings(options.model || AI_PROVIDERS[access.provider].defaultModel);
  if (settings.temperature !== undefined) options = { ...options, temperature: settings.temperature };
  // The levels to try in turn: the one asked for, "low", then none at all (a model that knows no thinking level).
  const asked = options.reasoningEffort;
  const all: (ReasoningEffort | undefined)[] = asked === undefined ? [undefined] : asked === "low" ? ["low", undefined] : [asked, "low", undefined];
  const usable = settings.highByDefault && asked !== undefined ? all.filter((level) => level !== undefined) : all;
  let levels = [...usable];
  let effort = levels.shift();
  for (;;) {
    let res: Response;
    try {
      res = await fetchFn(service.chatUrl, {
        method: "POST",
        // Go refuses a chat without a session header (400): each request is its own one-question conversation, so a new
        // random id per call, carrying nothing about the account, the deck or the owner.
        headers: {
          ...headers(access.key),
          "Content-Type": "application/json",
          ...(stream ? { Accept: "text/event-stream" } : {}),
          ...(service.sessionHeader ? { "x-opencode-session": `${options.sessionLabel ?? "chat"}-${crypto.randomUUID()}` } : {}),
        },
        body: chatBody(access, messages, options, stream, effort),
        signal,
      });
    } catch {
      if (signal.aborted) throw new EditError("The AI took too long; try again.");
      throw new EditError("The AI didn't answer.");
    }
    if (res.ok) return res;
    if (res.status === 400 || res.status === 422) {
      const why = await refusalText(res);
      const label = options.warnLabel ?? "aichat";
      const temperatureRefused = options.temperature !== undefined && /temperature/i.test(why);
      if (levels.length > 0 && !temperatureRefused) {
        const next = levels.shift();
        console.warn(`${label}: ${res.status} with reasoning_effort ${effort} on ${options.model}; asking again with ${next ?? "none"}: ${why}`);
        effort = next;
        continue;
      }
      if (options.temperature !== undefined) {
        // Some reasoning models take no temperature. When that was the stated reason the level stays as it is; when the
        // reason wasn't told, every level is tried again without one.
        console.warn(`${label}: ${res.status} on ${options.model}; asking again without a temperature: ${why}`);
        options = { ...options, temperature: undefined };
        if (!temperatureRefused) {
          levels = [...usable];
          effort = levels.shift();
        }
        continue;
      }
      console.warn(`${label}: ${res.status} on ${options.model}: ${why}`);
    }
    throw statusError(res.status, access);
  }
}

/** The start of a refused request's body for the logs: the service's reason, on one line (never the request). */
async function refusalText(res: Response): Promise<string> {
  const text = await res.text().catch(() => "");
  return text.replace(/\s+/g, " ").trim().slice(0, 300) || "(no reason given)";
}

/** The answer as a ChatReply, or the EditError an empty one is (with one warn line in the logs saying why). */
function finishReply(access: AiAccess, answer: ChatAnswer, status: number, contentType: string, bodyLength: number, options: ChatRequestOptions, startedAt: number): ChatReply {
  const seconds = Math.round((Date.now() - startedAt) / 100) / 10;
  if (answer.text.trim() === "") {
    warnEmpty(status, contentType, bodyLength, answer, options.warnLabel ?? "aichat");
    // A service can say the model itself is the problem with a 200; its own words never reach the page.
    if (answer.serviceError) throw new EditError(`${AI_PROVIDERS[access.provider].label} reported a problem with this model; try again or pick another.`);
    if (answer.finishReason === "length") {
      // The primer's room grows with its length and sections; every other feature's only way out is another model.
      const way = options.warnLabel === "aiprimer" ? "pick Short or fewer sections" : "pick another model";
      throw new EditError(`The AI used all its room for thinking and wrote nothing; try again, or ${way}.`);
    }
    throw new EditError("The AI's answer was empty.");
  }
  return {
    text: answer.text,
    seconds,
    outputTokens: outputTokensOf(answer.usage),
    reasoningTokens: reasoningTokensOf(answer.usage),
    finishReason: answer.finishReason,
  };
}

/** What a streamed answer tells while it comes: the model is thinking, or here is the next piece of its text. */
export type ChatStreamEvent = { kind: "thinking" } | { kind: "text"; text: string };

/** A streamed answer may take this long in all (the rules routes may run 300 s). */
const STREAM_TIMEOUT_MS = 270_000;
/** A streamed answer that sends nothing for this long has stopped. */
const STREAM_IDLE_MS = 120_000;

/** Whether a content part is a thinking model's thinking (Mistral: `{ type: "thinking", thinking: [...] }`). */
function isThinkingPart(part: unknown): boolean {
  return part !== null && typeof part === "object" && (part as { type?: unknown }).type === "thinking";
}

/**
 * The pieces one streamed chunk carries: its thinking (reasoning_content / reasoning, or Mistral's thinking parts) and
 * its answer text (a string, or text parts).
 */
function chunkPieces(delta: ChatFields | undefined): { thinking: boolean; text: string } {
  if (!delta) return { thinking: false, text: "" };
  const content = delta.content;
  const parts = Array.isArray(content) ? content : [];
  const thinking = reasoningOf(delta) !== "" || parts.some(isThinkingPart);
  const text = Array.isArray(content) ? contentText(parts.filter((p) => !isThinkingPart(p))) : contentText(content);
  return { thinking, text };
}

/**
 * One chat request whose answer streams in: [onEvent] hears "thinking" while the model thinks and each piece of text as
 * it is written, and the whole answer comes back at the end like chatRequest's (or the same EditErrors). A service that
 * answers in one JSON body instead is read whole and told as one piece. [signal] stops it (the page went away).
 */
export async function chatStream(
  access: AiAccess,
  messages: ChatMessage[],
  options: ChatRequestOptions,
  onEvent: (event: ChatStreamEvent) => void,
  signal?: AbortSignal,
  fetchFn: typeof fetch = fetch,
): Promise<ChatReply> {
  const controller = new AbortController();
  const stop = () => controller.abort();
  signal?.addEventListener("abort", stop);
  const total = setTimeout(stop, STREAM_TIMEOUT_MS);
  let idle = setTimeout(stop, STREAM_IDLE_MS);
  const startedAt = Date.now();
  try {
    const res = await sendChat(access, messages, options, true, controller.signal, fetchFn);
    const contentType = res.headers.get("content-type") ?? "";
    if (!res.body || !contentType.includes("event-stream")) {
      let raw: string;
      try {
        raw = await res.text();
      } catch {
        if (controller.signal.aborted) throw new EditError("The AI took too long; try again.");
        throw new EditError("The AI didn't answer.");
      }
      const whole = readAnswer(raw);
      if (whole.text !== "") onEvent({ kind: "text", text: whole.text });
      return finishReply(access, whole, res.status, contentType, raw.length, options, startedAt);
    }
    const answer: ChatAnswer = { ...NO_ANSWER, messageKeys: [] };
    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    let buffer = "";
    let bodyLength = 0;
    let firstTextAt: number | null = null;
    /** Reads one `data:` line of the stream into the answer, telling what it carried. */
    const readLine = (line: string) => {
      const data = /^\s*data:\s?(.*)$/.exec(line);
      if (!data) return;
      const payload = data[1].trim();
      if (payload === "" || payload === "[DONE]") return;
      let chunk: ChatBody | null;
      try {
        chunk = JSON.parse(payload) as ChatBody | null;
      } catch {
        return;
      }
      if (chunk === null || typeof chunk !== "object") return;
      if (hadError(chunk)) answer.serviceError = true;
      const choice = Array.isArray(chunk.choices) ? chunk.choices[0] : undefined;
      if (answer.messageKeys.length === 0) answer.messageKeys = keysOf(choice?.delta);
      const pieces = chunkPieces(choice?.delta);
      if (pieces.thinking) {
        answer.hasReasoning = true;
        onEvent({ kind: "thinking" });
      }
      if (pieces.text !== "") {
        firstTextAt ??= Date.now();
        answer.text += pieces.text;
        onEvent({ kind: "text", text: pieces.text });
      }
      if (typeof choice?.finish_reason === "string" && choice.finish_reason !== "") answer.finishReason = choice.finish_reason;
      if (chunk.usage !== undefined && chunk.usage !== null) answer.usage = chunk.usage;
      if (typeof chunk.model === "string") answer.model = chunk.model;
    };
    try {
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        clearTimeout(idle);
        idle = setTimeout(stop, STREAM_IDLE_MS);
        bodyLength += value.length;
        buffer += decoder.decode(value, { stream: true });
        const lines = buffer.split(/\r?\n/);
        buffer = lines.pop() ?? "";
        for (const line of lines) readLine(line);
      }
      buffer += decoder.decode();
      if (buffer !== "") readLine(buffer);
    } catch {
      if (controller.signal.aborted) throw new EditError(signal?.aborted ? "Stopped." : "The AI took too long; try again.");
      throw new EditError("The AI stopped answering; try again.");
    }
    const reply = finishReply(access, answer, res.status, contentType, bodyLength, options, startedAt);
    return firstTextAt === null ? reply : { ...reply, firstTextSeconds: Math.round((firstTextAt - startedAt) / 100) / 10 };
  } finally {
    clearTimeout(total);
    clearTimeout(idle);
    signal?.removeEventListener("abort", stop);
  }
}

/** What one primer request gave back: the text for the editor, and the numbers the dialog shows beside it. */
export interface PrimerAnswer {
  text: string;
  /** Seconds from just before the request to the whole answer being read, to one decimal. */
  seconds: number;
  /** The answer's completion tokens; null when the service sent no usage. */
  outputTokens: number | null;
  /** The tokens spent thinking, when the model reports them; null otherwise. */
  reasoningTokens: number | null;
}

/** One chat request for a primer, cleaned for the editor; its answer, or an EditError saying what went wrong. */
/** [effort] is how hard the model may think (the primer's own default unless the picker named one). */
export async function writePrimer(
  access: AiAccess,
  input: PrimerInput,
  options: AiOptions,
  model: string,
  fetchFn: typeof fetch = fetch,
  effort: ReasoningEffort = REASONING_EFFORT.primer,
  timeoutMs: number = PRIMER_TIMEOUT_MS,
): Promise<PrimerAnswer> {
  const prompt = buildPrompt(input, options);
  const reply = await chatRequest(
    access,
    [
      { role: "system", content: prompt.system },
      { role: "user", content: prompt.user },
    ],
    // A primer may be playful, gets the room its length needs, and is logged and named as the primer's own request.
    { ...withEffort({ maxTokens: MAX_TOKENS[options.length], temperature: 0.7 }, effort), model, warnLabel: "aiprimer", sessionLabel: "primer", timeoutMs },
    fetchFn,
  );
  const text = cleanPrimer(reply.text);
  if (!text) throw new EditError("The AI's answer was empty.");
  return { text, seconds: reply.seconds, outputTokens: reply.outputTokens, reasoningTokens: reply.reasoningTokens };
}

/** "Bracket 2 (Battlecruiser)" for a bracket, or null (the app's bracketName). */
function bracketText(b: number | null): string | null {
  return b != null ? `Bracket ${b}${bracketName(b) ? ` (${bracketName(b)})` : ""}` : null;
}

/** What a card does, on one line, as the prompt shows it; null for a basic land or a card without known details. */
export function primerCardText(d: DeckInfo | undefined): string | null {
  if (!d || d.t === "" || /\bBasic\b.*\bLand\b/.test(d.t)) return null;
  const numbers = [d.pt ?? (d.l ? `loyalty ${d.l}` : d.d ? `defense ${d.d}` : ""), d.bs ?? ""].filter((x) => x !== "").join(" // ");
  const text = (d.o ?? "").split(FACE_BREAK).join(" // ").replace(/\s+/g, " ").trim();
  return [d.m, d.t, numbers, text].filter((x) => x !== "").join(" | ");
}

/**
 * A deck as the prompt sees it: its commanders, its main deck by category, its roles, bracket, combos, the owner's
 * card notes and, from [info] (by Scryfall id), what each card does. No prices and nothing about the collection. Pass
 * the same extras the deck GET route does, so the roles line is filled in.
 */
export function deckPrimerInput(file: SyncFile, id: number, extras: DeckViewExtras, info: Record<string, DeckInfo> = {}): PrimerInput | null {
  const sd = syncDecks(file).find((x) => x.deck.archidektId === id);
  const view = deckView(file, id, null, null, null, extras);
  if (!view) return null;
  const main = view.rows.filter((r) => !r.maybeboard);
  const d = view.deck;
  const combos = (view.salt ? allCombos(view.salt) : []).map((c) => {
    const what = comboResultText(c);
    return what ? `${comboPiecesText(c)}: ${what}` : comboPiecesText(c);
  });
  // One line a card, the commanders first; two printings of a card say the same.
  const cardTexts = new Map<string, string>();
  for (const c of [...(sd?.cards ?? [])].filter((x) => !x.maybeboard).sort((a, b) => Number(b.commander) - Number(a.commander))) {
    const text = primerCardText(info[c.card.scryfallId]);
    if (text && !cardTexts.has(c.card.name)) cardTexts.set(c.card.name, text);
  }
  return {
    deckName: d.name,
    commanders: main.filter((r) => r.commander).map((r) => r.name),
    sections: sections(main, "CATEGORY").map((s) => ({ title: s.title, cards: s.rows.map((r) => ({ name: r.name, quantity: r.quantity })) })),
    roles: view.roles.map((r) => `${r.role} ${r.count}${r.role === "Lands" && r.extra > 0 ? `+${r.extra}` : ""}`).join(" · "),
    bracket: bracketText(sd ? deckBracket(sd.deck) : null),
    power: null,
    combos,
    // The notes of the cards the primer is about; the maybeboard's own notes would name cards the list doesn't have.
    notes: main.flatMap((r) => (r.note ? [{ name: r.name, note: r.note }] : [])),
    cardTexts: [...cardTexts].map(([name, text]) => ({ name, text })),
  };
}
