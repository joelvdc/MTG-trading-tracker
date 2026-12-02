// A phone's kept rules chats (app 1.126; shared with the website's /api/ruleschats): GET the list (no messages) or ?id=
// one chat; POST {chats} to keep chats, {delete: id} to forget one (lib/ruleschatsync.ts).
import { loggedOut, needStore, phoneAccount } from "@/lib/accountweb";
import { errorResponse, json } from "@/lib/auth";
import { changeChats, chatById, chatList } from "@/lib/ruleschatsync";

export const dynamic = "force-dynamic";

export async function GET(req: Request) {
  const p = await phoneAccount(req);
  if (!p) return loggedOut();
  try {
    const store = needStore();
    const id = new URL(req.url).searchParams.get("id");
    if (id === null) return json({ chats: await chatList(store, p.account.id) });
    const chat = await chatById(store, p.account.id, id);
    return chat ? json({ chat }) : json({ error: "That chat isn't kept any more." }, 404);
  } catch (e) {
    return errorResponse(e);
  }
}

export async function POST(req: Request) {
  const p = await phoneAccount(req);
  if (!p) return loggedOut();
  try {
    const body = await req.json().catch(() => ({}));
    return json({ chats: await changeChats(needStore(), p.account.id, body) });
  } catch (e) {
    return errorResponse(e);
  }
}
