package com.ersatzkei.mortisdies.client;

import com.ersatzkei.mortisdies.MortisDiesMod;
import com.ersatzkei.mortisdies.WorldSnapshotManager;
import com.ersatzkei.mortisdies.mixin.SoundManagerAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

public class RewindHandler {
    private enum Phase {
        IDLE,
        DEATH_HOLD,
        PORTAL_IN,
        FADE_TO_BLACK,
        RELOADING,
        FADE_IN_WORLD,
        PORTAL_OUT
    }

    private static final long DEATH_HOLD_NANOS = 650_000_000L;
    private static final long PORTAL_IN_NANOS = 600_000_000L;
    private static final long FADE_TO_BLACK_NANOS = 700_000_000L;
    private static final long WORLD_SETTLE_NANOS = 250_000_000L;
    private static final long FADE_IN_WORLD_NANOS = 700_000_000L;
    private static final long PORTAL_OUT_NANOS = 900_000_000L;
    private static final long AUDIO_FADE_OUT_NANOS = PORTAL_IN_NANOS + FADE_TO_BLACK_NANOS;
    private static final long AUDIO_FADE_IN_NANOS = FADE_IN_WORLD_NANOS + 300_000_000L;
    private static final float PORTAL_MAX_ALPHA = 0.35F;

    private static final AtomicBoolean SUPPRESS_SERVER_SAVE = new AtomicBoolean(false);
    private static final AtomicBoolean TRANSITION_ACTIVE = new AtomicBoolean(false);
    private static final AtomicBoolean INTERCEPT_SCREENS = new AtomicBoolean(false);
    private static final AtomicBoolean LOCK_CURSOR = new AtomicBoolean(false);

    private static Phase phase = Phase.IDLE;
    private static Path pendingWorldDir = null;
    private static long phaseStartNanos = 0L;
    private static long worldReadyNanos = 0L;
    private static long audioFadeInStartNanos = 0L;
    private static boolean reloadDispatched = false;
    private static boolean openWorldRequested = false;
    private static boolean cursorLockedByRewind = false;
    private static float lastAppliedAudioScale = 1.0F;
    private static SoundInstance activePortalSound = null;

    private static volatile long rewindStartNanos = 0L;
    private static volatile long openWorldStartNanos = 0L;
    private static volatile float worldAudioScale = 1.0F;

    public static boolean isRewinding() {
        return SUPPRESS_SERVER_SAVE.get();
    }

    public static boolean isTransitionActive() {
        return TRANSITION_ACTIVE.get();
    }

    public static boolean shouldInterceptScreens() {
        return INTERCEPT_SCREENS.get();
    }

    public static boolean shouldLockCursor() {
        return LOCK_CURSOR.get();
    }

    public static float getWorldAudioScale() {
        return worldAudioScale;
    }

    public static boolean beginRewind(Path worldDir, boolean openDeathScreenImmediately) {
        if (!TRANSITION_ACTIVE.compareAndSet(false, true)) {
            return false;
        }

        SUPPRESS_SERVER_SAVE.set(true);
        INTERCEPT_SCREENS.set(true);
        LOCK_CURSOR.set(true);

        Minecraft.getInstance().execute(() -> {
            Minecraft mc = Minecraft.getInstance();
            long now = System.nanoTime();
            pendingWorldDir = worldDir;
            phase = Phase.DEATH_HOLD;
            phaseStartNanos = now;
            rewindStartNanos = now;
            openWorldStartNanos = 0L;
            worldReadyNanos = 0L;
            audioFadeInStartNanos = 0L;
            reloadDispatched = false;
            openWorldRequested = false;
            applyWorldAudioScale(mc, 1.0F);

            if (openDeathScreenImmediately) {
                mc.setScreen(new RewindDeathScreen());
            }
        });

        return true;
    }

