package com.rydrake.spectrum.chatsummons;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Minecraft-native connection and status screen. */
final class SpectrumConnectionScreen extends Screen {
    private final Screen parent;
    private Button connectButton;
    private Button disconnectButton;

    SpectrumConnectionScreen(Screen parent) {
        super(Component.literal("Spectrum Chat Summons"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int center = width / 2;
        connectButton = addRenderableWidget(Button.builder(
                Component.literal("Connect to Twitch"),
                button -> ChatSummonsClient.connection().startPairing()
        ).bounds(center - 100, height / 2 + 20, 200, 20).build());
        disconnectButton = addRenderableWidget(Button.builder(
                Component.literal("Disconnect"),
                button -> ChatSummonsClient.connection().disconnect()
        ).bounds(center - 100, height / 2 + 48, 200, 20).build());
        disconnectButton.visible = ChatSummonsClient.connection().hasCredential();
        disconnectButton.active = disconnectButton.visible;
        connectButton.active = !ChatSummonsClient.connection().hasCredential();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        // The pause screen may already have applied the frame's blur. Avoid a second
        // blur pass here (Minecraft 26.3 throws if blur is requested twice per frame).
        graphics.fill(0, 0, width, height, 0xC0101010);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        String heading = title.getString();
        String status = ChatSummonsClient.connection().status();
        graphics.text(font, heading, width / 2 - font.width(heading) / 2, height / 2 - 48, 0xFFFFFF);
        graphics.text(font, status, width / 2 - font.width(status) / 2, height / 2 - 18, 0xD8D8D8);
        if (!ChatSummonsClient.connection().hasCredential()
                && !ChatSummonsClient.connection().isConnected()) {
            String instruction = "Finish signing in to Twitch in your browser.";
            graphics.text(font, instruction, width / 2 - font.width(instruction) / 2, height / 2 + 2, 0xFFBDBDBD);
            String returnHint = "This screen will connect automatically.";
            graphics.text(font, returnHint, width / 2 - font.width(returnHint) / 2, height / 2 + 16, 0xFFBDBDBD);
        }
    }

    @Override
    public void tick() {
        if (connectButton != null) connectButton.active = !ChatSummonsClient.connection().hasCredential();
        if (disconnectButton != null) {
            disconnectButton.visible = ChatSummonsClient.connection().hasCredential();
            disconnectButton.active = disconnectButton.visible;
        }
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(parent);
    }
}
