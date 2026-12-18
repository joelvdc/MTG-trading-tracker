// The default AI model each feature starts on, per account (Settings → AI key → Default models): which service, and
// which of its models, a request writes with when it names neither. Kept in the ai_models table (lib/accounts.ts), one
// row per account and feature, like the daily limits in ai_limits (lib/ailimits.ts). Server only.
import type { AccountStore } from "./accounts";
import type { AiFeature } from "./ailimits";
import { effortLevels, fitEffort, isAiProvider, isReasoningEffort, REASONING_EFFORT, type AiProvider, type ReasoningEffort } from "./aiprimershared";

/**
 * One feature's saved default model: the service, the model id it writes with and, since app 1.136, the thinking level
 * last asked for (missing in older rows: the feature's own default then).
 */
export interface AiModelChoice {
  provider: AiProvider;
  model: string;
  effort?: ReasoningEffort;
}

/** [value] when it names a thinking level, else null; effortLevels says which of them a model takes. */
export function effortOf(value: unknown): ReasoningEffort | null {
  return isReasoningEffort(value) ? value : null;
}

/**
 * The level [feature] starts on with [model]: the one it last asked for, else the feature's own default, fitted to the
 * levels the model has (a saved Medium is Low on a model without it).
 */
export function startingEffort(saved: AiModelChoice | null, feature: AiFeature, model: string): ReasoningEffort {
  return fitEffort(saved?.effort ?? REASONING_EFFORT[feature], effortLevels(model, feature));
}

/** The thinking levels of each of [models] in [feature], by model id, as the model lists send them to the pickers. */
export function levelsByModel(models: string[], feature: AiFeature): Record<string, ReasoningEffort[]> {
  return Object.fromEntries(models.map((model) => [model, effortLevels(model, feature)]));
}

/** The most room any answer gets, also on "high". */
const MOST_TOKENS = 32_000;

/**
 * A chat's options at thinking level [effort]: on "high" the answer gets twice the room (at most [MOST_TOKENS]) and on "max" all of it, because
 * the thinking counts against max_tokens and could otherwise use it all before a word of the answer is written.
 */
export function withEffort<T extends { maxTokens: number }>(options: T, effort: ReasoningEffort): T & { reasoningEffort: ReasoningEffort } {
  const maxTokens = effort === "max" ? MOST_TOKENS : effort === "high" ? Math.min(options.maxTokens * 2, MOST_TOKENS) : options.maxTokens;
  return { ...options, maxTokens, reasoningEffort: effort };
}

/** The AI features that keep a default model, in the order Settings → AI key shows them. */
const AI_MODEL_FEATURES: AiFeature[] = ["primer", "rules", "upgrades"];

/** Whether [value] names one of the three features. */
export function isAiFeature(value: unknown): value is AiFeature {
  return typeof value === "string" && (AI_MODEL_FEATURES as string[]).includes(value);
}

/** The longest model id a saved choice may hold (the services' own ids are far shorter). */
const MAX_MODEL_LENGTH = 200;

/** One choice as a page may send it, or null when it can't be one: a known service and a model id without spaces. */
export function cleanAiModelChoice(raw: unknown): AiModelChoice | null {
  const o = raw !== null && typeof raw === "object" ? (raw as Record<string, unknown>) : {};
  if (!isAiProvider(o.provider)) return null;
  const model = typeof o.model === "string" ? o.model.trim() : "";
  if (model === "" || model.length > MAX_MODEL_LENGTH || /\s/.test(model)) return null;
  const effort = effortOf(o.effort);
  return effort ? { provider: o.provider, model, effort } : { provider: o.provider, model };
}

/** The account's saved choice for [feature]; null when it saved none, when the table can't be read, or with no store. */
export async function savedChoice(store: AccountStore | null, accountId: number, feature: AiFeature): Promise<AiModelChoice | null> {
  const saved = store ? await store.aiModels(accountId).catch(() => null) : null;
  return saved?.[feature] ?? null;
}
