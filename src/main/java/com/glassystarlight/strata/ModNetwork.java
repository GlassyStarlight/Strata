package com.glassystarlight.strata;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 网络载荷（Payload）注册与处理。
 * <p>
 * 对应 strata_ai_dev_doc.md 第 8 节要求，使用 NeoForge 21.1.x 的 Payload 系统。
 * 仅注册 Phase 1 需要的：Server → Client 的 {@link StressSyncPayload}。
 */
@EventBusSubscriber(modid = Strata.MODID)
public class ModNetwork {
    /** 网络协议版本，用于服务端/客户端匹配。 */
    public static final String PROTOCOL_VERSION = "1";

    /**
     * 注册所有 Payload。在 RegisterPayloadHandlersEvent 中被 NeoForge 调用。
     */
    @SubscribeEvent
    public static void register(final RegisterPayloadHandlersEvent event) {
        // 建立（服务端视角的）注册器
        final PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);

        // 客户端会收到服务端发来的应力同步包
        registrar.playToClient(
                StressSyncPayload.TYPE,
                StressSyncPayload.STREAM_CODEC,
                (IPayloadHandler<StressSyncPayload>) StressSyncPayload::handle
        );
    }
}
