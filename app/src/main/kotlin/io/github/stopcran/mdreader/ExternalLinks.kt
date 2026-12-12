package io.github.stopcran.mdreader

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

internal fun externalLinkIntent(context: Context, target: String): Intent {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target.trim()).normalizeScheme())
        .addCategory(Intent.CATEGORY_BROWSABLE)
    val manager = context.packageManager
    val targets = manager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        .mapNotNull { it.activityInfo }
        .filter { it.packageName != context.packageName }
        .map { Intent(intent).setComponent(ComponentName(it.packageName, it.name)) }
        .distinctBy { it.component }
    if (targets.isEmpty()) throw ActivityNotFoundException(context.getString(R.string.no_external_handler))
    val default = manager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        ?.let { ComponentName(it.packageName, it.name) }
    val preferred = targets.firstOrNull { it.component == default }
    return when {
        preferred != null -> preferred
        targets.size == 1 -> targets.single()
        else -> Intent.createChooser(targets.first(), context.getString(R.string.open_external_link))
            .putExtra(Intent.EXTRA_INITIAL_INTENTS, targets.drop(1).toTypedArray())
    }
}
