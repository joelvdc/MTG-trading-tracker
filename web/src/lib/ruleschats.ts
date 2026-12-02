// Kept rules chats (since 2026-12-02 one list per account, kept by the website and shared with the phone, app 1.126):
// the cards a chat is about, its messages, when it started and when something was last said. The format is the same on
// the phone and the website. Shared with the browser (the rules page and every card window), so nothing server-only here.
import { CONTROLLERS, MAX_CARDS, MAX_HISTORY, ZONES, isRulesController, isRulesZone, type RulesController, type RulesMessage, type RulesZone } from "./airulesshared";

/** One card a kept chat is about: its name, the printing it was added from, and where it is and whose it is. */
export interface RulesChatCard {
  name: string;
  /** The printing it was added from; null when the chat has only the name. */
  scryfallId: string | null;
  zone: RulesZone;
  controller: RulesController;
}

/** One message of a kept chat; an answer also keeps what its footer line says (model, seconds, uses left). */
export interface RulesChatMessage {
  role: "user" | "assistant";
  text: string;
  /** A question's cards as they were when it was asked (older chats have none). */
  cards?: RulesChatCard[];
  model?: string;
  seconds?: number;
  /** How many rules questions were left that day after the answer. */
  left?: number;
}

/** One kept chat, oldest message first. */
export interface RulesChat {
  id: string;
  /** When it was started, epoch millis. */
  created: number;
  /** When something was last said in it, epoch millis: the list is newest first by this. */
  updated: number;
  cards: RulesChatCard[];
  messages: RulesChatMessage[];
}

/** A kept chat as the list shows it: everything but its messages (they are read when it is opened). */
export type RulesChatSummary = Omit<RulesChat, "messages">;

/** How many chats an account keeps; the one last spoken in longest ago goes when another comes. */
export const KEPT_CHATS = 50;

/** Where the browser kept its chats before 2026-12-02 (read once, moved to the account, then removed). */
export const OLD_CHATS_KEY = "mtgtrader.rulesChats";

/** How much of a chat's first question the title shows. */
const TITLE_CHARS = 60;

/** [value] as a card of a chat, or null when it can't be one. */
export function cleanChatCard(value: unknown): RulesChatCard | null {
  const c = value !== null && typeof value === "object" ? (value as Record<string, unknown>) : null;
  if (!c || typeof c.name !== "string" || c.name.trim() === "" || c.name.length > 200) return null;
  const id = typeof c.scryfallId === "string" && c.scryfallId.trim() !== "" && c.scryfallId.length <= 64 ? c.scryfallId.trim() : null;
  return {
    name: c.name.trim(),
    scryfallId: id,
    zone: isRulesZone(c.zone) ? c.zone : ZONES[0],
    controller: isRulesController(c.controller) ? c.controller : CONTROLLERS[0],
  };
}

/** The cards [value] holds that can be cards, at most [MAX_CARDS]. */
export function cleanChatCards(value: unknown): RulesChatCard[] {
  return (Array.isArray(value) ? value : []).map(cleanChatCard).filter((c): c is RulesChatCard => c !== null).slice(0, MAX_CARDS);
}

/**
 * The chats the browser kept before they moved to the account (localStorage [OLD_CHATS_KEY]: {id, startedAt, cards,
 * messages: {role, content, cards?, model?, seconds?}}), in today's format; [] for nothing or bad JSON.
 */
export function readOldChats(raw: string | null): RulesChat[] {
  if (!raw) return [];
  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    return [];
  }
  if (!Array.isArray(parsed)) return [];
  const out: RulesChat[] = [];
  for (const item of parsed) {
    const o = item !== null && typeof item === "object" ? (item as Record<string, unknown>) : null;
    if (!o || typeof o.id !== "string" || typeof o.startedAt !== "number" || !Array.isArray(o.messages)) continue;
    const messages: RulesChatMessage[] = [];
    for (const m of o.messages as unknown[]) {
      const r = m !== null && typeof m === "object" ? (m as Record<string, unknown>) : null;
      if (!r || (r.role !== "user" && r.role !== "assistant") || typeof r.content !== "string") continue;
      const message: RulesChatMessage = { role: r.role, text: r.content };
      if (Array.isArray(r.cards)) message.cards = cleanChatCards(r.cards);
      if (typeof r.model === "string") message.model = r.model;
      if (typeof r.seconds === "number") message.seconds = r.seconds;
      messages.push(message);
    }
    out.push({ id: o.id, created: o.startedAt, updated: o.startedAt, cards: cleanChatCards(o.cards), messages });
  }
  return out;
}

/**
 * What a chat is called in the kept list: its cards' names joined with " + ", or the first question (on one line, its
 * first [TITLE_CHARS] characters) when it has no cards.
 */
export function chatTitle(chat: RulesChatSummary & { messages?: RulesChatMessage[] }): string {
  if (chat.cards.length > 0) return chat.cards.map((c) => c.name).join(" + ");
  const first = (chat.messages ?? []).find((m) => m.role === "user" && m.text.trim() !== "");
  const text = (first?.text ?? "").replace(/\s+/g, " ").trim();
  if (text === "") return "Rules question";
  return text.length > TITLE_CHARS ? `${text.slice(0, TITLE_CHARS)}…` : text;
}

/** Whether [chat] is one the kept list's filter shows: a card whose name holds [filter] (any case); every chat for "". */
export function chatMatches(chat: RulesChatSummary, filter: string): boolean {
  const f = filter.trim().toLowerCase();
  return f === "" || chat.cards.some((c) => c.name.toLowerCase().includes(f));
}

/** The newest [MAX_HISTORY] messages of [chat], as the next question sends them. */
export function historyFor(chat: Pick<RulesChat, "messages">): RulesMessage[] {
  return chat.messages.slice(-MAX_HISTORY).map((m) => ({ role: m.role, content: m.text }));
}
