package io.github.stopcran.mdreader

import android.app.Application
import androidx.room.Room
import io.github.stopcran.mdreader.data.DocumentDatabase
import io.github.stopcran.mdreader.data.DocumentRepository
import io.github.stopcran.mdreader.data.ImageStore
import io.github.stopcran.mdreader.data.MIGRATION_1_2
import io.github.stopcran.mdreader.data.PublicGitHubResolver
import io.github.stopcran.mdreader.data.ReadingStateStore
import io.github.stopcran.mdreader.data.UrlConnectionTransport
import java.io.File

class MdReaderApplication : Application() {
    val database by lazy {
        Room.databaseBuilder(this, DocumentDatabase::class.java, "documents.db")
            .addMigrations(MIGRATION_1_2)
            .build()
    }
    val documents by lazy {
        val http = UrlConnectionTransport()
        DocumentRepository(database, File(filesDir, "documents"), http, PublicGitHubResolver(http))
    }
    val readingState by lazy { ReadingStateStore(database) }
    val images by lazy { ImageStore(File(filesDir, "images")) }
}
