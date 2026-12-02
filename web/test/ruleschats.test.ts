import { describe, expect, it } from "vitest";

// The rules chats the browser keeps: newest first, at most KEPT_CHATS, read back from whatever localStorage holds, and
// what the kept list calls them. The chat's own send (the newest messages as history) is here too.

import { chatTitle, historyFor, KEPT_CHATS, keepChat, readChats, type RulesChat, type RulesChatMessage } from "@/lib/ruleschats";

const NOW = 1_794_000_000_000;

const card = (name: string) => ({ name, scryfallId: "11111111-1111-1111-1111-111111111111", zone: "battlefield" as const, controller: "me" as const });
const said = (role: RulesChatMessage["role"], content: string): RulesChatMessage => ({ role, content });
const chat = (id: string, extra: Partial<RulesChat> = {}): RulesChat => ({ id, startedAt: NOW, cards: [], messages: [], ...extra });

describe("keepChat", () => {
  it("puts the chat first", () => {
    const kept = [chat("a"), chat("b")];
    expect(keepChat(kept, chat("c")).map((c) => c.id)).toEqual(["c", "a", "b"]);
  });

  it("replaces the chat with the same id where it was", () => {
    const kept = [chat("a"), chat("b"), chat("c")];
    const spoken = chat("b", { messages: [said("user", "How do these interact?")] });
    const next = keepChat(kept, spoken);
    expect(next.map((c) => c.id)).toEqual(["b", "a", "c"]);
    expect(next[0]).toBe(spoken);
  });

  it(`keeps at most ${KEPT_CHATS} chats, dropping the oldest`, () => {
    const kept = Array.from({ length: KEPT_CHATS }, (_, i) => chat(`chat-${i}`));
    const next = keepChat(kept, chat("newest"));
    expect(next).toHaveLength(KEPT_CHATS);
    expect(next[0].id).toBe("newest");
    // The one that was last goes.
    expect(next.map((c) => c.id)).not.toContain(`chat-${KEPT_CHATS - 1}`);
  });
});

describe("readChats", () => {
  it("reads back what was written", () => {
    const written = [chat("a", { cards: [card("Sol Ring")], messages: [said("user", "Mana?")] })];
    expect(readChats(JSON.stringify(written))).toEqual(written);
  });

  it("answers nothing for nothing, for bad JSON, and for anything that isn't a list of chats", () => {
    expect(readChats(null)).toEqual([]);
    expect(readChats("")).toEqual([]);
    expect(readChats("{not json")).toEqual([]);
    expect(readChats('"a string"')).toEqual([]);
    expect(readChats("{}")).toEqual([]);
    // The chats that are one are kept, the others left out.
    const mixed = JSON.stringify([chat("a"), { id: "no-date" }, { startedAt: NOW }, null, 7, chat("b")]);
    expect(readChats(mixed).map((c) => c.id)).toEqual(["a", "b"]);
  });
});

describe("chatTitle", () => {
  it("joins the cards' names", () => {
    expect(chatTitle(chat("a", { cards: [card("Sol Ring"), card("Arcane Signet")] }))).toBe("Sol Ring + Arcane Signet");
  });

  it("uses the first question when there are no cards", () => {
    expect(chatTitle(chat("a", { messages: [said("user", "Can I respond\nto a land?"), said("assistant", "No.")] }))).toBe("Can I respond to a land?");
  });

  it("shows the first 60 characters of a long question", () => {
    const long = "x".repeat(80);
    expect(chatTitle(chat("a", { messages: [said("user", long)] }))).toBe(`${"x".repeat(60)}…`);
  });

  it("has a name even for an empty chat", () => {
    expect(chatTitle(chat("a"))).toBe("Rules question");
  });
});

describe("historyFor", () => {
  it("sends the newest 12 messages only", () => {
    const messages = Array.from({ length: 15 }, (_, i) => said(i % 2 === 0 ? "user" : "assistant", `message ${i}`));
    const history = historyFor(chat("a", { messages }));
    expect(history).toHaveLength(12);
    expect(history[0]).toEqual({ role: "assistant", content: "message 3" });
    expect(history[11]).toEqual({ role: "user", content: "message 14" });
    // Only what the website reads: role and words, never the answer's model or seconds.
    expect(Object.keys(history[0])).toEqual(["role", "content"]);
  });
});
