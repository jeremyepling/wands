package net.nicguzzo.wands.extrude;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.nicguzzo.wands.chalk.ChalkGeometry;

import java.util.ArrayList;
import java.util.List;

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
}
