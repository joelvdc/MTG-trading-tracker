// The account's kept rules chats for the website's own pages (since 2026-12-02, shared with the phone's
// /api/app/ruleschats): GET the list (no messages) or ?id= one chat; POST {chats} to keep chats, {delete: id} to forget
// one (lib/ruleschatsync.ts).
import { needStore } from "@/lib/accountweb";
import { currentAccount, errorResponse, fromOurPages, json } from "@/lib/auth";
import { changeChats, chatById, chatList } from "@/lib/ruleschatsync";
import { isUser } from "@/lib/session";

export const dynamic = "force-dynamic";

export async function GET(req: Request) {
  const a = await currentAccount();
  if (!a || !isUser(a)) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const store = needStore();
    const id = new URL(req.url).searchParams.get("id");
    if (id === null) return json({ chats: await chatList(store, a.accountId) });
    const chat = await chatById(store, a.accountId, id);
    return chat ? json({ chat }) : json({ error: "That chat isn't kept any more." }, 404);
  } catch (e) {
    return errorResponse(e);
  }
}

export async function POST(req: Request) {
  if (!fromOurPages(req)) return json({ error: "Not allowed." }, 403);
  const a = await currentAccount();
  if (!a || !isUser(a)) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const body = await req.json().catch(() => ({}));
    return json({ chats: await changeChats(needStore(), a.accountId, body) });
  } catch (e) {
    return errorResponse(e);
  }
}
