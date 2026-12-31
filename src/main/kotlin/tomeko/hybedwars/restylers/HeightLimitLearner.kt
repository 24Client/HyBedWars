package tomeko.hybedwars.restylers

//? if 1.8.9 {
import net.minecraft.client.Minecraft
import net.minecraft.util.ChatComponentText
import tomeko.hybedwars.event.ClientReceiveMessageEvents
//?}
import tomeko.hybedwars.config.HyBedWarsConfig
import tomeko.hybedwars.utils.removeFormatting
import java.util.Locale

object HeightLimitLearner {
    private const val MAX_ATTEMPTS = 8
    private const val ATTEMPT_WINDOW_MS = 1500L
    private const val BURST_WINDOW_MS = 400L

    private val REJECTION_PHRASES = listOf(
        "build height limit",
        "height limit for building",
        "reached the height limit",
        "height limit reached",
        "maximum build height",
        "max build height",
        "cannot build any higher",
        "can't build any higher",
        "cannot place blocks above",
        "can't place blocks above",
        "cannot build higher",
        "can't build higher",
        "above the build limit",
        "past the build limit",
        "exceeds the build limit",
        "reached the build limit",
        "build limit reached",
    )

    private val DOWNWARD_EXCLUSIONS = listOf(
        "further down",
        "below",
        "lower",
        "min build",
        "minimum",
        "void",
    )

    private data class PlacementAttempt(
        val placedY: Int,
        val timeMs: Long,
    )

    private val attempts = ArrayDeque<PlacementAttempt>()

    fun register() {
        //? if 1.8.9 {
        ClientReceiveMessageEvents.GAME.register { message, _ ->
            onMessageReceived(message.unformattedText)
        }
        //?}
    }

    @JvmStatic
    @JvmOverloads
    fun recordBlockPlacementAttempt(placedY: Int, nowMs: Long = System.currentTimeMillis()) {
        if (placedY !in 1..255) return
        synchronized(attempts) {
            pruneLocked(nowMs)
            attempts.addLast(PlacementAttempt(placedY, nowMs))
            while (attempts.size > MAX_ATTEMPTS) {
                attempts.removeFirst()
            }
        }
    }

    fun clearAttempts() {
        synchronized(attempts) {
            attempts.clear()
        }
    }

    fun isHeightLimitRejectionMessage(rawMessage: String?): Boolean {
        if (rawMessage.isNullOrBlank()) return false
        val plain = rawMessage.removeFormatting().trim()
        if (plain.isEmpty() || plain.length > 160) return false
        if (plain.startsWith("<") || plain.startsWith("[") || plain.contains(": ")) return false

        val lower = plain.lowercase(Locale.ROOT)
        if (DOWNWARD_EXCLUSIONS.any(lower::contains)) return false
        return REJECTION_PHRASES.any(lower::contains)
    }

    fun inferMaxBuildFromRecentAttempts(nowMs: Long = System.currentTimeMillis()): Int? {
        synchronized(attempts) {
            pruneLocked(nowMs)
            val latest = attempts.lastOrNull() ?: return null
            val burstCutoff = latest.timeMs - BURST_WINDOW_MS
            val burstMin = attempts
                .filter { it.timeMs >= burstCutoff }
                .minOfOrNull { it.placedY }
            return burstMin ?: latest.placedY
        }
    }

    fun onMessageReceived(rawMessage: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!HyBedWarsConfig.enabled || !HyBedWarsConfig.heightOverlay || !HyBedWarsConfig.autoLearnHeightLimit) {
            return false
        }
        if (!isHeightLimitRejectionMessage(rawMessage)) return false

        val maxBuild = inferMaxBuildFromRecentAttempts(nowMs) ?: return false
        val current = HeightLimitData.resolveCurrentLimit()
        if (current != null && current.maxBuild == maxBuild &&
            (current.source == HeightLimitStore.LimitSource.MANUAL ||
                current.source == HeightLimitStore.LimitSource.LEARNED ||
                current.source == HeightLimitStore.LimitSource.REMOTE)
        ) {
            return false
        }

        val saved = HeightLimitData.learnLimit(maxBuild) ?: return false
        HeightLimitRenderer.invalidateCache()
        sendClientMessage("§b[HyBedWars] §7Saved height limit §eY ${saved.maxBuild} §7(darkening §fY ${saved.maxBuild - 1}§7) for §f${saved.displayLabel}")
        return true
    }

    private fun pruneLocked(nowMs: Long) {
        val cutoff = nowMs - ATTEMPT_WINDOW_MS
        while (attempts.isNotEmpty() && attempts.first().timeMs < cutoff) {
            attempts.removeFirst()
        }
    }

    private fun sendClientMessage(text: String) {
        //? if 1.8.9 {
        val mc = Minecraft.getMinecraft()
        mc.addScheduledTask {
            mc.thePlayer?.addChatMessage(ChatComponentText(text))
        }
        //?}
    }
}
