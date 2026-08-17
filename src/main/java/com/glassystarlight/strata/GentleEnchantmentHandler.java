package com.glassystarlight.strata;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent;

/**
 * 拦截对附魔等级的查询，从受限物品上强行移除“轻柔”附魔。
 * 虽然 data pack 里配置了支持 armor 和 pickaxes，
 * 但在此处会过滤掉石/金/铁/木镐，以及皮革/金/铁盔甲。
 */
@EventBusSubscriber(modid = Strata.MODID)
public class GentleEnchantmentHandler {

    // 禁用列表 Tag
    private static final TagKey<Item> FORBIDDEN_ITEMS = 
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Strata.MODID, "enchantable/gentle_forbidden"));

    /**
     * 该事件在查询某物品上的附魔（无论是单独查询还是全部查询）时触发。
     * 如果物品包含在 forbidden tag 中，且查询的是 GENTLE 附魔，则将其移除/设为0，
     * 从而使禁用物品上的轻柔附魔“失效”并对所有涉及有效性的逻辑隐藏。
     */
    @SubscribeEvent
    public static void onGetEnchantmentLevel(GetEnchantmentLevelEvent event) {
        if (event.isTargetting(ModEnchantments.GENTLE)) {
            ItemStack stack = event.getStack();
            // 如果这个物品属于“禁止附魔”名单
            if (stack.is(FORBIDDEN_ITEMS)) {
                // 如果查询的是特定附魔
                var gentleHolder = event.getHolder(ModEnchantments.GENTLE).orElse(null);
                if (gentleHolder != null) {
                    event.getEnchantments().set(gentleHolder, 0);
                }
            }
        }
    }
}
