package com.mtgtrader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.mtgtrader.container
import com.mtgtrader.data.Deck
import com.mtgtrader.data.FriendDeck
import com.mtgtrader.data.GameRecord
import com.mtgtrader.data.GameSeat
import com.mtgtrader.data.GameStats
import com.mtgtrader.data.GameStore
import com.mtgtrader.data.GuestCommander
import com.mtgtrader.data.Games
import com.mtgtrader.data.LiveGame
import com.mtgtrader.data.LiveGames
import com.mtgtrader.data.LiveSeat
import com.mtgtrader.data.LogEntry
import com.mtgtrader.data.Player
import com.mtgtrader.data.SeatChoice
import com.mtgtrader.data.TableSetup
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val setupJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** A seat's deck, as the app knows it: one of the owner's decks or a friend's deck. */
internal data class SeatDeck(val name: String, val commander: String, val partner: String?, val scryfallId: String?, val colorIdentity: String, val artUrl: String?, val bracket: Int?, val power: Double?)

internal fun seatDeck(choice: SeatChoice, decks: List<Deck>, friendDecks: List<FriendDeck>): SeatDeck? {
    choice.deckId?.let { id ->
        val d = decks.firstOrNull { it.archidektId == id } ?: return null
        val names = d.commanders.split(" & ").map { it.trim() }.filter { it.isNotEmpty() }
        return SeatDeck(
            d.name, names.firstOrNull().orEmpty(), names.getOrNull(1), d.commanderScryfallId, d.colorIdentity,
            GameStore.artCrop(d.commanderScryfallId) ?: d.artUrl, d.bracket, null,
        )
    }
    choice.friendDeckUid?.let { uid ->
        val f = friendDecks.firstOrNull { it.uid == uid } ?: return null
        return SeatDeck(f.name, f.commander, f.partner, f.scryfallId, f.colorIdentity, GameStore.artCrop(f.scryfallId), null, null)
    }
    // A guest's commander (since 1.58): like a deck without a name.
    choice.guest?.takeIf { choice.playerUid == null }?.let { gc ->
        return SeatDeck("", gc.commander, gc.partner, gc.scryfallId, gc.colorIdentity, GameStore.artCrop(gc.scryfallId), null, null)
    }
    return null
}

/** The setup's choice for a seat as it is in the game (a guest keeps their commander, since 1.58). */
internal fun seatChoiceOf(s: LiveSeat) = SeatChoice(
    s.playerUid, s.name, s.me, s.deckId, s.friendDeckUid, s.artUrl, s.colour,
    guest = guestOf(s.playerUid, s.deckId, s.friendDeckUid, s.commander, s.scryfallId, s.partner, s.colorIdentity),
    partners = s.partners, picture = s.picture, contrast = s.contrast,
)

/** The commander of a guest without a deck, if they played one. */
internal fun guestOf(playerUid: String?, deckId: Long?, friendDeckUid: String?, commander: String, scryfallId: String?, partner: String?, colorIdentity: String) =
    if (playerUid != null || deckId != null || friendDeckUid != null || commander.isBlank()) null
    else GuestCommander(commander, scryfallId, partner, colorIdentity)

/** A recorded seat as a setup choice (since 1.58, to change a past game's player or deck). */
internal fun seatChoiceOf(s: GameSeat): SeatChoice {
    val names = s.commander.split(" & ")
    return SeatChoice(
        s.playerUid, s.name, s.me, s.deckId, s.friendDeckUid,
        guest = guestOf(s.playerUid, s.deckId, s.friendDeckUid, names.first(), s.scryfallId, names.getOrNull(1), s.colorIdentity),
    )
}

/**
 * [old] with the player and deck of [ch], playing [d] (since 1.58, changing a past game): how it went stays. The
 * same deck keeps its scores from the day; another deck brings its bracket and power level of today.
 */
