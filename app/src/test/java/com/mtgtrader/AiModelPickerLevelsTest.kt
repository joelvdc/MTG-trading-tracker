package com.mtgtrader

import com.mtgtrader.data.AiService
import com.mtgtrader.ui.AiModelPickerState
import com.mtgtrader.ui.aiModelPickerLine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The picker's thinking levels per model (since the website lists them): a model offers only its own levels, and the
 * picked level is shown and sent fitted to them while the pick itself stays what was picked.
 */
class AiModelPickerLevelsTest {

    /** A rules picker on [model] with the website's [levels] and [effort] picked. */
    private fun picker(model: String, levels: Map<String, List<String>>, effort: String) = AiModelPickerState("rules").apply {
        services = listOf(AiService("mistral", "Mistral"))
        service = services.first()
        models = listOf("mistral-5-flash", "mistral-large-4")
        this.model = model
        this.levels = levels
        this.effort = effort
    }

    @Test
    fun effortsAreTheModelsOwn() {
        val levels = mapOf("mistral-5-flash" to listOf("low", "high", "max"))
        // The model's own levels, in the app's words, lowest first.
        assertEquals(
            listOf("low" to "Low", "high" to "High", "max" to "Max"),
            picker("mistral-5-flash", levels, "high").efforts(),
        )
        // A model the website listed no levels for has low, medium and high.
        assertEquals(
            listOf("low" to "Low", "medium" to "Medium", "high" to "High"),
            picker("mistral-large-4", levels, "high").efforts(),
        )
        // A website that lists no levels at all leaves every model at low, medium and high.
        assertEquals(
            listOf("low" to "Low", "medium" to "Medium", "high" to "High"),
            picker("mistral-5-flash", emptyMap(), "high").efforts(),
        )
    }

    @Test
    fun mediumIsShownAndSentAsLowOnALowHighMaxModel() {
        val p = picker("mistral-5-flash", mapOf("mistral-5-flash" to listOf("low", "high", "max")), "medium")
        // Medium isn't the model's: the nearest lower level it has is shown and sent, but the pick stays Medium.
        assertEquals("low", p.effortShown())
        assertEquals("low", p.effortOrNull())
        assertEquals("medium", p.effort)
    }

    @Test
    fun backToMediumOnAModelThatHasIt() {
        val p = picker("mistral-5-flash", mapOf("mistral-5-flash" to listOf("low", "high", "max")), "medium")
        p.model = "mistral-large-4"
        // The pick never changed, so a model with Medium shows and sends it again.
        assertEquals("medium", p.effortShown())
        assertEquals("medium", p.effortOrNull())
    }

    @Test
    fun maxIsShownAsHighOnAModelWithoutMax() {
        val p = picker("mistral-large-4", mapOf("mistral-large-4" to listOf("low", "medium", "high")), "max")
        assertEquals("high", p.effortShown())
        assertEquals("high", p.effortOrNull())
        assertEquals("max", p.effort)
    }

    @Test
    fun foldedLineShowsTheFittedLevel() {
        val levels = mapOf("mistral-5-flash" to listOf("low", "high", "max"))
        // One service needs no name; the line is the model and the thinking level shown.
        assertEquals("mistral-5-flash · Max", aiModelPickerLine(picker("mistral-5-flash", levels, "max")))
        assertEquals("mistral-5-flash · Low", aiModelPickerLine(picker("mistral-5-flash", levels, "medium")))
    }
}
