package net.nicguzzo.wands.chalk;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

public final class ChalkGeometry {
    private ChalkGeometry() {}

    /** Cells along a continuous horizontal segment, including both endpoints. */
    public static List<BlockPos> line(BlockPos from, BlockPos to) {
        // Use a canonical direction so a tie lands in the same cell after reversing a drawing.
        if (from.getX() > to.getX() || (from.getX() == to.getX() && from.getZ() > to.getZ())) {
            return line(to, from);
        }
        int dx = to.getX() - from.getX();
        int dz = to.getZ() - from.getZ();
        int steps = Math.max(Math.abs(dx), Math.abs(dz));
        List<BlockPos> result = new ArrayList<>(steps + 1);
        result.add(from);
        for (int i = 1; i <= steps; i++) {
            result.add(from.offset((int) Math.round((double) dx * i / steps), 0,
                    (int) Math.round((double) dz * i / steps)));
        }
        return result;
    }

    public static boolean simple(List<BlockPos> points) {
        int count = points.size();
        if (count < 3) return false;
        long area = 0;
        BlockPos origin = points.get(0);
        for (int i = 0; i < count; i++) {
            BlockPos a = points.get(i);
            BlockPos b = points.get((i + 1) % count);
            BlockPos next = points.get((i + 2) % count);
            if (a.equals(b)) return false;
            if (cross(a, b, next) == 0 && ((long) (a.getX() - b.getX()) * (next.getX() - b.getX())
                    + (long) (a.getZ() - b.getZ()) * (next.getZ() - b.getZ())) > 0) return false;
            area += cross(origin, a, b);
            for (int j = i + 2; j < count; j++) {
                if (i == 0 && j == count - 1) continue;
                if (intersects(a, b, points.get(j), points.get((j + 1) % count))) return false;
            }
        }
        return area != 0;
    }

    /** World coordinates of a block centre, or of a hit within a block. Boundary is included. */
    public static boolean contains(List<BlockPos> points, double x, double z) {
        boolean inside = false;
        for (int i = 0, previous = points.size() - 1; i < points.size(); previous = i++) {
            BlockPos a = points.get(previous);
            BlockPos b = points.get(i);
            double ax = a.getX() + 0.5, az = a.getZ() + 0.5;
            double bx = b.getX() + 0.5, bz = b.getZ() + 0.5;
            if (Math.abs((bx - ax) * (z - az) - (bz - az) * (x - ax)) < 1.0e-8
                    && x >= Math.min(ax, bx) && x <= Math.max(ax, bx)
                    && z >= Math.min(az, bz) && z <= Math.max(az, bz)) return true;
            if ((az > z) != (bz > z) && x < (bx - ax) * (z - az) / (bz - az) + ax) inside = !inside;
        }
        return inside;
    }

    /** Rasterize one row of block centers for a simple footprint, including its boundary. */
    public static BitSet fillRow(ChalkLayout.Drawing drawing, int z) {
        List<BlockPos> points = drawing.points();
        BitSet cells = new BitSet(drawing.maxX - drawing.minX + 1);
        double[] crossings = new double[points.size()];
        int count = 0;
        for (int i = 0; i < points.size(); i++) {
            BlockPos a = points.get(i), b = drawing.edgeEnd(i);
            if (a.getZ() == z) cells.set(a.getX() - drawing.minX);
            if (a.getZ() == b.getZ()) {
                if (a.getZ() == z) cells.set(Math.min(a.getX(), b.getX()) - drawing.minX,
                        Math.max(a.getX(), b.getX()) - drawing.minX + 1);
            } else if ((a.getZ() > z) != (b.getZ() > z)) {
                crossings[count++] = a.getX() + (double) (b.getX() - a.getX()) * (z - a.getZ()) / (b.getZ() - a.getZ());
            }
        }
        Arrays.sort(crossings, 0, count);
        for (int i = 0; i + 1 < count; i += 2) {
            int from = (int) Math.ceil(crossings[i] - 1.0e-8) - drawing.minX;
            int to = (int) Math.floor(crossings[i + 1] + 1.0e-8) - drawing.minX;
            if (from <= to) cells.set(from, to + 1);
        }
        return cells;
    }

    public static Vec3 surface(BlockPos point) {
        return new Vec3(point.getX() + 0.5, point.getY() + 0.018, point.getZ() + 0.5);
    }

    public static Vec3 nearest(Vec3 point, Vec3 a, Vec3 b) {
        Vec3 delta = b.subtract(a);
        double length = delta.lengthSqr();
        if (length == 0) return a;
        double t = Math.max(0, Math.min(1, point.subtract(a).dot(delta) / length));
        return a.add(delta.scale(t));
    }

    private static long cross(BlockPos a, BlockPos b, BlockPos c) {
        return (long) (b.getX() - a.getX()) * (c.getZ() - a.getZ())
                - (long) (b.getZ() - a.getZ()) * (c.getX() - a.getX());
    }

    private static boolean intersects(BlockPos a, BlockPos b, BlockPos c, BlockPos d) {
        long abc = cross(a, b, c), abd = cross(a, b, d);
        long cda = cross(c, d, a), cdb = cross(c, d, b);
        if (abc == 0 && between(a, b, c)) return true;
        if (abd == 0 && between(a, b, d)) return true;
        if (cda == 0 && between(c, d, a)) return true;
        if (cdb == 0 && between(c, d, b)) return true;
        return Long.signum(abc) * Long.signum(abd) < 0 && Long.signum(cda) * Long.signum(cdb) < 0;
    }

    private static boolean between(BlockPos a, BlockPos b, BlockPos p) {
        return p.getX() >= Math.min(a.getX(), b.getX()) && p.getX() <= Math.max(a.getX(), b.getX())
                && p.getZ() >= Math.min(a.getZ(), b.getZ()) && p.getZ() <= Math.max(a.getZ(), b.getZ());
    }
}
