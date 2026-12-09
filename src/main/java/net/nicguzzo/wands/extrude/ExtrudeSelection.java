package net.nicguzzo.wands.extrude;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.nicguzzo.wands.chalk.ChalkGeometry;
import net.nicguzzo.wands.chalk.ChalkLayout;
import net.nicguzzo.wands.chalk.ChalkTargeting;

import java.util.ArrayList;
import java.util.List;

/** A reference to one edge or a closed whole outline in its owner's current dimension, plus its locked placement anchor and face. */
public record ExtrudeSelection(int drawing, int edge, BlockPos from, BlockPos to, BlockPos anchor, Direction face,
                               List<BlockPos> outline) {
    public ExtrudeSelection {
        outline = outline == null ? List.of() : List.copyOf(outline);
    }

    public ExtrudeSelection(int drawing, int edge, BlockPos from, BlockPos to, BlockPos anchor) {
        this(drawing, edge, from, to, anchor, Direction.UP, List.of());
    }

    public ExtrudeSelection(int drawing, int edge, BlockPos from, BlockPos to, BlockPos anchor, Direction face) {
        this(drawing, edge, from, to, anchor, face, List.of());
    }

    public boolean whole() {
        return edge == -1 && outline.size() >= 3;
    }

    public static ExtrudeSelection from(ChalkLayout layout, ChalkTargeting.BuildTarget target) {
        if (target == null || target.fill()) return null;
        // Drawings can overlap exactly. Resolve by object identity rather than geometric equality.
        for (int i = 0; i < layout.drawings().size(); i++) {
            ChalkLayout.Drawing source = layout.drawings().get(i);
            if (source == target.drawing()) {
                if (source.closed() && source.extrudeTogether()) {
                    return new ExtrudeSelection(i, -1, source.first(), source.last(),
                            target.hit().getBlockPos(), source.face(), source.points());
                }
                int edge = target.edge();
                return new ExtrudeSelection(i, edge, source.points().get(edge),
                        source.edgeEnd(edge), target.hit().getBlockPos(), source.face(), List.of());
            }
        }
        return null;
    }

    public ChalkLayout.Drawing resolve(ChalkLayout layout) {
        if (face == null || drawing < 0 || drawing >= layout.drawings().size()) return null;
        ChalkLayout.Drawing source = layout.drawings().get(drawing);
        if (source.face() != face) return null;
        if (whole()) {
            return source.closed() && source.extrudeTogether() && source.points().equals(outline) ? source : null;
        }
        if (source.closed() && source.extrudeTogether()) return null;
        if (edge < 0 || edge >= source.edgeCount()) return null;
        return source.points().get(edge).equals(from) && source.edgeEnd(edge).equals(to) ? source : null;
    }

    public boolean sameEdge(ExtrudeSelection other) {
        if (other == null || drawing != other.drawing || face != other.face || whole() != other.whole()) return false;
        if (whole()) return outline.equals(other.outline);
        return edge == other.edge && from.equals(other.from) && to.equals(other.to);
    }

    public int length() {
        return whole() ? ExtrudeGeometry.perimeter(outline, face).size() : from.distManhattan(to) + 1;
    }

    public long seed() {
        if (!whole()) return 31 * from.asLong() + to.asLong();
        long hash = 1;
        for (BlockPos p : outline) hash = 31 * hash + p.asLong();
        return hash;
    }

    public int minX() {
        if (!whole()) return Math.min(from.getX(), to.getX());
        int min = Integer.MAX_VALUE;
        for (BlockPos p : outline) min = Math.min(min, p.getX());
        return min;
    }

    public int maxX() {
        if (!whole()) return Math.max(from.getX(), to.getX());
        int max = Integer.MIN_VALUE;
        for (BlockPos p : outline) max = Math.max(max, p.getX());
        return max;
    }

    public int minY() {
        if (!whole()) return Math.min(from.getY(), to.getY());
        int min = Integer.MAX_VALUE;
        for (BlockPos p : outline) min = Math.min(min, p.getY());
        return min;
    }

    public int maxY() {
        if (!whole()) return Math.max(from.getY(), to.getY());
        int max = Integer.MIN_VALUE;
        for (BlockPos p : outline) max = Math.max(max, p.getY());
        return max;
    }

    public int minZ() {
        if (!whole()) return Math.min(from.getZ(), to.getZ());
        int min = Integer.MAX_VALUE;
        for (BlockPos p : outline) min = Math.min(min, p.getZ());
        return min;
    }

    public int maxZ() {
        if (!whole()) return Math.max(from.getZ(), to.getZ());
        int max = Integer.MIN_VALUE;
        for (BlockPos p : outline) max = Math.max(max, p.getZ());
        return max;
    }

    public int[] encode() {
        if (whole()) {
            int[] data = new int[7 + outline.size() * 3];
            data[0] = drawing;
            data[1] = -1;
            data[2] = anchor.getX();
            data[3] = anchor.getY();
            data[4] = anchor.getZ();
            data[5] = ChalkGeometry.faceId(face);
            data[6] = outline.size();
            int offset = 7;
            for (BlockPos p : outline) {
                data[offset++] = p.getX();
                data[offset++] = p.getY();
                data[offset++] = p.getZ();
            }
            return data;
        }
        return new int[] {drawing, edge, from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ(),
                anchor.getX(), anchor.getY(), anchor.getZ(), ChalkGeometry.faceId(face)};
    }

    public static ExtrudeSelection decode(int[] data) {
        if (data == null) return null;
        if (data.length == 11 || data.length == 12) {
            Direction face = data.length == 12 ? ChalkGeometry.faceFromId(data[11]) : Direction.UP;
            if (face == null || data[1] < 0) return null;
            return new ExtrudeSelection(data[0], data[1], new BlockPos(data[2], data[3], data[4]),
                    new BlockPos(data[5], data[6], data[7]), new BlockPos(data[8], data[9], data[10]), face, List.of());
        }
        if (data.length >= 16 && data[1] == -1) {
            Direction face = ChalkGeometry.faceFromId(data[5]);
            int count = data[6];
            if (face == null || count < 3 || count > ChalkLayout.MAX_POINTS || data.length != 7 + count * 3) return null;
            List<BlockPos> points = new ArrayList<>(count);
            int offset = 7;
            for (int i = 0; i < count; i++) {
                int x = data[offset++];
                int y = data[offset++];
                int z = data[offset++];
                if (Math.abs((long) x) > 30_000_000 || Math.abs((long) z) > 30_000_000
                        || y < -2048 || y > 2047) return null;
                points.add(new BlockPos(x, y, z));
            }
            return new ExtrudeSelection(data[0], -1, points.get(0), points.get(count - 1),
                    new BlockPos(data[2], data[3], data[4]), face, points);
        }
        return null;
    }
}
