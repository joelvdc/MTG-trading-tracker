// The default AI model each feature starts on, per account (Settings → AI key → Default models): which service, and
// which of its models, a request writes with when it names neither. Kept in the ai_models table (lib/accounts.ts), one
// row per account and feature, like the daily limits in ai_limits (lib/ailimits.ts). Server only.
import type { AccountStore } from "./accounts";
import type { AiFeature } from "./ailimits";
import { isAiProvider, type AiProvider } from "./aiprimershared";

/** One feature's saved default model: the service and the model id it writes with. */
export interface AiModelChoice {
  provider: AiProvider;
  model: string;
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
  return model !== "" && model.length <= MAX_MODEL_LENGTH && !/\s/.test(model) ? { provider: o.provider, model } : null;
}

/** The account's saved choice for [feature]; null when it saved none, when the table can't be read, or with no store. */
export async function savedChoice(store: AccountStore | null, accountId: number, feature: AiFeature): Promise<AiModelChoice | null> {
  const saved = store ? await store.aiModels(accountId).catch(() => null) : null;
  return saved?.[feature] ?? null;
}