internal fun changeSeat(old: GameSeat, ch: SeatChoice, d: SeatDeck?): GameSeat {
    val new = gameSeatOf(old.seat, ch, d)
    val player = old.copy(playerUid = new.playerUid, name = new.name, me = new.me)
    return if (GameStats.deckKey(new) == GameStats.deckKey(old)) player
    else player.copy(
        deckId = new.deckId, friendDeckUid = new.friendDeckUid, deckName = new.deckName, commander = new.commander,
        scryfallId = new.scryfallId, colorIdentity = new.colorIdentity, bracket = new.bracket, power = new.power,
    )
}

/** A recorded game's seat for [ch] in seat [i], playing [d]: as a game added by hand records it, and (since 1.58) a past game changed. */
internal fun gameSeatOf(i: Int, ch: SeatChoice, d: SeatDeck?) = GameSeat(
    seat = i, playerUid = ch.playerUid, name = ch.name.ifBlank { "Player ${i + 1}" }, me = ch.me, deckId = ch.deckId,
    friendDeckUid = ch.friendDeckUid, deckName = d?.name.orEmpty(), commander = listOfNotNull(d?.commander?.ifBlank { null }, d?.partner).joinToString(" & "),
    scryfallId = d?.scryfallId, colorIdentity = d?.colorIdentity.orEmpty(), bracket = d?.bracket, power = d?.power,
)

/** A new table with [seats], the starting life of the last game and the game settings last used (since 1.48). */
internal fun newTable(settings: com.mtgtrader.data.Settings, last: TableSetup?, seats: List<SeatChoice>) = TableSetup(
    seats = seats, startingLife = last?.startingLife ?: 40,
    commanderDamage = settings.trackerFlag("trackerCommanderDamage").value, turnsOn = settings.trackerTurns.value, clock = settings.trackerClock.value,
    cmdLifeLoss = settings.trackerFlag("trackerCmdLifeLoss").value, whenDown = settings.trackerWhenDown.value.key,
    ends = settings.trackerFlag("trackerEnds").value, logOn = settings.trackerFlag("trackerLog").value,
)

/** Seats [a] and [b] of a table setup trade places (since 1.72); the player picked to start keeps starting. */
internal fun swapSeats(t: TableSetup, a: Int, b: Int): TableSetup {
    if (a == b || a !in t.seats.indices || b !in t.seats.indices) return t
    val l = t.seats.toMutableList()
    l[a] = t.seats[b]; l[b] = t.seats[a]
    return t.copy(seats = l, firstSeat = t.firstSeat?.let { when (it) { a -> b; b -> a; else -> it } })
}

/** The game that starts from a table setup: everyone at the starting life, a background and colour each, the first player. */
internal fun startGame(setup: TableSetup, decks: List<Deck>, friendDecks: List<FriendDeck>, randomArt: List<String>, now: Long, first: Int): LiveGame {
    var spare = randomArt
    val used = setup.seats.mapNotNull { it.colour }.toMutableSet()
    val seats = setup.seats.mapIndexed { i, ch ->
        val d = seatDeck(ch, decks, friendDecks)
        val art = d?.artUrl ?: ch.artUrl ?: spare.firstOrNull()?.also { spare = spare.drop(1) }
        // The seat's own colour (as the New game screen shows it), unless another seat picked it.
        val colour = ch.colour ?: (listOf(i % LiveGames.PALETTE.size) + LiveGames.PALETTE.indices).first { it !in used }.also { used += it }
        LiveSeat(
            seat = i, playerUid = ch.playerUid, name = ch.name.ifBlank { "Player ${i + 1}" }, me = ch.me,
            deckId = ch.deckId, friendDeckUid = ch.friendDeckUid, deckName = d?.name.orEmpty(), commander = d?.commander.orEmpty(),
            scryfallId = d?.scryfallId, partner = d?.partner, colorIdentity = d?.colorIdentity.orEmpty(), bracket = d?.bracket, power = d?.power,
            artUrl = art, colour = colour, life = setup.startingLife, partners = ch.partners, picture = ch.picture, contrast = ch.contrast,
        )
    }
    return LiveGame(
        uid = UUID.randomUUID().toString(), startedAt = now, startingLife = setup.startingLife, commanderDamage = setup.commanderDamage,
        turnsOn = setup.turnsOn, clock = setup.clock, counters = setup.counters.filter { it.startsWith(LiveGames.CUSTOM) }, seats = seats,
        firstSeat = first, active = first, cmdLifeLoss = setup.cmdLifeLoss, whenDown = setup.whenDown, ends = setup.ends && seats.size in setOf(4, 6),
        logOn = setup.logOn, log = if (setup.logOn) listOf(LogEntry(0, first, "start")) else emptyList(),
    )
}

