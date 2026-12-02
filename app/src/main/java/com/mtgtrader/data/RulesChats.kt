package com.mtgtrader.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * One thing said in a rules chat (since 1.125): what the owner asked ("user") or what the website's AI answered
 * ("assistant"). An answer also keeps what it says about itself, so its footer line reads the same when the chat is
 * opened again; a question keeps the cards as they were when it was asked (since 1.126).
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
    /** A question's cards as they were when it was asked; null in chats from before 1.126. */
    val cards: List<RulesCard>? = null,
)

/**
 * A kept rules chat (since 1.125; since 1.126 kept with the account and shared with the website and the owner's other
 * phones): the cards it's about (with where they are and whose they are, as the website's ids) and everything said in
 * it, oldest first.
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
    /** False for a chat only listed so far (its messages are read from the website when it's opened). This phone only. */
    val full: Boolean = true,
    /** Said on this phone but not yet kept by the website (it couldn't be reached): sent at the next refresh. This phone only. */
    val pending: Boolean = false,
) {
    /** What the list of kept chats calls it: the cards' names. */
    val title: String get() = cards.joinToString(", ") { it.name }.ifBlank { "Rules question" }

    /** Whether the kept list's filter shows it: a card whose name holds [filter] (any case); every chat for a blank one. */
    fun matches(filter: String): Boolean {
        val f = filter.trim()
        return f.isEmpty() || cards.any { it.name.contains(f, ignoreCase = true) }
    }
}

/** A kept chat as the website lists it: everything but its messages. Since 1.126. */
@Serializable
data class RulesChatSummary(
    val id: String,
    val created: Long,
    val updated: Long,
    val cards: List<RulesCard> = emptyList(),
) {
    /** The chat as the list keeps it until it's opened. */
    fun toChat(): RulesChat = RulesChat(id, created, updated, cards, emptyList(), full = false)
}

/**
 * Where the kept chats live besides the phone (since 1.126: the website, with the account's login). Each call answers
 * null when there is no web login; it throws when the website can't be reached or refuses.
 */
interface RulesChatRemote {
    /** The account's kept chats, newest first, without their messages. */
    suspend fun list(): List<RulesChatSummary>?

    /** One kept chat with its messages. */
    suspend fun get(id: String): RulesChat?

    /** Keeps [chats] (a chat the website has newer stays as it is) and answers the list after. */
    suspend fun save(chats: List<RulesChat>): List<RulesChatSummary>?

    /** Forgets one chat and answers the list after. */
    suspend fun delete(id: String): List<RulesChatSummary>?
}

/**
 * The kept rules chats: since 1.126 one list per account, kept by the website (shared with the website's rules chat and
 * the owner's other phones), at most [MAX_CHATS], newest first. A copy stays in [FILE_NAME] in the app's own folder, so
 * the list (and the chats opened here) can be read without a connection. The first refresh with a web login moves the
 * chats kept here before 1.126 to the account ([MOVED_FILE_NAME] marks that it's done).
 */
class RulesChats(private val dir: File, private val remote: RulesChatRemote? = null) {

    private val file = File(dir, FILE_NAME)
    private val movedFile = File(dir, MOVED_FILE_NAME)
    private val lock = Mutex()

    private val _chats = MutableStateFlow(load())

    /** Every kept chat, newest first. */
    val chats: StateFlow<List<RulesChat>> = _chats

    /** Every kept chat, newest first. */
    fun all(): List<RulesChat> = _chats.value

    /** The chat with [id] as this phone has it; null when there is none (deleted, or never saved). */
    fun get(id: String): RulesChat? = _chats.value.firstOrNull { it.id == id }

    /** A new chat's id, so each save replaces the same chat instead of adding another. */
    fun newId(): String = UUID.randomUUID().toString()

    /** Keeps [chat] on this phone, replacing the chat with its id: newest first, at most [MAX_CHATS]. */
    fun save(chat: RulesChat) {
        val next = (listOf(chat) + _chats.value.filter { it.id != chat.id }).sortedByDescending { it.updated }.take(MAX_CHATS)
        _chats.value = next
        write(next)
    }

    /** Forgets the chat with [id] on this phone. */
    fun delete(id: String) {
        val next = _chats.value.filter { it.id != id }
        _chats.value = next
        write(next)
    }

    /**
     * Keeps [chat] (just spoken in) here, then with the account. When the website can't be reached it stays marked as
     * pending and goes with the next refresh.
     */
    suspend fun saveAndSend(chat: RulesChat) {
        save(chat.copy(full = true, pending = remote != null))
        val remote = remote ?: return
        val sent = runCatching { remote.save(listOf(chat.copy(full = true, pending = false))) }.getOrNull() ?: return
        lock.withLock {
            // Kept by the website: no longer pending, unless something newer was said here meanwhile.
            get(chat.id)?.takeIf { it.updated == chat.updated }?.let { save(it.copy(pending = false)) }
            merge(sent)
        }
    }

    /**
     * Reads the account's list from the website: the first time, this phone's own chats go there first; after that, chats
     * the website couldn't take yet. Nothing changes without a web login; throws when the website can't be reached.
     */
    suspend fun refresh() {
        val remote = remote ?: return
        lock.withLock {
            val moved = movedFile.exists()
            val toSend = _chats.value.filter { it.full && (!moved || it.pending) }.map { it.copy(pending = false) }
            val list = (if (toSend.isEmpty()) remote.list() else remote.save(toSend)) ?: return
            if (!moved) runCatching { dir.mkdirs(); movedFile.writeText("1") }
            val sent = toSend.map { it.id }.toSet()
            for (id in sent) get(id)?.let { save(it.copy(pending = false)) }
            merge(list)
        }
    }

    /**
     * The chat with [id] with its messages: this phone's copy when it's up to date, else read from the website (and kept
     * here). Null when neither has it; throws when it must be read and the website can't be reached.
     */
    suspend fun open(id: String): RulesChat? {
        val here = get(id)
        if (here != null && here.full) return here
        val got = remote?.get(id) ?: return here
        val chat = got.copy(full = true, pending = false)
        save(chat)
        return chat
    }

    /** Forgets the chat with [id] on the website (so everywhere) and here; throws when the website can't be reached. */
    suspend fun remove(id: String) {
        val list = remote?.delete(id)
        lock.withLock {
            delete(id)
            if (list != null) merge(list)
        }
    }

    /**
     * Makes this phone's list the website's [list]: a chat this phone has as new as the website keeps its messages, any
     * other is only listed until it's opened. A chat the website no longer lists is gone, unless it's still pending here.
     */
    private fun merge(list: List<RulesChatSummary>) {
        val here = _chats.value.associateBy { it.id }
        val listed = list.map { s ->
            val mine = here[s.id]
            if (mine != null && mine.full && mine.updated >= s.updated) mine else s.toChat()
        }
        val ids = listed.map { it.id }.toSet()
        val pending = _chats.value.filter { it.pending && it.id !in ids }
        val next = (listed + pending).sortedByDescending { it.updated }.take(MAX_CHATS)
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

        /** Marks that this phone's chats from before 1.126 went to the account. */
        const val MOVED_FILE_NAME = "rules-chats-moved"

        /** At most this many chats are kept (as on the website): the one last spoken in longest ago goes when another comes. */
        const val MAX_CHATS = 50

        private val list = ListSerializer(RulesChat.serializer())
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