    public static void renderTransitionOverlay(Minecraft mc, GuiGraphics guiGraphics) {
        if (!TRANSITION_ACTIVE.get() || phase == Phase.IDLE) {
            return;
        }

        long now = System.nanoTime();
        float blackAlpha = 0.0F;
        float portalAlpha = 0.0F;
        float targetAudioScale = 1.0F;

        switch (phase) {
            case IDLE -> {
                return;
            }
            case DEATH_HOLD -> {
                targetAudioScale = 1.0F;
                if (now - phaseStartNanos >= DEATH_HOLD_NANOS) {
                    phase = Phase.PORTAL_IN;
                    phaseStartNanos = now;
                    activePortalSound = SimpleSoundInstance.forUI(SoundEvents.PORTAL_TRAVEL, 0.9F, 0.25F);
                    mc.getSoundManager().play(activePortalSound);
                }
            }
            case PORTAL_IN -> {
                float t = Mth.clamp((float) (now - phaseStartNanos) / PORTAL_IN_NANOS, 0.0F, 1.0F);
                portalAlpha = PORTAL_MAX_ALPHA * smoothstep(t);
                float audioT = Mth.clamp((float) (now - phaseStartNanos) / AUDIO_FADE_OUT_NANOS, 0.0F, 1.0F);
                targetAudioScale = 1.0F - smoothstep(audioT);
                if (t >= 1.0F) {
                    phase = Phase.FADE_TO_BLACK;
                    phaseStartNanos = now;
                }
            }
            case FADE_TO_BLACK -> {
                float t = Mth.clamp((float) (now - phaseStartNanos) / FADE_TO_BLACK_NANOS, 0.0F, 1.0F);
                blackAlpha = smoothstep(t);
                portalAlpha = PORTAL_MAX_ALPHA;
                float audioT = Mth.clamp((float) (PORTAL_IN_NANOS + (now - phaseStartNanos)) / AUDIO_FADE_OUT_NANOS, 0.0F, 1.0F);
                targetAudioScale = 1.0F - smoothstep(audioT);
                if (t >= 1.0F) {
                    phase = Phase.RELOADING;
                    phaseStartNanos = now;
                    targetAudioScale = 0.0F;
                    INTERCEPT_SCREENS.set(false);
                    if (!reloadDispatched) {
                        reloadDispatched = true;
                        mc.execute(() -> executeReload(mc));
                    }
                }
            }
            case RELOADING -> {
                blackAlpha = 1.0F;
                portalAlpha = PORTAL_MAX_ALPHA;
                targetAudioScale = 0.0F;
                if (!reloadDispatched) {
                    reloadDispatched = true;
                    mc.execute(() -> executeReload(mc));
                }
                if (openWorldRequested && mc.level != null && mc.player != null && (mc.screen == null || mc.screen instanceof PauseScreen)) {
                    if (worldReadyNanos == 0L) {
                        worldReadyNanos = now;
                    } else if (now - worldReadyNanos >= WORLD_SETTLE_NANOS) {
                        phase = Phase.FADE_IN_WORLD;
                        phaseStartNanos = now;
                        audioFadeInStartNanos = now;
                        LOCK_CURSOR.set(false);
                    }
                } else {
                    worldReadyNanos = 0L;
                }
            }
            case FADE_IN_WORLD -> {
                float t = Mth.clamp((float) (now - phaseStartNanos) / FADE_IN_WORLD_NANOS, 0.0F, 1.0F);
                blackAlpha = 1.0F - smoothstep(t);
                portalAlpha = PORTAL_MAX_ALPHA;
                float audioT = Mth.clamp((float) (now - audioFadeInStartNanos) / AUDIO_FADE_IN_NANOS, 0.0F, 1.0F);
                targetAudioScale = smoothstep(audioT);
                if (t >= 1.0F) {
                    phase = Phase.PORTAL_OUT;
                    phaseStartNanos = now;
                }
            }
            case PORTAL_OUT -> {
                float t = Mth.clamp((float) (now - phaseStartNanos) / PORTAL_OUT_NANOS, 0.0F, 1.0F);
                portalAlpha = PORTAL_MAX_ALPHA * (1.0F - smoothstep(t));
                float audioT = Mth.clamp((float) (now - audioFadeInStartNanos) / AUDIO_FADE_IN_NANOS, 0.0F, 1.0F);
                targetAudioScale = smoothstep(audioT);
                if (t >= 1.0F) {
                    resetTransition();
                    return;
                }
            }
        }

        if (activePortalSound != null && mc.screen instanceof PauseScreen) {
            mc.getSoundManager().stop(activePortalSound);
            activePortalSound = null;
        }

        applyWorldAudioScale(mc, targetAudioScale);
        syncCursorLock(mc);

        if (portalAlpha > 0.001F && blackAlpha < 0.999F) {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            guiGraphics.setColor(1.0F, 1.0F, 1.0F, portalAlpha);
            TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(Blocks.NETHER_PORTAL.defaultBlockState());
            guiGraphics.blit(0, 0, 0, guiGraphics.guiWidth(), guiGraphics.guiHeight(), sprite);
            guiGraphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
        }

        if (blackAlpha > 0.001F) {
            int alphaByte = Mth.clamp((int) (blackAlpha * 255.0F), 0, 255);
            guiGraphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            guiGraphics.fill(RenderType.guiOverlay(), 0, 0, guiGraphics.guiWidth(), guiGraphics.guiHeight(), alphaByte << 24);
            guiGraphics.flush();
        }
    }

