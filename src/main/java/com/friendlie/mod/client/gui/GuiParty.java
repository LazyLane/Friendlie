package com.friendlie.mod.client.gui;

import com.friendlie.mod.network.FriendlieClient;
import com.friendlie.mod.network.FriendlieClientProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Mouse;

import java.util.Collections;
import java.util.List;

public class GuiParty extends GuiScreen {
    private final GuiScreen parent;
    private List<FriendlieClient.Friend> friends = Collections.emptyList();
    private FriendlieClient.Party party;
    private int selectedMember = -1;
    private int selectedFriend = -1;
    private int memberScroll;
    private int friendScroll;
    private String message = "";

    public GuiParty(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        refresh();
        buttonList.clear();
        buttonList.add(new GuiButton(0, width / 2 - 100, height - 72, 200, 20,
                party == null ? "Create Party" : "Invite Selected Friend"));
        buttonList.add(new GuiButton(1, width / 2 - 100, height - 46, 98, 20, "Promote"));
        buttonList.add(new GuiButton(2, width / 2 + 2, height - 46, 98, 20, "Kick"));
        buttonList.add(new GuiButton(3, width / 2 - 100, height - 20, 98, 20, "Leave"));
        buttonList.add(new GuiButton(4, width / 2 + 2, height - 20, 98, 20, "Back"));
        buttonList.get(0).enabled = party == null || selectedFriend >= 0 && selectedFriend < friends.size();
        buttonList.get(1).enabled = isLeader() && selectedMember >= 0 && selectedMember < memberCount();
        buttonList.get(2).enabled = isLeader() && selectedMember >= 0 && selectedMember < memberCount()
                && !isSelectedLeader();
        buttonList.get(3).enabled = party != null;
    }

    private void refresh() {
        try {
            FriendlieClient service = FriendlieClientProvider.get();
            friends = service.getFriends();
            party = service.getParty();
        } catch (RuntimeException ex) {
            message = ex.getMessage();
        }
    }

    private void updateButtonStates() {
        if (buttonList.size() < 4) return;
        buttonList.get(0).enabled = party == null || selectedFriend >= 0 && selectedFriend < friends.size();
        buttonList.get(1).enabled = isLeader() && selectedMember >= 0 && selectedMember < memberCount();
        buttonList.get(2).enabled = isLeader() && selectedMember >= 0 && selectedMember < memberCount()
                && !isSelectedLeader();
        buttonList.get(3).enabled = party != null;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 4) {
            mc.displayGuiScreen(parent);
            return;
        }
        try {
            FriendlieClient service = FriendlieClientProvider.get();
            if (button.id == 0) {
                if (party == null) service.createParty();
                else service.inviteToParty(friends.get(selectedFriend).id);
                message = party == null ? "Party created." : "Invite sent.";
            } else if (button.id == 1) {
                service.promotePartyMember(party.members.get(selectedMember).id);
                message = "Party leader updated.";
            } else if (button.id == 2) {
                service.kickPartyMember(party.members.get(selectedMember).id);
                message = "Member removed.";
            } else if (button.id == 3) {
                service.leaveParty();
                message = "Left party.";
            }
        } catch (RuntimeException ex) {
            message = ex.getMessage();
        }
        initGui();
    }

    private int memberCount() {
        return party == null ? 0 : party.members.size();
    }

    private boolean isLeader() {
        return party != null && Minecraft.getMinecraft().getSession().getUsername().equals(party.leader);
    }

    private boolean isSelectedLeader() {
        return party != null && selectedMember >= 0 && selectedMember < party.members.size()
                && party.leader.equals(party.members.get(selectedMember).username);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws java.io.IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        int firstRow = 44;
        int row = (mouseY - firstRow) / 14;
        int visibleRows = Math.max(1, (height - 112) / 14);
        if (mouseY < firstRow || row < 0 || row >= visibleRows) return;
        if (mouseX < width / 2) {
            int index = memberScroll + row;
            if (party != null && index < party.members.size()) selectedMember = index;
        } else {
            int index = friendScroll + row;
            if (index < friends.size()) selectedFriend = index;
        }
        initGui();
    }

    @Override
    protected void handleMouseInput() throws java.io.IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int visibleRows = Math.max(1, (height - 112) / 14);
            int direction = wheel > 0 ? -1 : 1;
            memberScroll = Math.max(0, Math.min(memberCount() - visibleRows,
                    memberScroll + direction));
            friendScroll = Math.max(0, Math.min(friends.size() - visibleRows,
                    friendScroll + direction));
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRenderer, "Party", width / 2, 18, 0xFFFFFF);
        drawCenteredString(fontRenderer, party == null ? "No active party"
                : "Leader: " + party.leader, width / 4, 30, 0xFFFF55);
        drawCenteredString(fontRenderer, "Friends", width * 3 / 4, 30, 0xFFFFFF);
        if (party != null) {
            int visibleRows = Math.max(1, (height - 112) / 14);
            for (int i = memberScroll; i < Math.min(party.members.size(), memberScroll + visibleRows); i++) {
                FriendlieClient.PartyMember member = party.members.get(i);
                String label = (i == selectedMember ? "> " : "")
                        + member.username + (member.username.equals(party.leader) ? " [Leader]" : "")
                        + " - " + member.status;
                drawString(fontRenderer, label, width / 4 - 90,
                        44 + (i - memberScroll) * 14, 0xFFFFFF);
            }
        }
        int visibleRows = Math.max(1, (height - 112) / 14);
        for (int i = friendScroll; i < Math.min(friends.size(), friendScroll + visibleRows); i++) {
            FriendlieClient.Friend friend = friends.get(i);
            drawString(fontRenderer, (i == selectedFriend ? "> " : "") + friend.username
                    + " - " + friend.status, width / 2 + 8,
                    44 + (i - friendScroll) * 14, 0xAAAAAA);
        }
        if (!message.isEmpty()) drawCenteredString(fontRenderer, message, width / 2, height - 92, 0xFFAAAA);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        refresh();
        if (selectedMember >= memberCount()) selectedMember = -1;
        if (selectedFriend >= friends.size()) selectedFriend = -1;
        int visibleRows = Math.max(1, (height - 112) / 14);
        memberScroll = Math.max(0, Math.min(memberScroll, memberCount() - visibleRows));
        friendScroll = Math.max(0, Math.min(friendScroll, friends.size() - visibleRows));
        updateButtonStates();
    }
    @Override public boolean doesGuiPauseGame() { return false; }
}
