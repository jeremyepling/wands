package net.nicguzzo.wands.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.nicguzzo.wands.client.PaintTerrain;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Substitute only in Sodium's worker-local mesh input, before face culling and lighting. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.LevelSlice", remap = false)
abstract class PaintLevelSliceMixin {
    //?if =26.1.2 {
    @Shadow @Final private ClientLevel level;
    @Shadow @Final private BlockState[][] blockArrays;
    @Shadow private BoundingBox volume;
    @Shadow private int originBlockX;
    @Shadow private int originBlockY;
    @Shadow private int originBlockZ;
    @Shadow public static int getLocalSectionIndex(int x, int y, int z) { throw new AssertionError(); }
    @Shadow public static int getLocalBlockIndex(int x, int y, int z) { throw new AssertionError(); }

    @Inject(method = "copyData", at = @At("RETURN"), require = 0)
    private void wands$preview(CallbackInfo ci) {
        var sections = PaintTerrain.forMeshing(level);
        if (sections.isEmpty()) return;
        for (int x = volume.minX() >> 4; x <= volume.maxX() >> 4; x++) {
            for (int y = volume.minY() >> 4; y <= volume.maxY() >> 4; y++) {
                for (int z = volume.minZ() >> 4; z <= volume.maxZ() >> 4; z++) {
                    var part = sections.get(SectionPos.asLong(x, y, z));
                    if (part == null) continue;
                    int index = getLocalSectionIndex(x - (originBlockX >> 4), y - (originBlockY >> 4), z - (originBlockZ >> 4));
                    for (var entry : part.entrySet()) {
                        var pos = entry.getKey();
                        if (!volume.isInside(pos)) continue;
                        int block = getLocalBlockIndex(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
                        blockArrays[index][block] = entry.getValue();
                    }
                }
            }
        }
    }
    //?}
}
