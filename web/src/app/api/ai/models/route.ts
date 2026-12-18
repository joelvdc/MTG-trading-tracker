// The AI models a website picker offers ("Write with AI", the rules chat, upgrades and AI recommendations): the account's
// service (one of the website's keys for the owner's account, its own key for any other), its list with the default
// model first. With no ?provider= the picker starts on the service the ?feature= last wrote with, and on that model when
// the service still offers it (since app 1.127 every use remembers its model: lib/airouteshared.ts).
import { accountStore } from "@/lib/accounts";
import { isAiFeature, levelsByModel, savedChoice, startingEffort } from "@/lib/aimodels";
import { accessFor, listModels, websiteServices } from "@/lib/aiprimer";
import { AI_PROVIDERS, DEFAULT_MODEL } from "@/lib/aiprimershared";
import { currentAccount, json } from "@/lib/auth";
import { isUser } from "@/lib/session";

export const dynamic = "force-dynamic";

export async function GET(req: Request) {
  const a = await currentAccount();
  if (!a || !isUser(a)) return json({ error: "Log in first.", loggedOut: true }, 401);
  // Only the owner's account can pick a service: ?provider= is ignored for every other account.
  const wanted = new URL(req.url).searchParams.get("provider")?.trim() || null;
  const store = accountStore();
  // The feature whose picker asks (?feature=primer|rules|upgrades, the primer when it says none): it starts on the
  // service and model that feature last wrote with.
  const asked = new URL(req.url).searchParams.get("feature");
  const feature = isAiFeature(asked) ? asked : "primer";
  const saved = await savedChoice(store, a.accountId, feature);
  // The saved service is the one the dialog starts on; accessFor ignores it for another account, whose own key decides.
  const access = await accessFor(a, store, Date.now(), wanted ?? saved?.provider ?? null);
  // The dialog then asks the account to save a key, or says the website has none that the owner's account could use.
  if (!access) return json({ configured: false, needsKey: !a.admin, models: [], defaultModel: DEFAULT_MODEL, effort: startingEffort(saved, feature, DEFAULT_MODEL) });
  const defaultModel = AI_PROVIDERS[access.provider].defaultModel;
  const provider = AI_PROVIDERS[access.provider].label;
  // Which service this list is, and (for the owner's account) every service it can switch between.
  const service = access.provider;
  const services = a.admin ? websiteServices() : [];
  // The feature's last model, when it belongs to this service: it is the one the picker starts on.
  const savedModel = saved !== null && saved.provider === access.provider ? saved.model : null;
  /** The last model moved to the front of [models], or [models] itself when the service doesn't offer it. */
  const lastFirst = (models: string[]): string[] => (savedModel !== null && models.includes(savedModel) ? [savedModel, ...models.filter((m) => m !== savedModel)] : models);
  try {
    const models = lastFirst(await listModels(access));
    const startsOn = savedModel !== null && models.includes(savedModel) ? savedModel : defaultModel;
    return json({
      configured: true,
      needsKey: false,
      provider,
      models,
      // What the picker starts on (the feature's last model), and the service's own default.
      defaultModel: startsOn,
      serviceDefault: defaultModel,
      service,
      services,
      // The thinking level the picker starts on, and the levels each model has (since app 1.138).
      effort: startingEffort(saved, feature, startsOn),
      levels: levelsByModel(models, feature),
    });
  } catch (e) {
    // The dialog can still offer the default model, and says why the list isn't there.
    return json({
      configured: true,
      needsKey: false,
      provider,
      models: [defaultModel],
      defaultModel,
      serviceDefault: defaultModel,
      service,
      services,
      effort: startingEffort(saved, feature, defaultModel),
      levels: levelsByModel([defaultModel], feature),
      error: e instanceof Error ? e.message : "The AI isn't reachable right now.",
    });
  }
}
