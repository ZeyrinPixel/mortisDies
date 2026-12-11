package com.ersatzkei.mortisdies;

import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import org.slf4j.Logger;

@Mod(value = MortisDiesMod.MOD_ID, dist = Dist.CLIENT)
public class MortisDiesMod {
    public static final String MOD_ID = "mortisdies";
    public static final Logger LOGGER = LogUtils.getLogger();

    public MortisDiesMod(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(this::commonSetup);
        NeoForge.EVENT_BUS.register(this);
        NeoForge.EVENT_BUS.register(new MortisDiesEvents());
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        LOGGER.info("mortisDies common setup initialized");
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        if (event.getServer().isDedicatedServer()) {
            return;
        }
        LOGGER.info("mortisDies integrated server starting");
    }
}
