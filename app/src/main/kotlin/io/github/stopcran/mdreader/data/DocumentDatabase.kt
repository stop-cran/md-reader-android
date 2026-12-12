package io.github.stopcran.mdreader.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert

@Entity(tableName = "documents")
data class DocumentRecord(
    @PrimaryKey val identity: String,
    val sourceUrl: String,
    val downloadUrl: String,
    val title: String,
    val fileName: String,
    val fetchedAt: Long,
    val etag: String?,
    val lastModified: String?,
    val size: Long,
    val lastOpened: Long?,
)

@Entity(tableName = "source_aliases")
data class SourceAlias(@PrimaryKey val url: String, val identity: String)

@Entity(tableName = "folder_permissions")
data class FolderPermission(@PrimaryKey val uri: String)

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents WHERE identity = :identity")
    fun document(identity: String): DocumentRecord?

    @Query("SELECT identity FROM source_aliases WHERE url = :url")
    fun identity(url: String): String?

    @Query("SELECT * FROM documents WHERE lastOpened IS NOT NULL ORDER BY lastOpened DESC")
    fun recents(): List<DocumentRecord>

    @Query("SELECT fileName FROM documents")
    fun files(): List<String>

    @Upsert
    fun save(document: DocumentRecord)

    @Upsert
    fun alias(alias: SourceAlias)

    @Upsert
    fun folder(permission: FolderPermission)

    @Query("UPDATE documents SET lastOpened = NULL WHERE identity = :identity")
    fun removeRecent(identity: String)

    @Query("UPDATE documents SET lastOpened = NULL")
    fun clearRecents()
}

@Database(
    entities = [
        DocumentRecord::class, SourceAlias::class, FolderPermission::class,
        VisitRecord::class, DocumentPositionRecord::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class DocumentDatabase : RoomDatabase() {
    abstract fun documents(): DocumentDao
    abstract fun readingState(): ReadingStateDao
}
