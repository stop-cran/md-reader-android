package io.github.stopcran.mdreader.data

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import io.github.stopcran.mdreader.core.reading.NavigationSession
import io.github.stopcran.mdreader.core.reading.ReadingPosition
import io.github.stopcran.mdreader.core.reading.Visit
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReadingStateStoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val name = "reading-state-test.db"
    private val opened = mutableListOf<DocumentDatabase>()

    @After
    fun finish() {
        opened.forEach { it.close() }
        context.deleteDatabase(name)
    }

    private fun database() = Room.databaseBuilder(context, DocumentDatabase::class.java, name)
        .addMigrations(MIGRATION_1_2)
        .allowMainThreadQueries()
        .build()
        .also { opened += it }

    private fun position(offset: Int, fraction: Float = 0.5f) =
        ReadingPosition(offset, 3, fraction, 0.25f, 7, 9, duplicateOrdinal = 2, duplicateCount = 4)

    @Test
    fun `migration from the exported version 1 schema keeps documents and adds reading state`() {
        val schema = Json.parseToJsonElement(
            File("schemas/io.github.stopcran.mdreader.data.DocumentDatabase/1.json").readText(),
        ).jsonObject.getValue("database").jsonObject
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema.getValue("entities").jsonArray.forEach { entity ->
                val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                val sql = entity.jsonObject.getValue("createSql").jsonPrimitive.content
                db.execSQL(sql.replace("\${TABLE_NAME}", table))
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL(
                "INSERT INTO documents VALUES ('web:a', 'https://example.com/a.md', 'https://example.com/a.md', " +
                    "'a.md', 'f.document', 1, NULL, NULL, 3, 2)",
            )
            db.version = 1
        }

        val database = database()
        assertEquals("a.md", database.documents().document("web:a")?.title)
        val store = ReadingStateStore(database)
        assertTrue(store.session().isClosed)
        store.saveSession(NavigationSession().open(Visit.opened("v1", "https://example.com/a.md", "web:a", null, null)))
        assertEquals("v1", store.session().current?.id)
    }

    @Test
    fun `session with per-visit positions survives reopening the database`() {
        val first = ReadingStateStore(database())
        val a = Visit.opened("1", "https://example.com/a.md", "web:a", null, null)
        val b = Visit.opened("2", "https://example.com/b.md#part", "web:b", "part", null)
        val again = Visit.opened("3", "https://example.com/a.md", "web:a", null, null)
        first.saveSession(NavigationSession().open(a).push(b).push(again))
        first.checkpoint("1", "web:a", position(10))
        first.checkpoint("3", "web:a", position(30))
        first.fragmentApplied("2")
        first.checkpoint("gone", "web:c", position(99))
        opened.single().close()
        opened.clear()

        val restored = ReadingStateStore(database())
        val session = restored.session()
        assertEquals(listOf("1", "2", "3"), session.visits.map { it.id })
        assertEquals(position(10), session.visits[0].position)
        assertNull(session.visits[1].position)
        assertFalse(session.visits[1].fragmentPending)
        assertEquals("part", session.visits[1].fragment)
        assertEquals(position(30), session.visits[2].position)
        assertEquals(position(30), restored.position("web:a"))
        assertEquals(position(99), restored.position("web:c"))

        restored.saveSession(session.back().back().back())
        assertTrue(restored.session().isClosed)
        assertEquals(position(30), restored.position("web:a"))
    }
}
