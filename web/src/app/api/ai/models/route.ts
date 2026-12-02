// The AI models the deck page's "Write with AI" dialog offers: the account's service (one of the website's keys for the
// owner's account, its own key for any other), its list with the default model first. With no ?provider= the dialog starts
// on the account's saved primer service, and on the model it saved there when that service still offers it.
import { accountStore } from "@/lib/accounts";
import { savedChoice } from "@/lib/aimodels";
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
  const saved = await savedChoice(store, a.accountId, "primer");
  // The saved service is the one the dialog starts on; accessFor ignores it for another account, whose own key decides.
  const access = await accessFor(a, store, Date.now(), wanted ?? saved?.provider ?? null);
  // The dialog then asks the account to save a key, or says the website has none that the owner's account could use.
  if (!access) return json({ configured: false, needsKey: !a.admin, models: [], defaultModel: DEFAULT_MODEL });
  const defaultModel = AI_PROVIDERS[access.provider].defaultModel;
  const provider = AI_PROVIDERS[access.provider].label;
  // Which service this list is, and (for the owner's account) every service it can switch between.
  const service = access.provider;
  const services = a.admin ? websiteServices() : [];
  // The primer's saved model, when it belongs to this service: it is the one the dialog starts on.
  const savedModel = saved !== null && saved.provider === access.provider ? saved.model : null;
  /** The saved model moved to the front of [models], or [models] itself when the service doesn't offer it. */
  const primerFirst = (models: string[]): string[] => (savedModel !== null && models.includes(savedModel) ? [savedModel, ...models.filter((m) => m !== savedModel)] : models);
  try {
    const models = primerFirst(await listModels(access));
    return json({
      configured: true,
      needsKey: false,
      provider,
      models,
      // What the dialog starts on (the saved primer model), and the service's own default, which is what the feature it
      // is asked for falls back to (Settings → AI key's rows for the other features).
      defaultModel: savedModel !== null && models.includes(savedModel) ? savedModel : defaultModel,
      serviceDefault: defaultModel,
      service,
      services,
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
      error: e instanceof Error ? e.message : "The AI isn't reachable right now.",
    });
  }
}
