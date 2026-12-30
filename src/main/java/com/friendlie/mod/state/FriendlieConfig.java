package com.friendlie.mod.state;

import net.minecraftforge.common.config.Configuration;

import java.io.File;

public final class FriendlieConfig {
    private static Configuration configuration;
    private static boolean useMockBackend;
    private static String backendUrl = "http://localhost:8080";
    private static String publicHost = "";

    private FriendlieConfig() {
    }

    public static void load(File file) {
        configuration = new Configuration(file);
        useMockBackend = configuration.getBoolean("useMockBackend", "backend", false,
                "Use empty local data for UI testing; real friend data requires the backend.");
        backendUrl = configuration.getString("backendUrl", "backend", backendUrl,
                "URL of your self-hosted Friendlie service.");
        publicHost = configuration.getString("publicHost", "hosting", publicHost,
                "Public host name/IP with the Minecraft LAN port forwarded to this computer.");
        if (configuration.hasChanged()) {
            configuration.save();
        }
    }

    public static boolean useMockBackend() {
        return useMockBackend;
    }

    public static String backendUrl() {
        return backendUrl;
    }

    public static String publicHost() {
        return publicHost;
    }
}
