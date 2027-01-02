package com.xtreamtv.launcher.data.xtream

import com.xtreamtv.launcher.data.model.XtreamAccount
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Thread-safe persistent store for multiple Xtream Codes accounts (different servers or
 * different logins on the same server). Keeps the `primary` entry synchronized with
 * legacy `LauncherSettings.{serverUrl, username, password}` fields for full compatibility.
 */
class XtreamAccountStore(private val storageFile: File) {

    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun listAll(): List<XtreamAccount> = synchronized(lock) {
        readLocked()
    }

    fun syncPrimaryFromSettings(
        serverUrl: String,
        username: String,
        password: String
    ): List<XtreamAccount> = synchronized(lock) {
        val current = readLocked().toMutableList()
        val normUrl = XtreamUrlBuilder.normalizeServerUrl(serverUrl)
        val cleanUser = username.trim()
        val cleanPass = password.trim()
        val hasCreds = normUrl.isNotBlank() && cleanUser.isNotBlank() && cleanPass.isNotBlank()

        val primaryIdx = current.indexOfFirst { it.isPrimary || it.id == PRIMARY_ACCOUNT_ID }
        if (primaryIdx >= 0) {
            val existing = current[primaryIdx]
            if (existing.serverUrl != normUrl || existing.username != cleanUser || existing.password != cleanPass) {
                current[primaryIdx] = existing.copy(
                    serverUrl = normUrl,
                    username = cleanUser,
                    password = cleanPass,
                    isPrimary = true
                )
                writeLocked(current)
            }
        } else if (hasCreds) {
            val primary = XtreamAccount(
                id = PRIMARY_ACCOUNT_ID,
                label = "",
                serverUrl = normUrl,
                username = cleanUser,
                password = cleanPass,
                enabled = true,
                isPrimary = true
            )
            current.add(0, primary)
            writeLocked(current)
        }
        current.toList()
    }

    fun upsert(
        id: String?,
        label: String,
        serverUrl: String,
        username: String,
        password: String,
        enabled: Boolean = true
    ): Result<XtreamAccount> = synchronized(lock) {
        val normUrl = XtreamUrlBuilder.normalizeServerUrl(serverUrl)
        val cleanUser = username.trim()
        val cleanPass = password.trim()
        val cleanLabel = label.trim()
        if (normUrl.isBlank()) {
            return Result.failure(IllegalArgumentException("Server URL is required"))
        }
        if (cleanUser.isBlank()) {
            return Result.failure(IllegalArgumentException("Username is required"))
        }
        if (cleanPass.isBlank()) {
            return Result.failure(IllegalArgumentException("Password is required"))
        }

        val current = readLocked().toMutableList()
        val cleanId = id?.trim().orEmpty()

        if (cleanId.isNotEmpty()) {
            val idx = current.indexOfFirst { it.id == cleanId }
            if (idx >= 0) {
                val existing = current[idx]
                val updated = existing.copy(
                    label = cleanLabel,
                    serverUrl = normUrl,
                    username = cleanUser,
                    password = cleanPass,
                    enabled = enabled
                )
                current[idx] = updated
                writeLocked(current)
                return Result.success(updated)
            }
        } else {
            val duplicate = current.firstOrNull {
                XtreamUrlBuilder.normalizeServerUrl(it.serverUrl).equals(normUrl, ignoreCase = true) &&
                    it.username == cleanUser
            }
            if (duplicate != null) {
                return Result.failure(
                    IllegalArgumentException("Account '$cleanUser' on $normUrl already exists (${duplicate.displayLabel})")
                )
            }
        }

        val isFirst = current.isEmpty()
        val newId = cleanId.ifBlank {
            if (isFirst) PRIMARY_ACCOUNT_ID
            else "acct_" + UUID.randomUUID().toString().replace("-", "").take(8)
        }
        val created = XtreamAccount(
            id = newId,
            label = cleanLabel,
            serverUrl = normUrl,
            username = cleanUser,
            password = cleanPass,
            enabled = enabled,
            isPrimary = isFirst || newId == PRIMARY_ACCOUNT_ID
        )
        current.add(created)
        writeLocked(current)
        Result.success(created)
    }

    fun setEnabled(id: String, enabled: Boolean): Result<XtreamAccount> = synchronized(lock) {
        val current = readLocked().toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) {
            return Result.failure(IllegalArgumentException("Account '$id' not found"))
        }
        val updated = current[idx].copy(enabled = enabled)
        current[idx] = updated
        writeLocked(current)
        Result.success(updated)
    }

    fun delete(id: String): Boolean = synchronized(lock) {
        val current = readLocked().toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return false
        val removed = current.removeAt(idx)
        // Promote first remaining account in place without changing its ID so favorites/history stay intact.
        if (removed.isPrimary && current.isNotEmpty() && current.none { it.isPrimary }) {
            current[0] = current[0].copy(isPrimary = true)
        }
        writeLocked(current)
        true
    }

    fun replaceAll(accounts: List<XtreamAccount>) = synchronized(lock) {
        val sanitized = accounts
            .filter { it.id.isNotBlank() && it.hasCredentials }
            .map {
                it.copy(
                    id = it.id.trim(),
                    label = it.label.trim(),
                    serverUrl = XtreamUrlBuilder.normalizeServerUrl(it.serverUrl),
                    username = it.username.trim(),
                    password = it.password.trim()
                )
            }
            .distinctBy { it.id }
            .toMutableList()
        if (sanitized.isNotEmpty() && sanitized.none { it.isPrimary }) {
            sanitized[0] = sanitized[0].copy(isPrimary = true)
        }
        writeLocked(sanitized)
    }

    private fun readLocked(): List<XtreamAccount> {
        if (!storageFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<XtreamAccount>>(storageFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun writeLocked(accounts: List<XtreamAccount>) {
        runCatching {
            storageFile.parentFile?.mkdirs()
            val tmp = File(storageFile.parentFile, "${storageFile.name}.tmp")
            tmp.writeText(json.encodeToString(accounts))
            if (storageFile.exists()) storageFile.delete()
            tmp.renameTo(storageFile)
        }
    }

    companion object {
        const val PRIMARY_ACCOUNT_ID = "primary"
    }
}
