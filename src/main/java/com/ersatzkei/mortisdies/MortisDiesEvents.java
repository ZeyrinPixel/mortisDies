package com.ersatzkei.mortisdies;

import java.nio.file.Path;
import java.io.IOException;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import com.ersatzkei.mortisdies.client.RewindHandler;

public class MortisDiesEvents {
    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        if (server.isDedicatedServer()) {
            return;
        }

        Path worldDir = server.getWorldPath(LevelResource.ROOT).normalize();
        if (!WorldSnapshotManager.hasSnapshot(worldDir)) {
            try {
                WorldSnapshotManager.saveSnapshot(server, worldDir);
            } catch (IOException e) {
                MortisDiesMod.LOGGER.error("Failed to create initial/recovery snapshot", e);
            }
        } else {
            WorldSnapshotManager.attachToWorld(worldDir);
        }
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        if (!event.getServer().isDedicatedServer()) {
            WorldSnapshotManager.detachFromWorld();
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            RewindHandler.logReloadComplete();
        }
    }

    @SubscribeEvent
    public void onPlayerWakeUp(PlayerWakeUpEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MortisDiesMod.LOGGER.debug("Player wake: {}, wakeImmediately={}, updateLevel={}", player.getName().getString(), event.wakeImmediately(), event.updateLevel());

            if (!event.wakeImmediately() && !event.updateLevel()) {
                MinecraftServer server = player.getServer();
                if (server != null) {
                    server.execute(() -> {
                        Path worldDir = server.getWorldPath(LevelResource.ROOT).normalize();
                        try {
                            WorldSnapshotManager.saveSnapshot(server, worldDir);
                        } catch (IOException e) {
                            MortisDiesMod.LOGGER.error("Failed to save morning snapshot", e);
                        }
                    });
                }
            }
        }
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MortisDiesMod.LOGGER.info("Player died: {}", player.getName().getString());

            MinecraftServer server = player.getServer();
            if (server != null && !server.isDedicatedServer()) {
                Path worldDir = server.getWorldPath(LevelResource.ROOT).normalize();

                if (WorldSnapshotManager.hasSnapshot(worldDir)) {
                    boolean immediateRespawn = player.serverLevel().getGameRules().getBoolean(GameRules.RULE_DO_IMMEDIATE_RESPAWN);
                    boolean started = RewindHandler.beginRewind(worldDir, immediateRespawn);
                    if (started && immediateRespawn) {
                        event.setCanceled(true);
                        player.setHealth(player.getMaxHealth());
                        player.setInvulnerable(true);
                    }
                }
            }
        }
    }
}