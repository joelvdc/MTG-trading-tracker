// The AI models a phone's pickers offer ("Write with AI", the rules chat, upgrades and AI recommendations): the
// account's service (one of the website's keys for the owner's account, its own key for any other), its list with the
// default model first. With no ?provider= the list is of the service the ?feature= last wrote with, that model first
// when the service still offers it (since app 1.127 every use remembers its model: lib/airouteshared.ts).
import { loggedOut, needStore, phoneAccount } from "@/lib/accountweb";
import { isAiFeature, levelsByModel, savedChoice, startingEffort } from "@/lib/aimodels";
import { accessFor, listModels } from "@/lib/aiprimer";
import { AI_PROVIDERS } from "@/lib/aiprimershared";
import { errorResponse, json } from "@/lib/auth";
import { EditError } from "@/lib/wishlist";

export const dynamic = "force-dynamic";

/**
 * {models: string[], effort, levels} for the account's service, or the one ?provider= names (the owner's account only).
 * effort is the thinking level the feature last asked for, else its default (since app 1.136), fitted to the first
 * model; levels says which ones each model has. A phone that knows Max says ?max=1 (since app 1.138): an older one would
 * read "max" as no level and fall back to Medium, so it is told "high".
 */
export async function GET(req: Request) {
  const p = await phoneAccount(req);
  if (!p) return loggedOut();
  try {
    const a = p.account;
    const store = needStore();
    const wanted = new URL(req.url).searchParams.get("provider")?.trim() || null;
    // The feature whose picker asks (?feature=primer|rules|upgrades, the primer when it says none): it starts on the
    // service and model that feature last wrote with.
    const asked = new URL(req.url).searchParams.get("feature");
    const feature = isAiFeature(asked) ? asked : "primer";
    const saved = await savedChoice(store, a.id, feature);
    // The saved service is the one the dialog starts on; for another account its own key decides, whatever this says.
    const access = await accessFor({ accountId: a.id, admin: a.admin }, store, Date.now(), wanted ?? saved?.provider ?? null);
    if (!access) throw new EditError(a.admin ? "The AI isn't set up on this website." : "Add your own AI key under Settings → AI key first.");
    const models = await listModels(access);
    // The feature's last model comes first when this is its service's list, so the app starts the picker on it.
    const savedModel = saved !== null && saved.provider === access.provider && models.includes(saved.model) ? saved.model : null;
    const effort = startingEffort(saved, feature, savedModel ?? models[0] ?? AI_PROVIDERS[access.provider].defaultModel);
    const knowsMax = new URL(req.url).searchParams.get("max") === "1";
    return json({
      models: savedModel === null ? models : [savedModel, ...models.filter((m) => m !== savedModel)],
      effort: effort === "max" && !knowsMax ? "high" : effort,
      levels: levelsByModel(models, feature),
    });
  } catch (e) {
    return errorResponse(e);
  }
}
