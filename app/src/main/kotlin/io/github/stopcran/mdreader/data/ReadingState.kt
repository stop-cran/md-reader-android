package io.github.stopcran.mdreader.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.stopcran.mdreader.core.reading.NavigationSession
import io.github.stopcran.mdreader.core.reading.ReadingPosition
import io.github.stopcran.mdreader.core.reading.Visit

data class StoredPosition(
    val sourceOffset: Int,
    val sourceLine: Int,
    val blockFraction: Float,
    val documentFraction: Float,
    val blockFingerprint: Int,
    val documentFingerprint: Int,
    val duplicateOrdinal: Int,
    val duplicateCount: Int,
) {
    fun toPosition() = ReadingPosition(
        sourceOffset, sourceLine, blockFraction, documentFraction, blockFingerprint, documentFingerprint,
        duplicateOrdinal, duplicateCount,
    )
}

fun ReadingPosition.stored() = StoredPosition(
    sourceOffset, sourceLine, blockFraction, documentFraction, blockFingerprint, documentFingerprint,
    duplicateOrdinal, duplicateCount,
)

/** One back-stack visit; [ordinal] orders the stack (0 = root). An empty table means the document was closed. */
@Entity(tableName = "navigation_visits")
data class VisitRecord(
    @PrimaryKey val visitId: String,
    val ordinal: Int,
    val url: String,
    val identity: String,
    val fragment: String?,
    val fragmentPending: Boolean,
    @Embedded(prefix = "position_") val position: StoredPosition?,
)

/** Latest position per document, used when the same file or URL is opened again. */
@Entity(tableName = "reading_positions")
data class DocumentPositionRecord(
    @PrimaryKey val identity: String,
    @Embedded val position: StoredPosition,
    val updatedAt: Long,
)

@Dao
interface ReadingStateDao {
    @Query("SELECT * FROM navigation_visits ORDER BY ordinal")
    fun visits(): List<VisitRecord>

    @Query("DELETE FROM navigation_visits")
    fun clearVisits()

    @Insert
    fun insertVisits(visits: List<VisitRecord>)

    @Query(
        "UPDATE navigation_visits SET position_sourceOffset = :sourceOffset, position_sourceLine = :sourceLine, " +
            "position_blockFraction = :blockFraction, position_documentFraction = :documentFraction, " +
            "position_blockFingerprint = :blockFingerprint, position_documentFingerprint = :documentFingerprint, " +
            "position_duplicateOrdinal = :duplicateOrdinal, position_duplicateCount = :duplicateCount " +
            "WHERE visitId = :visitId",
    )
    @Suppress("LongParameterList")
    fun visitPosition(
        visitId: String,
        sourceOffset: Int,
        sourceLine: Int,
        blockFraction: Float,
        documentFraction: Float,
        blockFingerprint: Int,
        documentFingerprint: Int,
        duplicateOrdinal: Int,
        duplicateCount: Int,
    )

    @Query("UPDATE navigation_visits SET fragmentPending = 0 WHERE visitId = :visitId")
    fun fragmentApplied(visitId: String)

    @Query("SELECT * FROM reading_positions WHERE identity = :identity")
    fun position(identity: String): DocumentPositionRecord?

    @Upsert
    fun savePosition(position: DocumentPositionRecord)
}

/** Serializes durable reading-state writes; callers run it off the main thread. */
class ReadingStateStore(
    private val database: DocumentDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao get() = database.readingState()

    @Synchronized
    fun session(): NavigationSession = NavigationSession(dao.visits().map { record ->
        Visit(record.visitId, record.url, record.identity, record.fragment, record.fragmentPending,
            record.position?.toPosition())
    })

    /** Replaces the persisted stack; called on every navigation action. */
    @Synchronized
    fun saveSession(session: NavigationSession) = database.runInTransaction {
        dao.clearVisits()
        dao.insertVisits(session.visits.mapIndexed { index, visit ->
            VisitRecord(visit.id, index, visit.url, visit.identity, visit.fragment, visit.fragmentPending,
                visit.position?.stored())
        })
    }

    /** Checkpoints a scroll position for its visit (if still in the stack) and for its document. */
    @Synchronized
    fun checkpoint(visitId: String, identity: String, position: ReadingPosition) = database.runInTransaction {
        with(position) {
            dao.visitPosition(visitId, sourceOffset, sourceLine, blockFraction, documentFraction,
                blockFingerprint, documentFingerprint, duplicateOrdinal, duplicateCount)
        }
        dao.savePosition(DocumentPositionRecord(identity, position.stored(), clock()))
    }

    @Synchronized
    fun fragmentApplied(visitId: String) = dao.fragmentApplied(visitId)

    @Synchronized
    fun position(identity: String): ReadingPosition? = dao.position(identity)?.position?.toPosition()
}

/** Adds #6 reading-state tables; #5's tables are unchanged. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `navigation_visits` (`visitId` TEXT NOT NULL, `ordinal` INTEGER NOT NULL, " +
                "`url` TEXT NOT NULL, `identity` TEXT NOT NULL, `fragment` TEXT, " +
                "`fragmentPending` INTEGER NOT NULL, `position_sourceOffset` INTEGER, " +
                "`position_sourceLine` INTEGER, `position_blockFraction` REAL, " +
                "`position_documentFraction` REAL, `position_blockFingerprint` INTEGER, " +
                "`position_documentFingerprint` INTEGER, `position_duplicateOrdinal` INTEGER, " +
                "`position_duplicateCount` INTEGER, PRIMARY KEY(`visitId`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `reading_positions` (`identity` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "`sourceOffset` INTEGER NOT NULL, `sourceLine` INTEGER NOT NULL, `blockFraction` REAL NOT NULL, " +
                "`documentFraction` REAL NOT NULL, `blockFingerprint` INTEGER NOT NULL, " +
                "`documentFingerprint` INTEGER NOT NULL, `duplicateOrdinal` INTEGER NOT NULL, " +
                "`duplicateCount` INTEGER NOT NULL, PRIMARY KEY(`identity`))",
        )
    }
}
