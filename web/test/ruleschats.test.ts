import { describe, expect, it } from "vitest";

// Kept rules chats in the shared format (since 2026-12-02): the browser's old chats read once for the move to the
// account, what the kept list calls a chat, its card filter, and the newest messages a follow-up sends.

import { MAX_HISTORY } from "@/lib/airulesshared";
import { chatMatches, chatTitle, cleanChatCard, historyFor, readOldChats, type RulesChat, type RulesChatMessage } from "@/lib/ruleschats";

const NOW = 1_794_000_000_000;

const card = (name: string) => ({ name, scryfallId: "11111111-1111-1111-1111-111111111111", zone: "battlefield" as const, controller: "me" as const });
const said = (role: RulesChatMessage["role"], text: string): RulesChatMessage => ({ role, text });
const chat = (id: string, extra: Partial<RulesChat> = {}): RulesChat => ({ id, created: NOW, updated: NOW, cards: [], messages: [], ...extra });

describe("readOldChats", () => {
  it("reads the browser's old chats in today's format", () => {
    const raw = JSON.stringify([
      {
        id: "1794000000000",
        startedAt: NOW,
        cards: [card("Sol Ring")],
        messages: [
          { role: "user", content: "Can I respond?", cards: [card("Sol Ring")] },
          { role: "assistant", content: "Yes.", model: "m", seconds: 2.5 },
        ],
      },
    ]);
    expect(readOldChats(raw)).toEqual([
      {
        id: "1794000000000",
        created: NOW,
        updated: NOW,
        cards: [card("Sol Ring")],
        messages: [
          { role: "user", text: "Can I respond?", cards: [card("Sol Ring")] },
          { role: "assistant", text: "Yes.", model: "m", seconds: 2.5 },
        ],
      },
    ]);
  });

  it("gives nothing for nothing, bad JSON or something that isn't a list", () => {
    expect(readOldChats(null)).toEqual([]);
    expect(readOldChats("{not json")).toEqual([]);
    expect(readOldChats(JSON.stringify({ id: "a" }))).toEqual([]);
    expect(readOldChats(JSON.stringify([{ id: "a" }, 3]))).toEqual([]);
  });
});

describe("cleanChatCard", () => {
  it("keeps a card and fills in where and whose when they are unknown", () => {
    expect(cleanChatCard({ name: " Sol Ring ", scryfallId: "", zone: "moon", controller: "x" })).toEqual({
      name: "Sol Ring",
      scryfallId: null,
      zone: "none",
      controller: "none",
    });
    expect(cleanChatCard({ name: "" })).toBeNull();
    expect(cleanChatCard("Sol Ring")).toBeNull();
  });
});

describe("chatTitle", () => {
  it("names the cards", () => {
    expect(chatTitle(chat("a", { cards: [card("Sol Ring"), card("Shatter")] }))).toBe("Sol Ring + Shatter");
  });

  it("uses the first question without cards, shortened", () => {
    const long = "x".repeat(80);
    expect(chatTitle(chat("a", { messages: [said("user", long)] }))).toBe(`${"x".repeat(60)}…`);
    expect(chatTitle(chat("a"))).toBe("Rules question");
  });
});

describe("chatMatches", () => {
  const c = chat("a", { cards: [card("Sol Ring"), card("Shatter")] });

  it("shows every chat for an empty filter", () => {
    expect(chatMatches(c, "  ")).toBe(true);
    expect(chatMatches(chat("b"), "")).toBe(true);
  });

  it("matches part of a card's name in any case", () => {
    expect(chatMatches(c, "sol")).toBe(true);
    expect(chatMatches(c, "SHATT")).toBe(true);
    expect(chatMatches(c, "ring of")).toBe(false);
    expect(chatMatches(chat("b"), "sol")).toBe(false);
  });
});

describe("historyFor", () => {
  it(`sends only the newest ${MAX_HISTORY} messages`, () => {
    const messages = Array.from({ length: MAX_HISTORY + 3 }, (_, i) => said(i % 2 === 0 ? "user" : "assistant", `m${i}`));
    const sent = historyFor({ messages });
    expect(sent).toHaveLength(MAX_HISTORY);
    expect(sent[0]).toEqual({ role: "assistant", content: "m3" });
    expect(sent.at(-1)).toEqual({ role: "user", content: `m${MAX_HISTORY + 2}` });
  });
});
