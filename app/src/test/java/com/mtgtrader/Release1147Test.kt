package com.mtgtrader

import com.mtgtrader.data.AppCurrency
import com.mtgtrader.data.DisplayCurrency
import com.mtgtrader.data.Money
import com.mtgtrader.data.plural
import com.mtgtrader.ui.roundStart
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** 1.147: counts without "(s)", and the sort setup's suggested price in the app's currency. */
class Release1147Test {
    @After
    fun euros() { Money.display = DisplayCurrency() }

    @Test
    fun countsReadLikeWords() {
        assertEquals("1 card", plural(1, "card"))
        assertEquals("0 cards", plural(0, "card"))
        assertEquals("5 stacks", plural(5, "stack"))
    }

    @Test
    fun suggestedMinimumIsRoundInTheChosenCurrency() {
        Money.display = DisplayCurrency()
        assertEquals("0.50", roundStart(0.5).replace(',', '.'))
        Money.display = DisplayCurrency(AppCurrency.DKK, 7.46)
        assertEquals("3.75", roundStart(0.5).replace(',', '.'))
        Money.display = DisplayCurrency(AppCurrency.USD, 1.08)
        assertEquals("0.50", roundStart(0.5).replace(',', '.'))
    }
}
