package com.glassystarlight.strata;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceLocation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Strata implements ModInitializer {
    public static final String MOD_ID = "strata";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        LOGGER.info("Strata: Initializing (Fabric 1.21.1)");

        // Load config
        Config.load();

        // Register block events via Mixin (no explicit registration needed here)

        // Register server tick handlers
        ServerTickEvents.END_WORLD_TICK.register(StressUpdateQueue::onWorldTick);

        // Register server player tick for stress sync
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            server.getPlayerList().getPlayers().forEach(ServerStressSyncer::onPlayerTick);
        });

        // Clear player state on server stopping
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ServerStressSyncer.clearAll());

        LOGGER.info("Strata: Initialization complete");
    }
}
