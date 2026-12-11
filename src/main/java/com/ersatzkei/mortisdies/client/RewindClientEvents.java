package com.ersatzkei.mortisdies.client;

import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

public class RewindClientEvents {
    @SubscribeEvent
    public void onScreenOpening(ScreenEvent.Opening event) {
        if (!RewindHandler.shouldInterceptScreens()) {
            return;
        }

        if (event.getNewScreen() instanceof DeathScreen) {
            event.setNewScreen(new RewindDeathScreen());
        } else if (event.getNewScreen() instanceof PauseScreen) {
            event.setCanceled(true);
        }
    }
}
