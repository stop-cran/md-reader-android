package io.github.stopcran.mdreader.sources

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import io.github.stopcran.mdreader.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class InitialIntentTest {
    @Test
    fun `initial SEND intent reaches source model and exposes invalid input`() {
        val controller = Robolectric.buildActivity(
            MainActivity::class.java, Intent(Intent.ACTION_SEND).setType("text/plain"),
        ).create().start().resume()
        try {
            val model = ViewModelProvider(controller.get())[SourcesViewModel::class.java]
            assertEquals("Shared URL is missing", model.state.value.error)
            controller.newIntent(Intent(Intent.ACTION_VIEW, Uri.parse("javascript:bad")))
            assertEquals("Unsupported document URI", model.state.value.error)
            controller.newIntent(Intent(Intent.ACTION_SEND).setType("text/plain"))
            assertEquals("Shared URL is missing", model.state.value.error)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
