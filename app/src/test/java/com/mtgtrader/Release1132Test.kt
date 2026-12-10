package com.mtgtrader

import com.mtgtrader.data.BrowseFilters
import com.mtgtrader.data.BrowseOrder
import com.mtgtrader.data.DeckOrder
import com.mtgtrader.data.DeckResult
import com.mtgtrader.data.GameStats
import com.mtgtrader.data.ScryfallApi
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 1.132: Browse cards and the game stats' decks table can be sorted either way round (the website's browse.test.ts and
 * games.test.ts check the same). Robolectric: ScryfallApi spaces its requests with Android's clock.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Release1132Test {
    @Test
    fun pickingAnOrderGivesItsUsualDirection() {
        assertFalse(BrowseFilters().descending)
        assertEquals("asc", BrowseFilters().dir)
        val newest = BrowseFilters().sortedBy(BrowseOrder.NEWEST)
        assertTrue(newest.descending)
        assertEquals("desc", newest.dir)
        val price = newest.sortedBy(BrowseOrder.PRICE)
        assertEquals(BrowseOrder.PRICE, price.order)
        assertFalse(price.descending)
        // Turned round by the arrow button; the filters badge doesn't count it.
        assertEquals("desc", price.copy(descending = true).dir)
        assertEquals(0, price.copy(descending = true).filterCount)
    }

    @Test
    fun browseAsksScryfallForTheDirection() = runBlocking {
        val asked = mutableListOf<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            asked += chain.request().url.toString()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"object":"list","total_cards":0,"has_more":false,"data":[]}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val api = ScryfallApi(http)
        api.browse("t:creature", BrowseOrder.PRICE, 1, "desc")
        api.browse("t:creature", BrowseOrder.NEWEST, 2)
        assertTrue(asked[0], asked[0].contains("order=eur") && asked[0].contains("dir=desc"))
        assertTrue(asked[1], asked[1].contains("order=released") && asked[1].contains("dir=desc") && asked[1].contains("page=2"))
    }

    private fun deck(name: String, games: Int, wins: Int, place: Double?) = DeckResult(
        key = name, name = name, commander = name, scryfallId = null, colorIdentity = "", mine = true, deckId = null,
        games = games, wins = wins, avgMs = 0, avgWinMs = null, avgRounds = null, usualWinRound = null, avgPlace = place,
        winTypes = emptyList(), startedGames = 0, startedWins = 0, bracket = null, power = null, oppBracket = null,
        oppPower = null, lastPlayed = 0,
    )

    @Test
    fun decksTableTurnsRoundWithUnplacedDecksLast() {
        val decks = listOf(deck("A", 4, 1, 2.0), deck("B", 2, 2, null), deck("C", 6, 3, 1.5))
        assertEquals(listOf("C", "A", "B"), GameStats.sortDecks(decks, DeckOrder.GAMES).map { it.name })
        assertEquals(listOf("B", "A", "C"), GameStats.sortDecks(decks, DeckOrder.GAMES, reversed = true).map { it.name })
        assertEquals(listOf("C", "A", "B"), GameStats.sortDecks(decks, DeckOrder.PLACE).map { it.name })
        assertEquals(listOf("A", "C", "B"), GameStats.sortDecks(decks, DeckOrder.PLACE, reversed = true).map { it.name })
        assertTrue(DeckOrder.GAMES.highFirst)
        assertFalse(DeckOrder.PLACE.highFirst)
    }
}
