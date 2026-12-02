package com.mtgtrader

import com.mtgtrader.data.RulesCard
import com.mtgtrader.data.RulesChat
import com.mtgtrader.data.RulesChatEntry
import com.mtgtrader.data.RulesChats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 1.125: the rules chats kept on the phone, in rules-chats.json: saved, newest first, at most twenty, opened again by
 * their id and deleted. They never leave the phone, so nothing here needs a website or a database.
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
    fun atMostTwentyAreKept() {
        val chats = RulesChats(tmp.root)
        (1..25).forEach { i -> chats.save(chat("c$i", i * 1_000L)) }
        assertEquals(RulesChats.MAX_CHATS, chats.all().size)
        // The twenty last spoken in stay; the five oldest are gone.
        assertEquals("c25", chats.all().first().id)
        assertEquals("c6", chats.all().last().id)
        assertNull(chats.get("c5"))
        assertEquals(20, RulesChats(tmp.root).all().size)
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
}
