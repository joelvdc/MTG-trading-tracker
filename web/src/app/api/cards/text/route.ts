import { currentAccount, errorResponse, fromOurPages, json } from "@/lib/auth";
import { validIds } from "@/lib/carddetails";
import { ensureDeckDetails, loadDeckDetails } from "@/lib/deckdetails";
import type { CardText } from "@/lib/colsearch";

export const dynamic = "force-dynamic";
export const maxDuration = 60;

/** Printings asked for in one request: a whole collection. */
const MAX_IDS = 8000;
/** Printings the store doesn't have yet that one request looks up on Scryfall (about 6 lookups, 2 a second). */
const LOOK_UP = 400;

/**
 * Rules text, mana cost, power/toughness and loyalty of the printings asked for ({ ids }), for the collection's search
 * with Scryfall's words (app 1.133). The nightly job keeps the deck details store filled for every collection, so this
 * is usually one read of the store; printings it doesn't have yet are looked up on Scryfall, 400 a request, and the
 * ones still missing are left out for the page to ask again.
 */
export async function POST(req: Request) {
  if (!fromOurPages(req)) return json({ error: "Not allowed." }, 403);
  if (!(await currentAccount())) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const body = (await req.json()) as { ids?: unknown };
    const ids = validIds(body?.ids).slice(0, MAX_IDS);
    const before = await loadDeckDetails();
    const unknown = ids.filter((id) => !before.cards[id]);
    if (unknown.length > 0) await ensureDeckDetails(unknown.slice(0, LOOK_UP), Date.now() + 40_000, { tokens: false });
    const file = unknown.length > 0 ? await loadDeckDetails() : before;
    const cards: Record<string, CardText> = {};
    for (const id of ids) {
      const d = file.cards[id];
      if (d) cards[id] = { o: d.o, m: d.m, pt: d.pt, l: d.l };
    }
    return json({ cards, missing: ids.length - Object.keys(cards).length });
  } catch (e) {
    return errorResponse(e);
  }
}
