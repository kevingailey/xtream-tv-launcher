package com.xtreamtv.launcher.data.update

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import com.xtreamtv.launcher.data.network.AppHttpClient
import com.xtreamtv.launcher.data.root.RootToolsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

data class OtaAsset(
    val name: String,
    val browserDownloadUrl: String,
    val apiUrl: String,
    val sizeBytes: Long
)

data class OtaReleaseInfo(
    val tagName: String,
    val title: String,
    val notes: String,
    val publishedAt: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkApiAssetUrl: String,
    val apkSizeBytes: Long,
    val sha256Url: String?,
    val sha256ApiAssetUrl: String?,
    val isNewer: Boolean
)

sealed interface OtaUpdateState {
    val currentVersion: String

    data class Idle(override val currentVersion: String) : OtaUpdateState
    data class Checking(override val currentVersion: String) : OtaUpdateState
    data class UpToDate(override val currentVersion: String, val latestTag: String) : OtaUpdateState
    data class Available(override val currentVersion: String, val release: OtaReleaseInfo) : OtaUpdateState
    data class Downloading(override val currentVersion: String, val progressPercent: Int, val stage: String) : OtaUpdateState
    data class Installing(override val currentVersion: String, val tagName: String) : OtaUpdateState
    data class Installed(override val currentVersion: String, val tagName: String) : OtaUpdateState
    data class Error(override val currentVersion: String, val message: String) : OtaUpdateState
}

object OtaVersionComparator {
    fun normalize(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        return cleaned.split('.').mapNotNull { it.trim().toIntOrNull() }
    }

    fun isNewer(remoteTag: String, currentVersion: String): Boolean {
        val r = normalize(remoteTag)
        val c = normalize(currentVersion)
        if (r.isEmpty()) return false
        val maxLen = maxOf(r.size, c.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }
}

object OtaReleaseParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseReleaseJson(
        body: String,
        currentVersion: String,
        supportedAbis: List<String>
    ): Result<OtaReleaseInfo> = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (tagName.isBlank()) throw IOException("GitHub release JSON missing tag_name")
        val title = root["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { tagName }
        val notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        val publishedAt = root["published_at"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val assets = root["assets"]?.jsonArray.orEmpty().mapNotNull { elem ->
            val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val browserUrl = obj["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val apiUrl = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val size = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L
            OtaAsset(name = name, browserDownloadUrl = browserUrl, apiUrl = apiUrl, sizeBytes = size)
        }
        val (apk, sha) = selectAssetForAbi(assets, supportedAbis)
            ?: throw IOException("No matching APK found in release $tagName for ABIs $supportedAbis")
        OtaReleaseInfo(
            tagName = tagName,
            title = title,
            notes = notes,
            publishedAt = publishedAt,
            apkName = apk.name,
            apkDownloadUrl = apk.browserDownloadUrl,
            apkApiAssetUrl = apk.apiUrl,
            apkSizeBytes = apk.sizeBytes,
            sha256Url = sha?.browserDownloadUrl,
            sha256ApiAssetUrl = sha?.apiUrl,
            isNewer = OtaVersionComparator.isNewer(tagName, currentVersion)
        )
    }

    fun selectAssetForAbi(
        assets: List<OtaAsset>,
        supportedAbis: List<String>
    ): Pair<OtaAsset, OtaAsset?>? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apks.isEmpty()) return null
        val selected = supportedAbis.firstNotNullOfOrNull { abi ->
            apks.firstOrNull { it.name.contains(abi, ignoreCase = true) }
        } ?: apks.firstOrNull { it.name.contains("universal", ignoreCase = true) }
            ?: apks.firstOrNull { apk ->
                val lower = apk.name.lowercase(Locale.US)
                !lower.contains("arm64-v8a") &&
                    !lower.contains("armeabi-v7a") &&
                    !lower.contains("x86_64") &&
                    !lower.contains("x86")
            }
            ?: return null
        val sha = assets.firstOrNull { it.name.equals("SHA256SUMS.txt", ignoreCase = true) }
        return selected to sha
    }

    fun parseSha256Sums(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        text.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isBlank()) return@forEach
            val parts = trimmed.split(Regex("""\s+"""), limit = 2)
            if (parts.size == 2 && parts[0].length == 64) {
                val fileName = parts[1].trim().removePrefix("*").substringAfterLast('/')
                out[fileName] = parts[0].lowercase(Locale.US)
            }
        }
        return out
    }
}

