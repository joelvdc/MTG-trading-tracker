package com.mtgtrader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.mtgtrader.ui.FocusRing
import com.mtgtrader.ui.drawScanFrame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The scan frame with the ring of a tap to focus (since 1.159): focusing on a white card, and in focus on a grey one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h300dp-xhdpi")
class ScanFrameScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun focusRing() {
        compose.setContent {
            Row {
                for (focused in listOf(false, true)) {
                    Canvas(Modifier.size(200.dp, 267.dp).background(if (focused) Color.Gray else Color.White)) {
                        drawScanFrame(FocusRing(Offset(size.width * 0.5f, size.height * 0.6f), focused))
                    }
                }
            }
        }
        captureScreenRoboImage("src/test/screenshots/scan_focus_ring.png", roborazziOptions = screenshotOptions)
    }
}
