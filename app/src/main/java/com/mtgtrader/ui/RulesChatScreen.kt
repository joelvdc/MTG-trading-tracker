package com.mtgtrader.ui

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mtgtrader.container
import com.mtgtrader.data.AiService
import com.mtgtrader.data.DeckNotes
import com.mtgtrader.data.RulesCard
import com.mtgtrader.data.RulesChat
import com.mtgtrader.data.RulesChatEntry
import com.mtgtrader.data.RulesMessage
import com.mtgtrader.data.RulesRequest
import com.mtgtrader.data.scryfallImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/**
 * Opens a rules chat about one card (since 1.125): its [name] and its Scryfall id, which says which picture a
 * `[[Card]]` link in an answer opens (a card without one is still answered, by its name).
 */
fun NavController.openRulesChat(name: String, scryfallId: String?) {
    val id = scryfallId?.takeIf { it.isNotBlank() }?.let { "&id=" + Uri.encode(it) }.orEmpty()
    navigate("ruleschat?name=" + Uri.encode(name) + id)
}

/** Opens a kept rules chat again (since 1.125), by its [chatId]. */
fun NavController.openKeptRulesChat(chatId: String) = navigate("ruleschat?chat=" + Uri.encode(chatId))

/**
 * Whether a card window offers "Ask a rules question" (since 1.125): a web login, the website found a key for the
 * account, and rules questions are left today. Asks the website what it can do once, when the window opens and that
 * isn't known yet.
 */
@Composable
fun rulesAiOffered(): Boolean {
    val c = LocalContext.current.container
    val status by c.webAi.status.collectAsStateWithLifecycle(null)
    LaunchedEffect(Unit) { if (c.webAi.status.value == null && c.sync.webLogin() != null) c.webAi.refreshStatus() }
    val known = status
    return known != null && known.available && known.limits.rules > 0
}

/**
 * What a rules chat holds while it's open (since 1.125): the chat's id and when it started (so each save replaces the
 * same kept chat), the cards at the table, what was said, the field's text and whether the website is answering.
 */
class RulesChatState {
    /** The chat's id in the kept chats: a kept chat's own, or a new one's. */
    var id by mutableStateOf("")

    /** When the chat was started, in epoch millis. */
    var created by mutableStateOf(0L)

    /** The cards the question is about, with where they are and whose they are. */
    var cards by mutableStateOf<List<RulesCard>>(emptyList())

    /** What was asked and answered, oldest first. */
    var messages by mutableStateOf<List<RulesChatEntry>>(emptyList())

    /** What's going on, as typed: the question, or the follow-up after the first answer. */
    var situation by mutableStateOf("")

    /** The step the website is on while it answers ("cards", "rules", "thinking", "writing"); null when it isn't answering. */
    var stage by mutableStateOf<String?>(null)

    /** The answer as it is written so far (since 1.127), shown under the messages while it comes. */
    var streamed by mutableStateOf("")

    /** When the question was sent, in epoch millis: the line under the spinner counts the seconds from it. */
    var startedAt by mutableStateOf(0L)

    /** The website is answering: a spinner row says what it is doing (and for how long), and Ask waits. */
    var working by mutableStateOf(false)

    /** What the website said when the question didn't go through. */
    var error by mutableStateOf<String?>(null)

    /** Whether an answer has come: the field becomes a follow-up then ("Ask more"). */
    val answered: Boolean get() = messages.any { it.role == "assistant" }
}

/** An answer's footer line: "<model> · <seconds> s · <left> left today", leaving out what the website didn't say. */
internal fun rulesNote(entry: RulesChatEntry): String {
    val said = mutableListOf(entry.model.orEmpty())
    if (entry.seconds > 0) said += rulesSeconds(entry.seconds) + " s"
    entry.left?.let { said += "$it left today" }
    return said.filter { it.isNotBlank() }.joinToString(" · ")
}

