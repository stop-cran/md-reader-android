package io.github.stopcran.mdreader

import android.app.Application
import androidx.room.Room
import io.github.stopcran.mdreader.data.DocumentDatabase
import io.github.stopcran.mdreader.data.DocumentRepository
import io.github.stopcran.mdreader.data.PublicGitHubResolver
import io.github.stopcran.mdreader.data.UrlConnectionTransport
import java.io.File

class MdReaderApplication : Application() {
    val documents by lazy {
        val db = Room.databaseBuilder(this, DocumentDatabase::class.java, "documents.db").build()
        val http = UrlConnectionTransport()
        DocumentRepository(db, File(filesDir, "documents"), http, PublicGitHubResolver(http))
    }
}
