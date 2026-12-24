package tomeko.hybedwars.interactions

//? if 1.8.9 {
import net.minecraft.block.Block
import net.minecraft.block.BlockAnvil
import net.minecraft.block.BlockBeacon
import net.minecraft.block.BlockBrewingStand
import net.minecraft.block.BlockChest
import net.minecraft.block.BlockDispenser
import net.minecraft.block.BlockEnchantmentTable
import net.minecraft.block.BlockEnderChest
import net.minecraft.block.BlockFurnace
import net.minecraft.block.BlockHopper
import net.minecraft.block.BlockJukebox
import net.minecraft.block.BlockNote
import net.minecraft.block.BlockWorkbench
import net.minecraft.client.Minecraft
import net.minecraft.entity.Entity
import net.minecraft.entity.item.EntityArmorStand
import net.minecraft.entity.passive.EntityVillager
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.item.ItemBlock
import net.minecraft.item.ItemEgg
import net.minecraft.item.ItemFireball
import net.minecraft.item.ItemMonsterPlacer
import net.minecraft.item.ItemShears
import net.minecraft.item.ItemSnowball
import net.minecraft.item.ItemStack
import net.minecraft.item.ItemSword
import net.minecraft.item.ItemTool
import net.minecraft.util.AxisAlignedBB
import net.minecraft.world.World
import tomeko.hybedwars.config.HyBedWarsConfig
import tomeko.hybedwars.location.LocationPackets
import java.util.Locale

/**
 * Three-tier right-click interaction priority for Hypixel BedWars:
 * 1. Chests, Ender Chests, and BedWars Shop NPCs (all shopkeeper skins)
 * 2. Held item right-click function (any item, including custom server items like fireballs)
 * 3. Unnecessary / decorative containers (crafting tables, furnaces, anvils, hoppers, etc.)
 *
 * Default behavior is purely client-side input gating; optional hotbar auto-switching
 * for chests is disabled by default.
 */
object InteractionPriority {

    enum class BlockTier {
        PRIORITY_CONTAINER,
        DEPRIORITIZED_CONTAINER,
        NORMAL,
    }

    enum class BlockClickDecision {
        ALLOW_BLOCK_NORMAL,
        OPEN_PRIORITY_NO_FALLTHROUGH,
        SWITCH_SLOT_AND_OPEN,
        CANCEL_ALL,
        SKIP_BLOCK_USE_ITEM,
    }

    enum class HotbarSlotCategory(val priority: Int) {
        EMPTY(0),
        PASSIVE_OR_TOOL(1),
        SWORD(2),
        SAFE_BLOCK(3),
        UNSAFE(-1),
    }

    private val FORMATTING_CODES = Regex("§[0-9a-zA-Z]")

    private val SHOP_HOLOGRAM_KEYWORDS = listOf(
        "RIGHT CLICK",
        "ITEM SHOP",
        "TEAM UPGRADES",
        "SOLO UPGRADES",
        "UPGRADES",
        "QUICK BUY",
    )

    @JvmStatic
    fun isActive(): Boolean {
        if (!HyBedWarsConfig.enabled || !HyBedWarsConfig.interactionPriority) return false
        if (!HyBedWarsConfig.interactionPriorityBedwarsOnly) return true
        return HyBedWarsConfig.debugModeEnabled || (LocationPackets.inBedwars && LocationPackets.inGame)
    }

    @JvmStatic
    fun classifyBlock(block: Block?): BlockTier {
        if (block == null) return BlockTier.NORMAL
        if (block is BlockChest || block is BlockEnderChest) {
            return if (HyBedWarsConfig.prioritizeChests) BlockTier.PRIORITY_CONTAINER else BlockTier.NORMAL
        }
        val isOtherContainer = block is BlockWorkbench ||
            block is BlockFurnace ||
            block is BlockAnvil ||
            block is BlockHopper ||
            block is BlockDispenser ||
            block is BlockEnchantmentTable ||
            block is BlockBrewingStand ||
            block is BlockBeacon ||
            block is BlockNote ||
            block is BlockJukebox
        if (isOtherContainer) {
            return if (HyBedWarsConfig.deprioritizeOtherContainers) BlockTier.DEPRIORITIZED_CONTAINER else BlockTier.NORMAL
        }
        return BlockTier.NORMAL
    }

    @JvmStatic
    fun isPopupTowerName(rawName: String?): Boolean {
        if (rawName.isNullOrBlank()) return false
        val plain = FORMATTING_CODES.replace(rawName, "").trim().uppercase(Locale.ROOT)
        return plain.contains("POP-UP TOWER") || plain.contains("POPUP TOWER")
    }

    @JvmStatic
    fun isBlockClickHazardItem(stack: ItemStack?): Boolean {
        val item = stack?.item ?: return false
        if (item is ItemFireball || item is ItemMonsterPlacer || item is ItemSnowball || item is ItemEgg) {
            return true
        }
        if (item is ItemBlock && item.block is BlockChest) {
            return stack.hasDisplayName() && isPopupTowerName(stack.displayName)
        }
        return false
    }

