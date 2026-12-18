package com.mtgtrader.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** An AI service the website can write with, as its Settings → AI key names it (e.g. "opencode-go", "OpenCode Go"). */
@Serializable
data class AiService(val id: String, val label: String)

/** How many of each AI feature the account may use in a UTC day (Settings → AI on the website). */
@Serializable
data class AiLimits(val primer: Int = 0, val rules: Int = 0, val upgrades: Int = 0)

/** How many of each AI feature are left today. */
@Serializable
data class AiLeft(val primer: Int = 0, val rules: Int = 0, val upgrades: Int = 0)

/**
 * What the website's AI can do for this account (GET /api/app/ai, since 1.125): whether a key was found, the services
 * it can write with (the owner's account has the website's own, others the one their key is saved for), the default
 * model, the daily limits and what's left of them today.
 */
@Serializable
data class AiStatus(
    val available: Boolean = false,
    val services: List<AiService> = emptyList(),
    /** The service the account's key is for; null when there is none. */
    val provider: String? = null,
    val defaultModel: String? = null,
    val limits: AiLimits = AiLimits(),
    val left: AiLeft = AiLeft(),
)

/**
 * What "Write with AI" asks for (POST /api/app/aiprimer, since 1.125): the focus, the length, the sections and, when the
 * deck already has one, the owner's primer to improve instead of starting from nothing.
 */
@Serializable
data class PrimerAiOptions(
    /** Casual, upgraded, high power or cEDH: CASUAL, UPGRADED, HIGH or CEDH. */
    val focus: String = "CASUAL",
    /** SHORT (about 300 words) or FULL (about 1,000). */
    val length: String = "FULL",
    /** The section ids to write, in order: plan, mulligan, keycards, howto, weak, upgrades, rulezero. */
    val sections: List<String> = listOf("plan", "mulligan", "keycards", "howto", "weak", "rulezero"),
    /** The owner's primer as it is now, or null to write from nothing. */
    val startFrom: String? = null,
    /** Only the owner's account picks a service; anyone else's key is the one saved. */
    val provider: String? = null,
    /** The model to write with, or the service's default when null. */
    val model: String? = null,
    /** How hard the model thinks: "low", "medium", "high" or "max"; left out of the request when null. */
    val effort: String? = null,
)

/**
 * The models a service offers for a feature (GET /api/app/ai/models), the one last written with first, and [effort]: the
 * thinking level ("low", "medium", "high" or "max") the feature last used, null from a website that doesn't say.
 * [levels] holds each model's own thinking levels when the website lists them; a model without an entry has "low",
 * "medium" and "high".
 */
data class AiModelList(val models: List<String>, val effort: String? = null, val levels: Map<String, List<String>> = emptyMap())

/** A primer the website's AI wrote, with what it cost. */
@Serializable
data class PrimerAiAnswer(
    val text: String = "",
    val model: String? = null,
    /** How many primers are left today after this one. */
    val left: Int? = null,
    val seconds: Double = 0.0,
    val outputTokens: Int? = null,
    val reasoningTokens: Int? = null,
)

/**
 * A card in a rules question (POST /api/app/airules, since 1.125): its name (or printing), where it is and whose it is.
 * [ZONES] and [CONTROLLERS] hold the ids the website reads and the words the app shows for them.
 */
@Serializable
data class RulesCard(
    val name: String,
    val scryfallId: String? = null,
    /** One of the [ZONES] ids. */
    val zone: String = "none",
    /** One of the [CONTROLLERS] ids. */
    val controller: String = "none",
) {
    companion object {
        /** Where a card can be, in the app's words, as the website's ids (the first is "not specified"). */
        val ZONES = listOf(
            "none" to "Not specified",
            "battlefield" to "Battlefield",
            "hand" to "Hand",
            "stack-cast" to "On the stack (cast)",
            "stack-ability" to "On the stack (ability)",
            "entering" to "Entering the battlefield",
            "leaving" to "Leaving the battlefield",
            "dying" to "Dying",
            "graveyard" to "Graveyard",
            "exile" to "Exile",
            "library" to "Library",
            "command" to "Command zone",
            "attacking" to "Attacking",
            "blocking" to "Blocking",
            "facedown" to "Face down",
        )

        /** Whose a card is: nobody's, mine or the opponent's. */
        val CONTROLLERS = listOf("none" to "—", "me" to "Mine", "opponent" to "Opponent's")
    }
}

/** One message of a rules chat: what the owner asked ("user") or what the AI answered ("assistant"). */
@Serializable
data class RulesMessage(val role: String, val content: String)

