package com.glassystarlight.strata;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * 自定义附魔："轻柔" (Gentle)。
 * <p>
 * 该附魔可附加到盔甲和镐上，能避免触发岩爆和坍塌。
 * 在 1.21.1 中附魔是数据包注册表，实际条目由 {@code data/strata/enchantment/gentle.json} 提供，
 * 代码端仅持有 ResourceKey 用于查询等级/判断是否生效。
 */
public class ModEnchantments {

    public static final ResourceKey<Enchantment> GENTLE =
            ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(Strata.MODID, "gentle"));
}
