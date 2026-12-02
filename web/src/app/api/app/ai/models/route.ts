// The AI models a phone offers in its "Write with AI" dialog: the account's service (one of the website's keys for the
// owner's account, its own key for any other), its list with the default model first. With no ?provider= the dialog starts
// on the account's saved primer service, and on the model it saved there when that service still offers it.
import { loggedOut, needStore, phoneAccount } from "@/lib/accountweb";
import { savedChoice } from "@/lib/aimodels";
import { accessFor, listModels } from "@/lib/aiprimer";
import { errorResponse, json } from "@/lib/auth";
import { EditError } from "@/lib/wishlist";

export const dynamic = "force-dynamic";

/** {models: string[]} for the account's service, or the one ?provider= names (the owner's account only). */
export async function GET(req: Request) {
  const p = await phoneAccount(req);
  if (!p) return loggedOut();
  try {
    const a = p.account;
    const store = needStore();
    const wanted = new URL(req.url).searchParams.get("provider")?.trim() || null;
    const saved = await savedChoice(store, a.id, "primer");
    // The saved service is the one the dialog starts on; for another account its own key decides, whatever this says.
    const access = await accessFor({ accountId: a.id, admin: a.admin }, store, Date.now(), wanted ?? saved?.provider ?? null);
    if (!access) throw new EditError(a.admin ? "The AI isn't set up on this website." : "Add your own AI key under Settings → AI key first.");
    const models = await listModels(access);
    // The primer's saved model comes first when this is its service's list, so the app starts the dialog on it.
    const savedModel = saved !== null && saved.provider === access.provider && models.includes(saved.model) ? saved.model : null;
    return json({ models: savedModel === null ? models : [savedModel, ...models.filter((m) => m !== savedModel)] });
  } catch (e) {
    return errorResponse(e);
  }
}
