package com.mtgtrader.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The deck filter against the cases shared with the website (`web/test/cardquery.test.ts`). */
class CardQueryTest {
    @Serializable
    private class FilterCase(
        val query: String,
        /** The names of the cards it matches, in the cards' order. */
        val matches: List<String>? = null,
        val error: String? = null,
        /** The keys only Scryfall can answer. */
        val unsupported: List<String>? = null,
        /** Read as the collection's search does (is:foil asks about the copy). */
        val copies: Boolean = false,
        /** The terms only Scryfall can answer, as typed. */
        val lookups: List<String>? = null,
        /** What Scryfall said for those terms. */
        val answers: Map<String, List<String>>? = null,
    )

    @Serializable
    private class Cases(val cards: List<QueryCard>, val cases: List<FilterCase>)

    private val cases = Json { ignoreUnknownKeys = true }
        .decodeFromString<Cases>(File("../web/test/fixtures/cardquery-cases.json").readText())

    @Test
    fun checksEverySharedCase() {
        assertTrue(cases.cards.isNotEmpty())
        assertTrue(cases.cases.isNotEmpty())
        for (c in cases.cases) {
            val about = "filter \"${c.query}\""
            val p = CardQuery.parse(c.query, c.copies)
            if (c.error != null) {
                assertTrue("$about should fail", p is CardQuery.Error)
                assertEquals(about, c.error, (p as CardQuery.Error).error)
                continue
            }
            assertTrue("$about should parse", p is CardQuery.Query)
            val q = p as CardQuery.Query
            if (c.unsupported != null) assertEquals(about, c.unsupported, CardQuery.unsupportedKeys(q))
            if (c.lookups != null) assertEquals(about, c.lookups, q.lookups)
            val answers = c.answers?.mapValues { CardQuery.answerSet(it.value) }
            if (c.matches != null) assertEquals(about, c.matches, cases.cards.filter { CardQuery.matches(q, it, answers) }.map { it.name })
        }
    }

    @Test
    fun tellsScryfallWordsFromPlainText() {
        assertTrue(CardQuery.looksLikeQuery("t:creature"))
        assertTrue(CardQuery.looksLikeQuery("mv<=2"))
        assertTrue(!CardQuery.looksLikeQuery("sol ring"))
        assertTrue(CardQuery.usesCardText("o:draw"))
        assertTrue(CardQuery.usesCardText("t:creature pow>=4"))
        assertTrue(CardQuery.usesCardText("-m:{G}"))
        assertTrue(!CardQuery.usesCardText("t:creature c:g"))
        assertTrue(!CardQuery.usesCardText("otag:ramp"))
    }
}
