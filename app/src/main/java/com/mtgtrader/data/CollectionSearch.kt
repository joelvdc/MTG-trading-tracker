package com.mtgtrader.data

/*
 * The collection's search box with Scryfall's search words (since 1.133): text with `:`, `<`, `>`, `=` or `!` is read
 * by [CardQuery] (as the decks' search is), with is:foil, is:nonfoil and is:etched about the copy and eur about the
 * copy's price. Rules text, mana cost, power, toughness and loyalty come from [CardText]; terms only Scryfall knows
 * (otag:, art:, f:…) are looked up there, one term at a time, by [CollectionSearch.lookUp]. The website's
 * lib/colsearch.ts does the same.
 */

/** What the collection's search needs from a printing's details beyond the collection row ([CardInfoDao.collectionText]). */
data class CardText(
    val scryfallId: String,
    val oracleText: String?,
    val manaCost: String?,
    val powerToughness: String?,
    val loyalty: String?,
)

/** A term Scryfall couldn't answer (a word it doesn't know, or one matching too many cards); [message] is shown as it is. */
class LookupProblem(message: String) : Exception(message)

object CollectionSearch {
    /** Up to this many different cards, a term is checked against their names (a few searches); above, it's searched alone. */
    const val MAX_NAMES = 250

    /** A term searched alone may match this many pages of 175 cards (3,500) at most. */
    const val MAX_PAGES = 20

    /** A collection row as the search sees it. [gameChangers] are lower-case front-face names. */
    fun queryCard(row: CollectionRow, text: CardText?, priceType: PriceType, gameChangers: Set<String>): QueryCard {
        val i = row.item
        val info = row.info
        val typeLine = info?.typeLine.orEmpty()
        val oracle = text?.oracleText.orEmpty().replace(CardInfo.FACE_BREAK, "\n")
        val pt = text?.powerToughness?.split("/")
        val front = typeLine.substringBefore(" // ")
        return QueryCard(
            name = i.card.name,
            typeLine = typeLine,
            oracleText = oracle,
            manaCost = text?.manaCost.orEmpty(),
            mv = info?.cmc ?: 0.0,
            colors = info?.colors.orEmpty().map { it.toString() },
            colorIdentity = info?.colorIdentity.orEmpty().map { it.toString() },
            power = pt?.getOrNull(0)?.takeIf { it.isNotBlank() },
            toughness = pt?.getOrNull(1)?.takeIf { it.isNotBlank() },
            loyalty = text?.loyalty?.takeIf { it.isNotBlank() },
            rarity = i.card.rarity.takeIf { it.isNotBlank() },
            setCode = i.card.setCode,
            // Could lead a Commander deck: a legendary creature, or a card that says so.
            commander = ("Legendary" in front && "Creature" in front) || "can be your commander" in oracle,
            gameChanger = frontName(i.card.name) in gameChangers,
            priceEur = row.unitPrice(priceType),
            category = "",
            finish = when (i.finish) {
                Finish.NONFOIL -> "nonfoil"
                Finish.FOIL -> "foil"
                Finish.ETCHED -> "etched"
            },
        )
    }

    /**
     * Scryfall's answers for the [CardQuery.Query.lookups] of [q], for the cards still in question ([names]): each
     * term on its own, checked against those names when they're few, else searched alone. Throws [LookupProblem].
     */
    suspend fun lookUp(scryfall: ScryfallApi, q: CardQuery.Query, names: List<String>): Map<String, Set<String>> {
        val distinct = names.distinct()
        val out = mutableMapOf<String, Set<String>>()
        for (term in q.lookups) {
            out[term] = CardQuery.answerSet(if (distinct.size <= MAX_NAMES) byNames(scryfall, term, distinct) else alone(scryfall, term))
        }
        return out
    }

    private suspend fun byNames(scryfall: ScryfallApi, term: String, names: List<String>): List<String> {
        if (names.isEmpty()) return emptyList()
        val found = mutableListOf<String>()
        for (batch in CardQuery.scryfallBatches(term, names)) found += ask(scryfall, term, batch, 10).names
        return found
    }

    private suspend fun alone(scryfall: ScryfallApi, term: String): List<String> {
        val got = ask(scryfall, term, term, MAX_PAGES)
        if (!got.complete) throw LookupProblem("$term matches too many cards to look up. Add more words.")
        return got.names
    }

    private suspend fun ask(scryfall: ScryfallApi, term: String, query: String, pages: Int): NameMatches = try {
        scryfall.namesMatching(query, pages)
    } catch (e: java.io.IOException) {
        throw LookupProblem(if (e.message?.contains("400") == true) "Scryfall couldn't read $term." else e.message ?: "Scryfall didn't answer.")
    }
}
