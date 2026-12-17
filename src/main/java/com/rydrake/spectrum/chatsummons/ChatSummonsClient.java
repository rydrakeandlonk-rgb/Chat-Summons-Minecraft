package com.rydrake.spectrum.chatsummons;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Local keybind test using the player's server permissions and an editable mob pool. */
public final class ChatSummonsClient implements ClientModInitializer {
    public static final String MOD_ID = "spectrum_chat_summons";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final Pattern ENTITY_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Pattern NBT_KEY = Pattern.compile("[A-Za-z0-9._+-]+");
    private static final Pattern NBT_NUMBER = Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");
    private static final Path CONFIG_FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("spectrum-chat-summons")
            .resolve("mob-pool.json");

    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath(MOD_ID, "main")
    );
    private static KeyMapping testSummonKey;
    private static BaseModConnection connection;
    private static List<MobEntry> enabledMobs = List.of();

    @Override
    public void onInitializeClient() {
        enabledMobs = loadMobPool();
        connection = new BaseModConnection(Minecraft.getInstance(), status -> LOGGER.info("Spectrum connection: {}", status));
        testSummonKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.spectrum_chat_summons.test_summon",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_K,
                CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (testSummonKey.consumeClick()) {
                summonTestMob(client);
            }
        });

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof PauseScreen) {
                Screens.getWidgets(screen).add(Button.builder(
                        Component.literal(connection.isConnected() ? "Spectrum: Connected" : "Spectrum: Connect to Twitch"),
                        button -> client.gui.setScreen(new SpectrumConnectionScreen(screen))
                ).bounds(scaledWidth / 2 - 100, scaledHeight - 28, 200, 20).build());
            }
        });

        LOGGER.info("Spectrum Chat Summons loaded with {} enabled mob entries. Press K to test.",
                enabledMobs.size());
    }

    private static List<MobEntry> loadMobPool() {
        try {
            if (Files.notExists(CONFIG_FILE)) {
                Files.createDirectories(CONFIG_FILE.getParent());
                try (InputStream defaults = ChatSummonsClient.class.getResourceAsStream("/mob-pool.json")) {
                    if (defaults == null) {
                        LOGGER.error("Bundled mob-pool.json is missing; no mobs will be available.");
                        return List.of();
                    }
                    Files.copy(defaults, CONFIG_FILE);
                }
                LOGGER.info("Created editable mob pool at {}", CONFIG_FILE);
            }

            try (Reader reader = Files.newBufferedReader(CONFIG_FILE, StandardCharsets.UTF_8)) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                JsonArray entries = root.getAsJsonArray("mobs");
                if (entries == null) {
                    throw new IllegalStateException("The mob-pool.json file must contain a 'mobs' array.");
                }

                List<MobEntry> result = new ArrayList<>();
                for (JsonElement element : entries) {
                    if (!element.isJsonObject()) continue;
                    JsonObject entry = element.getAsJsonObject();
                    if (!entry.has("enabled") || !entry.get("enabled").getAsBoolean()) continue;

                    String entity = entry.get("entity").getAsString();
                    if (!ENTITY_ID.matcher(entity).matches()) {
                        LOGGER.warn("Skipping mob pool entry with invalid entity id: {}", entity);
                        continue;
                    }

                    String nbt = "";
                    if (entry.has("nbt") && entry.get("nbt").isJsonObject()
                            && !entry.getAsJsonObject("nbt").entrySet().isEmpty()) {
                        nbt = " " + toSnbt(entry.getAsJsonObject("nbt"));
                    }
                    String name = entry.has("name") ? entry.get("name").getAsString() : entity;
                    result.add(new MobEntry(name, entity, nbt));
                }
                return List.copyOf(result);
            }
        } catch (Exception exception) {
            LOGGER.error("Could not load mob pool from {}. No mobs will be available.", CONFIG_FILE, exception);
            return List.of();
        }
    }

    /** Converts the JSON NBT-like object into SNBT, quoting strings and validating compound keys. */
    private static String toSnbt(JsonElement element) {
        if (element.isJsonObject()) {
            List<String> values = new ArrayList<>();
            for (var entry : element.getAsJsonObject().entrySet()) {
                if (!NBT_KEY.matcher(entry.getKey()).matches()) {
                    throw new IllegalArgumentException("Invalid NBT key: " + entry.getKey());
                }
                values.add(entry.getKey() + ":" + toSnbt(entry.getValue()));
            }
            return "{" + String.join(",", values) + "}";
        }
        if (element.isJsonArray()) {
            List<String> values = new ArrayList<>();
            for (JsonElement value : element.getAsJsonArray()) values.add(toSnbt(value));
            return "[" + String.join(",", values) + "]";
        }
        if (element.isJsonNull()) {
            throw new IllegalArgumentException("NBT values cannot be null.");
        }
        if (element.getAsJsonPrimitive().isBoolean()) {
            return element.getAsBoolean() ? "1b" : "0b";
        }
        if (element.getAsJsonPrimitive().isNumber()) {
            String number = element.getAsString();
            if (!NBT_NUMBER.matcher(number).matches()) {
                throw new IllegalArgumentException("Invalid numeric NBT value: " + number);
            }
            return number;
        }
        String value = element.getAsString();
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    static BaseModConnection connection() {
        return connection;
    }

    private static void summonTestMob(Minecraft client) {
        String result = executeSummon(client, true);
        if (result == null && client.player != null) {
            client.player.sendSystemMessage(Component.literal("[Spectrum Summons] No mobs are enabled or the player is not in a world."));
        }
    }

    /** Sends a centrally selected mob. Only a validated entity identifier and structured NBT are accepted. */
    static String executeSummon(Minecraft client, String entity, JsonObject nbt) {
        if (client.player == null || client.level == null || entity == null ||
                !ENTITY_ID.matcher(entity).matches()) return null;
        String snbt = nbt == null || nbt.entrySet().isEmpty() ? "" : " " + toSnbt(nbt);
        client.player.connection.sendCommand("summon " + entity + " ~ ~1 ~" + snbt);
        return "Summon command sent: " + entity;
    }

    /** Local K-key test remains available and uses the bundled editable test pool. */
    static String executeSummon(Minecraft client, boolean announce) {
        if (client.player == null || client.level == null || enabledMobs.isEmpty()) return null;
        MobEntry mob = enabledMobs.get((int) (Math.random() * enabledMobs.size()));
        client.player.connection.sendCommand("summon " + mob.entity() + " ~ ~1 ~" + mob.nbt());
        String result = "Summon command sent: " + mob.name();
        if (announce) {
            client.player.sendSystemMessage(Component.literal("[Spectrum Summons] " + result));
            LOGGER.info("Sent local test summon command for {} ({})", mob.name(), mob.entity());
        }
        return result;
    }

    private record MobEntry(String name, String entity, String nbt) {}
}
