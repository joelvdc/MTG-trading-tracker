// A phone's AI status (app 1.125): whether this account can use the AI at all, the services it may pick between, the
// model its service starts on, and how many uses of each AI feature are left today. The phone hides a button whose
// limit is 0 and says why the others can't be used.
import { loggedOut, needStore, phoneAccount } from "@/lib/accountweb";
import { leftToday, limitsFor } from "@/lib/ailimits";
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
    const wanted = new URL(req.url).searchParams.get("provider");
    const access = await accessFor({ accountId: a.id, admin: a.admin }, store, Date.now(), wanted);
    return json({
      available: access !== null,
      // Every service the owner's account can choose between; another account has the one its key belongs to.
      services: a.admin ? websiteServices() : access ? [{ id: access.provider, label: AI_PROVIDERS[access.provider].label }] : [],
      provider: access?.provider ?? null,
      defaultModel: access ? AI_PROVIDERS[access.provider].defaultModel : null,
      limits: await limitsFor(store, a.id),
      left: await leftToday(store, a.id),
    });
  } catch (e) {
    return errorResponse(e);
  }
}
