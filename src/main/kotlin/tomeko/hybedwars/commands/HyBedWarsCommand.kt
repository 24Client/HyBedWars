package tomeko.hybedwars.commands

//? if fabric {
/*import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal
*///?}
//? if ornithe {
import com.mojang.brigadier.arguments.IntegerArgumentType
import net.minecraft.client.Minecraft
import net.minecraft.util.ChatComponentText
import net.ornithemc.osl.lifecycle.api.client.MinecraftClientEvents
import org.polyfrost.oneconfig.api.commands.v1.CommandManager
import org.polyfrost.oneconfig.api.commands.v1.CommandManager.literal
//?}
import org.polyfrost.oneconfig.utils.v1.dsl.openUI
//? if ornithe {
import org.polyfrost.oneconfig.internal.legacy.command.ClientCommandRegistrationCallback
//?}
import tomeko.hybedwars.config.HyBedWarsConfig
import tomeko.hybedwars.restylers.HeightLimitData
import tomeko.hybedwars.restylers.HeightLimitRenderer
import tomeko.hybedwars.utils.Constants
import kotlin.math.floor

object HyBedWarsCommand {
    private var shouldOpenConfig: Boolean = false

    fun register() {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            val root = literal(Constants.MOD_ID)
                .executes { _ ->
                    shouldOpenConfig = true
                    return@executes 1
                }

            //? if ornithe {
            val height = literal("height")
                .executes { _ ->
                    showCurrentHeight()
                    return@executes 1
                }
                .then(
                    literal("here").executes { _ ->
                        val player = Minecraft.getMinecraft().thePlayer
                        if (player == null) {
                            reply("§cPlayer not available.")
                            return@executes 0
                        }
                        val y = floor(player.posY).toInt().coerceIn(1, 255)
                        setHeight(y)
                        return@executes 1
                    }
                )
                .then(
                    literal("clear").executes { _ ->
                        val cleared = HeightLimitData.clearCurrentLimit()
                        HeightLimitRenderer.invalidateCache()
                        val ctx = HeightLimitData.currentContext()
                        if (cleared) {
                            reply("§b[HyBedWars] §7Cleared custom height limit for §f${ctx.displayLabel}§7.")
                        } else {
                            reply("§b[HyBedWars] §7No custom height limit saved for §f${ctx.displayLabel}§7.")
                        }
                        return@executes 1
                    }
                )
                .then(
                    literal("list").executes { _ ->
                        val saved = HeightLimitData.listSavedLimits()
                        if (saved.isEmpty()) {
                            reply("§b[HyBedWars] §7No saved custom or learned height limits.")
                        } else {
                            reply("§b[HyBedWars] §7Saved height limits (${saved.size}):")
                            for ((key, entry) in saved) {
                                reply("§8 - §f$key §7→ §eY ${entry.maxBuild} §7(${entry.source.displayName})")
                            }
                        }
                        return@executes 1
                    }
                )
                .then(
                    CommandManager.argument("y", IntegerArgumentType.integer(1, 255))
                        .executes { ctx ->
                            val y = IntegerArgumentType.getInteger(ctx, "y")
                            setHeight(y)
                            return@executes 1
                        }
                )
            root.then(height)
            //?}

            dispatcher.register(root)
        }

        //? if ornithe {
        MinecraftClientEvents.TICK_END.register {
            //?} else {
        /*ClientTickEvents.END_CLIENT_TICK.register {
            *///?}
            if (!shouldOpenConfig) return@register

            HyBedWarsConfig.openUI()

            shouldOpenConfig = false
        }
    }

    //? if ornithe {
    private fun showCurrentHeight() {
        val ctx = HeightLimitData.currentContext()
        val resolved = HeightLimitData.resolveCurrentLimit()
        if (resolved == null) {
            reply("§b[HyBedWars] §7No height limit known for §f${ctx.displayLabel}§7.")
        } else {
            reply(
                "§b[HyBedWars] §7${resolved.displayLabel}: §eY ${resolved.maxBuild} " +
                    "§7(darkening §fY ${resolved.maxBuild - 1}§7, ${resolved.source.displayName})"
            )
        }
        reply("§7Usage: §f/hybedwars height <y|here|clear|list>")
    }

    private fun setHeight(maxBuild: Int) {
        val saved = HeightLimitData.setManualLimit(maxBuild)
        if (saved == null) {
            reply("§c[HyBedWars] Height must be between 1 and 255.")
            return
        }
        HeightLimitRenderer.invalidateCache()
        reply(
            "§b[HyBedWars] §7Set height limit to §eY ${saved.maxBuild} " +
                "§7(darkening §fY ${saved.maxBuild - 1}§7) for §f${saved.displayLabel}§7."
        )
    }

    private fun reply(message: String) {
        val mc = Minecraft.getMinecraft()
        mc.addScheduledTask {
            mc.thePlayer?.addChatMessage(ChatComponentText(message))
        }
    }
    //?}
}