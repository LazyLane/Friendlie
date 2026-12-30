package com.friendlie.mod.client.gui;

import com.friendlie.mod.client.events.HostSessionController;
import com.friendlie.mod.network.FriendlieClient;
import com.friendlie.mod.network.FriendlieClientProvider;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.world.storage.WorldInfo;
import net.minecraft.world.storage.WorldSummary;
import net.minecraft.world.WorldSettings;
import org.lwjgl.input.Mouse;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class GuiFriendPicker extends GuiScreen {
    private final GuiScreen parent;
    private final WorldSummary world;
    private List<FriendlieClient.Friend> friends = Collections.emptyList();
    private final Set<UUID> selected = new HashSet<UUID>();
    private boolean allSelected;
    private int scrollOffset;
    private String message = "";

    public GuiFriendPicker(GuiScreen parent, WorldSummary world) {
        this.parent = parent;
        this.world = world;
    }

    @Override
    public void initGui() {
        try {
            friends = FriendlieClientProvider.get().getFriends();
        } catch (RuntimeException ex) {
            friends = Collections.emptyList();
            message = ex.getMessage();
        }
        buttonList.clear();
        buttonList.add(new GuiButton(0, width / 2 - 100, height - 48, 200, 20, "Start & Host World"));
        buttonList.add(new GuiButton(1, width / 2 - 100, height - 22, 200, 20, "Back"));
        buttonList.get(0).enabled = allSelected || !selected.isEmpty();
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 0) {
            try {
                Set<UUID> allowed = new HashSet<UUID>(selected);
                if (allSelected) {
                    for (FriendlieClient.Friend friend : friends) allowed.add(friend.id);
                }
                WorldInfo info = mc.getSaveLoader().getWorldInfo(world.getFileName());
                if (info == null) throw new IllegalStateException("The selected world could not be opened.");
                HostSessionController.prepare(allowed);
                mc.displayGuiScreen(null);
                mc.launchIntegratedServer(world.getFileName(), world.getDisplayName(), new WorldSettings(info));
            } catch (RuntimeException ex) {
                HostSessionController.cancelPending();
                message = "Could not start hosting: " + ex.getMessage();
            } catch (net.minecraft.world.storage.AnvilConverterException ex) {
                HostSessionController.cancelPending();
                message = "Could not load the selected world: " + ex.getMessage();
            }
        } else if (button.id == 1) {
            mc.displayGuiScreen(parent);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws java.io.IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (mouseY >= 40 && mouseY < height - 54) {
            int row = (mouseY - 40) / 18;
            int visibleRows = Math.max(1, (height - 118) / 18);
            if (row == 0) {
                allSelected = !allSelected;
                selected.clear();
            } else if (row > 0 && row <= visibleRows) {
                int index = scrollOffset + row - 1;
                if (index >= 0 && index < friends.size()) {
                    UUID id = friends.get(index).id;
                    if (!selected.add(id)) selected.remove(id);
                    allSelected = false;
                }
            }
            buttonList.get(0).enabled = allSelected || !selected.isEmpty();
        }
    }

    @Override
    protected void handleMouseInput() throws java.io.IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int visibleRows = Math.max(1, (height - 118) / 18);
            scrollOffset = Math.max(0, Math.min(friends.size() - visibleRows,
                    scrollOffset + (wheel > 0 ? -1 : 1)));
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRenderer, "Friends allowed in " + world.getDisplayName(),
                width / 2, 18, 0xFFFFFF);
        drawString(fontRenderer, (allSelected ? "[x] " : "[ ] ") + "All friends",
                width / 2 - 120, 42, 0xFFFF55);
        int visibleRows = Math.max(1, (height - 118) / 18);
        for (int i = scrollOffset; i < Math.min(friends.size(), scrollOffset + visibleRows); i++) {
            FriendlieClient.Friend friend = friends.get(i);
            drawString(fontRenderer, (selected.contains(friend.id) ? "[x] " : "[ ] ")
                + friend.username + " - " + friend.status,
                    width / 2 - 120, 60 + (i - scrollOffset) * 18, 0xFFFFFF);
        }
        if (!message.isEmpty()) drawCenteredString(fontRenderer, message, width / 2, height - 74, 0xFF5555);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override public boolean doesGuiPauseGame() { return false; }
}
