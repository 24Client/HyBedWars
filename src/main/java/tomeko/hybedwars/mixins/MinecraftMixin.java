package tomeko.hybedwars.mixins;

//? if 1.8.9 {
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tomeko.hybedwars.event.ClientTickEvents;
import tomeko.hybedwars.interactions.InteractionPriority;
import tomeko.hybedwars.restylers.HeightLimitLearner;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Unique
    private boolean hybedwars$suppressItemUse;

    @Inject(method = "runTick", at = @At("HEAD"))
    private void hybedwars$clientTickStart(CallbackInfo ci) {
        ClientTickEvents.START_CLIENT_TICK.invoker().onStartTick((Minecraft) (Object) this);
    }

    @Inject(method = "runTick", at = @At("RETURN"))
    private void hybedwars$clientTickEnd(CallbackInfo ci) {
        ClientTickEvents.END_CLIENT_TICK.invoker().onEndTick((Minecraft) (Object) this);
    }

    @Inject(method = "rightClickMouse", at = @At("HEAD"))
    private void hybedwars$resetInteractionPriority(CallbackInfo ci) {
        this.hybedwars$suppressItemUse = false;
    }

    @WrapOperation(
            method = "rightClickMouse",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/PlayerControllerMP;isPlayerRightClickingOnEntity(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/entity/Entity;Lnet/minecraft/util/MovingObjectPosition;)Z"
            )
    )
    private boolean hybedwars$prioritizeShopInteractAt(
            PlayerControllerMP controller,
            EntityPlayer player,
            Entity target,
            MovingObjectPosition hitPos,
            Operation<Boolean> original
    ) {
        if (InteractionPriority.isPrioritizedShopEntity(player.worldObj, target)) {
            this.hybedwars$suppressItemUse = true;
        }
        return original.call(controller, player, target, hitPos);
    }

    @WrapOperation(
            method = "rightClickMouse",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/PlayerControllerMP;interactWithEntitySendPacket(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/entity/Entity;)Z"
            )
    )
    private boolean hybedwars$prioritizeShopInteract(
            PlayerControllerMP controller,
            EntityPlayer player,
            Entity target,
            Operation<Boolean> original
    ) {
        if (InteractionPriority.isPrioritizedShopEntity(player.worldObj, target)) {
            this.hybedwars$suppressItemUse = true;
        }
        return original.call(controller, player, target);
    }

    @WrapOperation(
            method = "rightClickMouse",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/PlayerControllerMP;onPlayerRightClick(Lnet/minecraft/client/entity/EntityPlayerSP;Lnet/minecraft/client/multiplayer/WorldClient;Lnet/minecraft/item/ItemStack;Lnet/minecraft/util/BlockPos;Lnet/minecraft/util/EnumFacing;Lnet/minecraft/util/Vec3;)Z"
            )
    )
    private boolean hybedwars$applyBlockInteractionPriority(
            PlayerControllerMP controller,
            EntityPlayerSP player,
            WorldClient world,
            ItemStack heldItem,
            BlockPos pos,
            EnumFacing side,
            Vec3 hitVec,
            Operation<Boolean> original
    ) {
        boolean holdingItem = heldItem != null;
        boolean holdingBlock = holdingItem && heldItem.getItem() instanceof ItemBlock;

        if (!InteractionPriority.isActive()) {
            if (holdingBlock) {
                BlockPos placedPos = world.getBlockState(pos).getBlock().isReplaceable(world, pos) ? pos : pos.offset(side);
                HeightLimitLearner.recordBlockPlacementAttempt(placedPos.getY());
            }
            return original.call(controller, player, world, heldItem, pos, side, hitVec);
        }

        Block block = world.getBlockState(pos).getBlock();
        InteractionPriority.BlockTier tier = InteractionPriority.classifyBlock(block);
        boolean holdingBlockClickHazard = InteractionPriority.isBlockClickHazardItem(heldItem);
        InteractionPriority.BlockClickDecision decision = InteractionPriority.decideBlockClick(
                tier,
                player.isSneaking(),
                holdingItem,
                holdingBlock,
                holdingBlockClickHazard,
                InteractionPriority.isAutoSwitchChestSlotEnabled()
        );

        if (decision == InteractionPriority.BlockClickDecision.OPEN_PRIORITY_NO_FALLTHROUGH) {
            this.hybedwars$suppressItemUse = true;
            if (holdingBlock) {
                BlockPos placedPos = block.isReplaceable(world, pos) ? pos : pos.offset(side);
                HeightLimitLearner.recordBlockPlacementAttempt(placedPos.getY());
            }
            return original.call(controller, player, world, heldItem, pos, side, hitVec);
        } else if (decision == InteractionPriority.BlockClickDecision.SWITCH_SLOT_AND_OPEN) {
            this.hybedwars$suppressItemUse = true;
            int safeSlot = InteractionPriority.findSafeChestHotbarSlot(player);
            if (safeSlot < 0) {
                return false;
            }
            player.inventory.currentItem = safeSlot;
            ItemStack safeItem = player.inventory.getCurrentItem();
            return original.call(controller, player, world, safeItem, pos, side, hitVec);
        } else if (decision == InteractionPriority.BlockClickDecision.CANCEL_ALL) {
            this.hybedwars$suppressItemUse = true;
            return false;
        } else if (decision == InteractionPriority.BlockClickDecision.SKIP_BLOCK_USE_ITEM) {
            return false;
        }
        if (holdingBlock) {
            BlockPos placedPos = block.isReplaceable(world, pos) ? pos : pos.offset(side);
            HeightLimitLearner.recordBlockPlacementAttempt(placedPos.getY());
        }
        return original.call(controller, player, world, heldItem, pos, side, hitVec);
    }

    @WrapOperation(
            method = "rightClickMouse",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/PlayerControllerMP;sendUseItem(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/world/World;Lnet/minecraft/item/ItemStack;)Z"
            )
    )
    private boolean hybedwars$suppressItemUseFallthrough(
            PlayerControllerMP controller,
            EntityPlayer player,
            World world,
            ItemStack heldItem,
            Operation<Boolean> original
    ) {
        if (this.hybedwars$suppressItemUse) {
            return false;
        }
        return original.call(controller, player, world, heldItem);
    }
}
//?}