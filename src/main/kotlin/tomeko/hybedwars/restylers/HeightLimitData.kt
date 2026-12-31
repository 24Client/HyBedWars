package tomeko.hybedwars.restylers

import com.google.gson.JsonParser
import net.fabricmc.loader.api.FabricLoader
import tomeko.hybedwars.config.HyBedWarsConfig
import tomeko.hybedwars.location.LocationPackets
import tomeko.hybedwars.utils.Debug
import java.net.HttpURLConnection
import java.net.URI

object HeightLimitData {
    private const val URL = "https://data-v2.polyfrost.org/hlm/trans-rights-are-human-rights.json"

    @Volatile
    private var bedwarsMaps: Map<String, Limits> = emptyMap()

    @Volatile
    private var store: HeightLimitStore = HeightLimitStore()

    data class Limits(
        val minBuild: Int,
        val maxBuild: Int
    )

    val COMPMC_LIMITS = Limits(minBuild = 0, maxBuild = 100)

    fun register() {
        val configFile = FabricLoader.getInstance().configDir.resolve("hybedwars_height_limits.json")
        store = HeightLimitStore(configFile).also { it.load() }

        Thread {
            var connection: HttpURLConnection? = null

            try {
                connection = URI.create(URL).toURL().openConnection() as HttpURLConnection
                connection.requestMethod = "GET"

                val responseCode = connection.responseCode

                if (responseCode !in 200..299) {
                    Debug.log("Height limit HTTP error: $responseCode")
                    return@Thread
                }

                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val root = JsonParser.parseString(body)

                if (!root.isJsonArray) {
                    Debug.log("[HyBedwars] Height limit JSON root is not an array")
                    return@Thread
                }

                val result = HashMap<String, Limits>()

                root.asJsonArray.forEach { element ->
                    if (!element.isJsonObject) {
                        return@forEach
                    }

                    val obj = element.asJsonObject

                    if (obj.get("gameType")?.asString != "BEDWARS") {
                        return@forEach
                    }

                    val name = obj.get("name")?.asString ?: return@forEach
                    val minBuild = obj.get("minBuild")?.asInt ?: return@forEach
                    val maxBuild = obj.get("maxBuild")?.asInt ?: return@forEach

                    if (maxBuild <= 0) {
                        return@forEach
                    }

                    val limits = Limits(minBuild = minBuild, maxBuild = maxBuild)
                    result[HeightLimitStore.normalizeLegacy(name)] = limits
                    result[HeightLimitStore.normalizeKeyPart(name)] = limits
                }

                bedwarsMaps = result
                Debug.log("Loaded ${result.size} BedWars height limit keys")
            } catch (e: Exception) {
                Debug.log("Failed to load height limits")
                e.printStackTrace()
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    fun getBedwarsLimits(mapName: String): Limits? {
        return bedwarsMaps[HeightLimitStore.normalizeLegacy(mapName)]
            ?: bedwarsMaps[HeightLimitStore.normalizeKeyPart(mapName)]
    }

    fun currentContext(): HeightLimitStore.HeightContext {
        if (LocationPackets.onCompMC) {
            val modeKey = LocationPackets.currentMode?.let(HeightLimitStore::normalizeKeyPart)?.ifEmpty { null }
            return HeightLimitStore.HeightContext(
                serverKey = "compmc",
                modeKey = modeKey,
                mapKey = "compmc",
                displayLabel = "CompMC",
            )
        }

        if (LocationPackets.onBedwarsPractice) {
            val rawMode = LocationPackets.practiceSubMode
            val rawMap = LocationPackets.practiceMapName ?: rawMode ?: "arena"
            val modeKey = rawMode?.let(HeightLimitStore::normalizeKeyPart)?.ifEmpty { null }
            val mapKey = HeightLimitStore.normalizeKeyPart(rawMap).ifEmpty { "arena" }
            val label = if (!LocationPackets.practiceMapName.isNullOrBlank() && !rawMode.isNullOrBlank()) {
                "bedwarspractice.club ($rawMode - ${LocationPackets.practiceMapName})"
            } else {
                "bedwarspractice.club ($rawMap)"
            }
            return HeightLimitStore.HeightContext(
                serverKey = "bedwarspractice",
                modeKey = modeKey,
                mapKey = mapKey,
                displayLabel = label,
            )
        }

        if (LocationPackets.onHypixel) {
            val rawMode = LocationPackets.currentMode
            val modeKey = rawMode?.let(HeightLimitStore::normalizeKeyPart)?.ifEmpty { null }
            if (modeKey == "bedwars_practice") {
                val sub = LocationPackets.practiceSubMode ?: "Practice"
                val subKey = HeightLimitStore.normalizeKeyPart(sub).ifEmpty { "practice" }
                return HeightLimitStore.HeightContext(
                    serverKey = "hypixel",
                    modeKey = modeKey,
                    mapKey = subKey,
                    displayLabel = "Hypixel Practice ($sub)",
                )
            }

            val rawMap = LocationPackets.currentMapName?.takeIf { it.isNotBlank() }
            val mapKey = rawMap?.let(HeightLimitStore::normalizeKeyPart)?.ifEmpty { null }
            val label = when {
                rawMap != null && rawMode != null -> "$rawMap ($rawMode)"
                rawMap != null -> rawMap
                rawMode != null -> rawMode
                else -> "Hypixel"
            }
            return HeightLimitStore.HeightContext(
                serverKey = "hypixel",
                modeKey = modeKey,
                mapKey = mapKey,
                displayLabel = label,
            )
        }

        val host = LocationPackets.currentServerHost?.takeIf { it.isNotBlank() } ?: "singleplayer"
        return HeightLimitStore.HeightContext(
            serverKey = host,
            modeKey = null,
            mapKey = null,
            displayLabel = host,
        )
    }

    fun resolveCurrentLimit(): HeightLimitStore.ResolvedLimit? {
        return store.resolve(
            context = currentContext(),
            remoteMaps = bedwarsMaps,
            compMCActive = LocationPackets.onCompMC && LocationPackets.inGame,
            debugEnabled = HyBedWarsConfig.debugModeEnabled,
            debugHeight = HyBedWarsConfig.debugModeHeight,
        )
    }

    fun hasManualOrSessionOverride(): Boolean {
        return store.hasManualOrSessionOverride(currentContext())
    }

    fun setManualLimit(maxBuild: Int): HeightLimitStore.ResolvedLimit? {
        return store.save(
            context = currentContext(),
            maxBuild = maxBuild,
            source = HeightLimitStore.LimitSource.MANUAL,
            remoteMaps = bedwarsMaps,
        )
    }

    fun learnLimit(maxBuild: Int): HeightLimitStore.ResolvedLimit? {
        return store.save(
            context = currentContext(),
            maxBuild = maxBuild,
            source = HeightLimitStore.LimitSource.LEARNED,
            remoteMaps = bedwarsMaps,
        )
    }

    fun clearCurrentLimit(): Boolean {
        return store.clear(currentContext())
    }

    fun clearSessionOverride() {
        store.clearSessionOverride()
    }

    fun listSavedLimits(): Map<String, HeightLimitStore.LimitEntry> {
        return store.allEntries()
    }
}