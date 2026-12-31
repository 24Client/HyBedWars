package tomeko.hybedwars.restylers

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Locale

class HeightLimitStore(private val storageFile: Path? = null) {
    enum class LimitSource(val id: String, val displayName: String) {
        DEBUG("debug", "Debug Mode"),
        SESSION("session", "Session Override"),
        MANUAL("manual", "Manual"),
        LEARNED("learned", "Auto-Learned"),
        COMPMC("compmc", "CompMC Default"),
        REMOTE("remote", "Map Data"),
    }

    data class LimitEntry(
        val maxBuild: Int,
        val source: LimitSource,
    )

    data class HeightContext(
        val serverKey: String,
        val modeKey: String?,
        val mapKey: String?,
        val displayLabel: String,
        val modeSpecificOnly: Boolean = isModeSpecificOnly(serverKey, modeKey),
    ) {
        val exactKey: String?
            get() = mapKey?.let { "$serverKey|${modeKey ?: "*"}|$it" }

        val mapWideKey: String?
            get() = mapKey?.let { "$serverKey|*|$it" }
    }

    data class ResolvedLimit(
        val maxBuild: Int,
        val source: LimitSource,
        val key: String,
        val displayLabel: String,
    )

    private val lock = Any()
    private val entries = LinkedHashMap<String, LimitEntry>()

    @Volatile
    private var sessionOverride: Int? = null

    fun load() {
        val file = storageFile ?: return
        if (!Files.exists(file)) return

        try {
            val body = String(Files.readAllBytes(file), StandardCharsets.UTF_8)
            val root = JsonParser.parseString(body)
            if (!root.isJsonObject) return

            val loaded = LinkedHashMap<String, LimitEntry>()
            for ((key, value) in root.asJsonObject.entrySet()) {
                if (!value.isJsonObject) continue
                val obj = value.asJsonObject
                val maxBuild = obj.get("maxBuild")?.asInt ?: continue
                if (maxBuild !in 1..255) continue
                val rawSource = obj.get("source")?.asString?.lowercase(Locale.ROOT)
                val source = if (rawSource == "manual") LimitSource.MANUAL else LimitSource.LEARNED
                loaded[key] = LimitEntry(maxBuild = maxBuild, source = source)
            }

            synchronized(lock) {
                entries.clear()
                entries.putAll(loaded)
            }
        } catch (_: Exception) {
            // Leave existing entries intact on malformed file.
        }
    }

