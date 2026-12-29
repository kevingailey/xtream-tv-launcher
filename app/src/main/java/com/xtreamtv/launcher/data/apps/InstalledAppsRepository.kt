package com.xtreamtv.launcher.data.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.xtreamtv.launcher.data.model.TvAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppArtwork(
    val drawable: Drawable?,
    val isBanner: Boolean
)

class InstalledAppsRepository(private val context: Context) {

    suspend fun loadTvApps(): List<TvAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPackage = context.packageName

        val leanbackIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        }
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val leanbackResolved = queryIntentActivitiesCompat(pm, leanbackIntent)
        val standardResolved = queryIntentActivitiesCompat(pm, launcherIntent)

        val appsByPackage = LinkedHashMap<String, TvAppInfo>()

        fun addEntries(entries: List<ResolveInfo>, isLeanback: Boolean) {
            for (info in entries) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg == selfPackage) continue
                if (appsByPackage.containsKey(pkg)) continue

                val label = runCatching { info.loadLabel(pm).toString() }
                    .getOrDefault(pkg)
                    .ifBlank { pkg }

                appsByPackage[pkg] = TvAppInfo(
                    packageName = pkg,
                    label = label,
                    isLeanback = isLeanback
                )
            }
        }

        addEntries(leanbackResolved, isLeanback = true)
        addEntries(standardResolved, isLeanback = false)

        appsByPackage.values.sortedWith(
            compareByDescending<TvAppInfo> { it.packageName.startsWith("com.getchannels") }
                .thenByDescending { it.isLeanback }
                .thenBy { it.label.lowercase() }
        )
    }

    private val artworkCache = LruCache<String, AppArtwork>(64)

    fun loadAppArtworkInfo(packageName: String): AppArtwork {
        artworkCache.get(packageName)?.let { return it }
        val pm = context.packageManager
        val banner = runCatching { pm.getApplicationBanner(packageName) }.getOrNull()
        val resolved = if (banner != null) {
            AppArtwork(drawable = banner, isBanner = true)
        } else {
            val icon = runCatching { pm.getApplicationIcon(packageName) }.getOrNull()
            AppArtwork(drawable = icon, isBanner = false)
        }
        artworkCache.put(packageName, resolved)
        return resolved
    }

    fun launchApp(packageName: String): Boolean {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(packageName)
            ?: pm.getLaunchIntentForPackage(packageName)
            ?: return false

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun queryIntentActivitiesCompat(
        pm: PackageManager,
        intent: Intent
    ): List<ResolveInfo> = pm.queryIntentActivities(intent, 0)
}
