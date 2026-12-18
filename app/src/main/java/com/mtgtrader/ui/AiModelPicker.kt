package com.mtgtrader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mtgtrader.container
import com.mtgtrader.data.AiModelList
import com.mtgtrader.data.AiService
import com.mtgtrader.data.WebAi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Which service and model an AI request is written with: what the website offers for [feature] ("primer", "rules",
 * "upgrades"; recommendations and upgrades share "upgrades"), starting on the service the account's key is for and the
 * model it last wrote that feature with.
 */
class AiModelPickerState(val feature: String) {
    /** The services the website offers: the owner's account's own, or its key's alone. */
    var services by mutableStateOf<List<AiService>>(emptyList())

    /** The service picked; null before the website said which ones there are. */
    var service by mutableStateOf<AiService?>(null)

    /** The models [service] offers for [feature], the last one written with first. */
    var models by mutableStateOf<List<String>>(emptyList())

    /** The model picked; "" until there is a list (the website's own default then). */
    var model by mutableStateOf("")

    /** The thinking level picked: one of [EFFORTS]'s ids, the feature's own default until the website says what it last used. */
    var effort by mutableStateOf(defaultEffort(feature))

    /** Each model's own thinking levels as the website listed them; empty from a website that doesn't say (every model has low, medium and high then). */
    var levels by mutableStateOf<Map<String, List<String>>>(emptyMap())

    /** The service to name in the request: only the owner's account has several to choose from. */
    fun provider(): String? = service?.id.takeIf { services.size > 1 }

    /** The model to name in the request, or null so the website picks (its default, or the account's last for the feature). */
    fun modelOrNull(): String? = model.ifBlank { null }

    /** The thinking level to name in the request (the picked one, fitted to the model's [efforts]), or null before there is a model list (the website's own default then). */
    fun effortOrNull(): String? = effortShown().takeIf { models.isNotEmpty() }

    /**
     * The thinking levels the chosen model has, as [EFFORTS] entries, lowest first: its own from [levels], or low,
     * medium and high when the website listed none for it.
     */
    fun efforts(): List<Pair<String, String>> {
        val own = levels[model].orEmpty().filter { id -> EFFORTS.any { it.first == id } }
        val ids = own.ifEmpty { listOf("low", "medium", "high") }
        return EFFORTS.filter { it.first in ids }
    }

    /**
     * The thinking level shown and sent: the picked [effort] when the model has it, else the nearest lower one in
     * [EFFORTS] order that it has (Max becomes High, Medium becomes Low), else its first level. [effort] itself stays
     * what was picked, so switching back to a model that has the level shows it again.
     */
    fun effortShown(): String {
        val have = efforts().map { it.first }
        if (effort in have) return effort
        val upTo = EFFORTS.map { it.first }.take(EFFORTS.indexOfFirst { it.first == effort } + 1)
        return upTo.reversed().firstOrNull { it in have } ?: have.firstOrNull() ?: effort
    }

    companion object {
        /** The thinking levels as the website's ids and the app's words, lowest first. */
        val EFFORTS = listOf("low" to "Low", "medium" to "Medium", "high" to "High", "max" to "Max")

        /** The level a feature starts on: rules questions need more thought than primers and upgrades. */
        fun defaultEffort(feature: String): String = if (feature == "rules") "medium" else "low"
    }
}

/** The level to start on: the website's [said] when it is one of [AiModelPickerState.EFFORTS], else [feature]'s default. */
private fun startEffort(feature: String, said: String?): String =
    said?.takeIf { s -> AiModelPickerState.EFFORTS.any { it.first == s } } ?: AiModelPickerState.defaultEffort(feature)

/**
 * [feature]'s picker, loaded once (since the website remembers each feature's last model): the services the website
 * offers, the first of them, and its models for the feature, the one last written with first.
 */
