package com.ersatzkei.mortisdies.mixin;

import com.ersatzkei.mortisdies.WorldSnapshotManager;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RegionFile.class)
public abstract class RegionFileMixin {
    @Shadow
    @Final
    private Path path;

    @Shadow
    private Path getExternalChunkPath(ChunkPos chunkPos) {
        throw new AssertionError();
    }

    @Inject(
            method = "<init>(Lnet/minecraft/world/level/chunk/storage/RegionStorageInfo;Ljava/nio/file/Path;Ljava/nio/file/Path;Lnet/minecraft/world/level/chunk/storage/RegionFileVersion;Z)V",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/nio/channels/FileChannel;open(Ljava/nio/file/Path;[Ljava/nio/file/OpenOption;)Ljava/nio/channels/FileChannel;"
            )
    )
    private void mortisdies$beforeRegionFileOpen(RegionStorageInfo info, Path path, Path externalFileDir, RegionFileVersion version, boolean sync, CallbackInfo ci) {
        WorldSnapshotManager.beforeRegionFileOpen(path);
    }

    @Inject(
            method = "write(Lnet/minecraft/world/level/ChunkPos;Ljava/nio/ByteBuffer;)V",
            at = @At("HEAD")
    )
    private void mortisdies$beforeRegionWrite(ChunkPos chunkPos, ByteBuffer chunkData, CallbackInfo ci) {
        WorldSnapshotManager.beforeRegionFileMutate(this.path, this.getExternalChunkPath(chunkPos));
    }

    @Inject(
            method = "clear(Lnet/minecraft/world/level/ChunkPos;)V",
            at = @At("HEAD")
    )
    private void mortisdies$beforeRegionClear(ChunkPos chunkPos, CallbackInfo ci) {
        WorldSnapshotManager.beforeRegionFileMutate(this.path, this.getExternalChunkPath(chunkPos));
    }

    @Inject(
            method = "writeToExternalFile(Ljava/nio/file/Path;Ljava/nio/ByteBuffer;)Lnet/minecraft/world/level/chunk/storage/RegionFile$CommitOp;",
            at = @At("HEAD")
    )
    private void mortisdies$beforeExternalChunkWrite(Path externalChunkFile, ByteBuffer chunkData, CallbackInfoReturnable<?> cir) {
        WorldSnapshotManager.beforeExternalChunkCreate(externalChunkFile);
    }
}
