package com.mtgtrader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mtgtrader.container
import com.mtgtrader.data.AiService
import com.mtgtrader.data.PrimerAiAnswer
import com.mtgtrader.data.PrimerAiOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/** What the AI writes for, in the website's ids and the app's words (Casual, Upgraded, High power, cEDH). */
val aiFocusOptions = listOf("CASUAL" to "Casual", "UPGRADED" to "Upgraded", "HIGH" to "High power", "CEDH" to "cEDH")

/** How long the primer is, in the website's ids and the app's words. */
val aiLengthOptions = listOf("SHORT" to "Short", "FULL" to "Full")

/** The sections the AI can write, in their order: the website's ids (aiprimershared.ts) and the words it calls them. */
val aiSectionOptions = listOf(
    "plan" to "Game plan",
    "mulligan" to "Mulligan guide",
    "keycards" to "Key cards and combos",
    "howto" to "How to play it",
    "weak" to "Weak spots",
    "upgrades" to "Upgrade ideas",
    "rulezero" to "Rule-zero talk",
)

/** The sections a primer gets unless the owner picks otherwise: every one but the upgrade ideas. */
val aiDefaultSections: List<String> = aiSectionOptions.map { it.first }.filter { it != "upgrades" }

/**
 * What the "Write with AI" dialog holds while it's open (since 1.125): the choices, the services and models the website
 * offers, and whether it's writing or what went wrong.
 */
class AiPrimerState(hasMine: Boolean = false) {
    /** Whether the deck already has a primer: then it can be improved instead of replaced. */
    val hasMine: Boolean = hasMine

    var focus by mutableStateOf(aiFocusOptions.first().first)
    var length by mutableStateOf("FULL")
    var sections by mutableStateOf(aiDefaultSections)

    /** Improve the owner's primer instead of starting from nothing (only offered when there is one). */
    var keepMine by mutableStateOf(true)

    var services by mutableStateOf<List<AiService>>(emptyList())
    var service by mutableStateOf<AiService?>(null)
    var models by mutableStateOf<List<String>>(emptyList())
    var model by mutableStateOf("")

    /** The website is writing: a spinner and "Writing…" show, and the choices wait. */
    var working by mutableStateOf(false)

    /** What the website said when writing failed. */
    var error by mutableStateOf<String?>(null)

    /** Ticks [id]'s section on or off, keeping the others. */
    fun toggleSection(id: String) {
        sections = if (id in sections) sections - id else sections + id
    }
}

/**
 * What the AI wrote the primer with, under the text in the editor: "<model> · <seconds> s · <tokens> tokens · <left>
 * left today", leaving out what the website didn't say. Since 1.125.
 */
fun aiPrimerNote(answer: PrimerAiAnswer): String {
    val said = mutableListOf(answer.model.orEmpty())
    if (answer.seconds > 0) said += "${aiSeconds(answer.seconds)} s"
    answer.outputTokens?.let { said += "$it tokens" }
    answer.left?.let { said += "$it left today" }
    return said.filter { it.isNotBlank() }.joinToString(" · ")
}

