package com.ersatzkei.mortisdies.client;

import com.ersatzkei.mortisdies.MortisDiesMod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = MortisDiesMod.MOD_ID, dist = Dist.CLIENT)
public class MortisDiesClient {
    public MortisDiesClient(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(this::onClientSetup);
        NeoForge.EVENT_BUS.register(new RewindClientEvents());
    }

    private void onClientSetup(final FMLClientSetupEvent event) {
        MortisDiesMod.LOGGER.info("mortisDies client setup initialized");
    }
}
