package com.friendlie.mod.client.events;

import com.friendlie.mod.FriendlieMod;
import com.friendlie.mod.network.FriendlieClient;
import com.friendlie.mod.network.FriendlieClientProvider;
import com.friendlie.mod.state.FriendlieConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.world.GameType;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class HostSessionController {
    private static final Logger LOGGER = LogManager.getLogger(FriendlieMod.MOD_ID);
    private static Set<UUID> allowedPlayers = Collections.emptySet();
    private static boolean waitingForIntegratedServer;

    public static void prepare(Set<UUID> allowed) {
        allowedPlayers = new HashSet<UUID>(allowed);
        waitingForIntegratedServer = true;
    }

    public static void cancelPending() {
        allowedPlayers = Collections.emptySet();
        waitingForIntegratedServer = false;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !waitingForIntegratedServer) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        IntegratedServer server = minecraft.getIntegratedServer();
        if (server == null || !server.isServerRunning()) return;

        waitingForIntegratedServer = false;
        try {
            String publicHost = FriendlieConfig.publicHost().trim();
            if (publicHost.isEmpty()) {
                throw new IllegalStateException("Set hosting.publicHost and forward the LAN port to host online.");
            }
            String port = server.shareToLAN(GameType.SURVIVAL, false);
            if (port == null) throw new IllegalStateException("Minecraft could not open the world to LAN.");
            if (publicHost.indexOf(':') >= 0 && !publicHost.startsWith("[")) {
                publicHost = "[" + publicHost + "]";
            }
            FriendlieClient client = FriendlieClientProvider.get();
            FriendlieClient.WarpTarget target = client.registerHostedSession(allowedPlayers,
                    publicHost + ":" + port);
            client.broadcastWarp(target);
            allowedPlayers = Collections.emptySet();
        } catch (RuntimeException ex) {
            LOGGER.error("Friendlie could not register the hosted session.", ex);
            allowedPlayers = Collections.emptySet();
        }
    }
}
