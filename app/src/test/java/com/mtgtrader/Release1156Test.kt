package com.mtgtrader

import com.mtgtrader.data.Brackets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 1.156: the turns WotC says to expect in each bracket (14 Dec 2026), on the win turn and the bracket cards. */
class Release1156Test {
    @Test
    fun `each bracket has its turns, bracket 5 and no bracket have none`() {
        assertEquals(listOf(9, 8, 7, 5, null, null), listOf(1, 2, 3, 4, 5, null).map { Brackets.turns(it) })
        assertEquals("around 7 turns of setup before losing", Brackets.turnsText(3))
        assertNull(Brackets.turnsText(5))
        assertNull(Brackets.turnsText(null))
    }
}
