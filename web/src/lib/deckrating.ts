// The website's own rating of decks, local and from Archidekt, on the server: what the deck's cards are known to be
// (cardfacts.ts), the combos Commander Spellbook finds (spellbook.ts) and the rating itself (localratings.ts), then
// whether a deck's kept rating is still the one for its list and how it is put on the deck. Server only.

import { accountStore } from "./accounts";
import { cardFactsByName, FACTS_SINCE } from "./cardfacts";
import { syncDecks } from "./decks";
import { decodeSalt, type SaltCard } from "./deckshared";
import type { StatsCard } from "./deckstats";
import { rateDeck, RATING_VERSION, ratingListKey } from "./localratings";
import { noteService } from "./servicewatch";
import { findCombos } from "./spellbook";
import { bump, type Json, type SyncFile } from "./syncfile";

/**
 * The rating of the deck's cards, as the app's SaltCard. Throws when the card facts aren't built yet, so a deck is
 * never rated from nothing, and when Commander Spellbook doesn't answer.
 */
export async function rateCards(cards: StatsCard[], identity: string | null): Promise<SaltCard> {
  const store = accountStore();
  if (!store) throw new Error("Card facts aren't ready yet.");
  const stats = (await store.cardFactStats()) ?? { cards: 0, updatedAt: null };
  // A table built before FACTS_SINCE lacks the salt-only rows: it rates decks wrong, so it is not ready.
  if (!stats.cards || stats.updatedAt === null || stats.updatedAt < FACTS_SINCE) throw new Error("Card facts aren't ready yet.");
  const facts = await cardFactsByName([...new Set(cards.map((c) => c.name))]);
  // How it went is kept for /api/health, so a changed answer is seen there.
  let problem: string | null | undefined;
  const combos = await findCombos(
    cards.filter((c) => c.commander).map((c) => c.name),
    cards.filter((c) => !c.commander).map((c) => ({ name: c.name, quantity: c.quantity })),
    fetch,
    (p) => {
      problem = p;
    },
  ).finally(async () => {
    if (problem !== undefined) await noteService("spellbook", problem);
  });
  return rateDeck(cards, facts, combos, identity);
}

/**
 * Ratings made before the full card facts table was built (23 Nov 2026, while a table without the land-tutor tags was
 * live) counted land tutors and missed salt: each is made again once.
 */
export const RATED_SINCE = Date.parse("2026-11-23T17:50:00Z");

/**
 * Whether a deck's kept rating is out of date. Every deck's bracket is the website's own estimate, so a deck without
 * one is rated, and so is one whose kept card isn't the website's (data of an older app). With no stats there is no
 * answer (false). [scoredAt] is when the deck was last rated; a rating of the website's from before RATED_SINCE is stale.
 */
export function ratingStale(saltCard: string | null, stats: StatsCard[], scoredAt?: number | null): boolean {
  if (stats.length === 0) return false;
  const card = decodeSalt(saltCard);
  if (!card) return true;
  if (card.source !== "app") return true;
  if (scoredAt !== undefined && (scoredAt ?? 0) < RATED_SINCE) return true;
  return card.listKey !== ratingListKey(stats) || card.ratingVersion !== RATING_VERSION;
}

/**
 * Puts the website's rating on a deck, local or from Archidekt. Its own bracket and salt become the deck's; the
 * scores an older app kept (a power level, a salt percentage, an archetype) stay as they were. False when there's no
 * such deck.
 */
export function putRating(file: SyncFile, id: number, card: SaltCard, now: number): boolean {
  const all = syncDecks(file);
  const where = all.findIndex((d) => d.deck.archidektId === id);
  if (where < 0) return false;
  const sd = all[where];
  const d = sd.deck;
  d.saltCard = JSON.stringify(card);
  d.bracketBaseline = card.bracket ?? null;
  d.bracketRealistic = null;
  d.scoredAt = now;
  d.scoreError = null;
  d.updatedAt = bump(d.updatedAt ?? 0, now);
  file.data.decks = all.map((x, i) => (i === where ? { deck: d, cards: x.cards } : x)) as unknown as Json;
  return true;
}
