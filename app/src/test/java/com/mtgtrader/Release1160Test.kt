package com.mtgtrader

import com.mtgtrader.data.LocalRating
import com.mtgtrader.data.SaltCard
import com.mtgtrader.data.SaltCombo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 1.160: Commander Spellbook's verdict per combo in place of its tags; the same words as web/test/localratings.test.ts. */
class Release1160Test {
    private fun combo(from: Int?, call: Int? = null) = SaltCombo(listOf("A", "B"), bracketFrom = from, judgementFrom = call)

    @Test fun saysTheVerdictInTheWebsitesWords() {
        assertEquals("bracket 4+", combo(4).ratingText)
        assertEquals("bracket 4+, judgement call below", combo(4, 1).ratingText)
        assertEquals("bracket 4+, judgement call in 3", combo(4, 3).ratingText)
        assertEquals("bracket 4+, judgement call in 2-3", combo(4, 2).ratingText)
        assertEquals("any bracket", combo(1).ratingText)
        assertEquals("bracket 5 only", combo(5).ratingText)
        assertEquals("not allowed in any bracket", combo(6).ratingText)
        assertNull(combo(null).ratingText)
    }

    @Test fun saysItShortlyOnTheBracketCard() {
        assertEquals("4+", combo(4).ratingShort)
        assertEquals("judgement call", combo(4, 1).ratingShort)
        assertEquals("any bracket", combo(1).ratingShort)
        assertEquals("5 only", combo(5).ratingShort)
        assertNull(combo(null).ratingShort)
    }

    @Test fun keepsTheVerdictWithTheDeck() {
        val text = """{"combos":[{"cards":["A","B"],"bracketFrom":4,"judgementFrom":1}],"ratingVersion":7}"""
        val card = SaltCard.decode(SaltCard.decode(text)!!.encode())!!
        assertEquals(4, card.combos.single().bracketFrom)
        assertEquals(1, card.combos.single().judgementFrom)
        assertEquals(LocalRating.RATING_VERSION, card.ratingVersion)
    }
}
