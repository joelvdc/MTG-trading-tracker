"use client";

import { useEffect, useState } from "react";
import type { BrowseCard, BrowseDeck } from "@/lib/browse";
import type { CardUse } from "@/lib/decks";
import type { FoundCard } from "@/lib/scryfall";
import type { CardRef } from "@/lib/syncfile";
import { api } from "./api";
import { cardmarketUrlFor, cardtraderUrlFor, edhrecUrlFor } from "./cardLinks";
import { CardRulesTabs } from "./CardRules";
import { deckAction } from "./DeckEditDialogs";
import { Dialog } from "./Dialog";
import { FlipPicture } from "./FlipPicture";

const DECK_KEY = "mtgtrader.browseDeck";

type Printing = FoundCard & { eur: number | null; eurFoil: number | null };

/**
 * A card's window on Browse cards: picture, what you own and which decks use it, price and shop links, the card
 * text and rulings (the same tabs as the recommendations' window), and buttons that put it in a deck, a deck's
 * maybeboard or the wishlist.
 */
export function BrowseCardDialog({
  c,
  decks,
  readOnly,
  money,
  onWished,
  onClose,
}: {
  c: BrowseCard;
  decks: BrowseDeck[];
  readOnly: boolean;
  money: (eur: number | null) => string;
  /** The card went on the wishlist (the page marks it). */
  onWished: (name: string) => void;
  onClose: () => void;
}) {
  // The printing shown and added: the search's own pick until another is chosen under Versions.
  const [card, setCard] = useState<CardRef>(c.card);
  const [prints, setPrints] = useState<Printing[] | null>(null);
  const [use, setUse] = useState<CardUse | null>(null);
  const [deckId, setDeckId] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [wished, setWished] = useState(c.wished);

  useEffect(() => {
    let live = true;
    api<CardUse>(`/api/decks/carduse?name=${encodeURIComponent(card.name)}`).then((r) => {
      if (live && r.ok) setUse(r.data);
    });
    return () => {
      live = false;
    };
  }, [card.name, done]);

  useEffect(() => {
    let live = true;
    api<{ results?: Printing[] }>(`/api/cards/prints?name=${encodeURIComponent(c.card.name)}`).then((r) => {
      if (live) setPrints(r.ok ? (r.data.results ?? []) : []);
    });
    return () => {
      live = false;
    };
  }, [c.card.name]);

  // The deck picked last time, while it's still there.
  useEffect(() => {
    const kept = Number(window.localStorage.getItem(DECK_KEY));
    setDeckId(decks.some((d) => d.id === kept) ? kept : (decks.find((d) => d.local) ?? decks[0])?.id ?? null);
  }, [decks]);

  const deck = decks.find((d) => d.id === deckId) ?? null;
  const finish = card.hasNonFoil ? "NONFOIL" : card.hasFoil ? "FOIL" : "ETCHED";

  async function run(what: "deck" | "maybe" | "wish") {
    setBusy(true);
    setError(null);
    setDone(null);
    let failed: string | null;
    if (what === "wish") {
      const r = await api<{ error?: string }>("/api/wishlist", { edit: { type: "add", card, foil: !card.hasNonFoil && card.hasFoil, quantity: 1, anyPrinting: true } });
      failed = r.ok ? null : (r.data.error ?? "That did not work.");
      if (!failed) {
        setWished(true);
        onWished(card.name);
      }
    } else if (!deck) failed = "No deck picked.";
    else {
      window.localStorage.setItem(DECK_KEY, String(deck.id));
      failed = (await deckAction(deck.id, what === "deck" ? { action: "add-card", card, finish, quantity: 1, category: null } : { action: "add-maybe", card, finish })).error;
    }
    setBusy(false);
    if (failed) return setError(failed);
    setDone(what === "wish" ? "Added to the wishlist." : what === "deck" ? `Added to ${deck!.name}.` : `Added to ${deck!.name}'s maybeboard.`);
  }

  return (
    <Dialog title={card.name} onClose={onClose}>
      <div className="dialog-top">
        {card.imageUrl && <FlipPicture url={card.imageUrl} className="big-img" alt={card.name} typeLine={c.typeLine} />}
        <div className="dialog-info">
          <div className="muted">
            {c.typeLine} · {card.setName || card.setCode.toUpperCase()} #{card.collectorNumber} · {card.rarity}
          </div>
          <div className="small">{use ? (use.owned > 0 ? `You own ${use.owned}` : "Not in your collection") : "Checking your collection…"}</div>
          {use && use.uses.length > 0 && (
            <div className="small muted">
              In {use.uses.length === 1 ? "1 deck" : `${use.uses.length} decks`}: {use.uses.map((u) => `${u.deckName} ×${u.quantity}`).join(", ")}
            </div>
          )}
          <div className="price-line">
            <strong>{money(card.fallbackEur)}</strong>
            {card.fallbackEurFoil != null && <span className="muted"> · foil {money(card.fallbackEurFoil)}</span>}
          </div>
          {!readOnly && decks.length > 0 && (
            <div className="browse-add">
              <select value={deckId ?? ""} onChange={(e) => setDeckId(Number(e.target.value))} aria-label="Deck">
                {decks.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name}
                  </option>
                ))}
              </select>
              {deck?.local && (
                <button className="btn small-btn primary" disabled={busy} onClick={() => run("deck")}>
                  Add to deck
                </button>
              )}
              <button className="btn small-btn" disabled={busy || !deck} onClick={() => run("maybe")} title={deck && !deck.local ? "The deck's local maybeboard (Archidekt doesn't see it)" : undefined}>
                Add to maybeboard
              </button>
            </div>
          )}
          {done && <div className="small ok-text">{done}</div>}
          {error && <div className="bar error">{error}</div>}
          <div className="shop-links">
            <button className="btn small-btn" disabled={busy || wished || readOnly} onClick={() => run("wish")}>
              {wished ? "★ On the wishlist" : "☆ Add to wishlist"}
            </button>
            <a className="btn small-btn" href={edhrecUrlFor(card.name)} target="_blank" rel="noreferrer">
              EDHREC ↗
            </a>
            <a className="btn small-btn" href={cardmarketUrlFor(card, false)} target="_blank" rel="noreferrer">
              Cardmarket ↗
            </a>
            <a className="btn small-btn" href={cardtraderUrlFor(card)} target="_blank" rel="noreferrer">
              CardTrader ↗
            </a>
          </div>
        </div>
      </div>
      <CardRulesTabs scryfallId={card.scryfallId}>
        {!prints ? (
          <div className="muted small">Loading the printings…</div>
        ) : (
          <ul className="plain-list browse-prints">
            {prints.map((p) => (
              <li key={p.card.scryfallId}>
                <button type="button" className={p.card.scryfallId === card.scryfallId ? "link-btn on" : "link-btn"} onClick={() => setCard(p.card)}>
                  {p.card.setName || p.card.setCode.toUpperCase()} #{p.card.collectorNumber}
                </button>
                <span className="muted small"> {p.released.slice(0, 4)}</span>
                <span className="spacer" />
                <span className="num small">
                  {p.eur != null ? money(p.eur) : ""}
                  {p.eurFoil != null && <span className="foil-text"> ✦ {money(p.eurFoil)}</span>}
                </span>
              </li>
            ))}
          </ul>
        )}
      </CardRulesTabs>
      <div className="dialog-actions">
        <span className="spacer" />
        <button className="btn" onClick={onClose}>
          Close
        </button>
      </div>
    </Dialog>
  );
}
