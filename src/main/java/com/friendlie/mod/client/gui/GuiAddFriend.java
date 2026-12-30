package com.friendlie.mod.client.gui;

import com.friendlie.mod.network.FriendlieClientProvider;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class GuiAddFriend extends GuiScreen {
    private final GuiScreen parent;
    private GuiTextField usernameField;
    private String status = "Enter a Java Edition username.";
    private boolean loading;
    private UUID resolvedId;
    private String resolvedName;

    public GuiAddFriend(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        if (usernameField == null) {
            usernameField = new GuiTextField(0, fontRenderer, width / 2 - 100, height / 2 - 28, 200, 20);
            usernameField.setMaxStringLength(16);
        }
        buttonList.clear();
        buttonList.add(new GuiButton(0, width / 2 - 100, height / 2 + 4, 98, 20, "Search"));
        buttonList.add(new GuiButton(1, width / 2 + 2, height / 2 + 4, 98, 20, "Send Request"));
        buttonList.add(new GuiButton(2, width / 2 - 100, height / 2 + 32, 200, 20, "Back"));
        buttonList.get(0).enabled = !loading;
        buttonList.get(1).enabled = resolvedId != null && !loading;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 0) {
            lookup();
        } else if (button.id == 1 && resolvedId != null) {
            try {
                FriendlieClientProvider.get().sendFriendRequest(resolvedId, resolvedName);
                status = "Friend request sent to " + resolvedName + ".";
                resolvedId = null;
            } catch (RuntimeException ex) {
                status = "Could not send request: " + ex.getMessage();
            }
            initGui();
        } else if (button.id == 2) {
            mc.displayGuiScreen(parent);
        }
    }

    private void lookup() {
        final String name = usernameField.getText().trim();
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            status = "Use a valid Java username (1-16 letters, digits, or underscores).";
            return;
        }
        loading = true;
        resolvedId = null;
        status = "Looking up " + name + "…";
        initGui();
        Thread lookupThread = new Thread(new Runnable() {
            @Override
            public void run() {
                final UUID id;
                final String result;
                try {
                    String encoded = URLEncoder.encode(name, "UTF-8");
                    final HttpURLConnection connection = (HttpURLConnection) new URL(
                            "https://api.mojang.com/users/profiles/minecraft/" + encoded)
                            .openConnection();
                    try {
                        connection.setConnectTimeout(5000);
                        connection.setReadTimeout(5000);
                        connection.setRequestProperty("Accept", "application/json");
                        int responseCode = connection.getResponseCode();
                        if (responseCode == 404) {
                            id = null;
                            result = "No Java Edition profile found for " + name + ".";
                        } else if (responseCode != 200) {
                            throw new IOException("Mojang profile service returned HTTP " + responseCode + ".");
                        } else {
                            InputStream input = connection.getInputStream();
                            try {
                                BufferedReader reader = new BufferedReader(
                                        new InputStreamReader(input, StandardCharsets.UTF_8));
                                JsonObject profile = new JsonParser().parse(reader).getAsJsonObject();
                                id = UUID.fromString(profile.get("id").getAsString().replaceFirst(
                                        "(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
                                result = "Found " + profile.get("name").getAsString() + ".";
                                resolvedName = profile.get("name").getAsString();
                            } finally {
                                input.close();
                            }
                        }
                    } finally {
                        connection.disconnect();
                    }
                    mc.addScheduledTask(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            resolvedId = id;
                            status = result;
                            initGui();
                        }
                    });
                } catch (final Exception ex) {
                    mc.addScheduledTask(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            resolvedId = null;
                            status = "Profile lookup failed: " + ex.getMessage();
                            initGui();
                        }
                    });
                }
            }
        }, "Friendlie-Mojang-Profile-Lookup");
        lookupThread.setDaemon(true);
        lookupThread.start();
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws java.io.IOException {
        if (usernameField.textboxKeyTyped(typedChar, keyCode)) {
            resolvedId = null;
            buttonList.get(1).enabled = false;
        } else {
            super.keyTyped(typedChar, keyCode);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws java.io.IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        usernameField.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRenderer, "Add Friend", width / 2, height / 2 - 58, 0xFFFFFF);
        usernameField.drawTextBox();
        drawCenteredString(fontRenderer, status, width / 2, height / 2 + 60, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override public boolean doesGuiPauseGame() { return false; }
}
