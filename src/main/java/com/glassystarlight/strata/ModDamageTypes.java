package com.glassystarlight.strata;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;

/**
 * 自定义伤害类型的 ResourceKey。
 * <p>
 * DamageType 在 1.21 是数据包注册表 (datapack registry)，
 * 实际条目由 {@code data/strata/damage_type/*.json} 提供，
 * 代码端只需持有 ResourceKey 即可通过 DamageSources.source(key) 获取 DamageSource。
 */
public class ModDamageTypes {

    public static final ResourceKey<DamageType> ROCK_BURST_MOVING =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(Strata.MODID, "rock_burst_moving"));

    public static final ResourceKey<DamageType> ROCK_BURST_STILL =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(Strata.MODID, "rock_burst_still"));

    public static final ResourceKey<DamageType> ROCK_BURST_NARROW =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(Strata.MODID, "rock_burst_narrow"));
}
