package com.ersatzkei.mortisdies.mixin;

import com.ersatzkei.mortisdies.client.RewindHandler;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    private RenderBuffers renderBuffers;

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphics;flush()V",
                    shift = At.Shift.AFTER
            )
    )
    private void mortisdies$renderRewindOverlay(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        if (!RewindHandler.isTransitionActive()) {
            return;
        }
        GuiGraphics overlayGraphics = new GuiGraphics(this.minecraft, this.renderBuffers.bufferSource());
        RewindHandler.renderTransitionOverlay(this.minecraft, overlayGraphics);
    }
}