/** Seconds as a tenth ("12.4"), without a trailing ".0". */
private fun aiSeconds(seconds: Double): String {
    val tenths = (seconds * 10).roundToLong()
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

/**
 * "Write with AI" (since 1.125): the focus, the length, the sections and, when the deck has a primer, whether to improve
 * it; then the website writes a primer for the deck as it is now (synced first). The answer is a draft for the editor
 * ([onWritten]); nothing is saved here. The caller shows it only when the account's AI is set up and its primer limit
 * isn't 0; with today's uses spent the website's own words show in the dialog.
 */
@Composable
fun AiPrimerDialog(deckId: Long, primer: String?, onDismiss: () -> Unit, onWritten: (PrimerAiAnswer) -> Unit) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val state = remember { AiPrimerState(hasMine = !primer.isNullOrBlank()) }

    // The services and the models the website offers: its default service and model to start with.
    LaunchedEffect(Unit) {
        val status = c.webAi.status.value ?: runCatching { c.webAi.refreshStatus() }.getOrNull()
        state.services = status?.services.orEmpty()
        state.service = state.services.firstOrNull()
        val models = runCatching { c.webAi.models(null) }.getOrDefault(emptyList())
        state.models = models.ifEmpty { listOfNotNull(status?.defaultModel) }
        state.model = state.models.firstOrNull().orEmpty()
    }

    /** Another service: its own models, starting on the one it lists first. */
    fun pickService(service: AiService) {
        state.service = service
        state.error = null
        scope.launch {
            val models = runCatching { c.webAi.models(service.id) }.getOrDefault(emptyList())
            state.models = models
            state.model = models.firstOrNull().orEmpty()
        }
    }

    /** Asks the website for the primer; the answer goes to [onWritten] as a draft. */
    fun write() {
        state.working = true
        state.error = null
        scope.launch {
            try {
                val answer = c.webAi.primer(
                    deckId,
                    PrimerAiOptions(
                        focus = state.focus,
                        length = state.length,
                        // The website's own order, whatever order they were ticked in.
                        sections = aiSectionOptions.map { it.first }.filter { it in state.sections },
                        startFrom = if (state.keepMine) primer?.takeIf { it.isNotBlank() } else null,
                        // Only the owner's account has services to choose from; anyone else's key is the one saved.
                        provider = state.service?.id.takeIf { state.services.size > 1 },
                        model = state.model.ifBlank { null },
                    ),
                )
                state.working = false
                onWritten(answer)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.working = false
                state.error = e.message ?: "That didn't work."
            }
        }
    }

    AiPrimerDialogFrame(state, ::pickService, ::write, onDismiss)
}

/**
 * The "Write with AI" window itself: its choices and its buttons, without the website behind them (a screenshot test
 * draws this). Since 1.125.
 */
@Composable
internal fun AiPrimerDialogFrame(state: AiPrimerState, onService: (AiService) -> Unit, onWrite: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!state.working) onDismiss() },
        title = { Text("Write with AI") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                AiPrimerOptions(state, onService)
            }
        },
        confirmButton = { TextButton(onClick = onWrite, enabled = !state.working) { Text("Write") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !state.working) { Text("Cancel") } },
    )
}

/**
 * The choices in the "Write with AI" window: the service and the model, the focus, the length, the sections and what to
 * do with a primer the deck already has. Picking in it changes [state]. Since 1.125.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiPrimerOptions(state: AiPrimerState, onService: (AiService) -> Unit = {}) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // One service needs no choice; several are the owner's account, which can pick.
        val service = state.service
        if (state.services.size > 1 && service != null) {
            DropdownSelector("Service", service, state.services, { it.label }, onService, Modifier.fillMaxWidth(), enabled = !state.working)
        }
        if (state.models.isNotEmpty()) {
            DropdownSelector("Model", state.model, state.models, { it }, { state.model = it }, Modifier.fillMaxWidth(), enabled = !state.working)
        }
        ChoiceLine("Focus", aiFocusOptions, state.focus, !state.working) { state.focus = it }
        ChoiceLine("Length", aiLengthOptions, state.length, !state.working) { state.length = it }
        Text("Sections", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            aiSectionOptions.forEach { (id, label) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(enabled = !state.working) { state.toggleSection(id) },
                ) {
                    Checkbox(checked = id in state.sections, onCheckedChange = { state.toggleSection(id) }, enabled = !state.working)
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (state.hasMine) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(enabled = !state.working) { state.keepMine = !state.keepMine },
            ) {
                Checkbox(checked = state.keepMine, onCheckedChange = { state.keepMine = it }, enabled = !state.working)
                Text("Start from my primer", style = MaterialTheme.typography.bodyMedium)
            }
        }
        state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (state.working) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp))
                Text("Writing…", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** A row of chips for one choice ([ids] are the website's ids, the labels its words), with [label] before them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceLine(label: String, ids: List<Pair<String, String>>, selected: String, enabled: Boolean, onSelect: (String) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ids.forEach { (id, text) ->
            FilterChip(selected = selected == id, onClick = { onSelect(id) }, label = { Text(text) }, enabled = enabled)
        }
    }
}
