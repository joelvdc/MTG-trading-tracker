package com.mtgtrader

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mtgtrader.data.AppDatabase
import com.mtgtrader.data.ScryCard
import com.mtgtrader.data.ScryFace
import com.mtgtrader.data.SyncSchema
import com.mtgtrader.data.toInfo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** 1.143: the back's numbers in the card details, and two-sided cards in decks looked up again once for them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class Release143StorageTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun face(type: String, power: String? = null, toughness: String? = null, loyalty: String? = null) =
        ScryFace(typeLine = type, power = power, toughness = toughness, loyalty = loyalty)

    private fun card(vararg faces: ScryFace) = ScryCard(id = "x", name = "X", set = "tst", typeLine = faces.joinToString(" // ") { it.typeLine }, cardFaces = faces.toList().takeIf { it.isNotEmpty() })

    @Test
    fun theBacksNumbersAreKept() {
        assertEquals("5/4", card(face("Creature — Human", "2", "2"), face("Creature — Werewolf", "5", "4")).toInfo().backStats)
        assertEquals("4", card(face("Creature — Human", "2", "2"), face("Legendary Planeswalker — Human", loyalty = "4")).toInfo().backStats)
        assertEquals("", card(face("Artifact"), face("Land")).toInfo().backStats)
        assertNull(card().toInfo().backStats)
    }

    /** A version 32 database exactly as Room made it, from the exported schema. */
    private fun createVersion32(file: File, fill: (SQLiteDatabase) -> Unit) {
        val schema = Json.parseToJsonElement(File("schemas/com.mtgtrader.data.AppDatabase/32.json").readText()).jsonObject.getValue("database").jsonObject
        val sql = SQLiteDatabase.openOrCreateDatabase(file, null)
        for (e in schema.getValue("entities").jsonArray) {
            val table = e.jsonObject.getValue("tableName").jsonPrimitive.content
            sql.execSQL(e.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            e.jsonObject["indices"]?.jsonArray?.forEach { i -> sql.execSQL(i.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table)) }
        }
        for (q in schema.getValue("setupQueries").jsonArray) sql.execSQL(q.jsonPrimitive.content)
        fill(sql)
        sql.version = 32
        sql.close()
    }

    @Test
    fun updatingFromVersion32KeepsTheDetailsAndLooksTwoSidedCardsUpOnce() = runBlocking {
        val file = context.getDatabasePath("update-33.db").apply { parentFile?.mkdirs(); delete() }
        createVersion32(file) { sql ->
            for ((id, type) in listOf("two" to "Creature — Human // Creature — Werewolf", "one" to "Artifact", "loose" to "Creature — Human // Land")) sql.execSQL(
                "INSERT INTO card_info (scryfallId, colors, colorIdentity, typeLine, cmc, fetchedAt, manaCost, producedMana, oracleText, tokens, layout) " +
                    "VALUES ('$id', '', '', '$type', 2.0, 5, '{2}', '', 'Kept', '', 'normal')"
            )
            // "loose" is in no deck: nothing needs its back.
            for (id in listOf("two", "one")) sql.execSQL(
                "INSERT INTO deck_cards (deckId, quantity, category, types, cmc, commander, foil, etched, gameChanger, addedInApp, maybeboard, categories, lineUid, scryfallId, name, " +
                    "setCode, setName, collectorNumber, rarity, hasNonFoil, hasFoil, hasEtched) VALUES (7, 1, '', 'Creature', 2.0, 0, 0, 0, 0, 0, 0, '', '$id', '$id', '$id', 'tst', 'Test', '1', 'common', 1, 0, 0)"
            )
        }
        val updated = Room.databaseBuilder(context, AppDatabase::class.java, "update-33.db")
            .addMigrations(AppDatabase.MIGRATION_32_33)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) = SyncSchema.install(db)
            })
            .build()
        try {
            val dao = updated.cardInfoDao()
            assertEquals(listOf("two"), dao.missing())
            val before = dao.deckStats(7).associateBy { it.name }
            assertEquals("Kept", before.getValue("two").oracleText)
            assertNull(before.getValue("two").backStats)
            dao.putAll(listOf(card(face("Creature — Human", "2", "2"), face("Creature — Werewolf", "5", "4")).toInfo().copy(scryfallId = "two", manaCost = "{2}", producedMana = "")))
            assertEquals(emptyList<String>(), dao.missing())
            assertEquals("5/4", dao.deckStats(7).single { it.name == "two" }.backStats)
            // Since 1.145: a battle saved without its defense is looked up again, once.
            val battle = card(face("Battle — Siege"), face("Creature — Beast", "4", "4")).toInfo().copy(scryfallId = "two", manaCost = "{2}", producedMana = "")
            dao.putAll(listOf(battle.copy(backStats = "4/4")))
            assertEquals(listOf("two"), dao.missing())
            dao.putAll(listOf(battle))
            assertEquals(emptyList<String>(), dao.missing())
        } finally {
            updated.close()
        }
    }
}