    private static void executeReload(Minecraft mc) {
        Path worldDir = pendingWorldDir;
        if (worldDir == null) {
            abortToTitle(mc);
            return;
        }

        String levelId = worldDir.getFileName().toString();
        long start = System.nanoTime();
        if (mc.level != null) {
            mc.level.disconnect();
        }
        mc.disconnect(new RewindBlankScreen(), true);
        SUPPRESS_SERVER_SAVE.set(false);
        long afterDisconnect = System.nanoTime();

        CompletableFuture.runAsync(() -> {
            try {
                WorldSnapshotManager.restoreSnapshot(worldDir);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, Util.ioPool()).whenComplete((unused, throwable) -> mc.execute(() -> {
            if (throwable != null) {
                Throwable cause = throwable instanceof CompletionException && throwable.getCause() != null ? throwable.getCause() : throwable;
                MortisDiesMod.LOGGER.error("Rewind could not complete", cause);
                abortToTitle(mc);
                return;
            }

            long afterRestore = System.nanoTime();
            MortisDiesMod.LOGGER.info("Rewind timings: disconnect={}ms, restore={}ms", (afterDisconnect - start) / 1_000_000L, (afterRestore - afterDisconnect) / 1_000_000L);

            openWorldStartNanos = afterRestore;
            openWorldRequested = true;
            mc.createWorldOpenFlows().openWorld(levelId, () -> abortToTitle(mc));
        }));
    }

    private static void applyWorldAudioScale(Minecraft mc, float targetScale) {
        float clamped = Mth.clamp(targetScale, 0.0F, 1.0F);
        worldAudioScale = clamped;
        if (Math.abs(clamped - lastAppliedAudioScale) > 0.002F || (clamped == 1.0F && lastAppliedAudioScale != 1.0F) || (clamped == 0.0F && lastAppliedAudioScale != 0.0F)) {
            lastAppliedAudioScale = clamped;
            SoundEngine engine = ((SoundManagerAccessor) mc.getSoundManager()).mortisdies$getSoundEngine();
            ((RewindAudioController) engine).mortisdies$refreshRewindAudioScale();
        }
    }

    private static void syncCursorLock(Minecraft mc) {
        long window = mc.getWindow().getWindow();
        if (LOCK_CURSOR.get() && mc.isWindowActive()) {
            if (GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR) != GLFW.GLFW_CURSOR_DISABLED) {
                GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_DISABLED);
            }
            cursorLockedByRewind = true;
        } else if (cursorLockedByRewind) {
            cursorLockedByRewind = false;
            if (!mc.mouseHandler.isMouseGrabbed()) {
                GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
            }
        }
    }

    private static void abortToTitle(Minecraft mc) {
        if (activePortalSound != null) {
            mc.getSoundManager().stop(activePortalSound);
            activePortalSound = null;
        }
        resetTransition();
        mc.setScreen(new TitleScreen());
    }

    private static void resetTransition() {
        phase = Phase.IDLE;
        pendingWorldDir = null;
        phaseStartNanos = 0L;
        worldReadyNanos = 0L;
        audioFadeInStartNanos = 0L;
        reloadDispatched = false;
        openWorldRequested = false;
        rewindStartNanos = 0L;
        openWorldStartNanos = 0L;
        activePortalSound = null;
        applyWorldAudioScale(Minecraft.getInstance(), 1.0F);
        LOCK_CURSOR.set(false);
        syncCursorLock(Minecraft.getInstance());
        INTERCEPT_SCREENS.set(false);
        SUPPRESS_SERVER_SAVE.set(false);
        TRANSITION_ACTIVE.set(false);
    }

    private static float smoothstep(float t) {
        return t * t * (3.0F - 2.0F * t);
    }

    public static void logReloadComplete() {
        long openStart = openWorldStartNanos;
        long totalStart = rewindStartNanos;
        if (openStart == 0L) {
            return;
        }
        rewindStartNanos = 0L;
        openWorldStartNanos = 0L;
        long now = System.nanoTime();
        MortisDiesMod.LOGGER.info("Rewind reload complete: openWorld={}ms, total={}ms", (now - openStart) / 1_000_000L, (now - totalStart) / 1_000_000L );
    }
}
