// The rules chats the browser keeps (localStorage "mtgtrader.rulesChats"): the cards a chat is about and its messages, so
// a chat can be picked up again later. Shared with the rules page and every card window, so nothing server-only here.
import { MAX_HISTORY, type RulesController, type RulesMessage, type RulesZone } from "./airulesshared";

/** One card a kept chat is about: its name, the printing the website was looking at, and where it is. */
export interface RulesChatCard {
  name: string;
  /** The printing it was added from; null when the chat has only the name. */
  scryfallId: string | null;
  zone: RulesZone;
  controller: RulesController;
}

/** One message of a kept chat; an answer also keeps the model that wrote it and the seconds it took. */
export interface RulesChatMessage {
  role: "user" | "assistant";
  content: string;
  /** A question's cards as they were when it was asked (older kept chats have none). */
  cards?: RulesChatCard[];
  model?: string;
  seconds?: number;
}

/** One kept chat: what was asked, what the cards were, and from when. */
export interface RulesChat {
  id: string;
  startedAt: number;
  cards: RulesChatCard[];
  messages: RulesChatMessage[];
}

/** Where the kept chats live in this browser. */
export const CHATS_KEY = "mtgtrader.rulesChats";

/** How many chats are kept; the oldest one is dropped. */
export const KEPT_CHATS = 20;

/** How much of a chat's first question the title shows. */
const TITLE_CHARS = 60;

/**
 * [list] with [chat] first: a chat of the same id is replaced where it was, and only the newest [KEPT_CHATS] are kept.
 */
export function keepChat(list: RulesChat[], chat: RulesChat): RulesChat[] {
  return [chat, ...list.filter((c) => c.id !== chat.id)].slice(0, KEPT_CHATS);
}

/** Whether [value] has the shape a kept chat needs (a title, a date, cards and messages). */
function isChat(value: unknown): value is RulesChat {
  const c = value as Partial<RulesChat> | null;
  return !!c && typeof c === "object" && typeof c.id === "string" && typeof c.startedAt === "number" && Array.isArray(c.cards) && Array.isArray(c.messages);
}

/** The chats [raw] holds; [] for nothing, for bad JSON, and for anything that isn't a list of chats. */
export function readChats(raw: string | null): RulesChat[] {
  if (!raw) return [];
  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    return [];
  }
  if (!Array.isArray(parsed)) return [];
  return parsed.filter(isChat).slice(0, KEPT_CHATS);
}

/**
 * What a chat is called in the kept list: its cards' names joined with " + ", or the first question (on one line, its
 * first [TITLE_CHARS] characters) when it has no cards.
 */
export function chatTitle(chat: RulesChat): string {
  if (chat.cards.length > 0) return chat.cards.map((c) => c.name).join(" + ");
  const first = chat.messages.find((m) => m.role === "user" && m.content.trim() !== "");
  const text = (first?.content ?? "").replace(/\s+/g, " ").trim();
  if (text === "") return "Rules question";
  return text.length > TITLE_CHARS ? `${text.slice(0, TITLE_CHARS)}…` : text;
}

/** The newest [MAX_HISTORY] messages of [chat], as the next question sends them. */
export function historyFor(chat: RulesChat): RulesMessage[] {
  return chat.messages.slice(-MAX_HISTORY).map((m) => ({ role: m.role, content: m.content }));
}
