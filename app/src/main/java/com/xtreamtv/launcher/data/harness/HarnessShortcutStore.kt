package com.xtreamtv.launcher.data.harness

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class HarnessShortcutStore(private val storageFile: File?) {

    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private val customShortcuts = mutableListOf<DeepLinkShortcut>()

    init {
        loadFromDisk()
    }

    fun listCustom(): List<DeepLinkShortcut> = synchronized(lock) { customShortcuts.toList() }

    fun listAll(): List<DeepLinkShortcut> = synchronized(lock) {
        val merged = LinkedHashMap<String, DeepLinkShortcut>()
        BuiltInAppDirectory.defaultShortcuts().forEach { merged[it.id] = it }
        customShortcuts.forEach { merged[it.id] = it }
        merged.values.toList()
    }

    fun upsertCustom(
        name: String,
        uriTemplate: String,
        packageName: String = "",
        description: String = "",
        id: String? = null
    ): Result<DeepLinkShortcut> = synchronized(lock) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Shortcut name is required"))
        }
        val cleanUri = uriTemplate.trim()
        val testUri = cleanUri.replace(Regex("""\{[a-zA-Z0-9_]+\}"""), "test")
        if (BuiltInAppDirectory.validateDeepLinkUri(testUri) == null) {
            return Result.failure(IllegalArgumentException("Invalid URI template '$cleanUri'"))
        }
        val cleanPkg = packageName.trim()
        if (cleanPkg.isNotBlank() && !BuiltInAppDirectory.isValidPackageName(cleanPkg)) {
            return Result.failure(IllegalArgumentException("Invalid package name '$cleanPkg'"))
        }
        val slug = id?.trim()?.takeIf { it.isNotBlank() }
            ?: ("custom_" + cleanName.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_').ifBlank { "shortcut" })
        val shortcut = DeepLinkShortcut(
            id = slug,
            name = cleanName,
            description = description.trim(),
            uriTemplate = cleanUri,
            packageName = cleanPkg,
            builtIn = false
        )
        customShortcuts.removeAll { it.id == shortcut.id }
        customShortcuts.add(shortcut)
        persistLocked()
        Result.success(shortcut)
    }

    fun deleteCustom(id: String): Boolean = synchronized(lock) {
        val cleanId = id.trim()
        val removed = customShortcuts.removeAll { it.id == cleanId }
        if (removed) persistLocked()
        removed
    }

    fun findMatching(query: String): DeepLinkShortcut? = synchronized(lock) {
        val q = query.trim().lowercase()
        if (q.isBlank()) return null
        val all = listAll()
        all.firstOrNull { it.id.equals(q, ignoreCase = true) }
            ?: all.firstOrNull { it.name.equals(q, ignoreCase = true) }
            ?: all.firstOrNull { it.name.lowercase().startsWith(q) }
            ?: all.firstOrNull { it.name.lowercase().contains(q) }
    }

    private fun loadFromDisk() {
        val file = storageFile ?: return
        if (!file.exists()) return
        runCatching {
            val loaded = json.decodeFromString<List<DeepLinkShortcut>>(file.readText())
            synchronized(lock) {
                customShortcuts.clear()
                customShortcuts.addAll(loaded.filter { !it.builtIn && it.name.isNotBlank() && it.uriTemplate.isNotBlank() })
            }
        }
    }

    private fun persistLocked() {
        val file = storageFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(customShortcuts))
        }
    }
}
