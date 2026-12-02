package net.nicguzzo.wands.extrude;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;

import java.util.List;

/** The cells and counts classified by the same wand plan used for placement. */
public record ExtrudePreview(List<BlockPos> satisfied, List<BlockPos> obstructed, int outsideReach, int deferred,
                             List<Material> materials) {
    public record Material(Item item, int needed, long carried) {}
    public static final ExtrudePreview EMPTY = new ExtrudePreview(List.of(), List.of(), 0, 0, List.of());
}
