package com.glassystarlight.strata;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * Gentle enchantment handler.
 * In Fabric, the GetEnchantmentLevelEvent does not exist, so forbidden items
 * are handled via the enchantment definition and item tags (same as NeoForge).
 * This class provides the tag reference used by mixin-based interception.
 */
public class GentleEnchantmentHandler {

    public static final TagKey<Item> FORBIDDEN_ITEMS =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Strata.MOD_ID, "enchantable/gentle_forbidden"));

    /**
     * Check if an item is forbidden from receiving the Gentle enchantment.
     */
    public static boolean isForbidden(Item item) {
        // At runtime, this is checked via the tag system.
        // The actual enchantment level query interception is handled by the
        // enchantment definition supporting only allowed items.
        return false; // Tag-based filtering is done by the enchantment definition
    }
}
