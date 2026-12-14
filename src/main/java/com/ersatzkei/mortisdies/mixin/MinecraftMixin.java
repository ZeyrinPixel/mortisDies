package com.ersatzkei.mortisdies.mixin;

import com.ersatzkei.mortisdies.client.RewindHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Redirect(
            method = "updateScreenAndTick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundManager;stop()V")
    )
    private void mortisdies$preserveRewindSoundOnDisconnect(SoundManager soundManager) {
        if (!RewindHandler.isTransitionActive()) {
            soundManager.stop();
            return;
        }
        for (SoundSource source : SoundSource.values()) {
            if (source != SoundSource.MASTER) {
                soundManager.stop(null, source);
            }
        }
    }
}
