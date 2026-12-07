//?if = 26.1.2 {
package net.nicguzzo.wands.networking;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.nicguzzo.wands.WandsMod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

public final class CameraWorldAccess {
    public static final String KEY = "WandsArchitectsCameraWorld";
    public static final String BLOCK_COLLISION = "WandsArchitectsCameraBlockCollision";

    private CameraWorldAccess() {}

    public static void sync(ServerPlayer player) {
        var config = WandsMod.config;
        if (config == null || config.disable_architects_camera || !config.allow_architects_camera_multiplayer) return;
        var idFile = player.level().getServer().getWorldPath(LevelResource.ROOT).resolve("wands-camera-world-id");
        try {
            if (Files.notExists(idFile)) {
                Files.writeString(idFile, UUID.randomUUID().toString(), StandardOpenOption.CREATE_NEW);
            }
            if (Files.size(idFile) != 36) throw new IOException("Invalid world identity length");
            UUID worldId = UUID.fromString(Files.readString(idFile));
            CompoundTag access = new CompoundTag();
            access.putString(KEY, worldId.toString());
            access.putBoolean(BLOCK_COLLISION, config.architects_camera_block_collision);
            Networking.SendPlayerData(player, access);
        } catch (IOException | IllegalArgumentException e) {
            WandsMod.LOGGER.warn("Could not enable Architect's Camera for the joining player", e);
        }
    }
}
//?}