/** The table setup a game in progress stands for: its seats as they are now, and its settings (for a rematch). */
internal fun setupOf(g: LiveGame, firstSeat: Int?): TableSetup = TableSetup(
    seats = g.seats.map { seatChoiceOf(it) },
    startingLife = g.startingLife, commanderDamage = g.commanderDamage, turnsOn = g.turnsOn, clock = g.clock,
    counters = g.counters, firstSeat = firstSeat?.takeIf { it < g.seats.size }, cmdLifeLoss = g.cmdLifeLoss, whenDown = g.whenDown,
    ends = g.ends, logOn = g.logOn,
)

/** [seat] with another player or deck, picked during the game (since 1.48); their damage, counters and life stay. */
internal fun reseat(g: LiveGame, seat: Int, ch: SeatChoice, d: SeatDeck?): LiveGame = g.copy(
    seats = g.seats.map { s ->
        if (s.seat != seat) s else s.copy(
            playerUid = ch.playerUid, name = ch.name.ifBlank { "Player ${seat + 1}" }, me = ch.me, deckId = ch.deckId, friendDeckUid = ch.friendDeckUid,
            deckName = d?.name.orEmpty(), commander = d?.commander.orEmpty(), scryfallId = d?.scryfallId, partner = d?.partner,
            colorIdentity = d?.colorIdentity.orEmpty(), bracket = d?.bracket, power = d?.power, artUrl = d?.artUrl ?: ch.artUrl ?: s.artUrl,
            partners = null,
        )
    },
)

