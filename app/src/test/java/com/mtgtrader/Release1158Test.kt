package com.mtgtrader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.mtgtrader.data.*
import com.mtgtrader.ui.MtgColors
import com.mtgtrader.ui.TradeEditorScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 1.158: website backups restore, conditions stay apart in trades, CSV prices, and what an outside review found. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xhdpi")
class Release1158Test {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<MtgApp>()
    private val db get() = app.container.db
    private val repo get() = app.container.repo

    private fun ref(id: String, name: String = id) = CardRef(id, name, "m21", "M21", "1", "rare", null, null, 1.0, 2.0, true, true)
    private val bolt = ref("bolt", "Lightning Bolt")

    // ---- Backups ----

    @Test fun aWebsiteBackupCanBeRestored() {
        // The website's backups are the sync file itself, at the sync file's format.
        val sync = SyncFile(writtenBy = "the website", data = SyncData(wishlist = listOf(WishlistItem(card = bolt, uid = "w1"))))
        assertEquals("Lightning Bolt", BackupFile.decode(SyncFile.encode(sync)).data.wishlist.single().card.name)
        // And one as the website really writes it.
        val web = BackupFile.decode(File("../web/test/fixtures/web-edited-sync.json").readBytes())
        assertEquals(SyncFile.FORMAT, web.format)
        assertTrue(web.data.collection.isNotEmpty())
        assertEquals(SyncFile.FORMAT, BackupFile.FORMAT)
    }

    // ---- Trades ----

    @Test fun conditionsStayApartInATrade() = runBlocking {
        val id = repo.newTrade()
        repo.addToTrade(id, Side.GET, bolt, Finish.NONFOIL, qty = 1, condition = "NM")
        repo.addToTrade(id, Side.GET, bolt, Finish.NONFOIL, qty = 2, condition = "EX")
        repo.addToTrade(id, Side.GET, bolt, Finish.NONFOIL, qty = 1, condition = "NM")
        fun lines(l: List<Pair<String, Int>>) = l.sortedBy { it.first }
        assertEquals(listOf("EX" to 2, "NM" to 2), lines(db.tradeDao().get(id)!!.items.map { it.condition to it.quantity }))
        // So the cards come into the collection in the condition they're in.
        repo.applyTrade(id)
        assertEquals(listOf("EX" to 2, "NM" to 2), lines(db.collectionDao().all().map { it.condition to it.quantity }))
    }

    @Test fun tooFewCopiesAreKnownBeforeTheTradeIsDone() = runBlocking {
        repo.addToCollection(bolt, Finish.NONFOIL, "EX", "EN", 2)
        val id = repo.newTrade()
        repo.addToTrade(id, Side.GIVE, bolt, Finish.NONFOIL, qty = 1, condition = "NM")
        repo.addToTrade(id, Side.GIVE, bolt, Finish.NONFOIL, qty = 1, condition = "EX")
        assertEquals("any condition will do, as when the trade is done", emptyList<Any>(), repo.shortForTrade(db.tradeDao().get(id)!!.give))
        repo.addToTrade(id, Side.GIVE, bolt, Finish.NONFOIL, qty = 2, condition = "EX")
        repo.addToTrade(id, Side.GIVE, bolt, Finish.FOIL)
        repo.addToTrade(id, Side.GET, ref("ring", "Sol Ring"), Finish.NONFOIL)
        val short = repo.shortForTrade(db.tradeDao().get(id)!!.give)
        assertEquals(listOf(false to 2, true to 1), short.map { it.first.foil to it.second }.sortedBy { it.first })
        assertEquals("the same as what turns out missing", short.sumOf { it.second }, repo.applyTrade(id))
    }

    @Test fun theUpdateCollectionWindowWarns() {
        val id = runBlocking { repo.newTrade().also { repo.addToTrade(it, Side.GIVE, bolt, Finish.NONFOIL, qty = 3) } }
        compose.setContent { MtgColors(dark = false) { Surface(Modifier.fillMaxSize()) { TradeEditorScreen(rememberNavController(), id) } } }
        val button = hasText("Complete trade", substring = true) and hasClickAction()
        compose.waitUntil(10_000) { compose.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(button).onFirst().performClick()
        val warning = "Not enough in your collection: 3× Lightning Bolt"
        // The answer waits for the main thread, which only runs here when asked to.
        compose.waitUntil(10_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); compose.onAllNodesWithText(warning).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(warning).assertIsDisplayed()
    }

    // ---- CSV ----

    @Test fun amountsWithEitherDecimalSign() {
        val read = listOf("1.5", "1,50", "1.234,56", "1,234.56", "1,234,567", "12", "abc", "", null).map { Csv.amount(it) }
        assertEquals(listOf(1.5, 1.5, 1234.56, 1234.56, 1234567.0, 12.0, null, null, null), read)
    }

    @Test fun aCsvImportAveragesPrices() = runBlocking {
        val answer = """{"data":[{"id":"bolt","name":"Lightning Bolt","set":"m21","collector_number":"1","finishes":["nonfoil","foil"]}]}"""
        val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
                .body(answer.toResponseBody("application/json".toMediaType())).build()
        }).build()
        val csv = MtgRepository(db, ScryfallApi(http), PriceGuideRepository(app, http, db, app.container.settings), CoroutineScope(Dispatchers.Unconfined))
        suspend fun stack() = db.collectionDao().all().single()
        csv.importCollectionCsv("Name,Quantity,Purchase price\nLightning Bolt,1,10.00\n")
        csv.importCollectionCsv("Name,Quantity,Purchase price,Notes\nLightning Bolt,3,\"2,00\",from a shop\nLightning Bolt,0,99,\n")
        assertEquals(4, stack().quantity)
        assertEquals("1 at 10 and 3 at 2", 4.0, stack().purchasePrice!!, 0.001)
        assertEquals("from a shop", stack().notes)
        // Copies without a price take the stack's.
        csv.importCollectionCsv("Name,Quantity\nLightning Bolt,4\n")
        assertEquals(8 to 4.0, stack().quantity to stack().purchasePrice)
    }

    // ---- The small ones ----

    @Test fun aWishlistAloneIsSomethingToKeep() {
        assertTrue(SyncData().isEmpty)
        assertTrue("the app makes this player itself", SyncData(players = listOf(Player(name = "Me", me = true))).isEmpty)
        val wish = SyncData(wishlist = listOf(WishlistItem(card = bolt)))
        assertFalse(wish.isEmpty)
        assertEquals("0 cards, 1 wishlist card", SyncSummary.of(wish).toString())
    }

    @Test fun otherPlayersDecksDontCountAsUsingACard() = runBlocking {
        fun line(deck: Long) = DeckCard(deckId = deck, card = bolt, quantity = 1, category = "", types = "Instant", cmc = 1.0, commander = false, foil = false)
        val dao = db.deckDao()
        for ((id, owner) in listOf(1L to "Anna", 2L to "Bob", -3L to "")) {
            dao.upsert(Deck(id, "Deck $id", owner, "C", null, null, "R", 1))
            dao.insertCards(listOf(line(id)))
        }
        suspend fun uses(owner: String) = dao.observeUsage(owner).first().map { it.deckId }.toSet()
        assertEquals(setOf(1L, -3L), uses("anna"))
        assertEquals("without a username they can't be told apart", setOf(1L, 2L, -3L), uses(""))
    }
}
