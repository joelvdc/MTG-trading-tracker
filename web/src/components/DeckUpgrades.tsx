"use client";

import { num } from "@/lib/money";
import { useState } from "react";
import { nameKey } from "@/lib/decknotes";
import { adjustRole, type RoleCount } from "@/lib/deckroles";
import type { DeckRow, SyncDeck } from "@/lib/deckshared";
import type { CardRef } from "@/lib/syncfile";
import { AiModelPicker, useAiModels } from "./AiModelPicker";
import { api } from "./api";
import { DeckRolesLine } from "./DeckRolesLine";
import { offerUndo, snapshotOf } from "./DeckUndo";
import { Dialog } from "./Dialog";

/** One swap as POST /api/decks/[id]/aiupgrades answers it (lib/aiupgrades.ts). */
interface UpgradeSwap {
  cut: { name: string; scryfallId: string; roles: string[] };
  add: { name: string; card: CardRef; binder: string; free: number; roles: string[] };
  reason: string;
}

/** What POST /api/decks/[id]/aiupgrades answers: the swaps, the model and the numbers beside them. */
interface SwapsAnswer {
  swaps: UpgradeSwap[];
  model: string;
  left: number;
  seconds: number;
  outputTokens: number | null;
  reasoningTokens: number | null;
}

/** The key the website uses for the copies in no binder (lib/aiupgrades.ts' UNSORTED_BINDER). */
const UNSORTED = "unsorted";

/** The swap counts the dialog offers. */
const SWAPS = [5, 10, 15] as const;

/** One edit of a deck with the deck page's own action, and the deck as it was before it (for the undo). */
async function deckEdit(deckId: number, body: Record<string, unknown>): Promise<{ error: string | null; before: SyncDeck | null }> {
  const r = await api<{ before?: unknown; error?: string }>(`/api/decks/${deckId}`, body);
  return r.ok ? { error: null, before: snapshotOf(r.data.before) } : { error: r.data.error ?? "That did not work.", before: null };
}

/** The deck line of a card, by its front-face name; null when the deck has none (it changed meanwhile). */
function lineOf(rows: DeckRow[], name: string): DeckRow | null {
  const key = nameKey(name);
  return rows.find((r) => !r.maybeboard && !r.commander && nameKey(r.name) === key) ?? null;
}

/**
 * The swaps applied to a deck with its own edit actions: one copy of each cut card out, each added card in, as the
 * deck's auto category. Each card is one action, so the deck's change history keeps its lines, and the undo offered at
 * the end is the deck as it was before the first of them.
 */
async function applySwaps(deckId: number, rows: DeckRow[], swaps: UpgradeSwap[]): Promise<string | null> {
  let before: SyncDeck | null = null;
  for (const s of swaps) {
    const line = lineOf(rows, s.cut.name);
    if (!line) continue;
    // One copy out: a line with more than one keeps the rest.
    const r = line.quantity > 1 ? await deckEdit(deckId, { action: "set-quantity", uid: line.lineUid, quantity: line.quantity - 1 }) : await deckEdit(deckId, { action: "remove", uids: [line.lineUid] });
    if (r.error) return r.error;
    before ??= r.before;
  }
  for (const s of swaps) {
    const card = s.add.card;
    const finish = card.hasNonFoil ? "NONFOIL" : card.hasFoil ? "FOIL" : "ETCHED";
    const r = await deckEdit(deckId, { action: "add-card", card, finish, quantity: 1, category: null });
    if (r.error) return r.error;
    before ??= r.before;
  }
  if (before) offerUndo(deckId, before, "Upgrades applied");
  return null;
}

/**
 * "Upgrades from my cards": the AI's swaps for this deck, made from the cards the account owns. The owner picks which
 * binders to look in (and whether cards other decks use are free), how many swaps, and whether the deck's bracket stays
 * as it is; the answer shows each swap with its reason and the roles line the deck would have. For a deck this website
 * can edit the ticked swaps go into the deck; for one it can't, into a copy of it.
 */
