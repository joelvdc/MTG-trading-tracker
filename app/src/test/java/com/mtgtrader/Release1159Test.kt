package com.mtgtrader

import com.mtgtrader.scan.CardLook
import com.mtgtrader.scan.LastScanned
import com.mtgtrader.scan.RefocusTimer
import com.mtgtrader.scan.ScanZoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** 1.159: the scanner focuses by itself, zooms in when the phone can't focus close by, and adds a card only once. */
class Release1159Test {
    /** Runs the timer every 250 ms and gives the moments it wanted to focus. */
    private fun focusTimes(until: Long, timer: RefocusTimer = RefocusTimer(), read: (Long) -> Long = { 0 }, busy: (Long) -> Boolean = { false }) =
        (1000L..until step 250).filter { timer.due(it, it, read(it), busy(it)) }

    @Test fun focusesAtTheStartThenWithPauses() {
        assertEquals(listOf(1000L, 3000L, 7000L, 11000L), focusTimes(12000))
    }

    @Test fun leavesTheFocusAloneWhileCardsAreRead() {
        assertEquals(listOf(1000L), focusTimes(20000, read = { it }))
        assertEquals(listOf(1000L), focusTimes(20000, busy = { true }))
        // Readable until 10 s: again two seconds later.
        assertEquals(listOf(1000L, 12000L, 16000L), focusTimes(17000, read = { minOf(it, 10000L) }))
    }

    @Test fun aTapIsLeftAlone() {
        val timer = RefocusTimer()
        assertTrue(timer.due(1000, 1000, 0, false))
        timer.tapped(2500)
        assertFalse(timer.due(6000, 6000, 0, false))
        assertTrue(timer.due(6500, 6500, 0, false))
    }

    @Test fun waitsForTheCameraAndStartsAgainAfterABreak() {
        val timer = RefocusTimer()
        assertFalse(timer.due(1000, 0, 0, false))
        assertTrue(timer.due(2000, 1900, 0, false))
        assertFalse(timer.due(9000, 2000, 0, false)) // in the background
        assertTrue(timer.due(9250, 9200, 0, false))
    }

    @Test fun zoomsOnlyWhenThePhoneNeedsIt() {
        // 7 mm lens on a 9.8 x 7.3 mm sensor: a card filling the frame is about 74 mm away.
        assertEquals(1f, ScanZoom.ratioFor(20f, 7f, 9.8f, 7.3f), 0f) // focuses from 50 mm
        assertEquals(1.56f, ScanZoom.ratioFor(10f, 7f, 9.8f, 7.3f), 0.03f) // from 100 mm
        assertEquals(1.56f, ScanZoom.ratioFor(10f, 7f, 7.3f, 9.8f), 0.03f)
        assertEquals(ScanZoom.MAX, ScanZoom.ratioFor(5f, 7f, 9.8f, 7.3f), 0f) // from 200 mm
        assertEquals(1f, ScanZoom.ratioFor(0f, 7f, 9.8f, 7.3f), 0f) // fixed focus
        assertEquals(1f, ScanZoom.ratioFor(null, 7f, 9.8f, 7.3f), 0f)
        assertEquals(1f, ScanZoom.ratioFor(10f, null, 9.8f, 7.3f), 0f)
    }

    private val w = 480
    private val h = 640

    /** A made-up card: dark border, blocks of light and dark, "text" lines. */
    private fun card(seed: Int): Array<IntArray> {
        val r = Random(seed)
        val blocks = Array(9) { IntArray(7) { r.nextInt(30, 230) } }
        return Array(h) { y ->
            IntArray(w) { x ->
                if (x < 60 || x > 420 || y < 60 || y > 580) 25
                else (blocks[(y - 60) * 9 / 521][(x - 60) * 7 / 361] + if (y / 4 % 2 == 0) 20 else -20).coerceIn(0, 255)
            }
        }
    }

    private fun Array<IntArray>.look(change: (Int) -> Int = { it }, dx: Int = 0, dy: Int = 0) =
        CardLook.of(w, h, 0) { x, y -> change(this[(y + dy).coerceIn(0, h - 1)][(x + dx).coerceIn(0, w - 1)]).coerceIn(0, 255) }

    private fun Array<IntArray>.blurred(r: Int = 14) = Array(h) { y ->
        IntArray(w) { x ->
            var sum = 0
            var n = 0
            for (yy in y - r..y + r step 7) for (xx in x - r..x + r step 7) if (yy in 0 until h && xx in 0 until w) {
                sum += this[yy][xx]
                n++
            }
            sum / n
        }
    }

    @Test fun aBlurredCardStillLooksLikeItself() {
        val a = card(1)
        assertTrue(a.look().like(a.blurred().look()))
        assertTrue(a.look().like(a.look(change = { it / 2 + 10 }))) // darker
        assertTrue(a.look().like(a.look(dx = 18, dy = -15))) // a hand that moves
        assertFalse(a.look().like(card(2).look()))
        assertFalse(a.look().like(CardLook.of(w, h, 0) { _, _ -> 120 })) // empty table
    }

    @Test fun aTurnedCameraPictureGivesTheSameLook() {
        val a = card(3)
        // The sensor lies on its side: its picture must be turned 90 or 270 degrees to be upright.
        val at90 = CardLook.of(h, w, 90) { x, y -> a[x][w - 1 - y] }
        val at270 = CardLook.of(h, w, 270) { x, y -> a[h - 1 - x][y] }
        val at180 = CardLook.of(w, h, 180) { x, y -> a[h - 1 - y][w - 1 - x] }
        assertTrue(a.look().like(at90))
        assertTrue(a.look().like(at270))
        assertTrue(a.look().like(at180))
    }

    @Test fun aCardKeptInViewIsNotForgotten() {
        val a = card(1)
        val last = LastScanned()
        last.scanned("Sol Ring", a.look(), 1000)
        val blur = a.blurred().look()
        for (t in 1250L..30000L step 250) assertFalse(last.unreadable(blur, t))
        assertTrue(last.isStillThere("Sol Ring"))
        assertFalse(last.isStillThere("Arcane Signet"))
    }

    @Test fun aSecondCopyCountsOnceTheFirstIsGone() {
        val last = LastScanned()
        last.scanned("Sol Ring", card(1).look(), 1000)
        val table = CardLook.of(w, h, 0) { _, _ -> 120 }
        assertFalse(last.unreadable(table, 2500))
        assertTrue(last.isStillThere("Sol Ring"))
        assertTrue(last.unreadable(table, 2750))
        assertFalse(last.isStillThere("Sol Ring"))
    }

    @Test fun aSlowLookUpDoesNotForgetTheCard() {
        val last = LastScanned()
        last.scanned("Sol Ring", null, 1000)
        last.busy(9000)
        assertFalse(last.unreadable(null, 9250))
        assertTrue(last.isStillThere("Sol Ring"))
    }
}
