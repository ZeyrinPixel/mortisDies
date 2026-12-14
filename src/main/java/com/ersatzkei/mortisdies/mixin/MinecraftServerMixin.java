package com.ersatzkei.mortisdies.mixin;

import com.ersatzkei.mortisdies.client.RewindHandler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    @Redirect(
            method = "stopServer",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;saveAll()V")
    )
    private void mortisdies$skipPlayerSaveOnRewind(PlayerList playerList) {
        if (!RewindHandler.isRewinding()) {
            playerList.saveAll();
        }
    }

    @Redirect(
            method = "stopServer",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;saveAllChunks(ZZZ)Z")
    )
    private boolean mortisdies$skipChunkSaveOnRewind(MinecraftServer server, boolean suppressLog, boolean flush, boolean forced) {
        if (RewindHandler.isRewinding()) {
            return true;
        }
        return server.saveAllChunks(suppressLog, flush, forced);
    }
}
