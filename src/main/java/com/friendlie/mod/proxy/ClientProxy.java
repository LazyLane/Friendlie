package com.friendlie.mod.proxy;

import com.friendlie.mod.client.events.ClientEvents;
import com.friendlie.mod.client.events.HostSessionController;
import com.friendlie.mod.network.FriendlieClientProvider;
import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;

public class ClientProxy extends CommonProxy {
    @Override
    public void preInit() {
        FriendlieClientProvider.initialize(Minecraft.getMinecraft().getSession().getUsername());
        MinecraftForge.EVENT_BUS.register(new ClientEvents());
        MinecraftForge.EVENT_BUS.register(new HostSessionController());
    }
}