/**
 * New game (since 1.47): players, who sits where and plays which deck, and who starts; since 1.48 the game's own
 * settings (starting life, turns, counters…) are set in the game. A rematch starts from the last table. With
 * [addPast], it records a game played without the tracker.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameSetupScreen(nav: NavController, rematch: Boolean, addPast: Boolean = false) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val players by c.games.players.collectAsStateWithLifecycle(emptyList())
    val friendDecks by c.games.friendDecks.collectAsStateWithLifecycle(emptyList())
    val decks by remember { c.db.deckDao().observeAll() }.collectAsStateWithLifecycle(emptyList())
    val ownUser by c.settings.ownArchidektUser.collectAsStateWithLifecycle()
    val pictures by c.settings.trackerPictures.collectAsStateWithLifecycle()
    val tableView by c.settings.trackerTableView.collectAsStateWithLifecycle()
    var setupText by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        c.games.refreshArt()
        if (setupText == null) {
            val me = c.games.me()
            val last = c.games.lastTable
            val start = if (rematch && last != null) last else newTable(c.settings, last, listOf(SeatChoice(me.uid, me.name, me = true)) + (2..4).map { SeatChoice(name = "Player $it") })
            setupText = setupJson.encodeToString(TableSetup.serializer(), start)
        }
    }
    val setup = setupText?.let { setupJson.decodeFromString(TableSetup.serializer(), it) }
    fun change(f: (TableSetup) -> TableSetup) {
        setup?.let { setupText = setupJson.encodeToString(TableSetup.serializer(), f(it)) }
    }
    var picking by remember { mutableStateOf<Int?>(null) }
    var askRunning by remember { mutableStateOf(false) }
    var pastDate by rememberSaveable { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var pastMinutes by rememberSaveable { mutableStateOf("") }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(if (addPast) "Add a past game" else "New game") },
                navigationIcon = { IconButton(onClick = { nav.safePopBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        val s = setup ?: return@Scaffold
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Players")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                (2..6).forEach { n ->
                    SegmentedButton(s.seats.size == n, {
                        change { t ->
                            val seats = if (n <= t.seats.size) t.seats.take(n) else t.seats + (t.seats.size + 1..n).map { SeatChoice(name = "Player $it") }
                            t.copy(seats = seats, firstSeat = t.firstSeat?.takeIf { it < n })
                        }
                    }, SegmentedButtonDefaults.itemShape(n - 2, 5), icon = {}) { Text("$n") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("Seats", Modifier.weight(1f))
                TableViewButton(tableView, MaterialTheme.colorScheme.onSurfaceVariant) { c.settings.setTrackerTableView(it) }
            }
            SeatTable(
                seats = s.seats.mapIndexed { i, ch ->
                    val d = seatDeck(ch, decks, friendDecks)
                    TableSeat(
                        name = ch.name.ifBlank { "Player ${i + 1}" } + if (ch.me) " (you)" else "",
                        deck = d?.let { listOf(it.name, listOfNotNull(it.commander, it.partner).joinToString(" & ")).filter { x -> x.isNotBlank() }.distinct().joinToString(" · ") } ?: "No deck picked",
                        artUrl = d?.artUrl ?: ch.artUrl,
                        colour = ch.colour ?: i,
                    )
                },
                ends = s.ends,
                view = tableView,
                onTap = { picking = it },
                onSwap = { a, b -> change { swapSeats(it, a, b) } },
            )
            Text(
                "Tap to change, hold and drag to swap",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!addPast) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Who starts", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    FilterChip(s.firstSeat == null, { change { it.copy(firstSeat = null) } }, label = { Text("Random") }, leadingIcon = { Icon(Icons.Default.Shuffle, null, Modifier.size(16.dp)) })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.seats.forEachIndexed { i, ch -> FilterChip(s.firstSeat == i, { change { it.copy(firstSeat = i) } }, label = { Text(ch.name.ifBlank { "Player ${i + 1}" }) }) }
                }
                if (pictures && s.seats.any { seatDeck(it, decks, friendDecks)?.artUrl == null && it.artUrl == null } && c.games.storedArt().isEmpty()) {
                    Text(
                        "Players without a commander get a random commander's picture; none are stored yet (the app fetches them when online), so this game uses plain colours.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                fun begin() {
                    val now = System.currentTimeMillis()
                    val first = s.firstSeat ?: s.seats.indices.random()
                    val except = s.seats.mapNotNull { it.artUrl }.toSet()
                    val art = c.games.randomArt(s.seats.size, except).map { it.url }
                    val game = startGame(s, decks, friendDecks, art, now, first)
                    c.games.start(game, s)
                    nav.navigate("games/play") { popUpTo("games") }
                }
                // A game in progress is never replaced without asking (since 1.151).
                if (askRunning) RunningGameDialog(
                    onDismiss = { askRunning = false },
                    onPause = { askRunning = false; scope.launch { c.games.pauseAndLeave(); withContext(Dispatchers.Main) { begin() } } },
                    onDrop = { askRunning = false; begin() },
                )
                Button(
                    onClick = { if (c.games.live.value?.let { !untouched(it) } == true) askRunning = true else begin() },
                    modifier = Modifier.fillMaxWidth().height(52.dp).padding(bottom = 0.dp),
                ) { Text("Start the game") }
            } else {
                HorizontalDivider()
                OutlinedTextField(pastDate, { pastDate = it }, label = { Text("Date (year-month-day)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    pastMinutes, { pastMinutes = it.filter(Char::isDigit) }, label = { Text("How long, in minutes") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        val at = runCatching { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse("$pastDate 20:00")!!.time }.getOrNull()
                        if (at == null) {
                            scope.launch { snackbar.showSnackbar("Write the date as year-month-day, e.g. 2026-10-17") }
                            return@Button
                        }
                        val ms = (pastMinutes.toLongOrNull() ?: 0) * 60_000
                        val seats = s.seats.mapIndexed { i, ch -> gameSeatOf(i, ch, seatDeck(ch, decks, friendDecks)) }
                        val uid = UUID.randomUUID().toString()
                        scope.launch {
                            c.games.saveGame(GameRecord(startedAt = at, endedAt = at + ms, durationMs = ms, manual = true, seats = Games.encodeSeats(seats), uid = uid))
                            nav.navigate("games/game/$uid?fresh=true") { popUpTo("games") }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Next: who won") }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    picking?.let { i ->
        val s = setup ?: return@let
        SeatPickerSheet(
            seatIndex = i,
            choice = s.seats[i],
            taken = s.seats.filterIndexed { j, _ -> j != i }.mapNotNull { it.playerUid }.toSet(),
            takenDecks = s.seats.filterIndexed { j, _ -> j != i }.mapNotNull { it.deckId }.toSet(),
            players = players,
            decks = decks.filter { it.isActive(ownUser) },
            friendDecks = friendDecks,
            pictures = pictures,
            onDismiss = { picking = null },
        ) { new -> change { t -> t.copy(seats = t.seats.mapIndexed { j, ch -> if (j == i) new else ch }) } }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.titleSmall, modifier = modifier.padding(top = 4.dp))

/** A seat's picture: the commander's art, or the panel's colour. */
@Composable
internal fun SeatPicture(url: String?, colour: Int, size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(seatBrush(colour))) {
        if (url != null) AsyncImage(url, null, Modifier.size(size), contentScale = ContentScale.Crop)
    }
}

