package com.rydrake.spectrum.chatsummons;

import net.minecraft.client.gui.GuiGraphics;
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
        disconnectButton.visible = ChatSummonsClient.connection().isConnected();
        disconnectButton.active = disconnectButton.visible;
        connectButton.active = !ChatSummonsClient.connection().isConnected();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        renderBackground(graphics, mouseX, mouseY, delta);
        super.render(graphics, mouseX, mouseY, delta);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 48, 0xFFFFFF);
        graphics.drawCenteredString(font, Component.literal(ChatSummonsClient.connection().status()),
                width / 2, height / 2 - 18, 0xD8D8D8);
        String code = ChatSummonsClient.connection().pairingCode();
        if (!code.isBlank()) {
            graphics.drawCenteredString(font, Component.literal("Pairing code: " + code),
                    width / 2, height / 2, 0xFFB347);
            graphics.drawCenteredString(font, Component.literal("Approve this connection in Control Center."),
                    width / 2, height / 2 + 12, 0xBDBDBD);
        }
    }

    @Override
    public void tick() {
        if (connectButton != null) connectButton.active = !ChatSummonsClient.connection().isConnected();
        if (disconnectButton != null) {
            disconnectButton.visible = ChatSummonsClient.connection().isConnected();
            disconnectButton.active = disconnectButton.visible;
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
