package com.glassystarlight.strata.mixin;

import com.glassystarlight.strata.StrataBlockEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.InteractionResult;

@Mixin(BlockItem.class)
public class BlockItemMixin {

    @Inject(method = "place", at = @At("RETURN"))
    private void strata$onBlockPlace(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (context.getLevel().isClientSide()) return;
        if (cir.getReturnValue() != InteractionResult.CONSUME && cir.getReturnValue() != InteractionResult.SUCCESS) {
            return;
        }
        if (!(context.getLevel() instanceof ServerLevel serverLevel)) return;
        if (!(context.getPlayer() instanceof Player player)) return;

        BlockPos pos = context.getClickedPos();
        BlockState placedState = serverLevel.getBlockState(pos);
        StrataBlockEvents.onBlockPlace(serverLevel, pos, placedState, player);
    }
}
