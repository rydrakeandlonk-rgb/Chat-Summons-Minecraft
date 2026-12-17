package com.rydrake.spectrum.chatsummons;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Random;

/** First playable milestone: a local keybind test using the player's server permissions. */
public final class ChatSummonsClient implements ClientModInitializer {
    public static final String MOD_ID = "spectrum_chat_summons";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final List<String> ALLOWED_MOBS = List.of(
            "minecraft:allay", "minecraft:armadillo", "minecraft:axolotl",
            "minecraft:bee", "minecraft:cat", "minecraft:chicken",
            "minecraft:cow", "minecraft:creeper", "minecraft:fox",
            "minecraft:frog", "minecraft:goat", "minecraft:llama",
            "minecraft:mooshroom", "minecraft:ocelot", "minecraft:panda",
            "minecraft:pig", "minecraft:rabbit", "minecraft:sheep",
            "minecraft:slime", "minecraft:snow_golem", "minecraft:spider",
            "minecraft:squid", "minecraft:turtle", "minecraft:wolf"
    );

    private static final Random RANDOM = new Random();
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath(MOD_ID, "main")
    );
    private static KeyMapping testSummonKey;

    @Override
    public void onInitializeClient() {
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

        LOGGER.info("Spectrum Chat Summons loaded. Press K in-game to test a random mob summon.");
    }

    private static void summonTestMob(Minecraft client) {
        if (client.player == null || client.level == null) return;

        String mob = ALLOWED_MOBS.get(RANDOM.nextInt(ALLOWED_MOBS.size()));
        // Constructed locally from a fixed allowlist; external text is never executed.
        client.player.connection.sendCommand("summon " + mob + " ~ ~1 ~");
        client.player.sendSystemMessage(Component.literal(
                "[Spectrum Summons] Test summon requested: " + mob
        ));
        LOGGER.info("Sent local test summon command for {}", mob);
    }
}
