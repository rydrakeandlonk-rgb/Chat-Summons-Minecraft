package com.rydrake.spectrum.chatsummons;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client entrypoint for the Spectrum Chat Summons Fabric mod. */
public final class ChatSummonsClient implements ClientModInitializer {
    public static final String MOD_ID = "spectrum_chat_summons";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitializeClient() {
        LOGGER.info("Spectrum Chat Summons initialised. Spectrum transport is not connected yet.");
    }
}
