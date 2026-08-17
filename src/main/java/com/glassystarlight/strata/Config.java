package com.glassystarlight.strata;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * 模组配置。
 * <p>
 * 移除了原来的样例配置，提供了岩爆触发概率以及塌陷概率的配置选项。
 */
public class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.DoubleValue ROCK_BURST_PROBABILITY = BUILDER
            .comment("岩层应力突破承载力后，触发岩爆的概率 (0.0 ~ 1.0)。默认 0.45 即 45%")
            .defineInRange("rockBurstProbability", 0.45D, 0.0D, 1.0D);

    public static final ModConfigSpec.DoubleValue NARROW_COLLAPSE_PROBABILITY = BUILDER
            .comment("在无顶部覆盖的开放空间中，玩家脚下发生塌陷方块下落的概率 (0.0 ~ 1.0)。默认 0.25 即 25%")
            .defineInRange("narrowCollapseProbability", 0.25D, 0.0D, 1.0D);

    static final ModConfigSpec SPEC = BUILDER.build();
}
