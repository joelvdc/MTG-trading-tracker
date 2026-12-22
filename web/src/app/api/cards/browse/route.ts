import { currentAccount, errorResponse, json } from "@/lib/auth";
import type { BrowseCard, BrowseOrder, BrowseResult } from "@/lib/browse";
import { orderDir, toRow, withMax } from "@/lib/browse";
import { USER_AGENT } from "@/lib/config";
import { ownedByName, syncDecks } from "@/lib/decks";
import { currency, rate } from "@/lib/money";
import { loadRates } from "@/lib/pricestore";
import { toCardRef } from "@/lib/scryfall";
import { scryFetch } from "@/lib/scrylimit";
import { loadSync } from "@/lib/store";
import { canWrite, prefs, wishlist } from "@/lib/syncfile";

export const dynamic = "force-dynamic";
export const maxDuration = 30;

const ORDERS: BrowseOrder[] = ["name", "eur", "cmc", "edhrec", "released"];
/** With the owned filter, Scryfall pages read for one answer at most (175 cards each). */
const OWNED_PAGES = 4;
/** With the owned filter, stop reading pages once this many cards are found. */
const OWNED_ENOUGH = 60;

type Scry = Parameters<typeof toCardRef>[0] & {
  mana_cost?: string;
  card_faces?: { mana_cost?: string; image_uris?: { normal?: string; small?: string } }[];
};

class BadQuery extends Error {}

async function scryPage(q: string, order: BrowseOrder, dir: "asc" | "desc", page: number): Promise<{ data: Scry[]; total: number; more: boolean }> {
  const params = new URLSearchParams({ q: `(${q}) game:paper`, unique: "cards", order, dir, page: String(page) });
  const r = await scryFetch(`https://api.scryfall.com/cards/search?${params}`, {
    headers: { "User-Agent": USER_AGENT, Accept: "application/json" },
    signal: AbortSignal.timeout(15_000),
    next: { revalidate: 3600 },
  });
  if (r.status === 404) return { data: [], total: 0, more: false };
  if (r.status === 400) {
    const j = (await r.json().catch(() => null)) as { details?: string } | null;
    throw new BadQuery(j?.details ?? "Scryfall couldn't read that search.");
  }
  if (r.status === 429) throw new BadQuery("Scryfall is busy. Try again in half a minute.");
  if (!r.ok) throw new Error(`Scryfall search failed (HTTP ${r.status}).`);
  const j = (await r.json()) as { data?: Scry[]; total_cards?: number; has_more?: boolean };
  return { data: j.data ?? [], total: j.total_cards ?? 0, more: !!j.has_more };
}

/**
 * ?q=…&max=… (highest price in the account's currency)&order=…&dir=asc|desc&page=…&owned=yes|no: one page of Scryfall's search (one printing per card), with what you own and
 * want, your decks to add to and your currency. The owned filter reads up to 4 Scryfall pages for one answer.
 */
export async function GET(req: Request) {
  const a = await currentAccount();
  if (!a) return json({ error: "Log in first.", loggedOut: true }, 401);
  const u = new URL(req.url).searchParams;
  const asked = (u.get("q") ?? "").trim();
  const m = u.get("max");
  const max = m && Number.isFinite(Number(m)) && Number(m) >= 0 ? Number(m) : null;
  const order = (ORDERS as string[]).includes(u.get("order") ?? "") ? (u.get("order") as BrowseOrder) : "name";
  // The direction (since 1.132): asc or desc, else the order's usual one.
  const d = u.get("dir");
  const dir = d === "asc" || d === "desc" ? d : orderDir(order);
  const start = Math.max(1, Math.min(200, Math.floor(Number(u.get("page")) || 1)));
  const owned = u.get("owned") === "yes" ? "yes" : u.get("owned") === "no" ? "no" : "";
  if (!asked && max === null) return json({ error: "Type a search or pick a filter." }, 400);
  if (asked.length > 600) return json({ error: "That search is too long." }, 400);
  try {
    const [{ file }, rates] = await Promise.all([loadSync(a), loadRates()]);
    const cur = currency(prefs(file).currency);
    const perEuro = rate(cur, rates) ?? 1;
    const q = withMax(asked, max, perEuro);
    const have = ownedByName(file);
    const wished = new Set(wishlist(file).filter((w) => w.receivedAt == null).map((w) => w.card.name.toLowerCase()));
    const cards: BrowseCard[] = [];
    let total = 0;
    let page = start;
    let next: number | null = null;
    for (;;) {
      const got = await scryPage(q, order, dir, page);
      total = got.total;
      for (const c of got.data) {
        if ((c as { digital?: boolean }).digital) continue;
        const n = have.get(c.name.toLowerCase()) ?? 0;
        if (owned === "yes" && n === 0) continue;
        if (owned === "no" && n > 0) continue;
        cards.push({
          card: toCardRef(c),
          typeLine: c.type_line ?? "",
          manaCost: c.mana_cost ?? c.card_faces?.[0]?.mana_cost ?? null,
          cmc: c.cmc ?? 0,
          owned: n,
          wished: wished.has(c.name.toLowerCase()),
        });
      }
      next = got.more ? page + 1 : null;
      if (!next || !owned || cards.length >= OWNED_ENOUGH || page - start + 1 >= OWNED_PAGES) break;
      page = next;
    }
    const out: BrowseResult = {
      rows: cards.map(toRow),
      total,
      next,
      currency: cur,
      perEuro,
      readOnly: !canWrite(file),
      decks: syncDecks(file)
        .filter((d) => !d.deck.retired)
        .map((d) => ({ id: d.deck.archidektId, name: d.deck.name, local: d.deck.archidektId < 0 }))
        .sort((x, y) => x.name.localeCompare(y.name)),
    };
    return json(out);
  } catch (e) {
    if (e instanceof BadQuery) return json({ error: e.message }, 400);
    return errorResponse(e);
  }
}
