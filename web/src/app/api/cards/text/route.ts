import { currentAccount, errorResponse, fromOurPages, json } from "@/lib/auth";
import { validIds } from "@/lib/carddetails";
import { ensureDeckDetails } from "@/lib/deckdetails";
import type { CardText } from "@/lib/colsearch";

export const dynamic = "force-dynamic";
export const maxDuration = 60;

/** Printings asked for in one request (about 6 Scryfall lookups when none are known yet). */
const MAX_IDS = 400;

/**
 * Rules text, mana cost, power/toughness and loyalty of up to 400 printings ({ ids }), for the collection's search
 * with Scryfall's words (app 1.133). Kept in the deck details store, so each printing is looked up on Scryfall once;
 * printings still missing when time ran out are left out, and the page asks for them again.
 */
export async function POST(req: Request) {
  if (!fromOurPages(req)) return json({ error: "Not allowed." }, 403);
  if (!(await currentAccount())) return json({ error: "Log in first.", loggedOut: true }, 401);
  try {
    const body = (await req.json()) as { ids?: unknown };
    const ids = validIds(body?.ids).slice(0, MAX_IDS);
    const found = await ensureDeckDetails(ids, Date.now() + 40_000);
    const cards: Record<string, CardText> = {};
    for (const id of ids) {
      const d = found[id];
      if (d) cards[id] = { o: d.o, m: d.m, pt: d.pt, l: d.l };
    }
    return json({ cards });
  } catch (e) {
    return errorResponse(e);
  }
}
