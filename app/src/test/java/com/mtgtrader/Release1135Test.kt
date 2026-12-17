package com.mtgtrader

import com.mtgtrader.data.Brackets
import com.mtgtrader.data.LocalRating
import com.mtgtrader.data.SaltCard
import org.junit.Assert.assertEquals
import org.junit.Test

/** 1.135: the Commander brackets of 14 Dec 2026 (new names, the website's rating version 6). */
class Release1135Test {
    @Test
    fun `the brackets have their new names`() {
        assertEquals(
            listOf("Exhibition", "Battlecruiser", "Clash", "High-Power", "Unlimited", null),
            listOf(1, 2, 3, 4, 5, 6).map { Brackets.name(it) },
        )
    }

    @Test
    fun `a rating of version 5 is asked for again`() {
        assertEquals(6, LocalRating.RATING_VERSION)
    }

    @Test
    fun `the website's reasons are shown as sent, bracket 5 included`() {
        val card = SaltCard(bracketWhy = listOf("Mass land denial: Armageddon", "1 Game Changer: Mana Vault"))
        assertEquals(listOf("Mass land denial: Armageddon", "1 Game Changer: Mana Vault"), card.bracketReasons(5))
        assertEquals(listOf("No Game Changers or two-card combos"), SaltCard().bracketReasons(2))
    }
}
