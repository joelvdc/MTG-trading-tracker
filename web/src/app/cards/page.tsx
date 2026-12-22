"use client";

import { PageHead } from "@/components/PageHead";
import { useEffect, useMemo, useRef, useState } from "react";
import { api } from "@/components/api";
import { BrowseCardDialog } from "@/components/BrowseCardDialog";
import { useHoverCard, useHoverSetting } from "@/components/HoverCard";
import { COLOUR_NAMES, ColourPips } from "@/components/Mana";
import { TopBar } from "@/components/Nav";
import { RecTile, useRecLayout } from "@/components/RecTiles";
import { ViewSwitch } from "@/components/ViewSwitch";
import { browseMax, browseQuery, FORMATS, fromRow, nameFirst, NO_FILTERS, ORDERS, RARITIES, sortedBy, TYPES, type BrowseCard, type BrowseFilters, type BrowseResult, type ColorMode, type OwnedFilter } from "@/lib/browse";
import { format, num, CURRENCY_SIGN } from "@/lib/money";
import type { RecCard } from "@/lib/recshared";

const COLOURS = ["W", "U", "B", "R", "G", "C"] as const;
const KEEP = "mtgtrader.browse";
const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);

/** A result as the recommendations' tiles show it (RecTile), so both pages look alike. */
const asRec = (c: BrowseCard, wished: boolean): RecCard => ({
  name: c.card.name,
  card: c.card,
  typeLine: c.typeLine,
  cmc: c.cmc,
  manaCost: c.manaCost,
  score: null,
  synergy: null,
  decks: null,
  potentialDecks: null,
  isNew: false,
  releasedAt: null,
  owned: c.owned,
  wished,
});

