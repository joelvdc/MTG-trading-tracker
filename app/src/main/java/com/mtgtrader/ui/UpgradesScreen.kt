package com.mtgtrader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mtgtrader.container
import com.mtgtrader.data.AiService
import com.mtgtrader.data.Binder
import com.mtgtrader.data.Deck
import com.mtgtrader.data.DeckNotes
import com.mtgtrader.data.DeckRoles
import com.mtgtrader.data.UpgradeSwap
import com.mtgtrader.data.UpgradesAnswer
import com.mtgtrader.data.UpgradesRequest
import com.mtgtrader.data.scryfallImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/** The key of the copies that are in no binder, as the website names them. Since 1.125. */
internal const val UNSORTED_BINDER = "unsorted"

/** The most characters in a wish, as the website takes them. Since 1.125. */
internal const val MAX_WISHES = 500

/** One binder the upgrades may come from, as the screen lists it: its key (the binder's uid, or [UNSORTED_BINDER]) and its name. */
internal data class UpgradeBinder(val key: String, val name: String)

/**
 * What "Upgrades from my cards" holds while it's open (since 1.125): the binders ticked, the switches, the wishes, and
 * what the website answered with the swaps the owner ticked to apply.
 */
internal class UpgradesState {
    /**
     * The binders ticked, by [UpgradeBinder.key]; null until the owner changes them, which is every binder ticked (the
     * deck's own choice is in Settings).
     */
    var ticked by mutableStateOf<Set<String>?>(null)

    var skipOtherDecks by mutableStateOf(true)
    var swaps by mutableStateOf(10)
    var keepBracket by mutableStateOf(true)
    var wishes by mutableStateOf("")

    /** The website is thinking, or the swaps are being applied: the button pressed says so, and nothing else can be asked. */
    var working by mutableStateOf(false)

    /** Whether [working] and [error] are about applying the swaps (the button at the bottom) instead of asking. Since 1.157. */
    var applying by mutableStateOf(false)

    /** What the website said when it couldn't suggest swaps. */
    var error by mutableStateOf<String?>(null)

    /** The last answer, and which of its swaps are ticked, by their place in the answer. */
    var answer by mutableStateOf<UpgradesAnswer?>(null)
    var tickedSwaps by mutableStateOf<Set<Int>>(emptySet())

    /** The swaps ticked to apply. */
    fun chosen(): List<UpgradeSwap> = answer?.swaps.orEmpty().filterIndexed { i, _ -> i in tickedSwaps }
}

/**
 * "Upgrades from my cards" (since 1.125): the website's AI picks swaps for the deck from the copies the owner has spare,
 * binder by binder. The options are the binders, whether to leave out the cards the other decks use, how many swaps, the
 * bracket and the owner's wishes. Its answer shows the deck's roles line with the ticked swaps worked in and, per swap,
 * the card that goes and the card that comes; applying them is one change with one undo (a copy of the deck when it
 * can't be edited here).
 */