class OtaUpdateManager(
    private val context: Context,
    private val rootTools: RootToolsManager,
    private val apiBaseUrl: String = "https://api.github.com"
) {
    private val client = AppHttpClient.shared.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    init {
        // Clean up any leftover OTA APK stranded if the previous install killed this process
        runCatching { File(context.cacheDir, "xtream_ota_update.apk").delete() }
        runCatching { File(File(context.cacheDir, "ota"), "xtream_ota_update.apk").delete() }
    }

    fun launchSystemApkInstaller(apkFile: File): Result<String> {
        if (!apkFile.exists() || apkFile.length() < 100_000L) {
            return Result.failure(IllegalArgumentException("APK missing or too small"))
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            "Opened Android installer on TV — confirm install with remote"
        }
    }

    val currentVersion: String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
    }.getOrDefault("1.0.0")

    private val _state = MutableStateFlow<OtaUpdateState>(OtaUpdateState.Idle(currentVersion))
    val state: StateFlow<OtaUpdateState> = _state.asStateFlow()

    @Volatile
    private var lastRelease: OtaReleaseInfo? = null

    fun latestRelease(): OtaReleaseInfo? = lastRelease

    suspend fun checkForUpdate(repo: String, token: String): Result<OtaReleaseInfo> = withContext(Dispatchers.IO) {
        val cleanRepo = repo.trim().trim('/')
        if (!cleanRepo.contains('/')) {
            val err = "GitHub repo must be in 'owner/repo' format"
            _state.value = OtaUpdateState.Error(currentVersion, err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }
        _state.value = OtaUpdateState.Checking(currentVersion)
        val url = "${apiBaseUrl.trimEnd('/')}/repos/$cleanRepo/releases/latest"
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "XtreamTVLauncher/$currentVersion")
                .apply {
                    val tok = token.trim()
                    if (tok.isNotEmpty()) header("Authorization", "Bearer $tok")
                }
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("GitHub API HTTP ${resp.code}: ${body.take(160)}")
                }
                val release = OtaReleaseParser.parseReleaseJson(
                    body = body,
                    currentVersion = currentVersion,
                    supportedAbis = Build.SUPPORTED_ABIS.toList()
                ).getOrThrow()
                lastRelease = release
                _state.value = if (release.isNewer) {
                    OtaUpdateState.Available(currentVersion, release)
                } else {
                    OtaUpdateState.UpToDate(currentVersion, release.tagName)
                }
                release
            }
        }.onFailure { err ->
            _state.value = OtaUpdateState.Error(currentVersion, err.message ?: "Update check failed")
        }
    }

    suspend fun downloadAndInstall(
        repo: String,
        token: String,
        releaseOverride: OtaReleaseInfo? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val release = releaseOverride ?: lastRelease ?: checkForUpdate(repo, token).getOrElse {
            return@withContext Result.failure(it)
        }
        val cleanToken = token.trim()
        val otaDir = File(context.cacheDir, "ota").apply { mkdirs() }
        val apkFile = File(otaDir, "xtream_ota_update.apk")
        var keepApkForSystemInstaller = false

        return@withContext runCatching {
            // Mandatory SHA-256 verification whenever SHA256SUMS.txt is published on the release
            val expectedHash: String? = if (!release.sha256Url.isNullOrBlank() || !release.sha256ApiAssetUrl.isNullOrBlank()) {
                val shaUrl = if (cleanToken.isNotEmpty() && !release.sha256ApiAssetUrl.isNullOrBlank()) {
                    release.sha256ApiAssetUrl
                } else {
                    release.sha256Url.orEmpty()
                }
                val req = Request.Builder()
                    .url(shaUrl)
                    .header("Accept", if (cleanToken.isNotEmpty()) "application/octet-stream" else "*/*")
                    .header("User-Agent", "XtreamTVLauncher/$currentVersion")
                    .apply { if (cleanToken.isNotEmpty()) header("Authorization", "Bearer $cleanToken") }
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("Failed downloading SHA256SUMS.txt (HTTP ${resp.code})")
                    }
                    val parsed = OtaReleaseParser.parseSha256Sums(resp.body?.string().orEmpty())
                    parsed[release.apkName]
                        ?: throw SecurityException("SHA256SUMS.txt missing entry for ${release.apkName}")
                }
            } else null

            _state.value = OtaUpdateState.Downloading(currentVersion, 0, "Downloading ${release.apkName}…")
            val apkUrl = if (cleanToken.isNotEmpty() && release.apkApiAssetUrl.isNotBlank()) {
                release.apkApiAssetUrl
            } else {
                release.apkDownloadUrl
            }
            val req = Request.Builder()
                .url(apkUrl)
                .header("Accept", if (cleanToken.isNotEmpty()) "application/octet-stream" else "*/*")
                .header("User-Agent", "XtreamTVLauncher/$currentVersion")
                .apply { if (cleanToken.isNotEmpty()) header("Authorization", "Bearer $cleanToken") }
                .get()
                .build()

            val digest = MessageDigest.getInstance("SHA-256")
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("APK download HTTP ${resp.code}")
                }
                val body = resp.body ?: throw IOException("Empty APK response body")
                val expectedBytes = body.contentLength().takeIf { it > 0L }
                    ?: release.apkSizeBytes.takeIf { it > 0L }
                    ?: (25L * 1024L * 1024L)
                body.byteStream().use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastEmit = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            done += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 200L) {
                                lastEmit = now
                                val pct = ((done * 100L) / expectedBytes).toInt().coerceIn(0, 99)
                                _state.value = OtaUpdateState.Downloading(currentVersion, pct, "Downloading ${release.apkName}…")
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (expectedHash != null) {
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                    runCatching { apkFile.delete() }
                    throw SecurityException("SHA-256 mismatch! expected=$expectedHash actual=$actualHash")
                }
            }

            _state.value = OtaUpdateState.Installing(currentVersion, release.tagName)
            val msg = if (rootTools.checkRootAvailable()) {
                rootTools.installApkSilently(apkFile).getOrThrow().also {
                    runCatching { apkFile.delete() }
                }
            } else {
                keepApkForSystemInstaller = true
                launchSystemApkInstaller(apkFile).getOrThrow()
            }
            _state.value = OtaUpdateState.Installed(currentVersion, release.tagName)
            msg
        }.onFailure { err ->
            if (!keepApkForSystemInstaller) {
                runCatching { apkFile.delete() }
            }
            _state.value = OtaUpdateState.Error(currentVersion, err.message ?: "OTA install failed")
        }
    }
}
