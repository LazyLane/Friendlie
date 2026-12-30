package com.friendlie.mod.state;

import net.minecraftforge.common.config.Configuration;

import java.io.File;

public final class FriendlieConfig {
    private static Configuration configuration;
    private static boolean useMockBackend = true;

    private FriendlieConfig() {
    }

    public static void load(File file) {
        configuration = new Configuration(file);
        useMockBackend = configuration.getBoolean("useMockBackend", "backend", true,
                "Use the offline mock instead of the unconfigured backend stub.");
        if (configuration.hasChanged()) {
            configuration.save();
        }
    }

    public static boolean useMockBackend() {
        return useMockBackend;
    }
}
