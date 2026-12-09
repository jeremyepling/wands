package net.nicguzzo.wands.extrude;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.nicguzzo.wands.chalk.ChalkGeometry;
import net.nicguzzo.wands.chalk.ChalkLayout;
import net.nicguzzo.wands.chalk.ChalkTargeting;

/** A reference to one edge in its owner's current dimension, plus its locked placement anchor and face. */
public record ExtrudeSelection(int drawing, int edge, BlockPos from, BlockPos to, BlockPos anchor, Direction face) {
    public ExtrudeSelection(int drawing, int edge, BlockPos from, BlockPos to, BlockPos anchor) {
        this(drawing, edge, from, to, anchor, Direction.UP);
    }

    public static ExtrudeSelection from(ChalkLayout layout, ChalkTargeting.BuildTarget target) {
        if (target == null || target.fill()) return null;
        // Drawings can overlap exactly. Resolve by object identity rather than geometric equality.
        for (int i = 0; i < layout.drawings().size(); i++) {
            if (layout.drawings().get(i) == target.drawing()) {
                int edge = target.edge();
                return new ExtrudeSelection(i, edge, target.drawing().points().get(edge),
                        target.drawing().edgeEnd(edge), target.hit().getBlockPos(), target.drawing().face());
            }
        }
        return null;
    }

    public ChalkLayout.Drawing resolve(ChalkLayout layout) {
        if (face == null || drawing < 0 || drawing >= layout.drawings().size()) return null;
        ChalkLayout.Drawing source = layout.drawings().get(drawing);
        if (source.face() != face || edge < 0 || edge >= source.edgeCount()) return null;
        return source.points().get(edge).equals(from) && source.edgeEnd(edge).equals(to) ? source : null;
    }

    public boolean sameEdge(ExtrudeSelection other) {
        return other != null && drawing == other.drawing && edge == other.edge
                && face == other.face && from.equals(other.from) && to.equals(other.to);
    }

    public int length() {
        return from.distManhattan(to) + 1;
    }

    public int[] encode() {
        return new int[] {drawing, edge, from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ(),
                anchor.getX(), anchor.getY(), anchor.getZ(), ChalkGeometry.faceId(face)};
    }

    public static ExtrudeSelection decode(int[] data) {
        if (data.length != 11 && data.length != 12) return null;
        Direction face = data.length == 12 ? ChalkGeometry.faceFromId(data[11]) : Direction.UP;
        if (face == null) return null;
        return new ExtrudeSelection(data[0], data[1], new BlockPos(data[2], data[3], data[4]),
                new BlockPos(data[5], data[6], data[7]), new BlockPos(data[8], data[9], data[10]), face);
    }
}
