package com.ersatzkei.mortisdies.mixin;

import com.ersatzkei.mortisdies.client.RewindHandler;
import net.minecraft.server.level.ServerChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin {
    @Redirect(
            method = "close",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerChunkCache;save(Z)V")
    )
    private void mortisdies$skipChunkCacheSaveOnRewind(ServerChunkCache chunkCache, boolean flush) {
        if (!RewindHandler.isRewinding()) {
            chunkCache.save(flush);
        }
    }
}
