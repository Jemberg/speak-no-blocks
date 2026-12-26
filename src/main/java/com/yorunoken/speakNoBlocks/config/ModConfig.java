package com.yorunoken.speakNoBlocks.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.yorunoken.speakNoBlocks.SpeakNoBlocks;
import net.fabricmc.loader.api.FabricLoader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class ModConfig {
    private static final double DEFAULT_COOLDOWN_SECONDS = 1.0;

    // minimum time between two triggers from the same player, enforced by the server
    public double cooldownSeconds = DEFAULT_COOLDOWN_SECONDS;

    public List<VoiceEntry> voiceCommands = new ArrayList<>();

    private transient Map<String, List<String>> commandCache = null;

    private static ModConfig INSTANCE;
    private static final File CONFIG_FILE = FabricLoader.getInstance().getConfigDir().resolve("speak-no-blocks.jsonc").toFile();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().setLenient().create();

    public static class VoiceEntry {
        public List<String> triggers;
        public List<String> blocks;
    }

    public static ModConfig get() {
        if (INSTANCE == null) {
            load();
        }
        return INSTANCE;
    }

    public static void load() {
        if (CONFIG_FILE.exists()) {
            try (Reader reader = new FileReader(CONFIG_FILE, StandardCharsets.UTF_8)) {
                INSTANCE = parse(reader);
            } catch (IOException | JsonParseException e) {
                // keep the user's file as it is, so they can fix it
                SpeakNoBlocks.LOGGER.error("Could not read {}, using the default settings until it is fixed: {}", CONFIG_FILE, e.getMessage());
                INSTANCE = new ModConfig();
                INSTANCE.loadDefaultsFromJar();
            }
        } else {
            INSTANCE = new ModConfig();
            INSTANCE.loadDefaultsFromJar();
            save();
        }

        INSTANCE.buildCache();
    }

    public static void save() {
        try (Writer writer = new FileWriter(CONFIG_FILE, StandardCharsets.UTF_8)) {
            GSON.toJson(INSTANCE, writer);
        } catch (IOException e) {
            SpeakNoBlocks.LOGGER.error("Could not save {}", CONFIG_FILE, e);
        }
    }

    static ModConfig parse(Reader reader) {
        ModConfig config = new ModConfig();

        JsonObject root = GSON.fromJson(reader, JsonObject.class);
        if (root == null) return config; // empty file

        if (root.has("radius")) {
            SpeakNoBlocks.LOGGER.warn("The \"radius\" setting is no longer used and can be removed: blocks break in the 3x3 chunks around each player");
        }

        if (root.has("cooldownSeconds")) {
            config.cooldownSeconds = parseCooldown(root.get("cooldownSeconds"));
        }

        JsonElement commands = root.get("voiceCommands");
        if (commands instanceof JsonArray array) {
            config.voiceCommands = parseEntries(array);
        } else if (commands != null && !commands.isJsonNull()) {
            SpeakNoBlocks.LOGGER.warn("Ignoring \"voiceCommands\" in the config: it must be a list");
        }

        return config;
    }

    private static double parseCooldown(JsonElement element) {
        try {
            double seconds = element.getAsDouble();
            if (Double.isFinite(seconds) && seconds >= 0) return seconds;
        } catch (RuntimeException e) {
            // not a number, handled below
        }
        SpeakNoBlocks.LOGGER.warn("Invalid \"cooldownSeconds\" in the config ({}), using {}", element, DEFAULT_COOLDOWN_SECONDS);
        return DEFAULT_COOLDOWN_SECONDS;
    }

    // Reads entries one by one, so that a broken one doesn't take the others down with it
    private static List<VoiceEntry> parseEntries(JsonArray array) {
        List<VoiceEntry> entries = new ArrayList<>();

        for (int i = 0; i < array.size(); i++) {
            VoiceEntry entry = null;
            try {
                entry = GSON.fromJson(array.get(i), VoiceEntry.class);
            } catch (JsonParseException e) {
                // wrong types, handled below
            }

            if (entry != null) {
                entry.triggers = withoutBlanks(entry.triggers);
                entry.blocks = withoutBlanks(entry.blocks);
            }

            if (entry == null || entry.triggers.isEmpty() || entry.blocks.isEmpty()) {
                SpeakNoBlocks.LOGGER.warn("Skipping voice command #{} in the config: it needs a list of \"triggers\" and a list of \"blocks\": {}", i + 1, array.get(i));
                continue;
            }
            entries.add(entry);
        }

        return entries;
    }

    private static List<String> withoutBlanks(List<String> values) {
        if (values == null) return List.of();
        return values.stream().filter(value -> value != null && !value.isBlank()).toList();
    }

    private void loadDefaultsFromJar() {
        String path = "/assets/speak-no-blocks/default_definitions.jsonc";

        try (InputStream in = ModConfig.class.getResourceAsStream(path)) {
            if (in != null) {
                Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
                this.voiceCommands = parseEntries(GSON.fromJson(reader, JsonArray.class));
                SpeakNoBlocks.LOGGER.info("Loaded default definitions from JAR");
            } else {
                SpeakNoBlocks.LOGGER.error("Could not find default_definitions.jsonc in JAR at {}", path);
            }
        } catch (IOException | JsonParseException e) {
            SpeakNoBlocks.LOGGER.error("Could not load the default definitions", e);
        }
    }

    public Map<String, List<String>> getCommandMap() {
        if (commandCache == null) buildCache();
        return commandCache;
    }

    private void buildCache() {
        commandCache = new HashMap<>();
        for (VoiceEntry entry : voiceCommands) {
            for (String trigger : entry.triggers) {
                commandCache.put(trigger.toLowerCase(), entry.blocks);
            }
        }
    }
}