    private fun persistLocked() {
        val file = storageFile ?: return
        try {
            file.parent?.let { Files.createDirectories(it) }
            val root = JsonObject()
            for ((key, entry) in entries) {
                val obj = JsonObject()
                obj.addProperty("maxBuild", entry.maxBuild)
                obj.addProperty("source", entry.source.id)
                root.add(key, obj)
            }
            val json = GSON.toJson(root)
            val tmp = file.resolveSibling("${file.fileName}.tmp")
            Files.write(tmp, json.toByteArray(StandardCharsets.UTF_8))
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (_: Exception) {
            // Avoid crashing gameplay if disk write fails.
        }
    }

    fun clearSessionOverride() {
        sessionOverride = null
    }

    fun hasManualOrSessionOverride(context: HeightContext?): Boolean {
        if (sessionOverride != null) return true
        if (context == null || context.mapKey == null) return false
        synchronized(lock) {
            if (context.exactKey?.let(entries::containsKey) == true) return true
            if (!context.modeSpecificOnly && context.mapWideKey?.let(entries::containsKey) == true) return true
        }
        return false
    }

    fun resolve(
        context: HeightContext?,
        remoteMaps: Map<String, HeightLimitData.Limits>,
        compMCActive: Boolean,
        debugEnabled: Boolean,
        debugHeight: Int,
    ): ResolvedLimit? {
        if (debugEnabled) {
            return ResolvedLimit(
                maxBuild = debugHeight + 1,
                source = LimitSource.DEBUG,
                key = "debug",
                displayLabel = "Debug Mode",
            )
        }

        val session = sessionOverride
        if (session != null) {
            return ResolvedLimit(
                maxBuild = session,
                source = LimitSource.SESSION,
                key = context?.exactKey ?: "session",
                displayLabel = context?.displayLabel ?: "Current World",
            )
        }

        if (context != null && context.mapKey != null) {
            synchronized(lock) {
                context.exactKey?.let { exactKey ->
                    entries[exactKey]?.let { entry ->
                        return ResolvedLimit(entry.maxBuild, entry.source, exactKey, context.displayLabel)
                    }
                }
                if (!context.modeSpecificOnly) {
                    context.mapWideKey?.let { mapKey ->
                        entries[mapKey]?.let { entry ->
                            return ResolvedLimit(entry.maxBuild, entry.source, mapKey, context.displayLabel)
                        }
                    }
                }
            }
        }

        if (compMCActive) {
            return ResolvedLimit(
                maxBuild = HeightLimitData.COMPMC_LIMITS.maxBuild,
                source = LimitSource.COMPMC,
                key = "compmc|*|compmc",
                displayLabel = "CompMC",
            )
        }

        if (
            context != null &&
            context.serverKey == "hypixel" &&
            context.mapKey != null &&
            context.modeKey != "bedwars_practice" &&
            context.modeKey != "bedwars_two_one_duels_rush"
        ) {
            val remote = remoteMaps[context.mapKey]
            if (remote != null) {
                return ResolvedLimit(
                    maxBuild = remote.maxBuild,
                    source = LimitSource.REMOTE,
                    key = "hypixel|*|${context.mapKey}",
                    displayLabel = context.displayLabel,
                )
            }
        }

        return null
    }

    fun targetKeyForSave(
        context: HeightContext,
        maxBuild: Int,
        remoteMaps: Map<String, HeightLimitData.Limits>,
    ): String {
        val mapKey = context.mapKey ?: return "session"
        if (context.modeSpecificOnly) {
            return context.exactKey!!
        }
        val remote = remoteMaps[mapKey]
        return if (remote != null && remote.maxBuild != maxBuild) {
            context.exactKey!!
        } else {
            context.mapWideKey!!
        }
    }

    fun save(
        context: HeightContext,
        maxBuild: Int,
        source: LimitSource,
        remoteMaps: Map<String, HeightLimitData.Limits>,
    ): ResolvedLimit? {
        if (maxBuild !in 1..255) return null
        if (context.mapKey == null) {
            sessionOverride = maxBuild
            return ResolvedLimit(maxBuild, LimitSource.SESSION, "session", context.displayLabel)
        }

        val targetKey = targetKeyForSave(context, maxBuild, remoteMaps)
        synchronized(lock) {
            val existing = entries[targetKey]
            if (source == LimitSource.LEARNED && existing != null && existing.source == LimitSource.MANUAL) {
                return null
            }
            if (existing != null && existing.maxBuild == maxBuild && existing.source == source) {
                return null
            }
            entries[targetKey] = LimitEntry(maxBuild = maxBuild, source = source)
            sessionOverride = null
            persistLocked()
        }
        return ResolvedLimit(maxBuild, source, targetKey, context.displayLabel)
    }

    fun clear(context: HeightContext?): Boolean {
        var changed = false
        if (sessionOverride != null) {
            sessionOverride = null
            changed = true
        }
        if (context != null && context.mapKey != null) {
            synchronized(lock) {
                context.exactKey?.let { if (entries.remove(it) != null) changed = true }
                if (!context.modeSpecificOnly) {
                    context.mapWideKey?.let { if (entries.remove(it) != null) changed = true }
                }
                if (changed) persistLocked()
            }
        }
        return changed
    }

    fun allEntries(): Map<String, LimitEntry> = synchronized(lock) {
        LinkedHashMap(entries)
    }

    companion object {
        private val NON_ALNUM = Regex("[^a-z0-9]+")
        private val GSON = GsonBuilder().setPrettyPrinting().create()

        fun normalizeKeyPart(raw: String): String {
            return raw.trim()
                .lowercase(Locale.ROOT)
                .replace(NON_ALNUM, "_")
                .trim('_')
        }

        fun normalizeLegacy(raw: String): String {
            return raw.trim().lowercase(Locale.ROOT).replace(" ", "_")
        }

        fun isModeSpecificOnly(serverKey: String, modeKey: String?): Boolean {
            if (serverKey == "bedwarspractice") return true
            return modeKey == "bedwars_two_one_duels_rush" ||
                modeKey == "bedwars_two_one_duels" ||
                modeKey == "bedwars_practice"
        }
    }
}
