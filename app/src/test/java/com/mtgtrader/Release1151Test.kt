package com.mtgtrader

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.mtgtrader.data.*
import com.mtgtrader.ui.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 1.151: the life tracker's fixes, one test for each bug found in the review (and the monarch, the initiative and the mana pool). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xhdpi")
class Release1151Test {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<MtgApp>()
    private val store get() = app.container.games
    private val setup = TableSetup(seats = (0 until 4).map { SeatChoice(name = "P$it") })
    private fun begin(s: TableSetup = setup, first: Int = 0) = store.start(startGame(s, emptyList(), emptyList(), emptyList(), System.currentTimeMillis() - 60_000, first), s)
    private fun live() = store.live.value!!

    // ---- the rules ----
    @Test fun undoKeepsSettings() {
        begin()
        store.update { LiveGames.changeLife(it, 0, -1) }
        store.update(undoable = false) { it.copy(turnsOn = true, commanderDamage = false, ends = true) }
        store.undo()
        assertEquals("turnsOn/commanderDamage/ends", Triple(true, false, true), Triple(live().turnsOn, live().commanderDamage, live().ends))
    }
    @Test fun undoKeepsManaPool() {
        begin()
        store.update { LiveGames.changeLife(it, 0, -1) }
        store.update(undoable = false) { LiveGames.mana(it, "G", 5) }
        store.undo()
        assertEquals(5, live().mana["G"])
    }
    /** Seats swapped after the life change: the background set then still belongs to the same player after two undos. */
    @Test fun undoKeepsALookThroughASwap() {
        begin()
        store.update { LiveGames.changeLife(it, 0, -1) }
        store.swapSeats(0, 2)
        val seat = live().seats[2].also { assertEquals("P0", it.name) }.seat
        store.update(undoable = false) { LiveGames.setContrast(it, seat, true) }
        repeat(2) { assertTrue(store.undo()) }
        assertEquals(listOf("P0"), live().seats.filter { it.contrast }.map { it.name })
        assertEquals(40, live().seats[0].life)
    }
    @Test fun deadAskedAgainAfterHealing() {
        var g = startGame(setup, emptyList(), emptyList(), emptyList(), 0, 0)
        g = LiveGames.settle(g, LiveGames.changeLife(g, 0, -40), 1)
        assertTrue(LiveGames.asksDead(g, g.seats[0]))
        g = LiveGames.settle(g, LiveGames.notDead(g, 0), 2)
        g = LiveGames.settle(g, LiveGames.changeLife(g, 0, 5), 3)
        g = LiveGames.settle(g, LiveGames.changeLife(g, 0, -5), 4)
        assertTrue("asked again at 0", LiveGames.asksDead(g, g.seats[0]))
    }
    @Test fun drawWithOneLeftIsADraw() {
        var g = startGame(setup, emptyList(), emptyList(), emptyList(), 0, 0)
        for (i in 1..3) g = LiveGames.knockOut(g, i, i * 1000L)
        val r = LiveGames.record(g, 9_000, null, null, null, drawPicked = true)
        assertTrue(r.draw)
        assertNull(r.seatList.firstOrNull { it.place == 1 })
        assertFalse("without Draw the last one in wins", LiveGames.record(g, 9_000, null, null, null).draw)
    }
    @Test fun everyoneOutHasNoFirstPlace() {
        var g = startGame(setup, emptyList(), emptyList(), emptyList(), 0, 0)
        for (i in 0..3) g = LiveGames.knockOut(g, i, 1000L)
        val r = LiveGames.record(g, 9_000, null, null, null)
        assertTrue(r.draw)
        assertNull("place 1 in a draw", r.seatList.firstOrNull { it.place == 1 })
    }
    @Test fun rematchKeepsPartnersAndLook() {
        begin()
        store.update { LiveGames.setPartners(it, 1, true) }
        store.update { LiveGames.setContrast(it, 1, true) }
        val g = startGame(setupOf(live(), 0), emptyList(), emptyList(), emptyList(), 0, 0)
        assertEquals("partners/contrast", true to true, g.seats[1].hasPartners to g.seats[1].contrast)
    }
    @Test fun undoneSwapKeepsStarter() {
        begin(setup.copy(firstSeat = 0))
        store.swapSeats(0, 2)
        store.undo()
        assertEquals(0, store.lastTable!!.firstSeat)
    }
    @Test fun aNewDeckForgetsThePartnerCount() {
        begin()
        store.update { LiveGames.setPartners(it, 1, true) }
        store.update(seating = true) { reseat(it, 1, seatChoiceOf(it.seats[1]), null) }
        assertNull(live().seats[1].partners)
    }

