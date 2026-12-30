package com.friendlie.mod.client.gui;

import com.friendlie.mod.network.FriendlieClient;
import com.friendlie.mod.network.FriendlieClientProvider;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.List;

public class GuiRequests extends GuiScreen {
    private final GuiScreen parent;
    private String message = "";
    private int selectedIncoming = -1;
    private int selectedOutgoing = -1;
    private int selectedInvite = -1;
    private int leftScroll;
    private int rightScroll;
    private List<FriendlieClient.FriendRequest> incoming;
    private List<FriendlieClient.FriendRequest> outgoing;
    private List<FriendlieClient.PartyInvite> invites;

    public GuiRequests(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        refresh();
        buttonList.clear();
        int left = width / 4;
        int right = width * 3 / 4;
        buttonList.add(new GuiButton(0, left - 104, height - 72, 98, 20, "Accept"));
        buttonList.add(new GuiButton(1, left + 2, height - 72, 98, 20, "Decline"));
        buttonList.add(new GuiButton(2, right - 104, height - 72, 98, 20, "Accept Invite"));
        buttonList.add(new GuiButton(3, right + 2, height - 72, 98, 20, "Decline"));
        buttonList.add(new GuiButton(4, right - 104, height - 46, 204, 20, "Cancel Outgoing"));
        buttonList.add(new GuiButton(5, width / 2 - 100, height - 22, 200, 20, "Back"));
        buttonList.get(0).enabled = selectedIncoming >= 0 && selectedIncoming < incoming.size();
        buttonList.get(1).enabled = buttonList.get(0).enabled;
        buttonList.get(2).enabled = selectedInvite >= 0 && selectedInvite < invites.size();
        buttonList.get(3).enabled = buttonList.get(2).enabled;
        buttonList.get(4).enabled = selectedOutgoing >= 0 && selectedOutgoing < outgoing.size();
    }

    private void refresh() {
        try {
            FriendlieClient client = FriendlieClientProvider.get();
            incoming = client.getIncomingFriendRequests();
            outgoing = client.getOutgoingFriendRequests();
            invites = client.getIncomingPartyInvites();
        } catch (RuntimeException ex) {
            incoming = java.util.Collections.emptyList();
            outgoing = java.util.Collections.emptyList();
            invites = java.util.Collections.emptyList();
            message = ex.getMessage();
        }
    }

    private void updateButtonStates() {
        if (buttonList.size() < 5) return;
        boolean hasIncoming = selectedIncoming >= 0 && selectedIncoming < incoming.size();
        boolean hasInvite = selectedInvite >= 0 && selectedInvite < invites.size();
        boolean hasOutgoing = selectedOutgoing >= 0 && selectedOutgoing < outgoing.size();
        buttonList.get(0).enabled = hasIncoming;
        buttonList.get(1).enabled = hasIncoming;
        buttonList.get(2).enabled = hasInvite;
        buttonList.get(3).enabled = hasInvite;
        buttonList.get(4).enabled = hasOutgoing;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 5) {
            mc.displayGuiScreen(parent);
            return;
        }
        try {
            FriendlieClient client = FriendlieClientProvider.get();
            if (button.id == 0 || button.id == 1) {
                FriendlieClient.FriendRequest request = incoming.get(selectedIncoming);
                client.respondFriendRequest(request.id, button.id == 0);
            } else if (button.id == 2 || button.id == 3) {
                FriendlieClient.PartyInvite invite = invites.get(selectedInvite);
                client.respondPartyInvite(invite.id, button.id == 2);
            } else if (button.id == 4) {
                client.cancelFriendRequest(outgoing.get(selectedOutgoing).id);
            }
            message = "Updated.";
        } catch (RuntimeException ex) {
            message = ex.getMessage();
        }
        initGui();
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        int start = 42;
        int row = 14;
        int visibleRows = Math.max(1, (height - 134) / row);
        if (mouseY < start || (mouseY - start) / row >= visibleRows) return;
        if (mouseX < width / 2) {
            int index = leftScroll + (mouseY - start) / row;
            if (mouseY >= start && index < incoming.size()) selectedIncoming = index;
        } else {
            int localY = mouseY - start;
            if (localY >= 0) {
                int index = rightScroll + localY / row;
                if (index < invites.size()) {
                    selectedInvite = index;
                } else {
                    index -= invites.size();
                    if (index >= 0 && index < outgoing.size()) selectedOutgoing = index;
                }
            }
        }
        initGui();
    }

    @Override
    protected void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int visibleRows = Math.max(1, (height - 134) / 14);
            int direction = wheel > 0 ? -1 : 1;
            leftScroll = Math.max(0, Math.min(incoming.size() - visibleRows, leftScroll + direction));
            rightScroll = Math.max(0, Math.min(invites.size() + outgoing.size() - visibleRows,
                    rightScroll + direction));
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRenderer, "Incoming", width / 4, 20, 0xFFFFFF);
        drawCenteredString(fontRenderer, "Invites & outgoing", width * 3 / 4, 20, 0xFFFFFF);
        int visibleRows = Math.max(1, (height - 134) / 14);
        for (int i = leftScroll; i < Math.min(incoming.size(), leftScroll + visibleRows); i++) {
            drawString(fontRenderer, (i == selectedIncoming ? "> " : "") + incoming.get(i).username,
                    width / 4 - 96, 42 + (i - leftScroll) * 14, 0xFFFFFF);
        }
        long now = System.currentTimeMillis();
        int totalRightRows = invites.size() + outgoing.size();
        int visibleEnd = Math.min(totalRightRows, rightScroll + visibleRows);
        for (int i = rightScroll; i < Math.min(invites.size(), visibleEnd); i++) {
            FriendlieClient.PartyInvite invite = invites.get(i);
            long remaining = Math.max(0L, (invite.expiresAt - now + 999L) / 1000L);
            drawString(fontRenderer, (i == selectedInvite ? "> " : "") + invite.sender
                            + " party invite (" + remaining + "s)",
                    width / 2 + 8, 42 + (i - rightScroll) * 14, 0xFFFF55);
        }
        int visibleOutgoingStart = Math.max(rightScroll, invites.size());
        for (int row = visibleOutgoingStart; row < visibleEnd; row++) {
            int i = row - invites.size();
            drawString(fontRenderer, (i == selectedOutgoing ? "> " : "") + outgoing.get(i).username
                            + " - Pending",
                    width / 2 + 8, 42 + (row - rightScroll) * 14, 0xAAAAAA);
        }
        if (!message.isEmpty()) {
            drawCenteredString(fontRenderer, message, width / 2, height - 94, 0xFFAAAA);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        refresh();
        if (selectedIncoming >= incoming.size()) selectedIncoming = -1;
        if (selectedOutgoing >= outgoing.size()) selectedOutgoing = -1;
        if (selectedInvite >= invites.size()) selectedInvite = -1;
        int visibleRows = Math.max(1, (height - 134) / 14);
        leftScroll = Math.max(0, Math.min(leftScroll, incoming.size() - visibleRows));
        rightScroll = Math.max(0, Math.min(rightScroll, invites.size() + outgoing.size() - visibleRows));
        updateButtonStates();
    }
    @Override public boolean doesGuiPauseGame() { return false; }
}
