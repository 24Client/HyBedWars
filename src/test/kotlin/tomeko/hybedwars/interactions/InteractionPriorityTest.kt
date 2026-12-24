package tomeko.hybedwars.interactions

//? if 1.8.9 {
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tomeko.hybedwars.interactions.InteractionPriority.BlockClickDecision
import tomeko.hybedwars.interactions.InteractionPriority.BlockTier
import tomeko.hybedwars.interactions.InteractionPriority.HotbarSlotCategory

class InteractionPriorityTest {

    @Test
    fun `priority containers open without item fallthrough and protect against sneak item use`() {
        // Normal right-click with fireball/gapple/sword/empty hand -> open chest, block fallthrough
        assertEquals(
            BlockClickDecision.OPEN_PRIORITY_NO_FALLTHROUGH,
            InteractionPriority.decideBlockClick(BlockTier.PRIORITY_CONTAINER, sneaking = false, holdingItem = true, holdingBlock = false),
        )
        assertEquals(
            BlockClickDecision.OPEN_PRIORITY_NO_FALLTHROUGH,
            InteractionPriority.decideBlockClick(BlockTier.PRIORITY_CONTAINER, sneaking = false, holdingItem = false, holdingBlock = false),
        )
        assertEquals(
            BlockClickDecision.OPEN_PRIORITY_NO_FALLTHROUGH,
            InteractionPriority.decideBlockClick(BlockTier.PRIORITY_CONTAINER, sneaking = false, holdingItem = true, holdingBlock = true),
        )

        // Sneaking with non-block item (fireball, gapple, pearl) -> cancel completely
        assertEquals(
            BlockClickDecision.CANCEL_ALL,
            InteractionPriority.decideBlockClick(BlockTier.PRIORITY_CONTAINER, sneaking = true, holdingItem = true, holdingBlock = false),
        )

        // Sneaking with placeable block (wool, wood) -> allow normal block placement on chest
        assertEquals(
            BlockClickDecision.ALLOW_BLOCK_NORMAL,
            InteractionPriority.decideBlockClick(BlockTier.PRIORITY_CONTAINER, sneaking = true, holdingItem = true, holdingBlock = true),
        )

        // Holding a server-side RIGHT_CLICK_BLOCK hazard item (fireball, spawn egg, bedbug, bridge egg, pop-up tower)
        // -> cancel when auto-switch is off, switch slot and open when auto-switch is on and not sneaking
        assertEquals(
            BlockClickDecision.CANCEL_ALL,
            InteractionPriority.decideBlockClick(
                BlockTier.PRIORITY_CONTAINER,
                sneaking = false,
                holdingItem = true,
                holdingBlock = false,
                holdingBlockClickHazard = true,
                autoSwitchChestSlot = false,
            ),
        )
        assertEquals(
            BlockClickDecision.SWITCH_SLOT_AND_OPEN,
            InteractionPriority.decideBlockClick(
                BlockTier.PRIORITY_CONTAINER,
                sneaking = false,
                holdingItem = true,
                holdingBlock = false,
                holdingBlockClickHazard = true,
                autoSwitchChestSlot = true,
            ),
        )
        assertEquals(
            BlockClickDecision.CANCEL_ALL,
            InteractionPriority.decideBlockClick(
                BlockTier.PRIORITY_CONTAINER,
                sneaking = true,
                holdingItem = true,
                holdingBlock = true,
                holdingBlockClickHazard = true,
                autoSwitchChestSlot = true,
            ),
        )
    }

    @Test
    fun `selects safest available hotbar slot and falls back when hotbar has only unsafe items`() {
        // Prefers empty slot over passive/tool, sword, and block
        val withEmpty = arrayOf(
            HotbarSlotCategory.SWORD,
            HotbarSlotCategory.SAFE_BLOCK,
            HotbarSlotCategory.PASSIVE_OR_TOOL,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.EMPTY,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
        )
        assertEquals(4, InteractionPriority.selectBestSafeHotbarSlot(withEmpty, currentSlot = 3))

        // Prefers passive/tool over sword and block when no empty slot exists
        val withTool = arrayOf(
            HotbarSlotCategory.SWORD,
            HotbarSlotCategory.SAFE_BLOCK,
            HotbarSlotCategory.PASSIVE_OR_TOOL,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
        )
        assertEquals(2, InteractionPriority.selectBestSafeHotbarSlot(withTool, currentSlot = 3))

        // Prefers sword over block when no empty/passive/tool slot exists
        val withSwordAndBlock = arrayOf(
            HotbarSlotCategory.SAFE_BLOCK,
            HotbarSlotCategory.SWORD,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
        )
        assertEquals(1, InteractionPriority.selectBestSafeHotbarSlot(withSwordAndBlock, currentSlot = 2))

        // Falls back to block when only blocks + unsafe items exist
        val blockOnly = arrayOf(
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.SAFE_BLOCK,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
            HotbarSlotCategory.UNSAFE,
        )
        assertEquals(2, InteractionPriority.selectBestSafeHotbarSlot(blockOnly, currentSlot = 0))

        // Returns -1 when every hotbar slot is unsafe
        val allUnsafe = Array(9) { HotbarSlotCategory.UNSAFE }
        assertEquals(-1, InteractionPriority.selectBestSafeHotbarSlot(allUnsafe, currentSlot = 0))
    }

