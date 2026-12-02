package com.mtgtrader

import com.mtgtrader.data.RulesCard
import com.mtgtrader.data.RulesChat
import com.mtgtrader.data.RulesChatEntry
import com.mtgtrader.data.RulesChatRemote
import com.mtgtrader.data.RulesChatSummary
import com.mtgtrader.data.RulesChats
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The kept rules chats: on the phone in rules-chats.json (1.125: saved, newest first, opened again by their id and
 * deleted), and since 1.126 kept with the account on the website, at most fifty, shared with the website and other
 * phones. The website is a fake here ([FakeRemote]), so nothing needs a network.
 */
class RulesChatsTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A chat about one card, last spoken in at [updated]. */
    private fun chat(id: String, updated: Long, name: String = "Sol Ring") = RulesChat(
        id = id,
        created = updated - 1_000,
        updated = updated,
        cards = listOf(RulesCard(name, "abc-$id", "battlefield", "me")),
        messages = listOf(
            RulesChatEntry("user", "Does this work?"),
            RulesChatEntry("assistant", "**Yes.** It does.", "deepseek-v4.1-flash", 2.5, 41),
        ),
    )

    @Test
    fun savedAndReadAgain() {
        val chats = RulesChats(tmp.root)
        assertTrue(chats.all().isEmpty())
        chats.save(chat("a", 1_000L))

        // A phone that starts the app again reads the same chat, with what was said and what the answer cost.
        val again = RulesChats(tmp.root)
        assertEquals(listOf("a"), again.all().map { it.id })
        assertNotNull(again.get("a"))
        val kept = again.get("a")!!
        assertEquals(listOf("Sol Ring"), kept.cards.map { it.name })
        assertEquals(listOf("user", "assistant"), kept.messages.map { it.role })
        assertEquals("deepseek-v4.1-flash", kept.messages.last().model)
        assertEquals(2.5, kept.messages.last().seconds, 0.001)
        assertEquals(41, kept.messages.last().left)
        assertTrue(java.io.File(tmp.root, RulesChats.FILE_NAME).exists())
    }

    @Test
    fun theNewestComeFirst() {
        val chats = RulesChats(tmp.root)
        chats.save(chat("old", 1_000L))
        chats.save(chat("new", 3_000L))
        chats.save(chat("middle", 2_000L))
        assertEquals(listOf("new", "middle", "old"), chats.all().map { it.id })
    }

    @Test
    fun atMostFiftyAreKept() {
        val chats = RulesChats(tmp.root)
        (1..55).forEach { i -> chats.save(chat("c$i", i * 1_000L)) }
        assertEquals(RulesChats.MAX_CHATS, chats.all().size)
        // The fifty last spoken in stay; the five oldest are gone.
        assertEquals("c55", chats.all().first().id)
        assertEquals("c6", chats.all().last().id)
        assertNull(chats.get("c5"))
        assertEquals(50, RulesChats(tmp.root).all().size)
    }

    @Test
    fun theSameChatIsReplacedNotAdded() {
        val chats = RulesChats(tmp.root)
        chats.save(chat("a", 1_000L))
        val asked = chats.get("a")!!
        chats.save(asked.copy(updated = 2_000L, messages = asked.messages + RulesChatEntry("user", "And this?")))
        assertEquals(1, chats.all().size)
        assertEquals(3, chats.get("a")!!.messages.size)
    }

    @Test
    fun deletedChatsAreGone() {
        val chats = RulesChats(tmp.root)
        chats.save(chat("a", 1_000L))
        chats.save(chat("b", 2_000L))
        chats.delete("a")
        assertNull(chats.get("a"))
        assertEquals(listOf("b"), RulesChats(tmp.root).all().map { it.id })
    }

    @Test
    fun aChatIsCalledAfterItsCards() {
        assertEquals("Sol Ring, Arcane Signet", chat("a", 1_000L).copy(cards = listOf(RulesCard("Sol Ring"), RulesCard("Arcane Signet"))).title)
        assertEquals("Rules question", chat("a", 1_000L).copy(cards = emptyList()).title)
    }

    @Test
    fun theFilterMatchesPartOfACardsName() {
        val c = chat("a", 1_000L).copy(cards = listOf(RulesCard("Sol Ring"), RulesCard("Shatter")))
        assertTrue(c.matches(""))
        assertTrue(c.matches("sol"))
        assertTrue(c.matches(" SHATT "))
        assertFalse(c.matches("ring of"))
    }

    /** The website as the tests need it: the account's chats by id, and whether it can be reached. */
    private class FakeRemote : RulesChatRemote {
        val kept = linkedMapOf<String, RulesChat>()
        var reachable = true
        var loggedIn = true
        var saves = 0

        private fun summaries() = kept.values.sortedByDescending { it.updated }.map { RulesChatSummary(it.id, it.created, it.updated, it.cards) }

        private fun check(): Boolean {
            if (!reachable) throw java.io.IOException("The website answered 503")
            return loggedIn
        }

        override suspend fun list() = if (check()) summaries() else null

        override suspend fun get(id: String) = if (check()) kept[id] else null

        override suspend fun save(chats: List<RulesChat>): List<RulesChatSummary>? {
            if (!check()) return null
            saves++
            for (c in chats) if ((kept[c.id]?.updated ?: 0L) <= c.updated) kept[c.id] = c
            return summaries()
        }

        override suspend fun delete(id: String): List<RulesChatSummary>? {
            if (!check()) return null
            kept.remove(id)
            return summaries()
        }
    }

    @Test
    fun theFirstRefreshMovesThisPhonesChatsToTheAccount() = runBlocking {
        RulesChats(tmp.root).apply { save(chat("mine", 1_000L)) }
        val web = FakeRemote().apply { kept["theirs"] = chat("theirs", 2_000L, "Shatter") }
        val chats = RulesChats(tmp.root, web)
        chats.refresh()
        assertEquals(setOf("mine", "theirs"), web.kept.keys)
        assertEquals(listOf("theirs", "mine"), chats.all().map { it.id })
        // The website's chat is only listed until it's opened; this phone's own keeps its messages.
        assertFalse(chats.get("theirs")!!.full)
        assertTrue(chats.get("mine")!!.full)
        assertTrue(java.io.File(tmp.root, RulesChats.MOVED_FILE_NAME).exists())
        // Moved once: the next refresh only reads the list.
        val saves = web.saves
        chats.refresh()
        assertEquals(saves, web.saves)
    }

    @Test
    fun aListedChatIsReadWhenOpened() = runBlocking {
        val web = FakeRemote().apply { kept["theirs"] = chat("theirs", 2_000L) }
        val chats = RulesChats(tmp.root, web)
        chats.refresh()
        val opened = chats.open("theirs")!!
        assertTrue(opened.full)
        assertEquals(2, opened.messages.size)
        // Kept here now, so it opens without a connection too.
        web.reachable = false
        assertEquals(2, RulesChats(tmp.root, web).open("theirs")!!.messages.size)
    }

    @Test
    fun aChatSaidOfflineGoesWithTheNextRefresh() = runBlocking {
        val web = FakeRemote()
        val chats = RulesChats(tmp.root, web)
        chats.refresh()
        web.reachable = false
        chats.saveAndSend(chat("offline", 3_000L))
        assertTrue(chats.get("offline")!!.pending)
        // A refresh that can't reach the website changes nothing.
        runCatching { chats.refresh() }
        assertTrue(chats.get("offline")!!.pending)
        web.reachable = true
        chats.refresh()
        assertTrue("offline" in web.kept)
        assertFalse(chats.get("offline")!!.pending)
    }

    @Test
    fun aChatSentAtOnceIsNotPending() = runBlocking {
        val web = FakeRemote()
        val chats = RulesChats(tmp.root, web)
        chats.refresh()
        chats.saveAndSend(chat("a", 3_000L))
        assertFalse(chats.get("a")!!.pending)
        assertTrue("a" in web.kept)
    }

    @Test
    fun aChatDeletedElsewhereGoesAtTheNextRefresh() = runBlocking {
        val web = FakeRemote()
        val chats = RulesChats(tmp.root, web)
        chats.saveAndSend(chat("a", 1_000L))
        chats.saveAndSend(chat("b", 2_000L))
        chats.refresh()
        web.kept.remove("a")
        chats.refresh()
        assertEquals(listOf("b"), chats.all().map { it.id })
    }

    @Test
    fun deletingForgetsTheChatEverywhere() = runBlocking {
        val web = FakeRemote()
        val chats = RulesChats(tmp.root, web)
        chats.saveAndSend(chat("a", 1_000L))
        chats.remove("a")
        assertNull(chats.get("a"))
        assertFalse("a" in web.kept)
    }

    @Test
    fun deletingWithoutAConnectionKeepsTheChat() = runBlocking {
        val web = FakeRemote()
        val chats = RulesChats(tmp.root, web)
        chats.saveAndSend(chat("a", 1_000L))
        web.reachable = false
        assertTrue(runCatching { chats.remove("a") }.isFailure)
        assertNotNull(chats.get("a"))
    }

    @Test
    fun withoutAWebLoginTheChatsStayOnThePhone() = runBlocking {
        val web = FakeRemote().apply { loggedIn = false }
        val chats = RulesChats(tmp.root, web)
        chats.saveAndSend(chat("a", 1_000L))
        chats.refresh()
        assertEquals(listOf("a"), chats.all().map { it.id })
        assertFalse(java.io.File(tmp.root, RulesChats.MOVED_FILE_NAME).exists())
        chats.remove("a")
        assertTrue(chats.all().isEmpty())
    }
}
