// The start every AI route shares, whichever feature it asks about: whose key the request runs on and the model it
// asks for. Only the owner's account may pick a service (its own key is the website's), and a service the website has
// no key for is refused rather than sending one service's model id to the other. Server only.
import type { AccountStore } from "./accounts";
import type { AiFeature } from "./ailimits";
import { cleanAiModelChoice, effortOf, savedChoice, startingEffort, type AiModelChoice } from "./aimodels";
import { accessFor, chatRequest, listModels, type AiAccess } from "./aiprimer";
import { AI_PROVIDERS, effortLevels, fitEffort, modelOf, modelSettings, type ReasoningEffort } from "./aiprimershared";
import type { RulesDeps } from "./airules";
import { EditError } from "./wishlist";

/** Whose key one AI request runs on, the model it asks for and how hard that model may think. */
export interface AiRun {
  access: AiAccess;
  model: string;
  effort: ReasoningEffort;
}

/** Whether a body named [value] at all: a missing, empty or blank name is no name. */
function named(value: unknown): boolean {
  return value !== undefined && value !== null && !(typeof value === "string" && value.trim() === "");
}

/**
 * The model a saved choice writes with on [access]: the saved model while the service still lists it, the service's own
 * default when its list loads without it, and the saved model anyway when the list can't be read (a list that is down
 * must not throw the account's choice away).
 */
async function savedModelOn(access: AiAccess, saved: AiModelChoice): Promise<string> {
  try {
    return (await listModels(access)).includes(saved.model) ? saved.model : AI_PROVIDERS[access.provider].defaultModel;
  } catch {
    return saved.model;
  }
}

/**
 * The key and the model for one AI request of [account] for [feature], from the body's optional provider and model: the
 * body's own model, else the model the account last picked for that feature, else the service's own default. The body's
 * provider only names which of the website's keys the owner's account writes with; another account's saved key is the
 * one it writes with, whatever the body says. A model the body names is remembered as the feature's choice (since app
 * 1.127 the pickers start on the last one picked, on the website and every phone alike). The thinking level is the body's
 * `effort` (since app 1.136), else the one the feature last asked for, else the feature's default; a level the body
 * names is remembered with the model. A level the model doesn't have is fitted to the ones it has (an older phone's
 * Medium is Low on Mistral 5 Flash). Throws the EditError every AI feature shows when there is no key, or when the service asked for isn't set up.
 */
export async function aiRunFor(
  account: { accountId: number; admin: boolean },
  store: AccountStore | null,
  body: Record<string, unknown>,
  feature: AiFeature,
): Promise<AiRun> {
  const asked = named(body.provider);
  const own = named(body.model);
  const remembered = await savedChoice(store, account.accountId, feature);
  // The saved model is only written with when the body names neither a service nor a model.
  const saved = asked || own ? null : remembered;
  // The saved service is asked for by name: for the owner's account that is which of the website's keys it wants, and
  // for any other account accessFor ignores it and answers the service its own key belongs to.
  const access = await accessFor(account, store, Date.now(), (asked ? body.provider : saved?.provider) ?? null);
  if (!access) throw new EditError(account.admin ? "The AI isn't set up on this website." : "Add your own AI key under Settings → AI key first.");
  if (account.admin && asked && body.provider !== access.provider) throw new EditError("That AI service isn't set up on this website.");
  const fallback = AI_PROVIDERS[access.provider].defaultModel;
  // Only a saved choice for the service this request runs on can be used: the owner's account when the website has a
  // key for it, any other account when it is the service its own key belongs to.
  const usable = saved !== null && saved.provider === access.provider ? saved : null;
  const model = own ? modelOf(body.model, fallback) : usable !== null ? await savedModelOn(access, usable) : fallback;
  const levelNamed = effortOf(body.effort);
  const askedEffort = levelNamed === null ? null : fitEffort(levelNamed, effortLevels(model, feature));
  // An older phone names a model but no level: the level kept from the website stays as it is.
  if (own || askedEffort) {
    const effort = askedEffort ?? (remembered?.effort === undefined ? undefined : startingEffort(remembered, feature, model));
    await remember(store, account.accountId, feature, remembered, cleanAiModelChoice({ provider: access.provider, model, effort }));
  }
  return { access, model, effort: askedEffort ?? startingEffort(remembered, feature, model) };
}

/**
 * The rules chat's first step for both routes (the AI names the rules the question needs): never streamed to the
 * screen and always on "low" (more thought there only made it slow and empty, 2026-12-06). Undefined for a model that
 * answers as well without it.
 */
export function rulesPickFor(access: AiAccess, model: string): RulesDeps["pick"] {
  if (modelSettings(model).skipRulePick) return undefined;
  return (messages, options) => chatRequest(access, messages, { ...options, model, warnLabel: "rulespick", sessionLabel: "rules" });
}

/** Keeps [picked] as [feature]'s last choice unless it is the one already kept; a save that fails never stops the request. */
async function remember(store: AccountStore | null, accountId: number, feature: AiFeature, kept: AiModelChoice | null, picked: AiModelChoice | null): Promise<void> {
  if (!store || picked === null || (kept !== null && kept.provider === picked.provider && kept.model === picked.model && kept.effort === picked.effort)) return;
  await store.setAiModel(accountId, feature, picked, Date.now()).catch(() => undefined);
}

/** A deck id as a request gave it (a number, or a number as text); null when it can't be one. */
export function deckIdOf(raw: unknown): number | null {
  const n = typeof raw === "number" ? raw : typeof raw === "string" && raw.trim() !== "" ? Number(raw) : Number.NaN;
  return Number.isSafeInteger(n) ? n : null;
}
