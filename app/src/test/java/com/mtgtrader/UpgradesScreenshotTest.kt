package com.mtgtrader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.mtgtrader.data.CardRef
import com.mtgtrader.data.UpgradeSwap
import com.mtgtrader.data.UpgradesAnswer
import com.mtgtrader.ui.MtgColors
import com.mtgtrader.ui.UNSORTED_BINDER
import com.mtgtrader.ui.UpgradeBinder
import com.mtgtrader.ui.UpgradesContent
import com.mtgtrader.ui.UpgradesState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * "Upgrades from my cards" (since 1.125) drawn on the computer, compared with its picture in app/src/test/screenshots:
 * three binders, three of the AI's swaps (the middle one left unticked) and the deck's roles line with the ticked swaps
 * worked in. A changed word, order or colour shows here.
 *   gradlew recordRoborazziDebug   – (re)draws the reference picture after an intended change
 *   gradlew verifyRoborazziDebug   – fails when the page looks different from its picture
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xhdpi")
class UpgradesScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun card(name: String, id: String) = CardRef(id, name, "cmm", "Commander Masters", "400", "rare", null, 1, 1.0, null, true, false)

    private fun swap(
        cut: String,
        cutId: String,
        cutRoles: List<String>,
        add: String,
        addId: String,
        addRoles: List<String>,
        binder: String,
        reason: String,
    ) = UpgradeSwap(
        cut = UpgradeSwap.Cut(cut, cutId, cutRoles),
        add = UpgradeSwap.Add(add, card(add, addId), binder, 2, addRoles),
        reason = reason,
    )

    /** The page as the website's answer leaves it: three swaps, the middle one not ticked. */
    private fun state() = UpgradesState().apply {
        ticked = setOf("b1", "b2", UNSORTED_BINDER)
        wishes = "More card draw and a cheaper mana base."
        answer = UpgradesAnswer(
            swaps = listOf(
                swap("Sol Ring", "sol-id", listOf("Ramp"), "Arcane Signet", "signet-id", listOf("Ramp"), "Trade binder", "The same ramp, one mana cheaper and in colour."),
                swap("Cultivate", "cultivate-id", listOf("Ramp"), "Skyshroud Claim", "claim-id", listOf("Ramp"), "Unsorted", "Two lands at once for the turns that matter."),
                swap("Mind Stone", "mindstone-id", listOf("Ramp", "Draw"), "Night's Whisper", "whisper-id", listOf("Draw"), "Commander staples", "More cards in hand, which the deck runs short of."),
            ),
            model = "deepseek-v4.1-flash",
            left = 17,
            seconds = 22.4,
        )
        tickedSwaps = setOf(0, 2)
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun upgradesScreen() {
        val state = state()
        compose.setContent {
            MtgColors(dark = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    UpgradesContent(
                        state = state,
                        binders = listOf(
                            UpgradeBinder("b1", "Commander staples"),
                            UpgradeBinder("b2", "Trade binder"),
                            UpgradeBinder(UNSORTED_BINDER, "Unsorted"),
                        ),
                        roleLine = "Lands 36 · Ramp 9 · Draw 8 · Removal 11 · Wipes 2 · Tutor 3",
                        images = emptyMap(),
                        applyLabel = "Apply ticked",
                        onAsk = {},
                        onApply = {},
                        onToggleBinder = {},
                        onToggleSwap = {},
                        onSkipOtherDecks = {},
                        onSwaps = {},
                        onKeepBracket = {},
                        onWishes = {},
                    )
                }
            }
        }
        captureScreenRoboImage("src/test/screenshots/upgrades_screen.png", roborazziOptions = screenshotOptions)
    }
}