    @JvmStatic
    fun classifyHotbarStack(stack: ItemStack?): HotbarSlotCategory {
        if (stack == null) return HotbarSlotCategory.EMPTY
        if (isBlockClickHazardItem(stack)) return HotbarSlotCategory.UNSAFE
        val item = stack.item ?: return HotbarSlotCategory.EMPTY
        if (item is ItemTool || item is ItemShears) return HotbarSlotCategory.PASSIVE_OR_TOOL
        if (item.javaClass == Item::class.java && item != Items.compass) return HotbarSlotCategory.PASSIVE_OR_TOOL
        if (item is ItemSword) return HotbarSlotCategory.SWORD
        if (item is ItemBlock) return HotbarSlotCategory.SAFE_BLOCK
        return HotbarSlotCategory.UNSAFE
    }

    @JvmStatic
    fun selectBestSafeHotbarSlot(categories: Array<HotbarSlotCategory>, currentSlot: Int): Int {
        var bestSlot = -1
        var bestPriority = Int.MAX_VALUE
        val limit = minOf(categories.size, 9)
        for (slot in 0 until limit) {
            if (slot == currentSlot) continue
            val category = categories[slot]
            if (category == HotbarSlotCategory.UNSAFE) continue
            if (category.priority < bestPriority) {
                bestPriority = category.priority
                bestSlot = slot
                if (bestPriority == 0) break
            }
        }
        return bestSlot
    }

    @JvmStatic
    fun findSafeChestHotbarSlot(player: EntityPlayer): Int {
        val inventory = player.inventory ?: return -1
        val main = inventory.mainInventory ?: return -1
        val categories = Array(9) { slot ->
            classifyHotbarStack(if (slot < main.size) main[slot] else null)
        }
        return selectBestSafeHotbarSlot(categories, inventory.currentItem)
    }

    @JvmStatic
    fun isAutoSwitchChestSlotEnabled(): Boolean = HyBedWarsConfig.autoSwitchChestSlot

    @JvmStatic
    fun decideBlockClick(
        tier: BlockTier,
        sneaking: Boolean,
        holdingItem: Boolean,
        holdingBlock: Boolean,
        holdingBlockClickHazard: Boolean = false,
        autoSwitchChestSlot: Boolean = false,
    ): BlockClickDecision = when (tier) {
        BlockTier.PRIORITY_CONTAINER -> when {
            holdingBlockClickHazard -> if (!sneaking && autoSwitchChestSlot) {
                BlockClickDecision.SWITCH_SLOT_AND_OPEN
            } else {
                BlockClickDecision.CANCEL_ALL
            }
            sneaking && holdingItem && !holdingBlock -> BlockClickDecision.CANCEL_ALL
            sneaking && holdingBlock -> BlockClickDecision.ALLOW_BLOCK_NORMAL
            else -> BlockClickDecision.OPEN_PRIORITY_NO_FALLTHROUGH
        }
        BlockTier.DEPRIORITIZED_CONTAINER -> when {
            sneaking && holdingBlock -> BlockClickDecision.ALLOW_BLOCK_NORMAL
            holdingItem && !holdingBlock -> BlockClickDecision.SKIP_BLOCK_USE_ITEM
            else -> BlockClickDecision.CANCEL_ALL
        }
        BlockTier.NORMAL -> BlockClickDecision.ALLOW_BLOCK_NORMAL
    }

    @JvmStatic
    fun isShopHologramText(rawName: String?): Boolean {
        if (rawName.isNullOrBlank()) return false
        val plain = FORMATTING_CODES.replace(rawName, "").trim().uppercase(Locale.ROOT)
        if (plain.isEmpty()) return false
        return SHOP_HOLOGRAM_KEYWORDS.any { keyword ->
            plain == keyword || plain.contains(keyword)
        }
    }

    @JvmStatic
    fun isPrioritizedShopEntity(world: World?, entity: Entity?): Boolean {
        if (world == null || entity == null) return false
        if (!isActive() || !HyBedWarsConfig.prioritizeShopNpcs) return false

        // Never treat real players (teammates or enemies) as shop NPCs
        if (entity is EntityPlayer && isRealPlayer(entity)) return false

        // Villagers in BedWars are shopkeepers
        if (entity is EntityVillager) return true

        // Check if the targeted entity itself is a shop hologram stand
        if (entity is EntityArmorStand && hasShopName(entity)) return true

        // Check invisible hologram ArmorStands floating above any shopkeeper skin
        // (Player NPC, Chicken Stack, Blaze, Slime, Enderman, etc.)
        val searchBox = AxisAlignedBB(
            entity.posX - 1.5,
            entity.posY - 0.5,
            entity.posZ - 1.5,
            entity.posX + 1.5,
            entity.posY + 4.5,
            entity.posZ + 1.5,
        )
        val stands = world.getEntitiesWithinAABB(EntityArmorStand::class.java, searchBox)
        for (stand in stands) {
            if (hasShopName(stand)) return true
        }
        return false
    }

    private fun isRealPlayer(player: EntityPlayer): Boolean {
        val netHandler = Minecraft.getMinecraft().netHandler ?: return player.uniqueID.version() == 4
        return netHandler.getPlayerInfo(player.uniqueID) != null
    }

    private fun hasShopName(stand: EntityArmorStand): Boolean {
        if (isShopHologramText(stand.customNameTag)) return true
        val display = stand.displayName?.unformattedText
        return isShopHologramText(display)
    }
}
//?}
