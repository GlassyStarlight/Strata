package com.glassystarlight.strata;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * 客户端专属逻辑。
 * 该类不会在专用服务器加载，避免从服务端访问客户端代码。
 */
@Mod(value = Strata.MODID, dist = Dist.CLIENT)
public class StrataClient {
    public StrataClient(ModContainer container, IEventBus modEventBus) {
        // 允许 NeoForge 为本模组的配置创建配置界面。
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);

        // 注册 MOD 级事件
        modEventBus.addListener(this::onClientSetup);
        
        // 注册游戏运行期（FORGE 总线）事件
        NeoForge.EVENT_BUS.register(new ClientGameEvents());
    }

    private void onClientSetup(FMLClientSetupEvent event) {
        Strata.LOGGER.info("HELLO FROM CLIENT SETUP");
    }

    /**
     * 接收服务端同步过来的区块地应力数据并更新缓存。
     * 
     * @param chunkX  区块 X 坐标
     * @param chunkZ  区块 Z 坐标
     * @param stress  当前应力值（0 ~ 100）
     */
    public static void updateStressCache(int chunkX, int chunkZ, float stress) {
        ClientStressCache.updateStress(chunkX, chunkZ, stress);
    }

    /**
     * 监听实际游戏运行时的客户端事件
     */
    private static class ClientGameEvents {
        /**
         * 退出世界或断开连接时，清空缓存。
         */
        @SubscribeEvent
        public void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientStressCache.clear();
        }

        /**
         * 客户端卸载区块时，从缓存中移除该区块数据，避免内存泄漏。
         */
        @SubscribeEvent
        public void onChunkUnload(ChunkEvent.Unload event) {
            if (event.getLevel().isClientSide()) {
                ClientStressCache.removeStress(event.getChunk().getPos().x, event.getChunk().getPos().z);
            }
        }

        /**
         * 渲染 F3 Debug 屏幕时，添加应力数据。
         */
        @SubscribeEvent
        public void onDebugText(CustomizeGuiOverlayEvent.DebugText event) {
            var mc = Minecraft.getInstance();
            if (mc.player != null) {
                int chunkX = mc.player.chunkPosition().x;
                int chunkZ = mc.player.chunkPosition().z;
                
                float stress = ClientStressCache.getStress(chunkX, chunkZ);
                if (stress >= 0) {
                    event.getLeft().add(String.format("[Strata] Chunk Stress: %.1f", stress));
                } else {
                    event.getLeft().add("[Strata] Chunk Stress: Waiting for server...");
                }
            }
        }
    }
}

