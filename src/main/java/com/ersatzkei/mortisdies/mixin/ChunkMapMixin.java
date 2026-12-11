package com.ersatzkei.mortisdies.mixin;

import com.ersatzkei.mortisdies.client.RewindHandler;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    @Inject(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At("HEAD"), cancellable = true)
    private void mortisdies$skipChunkDiskWriteOnRewind(ChunkAccess chunk, CallbackInfoReturnable<Boolean> cir) {
        if (RewindHandler.isRewinding()) {
            cir.setReturnValue(false);
        }
    }
}
