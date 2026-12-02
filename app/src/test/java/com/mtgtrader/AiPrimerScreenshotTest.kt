package com.mtgtrader

import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.mtgtrader.data.AiService
import com.mtgtrader.ui.AiPrimerDialogFrame
import com.mtgtrader.ui.AiPrimerState
import com.mtgtrader.ui.MtgColors
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The "Write with AI" window (since 1.125) drawn on the computer, compared with its picture in app/src/test/screenshots:
 * a deck that already has a primer, with the owner's account's two services and its model list. The choices are the
 * website's own (focus, length, sections, where to start from), so a changed word or order shows here.
 *   gradlew recordRoborazziDebug   – (re)draws the reference picture after an intended change
 *   gradlew verifyRoborazziDebug   – fails when the window looks different from its picture
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xhdpi")
class AiPrimerScreenshotTest {
    @get:Rule val compose = createComposeRule()

    /** The window as it opens: the owner's own services and models, every section but the upgrade ideas ticked. */
    private fun state() = AiPrimerState(hasMine = true).apply {
        services = listOf(AiService("opencode-go", "OpenCode Go"), AiService("mistral", "Mistral"))
        service = services.first()
        models = listOf("deepseek-v4.1-flash", "mistral-large")
        model = models.first()
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun aiPrimerDialog() {
        val state = state()
        compose.setContent { MtgColors(dark = false) { AiPrimerDialogFrame(state, {}, {}, {}) } }
        // A window, so the whole screen is captured (as for the other dialogs).
        captureScreenRoboImage("src/test/screenshots/ai_primer_dialog.png", roborazziOptions = screenshotOptions)
    }
}
