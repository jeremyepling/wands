package net.nicguzzo.wands.chalk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

public final class ChalkGeometry {
    private static final double SURFACE_OFFSET = 0.018;
    private static final Direction[] FACES = {
            Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private ChalkGeometry() {}

    public static int faceId(Direction face) {
        return switch (face) {
            case DOWN -> 0;
            case UP -> 1;
            case NORTH -> 2;
            case SOUTH -> 3;
            case WEST -> 4;
            case EAST -> 5;
        };
    }

    public static Direction faceFromId(int id) {
        return id >= 0 && id < FACES.length ? FACES[id] : null;
    }

    public static Direction.Axis uAxis(Direction face) {
        return face.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
    }

    public static Direction.Axis vAxis(Direction face) {
        return face.getAxis() == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y;
    }

    public static int coord(BlockPos pos, Direction.Axis axis) {
        return switch (axis) {
            case X -> pos.getX();
            case Y -> pos.getY();
            case Z -> pos.getZ();
        };
    }

    public static double coord(Vec3 vec, Direction.Axis axis) {
        return switch (axis) {
            case X -> vec.x;
            case Y -> vec.y;
            case Z -> vec.z;
        };
    }

    public static int u(BlockPos pos, Direction face) {
        return coord(pos, uAxis(face));
    }

    public static int v(BlockPos pos, Direction face) {
        return coord(pos, vAxis(face));
    }

    public static int w(BlockPos pos, Direction face) {
        return coord(pos, face.getAxis());
    }

    public static double u(Vec3 vec, Direction face) {
        return coord(vec, uAxis(face));
    }

    public static double v(Vec3 vec, Direction face) {
        return coord(vec, vAxis(face));
    }

    public static double w(Vec3 vec, Direction face) {
        return coord(vec, face.getAxis());
    }

    public static BlockPos pos(Direction face, int u, int v, int w) {
        return switch (face.getAxis()) {
            case X -> new BlockPos(w, v, u);
            case Y -> new BlockPos(u, w, v);
            case Z -> new BlockPos(u, v, w);
        };
    }

    public static Vec3 normal(Direction face) {
        return new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
    }

    public static Vec3 uVec(Direction face) {
        return face.getAxis() == Direction.Axis.X ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0);
    }

    public static Vec3 vVec(Direction face) {
        return face.getAxis() == Direction.Axis.Y ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
    }

    /** Cells along a continuous horizontal segment, including both endpoints. */
    public static List<BlockPos> line(BlockPos from, BlockPos to) {
        return line(from, to, Direction.UP);
    }

    /** Cells along a continuous planar segment on the given face, including both endpoints. */
    public static List<BlockPos> line(BlockPos from, BlockPos to, Direction face) {
        // Use a canonical direction so a tie lands in the same cell after reversing a drawing.
        int fu = u(from, face), fv = v(from, face);
        int tu = u(to, face), tv = v(to, face);
        if (fu > tu || (fu == tu && fv > tv)) {
            return line(to, from, face);
        }
        int du = tu - fu;
        int dv = tv - fv;
        int w = w(from, face);
        int steps = Math.max(Math.abs(du), Math.abs(dv));
        List<BlockPos> result = new ArrayList<>(steps + 1);
        result.add(from);
        for (int i = 1; i <= steps; i++) {
            result.add(pos(face,
                    fu + (int) Math.round((double) du * i / steps),
                    fv + (int) Math.round((double) dv * i / steps),
                    w));
        }
        return result;
    }

    public static boolean simple(List<BlockPos> points) {
        return simple(points, Direction.UP);
    }

    public static boolean simple(List<BlockPos> points, Direction face) {
        int count = points.size();
        if (count < 3) return false;
        long area = 0;
        BlockPos origin = points.get(0);
        for (int i = 0; i < count; i++) {
            BlockPos a = points.get(i);
            BlockPos b = points.get((i + 1) % count);
            BlockPos next = points.get((i + 2) % count);
            if (a.equals(b)) return false;
            if (cross(a, b, next, face) == 0
                    && ((long) (u(a, face) - u(b, face)) * (u(next, face) - u(b, face))
                    + (long) (v(a, face) - v(b, face)) * (v(next, face) - v(b, face))) > 0) return false;
            area += cross(origin, a, b, face);
            for (int j = i + 2; j < count; j++) {
                if (i == 0 && j == count - 1) continue;
                if (intersects(a, b, points.get(j), points.get((j + 1) % count), face)) return false;
            }
        }
        return area != 0;
    }

    /** World coordinates of a block centre, or of a hit within a block. Boundary is included. */
    public static boolean contains(List<BlockPos> points, double x, double z) {
        return contains(points, Direction.UP, x, z);
    }