@Composable
fun rememberAiModelPicker(feature: String): AiModelPickerState {
    val c = LocalContext.current.container
    val state = remember(feature) { AiModelPickerState(feature) }
    LaunchedEffect(feature) {
        val status = c.webAi.status.value ?: runCatching { c.webAi.refreshStatus() }.getOrNull()
        state.services = status?.services.orEmpty()
        state.service = state.services.firstOrNull()
        val offered = runCatching { c.webAi.models(feature, null) }.getOrDefault(AiModelList(emptyList()))
        state.models = offered.models.ifEmpty { listOfNotNull(status?.defaultModel) }
        state.levels = offered.levels
        state.model = state.models.firstOrNull().orEmpty()
        state.effort = startEffort(feature, offered.effort)
    }
    return state
}

/**
 * Switches the picker to [service], loading its own models for the feature in [scope] and starting on the one it lists
 * first (the website's default, or what the account last wrote the feature with).
 */
fun AiModelPickerState.pickService(web: WebAi, scope: CoroutineScope, service: AiService) {
    val picker = this
    picker.service = service
    scope.launch {
        val offered = runCatching { web.models(picker.feature, service.id) }.getOrDefault(AiModelList(emptyList()))
        picker.models = offered.models
        picker.levels = offered.levels
        picker.model = offered.models.firstOrNull().orEmpty()
        // The thinking level stays as picked: it isn't a service's own.
    }
}

/**
 * The AI's service, model and thinking level as drop-downs, the service only when there is a choice (the owner's account): picking
 * one calls [onService] so the caller can load that service's models. [enabled] is false while the website is writing.
 */
@Composable
fun AiModelPicker(
    state: AiModelPickerState,
    enabled: Boolean,
    onService: (AiService) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // One service needs no choice; several are the owner's account, which can pick.
        val service = state.service
        if (state.services.size > 1 && service != null) {
            DropdownSelector("Service", service, state.services, { it.label }, onService, Modifier.fillMaxWidth(), enabled = enabled)
        }
        if (state.models.isNotEmpty()) {
            DropdownSelector("Model", state.model, state.models, { it }, { state.model = it }, Modifier.fillMaxWidth(), enabled = enabled)
            // The thinking levels the model has; the shown one is the picked level fitted to them.
            val efforts = state.efforts()
            DropdownSelector(
                "Thinking",
                efforts.firstOrNull { it.first == state.effortShown() } ?: efforts.first(),
                efforts,
                { it.second },
                { state.effort = it.first },
                Modifier.fillMaxWidth(),
                enabled = enabled,
            )
        }
    }
}

/**
 * The folded picker's one line (since 1.137): the service's label (only when there is a choice of services), the
 * model and the thinking level's label as it is shown (the picked level fitted to the model's own), as
 * "Mistral · mistral-5-flash · High".
 */
internal fun aiModelPickerLine(state: AiModelPickerState): String = buildList {
    if (state.services.size > 1) state.service?.let { add(it.label) }
    if (state.model.isNotBlank()) add(state.model)
    add(AiModelPickerState.EFFORTS.firstOrNull { it.first == state.effortShown() }?.second ?: AiModelPickerState.EFFORTS.first().second)
}.joinToString(" · ")

/**
 * The rules chat's AI picker (since 1.137): folded to one line while the owner writes, so the messages keep the room
 * above the keyboard; a tap unfolds the drop-downs, and "Hide" folds them again. The other screens keep the plain
 * [AiModelPicker]. While the models are still loading there is no line to fold, so the plain picker shows.
 */
@Composable
fun FoldingAiModelPicker(
    state: AiModelPickerState,
    enabled: Boolean,
    onService: (AiService) -> Unit,
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.models.isEmpty()) {
        AiModelPicker(state, enabled, onService, modifier)
        return
    }
    if (open) {
        // The drop-downs with the arrow that folds them beside them, so unfolding costs no extra row.
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            AiModelPicker(state, enabled, onService, Modifier.weight(1f))
            IconButton(onClick = { onOpen(false) }) { Icon(Icons.Default.ExpandLess, "Hide") }
        }
    } else {
        Row(
            modifier.fillMaxWidth().clickable { onOpen(true) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                aiModelPickerLine(state),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Default.ExpandMore, "Change the AI")
        }
    }
}
