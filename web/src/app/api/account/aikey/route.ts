// Settings → AI key: an account's own key for the AI deck primers (OpenCode Go, Mistral or OpenRouter). The owner's
// account uses the website's key instead, so it never saves one. A key is only ever answered as its last four characters.
// The same page keeps the daily limits (lib/ailimits.ts) and each feature's default model (lib/aimodels.ts).
import { aiConfigured, checkAiKey, cleanAiKey, openAiKey, sealAiKey, websiteAccess, websiteServices } from "@/lib/aiprimer";
import { cleanAiLimits, leftToday, limitsFor, MAX_AI_LIMIT } from "@/lib/ailimits";
import { cleanAiModelChoice, isAiFeature } from "@/lib/aimodels";
import { AI_PROVIDERS, isAiProvider, type AiProvider } from "@/lib/aiprimershared";
import { needStore } from "@/lib/accountweb";
import { currentAccount, errorResponse, fromOurPages, json } from "@/lib/auth";
import { isUser } from "@/lib/session";
import { EditError } from "@/lib/wishlist";

export const dynamic = "force-dynamic";

/** The services this account can keep a default model for: the website's own keys for the owner's, else its key's one. */
function servicesFor(admin: boolean, keyProvider: AiProvider | null): { id: AiProvider; label: string }[] {
  if (admin) return websiteServices();
  return keyProvider === null ? [] : [{ id: keyProvider, label: AI_PROVIDERS[keyProvider].label }];
}

/**
 * Which key this account writes with, the one it has saved (never the key itself), its daily limits and what's left of
 * them, and the default model each AI feature writes with.
 */
export async function GET() {
  const a = await currentAccount();
  if (!a || !isUser(a)) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const store = needStore();
    // The owner's account uses the website's key, so a saved key of its own means nothing.
    const row = a.admin ? null : await store.aiKey(a.accountId);
    const key = row ? openAiKey(row.sealedKey) : null;
    // A row whose service this website doesn't know, or whose key SESSION_SECRET can no longer open, is unreadable.
    const keyProvider: AiProvider | null = row !== null && isAiProvider(row.provider) && key !== null ? row.provider : null;
    const saved = keyProvider !== null && row !== null && key !== null ? { provider: keyProvider, label: AI_PROVIDERS[keyProvider].label, last4: key.slice(-4), savedAt: row.savedAt } : null;
    // The service the website's own key belongs to (the owner's account writes with it), or null when there is none.
    const website = websiteAccess();
    return json({
      usesWebsiteKey: a.admin,
      websiteKeySet: aiConfigured(),
      // What the panel calls the website's key: Mistral when that is set up, otherwise OpenCode Go.
      websiteProvider: website === null ? null : AI_PROVIDERS[website.provider].label,
      // Every service the website has a key for, in the order the owner can pick between them.
      websiteProviders: websiteServices().map((s) => s.label),
      providers: (Object.keys(AI_PROVIDERS) as AiProvider[]).map((id) => ({ id, label: AI_PROVIDERS[id].label })),
      saved,
      unreadable: row !== null && saved === null,
      // How many AI requests a day this account allows itself, how many of each are left today, and the most any limit
      // can be set to (the pages hide a button whose feature has none left).
      limits: await limitsFor(store, a.accountId),
      left: await leftToday(store, a.accountId),
      maxLimit: MAX_AI_LIMIT,
      // The default model each feature writes with, and the services this account may pick one from.
      models: await store.aiModels(a.accountId).catch(() => ({})),
      modelServices: servicesFor(a.admin, keyProvider),
    });
  } catch (e) {
    return errorResponse(e);
  }
}

/**
 * {action: "save", provider, key}: checks the key with the service, then keeps it sealed; {action: "remove"}: forgets it;
 * {action: "limits", primer, rules, upgrades}: keeps this account's daily AI limits; {action: "models", feature,
 * provider, model}: keeps one feature's default model; {action: "models", feature, reset: true}: forgets it again.
 */
export async function POST(req: Request) {
  if (!fromOurPages(req)) return json({ error: "Not allowed." }, 403);
  const a = await currentAccount();
  if (!a || !isUser(a)) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const store = needStore();
    const body = (await req.json().catch(() => ({}))) as { action?: unknown; provider?: unknown; key?: unknown; primer?: unknown; rules?: unknown; upgrades?: unknown; feature?: unknown; model?: unknown; reset?: unknown };
    const now = Date.now();
    if (body.action === "save") {
      if (a.admin) throw new EditError("Your account uses the website's own key.");
      if (!isAiProvider(body.provider)) throw new EditError("Pick OpenCode Go, Mistral or OpenRouter.");
      const provider = body.provider;
      const key = cleanAiKey(body.key);
      if (!key) throw new EditError("That doesn't look like an API key.");
      // A key the service refuses is not kept, so a wrong one is never stored.
      await checkAiKey({ provider, key, shared: false });
      await store.setAiKey(a.accountId, { provider, sealedKey: sealAiKey(key, now), savedAt: now });
      return json({ note: `Saved. ${AI_PROVIDERS[provider].label} accepted the key.` });
    }
    if (body.action === "remove") {
      await store.setAiKey(a.accountId, null);
      return json({ note: "Your key is removed." });
    }
    if (body.action === "limits") {
      // The panel's three numbers, each rounded and clamped; 0 turns that feature off.
      const limits = cleanAiLimits(body);
      await store.setAiLimits(a.accountId, limits);
      return json({ note: "Saved.", limits });
    }
    if (body.action === "models") {
      if (!isAiFeature(body.feature)) throw new EditError("Pick one of the three AI features.");
      const feature = body.feature;
      if (body.reset === true) {
        await store.setAiModel(a.accountId, feature, null, now);
        return json({ note: "Saved." });
      }
      const choice = cleanAiModelChoice(body);
      if (!choice) throw new EditError("Pick a model.");
      // Only a service this account writes with: the website's own keys for the owner's account, the service its own
      // key belongs to for any other.
      const row = a.admin ? null : await store.aiKey(a.accountId);
      const key = row ? openAiKey(row.sealedKey) : null;
      const services = servicesFor(a.admin, row !== null && isAiProvider(row.provider) && key !== null ? row.provider : null);
      if (!services.some((s) => s.id === choice.provider)) throw new EditError("That AI service isn't one this account can use.");
      await store.setAiModel(a.accountId, feature, choice, now);
      return json({ note: "Saved." });
    }
    return json({ error: "Unknown action." }, 400);
  } catch (e) {
    return errorResponse(e);
  }
}
