package com.friendlie.mod;

import com.friendlie.mod.proxy.CommonProxy;
import com.friendlie.mod.state.FriendlieConfig;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

@Mod(modid = FriendlieMod.MOD_ID, name = "Friendlie", version = "1.1.0",
        acceptedMinecraftVersions = "[1.12.2]")
public class FriendlieMod {
    public static final String MOD_ID = "friendlie";

    @SidedProxy(clientSide = "com.friendlie.mod.proxy.ClientProxy",
            serverSide = "com.friendlie.mod.proxy.CommonProxy")
    public static CommonProxy proxy;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        FriendlieConfig.load(event.getSuggestedConfigurationFile());
        proxy.preInit();
    }
}