/** A rules question: the cards at the table, the situation and what was said before (the newest message is this one). */
@Serializable
data class RulesRequest(
    val cards: List<RulesCard>,
    /** What's going on, up to 2,000 characters; empty is allowed when there is a card. */
    val situation: String = "",
    /** The earlier messages of the chat, oldest first (the website keeps the newest twelve). */
    val history: List<RulesMessage> = emptyList(),
    val provider: String? = null,
    val model: String? = null,
    /** The thinking level: "low", "medium", "high" or "max"; left out of the request when null. */
    val effort: String? = null,
)

/** The AI's answer to a rules question, with the rules it was given and what it cost. */
@Serializable
data class RulesAnswer(
    val text: String = "",
    val model: String? = null,
    /** How many rules questions are left today after this one. */
    val left: Int? = null,
    val seconds: Double = 0.0,
    val outputTokens: Int? = null,
    val reasoningTokens: Int? = null,
    /** The numbers of the Comprehensive Rules excerpts the answer was given, like "603.6a". */
    val rules: List<String> = emptyList(),
    /** The date the rules excerpts are from; null when the website had no copy of the rules. */
    val effective: String? = null,
    /** The website had no copy of the Comprehensive Rules, so the answer rests on the cards alone. */
    val rulesMissing: Boolean = false,
)

/**
 * What "Upgrades from my cards" asks for (POST /api/app/aiupgrades, since 1.125): which binders to pick upgrades from
 * ([binders] holds binder uids and "unsorted" for cards in no binder; null for every binder), how many swaps, and the
 * owner's wishes.
 */
@Serializable
data class UpgradesRequest(
    val deckId: Long,
    val binders: List<String>?,
    val skipOtherDecks: Boolean = true,
    /** 5, 10 or 15. */
    val swaps: Int = 10,
    val keepBracket: Boolean = true,
    /** What the owner wants, up to 500 characters. */
    val wishes: String = "",
    val provider: String? = null,
    val model: String? = null,
    /** The thinking level: "low", "medium", "high" or "max"; left out of the request when null. */
    val effort: String? = null,
)

/** One swap the AI suggests: the deck card to cut and the card the owner has that goes in. */
@Serializable
data class UpgradeSwap(
    val cut: Cut,
    val add: Add,
    /** Why, in at most twenty words. */
    val reason: String = "",
) {
    /** The deck card to take out, with the roles it counts for (so a client can show the roles line after the swap). */
    @Serializable
    data class Cut(val name: String, val scryfallId: String? = null, val roles: List<String> = emptyList())

    /** The card to put in: a copy the owner has, where it's kept, and the roles it counts for. */
    @Serializable
    data class Add(
        val name: String,
        val card: CardRef? = null,
        /** The binder holding most free copies, in the website's words ("Unsorted" for none). */
        val binder: String = "",
        val free: Int = 0,
        val roles: List<String> = emptyList(),
    )
}

/** The swaps the AI suggests for a deck, with what they cost. */
@Serializable
data class UpgradesAnswer(
    val swaps: List<UpgradeSwap> = emptyList(),
    val model: String? = null,
    /** How many AI suggestions are left today after this one. */
    val left: Int? = null,
    val seconds: Double = 0.0,
    val outputTokens: Int? = null,
    val reasoningTokens: Int? = null,
)

/** What the AI recommendations ask for (POST /api/app/airecs, since 1.125): the deck, the wishes, a price limit and the bracket. */
@Serializable
data class RecsAiRequest(
    val deckId: Long,
    /** What the owner wants, up to 500 characters. */
    val wishes: String = "",
    /** The most a card may cost in the account's currency; null for no limit. */
    val maxPrice: Double? = null,
    val keepBracket: Boolean = true,
    val provider: String? = null,
    val model: String? = null,
    /** The thinking level: "low", "medium", "high" or "max"; left out of the request when null. */
    val effort: String? = null,
)

/** The AI's recommendations for a deck: the recommendations themselves (source "ai", each card with why), with what they cost. */
@Serializable
data class RecsAiAnswer(
    val result: RecResult,
    val model: String? = null,
    /** How many AI suggestions are left today after this one. */
    val left: Int? = null,
    val seconds: Double = 0.0,
    val outputTokens: Int? = null,
    val reasoningTokens: Int? = null,
)

/**
 * The website's AI (since 1.125): writing a deck's primer, answering a rules question, suggesting upgrades from the
 * owner's spare cards and recommending cards, each within the account's daily limits. It needs an MTG Trader account
 * login (Settings → Sync), and the answers that read the deck sync first, so the website has the deck as it is now.
 */
class WebAi(private val sync: SyncManager, private val web: WebAccountClient) {
    private val _status = MutableStateFlow<AiStatus?>(null)

