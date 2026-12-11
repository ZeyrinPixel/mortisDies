package com.ersatzkei.mortisdies.mixin;

import com.ersatzkei.mortisdies.client.RewindAudioController;
import com.ersatzkei.mortisdies.client.RewindHandler;
import java.util.Map;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin implements RewindAudioController {
    @Shadow
    private boolean loaded;

    @Shadow
    @Final
    private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Shadow
    private float calculateVolume(SoundInstance sound) {
        throw new AssertionError();
    }

    @Inject(method = "calculateVolume(FLnet/minecraft/sounds/SoundSource;)F", at = @At("RETURN"), cancellable = true)
    private void mortisdies$scaleWorldAudio(float volumeMultiplier, SoundSource source, CallbackInfoReturnable<Float> cir) {
        if (source == SoundSource.MASTER) {
            return;
        }
        float scale = RewindHandler.getWorldAudioScale();
        if (scale >= 0.999F) {
            return;
        }
        float base = cir.getReturnValueF();
        if (base <= 0.0F) {
            return;
        }
        // Keep a tiny floor so sounds started during settle pass SoundEngine#play's 0.0F check and fade in cleanly.
        cir.setReturnValue(Math.max(0.00001F, base * scale));
    }

    @Override
    public void mortisdies$refreshRewindAudioScale() {
        if (!this.loaded) {
            return;
        }
        this.instanceToChannel.forEach((sound, channelHandle) -> {
            if (sound.getSource() != SoundSource.MASTER) {
                float volume = this.calculateVolume(sound);
                channelHandle.execute(channel -> channel.setVolume(volume));
            }
        });
    }
}
