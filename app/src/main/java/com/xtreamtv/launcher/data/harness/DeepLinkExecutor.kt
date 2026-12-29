package com.xtreamtv.launcher.data.harness

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.xtreamtv.launcher.data.apps.InstalledAppsRepository
import com.xtreamtv.launcher.data.model.TvAppInfo
import com.xtreamtv.launcher.data.network.WifiNetworkParser
import com.xtreamtv.launcher.data.root.RootToolsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DeepLinkExecutor(
    private val context: Context,
    private val appsRepository: InstalledAppsRepository,
    private val rootTools: RootToolsManager
) {
    suspend fun launchApp(query: String, installed: List<TvAppInfo>): DeepLinkLaunchResult = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return@withContext DeepLinkLaunchResult(ok = false, message = "App name or package is required")
        }
        val matched = BuiltInAppDirectory.matchInstalledApp(cleanQuery, installed)
        val pkg = matched?.packageName
            ?: cleanQuery.takeIf { BuiltInAppDirectory.isValidPackageName(it) }
            ?: BuiltInAppDirectory.resolvePackageForAppName(cleanQuery, installed)
            ?: return@withContext DeepLinkLaunchResult(ok = false, message = "No installed app matched '$cleanQuery'")

        if (appsRepository.launchApp(pkg)) {
            return@withContext DeepLinkLaunchResult(
                ok = true,
                packageName = pkg,
                message = "Launched ${matched?.label ?: pkg}"
            )
        }

        val qPkg = WifiNetworkParser.shellQuote(pkg)
        val rootTry = rootTools.runSu(
            "monkey -p $qPkg -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1 || monkey -p $qPkg 1 >/dev/null 2>&1",
            timeoutSec = 5L
        )
        if (rootTry != null && rootTry.exitCode == 0) {
            DeepLinkLaunchResult(
                ok = true,
                packageName = pkg,
                usedRootFallback = true,
                message = "Launched ${matched?.label ?: pkg} (root)"
            )
        } else {
            DeepLinkLaunchResult(
                ok = false,
                packageName = pkg,
                message = "Could not launch '$pkg' (is it installed?)"
            )
        }
    }

    suspend fun openDeepLink(
        uri: String,
        packageName: String = "",
        action: String = Intent.ACTION_VIEW,
        installed: List<TvAppInfo> = emptyList()
    ): DeepLinkLaunchResult = withContext(Dispatchers.IO) {
        val cleanUri = BuiltInAppDirectory.validateDeepLinkUri(uri)
            ?: return@withContext DeepLinkLaunchResult(ok = false, message = "Invalid deep-link URI '$uri'")
        val resolvedPkg = if (packageName.isNotBlank()) {
            BuiltInAppDirectory.resolvePackageForAppName(packageName, installed).orEmpty()
        } else {
            ""
        }
        val cleanAction = action.trim().ifBlank { Intent.ACTION_VIEW }

        val intentOk = runCatching {
            val intent = Intent(cleanAction, Uri.parse(cleanUri)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (resolvedPkg.isNotBlank()) {
                    setPackage(resolvedPkg)
                }
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)

        if (intentOk) {
            return@withContext DeepLinkLaunchResult(
                ok = true,
                resolvedUri = cleanUri,
                packageName = resolvedPkg,
                message = "Opened $cleanUri" + if (resolvedPkg.isNotBlank()) " in $resolvedPkg" else ""
            )
        }

        // Root am start fallback
        val qAction = WifiNetworkParser.shellQuote(cleanAction)
        val qUri = WifiNetworkParser.shellQuote(cleanUri)
        val pkgArg = if (resolvedPkg.isNotBlank() && BuiltInAppDirectory.isValidPackageName(resolvedPkg)) {
            " -p ${WifiNetworkParser.shellQuote(resolvedPkg)}"
        } else {
            ""
        }
        val res = rootTools.runSu("am start -a $qAction -d $qUri$pkgArg --activity-new-task", timeoutSec = 5L)
        if (res != null && res.exitCode == 0 && !res.output.contains("Error:", ignoreCase = true)) {
            DeepLinkLaunchResult(
                ok = true,
                resolvedUri = cleanUri,
                packageName = resolvedPkg,
                usedRootFallback = true,
                message = "Opened $cleanUri (root)"
            )
        } else {
            DeepLinkLaunchResult(
                ok = false,
                resolvedUri = cleanUri,
                packageName = resolvedPkg,
                message = res?.output?.ifBlank { "No app could handle '$cleanUri'" } ?: "Could not open '$cleanUri'"
            )
        }
    }
}
