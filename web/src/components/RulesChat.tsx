"use client";

import { num } from "@/lib/money";
import { useEffect, useRef, useState } from "react";
import {
  CONTROLLERS,
  CONTROLLER_LABELS,
  DEFAULT_QUESTION,
  MAX_CARDS,
  MAX_SITUATION,
  ZONES,
  ZONE_LABELS,
  type RulesController,
  type RulesZone,
} from "@/lib/airulesshared";
import { chatMatches, chatTitle, historyFor, KEPT_CHATS, OLD_CHATS_KEY, readOldChats, type RulesChat, type RulesChatCard, type RulesChatMessage, type RulesChatSummary } from "@/lib/ruleschats";
import type { FoundCard } from "@/lib/scryfall";
import { AiModelPicker, useAiModels } from "./AiModelPicker";
import { api, apiStream, formatDate } from "./api";
import { PrimerText } from "./DeckNotes";
import { Dialog } from "./Dialog";

/** The card a card window starts its chat with. */
export interface RulesChatStart {
  name: string;
  scryfallId: string;
}

/** What one answer gives back besides its words. */
interface RulesAnswer {
  text: string;
  model: string;
  left: number;
  seconds: number;
}

/** What the status line says for each step of a streamed answer (lib/airulesstream.ts). */
const STAGE_LABELS: Record<string, string> = {
  cards: "Looking up the cards…",
  rules: "Reading the rules…",
  thinking: "Thinking…",
  writing: "Writing…",
};

/** The question on its way: what was asked, the step the answer is at, when it was sent, and the answer so far. */
interface Pending {
  question: string;
  cards: RulesChatCard[];
  stage: string;
  started: number;
  text: string;
}

/** A new chat's id: random, so a chat started on the phone and one started here never share one. */
function newChatId(): string {
  return typeof crypto !== "undefined" && "randomUUID" in crypto ? crypto.randomUUID() : `${Date.now()}-${Math.random().toString(36).slice(2)}`;
}

/** A card row as a chat starts it: the phone's own default, "not specified" for both. */
function rowOf(start: RulesChatStart): RulesChatCard {
  return { name: start.name, scryfallId: start.scryfallId, zone: "none", controller: "none" };
}

/** An answer's seconds as its line shows them ("2.4"), or "" when the website didn't say. */
function secondsText(seconds: number | undefined): string {
  if (seconds === undefined || seconds <= 0) return "";
  return num(seconds, 1).replace(/,0$/, "");
}

/** The cards a question was about, as one muted line: "Sol Ring · Battlefield · Mine". */
function cardsLine(cards: RulesChatCard[]): string {
  return cards
    .map((c) => [c.name, c.zone === "none" ? "" : ZONE_LABELS[c.zone], c.controller === "none" ? "" : CONTROLLER_LABELS[c.controller]].filter((s) => s !== "").join(" · "))
    .join(" · ");
}

/**
 * A rules chat: the cards at the table with where they are and whose they are, the situation, and the website's AI's
 * answers. Every send passes the cards as they are now and what was said before, so a follow-up needs no repeating.
 * Each answer is kept with the account (shared with the phone), so the chat can be found again at the table. Inline shows the chat as a section
 * of a page instead of a window.
 */
export function RulesChatDialog({ start, onClose, inline = false }: { start?: RulesChatStart; onClose?: () => void; inline?: boolean }) {
  if (inline) {
    return (
      <section className="card">
        <RulesChatBody start={start} />
      </section>
    );
  }
  return (
    <Dialog title="Rules question" wide onClose={onClose ?? (() => undefined)}>
      <RulesChatBody start={start} />
      <div className="dialog-actions">
        <span className="spacer" />
        <button className="btn" onClick={onClose}>
          Close
        </button>
      </div>
    </Dialog>
  );
}

