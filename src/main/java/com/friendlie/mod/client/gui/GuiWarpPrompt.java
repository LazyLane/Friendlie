package com.friendlie.mod.client.gui;

import com.friendlie.mod.network.FriendlieClient;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.GuiConnecting;

public class GuiWarpPrompt extends GuiScreen {
    private final GuiScreen parent;
    private final FriendlieClient.WarpTarget target;
    private final long expiresAt;
    private String error = "";
    private boolean autoConnectAttempted;

    public GuiWarpPrompt(GuiScreen parent, FriendlieClient.WarpTarget target) {
        this.parent = parent;
        this.target = target;
        this.expiresAt = System.currentTimeMillis() + 10000L;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        buttonList.add(new GuiButton(0, width / 2 - 100, height / 2 + 8, 98, 20, "Join now"));
        buttonList.add(new GuiButton(1, width / 2 + 2, height / 2 + 8, 98, 20, "Cancel"));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 1) {
            mc.displayGuiScreen(parent);
            return;
        }
        connect();
    }

    private void connect() {
        try {
            String host;
            String portText;
            if (target.endpoint.startsWith("[")) {
                int bracket = target.endpoint.indexOf("]:");
                if (bracket < 0) throw new IllegalArgumentException("Invalid destination endpoint.");
                host = target.endpoint.substring(1, bracket);
                portText = target.endpoint.substring(bracket + 2);
            } else {
                int separator = target.endpoint.lastIndexOf(':');
                if (separator <= 0) throw new IllegalArgumentException("Invalid destination endpoint.");
                host = target.endpoint.substring(0, separator);
                portText = target.endpoint.substring(separator + 1);
            }
            int port = Integer.parseInt(portText);
            if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid destination port.");
            mc.displayGuiScreen(new GuiConnecting(this, mc, host, port));
        } catch (RuntimeException ex) {
            error = "Could not connect: " + ex.getMessage();
        }
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (!autoConnectAttempted && System.currentTimeMillis() >= expiresAt) {
            autoConnectAttempted = true;
            connect();
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        long seconds = Math.max(0L, (expiresAt - System.currentTimeMillis() + 999L) / 1000L);
        drawCenteredString(fontRenderer, "Friendlie destination: " + target.endpoint,
                width / 2, height / 2 - 18, 0xFFFFFF);
        if (!autoConnectAttempted) {
            drawCenteredString(fontRenderer, "Connecting in " + seconds + "s",
                    width / 2, height / 2 - 6, 0xAAAAAA);
        }
        if (!error.isEmpty()) drawCenteredString(fontRenderer, error, width / 2, height / 2 + 38, 0xFF5555);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override public boolean doesGuiPauseGame() { return false; }
}
