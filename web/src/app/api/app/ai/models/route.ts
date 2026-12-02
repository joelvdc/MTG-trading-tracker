// The AI models a phone offers in its "Write with AI" dialog: the account's service (one of the website's keys for the
// owner's account, its own key for any other), its list with the default model first.
import { loggedOut, needStore, phoneAccount } from "@/lib/accountweb";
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
    const wanted = new URL(req.url).searchParams.get("provider");
    const access = await accessFor({ accountId: a.id, admin: a.admin }, needStore(), Date.now(), wanted);
    if (!access) throw new EditError(a.admin ? "The AI isn't set up on this website." : "Add your own AI key under Settings → AI key first.");
    return json({ models: await listModels(access) });
  } catch (e) {
    return errorResponse(e);
  }
}