/** The chat itself: the kept chats' list, the cards, the question, and what was asked and answered. */
function RulesChatBody({ start }: { start?: RulesChatStart }) {
  const [cards, setCards] = useState<RulesChatCard[]>(() => (start ? [rowOf(start)] : []));
  const [situation, setSituation] = useState("");
  const [messages, setMessages] = useState<RulesChatMessage[]>([]);
  // The chat being added to: its id and when it started, so each save replaces the same kept chat.
  const [chat, setChat] = useState<{ id: string; created: number } | null>(null);
  // The account's kept chats (shared with the phone), without their messages; null until the list is first opened.
  const [kept, setKept] = useState<RulesChatSummary[] | null>(null);
  const [filter, setFilter] = useState("");
  const [listing, setListing] = useState(false);
  const [asking, setAsking] = useState(false);
  const [pending, setPending] = useState<Pending | null>(null);
  // Ticks once a second while a question is on its way, so the status line's seconds count up.
  const [, setTick] = useState(0);
  const picker = useAiModels("rules");
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const [found, setFound] = useState<FoundCard[]>([]);
  // The end of the chat: what a new answer scrolls into sight, just above the question box.
  const newest = useRef<HTMLDivElement>(null);

  // The kept chats are read when the list opens. The chats this browser kept before they moved to the account
  // (2026-12-02) are sent there first, once.
  useEffect(() => {
    if (!listing) return;
    let live = true;
    void (async () => {
      const old = readOldChats(localStorage.getItem(OLD_CHATS_KEY));
      if (old.length > 0) {
        const moved = await api<{ chats?: RulesChatSummary[] }>("/api/ruleschats", { chats: old.slice(0, KEPT_CHATS) });
        if (moved.ok) localStorage.removeItem(OLD_CHATS_KEY);
      }
      const r = await api<{ chats?: RulesChatSummary[] }>("/api/ruleschats");
      if (!live) return;
      if (r.ok) setKept(r.data.chats ?? []);
      else setError(r.data.error ?? "Could not read the kept chats.");
    })();
    return () => {
      live = false;
    };
  }, [listing]);

  // Each new message scrolls into sight, just above the question box, and so does the question on its way.
  useEffect(() => {
    if (messages.length === 0 && pending === null) return;
    newest.current?.scrollIntoView({ block: "nearest" });
  }, [messages.length, pending === null]);

  useEffect(() => {
    if (!asking) return;
    const t = setInterval(() => setTick((n) => n + 1), 1000);
    return () => clearInterval(t);
  }, [asking]);

  // Card names while typing, a moment after the last letter (as the card search does).
  useEffect(() => {
    const q = query.trim();
    if (q.length < 2) {
      setFound([]);
      return;
    }
    let live = true;
    const t = setTimeout(async () => {
      const r = await api<{ results?: FoundCard[] }>(`/api/cards/search?q=${encodeURIComponent(q)}`);
      if (!live) return;
      if (r.ok) {
        setError(null);
        setFound((r.data.results ?? []).slice(0, 8));
      } else setError(r.data.error ?? "Search failed.");
    }, 300);
    return () => {
      live = false;
      clearTimeout(t);
    };
  }, [query]);

  /** Keeps [spoken] with the account, so the phone and every browser find it too. */
  async function save(spoken: RulesChat) {
    const r = await api<{ chats?: RulesChatSummary[] }>("/api/ruleschats", { chats: [spoken] });
    if (r.ok) setKept(r.data.chats ?? null);
    else setError(r.data.error ?? "Could not keep the chat.");
  }

  /** Shows the kept chat [old] in place of what is here, read with its messages. */
  async function show(old: RulesChatSummary) {
    setError(null);
    const r = await api<{ chat?: RulesChat }>(`/api/ruleschats?id=${encodeURIComponent(old.id)}`);
    if (!r.ok || !r.data.chat) {
      setError(r.data.error ?? "Could not read the chat.");
      return;
    }
    const got = r.data.chat;
    setCards(got.cards.map((c) => ({ ...c })));
    setMessages(got.messages);
    setChat({ id: got.id, created: got.created });
    setSituation("");
    setListing(false);
  }

  /** Forgets the kept chat [old], on the phone too. */
  async function remove(old: RulesChatSummary) {
    setError(null);
    const r = await api<{ chats?: RulesChatSummary[] }>("/api/ruleschats", { delete: old.id });
    if (r.ok) setKept(r.data.chats ?? []);
    else setError(r.data.error ?? "Could not delete the chat.");
    if (r.ok && chat?.id === old.id) setChat(null);
  }

  /** Starts again: empty, or with the card the window was opened for. */
  function restart() {
    setCards(start ? [rowOf(start)] : []);
    setMessages([]);
    setChat(null);
    setSituation("");
    setError(null);
    setQuery("");
    setFound([]);
    setListing(false);
  }

  /** Sends the question: the cards as they are now, the situation, and what was said before as its history. */
  async function ask() {
    if (asking || cards.length === 0) return;
    const question = situation.trim();
    const id = chat?.id ?? newChatId();
    const created = chat?.created ?? Date.now();
    setAsking(true);
    setError(null);
    setPending({ question: question === "" ? DEFAULT_QUESTION : question, cards, stage: "cards", started: Date.now(), text: "" });
    // The answer streams: each step for the status line, then the answer's pieces as they are written.
    const r = await apiStream<RulesAnswer>("/api/airules", { cards, situation: question, history: historyFor({ messages }), stream: true, ...picker.fields() }, (line) => {
      if (typeof line.stage === "string") {
        const stage = line.stage;
        setPending((p) => (p ? { ...p, stage } : p));
      } else if (typeof line.text === "string") {
        const piece = line.text;
        setPending((p) => (p ? { ...p, stage: "writing", text: p.text + piece } : p));
      }
    });
    setAsking(false);
    setPending(null);
    if (!r.ok || typeof r.data.text !== "string") {
      setError(r.data.error ?? "Could not ask the rules question.");
      return;
    }
    const said: RulesChatMessage[] = [
      ...messages,
      // The question keeps the cards as they were, so the chat still shows them when a later question changes them.
      { role: "user", text: question === "" ? DEFAULT_QUESTION : question, cards },
      { role: "assistant", text: r.data.text, model: r.data.model, seconds: r.data.seconds, left: r.data.left },
    ];
    setChat({ id, created });
    setMessages(said);
    setSituation("");
    void save({ id, created, updated: Date.now(), cards, messages: said });
  }

  const setCard = (i: number, patch: Partial<RulesChatCard>) => setCards((old) => old.map((c, j) => (j === i ? { ...c, ...patch } : c)));
  const removeCard = (i: number) => setCards((old) => old.filter((_, j) => j !== i));
  const addCard = (card: FoundCard) => {
    setQuery("");
    setFound([]);
    setCards((old) => (old.length >= MAX_CARDS || old.some((c) => c.name === card.card.name) ? old : [...old, { name: card.card.name, scryfallId: card.card.scryfallId, zone: "none", controller: "none" }]));
  };
  const shown = (kept ?? []).filter((c) => chatMatches(c, filter));

  return (
    <div className="stack">
      <div className="controls">
        <button type="button" className="btn small-btn" aria-expanded={listing} onClick={() => setListing((open) => !open)}>
          Kept chats {listing ? "▴" : "▾"}
        </button>
        {messages.length > 0 && (
          <button type="button" className="btn small-btn" disabled={asking} onClick={restart}>
            New chat
          </button>
        )}
      </div>

      {listing ? (
        <div className="stack tight">
          <div className="controls">
            <input type="search" aria-label="Filter by card" placeholder="Filter by card" value={filter} onChange={(e) => setFilter(e.target.value)} />
          </div>
          {error && <div className="bar error">{error}</div>}
          {kept === null ? (
            <div className="muted small">Loading…</div>
          ) : shown.length === 0 ? (
            <div className="muted small">{kept.length === 0 ? "No kept chats." : "No chats with that card."}</div>
          ) : (
            <ul className="names">
              {shown.map((c) => (
                <li key={c.id} className="rules-kept-row">
                  <button type="button" className="name-btn" onClick={() => void show(c)}>
                    <span>{chatTitle(c)}</span>
                    <span className="muted small">{formatDate(c.updated)}</span>
                  </button>
                  <button type="button" className="btn small-btn" aria-label={`Delete ${chatTitle(c)}`} onClick={() => void remove(c)}>
                    ×
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      ) : (
        <>
          {(messages.length > 0 || pending !== null) && (
            <div className="rules-messages">
              {messages.map((m, i) => {
                if (m.role === "user")
                  return (
                    <div key={i}>
                      <div className="rules-question">{m.text}</div>
                      {m.cards && m.cards.length > 0 && <div className="muted small">{cardsLine(m.cards)}</div>}
                    </div>
                  );
                const seconds = secondsText(m.seconds);
                const note = [m.model ?? "", seconds === "" ? "" : `${seconds} s`, m.left === undefined ? "" : `${m.left} left today`]
                  .filter((s) => s !== "")
                  .join(" · ");
                return (
                  <div key={i}>
                    <PrimerText text={m.text} />
                    {note !== "" && <div className="muted small">{note}</div>}
                  </div>
                );
              })}
              {pending !== null && (
                <div>
                  <div className="rules-question">{pending.question}</div>
                  {pending.cards.length > 0 && <div className="muted small">{cardsLine(pending.cards)}</div>}
                  {pending.text !== "" && <PrimerText text={pending.text} />}
                  <div className="muted small rules-status" role="status">
                    {STAGE_LABELS[pending.stage] ?? "Thinking…"} {Math.max(0, Math.floor((Date.now() - pending.started) / 1000))} s
                  </div>
                </div>
              )}
              <div ref={newest} />
            </div>
          )}
          <div className="stack tight">
            {cards.map((c, i) => (
              <div key={`${i}:${c.name}`} className="rules-card-row">
                <strong className="small">{c.name}</strong>
                <label className="small">
                  Where
                  <select value={c.zone} onChange={(e) => setCard(i, { zone: e.target.value as RulesZone })}>
                    {ZONES.map((z) => (
                      <option key={z} value={z}>
                        {ZONE_LABELS[z]}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="small">
                  Whose
                  <select value={c.controller} onChange={(e) => setCard(i, { controller: e.target.value as RulesController })}>
                    {CONTROLLERS.map((k) => (
                      <option key={k} value={k}>
                        {CONTROLLER_LABELS[k]}
                      </option>
                    ))}
                  </select>
                </label>
                <button type="button" className="btn small-btn" aria-label={`Remove ${c.name}`} onClick={() => removeCard(i)}>
                  ×
                </button>
              </div>
            ))}
            {cards.length < MAX_CARDS && (
              <div className="stack tight">
                <input type="search" aria-label="Add a card" placeholder="Add card" value={query} onChange={(e) => setQuery(e.target.value)} />
                {found.length > 0 && (
                  <ul className="names">
                    {found.map((f) => (
                      <li key={f.card.scryfallId}>
                        <button type="button" className="name-btn" onClick={() => addCard(f)}>
                          <span>{f.card.name}</span>
                          <span className="muted small">{f.typeLine}</span>
                        </button>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            )}
          </div>

          <label className="field">
            <span>Situation</span>
            <textarea rows={3} maxLength={MAX_SITUATION} placeholder="What happens when…" value={situation} onChange={(e) => setSituation(e.target.value)} />
          </label>
          <div className="controls">
            <AiModelPicker state={picker} busy={asking} />
            <button type="button" className="btn primary" disabled={asking || picker.switching || cards.length === 0} onClick={() => void ask()}>
              {asking ? "Asking…" : "Ask"}
            </button>
          </div>
          {error && <div className="bar error">{error}</div>}
        </>
      )}
    </div>
  );
}
