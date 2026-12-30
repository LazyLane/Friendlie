package com.friendlie.mod.network;

import com.friendlie.mod.state.FriendlieConfig;
import net.minecraft.client.Minecraft;

public final class FriendlieClientProvider {
    private static FriendlieClient client;

    private FriendlieClientProvider() {
    }

    public static void initialize(String localPlayerName) {
        Minecraft minecraft = Minecraft.getMinecraft();
        client = FriendlieConfig.useMockBackend()
                ? new MockClient(localPlayerName)
                : new BackendClient(FriendlieConfig.backendUrl(),
                minecraft.getSession().getProfile(), minecraft.getSession().getToken(),
                minecraft.getSessionService());
    }

    public static FriendlieClient get() {
        if (client == null) {
            throw new IllegalStateException("Friendlie client has not been initialized.");
        }
        return client;
    }
}
