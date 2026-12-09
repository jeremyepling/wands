package net.nicguzzo.wands.extrude;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.nicguzzo.wands.chalk.ChalkGeometry;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Predicate;

public final class ExtrudeGeometry {
    private ExtrudeGeometry() {}

    public static List<BlockPos> footprint(BlockPos from, BlockPos to) {
        return footprint(from, to, Direction.UP);
    }

    public static List<BlockPos> footprint(BlockPos from, BlockPos to, Direction face) {
        List<BlockPos> centreline = ChalkGeometry.line(from, to, face);
        List<BlockPos> connected = new ArrayList<>(centreline.size() * 2);
        BlockPos start = centreline.get(0);
        BlockPos finish = centreline.get(centreline.size() - 1);
        int w = ChalkGeometry.w(start, face);
        BlockPos previous = start;
        connected.add(start);
        for (int i = 1; i < centreline.size(); i++) {
            BlockPos point = centreline.get(i);
            int pu = ChalkGeometry.u(point, face), pv = ChalkGeometry.v(point, face);
            int prevU = ChalkGeometry.u(previous, face), prevV = ChalkGeometry.v(previous, face);
            if (pu != prevU && pv != prevV) {
                BlockPos uFirst = ChalkGeometry.pos(face, pu, prevV, w);
                BlockPos vFirst = ChalkGeometry.pos(face, prevU, pv, w);
                connected.add(deviation(start, finish, uFirst, face) <= deviation(start, finish, vFirst, face)
                        ? uFirst : vFirst);
            }
            connected.add(point);
            previous = point;
        }
        return connected;
    }

    private static long deviation(BlockPos start, BlockPos finish, BlockPos point, Direction face) {
        return Math.abs((long) (ChalkGeometry.u(finish, face) - ChalkGeometry.u(start, face))
                * (ChalkGeometry.v(point, face) - ChalkGeometry.v(start, face))
                - (long) (ChalkGeometry.v(finish, face) - ChalkGeometry.v(start, face))
                * (ChalkGeometry.u(point, face) - ChalkGeometry.u(start, face)));
    }

    public static List<BlockPos> wall(BlockPos from, BlockPos to, int height) {
        return wall(from, to, Direction.UP, height);
    }

    public static List<BlockPos> wall(BlockPos from, BlockPos to, Direction face, int depth) {
        List<BlockPos> row = footprint(from, to, face);
        List<BlockPos> wall = new ArrayList<>(row.size() * depth);
        for (int layer = 0; layer < depth; layer++) {
            for (BlockPos cell : row) wall.add(cell.relative(face, layer));
        }
        return wall;
    }

    /** Ordered, deduplicated perimeter footprint cells for a closed outline on the given face. */
    public static List<BlockPos> perimeter(List<BlockPos> points, Direction face) {
        if (points == null || points.size() < 3 || face == null) return List.of();
        LinkedHashSet<BlockPos> seen = new LinkedHashSet<>();
        int count = points.size();
        for (int i = 0; i < count; i++) {
            BlockPos a = points.get(i);
            BlockPos b = points.get((i + 1) % count);
            List<BlockPos> edge = footprint(a, b, face);
            if (edge.isEmpty()) continue;
            if (edge.get(0).equals(a)) {
                seen.addAll(edge);
            } else {
                for (int j = edge.size() - 1; j >= 0; j--) {
                    seen.add(edge.get(j));
                }
            }
        }
        return List.copyOf(seen);
    }

    /** Ordered, deduplicated footprint cells for a collection of edges on the given face. */
    public static List<BlockPos> footprint(List<ExtrudeSelection.EdgeRef> edges, Direction face) {
        if (edges == null || edges.isEmpty() || face == null) return List.of();
        if (edges.size() == 1) {
            ExtrudeSelection.EdgeRef only = edges.get(0);
            return footprint(only.from(), only.to(), face);
        }
        LinkedHashSet<BlockPos> seen = new LinkedHashSet<>();
        for (ExtrudeSelection.EdgeRef ref : edges) {
            List<BlockPos> edge = footprint(ref.from(), ref.to(), face);
            if (edge.isEmpty()) continue;
            if (edge.get(0).equals(ref.from())) {
                seen.addAll(edge);
            } else {
                for (int j = edge.size() - 1; j >= 0; j--) {
                    seen.add(edge.get(j));
                }
            }
        }
        return List.copyOf(seen);
    }

    public static List<BlockPos> footprint(ExtrudeSelection selection) {
        return selection.footprint();
    }

    public static void forEachCell(ExtrudeSelection selection, int depth, Predicate<BlockPos> visitor) {
        List<BlockPos> row = selection.footprint();
        Direction face = selection.face();
        for (int layer = 0; layer < depth; layer++) {
            for (BlockPos cell : row) {
                if (!visitor.test(layer == 0 ? cell : cell.relative(face, layer))) return;
            }
        }
    }
}
