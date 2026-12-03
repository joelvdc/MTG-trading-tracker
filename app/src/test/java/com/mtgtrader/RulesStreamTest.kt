package com.mtgtrader

import com.mtgtrader.data.RulesCard
import com.mtgtrader.data.RulesRequest
import com.mtgtrader.data.WebAccountClient
import com.mtgtrader.data.WebLogin
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

/** The stream's content type, as the website sends it. */
private const val NDJSON = "application/x-ndjson; charset=utf-8"

/** A finished rules answer, as the stream's last line gives it (and as the website answers without streaming). */
private const val RULES_ANSWER =
    """{"text":"**Yes.** The trigger goes on the stack.","model":"deepseek-v4.1-flash","left":97,""" +
        """"seconds":9.5,"outputTokens":700,"reasoningTokens":null,"rules":["603.6a","614.12"],""" +
        """"effective":"November 6, 2026","rulesMissing":false}"""

/**
 * A rules answer that streams (since 1.127): the website answers one JSON object a line, so the app can say which step it
 * is on and show the answer as it is written, then read the finished answer from the last line.
 */
class RulesStreamTest {
    /** Acts like the website's rules address: [body] with [type], for every request. */
    private class FakeStream(var status: Int = 200, var body: String = "", var type: String = NDJSON) : Interceptor {
        val seen = mutableListOf<Request>()

        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            seen += req
            return Response.Builder()
                .request(req).protocol(Protocol.HTTP_1_1).code(status).message("")
                .body(body.toResponseBody(type.toMediaType()))
                .build()
        }
    }

    private val site = FakeStream()
    private val client = WebAccountClient(OkHttpClient.Builder().addInterceptor(site).build(), "https://web.test/")
    private val login = WebLogin("joel", "tok123")
    private val question = RulesRequest(cards = listOf(RulesCard("Sol Ring", "sol-id", "battlefield", "me")), situation = "Does it trigger?")

    @Test
    fun readsTheStagesAndThePiecesAsTheyCome() = runBlocking {
        site.body = listOf(
            """{"stage":"cards"}""",
            """{"stage":"rules"}""",
            """{"stage":"thinking"}""",
            """{"stage":"writing"}""",
            """{"text":"**Yes.** "}""",
            """{"text":"The trigger goes on the stack."}""",
            """{"done":$RULES_ANSWER}""",
        ).joinToString("\n") + "\n"
        val stages = mutableListOf<String>()
        val pieces = mutableListOf<String>()

        val answer = client.aiRulesStream(login, question, onStage = { stages += it }, onText = { pieces += it })

        // In the order the website sent them, and then the whole answer from the last line.
        assertEquals(listOf("cards", "rules", "thinking", "writing"), stages)
        assertEquals(listOf("**Yes.** ", "The trigger goes on the stack."), pieces)
        assertEquals("**Yes.** The trigger goes on the stack.", answer.text)
        assertEquals("deepseek-v4.1-flash", answer.model)
        assertEquals(listOf("603.6a", "614.12"), answer.rules)
        assertEquals("November 6, 2026", answer.effective)
        assertEquals(97, answer.left)
        assertEquals(9.5, answer.seconds, 0.0)
        // The question goes to the rules address as it always did, and asks for the stream.
        assertEquals("/api/app/airules", site.seen.last().url.encodedPath)
        assertEquals("POST", site.seen.last().method)
        val sent = sentJson()
        assertEquals("true", sent["stream"]!!.jsonPrimitive.content)
        assertEquals("Does it trigger?", sent["situation"]!!.jsonPrimitive.content)
        assertEquals("Sol Ring", sent["cards"]!!.jsonArray[0].jsonObject["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun anErrorLineIsTheFailure() = runBlocking {
        site.body = """{"stage":"cards"}""" + "\n" +
            """{"error":"You've written 100 rules questions with AI today; more tomorrow."}""" + "\n"
        val stages = mutableListOf<String>()
        try {
            client.aiRulesStream(login, question, onStage = { stages += it }, onText = { fail("no piece was sent") })
            fail()
        } catch (e: IOException) {
            assertEquals("You've written 100 rules questions with AI today; more tomorrow.", e.message)
        }
        // What came before the error was reported as it came.
        assertEquals(listOf("cards"), stages)
    }

    @Test
    fun aWebsiteThatDoesNotStreamStillAnswers() = runBlocking {
        site.type = "application/json"
        site.body = RULES_ANSWER
        val stages = mutableListOf<String>()
        val pieces = mutableListOf<String>()

        val answer = client.aiRulesStream(login, question, onStage = { stages += it }, onText = { pieces += it })

        assertEquals("**Yes.** The trigger goes on the stack.", answer.text)
        assertEquals(97, answer.left)
        assertTrue(stages.isEmpty())
        assertTrue(pieces.isEmpty())
    }

    @Test
    fun aStreamThatStopsEarlySaysSo() = runBlocking {
        site.body = """{"stage":"cards"}""" + "\n" + """{"text":"**Yes.**"}""" + "\n"
        try {
            client.aiRulesStream(login, question, onStage = {}, onText = {})
            fail()
        } catch (e: IOException) {
            assertEquals("The answer stopped before it was finished; try again.", e.message)
        }
    }

    /** The body of the last request sent, as JSON. */
    private fun sentJson() = Json.parseToJsonElement(Buffer().also { site.seen.last().body!!.writeTo(it) }.readUtf8()).jsonObject
}
