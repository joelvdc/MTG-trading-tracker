package com.mtgtrader

import com.mtgtrader.data.AiLimits
import com.mtgtrader.data.PrimerAiOptions
import com.mtgtrader.data.RecsAiRequest
import com.mtgtrader.data.RulesCard
import com.mtgtrader.data.RulesMessage
import com.mtgtrader.data.RulesRequest
import com.mtgtrader.data.SyncException
import com.mtgtrader.data.UpgradesRequest
import com.mtgtrader.data.WebAccountClient
import com.mtgtrader.data.WebLogin
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

/** The app's side of the website's AI (since 1.125), against a fake website: the answers it reads and the requests it sends. */
class WebAiTest {
    /** Acts like the website's AI addresses: one account, an answer for each address, or one [error] for all of them. */
    private class FakeAi : Interceptor {
        val seen = mutableListOf<Request>()

        /** When set, every AI address answers this status and body instead: how the website refuses. */
        var error: Pair<Int, String>? = null

        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            seen += req
            val path = req.url.encodedPath
            fun answer(code: Int, body: String) = Response.Builder()
                .request(req).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
            if (req.header("Authorization") != "Bearer tok123") return answer(401, """{"error":"Log in first."}""")
            error?.let { (code, body) -> return answer(code, body) }
            return when (path) {
                "/api/app/ai" -> answer(
                    200,
                    """{"available":true,"services":[{"id":"opencode-go","label":"OpenCode Go"},{"id":"mistral","label":"Mistral"}],""" +
                        """"provider":"opencode-go","defaultModel":"deepseek-v4.1-flash",""" +
                        """"limits":{"primer":20,"rules":100,"upgrades":20},"left":{"primer":7,"rules":99,"upgrades":4}}""",
                )
                "/api/app/ai/models" -> answer(
                    200,
                    if (req.url.queryParameter("feature") == "rules") """{"models":["deepseek-v4.1-flash"],"effort":"high","levels":{"deepseek-v4.1-flash":["low","high","max"]}}"""
                    else """{"models":["deepseek-v4.1-flash","mistral-large"],"levels":{"deepseek-v4.1-flash":["low","high","max"],"mistral-large":["low","medium","high"],"mistral-nano":["low","bogus"],"empty-model":[]}}""",
                )
                "/api/app/aiprimer" -> answer(
                    200,
                    """{"text":"# Game plan\n- Ramp early.","model":"deepseek-v4.1-flash","left":6,"seconds":41.2,""" +
                        """"outputTokens":1234,"reasoningTokens":88}""",
                )
                "/api/app/airules" -> answer(
                    200,
                    """{"text":"**Yes.** The trigger goes on the stack.","model":"deepseek-v4.1-flash","left":98,"seconds":9.5,""" +
                        """"outputTokens":700,"reasoningTokens":null,"rules":["603.6a","614.12"],""" +
                        """"effective":"November 6, 2026","rulesMissing":false}""",
                )
                "/api/app/aiupgrades" -> answer(
                    200,
                    """{"swaps":[{"cut":{"name":"Sol Ring","scryfallId":"cut-id","roles":["Ramp"]},""" +
                        """"add":{"name":"Arcane Signet","card":$CARD_JSON,"binder":"Trade binder","free":2,"roles":["Ramp"]},""" +
                        """"reason":"Cheaper ramp that stays in colour."}],"model":"deepseek-v4.1-flash","left":3,""" +
                        """"seconds":22.4,"outputTokens":900,"reasoningTokens":0}""",
                )
                "/api/app/airecs" -> answer(
                    200,
                    """{"result":{"source":"ai","fetchedAt":1764000000000,"sections":[{"key":"ramp","title":"Ramp","cards":[""" +
                        """{"name":"Sol Ring","card":null,"typeLine":"Artifact","cmc":1.0,"score":null,"synergy":null,""" +
                        """"decks":null,"potentialDecks":null,"isNew":false,"releasedAt":null,"reason":"Ramps early."}]}],""" +
                        """"note":null},"model":"deepseek-v4.1-flash","left":2,"seconds":30.1,"outputTokens":800,""" +
                        """"reasoningTokens":12}""",
                )
                else -> answer(404, """{"error":"No such address."}""")
            }
        }