/** Starting a game while another is in progress: pause that one (it goes with the paused games) or drop it. Since 1.151. */
@Composable
internal fun RunningGameDialog(onDismiss: () -> Unit, onPause: () -> Unit, onDrop: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("A game is in progress") },
    text = { Text("Pause it to continue it later, or drop it without saving.") },
    confirmButton = { TextButton(onClick = onPause) { Text("Pause it and start") } },
    dismissButton = {
        Row {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            TextButton(onClick = onDrop) { Text("Drop it", color = MaterialTheme.colorScheme.error) }
        }
    },
)

/** Who sits in a seat and which deck they play; friends and their decks can be added here. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun SeatPickerSheet(
    seatIndex: Int,
    choice: SeatChoice,
    taken: Set<String>,
    /** The owner's decks other seats play (a deck is at one seat only). */
    takenDecks: Set<Long>,
    players: List<Player>,
    decks: List<Deck>,
    friendDecks: List<FriendDeck>,
    pictures: Boolean,
    onDismiss: () -> Unit,
    /** The colour and background choices; in a game they're on the player's own sheet instead. */
    showLook: Boolean = true,
    onChange: (SeatChoice) -> Unit,
) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    var newPlayer by remember { mutableStateOf(false) }
    var newDeck by remember { mutableStateOf(false) }
    var guestCommander by remember { mutableStateOf(false) }
    @Composable
    fun deckRow(selected: Boolean, title: String, sub: String, art: String?, enabled: Boolean = true, onClick: () -> Unit) = ListItem(
        headlineContent = { Text(title, fontWeight = if (selected) FontWeight.Bold else null, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = { SeatPicture(art, seatIndex, 40.dp) },
        colors = ListItemDefaults.colors(containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).alpha(if (enabled) 1f else 0.4f).clickable(enabled = enabled, onClick = onClick),
    )
    val sortedDecks = remember(decks) { decks.sortedBy { it.name.lowercase() } }
    val theirDecks = remember(friendDecks, choice.playerUid) { friendDecks.filter { it.playerUid == choice.playerUid } }
    // Open at full height (since 1.130): at half height a scroll first dragged the sheet itself, and the list now only
    // builds the rows on screen, so long deck lists scroll smoothly.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(
            Modifier.navigationBarsPadding().heightIn(max = menuMaxHeight()),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            item(key = "head") {
                Column {
                    Text("Seat ${seatIndex + 1}", style = MaterialTheme.typography.titleLarge)
                    Text("Player", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        players.filter { it.uid != null && (it.uid !in taken || it.uid == choice.playerUid) }.forEach { p ->
                            FilterChip(choice.playerUid == p.uid, {
                                onChange(SeatChoice(p.uid, p.name, me = p.me, artUrl = choice.artUrl, colour = choice.colour))
                            }, label = { Text(p.name + if (p.me) " (you)" else "") }, leadingIcon = { Icon(Icons.Default.Person, null, Modifier.size(16.dp)) })
                        }
                        FilterChip(choice.playerUid == null, { onChange(SeatChoice(name = "Player ${seatIndex + 1}", artUrl = choice.artUrl, colour = choice.colour)) }, label = { Text("Guest") })
                        FilterChip(false, { newPlayer = true }, label = { Text("+ New player") })
                    }
                    Text("Deck", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                }
            }
            /** The owner's decks; one another seat plays is greyed out (since 1.82 friends and guests can borrow them). */
            fun LazyListScope.ownDecks() = items(sortedDecks, key = { "own" + it.archidektId }) { d ->
                val busy = d.archidektId in takenDecks && choice.deckId != d.archidektId
                deckRow(choice.deckId == d.archidektId, d.name, if (busy) "Played by another seat" else d.commanders.ifBlank { "No commander" }, GameStore.artCrop(d.commanderScryfallId) ?: d.artUrl, enabled = !busy) {
                    onChange(choice.copy(deckId = d.archidektId, friendDeckUid = null, guest = null, partners = null)); onDismiss()
                }
            }
            fun LazyListScope.lentDecks() {
                if (decks.isEmpty()) return
                item(key = "lent") { Text("Your decks (lent)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                ownDecks()
            }
            if (choice.me) {
                ownDecks()
                if (decks.isEmpty()) item(key = "none") { Text("No decks yet", style = MaterialTheme.typography.bodySmall) }
            } else if (choice.playerUid != null) {
                items(theirDecks, key = { "friend" + it.uid }) { f ->
                    deckRow(choice.friendDeckUid == f.uid, f.name, listOfNotNull(f.commander, f.partner).joinToString(" & "), GameStore.artCrop(f.scryfallId)) {
                        onChange(choice.copy(friendDeckUid = f.uid, deckId = null, guest = null, partners = null)); onDismiss()
                    }
                }
                item(key = "newDeck") {
                    TextButton(onClick = { newDeck = true }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("New deck for ${choice.name}") }
                }
                lentDecks()
            } else {
                item(key = "guest") {
                    Column {
                        // A guest picks just a commander (since 1.58); the stats count it like a deck.
                        choice.guest?.let { gc ->
                            deckRow(true, listOfNotNull(gc.commander, gc.partner).joinToString(" & "), "Commander", GameStore.artCrop(gc.scryfallId)) { guestCommander = true }
                        }
                        TextButton(onClick = { guestCommander = true }) {
                            Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text(if (choice.guest == null) "Pick a commander" else "Another commander")
                        }
                    }
                }
                lentDecks()
            }
            item(key = "tail") {
                Column {
                    if (choice.deckId != null || choice.friendDeckUid != null || choice.guest != null) {
                        TextButton(onClick = { onChange(choice.copy(deckId = null, friendDeckUid = null, guest = null, partners = null)) }) { Text(if (choice.guest != null) "No commander" else "No deck") }
                    }
                    if (showLook && !pictures) {
                        Text("Colour", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LiveGames.PALETTE.indices.forEach { i ->
                                val on = (choice.colour ?: seatIndex) == i
                                Box(
                                    Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(LiveGames.PALETTE[i]))
                                        .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(10.dp)) else Modifier)
                                        .clickable { onChange(choice.copy(colour = i)) },
                                )
                            }
                        }
                    }
                    if (showLook && pictures && seatDeck(choice, decks, friendDecks)?.artUrl == null) {
                        Text("Background", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SeatPicture(choice.artUrl, seatIndex, 56.dp)
                            Text(
                                if (choice.artUrl == null) "A random commander's picture" else "Picked for this seat",
                                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 10.dp),
                            )
                            TextButton(onClick = {
                                c.games.randomArt(1, setOfNotNull(choice.artUrl)).firstOrNull()?.let { onChange(choice.copy(artUrl = it.url)) }
                            }) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(4.dp)); Text("Another") }
                        }
                    }
                }
            }
        }
    }
    if (newPlayer) {
        TextInputDialog("New player", "Name", "", "Add", onDismiss = { newPlayer = false }) { name ->
            newPlayer = false
            scope.launch {
                val p = c.games.addPlayer(name)
                onChange(SeatChoice(p.uid, p.name, artUrl = choice.artUrl, colour = choice.colour))
            }
        }
    }
    if (guestCommander) {
        GuestCommanderDialog(choice.name, choice.guest, onDismiss = { guestCommander = false }) { commander, partner ->
            guestCommander = false
            scope.launch {
                onChange(choice.copy(deckId = null, friendDeckUid = null, guest = c.games.guestCommander(commander, partner), partners = null))
                onDismiss()
            }
        }
    }
    if (newDeck && choice.playerUid != null) {
        FriendDeckDialog(choice.name, onDismiss = { newDeck = false }) { name, commander, partner, link ->
            newDeck = false
            scope.launch {
                val d = c.games.saveFriendDeck(c.games.friendDeckFor(choice.playerUid, name, commander, partner, link))
                onChange(choice.copy(friendDeckUid = d.uid, deckId = null, partners = null))
            }
        }
    }
}