export function UpgradesDialog({
  deckId,
  deckName,
  rows,
  roles,
  binders,
  editable,
  onClose,
  onApplied,
}: {
  deckId: number;
  deckName: string;
  rows: DeckRow[];
  /** The deck page's roles line, as the deck stands now. */
  roles: RoleCount[];
  /** The collection's binders, by name (the deck page's answer carries them). */
  binders: { uid: string; name: string }[];
  /** Whether this deck can be changed here (a local deck that isn't read only). */
  editable: boolean;
  onClose: () => void;
  /** What happened, for the page's notice (and its reload). */
  onApplied: (notice: string) => void;
}) {
  // Every binder and the unsorted copies are ticked at first: all of them.
  const [look, setLook] = useState<Set<string>>(() => new Set([...binders.map((b) => b.uid), UNSORTED]));
  const [skipOtherDecks, setSkipOtherDecks] = useState(true);
  const [swaps, setSwaps] = useState<number>(10);
  const [keepBracket, setKeepBracket] = useState(true);
  const [wishes, setWishes] = useState("");
  const [busy, setBusy] = useState(false);
  const [applying, setApplying] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<SwapsAnswer | null>(null);
  // The ticked swaps of the answer shown (by their place in it); all of them at first.
  const [ticked, setTicked] = useState<Set<number>>(new Set());
  // The model the swaps are asked of, starting on the one this feature last wrote with.
  const picker = useAiModels("upgrades");

  const all = result?.swaps ?? [];
  const chosen = all.filter((_, i) => ticked.has(i));
  const adjusted = roles.map((item) => {
    const delta = chosen.reduce((n, s) => n + (s.add.roles.includes(item.role) ? 1 : 0) - (s.cut.roles.includes(item.role) ? 1 : 0), 0);
    return adjustRole(item, delta);
  });

  /** Ticks or unticks one binder (or the unsorted copies). At least one stays ticked. */
  function toggleBinder(uid: string) {
    setLook((old) => {
      const next = new Set(old);
      if (next.has(uid)) next.delete(uid);
      else next.add(uid);
      return next.size > 0 ? next : old;
    });
  }

  /** Asks the AI for the swaps, from the options chosen. */
  async function ask() {
    setBusy(true);
    setError(null);
    const r = await api<SwapsAnswer>(`/api/decks/${deckId}/aiupgrades`, { ...picker.fields(), binders: [...look], skipOtherDecks, swaps, keepBracket, wishes });
    setBusy(false);
    if (!r.ok || !Array.isArray(r.data.swaps)) {
      setError(r.data.error ?? "That did not work.");
      return;
    }
    setResult(r.data);
    setTicked(new Set(r.data.swaps.map((_, i) => i)));
  }

  /** The ticked swaps into this deck, or into a copy of it when it can't be edited here. */
  async function apply() {
    if (chosen.length === 0) return;
    setApplying(true);
    setError(null);
    if (editable) {
      const failed = await applySwaps(deckId, rows, chosen);
      setApplying(false);
      if (failed) return setError(failed);
      onApplied(`${chosen.length} swap${chosen.length === 1 ? "" : "s"} applied.`);
      return;
    }
    // A deck this website can't edit gets a local copy with the swaps in it, which opens afterwards.
    const copied = await api<{ id?: number }>(`/api/decks/${deckId}`, { action: "copy", name: `${deckName} (upgrades)` });
    if (!copied.ok || typeof copied.data.id !== "number") {
      setApplying(false);
      return setError(copied.data.error ?? "That did not work.");
    }
    const copy = copied.data.id;
    const read = await api<{ rows?: DeckRow[] }>(`/api/decks/${copy}`);
    const failed = read.ok && read.data.rows ? await applySwaps(copy, read.data.rows, chosen) : (read.data.error ?? "That did not work.");
    setApplying(false);
    if (failed) return setError(failed);
    window.location.assign(`/decks/${copy}`);
  }

  const count = (n: number) => num(n);

  return (
    <Dialog title="Upgrades from my cards" onClose={onClose} wide>
      <div className="primer-ai-body">
        <div className="primer-ai-row primer-ai-sections" role="group" aria-label="Binders">
          <span className="muted small">Binders</span>
          {binders.map((b) => (
            <label key={b.uid} className="primer-choice small">
              <input type="checkbox" checked={look.has(b.uid)} onChange={() => toggleBinder(b.uid)} disabled={busy || applying} />
              <span>{b.name}</span>
            </label>
          ))}
          <label className="primer-choice small">
            <input type="checkbox" checked={look.has(UNSORTED)} onChange={() => toggleBinder(UNSORTED)} disabled={busy || applying} />
            <span>Unsorted</span>
          </label>
        </div>
        <label className="primer-choice small">
          <input type="checkbox" checked={skipOtherDecks} onChange={() => setSkipOtherDecks(!skipOtherDecks)} disabled={busy || applying} />
          <span>Skip cards used in other decks</span>
        </label>
        <div className="primer-ai-row" role="group" aria-label="Swaps">
          <span className="muted small">Swaps</span>
          {SWAPS.map((n) => (
            <label key={n} className="primer-choice small">
              <input type="radio" name="upgrade-swaps" checked={swaps === n} onChange={() => setSwaps(n)} disabled={busy || applying} />
              <span>{n}</span>
            </label>
          ))}
        </div>
        <label className="primer-choice small">
          <input type="checkbox" checked={keepBracket} onChange={() => setKeepBracket(!keepBracket)} disabled={busy || applying} />
          <span>Keep the bracket</span>
        </label>
        <label className="primer-ai-field small">
          <span className="muted">Wishes</span>
          <textarea value={wishes} onChange={(e) => setWishes(e.target.value)} maxLength={500} rows={2} disabled={busy || applying} />
        </label>
        <div className="primer-ai-row">
          <AiModelPicker state={picker} busy={busy || applying} />
          <button type="button" className="btn small-btn" disabled={busy || applying || picker.switching} onClick={ask}>
            {busy ? "Thinking…" : result ? "Ask again" : "Ask"}
          </button>
        </div>
        {error && <div className="bar error">{error}</div>}
        {result && (
          <>
            {all.map((s, i) => (
              <label key={`${s.cut.name}|${s.add.name}`} className="check small">
                <input type="checkbox" checked={ticked.has(i)} onChange={() => setTicked((old) => (old.has(i) ? new Set([...old].filter((x) => x !== i)) : new Set(old).add(i)))} disabled={applying} />
                <span>
                  <span className="warn-text">− {s.cut.name}</span> <span className="ok-text">+ {s.add.name}</span> <span className="muted">· {s.add.binder}</span>
                  <span className="muted small"> — {s.reason}</span>
                </span>
              </label>
            ))}
            <DeckRolesLine roles={adjusted} />
            <p className="muted small">
              {result.model} · {Math.round(result.seconds * 10) / 10} s · {count(result.left)} left today
            </p>
            <div className="primer-ai-row">
              <button type="button" className="btn primary" disabled={applying || busy || chosen.length === 0} onClick={apply}>
                {applying ? "Applying…" : editable ? "Apply ticked" : "Copy as new deck"}
              </button>
              <button type="button" className="btn small-btn" disabled={applying} onClick={onClose}>
                Close
              </button>
            </div>
          </>
        )}
      </div>
    </Dialog>
  );
}
