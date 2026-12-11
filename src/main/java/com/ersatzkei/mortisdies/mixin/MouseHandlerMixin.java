package com.ersatzkei.mortisdies.mixin;

import com.ersatzkei.mortisdies.client.RewindHandler;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Redirect(
            method = "releaseMouse",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/InputConstants;grabOrReleaseMouse(JIDD)V"
            )
    )
    private void mortisdies$keepCursorLockedOnRewind(long window, int cursorValue, double xPos, double yPos) {
        int mode = (RewindHandler.shouldLockCursor() && this.minecraft.isWindowActive())
                ? GLFW.GLFW_CURSOR_DISABLED
                : cursorValue;
        InputConstants.grabOrReleaseMouse(window, mode, xPos, yPos);
    }
}
