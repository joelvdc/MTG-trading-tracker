package com.mtgtrader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mtgtrader.container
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

    /** The service to name in the request: only the owner's account has several to choose from. */
    fun provider(): String? = service?.id.takeIf { services.size > 1 }

    /** The model to name in the request, or null so the website picks (its default, or the account's last for the feature). */
    fun modelOrNull(): String? = model.ifBlank { null }
}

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
        val models = runCatching { c.webAi.models(feature, null) }.getOrDefault(emptyList())
        state.models = models.ifEmpty { listOfNotNull(status?.defaultModel) }
        state.model = state.models.firstOrNull().orEmpty()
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
        val offered = runCatching { web.models(picker.feature, service.id) }.getOrDefault(emptyList())
        picker.models = offered
        picker.model = offered.firstOrNull().orEmpty()
    }
}

/**
 * The AI's service and model as two drop-downs, the service only when there is a choice (the owner's account): picking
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
        }
    }
}