    /** The monarch and the initiative go to the player whose turn it is; on their own turn, to the next one. */
    @Test fun monarchAndInitiativePassOn() {
        val g = LiveGames.setInitiative(LiveGames.setMonarch(startGame(setup.copy(turnsOn = true), emptyList(), emptyList(), emptyList(), 0, 0), 2), 2)
        LiveGames.knockOut(g, 2, 1000).let { assertEquals(0 to 0, it.monarch to it.initiative) }
        LiveGames.knockOut(g.copy(active = 2), 2, 1000).let { assertEquals(3 to 3, it.monarch to it.initiative); assertEquals(3, it.active) }
        LiveGames.knockOut(g, 1, 1000).let { assertEquals("someone else out", 2 to 2, it.monarch to it.initiative) }
        LiveGames.knockOut(g.copy(turnsOn = false), 2, 1000).let { assertEquals("without turns", 2 to 2, it.monarch to it.initiative) }
    }
    @Test fun theNextTurnEmptiesThePool() {
        val g = LiveGames.storm(LiveGames.mana(startGame(setup.copy(turnsOn = true), emptyList(), emptyList(), emptyList(), 0, 0), "G", 5), 3)
        val next = LiveGames.nextTurn(g, 1_000)
        assertEquals(emptyMap<String, Int>() to 0, next.mana to next.storm)
    }
    @Test fun customCountersCanGo() {
        var g = startGame(setup, emptyList(), emptyList(), emptyList(), 0, 0).copy(counters = listOf("custom:Rings", "custom:Rust", "custom:Quest"))
        assertEquals(listOf("RI", "RU", "Q"), g.counters.map { customLetters(it, g.counters) })
        g = LiveGames.counter(g, 1, "custom:Rings", 2)
        g = LiveGames.removeCustom(g, "custom:Rings")
        assertEquals(listOf("custom:Rust", "custom:Quest"), g.counters)
        assertTrue(g.seats.all { it.counters.isEmpty() })
        assertEquals("R", customLetters("custom:Rust", g.counters))
    }