    /** What the website said about its AI when it was last asked; null before that, and when there is no web login. */
    val status: StateFlow<AiStatus?> = _status

    private val _available = MutableStateFlow(false)

    /** Whether the AI can be used: a web login, and the website found a key for the account. Screens hide their AI buttons when false. */
    val available: StateFlow<Boolean> = _available

    /**
     * Asks the website what its AI can do now (the services, the limits, what's left today) and keeps the answer. Null
     * without a web login (the AI's buttons are hidden then); when the website can't be reached the last answer stays.
     */
    suspend fun refreshStatus(): AiStatus? {
        val login = sync.webLogin()
        if (login == null) {
            _status.value = null
            _available.value = false
            return null
        }
        val answer = try {
            web.aiStatus(login)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return _status.value
        }
        _status.value = answer
        _available.value = answer.available
        return answer
    }

    /**
     * The models [provider] offers for [feature] (the account's own service when null), the model the account last wrote
     * that feature with first, and the thinking level it last used.
     */
    suspend fun models(feature: String, provider: String? = null): AiModelList = web.aiModels(login(), feature, provider)

    /** Writes a primer for the deck as it is now: the deck is synced first, so the website has its latest list. */
    suspend fun primer(deckId: Long, options: PrimerAiOptions): PrimerAiAnswer {
        val login = login()
        syncFirst()
        val answer = web.aiPrimer(login, deckId, options)
        _status.value = _status.value?.let { s -> answer.left?.let { s.copy(left = s.left.copy(primer = it)) } ?: s }
        return answer
    }

    /** Answers a rules question about the cards given, with the conversation so far as its history. */
    suspend fun rules(request: RulesRequest): RulesAnswer {
        val login = login()
        val answer = web.aiRules(login, request)
        _status.value = _status.value?.let { s -> answer.left?.let { s.copy(left = s.left.copy(rules = it)) } ?: s }
        return answer
    }

    /**
     * Answers a rules question as the website writes it (since 1.127), so the screen can say what is going on and show
     * the answer while it comes: [onStage] gets each step and [onText] each piece. The answer is the same as [rules]'.
     */
    suspend fun rulesStreamed(request: RulesRequest, onStage: (String) -> Unit, onText: (String) -> Unit): RulesAnswer {
        val login = login()
        val answer = web.aiRulesStream(login, request, onStage, onText)
        _status.value = _status.value?.let { s -> answer.left?.let { s.copy(left = s.left.copy(rules = it)) } ?: s }
        return answer
    }

    /** Suggests swaps for the deck from the owner's spare cards: the deck is synced first. */
    suspend fun upgrades(request: UpgradesRequest): UpgradesAnswer {
        val login = login()
        syncFirst()
        val answer = web.aiUpgrades(login, request)
        _status.value = _status.value?.let { s -> answer.left?.let { s.copy(left = s.left.copy(upgrades = it)) } ?: s }
        return answer
    }

    /** Recommends cards for the deck: the deck is synced first. */
    suspend fun recs(request: RecsAiRequest): RecsAiAnswer {
        val login = login()
        syncFirst()
        val answer = web.aiRecs(login, request)
        _status.value = _status.value?.let { s -> answer.left?.let { s.copy(left = s.left.copy(upgrades = it)) } ?: s }
        return answer
    }

    /** This phone's website login, or the message that it needs one. */
    private fun login(): WebLogin = sync.webLogin() ?: throw SyncException(LOGIN_NEEDED)

    /** Syncs first, so the website has the deck as it is now; throws [SyncException] with the sync's own words when it fails. */
    private suspend fun syncFirst() {
        if (!sync.sync()) throw SyncException(sync.status.value.lastError ?: "Sync first (Settings → Sync), then try again.")
    }

    companion object {
        /** What every AI use says without an MTG Trader account. */
        const val LOGIN_NEEDED = "This needs an MTG Trader account (Settings → Sync)."
    }
}

/**
 * The kept rules chats on the website (since 1.126), with this phone's web login: the account's one list, shared with
 * the website's rules chat and the owner's other phones. Every call answers null without a web login.
 */
class WebRulesChats(private val sync: SyncManager, private val web: WebAccountClient) : RulesChatRemote {
    override suspend fun list(): List<RulesChatSummary>? = sync.webLogin()?.let { web.rulesChatList(it) }

    override suspend fun get(id: String): RulesChat? = sync.webLogin()?.let { web.rulesChat(it, id) }

    override suspend fun save(chats: List<RulesChat>): List<RulesChatSummary>? = sync.webLogin()?.let { web.saveRulesChats(it, chats) }

    override suspend fun delete(id: String): List<RulesChatSummary>? = sync.webLogin()?.let { web.deleteRulesChat(it, id) }
}
