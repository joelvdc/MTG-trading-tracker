package com.mtgtrader

import com.mtgtrader.data.RulesCard
import com.mtgtrader.data.RulesChat
import com.mtgtrader.data.RulesChatEntry
import com.mtgtrader.data.RulesChatList
import com.mtgtrader.data.RulesChatOne
import com.mtgtrader.data.RulesChatSave
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 1.126: the kept rules chats as the website sends and takes them (web/src/lib/ruleschatsync.ts): the phone reads its
 * list and one chat, and sends a chat with the field names the website checks (role, text, cards, …).
 */
class RulesChatFormatTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val bodies = Json { encodeDefaults = true }

    @Test
    fun readsTheWebsitesList() {
        val text = """{"chats":[{"id":"a","created":1000,"updated":2000,"cards":[{"name":"Sol Ring","scryfallId":null,"zone":"battlefield","controller":"me"}]}]}"""
        val chat = json.decodeFromString(RulesChatList.serializer(), text).chats.single().toChat()
        assertEquals("a", chat.id)
        assertEquals(2000L, chat.updated)
        assertEquals(RulesCard("Sol Ring", null, "battlefield", "me"), chat.cards.single())
        assertFalse(chat.full)
    }

    @Test
    fun readsOneChatWithItsMessages() {
        val text = """{"chat":{"id":"a","created":1000,"updated":2000,"cards":[],"messages":[""" +
            """{"role":"user","text":"Can I respond?","cards":[{"name":"Sol Ring","scryfallId":"x","zone":"none","controller":"none"}]},""" +
            """{"role":"assistant","text":"Yes.","model":"m","seconds":2.5,"left":98}]}}"""
        val chat = json.decodeFromString(RulesChatOne.serializer(), text).chat
        assertEquals(listOf("user", "assistant"), chat.messages.map { it.role })
        assertEquals("Sol Ring", chat.messages[0].cards!!.single().name)
        assertNull(chat.messages[1].cards)
        assertEquals(98, chat.messages[1].left)
    }

    @Test
    fun sendsTheFieldsTheWebsiteChecks() {
        val chat = RulesChat(
            "a", 1000, 2000, listOf(RulesCard("Sol Ring")),
            listOf(RulesChatEntry("user", "Q", cards = listOf(RulesCard("Sol Ring"))), RulesChatEntry("assistant", "A", "m", 2.5, 98)),
        )
        val sent = json.parseToJsonElement(bodies.encodeToString(RulesChatSave.serializer(), RulesChatSave(listOf(chat)))).jsonObject
        val one = sent["chats"]!!.jsonArray.single().jsonObject
        assertEquals("a", one["id"]!!.jsonPrimitive.content)
        assertEquals("2000", one["updated"]!!.jsonPrimitive.content)
        val first = one["messages"]!!.jsonArray[0].jsonObject
        assertEquals("user", first["role"]!!.jsonPrimitive.content)
        assertEquals("Q", first["text"]!!.jsonPrimitive.content)
        assertEquals("Sol Ring", first["cards"]!!.jsonArray.single().jsonObject["name"]!!.jsonPrimitive.content)
    }
}
