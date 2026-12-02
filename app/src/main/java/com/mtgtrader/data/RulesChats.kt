package com.mtgtrader.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * One thing said in a rules chat (since 1.125): what the owner asked ("user") or what the website's AI answered
 * ("assistant"). An answer also keeps what it says about itself, so its footer line reads the same when the chat is
 * opened again.
 */
@Serializable
data class RulesChatEntry(
    /** "user" for a question, "assistant" for an answer. */
    val role: String,
    val text: String,
    /** The answer's model, as the website names it. */
    val model: String? = null,
    /** How long the answer took, in seconds. */
    val seconds: Double = 0.0,
    /** How many rules questions were left that day after the answer. */
    val left: Int? = null,
)

/**
 * A rules chat kept on this phone (since 1.125): the cards it's about (with where they are and whose they are, as the
 * website's ids) and everything said in it, oldest first. Never synced; the website keeps no copy.
 */
@Serializable
data class RulesChat(
    val id: String,
    /** When the chat was started, in epoch millis. */
    val created: Long,
    /** When something was last said in it, in epoch millis. */
    val updated: Long,
    val cards: List<RulesCard> = emptyList(),
    /** What was asked and answered, oldest first. */
    val messages: List<RulesChatEntry> = emptyList(),
) {
    /** What the list of kept chats calls it: the cards' names. */
    val title: String get() = cards.joinToString(", ") { it.name }.ifBlank { "Rules question" }
}

/**
 * The rules chats kept on this phone, as JSON in [FILE_NAME] in the app's own folder: at most [MAX_CHATS], newest first
 * (the one last spoken in on top). They never leave the phone. Since 1.125.
 */
class RulesChats(private val dir: File) {

    private val file = File(dir, FILE_NAME)

    private val _chats = MutableStateFlow(load())

    /** Every kept chat, newest first. */
    val chats: StateFlow<List<RulesChat>> = _chats

    /** Every kept chat, newest first. */
    fun all(): List<RulesChat> = _chats.value

    /** The chat with [id]; null when there is none (deleted, or never saved). */
    fun get(id: String): RulesChat? = _chats.value.firstOrNull { it.id == id }

    /** A new chat's id, so each save replaces the same chat instead of adding another. */
    fun newId(): String = UUID.randomUUID().toString()

    /** Keeps [chat], replacing the chat with its id: newest first, at most [MAX_CHATS]. */
    fun save(chat: RulesChat) {
        val next = (listOf(chat) + _chats.value.filter { it.id != chat.id }).sortedByDescending { it.updated }.take(MAX_CHATS)
        _chats.value = next
        write(next)
    }

    /** Deletes the chat with [id]. */
    fun delete(id: String) {
        val next = _chats.value.filter { it.id != id }
        _chats.value = next
        write(next)
    }

    /** Writes [chats] to the file, so they're there next time; a failed write keeps the file that was there. */
    private fun write(chats: List<RulesChat>) {
        runCatching {
            dir.mkdirs()
            val tmp = File(dir, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(list, chats))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }

    /** What the file holds, newest first; nothing when there's no file yet or it can't be read. */
    private fun load(): List<RulesChat> {
        val saved = runCatching {
            if (file.exists()) json.decodeFromString(list, file.readText()) else emptyList()
        }.getOrDefault(emptyList())
        return saved.sortedByDescending { it.updated }
    }

    companion object {

        /** The file's name, in the app's own folder on the phone. */
        const val FILE_NAME = "rules-chats.json"

        /** At most this many chats are kept: the one last spoken in longest ago goes when another comes. */
        const val MAX_CHATS = 20

        private val list = ListSerializer(RulesChat.serializer())
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
