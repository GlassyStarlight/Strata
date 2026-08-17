package com.glassystarlight.strata;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Mod configuration using a simple JSON file.
 */
public class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("strata.json");

    public static double rockBurstProbability = 0.45;
    public static double narrowCollapseProbability = 0.25;

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                String json = Files.readString(CONFIG_PATH);
                ConfigData data = GSON.fromJson(json, ConfigData.class);
                if (data != null) {
                    if (data.rockBurstProbability >= 0.0 && data.rockBurstProbability <= 1.0)
                        rockBurstProbability = data.rockBurstProbability;
                    if (data.narrowCollapseProbability >= 0.0 && data.narrowCollapseProbability <= 1.0)
                        narrowCollapseProbability = data.narrowCollapseProbability;
                }
            } catch (IOException e) {
                Strata.LOGGER.error("Failed to load Strata config", e);
            }
        }
        save();
    }

    public static void save() {
        try {
            ConfigData data = new ConfigData();
            data.rockBurstProbability = rockBurstProbability;
            data.narrowCollapseProbability = narrowCollapseProbability;
            Files.writeString(CONFIG_PATH, GSON.toJson(data));
        } catch (IOException e) {
            Strata.LOGGER.error("Failed to save Strata config", e);
        }
    }

    private static class ConfigData {
        public double rockBurstProbability = 0.45;
        public double narrowCollapseProbability = 0.25;
    }
}
