package com.glassystarlight.strata.client.mixin;

import com.glassystarlight.strata.ClientStressCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {

    @Inject(method = "onDisconnect", at = @At("HEAD"))
    private void strata$onDisconnect(CallbackInfo ci) {
        ClientStressCache.clear();
    }
}
