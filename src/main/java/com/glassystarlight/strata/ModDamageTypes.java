package com.glassystarlight.strata;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;

public class ModDamageTypes {

    public static final ResourceKey<DamageType> ROCK_BURST_MOVING =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(Strata.MOD_ID, "rock_burst_moving"));

    public static final ResourceKey<DamageType> ROCK_BURST_STILL =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(Strata.MOD_ID, "rock_burst_still"));

    public static final ResourceKey<DamageType> ROCK_BURST_NARROW =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(Strata.MOD_ID, "rock_burst_narrow"));
}
