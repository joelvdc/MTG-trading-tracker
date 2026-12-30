package com.mtgtrader

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import org.junit.*
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A change that comes too late, between two tests, doesn't stop the tests after it ([createComposeRule]). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ComposeRuleTest {
    private var word by mutableStateOf("one")
    @get:Rule(order = 0) val late = object : ExternalResource() {
        override fun after() { if (word != "two") Thread { word = "late" }.apply { start(); join() } }
    }
    @get:Rule(order = 1) val compose = createComposeRule()
    private fun works() {
        compose.setContent { Text(word) }
        compose.onNodeWithText("one").assertExists()
        word = "two"
        compose.onNodeWithText("two").assertExists()
    }
    @Test fun a_works() = works()
    @Test fun b_leavesALateWrite() { compose.setContent { Text(word) }; compose.waitForIdle() }
    @Test fun c_worksAfterIt() = works()
}
