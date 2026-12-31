package tomeko.hybedwars.location

import tomeko.hybedwars.utils.removeFormatting
import java.util.Locale

object ScoreboardLocationParser {
    private val NON_PRINTABLE = Regex("[^\\x20-\\x7E]")
    private val MULTI_SPACE = Regex("\\s+")
    private val MODE_LINE = Regex("^(?:mode|game|practice)\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val MAP_LINE = Regex("^(?:map|arena)\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)

    private val PRACTICE_CLUB_HOSTS = listOf("bedwarspractice.club")

    private val HYPIXEL_PRACTICE_KEYWORDS = listOf(
        "fireball" to "Fireball/TNT Jumping",
        "tnt jump" to "Fireball/TNT Jumping",
        "bridging" to "Bridging",
        "pearl clutch" to "Pearl Clutching",
        "pearl" to "Pearl Clutching",
        "mlg" to "MLG",
        "bow" to "Bow",
    )

    private val PRACTICE_CLUB_MODE_KEYWORDS = listOf(
        "top bridge" to "Top Bridge",
        "bed fight" to "Bed Fight",
        "void fight" to "Void Fight",
        "block sumo" to "Block Sumo",
        "wall run" to "Wall Run",
        "fireball" to "Fireball Jump",
        "tnt jump" to "TNT Jump",
        "clutch" to "Clutch",
        "bridging" to "Bridging",
        "mlg" to "MLG",
        "2v2" to "2v2",
        "1v1" to "1v1",
        "duel" to "Duel",
    )

    data class PracticeClubState(
        val inLobby: Boolean,
        val mode: String?,
        val map: String?,
    )

    fun isBedwarsLocation(serverTypeName: String?, mode: String?): Boolean {
        if (serverTypeName == "Bed Wars") return true
        return mode != null && mode.trim().uppercase(Locale.ROOT).startsWith("BEDWARS_")
    }

    fun normalizeServerHost(address: String?): String {
        val raw = address?.trim()?.lowercase(Locale.ROOT) ?: return "singleplayer"
        if (raw.isEmpty()) return "singleplayer"
        val host = raw.substringBeforeLast(':').trimEnd('.')
        return host.ifEmpty { "singleplayer" }
    }

    fun isBedwarsPracticeHost(address: String?): Boolean {
        if (address.isNullOrBlank()) return false
        val host = normalizeServerHost(address)
        return PRACTICE_CLUB_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    fun cleanLine(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .removeFormatting()
            .replace(NON_PRINTABLE, "")
            .replace(MULTI_SPACE, " ")
            .trim()
    }

    fun parseHypixelPracticeSubMode(lines: List<String>): String? {
        val cleaned = lines.map(::cleanLine).filter { it.isNotEmpty() }
        for (line in cleaned) {
            val match = MODE_LINE.matchEntire(line)
            if (match != null) {
                val value = match.groupValues[1].trim()
                if (value.isNotEmpty() && !value.equals("lobby", ignoreCase = true)) {
                    return value
                }
            }
        }

        val hasLobbyLine = cleaned.any {
            val lower = it.lowercase(Locale.ROOT)
            lower.contains("lobby") && !lower.contains("return")
        }
        if (hasLobbyLine) return null

        for (line in cleaned) {
            val lower = line.lowercase(Locale.ROOT)
            if (lower.contains("hypixel")) continue
            for ((keyword, label) in HYPIXEL_PRACTICE_KEYWORDS) {
                if (lower.contains(keyword)) return label
            }
        }
        return null
    }

    fun parseBedwarsPracticeClub(title: String?, lines: List<String>): PracticeClubState {
        val cleanTitle = cleanLine(title)
        val cleaned = lines.map(::cleanLine).filter { it.isNotEmpty() }

        var mode: String? = null
        var map: String? = null
        var hasLobbySignal = false
        var hasActiveSignal = false

        val titleLower = cleanTitle.lowercase(Locale.ROOT)
        if (titleLower.contains("lobby") || titleLower.contains("hub")) {
            hasLobbySignal = true
        }

        for (line in cleaned) {
            val lower = line.lowercase(Locale.ROOT)
            if (lower.contains("bedwarspractice") || lower.contains("bwpractice")) continue

            val mapMatch = MAP_LINE.matchEntire(line)
            if (mapMatch != null) {
                val value = mapMatch.groupValues[1].trim()
                if (value.isNotEmpty()) {
                    map = value
                    hasActiveSignal = true
                }
                continue
            }

            val modeMatch = MODE_LINE.matchEntire(line)
            if (modeMatch != null) {
                val value = modeMatch.groupValues[1].trim()
                if (value.isNotEmpty()) {
                    if (value.equals("lobby", ignoreCase = true) || value.equals("hub", ignoreCase = true)) {
                        hasLobbySignal = true
                    } else {
                        mode = value
                        hasActiveSignal = true
                    }
                }
                continue
            }

            if (lower.contains("lobby") || lower.contains("hub") || lower.contains("online:")) {
                hasLobbySignal = true
            }
            if (
                lower.contains("time:") ||
                lower.contains("timer:") ||
                lower.contains("opponent") ||
                lower.contains("blocks:") ||
                lower.contains("bed:") ||
                lower.contains("kills:") ||
                lower.contains("best:") ||
                lower.contains("attempts:")
            ) {
                hasActiveSignal = true
            }
        }

        if (hasLobbySignal && !hasActiveSignal) {
            return PracticeClubState(inLobby = true, mode = null, map = null)
        }

        if (mode == null) {
            val isGenericTitle = cleanTitle.isEmpty() ||
                titleLower.contains("bedwars practice") ||
                titleLower.contains("bedwarspractice") ||
                titleLower.contains("bwpractice") ||
                titleLower == "practice"

            if (!isGenericTitle && !titleLower.contains("lobby") && !titleLower.contains("hub")) {
                mode = cleanTitle
                hasActiveSignal = true
            } else {
                for (line in cleaned) {
                    val lower = line.lowercase(Locale.ROOT)
                    if (lower.contains("bedwarspractice") || lower.contains("bwpractice")) continue
                    val hit = PRACTICE_CLUB_MODE_KEYWORDS.firstOrNull { lower.contains(it.first) }
                    if (hit != null) {
                        mode = hit.second
                        hasActiveSignal = true
                        break
                    }
                }
            }
        }

        if (!hasActiveSignal && mode == null && map == null) {
            return PracticeClubState(inLobby = true, mode = null, map = null)
        }

        return PracticeClubState(
            inLobby = false,
            mode = mode ?: "Practice",
            map = map,
        )
    }
}