/** Browse every Magic card (Scryfall) with filters; a card opens its window with the text, rulings and printings. */
export default function BrowseCardsPage() {
  const [folder, setFolder] = useState("");
  const [f, setF] = useState<BrowseFilters>(NO_FILTERS);
  const [ready, setReady] = useState(false);
  const [result, setResult] = useState<BrowseResult | null>(null);
  const [cards, setCards] = useState<BrowseCard[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [open, setOpen] = useState<BrowseCard | null>(null);
  const [wished, setWished] = useState<Set<string>>(new Set());
  const [mode, setMode] = useRecLayout();
  const [hoverOn, setHoverOn] = useHoverSetting();
  const hover = useHoverCard(hoverOn);
  // Which search the answers on screen belong to: an older answer arriving late is dropped.
  const asked = useRef("");

  useEffect(() => {
    (async () => {
      const s = await api<{ loggedIn: boolean; folder?: string }>("/api/session");
      if (!s.data.loggedIn) return window.location.replace("/login");
      setFolder(s.data.folder ?? "");
    })();
    try {
      const kept = window.sessionStorage.getItem(KEEP);
      if (kept) {
        const k = JSON.parse(kept) as Partial<BrowseFilters>;
        // Kept before 1.132 (no direction): the order's usual one.
        setF({ ...sortedBy(NO_FILTERS, k.order ?? NO_FILTERS.order), ...k });
      }
    } catch {
      /* start empty */
    }
    setReady(true);
  }, []);

  const q = useMemo(() => browseQuery(f), [f]);
  const max = browseMax(f);
  const key = `${q}|${max ?? ""}|${f.order}|${f.desc}|${f.owned}`;

  async function load(page: number, more: boolean) {
    const mine = key;
    setLoading(true);
    setError(null);
    const r = await api<BrowseResult>(`/api/cards/browse?${new URLSearchParams({ q, order: f.order, dir: f.desc ? "desc" : "asc", owned: f.owned, page: String(page), ...(max !== null ? { max: String(max) } : {}) })}`);
    if (asked.current !== mine) return;
    setLoading(false);
    if (r.status === 401 || r.data.loggedOut) return window.location.replace("/login");
    if (!r.ok) return setError(r.data.error ?? "The search did not work.");
    setResult(r.data);
    const got = r.data.rows.map(fromRow);
    setCards((old) => (more ? [...old, ...got] : got));
  }

  // A new search half a second after the last change; the filters are kept for this browser tab.
  useEffect(() => {
    if (!ready) return;
    window.sessionStorage.setItem(KEEP, JSON.stringify(f));
    asked.current = key;
    if (!q && max === null) {
      setCards([]);
      setResult(null);
      setError(null);
      setLoading(false);
      return;
    }
    const t = setTimeout(() => load(1, false), 500);
    return () => clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ready, key]);

  const set = (change: Partial<BrowseFilters>) => setF((old) => ({ ...old, ...change }));
  const toggleColour = (c: string) => set({ colors: f.colors.includes(c) ? f.colors.filter((x) => x !== c) : [...f.colors, c] });
  const money = (eur: number | null) => (eur == null || !result ? "–" : format(eur * result.perEuro, result.currency));
  const isWished = (c: BrowseCard) => c.wished || wished.has(c.card.name);
  const filtered = JSON.stringify({ ...f, text: "", order: "name", desc: false }) !== JSON.stringify({ ...NO_FILTERS, text: "" });

  return (
    <>
      <TopBar page="cards" folder={folder} />
      <main className="page">
        <PageHead title="Browse cards" />
        <div className="controls">
          <input
            type="search"
            className="browse-search"
            placeholder="Card name or rules text"
            value={f.text}
            onChange={(e) => set({ text: e.target.value })}
            aria-label="Search cards"
            autoFocus
          />
          <label className="inline small">
            <span className="muted">Sort</span>
            <select value={f.order} onChange={(e) => setF((old) => sortedBy(old, e.target.value as BrowseFilters["order"]))}>
              {ORDERS.map((o) => (
                <option key={o.key} value={o.key}>
                  {o.label}
                </option>
              ))}
            </select>
          </label>
          <button
            type="button"
            className="btn icon-btn sort-dir"
            aria-label={f.desc ? "Descending order, click for ascending" : "Ascending order, click for descending"}
            title={f.desc ? "Descending order, click for ascending" : "Ascending order, click for descending"}
            onClick={() => set({ desc: !f.desc })}
          >
            {f.desc ? "↓" : "↑"}
          </button>
          <ViewSwitch layout={mode} onLayout={setMode} hover={hoverOn} onHover={setHoverOn} />
        </div>
        <div className="controls browse-filters">
          <div className="precon-colours" role="group" aria-label="Colours">
            {COLOURS.map((c) => (
              <button
                key={c}
                type="button"
                className={f.colors.includes(c) ? "chip on precon-colour" : "chip precon-colour"}
                title={COLOUR_NAMES[c]}
                aria-label={COLOUR_NAMES[c]}
                aria-pressed={f.colors.includes(c)}
                onClick={() => toggleColour(c)}
              >
                <ColourPips identity={c === "C" ? "" : c} size={16} />
              </button>
            ))}
          </div>
          <select value={f.colorMode} onChange={(e) => set({ colorMode: e.target.value as ColorMode })} aria-label="How the colours count">
            <option value="includes">Including</option>
            <option value="exactly">Exactly</option>
            <option value="identity">Fits identity</option>
          </select>
          <select value={f.type} onChange={(e) => set({ type: e.target.value })} aria-label="Card type">
            <option value="">All types</option>
            {TYPES.map((t) => (
              <option key={t} value={t}>
                {cap(t)}
              </option>
            ))}
          </select>
          <select value={f.mv} onChange={(e) => set({ mv: e.target.value })} aria-label="Mana value">
            <option value="">Any mana value</option>
            {["0", "1", "2", "3", "4", "5", "6"].map((m) => (
              <option key={m} value={m}>
                Mana value {m}
              </option>
            ))}
            <option value="7">Mana value 7+</option>
          </select>
          <select value={f.rarity} onChange={(e) => set({ rarity: e.target.value })} aria-label="Rarity">
            <option value="">Any rarity</option>
            {RARITIES.map((r) => (
              <option key={r} value={r}>
                {cap(r)}
              </option>
            ))}
          </select>
          <select value={f.format} onChange={(e) => set({ format: e.target.value })} aria-label="Legal in">
            <option value="">Any format</option>
            {FORMATS.map((x) => (
              <option key={x} value={x}>
                Legal in {cap(x)}
              </option>
            ))}
          </select>
          <input className="browse-short" value={f.set} onChange={(e) => set({ set: e.target.value })} placeholder="Set code" aria-label="Set code" />
          <input className="browse-short" inputMode="decimal" value={f.maxPrice} onChange={(e) => set({ maxPrice: e.target.value })} placeholder={result ? `Max price (${CURRENCY_SIGN[result.currency]})` : "Max price"} aria-label="Highest price" />
          <select value={f.owned} onChange={(e) => set({ owned: e.target.value as OwnedFilter })} aria-label="Owned">
            <option value="">Owned or not</option>
            <option value="yes">I own</option>
            <option value="no">I don&apos;t own</option>
          </select>
          {filtered && (
            <button type="button" className="btn small-btn" onClick={() => setF({ ...NO_FILTERS, text: f.text, order: f.order, desc: f.desc })}>
              Clear filters
            </button>
          )}
        </div>
        {error && <div className="bar error">{error}</div>}
        {result && !error && (
          <p className="muted small">
            {f.owned ? `${cards.length} shown` : `${num(result.total)} card${result.total === 1 ? "" : "s"}`}
          </p>
        )}
        {cards.length > 0 && (
          <ul className={mode === "list" ? "rec-grid list" : "rec-grid images"}>
            {nameFirst(cards, f.text, (c) => c.card.name).map((c) => (
              <RecTile key={c.card.scryfallId} c={asRec(c, isWished(c))} mode={mode} hoverOn={hoverOn} hover={hover} money={money} actions={null} onOpen={() => setOpen(c)} />
            ))}
          </ul>
        )}
        {loading && <p className="muted center">Searching…</p>}
        {!loading && result && cards.length === 0 && !error && <p className="muted center">No cards found.</p>}
        {!loading && result?.next && (
          <p className="center">
            <button className="btn" onClick={() => load(result.next!, true)}>
              Show more
            </button>
          </p>
        )}
      </main>
      {hover.picture}
      {open && result && (
        <BrowseCardDialog
          key={open.card.scryfallId}
          c={{ ...open, wished: isWished(open) }}
          decks={result.decks}
          readOnly={result.readOnly}
          money={money}
          onWished={(name) => setWished((s) => new Set(s).add(name))}
          onClose={() => setOpen(null)}
        />
      )}
    </>
  );
}
