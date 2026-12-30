package com.friendlie.mod.client.gui;

import com.friendlie.mod.network.FriendlieClient;
import com.friendlie.mod.network.FriendlieClientProvider;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

public class GuiFriendlieHub extends GuiScreen {
    private final GuiScreen parent;
    private String error = "";

    public GuiFriendlieHub(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        int center = width / 2;
        buttonList.add(new GuiButton(0, center - 100, height / 4 + 20, 200, 20, "Add Friend"));
        buttonList.add(new GuiButton(1, center - 100, height / 4 + 46, 200, 20, "Requests"));
        buttonList.add(new GuiButton(2, center - 100, height / 4 + 72, 200, 20, "Host World"));
        buttonList.add(new GuiButton(3, center - 100, height / 4 + 98, 200, 20, "Party"));
        buttonList.add(new GuiButton(4, center - 100, height / 4 + 132, 200, 20, "Back"));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 0) {
            mc.displayGuiScreen(new GuiAddFriend(this));
        } else if (button.id == 1) {
            mc.displayGuiScreen(new GuiRequests(this));
        } else if (button.id == 2) {
            mc.displayGuiScreen(new GuiHostWorld(this));
        } else if (button.id == 3) {
            mc.displayGuiScreen(new GuiParty(this));
        } else if (button.id == 4) {
            mc.displayGuiScreen(parent);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawBlockyMark(width / 2 - 48, height / 4 - 10);
        drawCenteredString(fontRenderer, "Friendlie", width / 2, height / 4 - 8, 0xFFFFFF);
        try {
            FriendlieClient client = FriendlieClientProvider.get();
            drawCenteredString(fontRenderer, client.getFriends().size() + " friends",
                    width / 2, height / 4 + 4, 0xA0A0A0);
        } catch (UnsupportedOperationException ex) {
            error = ex.getMessage();
        } catch (RuntimeException ex) {
            error = ex.getMessage();
        }
        if (!error.isEmpty()) {
            drawCenteredString(fontRenderer, error, width / 2, height - 24, 0xFF5555);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawBlockyMark(int x, int y) {
        String[] rows = {
                "00110",
                "01100",
                "11000",
                "11111",
                "00110",
                "01100",
                "01000",
                "11000"
        };
        for (int row = 0; row < rows.length; row++) {
            for (int column = 0; column < rows[row].length(); column++) {
                if (rows[row].charAt(column) == '1') {
                    int color = row < 4 ? 0xFFFF7900 : 0xFF0874F9;
                    drawRect(x + column * 3, y + row * 3, x + column * 3 + 3,
                            y + row * 3 + 3, color);
                }
            }
        }
    }

    @Override public boolean doesGuiPauseGame() { return false; }
}