@Composable
fun UpgradesScreen(nav: NavController, deckId: Long) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val deck by remember { c.db.deckDao().observe(deckId) }.collectAsStateWithLifecycle(null)
    val rows by remember { c.db.deckDao().observeCards(deckId) }.collectAsStateWithLifecycle(emptyList())
    val binders by remember { c.db.binderDao().observeAll() }.collectAsStateWithLifecycle(emptyList())
    val statCards by remember { c.db.cardInfoDao().observeDeckStats(deckId) }.collectAsStateWithLifecycle(emptyList())
    val cardTags by c.settings.cardTags.collectAsStateWithLifecycle()
    // The website's automatic categories by Scryfall id, so the roles line counts the same as the deck page's.
    var autoCats by remember { mutableStateOf(emptyMap<String, List<String>>()) }
    val cardNames = remember(rows) { rows.associate { it.item.card.scryfallId to it.item.card.name } }
    LaunchedEffect(cardNames) { autoCats = runCatching { c.deckEditor.autoCategories(cardNames) }.getOrDefault(emptyMap<String, List<String>>()) }
    val typeLineById = remember(statCards) { statCards.mapNotNull { s -> s.typeLine?.let { s.scryfallId to it } }.toMap() }
    val roleCounts = remember(rows, cardTags, autoCats, typeLineById) {
        DeckRoles.counts(rows.map { row ->
            val item = row.item
            DeckRoles.RoleCard(
                name = item.card.name,
                types = item.types,
                quantity = item.quantity,
                commander = item.commander,
                maybeboard = item.maybeboard,
                categories = item.categoryList,
                ownTags = cardTags[DeckNotes.nameKey(item.card.name)],
                auto = autoCats[item.card.scryfallId].orEmpty(),
                typeLine = typeLineById[item.card.scryfallId],
            )
        })
    }
    // A binder without a uid (from before a sync) can't be sent to the website, so it isn't offered.
    val choices = remember(binders) {
        binders.filter { it.uid != null }.map { UpgradeBinder(it.uid.orEmpty(), it.name) } + UpgradeBinder(UNSORTED_BINDER, Binder.UNSORTED_NAME)
    }
    val state = remember(deckId) {
        UpgradesState().also { s -> s.ticked = c.settings.upgradesBinders(deckId)?.split(',')?.filter { it.isNotBlank() }?.toSet() }
    }
    // The service and the model the website writes the suggestions with (recommendations share the same feature).
    val picker = rememberAiModelPicker("upgrades")
    val images = remember(rows, state.answer) {
        val found = rows.map { it.item.card.name to it.item.card.imageUrl } +
            state.answer?.swaps.orEmpty().flatMap { s ->
                listOf(
                    s.cut.name to s.cut.scryfallId?.takeIf { it.length > 1 }?.let { scryfallImage(it) },
                    s.add.name to s.add.card?.imageUrl,
                )
            }
        found.mapNotNull { (name, url) -> url?.let { name to it } }.toMap()
    }
    val applyLabel = if (deck?.let { c.deckEditor.canEdit(it) } == true) "Apply ticked" else "Copy as new deck"

    /** Saves the ticked binders for the next time this deck's upgrades open. */
    fun pickBinder(key: String) {
        val all = choices.map { it.key }.toSet()
        val now = state.ticked ?: all
        val next = if (key in now) now - key else now + key
        state.ticked = next
        c.settings.setUpgradesBinders(deckId, next.joinToString(","))
    }

    /** Asks the website for swaps: only the ticked binders, or every binder when all of them are ticked. */
    fun ask() {
        val all = choices.map { it.key }.toSet()
        val ticked = state.ticked ?: all
        state.applying = false
        state.working = true
        state.error = null
        scope.launch {
            try {
                val answer = c.webAi.upgrades(
                    UpgradesRequest(
                        deckId = deckId,
                        binders = if (ticked.containsAll(all)) null else ticked.toList(),
                        skipOtherDecks = state.skipOtherDecks,
                        swaps = state.swaps,
                        keepBracket = state.keepBracket,
                        wishes = state.wishes.trim(),
                        provider = picker.provider(),
                        model = picker.modelOrNull(),
                        effort = picker.effortOrNull(),
                    ),
                )
                state.answer = answer
                state.tickedSwaps = answer.swaps.indices.toSet()
                state.working = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.working = false
                state.error = e.message ?: "That didn't work."
            }
        }
    }

    /**
     * Applies the ticked swaps as one change, with an Undo in the snackbar, then back to the deck; a deck that can't be
     * edited here gets a local copy called "<name> (upgrades)" with the swaps in it, which opens instead.
     */
    fun applySwaps(d: Deck) {
        val swaps = state.chosen().mapNotNull { s -> s.add.card?.let { s.cut.name to it } }
        if (swaps.isEmpty()) return
        state.applying = true
        state.working = true
        state.error = null
        scope.launch {
            try {
                if (c.deckEditor.canEdit(d)) {
                    val undo = c.deckEditor.swap(deckId, swaps)
                    state.working = false
                    if (snackbar.showUndo("${swaps.size} swaps applied")) undo()
                    nav.safePopBackStack()
                } else {
                    val copy = c.deckEditor.copyOf(deckId, "${d.name} (upgrades)")
                    c.deckEditor.swap(copy, swaps)
                    state.working = false
                    nav.navigate("deck/$copy") { popUpTo("deck/{id}") { inclusive = true } }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.working = false
                state.error = e.message ?: "That didn't work."
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Upgrades from my cards")
                        deck?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                },
                navigationIcon = { IconButton(onClick = { nav.safePopBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        val d = deck
        if (d == null) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        UpgradesContent(
            state = state,
            binders = choices,
            roleLine = if (state.answer == null) null else roleCountLine(roleCounts, state.chosen()),
            images = images,
            applyLabel = applyLabel,
            onAsk = ::ask,
            onApply = { applySwaps(d) },
            onToggleBinder = ::pickBinder,
            onToggleSwap = { i -> state.tickedSwaps = if (i in state.tickedSwaps) state.tickedSwaps - i else state.tickedSwaps + i },
            onSkipOtherDecks = { state.skipOtherDecks = it },
            onSwaps = { state.swaps = it },
            onKeepBracket = { state.keepBracket = it },
            onWishes = { state.wishes = it },
            picker = picker,
            onService = { picker.pickService(c.webAi, scope, it) },
            modifier = Modifier.padding(pad),
        )
    }
}

/**
 * The "Upgrades from my cards" page itself, without the website behind it (a screenshot test draws this): its options,
 * the website's answer with a tick per swap, and the button that applies them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UpgradesContent(
    state: UpgradesState,
    binders: List<UpgradeBinder>,
    /** The deck's roles with the ticked swaps worked in, once there is an answer. */
    roleLine: String?,
    /** Card name → its picture, for the cards a tap shows. */
    images: Map<String, String>,
    applyLabel: String,
    onAsk: () -> Unit,
    onApply: () -> Unit,
    onToggleBinder: (String) -> Unit,
    onToggleSwap: (Int) -> Unit,
    onSkipOtherDecks: (Boolean) -> Unit,
    onSwaps: (Int) -> Unit,
    onKeepBracket: (Boolean) -> Unit,
    onWishes: (String) -> Unit,
    /** The service and the model the website writes with; null draws no picker (the screenshot test). */
    picker: AiModelPickerState? = null,
    onService: (AiService) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var zoom by remember { mutableStateOf<String?>(null) }
    val all = remember(binders) { binders.map { it.key }.toSet() }
    val ticked = state.ticked ?: all
    val answer = state.answer
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Binders", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            binders.forEach { binder ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(enabled = !state.working) { onToggleBinder(binder.key) },
                ) {
                    Checkbox(
                        checked = binder.key in ticked,
                        onCheckedChange = { onToggleBinder(binder.key) },
                        enabled = !state.working,
                    )
                    Text(binder.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        UpgradesSwitch("Skip cards used in other decks", state.skipOtherDecks, !state.working, onSkipOtherDecks)
        Text("Swaps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(5, 10, 15).forEach { n ->
                FilterChip(selected = state.swaps == n, onClick = { onSwaps(n) }, label = { Text("$n") }, enabled = !state.working)
            }
        }
        UpgradesSwitch("Keep the bracket", state.keepBracket, !state.working, onKeepBracket)
        OutlinedTextField(
            value = state.wishes,
            onValueChange = { onWishes(it.take(MAX_WISHES)) },
            label = { Text("Wishes") },
            minLines = 1,
            maxLines = 3,
            enabled = !state.working,
            modifier = Modifier.fillMaxWidth(),
        )
        picker?.let { AiModelPicker(it, enabled = !state.working, onService = onService) }
        Button(onClick = onAsk, enabled = !state.working && ticked.isNotEmpty()) {
            BusyLabel(state.working && !state.applying, "Thinking…", if (answer == null) "Ask" else "Ask again")
        }
        state.error?.takeIf { !state.applying }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (answer != null) {
            roleLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            answer.swaps.forEachIndexed { i, swap ->
                UpgradeRow(
                    swap = swap,
                    ticked = i in state.tickedSwaps,
                    enabled = !state.working,
                    image = { name -> images[name] },
                    onToggle = { onToggleSwap(i) },
                    onOpen = { url -> zoom = url },
                )
            }
            if (answer.swaps.isNotEmpty()) {
                Text(aiNote(answer.model, answer.seconds, answer.left), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onApply, enabled = !state.working && state.tickedSwaps.isNotEmpty()) {
                    BusyLabel(state.working && state.applying, "Applying…", applyLabel)
                }
                state.error?.takeIf { state.applying }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    zoom?.let { url -> CardImageDialog(url) { zoom = null } }
}

/** A switch with its words before it; tapping either flips it. */
@Composable
private fun UpgradesSwitch(label: String, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange, enabled = enabled)
    }
}

/** One swap: its tick, the card that goes, the card that comes with its binder, and why. A tap on a name shows its picture. */
@Composable
private fun UpgradeRow(
    swap: UpgradeSwap,
    ticked: Boolean,
    enabled: Boolean,
    image: (String) -> String?,
    onToggle: () -> Unit,
    onOpen: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Checkbox(checked = ticked, onCheckedChange = { onToggle() }, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(
                "\u2212 " + swap.cut.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(enabled = image(swap.cut.name) != null) { image(swap.cut.name)?.let(onOpen) },
            )
            Text(
                "+ " + swap.add.name + if (swap.add.binder.isNotBlank()) " · ${swap.add.binder}" else "",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(enabled = image(swap.add.name) != null) { image(swap.add.name)?.let(onOpen) },
            )
            Text(swap.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The deck's roles line with [applied] worked in: "<role> <count>" joined with " · ", as the deck page's line counts them. */
internal fun roleCountLine(counts: List<DeckRoles.RoleCount>, applied: List<UpgradeSwap>): String {
    val byRole = LinkedHashMap<String, Int>()
    counts.forEach { byRole[it.role] = it.count }
    for (swap in applied) {
        swap.cut.roles.forEach { role -> byRole[role] = (byRole[role] ?: 0) - 1 }
        swap.add.roles.forEach { role -> byRole[role] = (byRole[role] ?: 0) + 1 }
    }
    return byRole.entries.joinToString(" \u00b7 ") { (role, n) -> "$role " + n.coerceAtLeast(0) }
}

/** "<model> · <seconds> s · <left> left today", leaving out what the website didn't say. Since 1.125. */
internal fun aiNote(model: String?, seconds: Double, left: Int?): String {
    val said = mutableListOf(model.orEmpty())
    if (seconds > 0) said += aiSecondsText(seconds) + " s"
    left?.let { said += "$it left today" }
    return said.filter { it.isNotBlank() }.joinToString(" \u00b7 ")
}

/** Seconds as a tenth ("12.4"), without a trailing ".0". */
private fun aiSecondsText(seconds: Double): String {
    val tenths = (seconds * 10).roundToLong()
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}
