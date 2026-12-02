// The kept rules chats an account shares between its phones and the website (since 2026-12-02, app 1.126): checked
// before they are kept in the rules_chats table (lib/accounts.ts), at most KEPT_CHATS per account, and the answers the
// two routes give (/api/ruleschats for the website's pages, /api/app/ruleschats for a phone). Server only.
import type { AccountStore, RulesChatRow } from "./accounts";
import { cleanChatCards, KEPT_CHATS, type RulesChat, type RulesChatMessage, type RulesChatSummary } from "./ruleschats";
import { EditError } from "./wishlist";

/** The most one chat may take, as JSON: older messages are dropped until it fits. */
export const MAX_CHAT_CHARS = 100_000;

/** The most messages one chat keeps (the newest). */
export const MAX_CHAT_MESSAGES = 200;

/** The longest one message may be. */
const MAX_MESSAGE_CHARS = 8_000;

/** How many chats one request may save (a phone's or a browser's first move sends all it had). */
const MAX_SAVE = KEPT_CHATS;

/** [value] as a time in epoch millis, or null. */
function timeOf(value: unknown): number | null {
  return typeof value === "number" && Number.isFinite(value) && value > 0 ? Math.round(value) : null;
}

/** One message as a client sent it, or null when it can't be one. */
function cleanMessage(value: unknown): RulesChatMessage | null {
  const m = value !== null && typeof value === "object" ? (value as Record<string, unknown>) : null;
  if (!m || (m.role !== "user" && m.role !== "assistant") || typeof m.text !== "string") return null;
  const out: RulesChatMessage = { role: m.role, text: m.text.slice(0, MAX_MESSAGE_CHARS) };
  if (Array.isArray(m.cards)) out.cards = cleanChatCards(m.cards);
  if (typeof m.model === "string" && m.model.length <= 200) out.model = m.model;
  if (typeof m.seconds === "number" && Number.isFinite(m.seconds) && m.seconds >= 0) out.seconds = m.seconds;
  if (typeof m.left === "number" && Number.isInteger(m.left) && m.left >= 0) out.left = m.left;
  return out;
}

/** A chat as a client sent it, checked: an EditError when it can't be one; older messages dropped when it is too big. */
export function cleanSyncedChat(value: unknown): RulesChat {
  const c = value !== null && typeof value === "object" ? (value as Record<string, unknown>) : null;
  const id = c && typeof c.id === "string" ? c.id.trim() : "";
  if (!c || id === "" || id.length > 64) throw new EditError("A kept chat has no id.");
  const created = timeOf(c.created);
  const updated = timeOf(c.updated) ?? created;
  if (created === null || updated === null) throw new EditError("A kept chat has no date.");
  let messages = (Array.isArray(c.messages) ? c.messages : []).map(cleanMessage).filter((m): m is RulesChatMessage => m !== null).slice(-MAX_CHAT_MESSAGES);
  // Too big: the oldest messages go first, two at a time (a question and its answer), keeping at least the newest two.
  while (messages.length > 2 && JSON.stringify(messages).length > MAX_CHAT_CHARS) messages = messages.slice(2);
  return { id, created, updated: Math.max(updated, created), cards: cleanChatCards(c.cards), messages };
}

/** A kept row as the list shows it; null for a row whose cards can't be read. */
function summaryOf(row: RulesChatRow): RulesChatSummary | null {
  try {
    return { id: row.id, created: row.created, updated: row.updated, cards: cleanChatCards(JSON.parse(row.cards)) };
  } catch {
    return null;
  }
}

/** The account's kept chats without their messages, newest first. */
export async function chatList(store: AccountStore, accountId: number): Promise<RulesChatSummary[]> {
  return (await store.rulesChatList(accountId)).map(summaryOf).filter((s): s is RulesChatSummary => s !== null);
}

/** One kept chat with its messages; null when the account has none with that id. */
export async function chatById(store: AccountStore, accountId: number, id: string): Promise<RulesChat | null> {
  const row = await store.rulesChat(accountId, id);
  if (!row) return null;
  const summary = summaryOf(row);
  if (!summary) return null;
  let messages: RulesChatMessage[] = [];
  try {
    messages = (JSON.parse(row.messages) as unknown[]).map(cleanMessage).filter((m): m is RulesChatMessage => m !== null);
  } catch {
    messages = [];
  }
  return { ...summary, messages };
}

/**
 * What a POST asks: {chats: [...]} keeps those chats (a chat the account already has newer is left as it is), {delete:
 * id} forgets one. Answers the list as it is after.
 */
export async function changeChats(store: AccountStore, accountId: number, body: unknown, now = Date.now()): Promise<RulesChatSummary[]> {
  const b = body !== null && typeof body === "object" ? (body as Record<string, unknown>) : {};
  if (typeof b.delete === "string") {
    await store.deleteRulesChat(accountId, b.delete);
  } else if (Array.isArray(b.chats)) {
    if (b.chats.length > MAX_SAVE) throw new EditError(`At most ${MAX_SAVE} chats at a time.`);
    const chats = b.chats.map(cleanSyncedChat);
    // A clock ahead of the website's can't push a chat to the top for ever: nothing is dated later than now.
    for (const chat of chats) {
      const updated = Math.min(chat.updated, now);
      await store.saveRulesChat(
        accountId,
        { id: chat.id, created: Math.min(chat.created, updated), updated, cards: JSON.stringify(chat.cards), messages: JSON.stringify(chat.messages) },
        KEPT_CHATS,
      );
    }
  } else {
    throw new EditError("Nothing to change.");
  }
  return chatList(store, accountId);
}
