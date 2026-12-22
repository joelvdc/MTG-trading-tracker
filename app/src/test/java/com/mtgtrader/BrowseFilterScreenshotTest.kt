package com.mtgtrader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.mtgtrader.data.BrowseFilters
import com.mtgtrader.data.ColorMode
import com.mtgtrader.data.OwnedFilter
import com.mtgtrader.ui.BrowseFilterSheet
import com.mtgtrader.ui.MtgColors
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Browse cards' filter sheet (since 1.131) drawn on the computer, compared with its picture in app/src/test/screenshots:
 * blue and black picked as a commander identity, legendary creatures, mana value 3, legal in Commander, under 5 euros,
 * cards I own.
 *   gradlew recordRoborazziDebug   – (re)draws the reference picture after an intended change
 *   gradlew verifyRoborazziDebug   – fails when the sheet looks different from its picture
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xhdpi")
class BrowseFilterScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun browseFilterSheet() {
        val f = BrowseFilters(
            colors = setOf("U", "B"), colorMode = ColorMode.IDENTITY, type = "legendary creature", mv = "3",
            format = "commander", maxPrice = "5", owned = OwnedFilter.YES,
        )
        compose.setContent {
            MtgColors(dark = false) {
                Box(Modifier.background(MaterialTheme.colorScheme.surface)) { BrowseFilterSheet(f, {}, {}) }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/browse_filter_sheet.png", roborazziOptions = screenshotOptions)
    }
}
