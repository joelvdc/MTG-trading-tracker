package com.mtgtrader.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Browse cards' search, with the same cases as the website's `web/test/browse.test.ts`. */
class BrowseQueryTest {
    private fun q(f: BrowseFilters) = BrowseQuery.build(f)

    @Test fun emptyWithoutSearchOrFilter() {
        assertEquals("", q(BrowseFilters()))
        assertEquals("", q(BrowseFilters(text = "   ")))
    }

    @Test fun plainWordsInNameOrRulesText() {
        assertEquals("(name:sol or o:sol) (name:ring or o:ring)", q(BrowseFilters(text = "sol ring")))
        assertEquals("(name:\"draw a card\" or o:\"draw a card\")", q(BrowseFilters(text = "\"draw a card\"")))
    }

    @Test fun scryfallWordsPassAsTheyAre() {
        assertEquals("(t:dragon mv<=4)", q(BrowseFilters(text = "t:dragon mv<=4")))
    }

    @Test fun filtersBecomeScryfallWords() {
        assertEquals("c>=wu", q(BrowseFilters(colors = setOf("U", "W"))))
        assertEquals("id<=bg", q(BrowseFilters(colors = setOf("G", "B"), colorMode = ColorMode.IDENTITY)))
        assertEquals("c=r", q(BrowseFilters(colors = setOf("R"), colorMode = ColorMode.EXACTLY)))
        assertEquals("c:c", q(BrowseFilters(colors = setOf("C", "R"))))
        assertEquals("id:c", q(BrowseFilters(colors = setOf("C"), colorMode = ColorMode.IDENTITY)))
        assertEquals("t:legendary t:creature", q(BrowseFilters(type = "legendary creature")))
        assertEquals("mv=3", q(BrowseFilters(mv = "3")))
        assertEquals("mv>=7", q(BrowseFilters(mv = "7")))
        assertEquals("r:mythic s:mh3 f:commander eur<=2.5", q(BrowseFilters(rarity = "mythic", set = "MH3", format = "commander", maxPrice = "2,5")))
        assertEquals("eur<=3", q(BrowseFilters(maxPrice = "3")))
        // Typed in the app's currency, asked for in euros.
        assertEquals("eur<=10", BrowseQuery.build(BrowseFilters(maxPrice = "74,60"), perEuro = 7.46))
    }

    @Test fun unreadableFiltersAreLeftOut() {
        assertEquals("", q(BrowseFilters(type = "goblin", mv = "9", rarity = "x", set = "a b", format = "chess", maxPrice = "lots")))
    }

    @Test fun nameMatchesFirst() {
        val names = listOf("City of Solitude", "Sol Ring", "Solemn Offering", "Sol Talisman")
        assertEquals(listOf("Sol Ring", "Solemn Offering", "City of Solitude", "Sol Talisman"), BrowseQuery.nameFirst(names, "sol ring") { it })
        assertEquals(names, BrowseQuery.nameFirst(names, "t:artifact ring") { it })
        assertEquals(names, BrowseQuery.nameFirst(names, "") { it })
    }

    @Test fun filterCountLeavesOutTextAndOrder() {
        assertEquals(0, BrowseFilters(text = "x", order = BrowseOrder.PRICE).filterCount)
        assertEquals(2, BrowseFilters(colors = setOf("W"), owned = OwnedFilter.YES).filterCount)
    }
}
