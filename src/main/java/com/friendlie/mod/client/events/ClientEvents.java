package com.friendlie.mod.client.events;

import com.friendlie.mod.FriendlieMod;
import com.friendlie.mod.client.gui.GuiFriendlieHub;
import com.friendlie.mod.client.gui.GuiWarpPrompt;
import com.friendlie.mod.network.FriendlieClient;
import com.friendlie.mod.network.FriendlieClientProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class ClientEvents {
    private static final Logger LOGGER = LogManager.getLogger(FriendlieMod.MOD_ID);
    private static final int VANILLA_MULTIPLAYER_BUTTON_ID = 2;
    private static final int SERVERS_BUTTON_ID = 19001;
    private static final int FRIENDS_BUTTON_ID = 19002;
    private GuiScreen promptParent;

    @SubscribeEvent
    public void onMainMenuInit(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!(event.getGui() instanceof GuiMainMenu)) return;
        GuiButton multiplayer = null;
        for (GuiButton button : event.getButtonList()) {
            if (button.id == VANILLA_MULTIPLAYER_BUTTON_ID) {
                multiplayer = button;
                break;
            }
        }
        if (multiplayer == null) return;
        int x = multiplayer.x;
        int y = multiplayer.y;
        int width = multiplayer.width;
        int height = multiplayer.height;
        event.getButtonList().remove(multiplayer);
        int leftWidth = width / 2;
        event.getButtonList().add(new GuiButton(SERVERS_BUTTON_ID, x, y, leftWidth, height, "Servers"));
        event.getButtonList().add(new GuiButton(FRIENDS_BUTTON_ID, x + leftWidth, y,
                width - leftWidth, height, "Friends"));
    }

    @SubscribeEvent
    public void onMainMenuAction(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        if (!(event.getGui() instanceof GuiMainMenu)) return;
        if (event.getButton().id == SERVERS_BUTTON_ID) {
            event.setCanceled(true);
            Minecraft.getMinecraft().displayGuiScreen(new GuiMultiplayer(event.getGui()));
        } else if (event.getButton().id == FRIENDS_BUTTON_ID) {
            event.setCanceled(true);
            Minecraft.getMinecraft().displayGuiScreen(new GuiFriendlieHub(event.getGui()));
        }
    }

    @SubscribeEvent
    public void onConnected(FMLNetworkEvent.ClientConnectedToServerEvent event) {
        if (event.getManager() == null) return;
        final java.net.SocketAddress remote = event.getManager().getRemoteAddress();
        if (!(remote instanceof java.net.InetSocketAddress)) return;
        final java.net.InetSocketAddress address = (java.net.InetSocketAddress) remote;
        Minecraft.getMinecraft().addScheduledTask(new Runnable() {
            @Override
            public void run() {
                Minecraft minecraft = Minecraft.getMinecraft();
                if (minecraft.getIntegratedServer() != null) return;
                try {
                    FriendlieClient client = FriendlieClientProvider.get();
                    FriendlieClient.Party party = client.getParty();
                    if (party != null && party.leader.equals(minecraft.getSession().getUsername())) {
                        String host = address.getHostString();
                        if (host.indexOf(':') >= 0) host = "[" + host + "]";
                        FriendlieClient.WarpTarget target = client.createServerWarpTarget(
                                host + ":" + address.getPort());
                        client.broadcastWarp(target);
                    }
                } catch (RuntimeException ex) {
                    LOGGER.error("Friendlie could not broadcast the multiplayer destination.", ex);
                }
            }
        });
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        try {
            FriendlieClient.WarpTarget target = FriendlieClientProvider.get().pollWarp();
            if (target != null) {
                Minecraft minecraft = Minecraft.getMinecraft();
                promptParent = minecraft.currentScreen;
                minecraft.displayGuiScreen(new GuiWarpPrompt(promptParent, target));
            }
        } catch (UnsupportedOperationException ex) {
            LOGGER.debug("Friendlie backend is not connected: {}", ex.getMessage());
        } catch (RuntimeException ex) {
            LOGGER.error("Friendlie could not process a party warp.", ex);
        }
    }
}
