package com.glassystarlight.strata.mixin;

import com.glassystarlight.strata.StrataBlockEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(Explosion.class)
public abstract class ExplosionMixin {

    @Shadow
    private Level level;

    @Shadow
    public abstract List<BlockPos> getToBlow();

    @Shadow
    public abstract net.minecraft.world.phys.Vec3 center();

    @Inject(method = "explode", at = @At("RETURN"))
    private void strata$onExplosion(CallbackInfo ci) {
        if (level.isClientSide()) return;
        List<BlockPos> blocks = getToBlow();
        if (blocks == null || blocks.isEmpty()) return;
        BlockPos center = BlockPos.containing(center());
        StrataBlockEvents.onExplosionDetonate(level, center, blocks);
    }
}