/** A friend's new deck: a name, its commander (and partner) found on Scryfall, and optionally its Archidekt link. */
@Composable
internal fun FriendDeckDialog(owner: String, onDismiss: () -> Unit, onSave: (name: String, commander: String, partner: String?, link: String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var commander by rememberSaveable { mutableStateOf("") }
    var partner by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$owner's new deck") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CommanderField("Commander", commander) { commander = it }
                CommanderField("Partner (if any)", partner) { partner = it }
                OutlinedTextField(name, { name = it }, label = { Text("Deck name (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(link, { link = it }, label = { Text("Archidekt link (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, commander, partner.ifBlank { null }, link.ifBlank { null }) }, enabled = commander.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A guest's commander and partner (since 1.58), found on Scryfall. */
@Composable
internal fun GuestCommanderDialog(guest: String, current: GuestCommander?, onDismiss: () -> Unit, onSave: (commander: String, partner: String?) -> Unit) {
    var commander by rememberSaveable { mutableStateOf(current?.commander.orEmpty()) }
    var partner by rememberSaveable { mutableStateOf(current?.partner.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${guest.ifBlank { "The guest" }}'s commander") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CommanderField("Commander", commander) { commander = it }
                CommanderField("Partner (if any)", partner) { partner = it }
                Text("In the stats it counts like a deck.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(commander, partner.ifBlank { null }) }, enabled = commander.isNotBlank()) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A commander's name, with Scryfall's suggestions while typing. */
@Composable
private fun CommanderField(label: String, value: String, onChange: (String) -> Unit) {
    val c = LocalContext.current.container
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var picked by remember { mutableStateOf(false) }
    LaunchedEffect(value) {
        if (picked || value.length < 3) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        suggestions = runCatching { c.scryfall.autocomplete(value) }.getOrDefault(emptyList()).take(5)
    }
    Column {
        OutlinedTextField(value, { picked = false; onChange(it) }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        suggestions.forEach { s ->
            Text(s, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().clickable { picked = true; suggestions = emptyList(); onChange(s) }.padding(vertical = 6.dp, horizontal = 8.dp))
        }
    }
}
