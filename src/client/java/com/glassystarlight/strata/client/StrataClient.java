package com.glassystarlight.strata.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.glassystarlight.strata.ClientStressCache;
import com.glassystarlight.strata.StressSyncPayload;
import com.glassystarlight.strata.Strata;

public class StrataClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Strata.LOGGER.info("Strata: Client initializing");

        // Register client-side payload receiver
        ClientPlayNetworking.registerGlobalReceiver(StressSyncPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                ClientStressCache.updateStress(payload.chunkX(), payload.chunkZ(), payload.stress());
            });
        });
    }

    /**
     * Update stress cache from received network data.
     */
    public static void updateStressCache(int chunkX, int chunkZ, float stress) {
        ClientStressCache.updateStress(chunkX, chunkZ, stress);
    }
}
