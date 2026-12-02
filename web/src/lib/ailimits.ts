// How many AI requests each account may make in a UTC day, per feature. The counts live in the jobs table
// (lib/accounts.ts), one row per account, feature and day, so they need no new table of their own; the limits each
// account sets itself are kept in the ai_limits table (Settings → AI key → Daily limits).
import type { AccountStore } from "./accounts";
import { MAX_PER_DAY } from "./aiprimershared";
import { EditError } from "./wishlist";

/** The AI features that count against a daily limit. [upgrades] counts both Upgrades from my cards and AI ideas. */
export type AiFeature = "primer" | "rules" | "upgrades";

/** How many uses of each feature an account may make in a UTC day. */
export interface AiLimits {
  primer: number;
  rules: number;
  upgrades: number;
}

/** The limits of an account that never changed them. */
export const DEFAULT_AI_LIMITS: AiLimits = { primer: MAX_PER_DAY, rules: 100, upgrades: 20 };

/** The most any limit can be set to; 0 turns a feature off. */
export const MAX_AI_LIMIT = 1000;

/** The features, in the order the Settings panel shows them. */
const AI_FEATURES: AiFeature[] = ["primer", "rules", "upgrades"];

/** What each feature's count for a day is called in the jobs table (the primer's name is the one it has always had). */
const JOB_NAMES: Record<AiFeature, string> = { primer: "aiprimer", rules: "airules", upgrades: "aiupgrades" };

/** The day the daily limits count in, as the app's jobs do: UTC. */
export const utcDay = (at: number): string => new Date(at).toISOString().slice(0, 10);

/** One limit as it is kept: a whole number from 0 to [MAX_AI_LIMIT]; anything else is the default. */
function cleanLimit(raw: unknown, fallback: number): number {
  const n = typeof raw === "number" ? raw : typeof raw === "string" && raw.trim() !== "" ? Number(raw) : Number.NaN;
  return Number.isFinite(n) ? Math.min(MAX_AI_LIMIT, Math.max(0, Math.round(n))) : fallback;
}

/** Three limits as they are kept: each value rounded and clamped, and the default where one is missing or garbage. */
export function cleanAiLimits(raw: unknown): AiLimits {
  const o = raw !== null && typeof raw === "object" ? (raw as Record<string, unknown>) : {};
  return {
    primer: cleanLimit(o.primer, DEFAULT_AI_LIMITS.primer),
    rules: cleanLimit(o.rules, DEFAULT_AI_LIMITS.rules),
    upgrades: cleanLimit(o.upgrades, DEFAULT_AI_LIMITS.upgrades),
  };
}

/** The account's saved limits, or the defaults when it saved none (or they can't be read). */
export async function limitsFor(store: AccountStore | null, accountId: number): Promise<AiLimits> {
  const saved = store ? await store.aiLimits(accountId).catch(() => null) : null;
  return saved ? cleanAiLimits(saved) : { ...DEFAULT_AI_LIMITS };
}

/** The jobs row that counts one feature's uses for the account on [now]'s UTC day. */
function useKey(feature: AiFeature, accountId: number, now: number): string {
  return `${JOB_NAMES[feature]}:${accountId}:${utcDay(now)}`;
}

/** How many times the account used the feature that [key] counts so far today (0 when it hasn't, or can't be read). */
async function usedSoFar(store: AccountStore | null, key: string): Promise<number> {
  const last = store ? await store.job(key).catch(() => null) : null;
  const counted = last?.info.count;
  return typeof counted === "number" && Number.isFinite(counted) ? Math.max(0, Math.floor(counted)) : 0;
}

/** What a refused request says: the feature is off, or its day's count is used up. */
function limitMessage(feature: AiFeature, used: number, limit: number): string {
  if (limit === 0) return "This AI feature is turned off under Settings → AI key.";
  if (feature === "rules") return `You've asked ${used} rules questions today; more tomorrow.`;
  if (feature === "upgrades") return `You've used ${used} AI suggestions today; more tomorrow.`;
  return `You've written ${used} primers with AI today; more tomorrow.`;
}

/** One use of a feature, taken before the AI is asked: what to count afterwards, what was used and the limit. */
export interface AiUse {
  key: string;
  used: number;
  limit: number;
}

/** Takes one use of [feature]: its count for the day and the limit; an EditError when the day's room is gone. */
export async function startAiUse(store: AccountStore | null, accountId: number, feature: AiFeature, now = Date.now()): Promise<AiUse> {
  const limit = (await limitsFor(store, accountId))[feature];
  const key = useKey(feature, accountId, now);
  const used = await usedSoFar(store, key);
  if (used >= limit) throw new EditError(limitMessage(feature, used, limit));
  return { key, used, limit };
}

/** The feature and account a use key was made for. */
function ofKey(key: string): { feature: AiFeature; accountId: number } {
  const [name, id] = key.split(":");
  const feature = AI_FEATURES.find((f) => JOB_NAMES[f] === name) ?? "primer";
  return { feature, accountId: Number(id) };
}

/** Counts a use that came back, and answers what's left today; a count that can't be saved never throws. */
export async function finishAiUse(store: AccountStore | null, key: string, used: number, now = Date.now()): Promise<number> {
  const counted = used + 1;
  if (store) await store.setJob(key, now, { count: counted }).catch(() => undefined);
  const { feature, accountId } = ofKey(key);
  const limit = (await limitsFor(store, accountId))[feature];
  return Math.max(0, limit - counted);
}

/** How many uses of each feature the account has left on [now]'s UTC day. */
export async function leftToday(store: AccountStore | null, accountId: number, now = Date.now()): Promise<AiLimits> {
  const limits = await limitsFor(store, accountId);
  const left: AiLimits = { primer: 0, rules: 0, upgrades: 0 };
  for (const feature of AI_FEATURES) left[feature] = Math.max(0, limits[feature] - (await usedSoFar(store, useKey(feature, accountId, now))));
  return left;
}