    /** Planar coordinates of a block centre, or of a hit within a block, on the given face. Boundary is included. */
    public static boolean contains(List<BlockPos> points, Direction face, double uCoord, double vCoord) {
        boolean inside = false;
        for (int i = 0, previous = points.size() - 1; i < points.size(); previous = i++) {
            BlockPos a = points.get(previous);
            BlockPos b = points.get(i);
            double au = u(a, face) + 0.5, av = v(a, face) + 0.5;
            double bu = u(b, face) + 0.5, bv = v(b, face) + 0.5;
            if (Math.abs((bu - au) * (vCoord - av) - (bv - av) * (uCoord - au)) < 1.0e-8
                    && uCoord >= Math.min(au, bu) && uCoord <= Math.max(au, bu)
                    && vCoord >= Math.min(av, bv) && vCoord <= Math.max(av, bv)) return true;
            if ((av > vCoord) != (bv > vCoord)
                    && uCoord < (bu - au) * (vCoord - av) / (bv - av) + au) inside = !inside;
        }
        return inside;
    }

    /** Rasterize one row of block centers for a simple footprint on its face, including its boundary. */
    public static BitSet fillRow(ChalkLayout.Drawing drawing, int rowV) {
        Direction face = drawing.face();
        List<BlockPos> points = drawing.points();
        int minU = drawing.minU();
        BitSet cells = new BitSet(drawing.maxU() - minU + 1);
        double[] crossings = new double[points.size()];
        int count = 0;
        for (int i = 0; i < points.size(); i++) {
            BlockPos a = points.get(i), b = drawing.edgeEnd(i);
            int au = u(a, face), av = v(a, face);
            int bu = u(b, face), bv = v(b, face);
            if (av == rowV) cells.set(au - minU);
            if (av == bv) {
                if (av == rowV) cells.set(Math.min(au, bu) - minU, Math.max(au, bu) - minU + 1);
            } else if ((av > rowV) != (bv > rowV)) {
                crossings[count++] = au + (double) (bu - au) * (rowV - av) / (bv - av);
            }
        }
        Arrays.sort(crossings, 0, count);
        for (int i = 0; i + 1 < count; i += 2) {
            int from = (int) Math.ceil(crossings[i] - 1.0e-8) - minU;
            int to = (int) Math.floor(crossings[i + 1] + 1.0e-8) - minU;
            if (from <= to) cells.set(from, to + 1);
        }
        return cells;
    }

    public static Vec3 surface(BlockPos point) {
        return surface(point, Direction.UP);
    }

    public static Vec3 surface(BlockPos point, Direction face) {
        return new Vec3(
                faceCoord(point.getX(), face.getStepX()),
                faceCoord(point.getY(), face.getStepY()),
                faceCoord(point.getZ(), face.getStepZ()));
    }

    private static double faceCoord(int cell, int step) {
        return step == 0 ? cell + 0.5 : step > 0 ? cell + SURFACE_OFFSET : cell + 1.0 - SURFACE_OFFSET;
    }

    public static Vec3 nearest(Vec3 point, Vec3 a, Vec3 b) {
        Vec3 delta = b.subtract(a);
        double length = delta.lengthSqr();
        if (length == 0) return a;
        double t = Math.max(0, Math.min(1, point.subtract(a).dot(delta) / length));
        return a.add(delta.scale(t));
    }

    private static long cross(BlockPos a, BlockPos b, BlockPos c, Direction face) {
        return (long) (u(b, face) - u(a, face)) * (v(c, face) - v(a, face))
                - (long) (v(b, face) - v(a, face)) * (u(c, face) - u(a, face));
    }

    private static boolean intersects(BlockPos a, BlockPos b, BlockPos c, BlockPos d, Direction face) {
        long abc = cross(a, b, c, face), abd = cross(a, b, d, face);
        long cda = cross(c, d, a, face), cdb = cross(c, d, b, face);
        if (abc == 0 && between(a, b, c, face)) return true;
        if (abd == 0 && between(a, b, d, face)) return true;
        if (cda == 0 && between(c, d, a, face)) return true;
        if (cdb == 0 && between(c, d, b, face)) return true;
        return Long.signum(abc) * Long.signum(abd) < 0 && Long.signum(cda) * Long.signum(cdb) < 0;
    }

    private static boolean between(BlockPos a, BlockPos b, BlockPos p, Direction face) {
        int pu = u(p, face), pv = v(p, face);
        return pu >= Math.min(u(a, face), u(b, face)) && pu <= Math.max(u(a, face), u(b, face))
                && pv >= Math.min(v(a, face), v(b, face)) && pv <= Math.max(v(a, face), v(b, face));
    }
}
