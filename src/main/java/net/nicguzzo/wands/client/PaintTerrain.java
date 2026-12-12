package net.nicguzzo.wands.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.nicguzzo.wands.paint.PaintSelection;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/** Publish a complete brush plan to terrain workers without editing the client level. */
public final class PaintTerrain {
    private record Preview(ClientLevel level, Map<Long, Map<BlockPos, BlockState>> sections,
                           Map<BlockPos, BlockState> overlay) {}
    private static volatile Preview preview;
    private static volatile boolean available;

    private PaintTerrain() {}

    public static Map<Long, Map<BlockPos, BlockState>> forMeshing(ClientLevel level) {
        if (!available) available = true;
        Preview current = preview;
        return current != null && current.level == level ? current.sections : Map.of();
    }

    public static Map<BlockPos, BlockState> overlay(Map<BlockPos, BlockState> changes) {
        Preview current = preview;
        return current == null ? changes : current.overlay;
    }

    static void update(Map<BlockPos, BlockState> changes, PaintSelection selection) {
        //?if =26.1.2 {
        if (!available) return;
        Minecraft client = Minecraft.getInstance();
        Preview old = preview;
        if (old == null && changes.isEmpty()) return;
        var sections = new HashMap<Long, Map<BlockPos, BlockState>>();
        var overlay = new HashMap<BlockPos, BlockState>();
        if (client.level != null && selection != null) {
            var axis = selection.face().getAxis();
            changes.forEach((pos, state) -> {
                // Growth can be in an empty section with no mesh. Never substitute block entities.
                if (pos.get(axis) != selection.anchor().get(axis) || state.hasBlockEntity()
                        || client.level.getBlockState(pos).hasBlockEntity()) {
                    overlay.put(pos, state);
                } else {
                    sections.computeIfAbsent(SectionPos.asLong(pos), key -> new HashMap<>()).put(pos, state);
                }
            });
        }
        // No writes to these maps after publication. Rebuild both removed and newly painted cells.
        preview = sections.isEmpty() ? null : new Preview(client.level, sections, overlay);
        var previous = old == null || old.level != client.level ? Map.<Long, Map<BlockPos, BlockState>>of() : old.sections;
        if (previous.equals(sections)) return;
        var dirty = new HashSet<Long>();
        previous.values().forEach(part -> part.keySet().forEach(pos -> SectionPos.aroundAndAtBlockPos(pos, dirty::add)));
        sections.values().forEach(part -> part.keySet().forEach(pos -> SectionPos.aroundAndAtBlockPos(pos, dirty::add)));
        for (long section : dirty) {
            client.levelRenderer.setSectionDirty(SectionPos.x(section), SectionPos.y(section), SectionPos.z(section));
        }
        //?}
    }
}