    @Test
    fun `recognizes Compact Pop-up Tower display names with or without formatting codes`() {
        assertTrue(InteractionPriority.isPopupTowerName("§aCompact Pop-up Tower"))
        assertTrue(InteractionPriority.isPopupTowerName("Compact Popup Tower"))
        assertFalse(InteractionPriority.isPopupTowerName(null))
        assertFalse(InteractionPriority.isPopupTowerName("Chest"))
        assertFalse(InteractionPriority.isPopupTowerName("§eTrapped Chest"))
    }

    @Test
    fun `deprioritized containers yield to held item use and avoid opening decorative GUIs`() {
        // Holding fireball/gapple/sword (not sneaking or sneaking) -> skip decorative container, use item
        assertEquals(
            BlockClickDecision.SKIP_BLOCK_USE_ITEM,
            InteractionPriority.decideBlockClick(BlockTier.DEPRIORITIZED_CONTAINER, sneaking = false, holdingItem = true, holdingBlock = false),
        )
        assertEquals(
            BlockClickDecision.SKIP_BLOCK_USE_ITEM,
            InteractionPriority.decideBlockClick(BlockTier.DEPRIORITIZED_CONTAINER, sneaking = true, holdingItem = true, holdingBlock = false),
        )

        // Empty hand or non-sneaking block -> cancel so decorative furnace/crafting table doesn't open
        assertEquals(
            BlockClickDecision.CANCEL_ALL,
            InteractionPriority.decideBlockClick(BlockTier.DEPRIORITIZED_CONTAINER, sneaking = false, holdingItem = false, holdingBlock = false),
        )
        assertEquals(
            BlockClickDecision.CANCEL_ALL,
            InteractionPriority.decideBlockClick(BlockTier.DEPRIORITIZED_CONTAINER, sneaking = false, holdingItem = true, holdingBlock = true),
        )

        // Sneaking with placeable block -> allow placing block against decorative container
        assertEquals(
            BlockClickDecision.ALLOW_BLOCK_NORMAL,
            InteractionPriority.decideBlockClick(BlockTier.DEPRIORITIZED_CONTAINER, sneaking = true, holdingItem = true, holdingBlock = true),
        )
    }

    @Test
    fun `normal blocks always pass through untouched`() {
        assertEquals(
            BlockClickDecision.ALLOW_BLOCK_NORMAL,
            InteractionPriority.decideBlockClick(BlockTier.NORMAL, sneaking = false, holdingItem = true, holdingBlock = false),
        )
        assertEquals(
            BlockClickDecision.ALLOW_BLOCK_NORMAL,
            InteractionPriority.decideBlockClick(BlockTier.NORMAL, sneaking = true, holdingItem = true, holdingBlock = true),
        )
    }

    @Test
    fun `recognizes Hypixel BedWars shop hologram labels with or without color codes`() {
        assertTrue(InteractionPriority.isShopHologramText("§e§lRIGHT CLICK"))
        assertTrue(InteractionPriority.isShopHologramText("§bITEM SHOP"))
        assertTrue(InteractionPriority.isShopHologramText("§bTEAM UPGRADES"))
        assertTrue(InteractionPriority.isShopHologramText("§bSOLO UPGRADES"))
        assertTrue(InteractionPriority.isShopHologramText("§aQuick Buy"))

        assertFalse(InteractionPriority.isShopHologramText(null))
        assertFalse(InteractionPriority.isShopHologramText(""))
        assertFalse(InteractionPriority.isShopHologramText("§c[MVP+] joelheath24"))
        assertFalse(InteractionPriority.isShopHologramText("§bDiamond Tier II"))
    }
}
//?}