    // ---- the screen ----
    private lateinit var nav: NavHostController
    private fun screen() {
        compose.setContent {
            nav = rememberNavController()
            MtgColors(dark = true) {
                NavHost(nav, startDestination = "games") {
                    composable("games") { Text("GAMES TAB") }
                    composable("games/play") { TrackerScreen(nav) }
                    composable("games/new") { GameSetupScreen(nav, rematch = false) }
                }
            }
        }
        compose.runOnIdle { nav.navigate("games/play") }
        compose.waitForIdle()
    }
    private fun tap(x: Int, y: Int) = compose.onRoot().performTouchInput { click(Offset(x.dp.toPx(), y.dp.toPx())) }
    private fun pauseAndLeave() {
        compose.onNodeWithContentDescription("History (hold: undo)").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pause game and leave").performClick()
        compose.waitUntil(10_000) { store.live.value == null }
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
    }
    @Test fun pauseAndLeaveGoesToGames() { begin(); screen(); pauseAndLeave(); assertEquals("games", nav.currentDestination?.route) }
    @Test fun pauseAndLeaveAfterRematch() {
        begin(); screen()
        val uid = live().uid
        compose.onNodeWithContentDescription("End the game").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Save and rematch").performScrollTo().performClick()
        compose.waitUntil(10_000) { store.live.value?.uid.let { it != null && it != uid } }
        // The window closes just after the new game starts, on another thread: a tap before that would only close it.
        compose.waitUntil(10_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); compose.onAllNodesWithText("Save and rematch").fetchSemanticsNodes().isEmpty() }
        compose.mainClock.advanceTimeBy(8_000)
        compose.waitForIdle()
        pauseAndLeave()
        assertEquals("games", nav.currentDestination?.route)
    }
    @Test fun holdHistoryUndoes() {
        begin(); screen()
        tap(100, 60); compose.waitForIdle()
        val changed = live().seats[0].life
        compose.onNodeWithContentDescription("History (hold: undo)").performTouchInput { longClick() }
        compose.waitForIdle()
        assertEquals("39 then 40", 39 to 40, changed to live().seats[0].life)
    }
    @Test fun buzzOffWhilePlaying() {
        begin(); screen()
        tap(100, 60); compose.waitForIdle()
        val v = shadowOf(Buzz.vibrator(app)!!)
        assertEquals(Buzz.TAP_MS, v.milliseconds)
        Buzz(Buzz.vibrator(app)).roll()
        app.container.settings.setTracker("trackerHaptics", false)
        compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle()
        tap(100, 60); compose.waitForIdle()
        assertEquals("life went down twice", 38, live().seats[0].life)
        assertEquals("no tap buzz after switching off", Buzz.ROLL_MS, v.milliseconds)
    }
    @Test fun changeShownAfterUndo() {
        begin(); screen()
        repeat(3) { tap(100, 60); compose.waitForIdle() }
        compose.onNodeWithText("−3", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("History (hold: undo)").performTouchInput { longClick() }
        compose.waitForIdle()
        assertEquals(38, live().seats[0].life)
        compose.onAllNodesWithText("−3", useUnmergedTree = true).assertCountEquals(0)
    }
    @Test fun damageChangeAfterMinus() {
        begin()
        val deltas = CmdDeltas()
        compose.setContent {
            val g by store.live.collectAsState()
            MtgColors(dark = true) { Box(Modifier.width(411.dp).height(900.dp)) { PlayerSheet(g!!, 0, PanelLook(), startOnCounters = true, onClose = {}, startFocus = 1, deltas = deltas) } }
        }
        compose.waitForIdle()
        val plus = compose.onAllNodesWithText("+", useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.center }
        val minus = compose.onAllNodesWithText("−", useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.center }
        val log = StringBuilder("plus=$plus minus=$minus ")
        fun press(o: Offset) { compose.onRoot().performTouchInput { down(o); advanceEventTime(50); up() }; compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); log.append(" cmd=${live().seats[0].cmd["1"]} shown=${deltas.value("1")};") }
        repeat(5) { press(plus.first()) }
        repeat(2) { press(minus.first()) }
        assertEquals("shown change:$log", live().seats[0].cmd["1"] ?: 0, deltas.value("1") ?: 0)
    }

    /** "Start the game" while one is running asks first: pause it, drop it, or go back to it. */
    @Test fun startingAGameAsksAboutTheRunningOne() {
        begin()
        store.update { LiveGames.changeLife(it, 0, -7) }
        val uid = live().uid
        screen()
        compose.runOnIdle { nav.navigate("games/new") }
        compose.waitForIdle()
        fun start() { compose.onNodeWithText("Start the game").performScrollTo().performClick(); compose.waitForIdle() }
        start()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals("nothing replaced", uid, live().uid)
        start()
        compose.onNodeWithText("Pause it and start").performClick()
        // Opening the game waits for the main thread, which only runs here when asked to.
        compose.waitUntil(10_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); store.live.value?.uid.let { it != null && it != uid } }
        compose.waitForIdle()
        assertEquals("games/play", nav.currentDestination?.route)
        val paused = runBlocking { store.pausedGames.first() }
        assertEquals(listOf(uid), paused.map { it.uid })
    }

    // ---- sizes ----
    private var shown by mutableStateOf<LiveGame?>(null)
    private var scale by mutableStateOf(1f)
    private fun table(look: PanelLook = PanelLook(lowLife = LowLifeStyle.OFF)) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
            shown?.let { g -> MtgColors(dark = true) { Box(Modifier.width(411.dp).height(900.dp)) { TrackerTable(g, look, 2_102_000, bar = { MenuBar(g, 2_102_000) }) } } }
        }
    }
    private fun bounds(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** Four players' totals, the first with [kinds] kinds of counters. */
    private fun counted(kinds: Int, damage: Boolean = true, ends: Boolean = false) = LiveGame(
        uid = "g", startedAt = 0, turnsOn = true, turnStartMs = 2_000_000, commanderDamage = damage, ends = ends,
        seats = (0 until 4).map { LiveSeat(it, name = "P$it", colour = it, life = 31 + it) }.map { s ->
            if (s.seat != 0) s else s.copy(
                poison = if (kinds > 0) 2 else 0, casts = if (kinds > 1) 1 else 0,
                counters = listOf("energy", "rad", "treasure", "experience").take((kinds - 2).coerceAtLeast(0)).associateWith { 3 },
            )
        },
    )

    @Test fun countersNeverShrinkTheTotals() {
        table()
        for (sc in listOf(1f, 1.3f)) for (ends in listOf(false, true)) {
            scale = sc
            val sizes = (0..6).map { shown = counted(it, ends = ends); compose.waitForIdle(); bounds("32").maxDimension }
            assertEquals("text size $sc, ends $ends: $sizes", 1, sizes.distinct().size)
        }
    }

    /** "Dead?" is never over the total, whatever the table. */
    @Test fun deadBoxLeavesTheTotalFree() {
        var look by mutableStateOf(PanelLook(lowLife = LowLifeStyle.OFF))
        compose.setContent { shown?.let { g -> MtgColors(dark = true) { Box(Modifier.width(411.dp).height(900.dp)) { TrackerTable(g, look, 2_102_000, bar = { MenuBar(g, 2_102_000) }) } } } }
        val covered = mutableListOf<String>()
        for (n in 2..6) for (ends in listOf(false, true)) for (seat in 0 until n) for (l in CardLayout.entries) {
            if (ends && n != 4 && n != 6) continue
            look = PanelLook(lowLife = LowLifeStyle.OFF, layout = l)
            shown = LiveGame(uid = "g", startedAt = 0, ends = ends, seats = (0 until n).map { LiveSeat(it, name = "P$it", colour = it, life = if (it == seat) -4 else 40) })
            compose.waitForIdle()
            val total = bounds("-4").deflate(6f)
            if (listOf("Dead?", "Yes", "No").any { bounds(it).overlaps(total) }) covered += "$n players, ends $ends, seat $seat, $l"
        }
        assertEquals(emptyList<String>(), covered)
    }

    @Test fun nextTurnButtonIsBigEnough() {
        table()
        shown = counted(0)
        compose.waitForIdle()
        val b = compose.onNode(hasClickAction() and hasAnyChild(hasContentDescription("Next turn")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        with(compose.density) { assertTrue("$b", minOf(b.width.toDp(), b.height.toDp()) >= 40.dp) }
    }
}
