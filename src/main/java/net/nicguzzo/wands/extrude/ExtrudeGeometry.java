package net.nicguzzo.wands.extrude;

import net.minecraft.core.BlockPos;
import net.nicguzzo.wands.chalk.ChalkGeometry;

import java.util.ArrayList;
import java.util.List;

public final class ExtrudeGeometry {
    private ExtrudeGeometry() {}

    public static List<BlockPos> footprint(BlockPos from, BlockPos to) {
        List<BlockPos> centreline = ChalkGeometry.line(from, to);
        List<BlockPos> connected = new ArrayList<>(centreline.size() * 2);
        BlockPos start = centreline.get(0);
        BlockPos finish = centreline.get(centreline.size() - 1);
        BlockPos previous = start;
        connected.add(start);
        for (int i = 1; i < centreline.size(); i++) {
            BlockPos point = centreline.get(i);
            if (point.getX() != previous.getX() && point.getZ() != previous.getZ()) {
                BlockPos xFirst = new BlockPos(point.getX(), start.getY(), previous.getZ());
                BlockPos zFirst = new BlockPos(previous.getX(), start.getY(), point.getZ());
                connected.add(deviation(start, finish, xFirst) <= deviation(start, finish, zFirst) ? xFirst : zFirst);
            }
            connected.add(point);
            previous = point;
        }
        return connected;
    }

    private static long deviation(BlockPos start, BlockPos finish, BlockPos point) {
        return Math.abs((long) (finish.getX() - start.getX()) * (point.getZ() - start.getZ())
                - (long) (finish.getZ() - start.getZ()) * (point.getX() - start.getX()));
    }

    public static List<BlockPos> wall(BlockPos from, BlockPos to, int height) {
        List<BlockPos> row = footprint(from, to);
        List<BlockPos> wall = new ArrayList<>(row.size() * height);
        for (int y = 0; y < height; y++) {
            for (BlockPos cell : row) wall.add(cell.above(y));
        }
        return wall;
    }
}
