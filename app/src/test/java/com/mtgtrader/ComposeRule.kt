package com.mtgtrader

import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Compose's own rule, for every test that shows a screen, starting from a clean slate.
 *
 * Compose keeps "a change is on its way to the main thread" for the whole test run, and Robolectric empties the main
 * thread between tests. A screen's coroutine that goes on after a database call does so on a background thread in tests;
 * when its change came just between two tests, the message was lost and Compose never sent another: every later test
 * that changed something failed with AppNotIdleException after a minute (GitHub, 2026-12-28; [ComposeRuleTest]).
 */
fun createComposeRule(): ComposeContentTestRule = CleanComposeRule(androidx.compose.ui.test.junit4.createComposeRule())

private class CleanComposeRule(private val rule: ComposeContentTestRule) : ComposeContentTestRule by rule {
    override fun apply(base: Statement, description: Description): Statement {
        val test = rule.apply(base, description)
        return object : Statement() {
            override fun evaluate() {
                forgetLostMessages()
                test.evaluate()
            }
        }
    }

    /**
     * What waited for the main thread is still there, but "already asked for a turn" is remembered though that turn was
     * lost: forget it, and ask again. Fails when a new Compose version names these differently: look then whether it still needs this.
     */
    private fun forgetLostMessages() {
        val dispatcher = AndroidUiDispatcher.Main[ContinuationInterceptor] as AndroidUiDispatcher
        for (name in listOf("scheduledTrampolineDispatch", "scheduledFrameDispatch"))
            AndroidUiDispatcher::class.java.getDeclaredField(name).apply { isAccessible = true }.setBoolean(dispatcher, false)
        dispatcher.dispatch(EmptyCoroutineContext, Runnable {})
    }
}
