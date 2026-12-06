package net.nicguzzo.wands.chalk;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.utils.WandUtils;
import net.nicguzzo.wands.wand.WandProps;

public final class ChalkTargeting {
    public enum Snap { NONE, AXIS, SEGMENT, POINT, RESUME, CLOSE }

    public record Target(BlockHitResult hit, BlockPos point, Snap snap, int drawing, boolean valid) {}

    public record Segment(int drawing, int edge) {}

    public record BuildTarget(BlockHitResult hit, ChalkLayout.Drawing drawing, int edge) {
        public boolean fill() {
            return edge == -1;
        }
    }

    private ChalkTargeting() {}

    public static BlockHitResult clip(Level level, Player player, double range) {
        return clip(level, player, range, ClipContext.Block.COLLIDER);
    }

    public static BlockHitResult clip(Level level, Player player, double range, ClipContext.Block shape) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        // Vanilla shape clipping uses an open endpoint. Trace just past it, then check the actual hit.
        double available = loadedRange(level, eye, look, range + 0.0001);
        if (available <= 0) return null;
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(available)),
                shape, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK && eye.distanceToSqr(hit.getLocation()) <= range * range
                ? hit : null;
    }

    private static double loadedRange(Level level, Vec3 eye, Vec3 look, double range) {
        double entered = 0;
        double x = eye.x, z = eye.z;
        // Walk the chunk crossings, including the target chunk, without loading any of them.
        int chunkX = (int) Math.floor(x) >> 4, chunkZ = (int) Math.floor(z) >> 4;
        int stepX = look.x >= 0 ? 1 : -1, stepZ = look.z >= 0 ? 1 : -1;
        double nextX = look.x == 0 ? Double.POSITIVE_INFINITY
                : (((chunkX + (stepX > 0 ? 1 : 0)) << 4) - x) / look.x;
        double nextZ = look.z == 0 ? Double.POSITIVE_INFINITY
                : (((chunkZ + (stepZ > 0 ? 1 : 0)) << 4) - z) / look.z;
        double acrossX = 16 / Math.abs(look.x), acrossZ = 16 / Math.abs(look.z);
        while (true) {
            if (!WandUtils.isChunkLoaded(level, chunkX << 4, chunkZ << 4)) return Math.max(0, entered - 0.0001);
            entered = Math.min(nextX, nextZ);
            if (entered > range) return range;
            if (nextX < nextZ) {
                chunkX += stepX;
                nextX += acrossX;
            } else {
                chunkZ += stepZ;
                nextZ += acrossZ;
            }
        }
    }

    public static boolean visible(Level level, Player player, Vec3 point) {
        Vec3 eye = player.getEyePosition();
        Vec3 delta = point.subtract(eye);
        double length = delta.length();
        if (length == 0 || loadedRange(level, eye, delta.scale(1 / length), length) < length) return false;
        BlockHitResult hit = level.clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(point) < 0.0064;
    }

    public static Target pick(Level level, Player player, ChalkLayout layout, double range, boolean free) {
        BlockHitResult hit = clip(level, player, range);
        if (hit == null) return null;
        BlockPos touched = hit.getBlockPos().relative(hit.getDirection());
        ChalkLayout.Drawing active = layout.active();
        BlockPos raw = active == null ? touched : new BlockPos(touched.getX(), active.first().getY(), touched.getZ());
        if (active != null && active.points().size() >= 3 && raw.equals(active.first())) {
            boolean valid = validPosition(level, player, raw, range) && visible(level, player, ChalkGeometry.surface(raw));
            return new Target(hit, raw, valid ? Snap.CLOSE : Snap.NONE, layout.activeIndex(), valid);
        }
        if (!free) {
            Target snapped = snapPoint(level, player, layout, range, hit, raw);
            if (snapped != null) return snapped;
            snapped = snapSegment(level, player, layout, range, hit, raw);
            if (snapped != null) return snapped;
            if (active != null) {
                BlockPos last = active.last();
                int dx = Math.abs(last.getX() - raw.getX());
                int dz = Math.abs(last.getZ() - raw.getZ());
                int tolerance = player.getEyePosition().distanceTo(hit.getLocation()) >= 24 ? 2 : 1;
                BlockPos axis = null;
                if (dx > 0 && dx <= tolerance && dz >= 2 * dx) {
                    axis = new BlockPos(last.getX(), raw.getY(), raw.getZ());
                } else if (dz > 0 && dz <= tolerance && dx >= 2 * dz) {
                    axis = new BlockPos(raw.getX(), raw.getY(), last.getZ());
                }
                if (axis != null && validPosition(level, player, axis, range) && layout.canApply(axis)
                        && (touched.getY() != axis.getY() || visible(level, player, ChalkGeometry.surface(axis)))) {
                    return new Target(hit, axis, Snap.AXIS, -1, true);
                }
            }
        }
        return new Target(hit, raw, Snap.NONE, -1, validPosition(level, player, raw, range) && layout.canApply(raw));
    }

    private static Target snapPoint(Level level, Player player, ChalkLayout layout, double range,
                                    BlockHitResult hit, BlockPos raw) {
        ChalkLayout.Drawing active = layout.active();
        if (active != null && active.points().size() >= 3 &&
                canSnap(level, player, active.first(), raw, range)) {
            return new Target(hit, active.first(), Snap.CLOSE, layout.activeIndex(), true);
        }

        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        double best = Double.POSITIVE_INFINITY;
        double second = Double.POSITIVE_INFINITY;
        Target selected = null;
        for (int i = 0; i < layout.drawings().size(); i++) {
            ChalkLayout.Drawing drawing = layout.drawings().get(i);
            if (!drawing.nearby(raw.getX(), raw.getZ(), 5)) continue;
            for (BlockPos p : drawing.points()) {
                if (!canSnap(level, player, p, raw, range)) continue;
                boolean resume = active == null && !drawing.closed() && (p.equals(drawing.first()) || p.equals(drawing.last()));
                if (!resume && !layout.canApply(p)) continue;
                Vec3 delta = ChalkGeometry.surface(p).subtract(eye);
                double score = delta.cross(look).length() / snapRadius(delta.length());
                if (selected != null && selected.point().equals(p)) {
                    if (resume && selected.snap() != Snap.RESUME) selected = new Target(hit, p, Snap.RESUME, i, true);
                } else if (score < best) {
                    second = best;
                    best = score;
                    selected = new Target(hit, p, resume ? Snap.RESUME : Snap.POINT, i, true);
                } else {
                    second = Math.min(second, score);
                }
            }
        }
        return second - best < 0.12 ? null : selected;
    }

    private static Target snapSegment(Level level, Player player, ChalkLayout layout, double range,
                                      BlockHitResult hit, BlockPos raw) {
        Segment segment = segmentAt(level, player, layout, hit, range, true);
        if (segment == null) return null;
        ChalkLayout.Drawing drawing = layout.drawings().get(segment.drawing());
        BlockPos a = drawing.points().get(segment.edge()), b = drawing.edgeEnd(segment.edge());
        if (a.getY() != raw.getY()) return null;
        Vec3 aim = hit.getLocation();
        BlockPos closest = null;
        double best = Double.POSITIVE_INFINITY;
        for (BlockPos p : ChalkGeometry.line(a, b)) {
            double distance = ChalkGeometry.surface(p).distanceToSqr(aim);
            if (distance < best) {
                closest = p;
                best = distance;
            }
        }
        if (closest != null && !closest.equals(a) && !closest.equals(b) && canSnap(level, player, closest, raw, range)
                && layout.canApply(closest)) return new Target(hit, closest, Snap.SEGMENT, segment.drawing(), true);
        return null;
    }

    private static double snapRadius(double distance) {
        return Math.max(0.27, Math.min(0.9, distance * 0.020));
    }

    private static boolean canSnap(Level level, Player player, BlockPos point, BlockPos raw, double range) {
        if (point.getY() != raw.getY() || Math.abs(point.getX() - raw.getX()) > 5
                || Math.abs(point.getZ() - raw.getZ()) > 5) return false;
        Vec3 position = ChalkGeometry.surface(point);
        Vec3 delta = position.subtract(player.getEyePosition());
        Vec3 look = player.getLookAngle();
        return delta.dot(look) > 0 && delta.cross(look).length() <= snapRadius(delta.length())
                && validPosition(level, player, point, range) && visible(level, player, position);
    }

    private static boolean validPosition(Level level, Player player, BlockPos point, double range) {
        // The indicated cell center must also be within reach of the player's eye.
        return Compat.isInsideBuildHeight(level, point.getY())
                && level.getWorldBorder().isWithinBounds(point) && WandUtils.isChunkLoaded(level, point)
                && player.getEyePosition().distanceToSqr(ChalkGeometry.surface(point)) <= range * range;
    }

    public static Segment segmentAt(Level level, Player player, ChalkLayout layout,
                                    BlockHitResult hit, double range, boolean chalk) {
        if (hit == null) return null;
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle(), aim = hit.getLocation();
        Segment selected = null;
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < layout.drawings().size(); i++) {
            ChalkLayout.Drawing drawing = layout.drawings().get(i);
            if (!drawing.nearby(aim.x, aim.z, chalk ? 3 : 0.46)) continue;
            // After filling the foundation, a wand can still target its edges on top of the floor.
            double y = ChalkGeometry.surface(drawing.first()).y;
            double surfaceY = !chalk && aim.y > y + 0.6 ? y + 1 : y;
            if (Math.abs(aim.y - surfaceY) > (chalk ? 1.1 : 0.57)) continue;
            Vec3 projected = new Vec3(aim.x, surfaceY, aim.z);
            for (int edge = 0; edge < drawing.edgeCount(); edge++) {
                Vec3 a = ChalkGeometry.surface(drawing.points().get(edge));
                Vec3 b = ChalkGeometry.surface(drawing.edgeEnd(edge));
                Vec3 near = ChalkGeometry.nearest(projected, a.add(0, surfaceY - y, 0), b.add(0, surfaceY - y, 0));
                Vec3 delta = near.subtract(eye);
                double offRay = delta.cross(look).length();
                double offGuide = projected.distanceTo(near);
                double tolerance = chalk ? snapRadius(delta.length()) : 0.33;
                double score = offRay + offGuide * 0.15 + Math.abs(aim.y - surfaceY) * 0.1;
                if (offGuide > (chalk ? 3 : 0.46) || offRay > tolerance || score >= best
                        || delta.lengthSqr() > range * range || !visible(level, player, near)) continue;
                selected = new Segment(i, edge);
                best = score;
            }
        }
        return selected;
    }

    /** For an ordinary wand, the ray must hit a block carrying the line at its drawing elevation. */
    public static BuildTarget markedBlock(Level level, Player player, ChalkLayout layout, double range) {
        if (layout.drawings().isEmpty()) return null;
        BlockHitResult hit = clip(level, player, range);
        if (hit == null) return null;
        BlockPos block = hit.getBlockPos();
        var footprint = new AABB(block.above()).deflate(0.0001);
        BuildTarget best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (var drawing : layout.drawings()) {
            if (drawing.first().getY() != block.getY() + 1
                    || !drawing.nearby(block.getX() + 0.5, block.getZ() + 0.5, 1)) continue;
            for (int edge = 0; edge < drawing.edgeCount(); edge++) {
                Vec3 a = ChalkGeometry.surface(drawing.points().get(edge));
                Vec3 b = ChalkGeometry.surface(drawing.edgeEnd(edge));
                if (!footprint.contains(a) && !footprint.contains(b) && footprint.clip(a, b).isEmpty()) continue;
                double distance = ChalkGeometry.nearest(hit.getLocation(), a, b).distanceToSqr(hit.getLocation());
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = new BuildTarget(hit, drawing, edge);
                }
            }
        }
        return best;
    }

    public static BuildTarget extrudeTarget(Level level, Player player, ChalkLayout layout, double range) {
        BlockHitResult hit = clip(level, player, range);
        if (hit == null) return null;
        Vec3 aim = hit.getLocation();
        Vec3 centre = Vec3.atCenterOf(hit.getBlockPos());
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        BuildTarget result = null;
        int best = Integer.MAX_VALUE;
        for (ChalkLayout.Drawing drawing : layout.drawings()) {
            if (!drawing.nearby(aim.x, aim.z, 0.81)) continue;
            int floor = drawing.first().getY();
            boolean onWall = hit.getBlockPos().getY() >= floor && hit.getBlockPos().getY() < floor + 16;
            double y = onWall ? aim.y : floor + 0.018;
            if (Math.abs(aim.y - y) > 0.58) continue;
            for (int edge = 0; edge < drawing.edgeCount(); edge++) {
                Vec3 a = ChalkGeometry.surface(drawing.points().get(edge));
                Vec3 b = ChalkGeometry.surface(drawing.edgeEnd(edge));
                a = new Vec3(a.x, y, a.z);
                b = new Vec3(b.x, y, b.z);
                Vec3 projected = new Vec3(aim.x, y, aim.z);
                Vec3 near = ChalkGeometry.nearest(projected, a, b);
                if (onWall) {
                    Vec3 centreOnWall = new Vec3(centre.x, y, centre.z);
                    if (centreOnWall.distanceToSqr(ChalkGeometry.nearest(centreOnWall, a, b)) > 0.51) continue;
                }
                double offGuide = projected.distanceTo(near);
                Vec3 delta = near.subtract(eye);
                double offRay = delta.cross(look).length();
                if (offGuide > (onWall ? 0.72 : 0.35) || offRay > (onWall ? 0.72 : 0.37)
                        || delta.dot(look) <= 0 || delta.lengthSqr() > range * range) continue;
                // Quantized scores keep junctions stable. Exact ties retain the first recorded edge.
                double endpointPenalty = Math.min(a.distanceTo(near), b.distanceTo(near)) < 0.26 ? 0.075 : 0;
                int score = (int) Math.floor((offRay + 0.45 * offGuide + endpointPenalty) * 24);
                if (score >= best || (!onWall && !visible(level, player, near))) continue;
                best = score;
                result = new BuildTarget(hit, drawing, edge);
            }
        }
        return result;
    }

    public static double wandRange(Player player) {
        int extra = Math.max(0, Math.min(100, WandProps.getVal(player.getMainHandItem(), WandProps.Value.REACH_DISTANCE)));
        //?if >=1.21 {
        if (extra == 0) return player.blockInteractionRange();
        //?}
        return (Compat.is_creative(player) ? 5.0 : 4.5) + extra;
    }

    public static BuildTarget buildTarget(Level level, Player player, ChalkLayout layout, double range) {
        if (layout.drawings().isEmpty()) return null;
        BlockHitResult hit = clip(level, player, range);
        if (hit == null) return null;
        Segment line = segmentAt(level, player, layout, hit, range, false);
        if (line != null) return new BuildTarget(hit, layout.drawings().get(line.drawing()), line.edge());
        Vec3 aim = hit.getLocation();
        for (int i = layout.drawings().size() - 1; i >= 0; i--) {
            ChalkLayout.Drawing drawing = layout.drawings().get(i);
            int floor = drawing.first().getY();
            boolean atFloor = Math.abs(aim.y - floor) < 0.6 || hit.getBlockPos().getY() == floor;
            if (drawing.fillable() && atFloor && drawing.nearby(aim.x, aim.z, 0)
                    && ChalkGeometry.contains(drawing.points(), aim.x, aim.z)) return new BuildTarget(hit, drawing, -1);
        }
        return null;
    }
}
