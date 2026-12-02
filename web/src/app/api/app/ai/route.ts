// A phone's AI status (app 1.125): whether this account can use the AI at all, the services it may pick between, the
// model its service starts on, and how many uses of each AI feature are left today. The phone hides a button whose
// limit is 0 and says why the others can't be used. The saved primer model is the one the "Write with AI" dialog starts
// on: its service comes first and its model is the default, so the phone needs no picker of its own.
import { loggedOut, needStore, phoneAccount } from "@/lib/accountweb";
import { leftToday, limitsFor } from "@/lib/ailimits";
import { savedChoice } from "@/lib/aimodels";
import { accessFor, websiteServices } from "@/lib/aiprimer";
import { AI_PROVIDERS } from "@/lib/aiprimershared";
import { errorResponse, json } from "@/lib/auth";

export const dynamic = "force-dynamic";

/** {available, services, provider, defaultModel, limits, left}: the account's AI as far as it can be used now. */
export async function GET(req: Request) {
  const p = await phoneAccount(req);
  if (!p) return loggedOut();
  try {
    const store = needStore();
    const a = p.account;
    // Only the owner's account can pick a service: ?provider= is ignored for every other account.
    const wanted = new URL(req.url).searchParams.get("provider")?.trim() || null;
    const saved = await savedChoice(store, a.id, "primer");
    const access = await accessFor({ accountId: a.id, admin: a.admin }, store, Date.now(), wanted ?? saved?.provider ?? null);
    // The saved primer choice, when this request runs on the service it belongs to (the website has a key for it, or it
    // is the service the account's own key belongs to).
    const used = saved !== null && access !== null && saved.provider === access.provider ? saved : null;
    // Every service the owner's account can choose between; another account has the one its key belongs to.
    const listed = a.admin
      ? websiteServices()
      : access
        ? [{ id: access.provider, label: AI_PROVIDERS[access.provider].label }]
        : [];
    return json({
      available: access !== null,
      // The saved primer service comes first: the app starts the dialog on the first service it is given.
      services: used === null ? listed : [...listed.filter((s) => s.id === used.provider), ...listed.filter((s) => s.id !== used.provider)],
      provider: access?.provider ?? null,
      defaultModel: used !== null ? used.model : access ? AI_PROVIDERS[access.provider].defaultModel : null,
      limits: await limitsFor(store, a.id),
      left: await leftToday(store, a.id),
    });
  } catch (e) {
    return errorResponse(e);
  }
}
