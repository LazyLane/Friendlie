package com.friendlie.mod.client.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.world.storage.AnvilConverterException;
import net.minecraft.world.storage.WorldSummary;
import org.lwjgl.input.Mouse;

import java.util.Collections;
import java.util.List;

public class GuiHostWorld extends GuiScreen {
    private final GuiScreen parent;
    private List<WorldSummary> worlds = Collections.emptyList();
    private int selected = -1;
    private int scrollOffset;
    private String message = "";

    public GuiHostWorld(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        try {
            worlds = mc.getSaveLoader().getSaveList();
        } catch (AnvilConverterException ex) {
            worlds = Collections.emptyList();
            message = "Could not read singleplayer worlds: " + ex.getMessage();
        }
        buttonList.add(new GuiButton(0, width / 2 - 100, height - 48, 200, 20, "Choose Friends"));
        buttonList.add(new GuiButton(1, width / 2 - 100, height - 22, 200, 20, "Back"));
        buttonList.get(0).enabled = selected >= 0 && selected < worlds.size();
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 0 && selected >= 0 && selected < worlds.size()) {
            mc.displayGuiScreen(new GuiFriendPicker(this, worlds.get(selected)));
        } else if (button.id == 1) {
            mc.displayGuiScreen(parent);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws java.io.IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        int row = (mouseY - 40) / 20;
        int visibleRows = Math.max(1, (height - 110) / 20);
        int index = scrollOffset + row;
        if (mouseY >= 40 && row >= 0 && row < visibleRows
                && mouseY < height - 54 && index < worlds.size()) {
            selected = index;
            initGui();
        }
    }

    @Override
    protected void handleMouseInput() throws java.io.IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int visibleRows = Math.max(1, (height - 110) / 20);
            scrollOffset = Math.max(0, Math.min(worlds.size() - visibleRows,
                    scrollOffset + (wheel > 0 ? -1 : 1)));
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRenderer, "Choose a singleplayer world", width / 2, 18, 0xFFFFFF);
        int visibleRows = Math.max(1, (height - 110) / 20);
        for (int i = scrollOffset; i < Math.min(worlds.size(), scrollOffset + visibleRows); i++) {
            WorldSummary world = worlds.get(i);
            String label = (i == selected ? "> " : "") + world.getDisplayName()
                    + " (" + world.getFileName() + ")";
            drawString(fontRenderer, label, width / 2 - 140, 42 + (i - scrollOffset) * 20, 0xFFFFFF);
        }
        if (!message.isEmpty()) drawCenteredString(fontRenderer, message, width / 2, height - 72, 0xFF5555);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override public boolean doesGuiPauseGame() { return false; }
}
