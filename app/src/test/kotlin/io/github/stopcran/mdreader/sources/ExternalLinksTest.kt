package io.github.stopcran.mdreader.sources

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import io.github.stopcran.mdreader.externalLinkIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class ExternalLinksTest {
    @Test
    fun `external handler selection cannot return the reader even when it is the default`() {
        val context = RuntimeEnvironment.getApplication()
        val target = "https://github.com/o/r/issues/1"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target)).addCategory(Intent.CATEGORY_BROWSABLE)
        val manager = Shadows.shadowOf(context.packageManager)
        manager.addResolveInfoForIntent(intent, handler(context.packageName, "Reader"))
        manager.addResolveInfoForIntent(intent, handler("test.browser", "Browser"))
        assertEquals("test.browser", externalLinkIntent(context, target).component?.packageName)
    }

    @Test
    fun `absence of another handler fails visibly instead of returning an implicit self intent`() {
        val context = RuntimeEnvironment.getApplication()
        val target = "https://example.com/page"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target)).addCategory(Intent.CATEGORY_BROWSABLE)
        Shadows.shadowOf(context.packageManager).addResolveInfoForIntent(intent, handler(context.packageName, "Reader"))
        assertThrows(ActivityNotFoundException::class.java) { externalLinkIntent(context, target) }
    }

    private fun handler(pkg: String, activity: String) = ResolveInfo().apply {
        activityInfo = ActivityInfo().apply { packageName = pkg; name = activity }
        isDefault = true
    }
}
