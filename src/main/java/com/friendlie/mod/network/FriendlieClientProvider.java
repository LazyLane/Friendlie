package com.friendlie.mod.network;

import com.friendlie.mod.state.FriendlieConfig;

public final class FriendlieClientProvider {
    private static FriendlieClient client;

    private FriendlieClientProvider() {
    }

    public static void initialize(String localPlayerName) {
        client = FriendlieConfig.useMockBackend()
                ? new MockClient(localPlayerName) : new BackendClientStub();
    }

    public static FriendlieClient get() {
        if (client == null) {
            throw new IllegalStateException("Friendlie client has not been initialized.");
        }
        return client;
    }
}
