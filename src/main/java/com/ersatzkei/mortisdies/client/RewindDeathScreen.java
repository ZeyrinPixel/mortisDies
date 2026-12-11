package com.ersatzkei.mortisdies.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.util.Mth;

public class RewindDeathScreen extends Screen {
    private static final long RED_FADE_IN_NANOS = 250_000_000L;
    private final long openedAtNanos;

    public RewindDeathScreen() {
        super(CommonComponents.EMPTY);
        this.openedAtNanos = System.nanoTime();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        float t = Mth.clamp((float) (System.nanoTime() - this.openedAtNanos) / RED_FADE_IN_NANOS, 0.0F, 1.0F);
        float fade = t * t * (3.0F - 2.0F * t);
        int topAlpha = (int) (0x60 * fade);
        int bottomAlpha = (int) (0xA0 * fade);
        guiGraphics.fillGradient(
                0,
                0,
                this.width,
                this.height,
                (topAlpha << 24) | 0x500000,
                (bottomAlpha << 24) | 0x803030
        );
    }
}