/** Seconds as a tenth ("2.4"), without a trailing ".0". */
internal fun rulesSeconds(seconds: Double): String {
    val tenths = (seconds * 10).roundToLong()
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

/** How many seconds an answer has been coming since [startedAt], in whole seconds (0 until it started). */
internal fun rulesWaited(startedAt: Long, now: Long): Long =
    if (startedAt <= 0L) 0L else ((now - startedAt) / 1000).coerceAtLeast(0L)

/**
 * What the website is doing while it answers, in the app's words: the step it is on ("cards", "rules", "thinking",
 * "writing"), and "Thinking…" for anything a newer website says that this app doesn't know yet.
 */
internal fun rulesStageLabel(stage: String?): String = when (stage) {
    "cards" -> "Looking up the cards…"
    "rules" -> "Reading the rules…"
    "writing" -> "Writing…"
    else -> "Thinking…"
}

/**
 * The cards a question was asked about, small, as one line: "Sol Ring · Battlefield · Mine · Arcane Signet · Hand".
 * Where a card is and whose it is are left out when they weren't said.
 */
internal fun rulesCardsLine(cards: List<RulesCard>): String = cards.joinToString(" · ") { c ->
    val zone = RulesCard.ZONES.firstOrNull { it.first == c.zone }?.second?.takeIf { c.zone != "none" }
    val whose = RulesCard.CONTROLLERS.firstOrNull { it.first == c.controller }?.second?.takeIf { c.controller != "none" }
    listOfNotNull(c.name, zone, whose).joinToString(" · ")
}

/**
 * The folded cards area's one line (since 1.137): "1 card: Sol Ring", "3 cards: Sol Ring, Arcane Signet, …" — the
 * count and the names, so a folded chat still says what it is about.
 */
internal fun rulesCardsSummary(cards: List<RulesCard>): String {
    val names = cards.joinToString(", ") { it.name }
    return if (cards.size == 1) "1 card: $names" else "${cards.size} cards: $names"
}

/**
 * A rules chat (since 1.125): the cards at the table and the situation, then the website's AI's answers, written like a
 * primer. Every send passes the cards as they are now and what was said before, so a follow-up needs no repeating. The
 * chat is kept with the account after each answer (since 1.126, shared with the website), so it can be found again.
 */
@Composable
fun RulesChatScreen(nav: NavController, name: String?, scryfallId: String?, chatId: String?) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val state = remember { RulesChatState() }
    var historyOpen by remember { mutableStateOf(false) }
    var picture by remember { mutableStateOf<String?>(null) }
    val kept by c.rulesChats.chats.collectAsStateWithLifecycle()
    val status by c.webAi.status.collectAsStateWithLifecycle(null)
    // The service and the model the website answers with, its last model for rules questions first.
    val picker = rememberAiModelPicker("rules")

    /** Shows [chat], a kept one, in place of what the screen had. */
    fun show(chat: RulesChat) {
        state.id = chat.id
        state.created = chat.created
        state.cards = chat.cards
        state.messages = chat.messages
        state.situation = ""
        state.error = null
    }

    /** Starts a new chat (since 1.129): no messages, a new kept chat, and the card the screen was opened for. */
    fun restart() {
        state.id = c.rulesChats.newId()
        state.created = System.currentTimeMillis()
        state.cards = name?.let { listOf(RulesCard(it, scryfallId?.takeIf { id -> id.isNotBlank() })) }.orEmpty()
        state.messages = emptyList()
        state.situation = ""
        state.error = null
    }

    // The chat the screen was opened for: a kept one by its id (read from the website when this phone only has it
    // listed), or a new one about the card a window asked about.
    LaunchedEffect(chatId, name, scryfallId) {
        val saved = chatId?.let { id -> runCatching { c.rulesChats.open(id) }.getOrNull() ?: c.rulesChats.get(id)?.takeIf { it.full } }
        if (saved != null) {
            show(saved)
            return@LaunchedEffect
        }
        state.id = c.rulesChats.newId()
        state.created = System.currentTimeMillis()
        if (name != null) state.cards = listOf(RulesCard(name, scryfallId?.takeIf { it.isNotBlank() }))
    }
    // What the website can do today, so Ask knows whether any rules questions are left.
    LaunchedEffect(Unit) { if (c.webAi.status.value == null && c.sync.webLogin() != null) c.webAi.refreshStatus() }

    /** Sends the question: the cards as they are now, the situation, and everything said before as its history. */
    fun ask() {
        if (state.working || state.cards.isEmpty()) return
        val question = state.situation.trim()
        val before = state.messages
        state.error = null
        state.working = true
        // The website's steps and the answer as it is written (since 1.127): the screen says what is going on meanwhile.
        state.stage = "cards"
        state.streamed = ""
        state.startedAt = System.currentTimeMillis()
        state.messages = before + RulesChatEntry("user", question, cards = state.cards)
        scope.launch {
            try {
                val answer = c.webAi.rulesStreamed(
                    RulesRequest(
                        cards = state.cards,
                        situation = question,
                        history = before.map { RulesMessage(it.role, it.text) },
                        provider = picker.provider(),
                        model = picker.modelOrNull(),
                        effort = picker.effortOrNull(),
                    ),
                    onStage = { state.stage = it },
                    onText = {
                        state.streamed += it
                        state.stage = "writing"
                    },
                )
                state.messages = state.messages + RulesChatEntry("assistant", answer.text, answer.model, answer.seconds, answer.left)
                state.situation = ""
                state.working = false
                state.stage = null
                state.streamed = ""
                // Kept with the account, so the website and the owner's other phones find it too.
                c.rulesChats.saveAndSend(RulesChat(state.id, state.created, System.currentTimeMillis(), state.cards, state.messages))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The question comes back out of the chat, so a second try isn't a second copy of it.
                state.messages = before
                state.working = false
                state.stage = null
                state.streamed = ""
                state.error = e.message ?: "That didn't work."
            }
        }
    }

    /** A name picked in the "+ Card" search: its first printing's id follows, so a link can open its picture. */
    fun addCard(cardName: String) {
        scope.launch {
            val id = runCatching { c.scryfall.prints(cardName).firstOrNull()?.id }.getOrNull()
            state.cards = state.cards + RulesCard(cardName, id)
        }
    }

    RulesChatContent(
        state = state,
        askEnabled = !state.working && state.cards.isNotEmpty() && (status?.limits?.rules ?: 1) > 0 &&
            (state.situation.isNotBlank() || !state.answered),
        onBack = { nav.safePopBackStack() },
        onHistory = { historyOpen = true },
        onNewChat = ::restart,
        onAsk = ::ask,
        onSituation = { state.situation = it },
        onCard = { i, card -> state.cards = state.cards.toMutableList().also { it[i] = card } },
        onRemoveCard = { i -> state.cards = state.cards.filterIndexed { at, _ -> at != i } },
        onAddCard = ::addCard,
        onOpenCard = { link ->
            picture = state.cards.firstOrNull { DeckNotes.linkMatches(link, it.name) }?.scryfallId
                ?.takeIf { it.length > 2 }?.let { scryfallImage(it) }
        },
        search = { query -> c.scryfall.autocomplete(query) },
        picker = picker,
        onService = { picker.pickService(c.webAi, scope, it) },
    )

    if (historyOpen) {
        var listError by remember { mutableStateOf<String?>(null) }
        // The account's list, from the website (this phone's copy shows while it comes, and without a connection).
        LaunchedEffect(Unit) {
            try {
                c.rulesChats.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                listError = e.message ?: "Couldn't read the kept chats."
            }
        }
        RulesChatsDialog(
            chats = kept,
            error = listError,
            onDismiss = { historyOpen = false },
            onOpen = { chat ->
                scope.launch {
                    try {
                        val full = c.rulesChats.open(chat.id)
                        if (full != null && full.full) {
                            historyOpen = false
                            show(full)
                        } else {
                            listError = "That chat isn't kept any more."
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        listError = e.message ?: "Couldn't open the chat."
                    }
                }
            },
            onDelete = { id ->
                scope.launch {
                    try {
                        c.rulesChats.remove(id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        listError = e.message ?: "Couldn't delete the chat."
                    }
                }
            },
        )
    }
    picture?.let { CardImageDialog(it) { picture = null } }
}

/**
 * The rules chat without the website behind it (a screenshot test draws this): New chat and the kept chats in the top
 * bar, the cards with where they are and whose they are, the field, Ask, and what was said. [search] looks card names
 * up while typing. [picker] is the service and the model the answer comes from; null draws no picker. [now] says the
 * time of day, for the seconds the answer has been coming (a screenshot passes a fixed one). Since 1.137 the cards and
 * the AI choices fold to one line each: [cardsOpenStart] and [pickerOpenStart] fix how they start (a screenshot passes
 * true to draw them unfolded); null lets the screen fold them by itself — the cards once the chat has messages, the
 * choices folded from the start, both folded while the question field has focus.
 */
@Composable
internal fun RulesChatContent(
    state: RulesChatState,
    askEnabled: Boolean,
    onBack: () -> Unit,
    onHistory: () -> Unit,
    onAsk: () -> Unit,
    onNewChat: () -> Unit = {},
    onSituation: (String) -> Unit,
    onCard: (Int, RulesCard) -> Unit,
    onRemoveCard: (Int) -> Unit,
    onAddCard: (String) -> Unit,
    onOpenCard: (String) -> Unit,
    search: suspend (String) -> List<String>,
    picker: AiModelPickerState? = null,
    onService: (AiService) -> Unit = {},
    cardsOpenStart: Boolean? = null,
    pickerOpenStart: Boolean? = null,
    now: () -> Long = System::currentTimeMillis,
) {
    // Since 1.137: the cards and the AI choices fold to one line each, so the messages keep the room on a phone.
    var cardsOpen by remember { mutableStateOf(cardsOpenStart ?: true) }
    var pickerOpen by remember { mutableStateOf(pickerOpenStart ?: false) }
    // The cards fold once the chat has messages (the first answer needs the room) and unfold again when it has none
    // (a new chat); a passed [cardsOpenStart] wins, so a screenshot can draw them open with messages already there.
    LaunchedEffect(state.messages.isNotEmpty()) {
        if (cardsOpenStart == null) cardsOpen = !state.messages.isNotEmpty()
    }
    // The seconds the answer has been coming, counted while the website works so the line under the spinner moves on.
    var waited by remember { mutableStateOf(rulesWaited(state.startedAt, now())) }
    LaunchedEffect(state.working, state.startedAt) {
        waited = rulesWaited(state.startedAt, now())
        while (state.working) {
            delay(1000)
            waited = rulesWaited(state.startedAt, now())
        }
    }
    // What a `[[Card]]` link in an answer means: the chat's card of that name, or nothing when it isn't one of them.
    val cardLink: (String) -> String? = { link -> state.cards.firstOrNull { DeckNotes.linkMatches(link, it.name) }?.name }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Rules question") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    // A new chat, once this one has a question in it (since 1.129).
                    if (state.messages.isNotEmpty()) {
                        IconButton(onClick = onNewChat, enabled = !state.working) { Icon(Icons.Default.Add, "New chat") }
                    }
                    IconButton(onClick = onHistory) { Icon(Icons.Default.History, "Kept chats") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            // The cards at the table, then "+ Card" always in sight under them (since 1.136: it was scrolled away with
            // three cards). Since 1.137 they fold to one line once the chat has messages, so the answer has room.
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!cardsOpen && state.cards.isNotEmpty()) {
                    // Folded (since 1.137): one line with the count and the names; a tap unfolds the cards again.
                    Row(
                        Modifier.fillMaxWidth().clickable { cardsOpen = true }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            rulesCardsSummary(state.cards),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(Icons.Default.ExpandMore, "Show the cards")
                    }
                } else {
                    // Since 1.137 the cards fold away again with the arrow at the end of the "+ Card" row.
                    RulesCardsBlock(state, onCard, onRemoveCard, onAddCard, search, onFold = { cardsOpen = false }.takeIf { state.cards.isNotEmpty() })
                }
            }
            HorizontalDivider()
            val listState = rememberLazyListState()
            // The newest message stays in sight, and with it what the website is writing while it answers. A streamed
            // answer is jumped to the bottom piece by piece instead of rolled there, which would jitter as it comes.
            LaunchedEffect(state.messages.size, state.working, state.streamed.length) {
                if (state.messages.isEmpty()) return@LaunchedEffect
                val extra = (if (state.streamed.isEmpty()) 0 else 1) + (if (state.working) 1 else 0)
                val bottom = (state.messages.size + extra - 1).coerceAtLeast(0)
                if (state.working && state.streamed.isNotEmpty()) listState.scrollToItem(bottom)
                else listState.animateScrollToItem(bottom)
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(state.messages) { entry ->
                    // Each message can be selected with a long press for Android's Copy; card links keep their tap.
                    SelectionContainer {
                        if (entry.role == "assistant") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                PrimerBody(entry.text, cardLink = cardLink, onCard = onOpenCard)
                                Text(rulesNote(entry), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (entry.text.isNotBlank()) RulesText(entry.text, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    rulesCardsLine(entry.cards ?: state.cards),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (state.streamed.isNotEmpty()) {
                    // The answer as it is written (since 1.127), the same way the finished one shows.
                    item { SelectionContainer { PrimerBody(state.streamed, cardLink = cardLink, onCard = onOpenCard) } }
                }
                if (state.working) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.size(16.dp))
                            // What the website is doing, and how long it has been at it: "Thinking… 12 s".
                            Text("${rulesStageLabel(state.stage)} $waited s", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            HorizontalDivider()
            // The question, always in sight under the messages, above the keyboard and the navigation bar.
            Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                // Which service and model the website answers with, above the field so the row keeps its room.
                // Since 1.137: folded to one line while typing, unfolded on a tap.
                picker?.let {
                    FoldingAiModelPicker(
                        it,
                        enabled = !state.working,
                        onService = onService,
                        open = pickerOpen,
                        onOpen = { pickerOpen = it },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    )
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.situation,
                        onValueChange = onSituation,
                        label = { Text(if (state.answered) "Ask more" else "Situation") },
                        enabled = !state.working,
                        minLines = 1,
                        maxLines = 4,
                        modifier = Modifier.weight(1f).onFocusChanged {
                            // Since 1.137: typing folds the cards and the AI choices to one line each, so the
                            // messages keep the room above the keyboard.
                            if (it.isFocused) {
                                cardsOpen = false
                                pickerOpen = false
                            }
                        },
                    )
                    Button(onClick = onAsk, enabled = askEnabled) { Text("Ask") }
                }
                state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

/** One row per card (its name, where it is, whose it is, and a ✕), then "+ Card" and the name search it opens. */
@Composable
private fun RulesCardsBlock(
    state: RulesChatState,
    onCard: (Int, RulesCard) -> Unit,
    onRemoveCard: (Int) -> Unit,
    onAddCard: (String) -> Unit,
    search: suspend (String) -> List<String>,
    onFold: (() -> Unit)? = null,
) {
    var adding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var names by remember { mutableStateOf(emptyList<String>()) }
    // Scryfall's suggestions while typing, a moment after the last letter.
    LaunchedEffect(query) {
        if (query.trim().length < 2) {
            names = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        names = runCatching { search(query.trim()) }.getOrDefault(emptyList()).take(5)
    }
    // The cards scroll in their own room, so many of them leave space for the messages.
    val scroll = rememberScrollState()
    // Since 1.137: a newly added card rolls into sight at the bottom once it is laid out.
    var previousCount by remember { mutableStateOf(state.cards.size) }
    LaunchedEffect(state.cards.size) {
        if (state.cards.size > previousCount) {
            withFrameNanos { } // one frame, so the new card is laid out and the scrollable room has grown
            scroll.animateScrollTo(scroll.maxValue)
        }
        previousCount = state.cards.size
    }
    Column(
        Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.cards.forEachIndexed { i, card ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(card.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { onRemoveCard(i) }, enabled = !state.working) { Icon(Icons.Default.Close, "Remove the card") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DropdownSelector(
                        "Where", card.zone, RulesCard.ZONES.map { it.first },
                        { id -> RulesCard.ZONES.firstOrNull { it.first == id }?.second ?: id },
                        { onCard(i, card.copy(zone = it)) }, Modifier.weight(1f), enabled = !state.working,
                    )
                    DropdownSelector(
                        "Whose", card.controller, RulesCard.CONTROLLERS.map { it.first },
                        { id -> RulesCard.CONTROLLERS.firstOrNull { it.first == id }?.second ?: id },
                        { onCard(i, card.copy(controller = it)) }, Modifier.weight(1f), enabled = !state.working,
                    )
                }
            }
        }
    }
    if (adding) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Card name") },
            singleLine = true,
            enabled = !state.working,
            modifier = Modifier.fillMaxWidth(),
        )
        names.forEach { name ->
            Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clickable {
                    adding = false
                    query = ""
                    names = emptyList()
                    onAddCard(name)
                }.padding(vertical = 6.dp, horizontal = 4.dp),
            )
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { adding = !adding; query = ""; names = emptyList() }, enabled = !state.working) { Text("+ Card") }
        Spacer(Modifier.weight(1f))
        onFold?.let { IconButton(onClick = it) { Icon(Icons.Default.ExpandLess, "Hide the cards") } }
    }
}

/**
 * The account's kept chats, newest first (since 1.126 shared with the website): a filter by card, then each chat's cards
 * and date (tap one to open it again) and a ✕ to delete it everywhere.
 */
@Composable
internal fun RulesChatsDialog(
    chats: List<RulesChat>,
    error: String?,
    onDismiss: () -> Unit,
    onOpen: (RulesChat) -> Unit,
    onDelete: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kept chats") },
        text = { RulesChatsList(chats, error, onOpen, onDelete) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** The kept chats window's inside (a screenshot test draws this): the filter, then the chats it shows. */
@Composable
internal fun RulesChatsList(chats: List<RulesChat>, error: String?, onOpen: (RulesChat) -> Unit, onDelete: (String) -> Unit) {
    var filter by remember { mutableStateOf("") }
    val shown = chats.filter { it.matches(filter) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (chats.isNotEmpty()) {
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                label = { Text("Filter by card") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (shown.isEmpty()) {
            Text(if (chats.isEmpty()) "No kept chats." else "No chats with that card.", style = MaterialTheme.typography.bodyMedium)
        } else {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                shown.forEach { chat ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { onOpen(chat) }.padding(vertical = 6.dp)) {
                            Text(chat.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                Fmt.date(chat.updated),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onDelete(chat.id) }) { Icon(Icons.Default.Close, "Delete the chat") }
                    }
                }
            }
        }
    }
}