        companion object {
            /** A printing as the website writes one (a stack's card). */
            private const val CARD_JSON =
                """{"scryfallId":"add-id","name":"Arcane Signet","setCode":"eld","setName":"Throne of Eldraine","collectorNumber":"331",""" +
                    """"rarity":"common","imageUrl":null,"cardmarketId":42,"fallbackEur":1.5,"fallbackEurFoil":2.5,"hasNonFoil":true,""" +
                    """"hasFoil":true,"foilType":null,"hasEtched":false,"flavorName":null,"cardmarketFoilId":null}"""
        }
    }

    private val site = FakeAi()
    private val client = WebAccountClient(OkHttpClient.Builder().addInterceptor(site).build(), "https://web.test/")
    private val login = WebLogin("joel", "tok123")

    @Test
    fun readsWhatTheAiCanDo() = runBlocking {
        val status = client.aiStatus(login)
        assertEquals(true, status.available)
        assertEquals(listOf("OpenCode Go", "Mistral"), status.services.map { it.label })
        assertEquals("opencode-go", status.provider)
        assertEquals("deepseek-v4.1-flash", status.defaultModel)
        assertEquals(AiLimits(20, 100, 20), status.limits)
        assertEquals(7, status.left.primer)
        assertEquals(99, status.left.rules)
        assertEquals(4, status.left.upgrades)
        assertEquals("/api/app/ai", site.seen.last().url.encodedPath)
        assertEquals("GET", site.seen.last().method)
    }

    @Test
    fun readsTheModelsOfAService() = runBlocking {
        val primer = client.aiModels(login, "primer", null)
        assertEquals(listOf("deepseek-v4.1-flash", "mistral-large"), primer.models)
        // A website from before the thinking level says none.
        assertNull(primer.effort)
        // Each model's own thinking levels; unknown levels and empty lists are dropped.
        assertEquals(
            mapOf(
                "deepseek-v4.1-flash" to listOf("low", "high", "max"),
                "mistral-large" to listOf("low", "medium", "high"),
                "mistral-nano" to listOf("low"),
            ),
            primer.levels,
        )
        // The feature asked for goes in the address, and with it the service; none means the account's own. max=1
        // tells the website this app knows the "max" level.
        assertEquals("primer", site.seen.last().url.queryParameter("feature"))
        assertEquals("1", site.seen.last().url.queryParameter("max"))
        assertNull(site.seen.last().url.queryParameter("provider"))
        client.aiModels(login, "upgrades", "mistral")
        assertEquals("upgrades", site.seen.last().url.queryParameter("feature"))
        assertEquals("1", site.seen.last().url.queryParameter("max"))
        assertEquals("mistral", site.seen.last().url.queryParameter("provider"))
    }

    @Test
    fun readsTheThinkingLevelTheFeatureLastUsed() = runBlocking {
        val rules = client.aiModels(login, "rules", null)
        assertEquals(listOf("deepseek-v4.1-flash"), rules.models)
        assertEquals("high", rules.effort)
        assertEquals(mapOf("deepseek-v4.1-flash" to listOf("low", "high", "max")), rules.levels)
    }

    @Test
    fun readsNoLevelsFromAWebsiteThatDoesNotSendThem() = runBlocking {
        // An older website answers no levels at all, or one that isn't an object: no model has its own levels then.
        site.error = 200 to """{"models":["m"]}"""
        assertTrue(client.aiModels(login, "primer", null).levels.isEmpty())
        site.error = 200 to """{"models":["m"],"levels":"none"}"""
        assertTrue(client.aiModels(login, "primer", null).levels.isEmpty())
    }

    @Test
    fun writesAPrimerWithTheChosenOptions() = runBlocking {
        val answer = client.aiPrimer(
            login,
            10710772,
            PrimerAiOptions(
                focus = "CEDH",
                length = "SHORT",
                sections = listOf("plan", "weak"),
                startFrom = "My own words.",
                provider = "mistral",
                model = "mistral-large",
                effort = "high",
            ),
        )
        assertEquals("# Game plan\n- Ramp early.", answer.text)
        assertEquals("deepseek-v4.1-flash", answer.model)
        assertEquals(6, answer.left)
        assertEquals(41.2, answer.seconds, 0.0)
        assertEquals(1234, answer.outputTokens)
        assertEquals(88, answer.reasoningTokens)

        val sent = sentJson()
        assertEquals("10710772", sent["deckId"]!!.jsonPrimitive.content)
        assertEquals("CEDH", sent["focus"]!!.jsonPrimitive.content)
        assertEquals("SHORT", sent["length"]!!.jsonPrimitive.content)
        assertEquals(listOf("plan", "weak"), sent["sections"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("My own words.", sent["startFrom"]!!.jsonPrimitive.content)
        assertEquals("mistral", sent["provider"]!!.jsonPrimitive.content)
        assertEquals("mistral-large", sent["model"]!!.jsonPrimitive.content)
        assertEquals("high", sent["effort"]!!.jsonPrimitive.content)
    }

    @Test
    fun sendsNoStartTextWhenTheDeckHasNone() = runBlocking {
        client.aiPrimer(login, -5, PrimerAiOptions(focus = "CASUAL", length = "FULL", sections = listOf("plan")))
        val sent = sentJson()
        assertTrue(sent["startFrom"] is JsonNull)
        assertTrue(sent["provider"] is JsonNull)
        assertTrue(sent["model"] is JsonNull)
        // No thinking level is left out altogether, as a website from before it knows no such field.
        assertFalse(sent.containsKey("effort"))
    }

    @Test
    fun sendsTheThinkingLevelOnlyWhenSet() = runBlocking {
        client.aiRules(login, RulesRequest(cards = listOf(RulesCard("Sol Ring")), effort = "medium"))
        assertEquals("medium", sentJson()["effort"]!!.jsonPrimitive.content)
        client.aiRules(login, RulesRequest(cards = listOf(RulesCard("Sol Ring"))))
        assertFalse(sentJson().containsKey("effort"))
        client.aiUpgrades(login, UpgradesRequest(deckId = 1, binders = null, effort = "low"))
        assertEquals("low", sentJson()["effort"]!!.jsonPrimitive.content)
        client.aiUpgrades(login, UpgradesRequest(deckId = 1, binders = null))
        assertFalse(sentJson().containsKey("effort"))
        client.aiRecs(login, RecsAiRequest(deckId = 1, effort = "high"))
        assertEquals("high", sentJson()["effort"]!!.jsonPrimitive.content)
        client.aiRecs(login, RecsAiRequest(deckId = 1))
        assertFalse(sentJson().containsKey("effort"))
    }

    @Test
    fun asksARulesQuestionWithItsCardsAndHistory() = runBlocking {
        val answer = client.aiRules(
            login,
            RulesRequest(
                cards = listOf(
                    RulesCard("Sol Ring", "sol-id", "battlefield", "me"),
                    RulesCard("Phyrexian Arena", zone = "hand", controller = "opponent"),
                    RulesCard("Lightning Bolt"),
                ),
                situation = "Does it trigger?",
                history = listOf(RulesMessage("user", "Earlier question."), RulesMessage("assistant", "**Yes.**")),
            ),
        )
        assertEquals("**Yes.** The trigger goes on the stack.", answer.text)
        assertEquals(listOf("603.6a", "614.12"), answer.rules)
        assertEquals("November 6, 2026", answer.effective)
        assertFalse(answer.rulesMissing)
        assertEquals(98, answer.left)
        assertEquals(9.5, answer.seconds, 0.0)
        assertNull(answer.reasoningTokens)

        val sent = sentJson()
        val cards = sent["cards"]!!.jsonArray
        assertEquals(3, cards.size)
        assertEquals("Sol Ring", cards[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("sol-id", cards[0].jsonObject["scryfallId"]!!.jsonPrimitive.content)
        assertEquals("battlefield", cards[0].jsonObject["zone"]!!.jsonPrimitive.content)
        assertEquals("me", cards[0].jsonObject["controller"]!!.jsonPrimitive.content)
        assertEquals("hand", cards[1].jsonObject["zone"]!!.jsonPrimitive.content)
        assertEquals("opponent", cards[1].jsonObject["controller"]!!.jsonPrimitive.content)
        assertTrue(cards[1].jsonObject["scryfallId"] is JsonNull)
        // A card with nothing said about where it is goes as "not specified", and whose it is as nobody's.
        assertEquals("none", cards[2].jsonObject["zone"]!!.jsonPrimitive.content)
        assertEquals("none", cards[2].jsonObject["controller"]!!.jsonPrimitive.content)
        assertEquals("Does it trigger?", sent["situation"]!!.jsonPrimitive.content)
        val history = sent["history"]!!.jsonArray
        assertEquals(listOf("user", "assistant"), history.map { it.jsonObject["role"]!!.jsonPrimitive.content })
        assertEquals("**Yes.**", history[1].jsonObject["content"]!!.jsonPrimitive.content)
    }

    @Test
    fun readsTheRulesItWasGiven() = runBlocking {
        site.error = 200 to """{"text":"It depends.","rulesMissing":true,"effective":null,"rules":[],"left":50}"""
        val answer = client.aiRules(login, RulesRequest(cards = listOf(RulesCard("Sol Ring")), situation = ""))
        assertTrue(answer.rulesMissing)
        assertNull(answer.effective)
        assertTrue(answer.rules.isEmpty())
        assertEquals(50, answer.left)
    }

    @Test
    fun suggestsSwapsFromTheOwnersCards() = runBlocking {
        val answer = client.aiUpgrades(
            login,
            UpgradesRequest(deckId = -5, binders = listOf("b1", "unsorted"), skipOtherDecks = true, swaps = 5, keepBracket = true, wishes = "More draw.", model = "deepseek-v4.1-flash"),
        )
        val swap = answer.swaps.single()
        assertEquals("Sol Ring", swap.cut.name)
        assertEquals(listOf("Ramp"), swap.cut.roles)
        assertEquals("Arcane Signet", swap.add.name)
        assertEquals("Trade binder", swap.add.binder)
        assertEquals(2, swap.add.free)
        assertEquals("Arcane Signet", swap.add.card?.name)
        assertEquals("Cheaper ramp that stays in colour.", swap.reason)
        assertEquals(3, answer.left)

        val sent = sentJson()
        assertEquals("-5", sent["deckId"]!!.jsonPrimitive.content)
        assertEquals(listOf("b1", "unsorted"), sent["binders"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("true", sent["skipOtherDecks"]!!.jsonPrimitive.content)
        assertEquals("5", sent["swaps"]!!.jsonPrimitive.content)
        assertEquals("true", sent["keepBracket"]!!.jsonPrimitive.content)
        assertEquals("More draw.", sent["wishes"]!!.jsonPrimitive.content)
    }

    @Test
    fun everyBinderGoesAsNothing() = runBlocking {
        site.error = 200 to """{"swaps":[],"model":"m","left":19}"""
        client.aiUpgrades(login, UpgradesRequest(deckId = 1, binders = null))
        // Null binders is "every binder", so it must be said rather than left out; the rest fills in.
        val sent = sentJson()
        assertTrue(sent["binders"] is JsonNull)
        assertEquals("10", sent["swaps"]!!.jsonPrimitive.content)
        assertEquals("true", sent["skipOtherDecks"]!!.jsonPrimitive.content)
        assertEquals("", sent["wishes"]!!.jsonPrimitive.content)
    }

    @Test
    fun readsCardRecommendationsWithTheirReasons() = runBlocking {
        val answer = client.aiRecs(login, RecsAiRequest(deckId = -5, wishes = "Tokens.", maxPrice = 12.5, keepBracket = true))
        assertEquals("ai", answer.result.source)
        assertEquals(1764000000000, answer.result.fetchedAt)
        val card = answer.result.sections.single().cards.single()
        assertEquals("Ramp", answer.result.sections.single().title)
        assertEquals("Sol Ring", card.name)
        assertEquals("Ramps early.", card.reason)
        assertNull(card.card)
        assertEquals(2, answer.left)
        assertEquals(12, answer.reasoningTokens)

        val sent = sentJson()
        assertEquals("Tokens.", sent["wishes"]!!.jsonPrimitive.content)
        assertEquals("12.5", sent["maxPrice"]!!.jsonPrimitive.content)
        assertEquals("true", sent["keepBracket"]!!.jsonPrimitive.content)
    }

    @Test
    fun noPriceLimitGoesAsNothing() = runBlocking {
        client.aiRecs(login, RecsAiRequest(deckId = -5))
        assertTrue(sentJson()["maxPrice"] is JsonNull)
    }

    @Test
    fun tellsWhatTheWebsiteSaidWhenItRefuses() = runBlocking {
        site.error = 400 to """{"error":"You've written 20 primers with AI today; more tomorrow."}"""
        try {
            client.aiPrimer(login, -5, PrimerAiOptions())
            fail()
        } catch (e: IOException) {
            assertEquals("You've written 20 primers with AI today; more tomorrow.", e.message)
        }
        // A refusal that says nothing still says which answer it was.
        site.error = 500 to "not JSON at all"
        try {
            client.aiRecs(login, RecsAiRequest(deckId = -5))
            fail()
        } catch (e: IOException) {
            assertEquals("The website answered 500", e.message)
        }
    }

    @Test
    fun aLostLoginIsTheSameEverywhere() = runBlocking {
        try {
            client.aiStatus(WebLogin("joel", "old-token"))
            fail()
        } catch (e: SyncException) {
            assertTrue(e.message!!.contains("no longer accepts"))
        }
    }

    /** The body of the last request sent, as JSON. */
    private fun sentJson() = Json.parseToJsonElement(Buffer().also { site.seen.last().body!!.writeTo(it) }.readUtf8()).jsonObject
}
