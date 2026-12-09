package net.nicguzzo.wands.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.nicguzzo.wands.chalk.ChalkGeometry;
import net.nicguzzo.wands.chalk.ChalkLayout;
import net.nicguzzo.wands.chalk.ChalkTargeting;
import net.nicguzzo.wands.client.ChalkClient;
import net.nicguzzo.wands.client.ExtrudeClient;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.ChalkItem;
import net.nicguzzo.wands.utils.Colorf;
import org.joml.Matrix4f;

import java.util.List;

final class ChalkRender {
    private static final double VIEW_RADIUS = 64;
    private static final int WHITE = 0xCEFFF9E8;
    private static final int SELECTED = 0xE0B9F6E0;
    private static final int ERASE = 0xE0FFC5A8;
    private static final int EXTRUDE = 0xE084EAFF;
    private static final Colorf CYAN = new Colorf(0.15f, 0.92f, 1f, 0.96f);
    private static final Colorf GREEN = new Colorf(0.48f, 1f, 0.53f, 0.96f);
    private static final Colorf GRAY = new Colorf(0.57f, 0.66f, 0.67f, 0.68f);

    private ChalkRender() {}

    static void render(Minecraft client, PoseStack pose, Camera camera) {
        if (!camera.isInitialized()) return;
        ChalkClient.updateFrame(client);
        Vec3 cam = Compat.getCameraPosition(camera);
        ChalkLayout layout = ChalkClient.layout(client.level);
        List<ChalkLayout.Drawing> drawings = List.copyOf(layout.drawings());
        ChalkLayout.Drawing active = layout.active();
        boolean editing = client.player.getMainHandItem().getItem() instanceof ChalkItem;
        ChalkTargeting.Target target = ChalkClient.target();
        ChalkTargeting.Segment erase = ChalkClient.segment();
        ChalkTargeting.BuildTarget build = ChalkClient.build();
        ChalkTargeting.Segment extrude = ExtrudeClient.highlightedSegment(layout);
        boolean locked = extrude != null && ExtrudeClient.isLocked();
        boolean extrudeRaised = extrude != null && ExtrudeClient.highlightRaised();
        int preview = editing ? 0xE0000000 | ChalkItem.color(client.player.getMainHandItem()).pigment() : 0;

        if (!drawings.isEmpty()) {
            ClientRender.submitGeometry(pose, 3, (stack, consumer) -> {
                Matrix4f matrix = stack.last().pose();
                for (int i = 0; i < drawings.size(); i++) {
                    ChalkLayout.Drawing drawing = drawings.get(i);
                    if (!drawing.nearby(cam.x, cam.y, cam.z, VIEW_RADIUS)) continue;
                    Direction face = drawing.face();
                    Vec3 normal = ChalkGeometry.normal(face);
                    Vec3 uVec = ChalkGeometry.uVec(face);
                    Vec3 vVec = ChalkGeometry.vVec(face);
                    for (int edge = 0; edge < drawing.edgeCount(); edge++) {
                        boolean erasing = erase != null && erase.drawing() == i && erase.edge() == edge;
                        boolean building = build != null && build.drawing() == drawing && (build.fill() || build.edge() == edge);
                        boolean extruding = extrude != null && extrude.drawing() == i
                                && (extrude.edge() == -1 || extrude.edge() == edge);
                        Vec3 a = ChalkGeometry.surface(drawing.points().get(edge), face);
                        Vec3 b = ChalkGeometry.surface(drawing.edgeEnd(edge), face);
                        int tint = 0xCE000000 | drawing.edgeColor(edge).pigment();
                        line(matrix, consumer, cam, a, b, face, tint, false, 0, 1);
                        boolean raised = (building && build.hit().getLocation().subtract(a).dot(normal) > 0.6)
                                || (extruding && extrudeRaised);
                        if (raised) {
                            a = a.add(normal);
                            b = b.add(normal);
                            line(matrix, consumer, cam, a, b, face, tint, false, 0, 1);
                        }
                        if (building || erasing || extruding) {
                            int highlight = building ? SELECTED : erasing ? ERASE : EXTRUDE;
                            rails(matrix, consumer, cam, a, b, face, highlight, 0.15, false);
                            if (extruding && locked) rails(matrix, consumer, cam, a, b, face, highlight, 0.27, true);
                        }
                    }
                    if (editing) {
                        Vec3 markerLift = normal.scale(0.004);
                        Vec3 crossLift = normal.scale(0.001);
                        Vec3 halfU = uVec.scale(0.105);
                        Vec3 halfV = vVec.scale(0.105);
                        Vec3 widthU = uVec.scale(0.036);
                        Vec3 widthV = vVec.scale(0.036);
                        for (BlockPos p : drawing.points()) {
                            Vec3 at = ChalkGeometry.surface(p, face).add(markerLift);
                            if (at.distanceToSqr(cam) <= VIEW_RADIUS * VIEW_RADIUS) {
                                strip(matrix, consumer, cam, at.subtract(halfU), at.add(halfU), widthV, WHITE, 1);
                                Vec3 crossAt = at.add(crossLift);
                                strip(matrix, consumer, cam, crossAt.subtract(halfV), crossAt.add(halfV), widthU, WHITE, 1);
                            }
                        }
                    }
                }
                if (active != null && target != null && target.valid()) {
                    Direction face = active.face();
                    line(matrix, consumer, cam, ChalkGeometry.surface(active.last(), face),
                            ChalkGeometry.surface(target.point(), face), face, preview, true, 0.009, 1);
                }
            });
        }

        if (target != null) {
            BlockPos block = target.hit().getBlockPos();
            VoxelShape shape = client.level.getBlockState(block).getCollisionShape(client.level, block);
            ClientRender.submitGeometry(pose, 0, (stack, consumer) ->
                    target(stack.last().pose(), consumer, cam, target, block, shape));
        }
    }

    private static void rails(Matrix4f matrix, VertexConsumer consumer, Vec3 cam, Vec3 a, Vec3 b,
                              Direction face, int tint, double spacing, boolean dashed) {
        Vec3 direction = b.subtract(a).normalize();
        Vec3 offset = ChalkGeometry.normal(face).cross(direction).scale(spacing);
        line(matrix, consumer, cam, a.add(offset), b.add(offset), face, tint, dashed, 0.014, 0.48);
        line(matrix, consumer, cam, a.subtract(offset), b.subtract(offset), face, tint, dashed, 0.014, 0.48);
    }

    private static void line(Matrix4f matrix, VertexConsumer consumer, Vec3 cam, Vec3 a, Vec3 b,
                             Direction face, int tint, boolean dashed, double raise, double widthScale) {
        Vec3 nearest = ChalkGeometry.nearest(cam, a, b);
        double distance = nearest.distanceTo(cam);
        if (distance > VIEW_RADIUS) return;
        Vec3 delta = b.subtract(a);
        double length = delta.length();
        if (length < 1.0e-6) return;
        Vec3 dir = delta.scale(1 / length);
        Vec3 faceNormal = ChalkGeometry.normal(face);
        Vec3 flat = faceNormal.cross(dir);
        double width = Math.max(0.042, Math.min(0.071, distance * 0.0016)) * widthScale;
        Vec3 halfWidth = flat.scale(width);
        double cycle = dashed ? 0.72 : 2;
        double markLength = dashed ? 0.45 : 2;
        a = a.add(faceNormal.scale(raise));
        for (double t = 0; t < length; t += cycle) {
            double next = Math.min(t + markLength, length);
            Vec3 start = a.add(dir.scale(t)), end = a.add(dir.scale(next));
            if (ChalkGeometry.nearest(cam, start, end).distanceToSqr(cam) > VIEW_RADIUS * VIEW_RADIUS) continue;
            float u = (float) ((next - t) / markLength);
            strip(matrix, consumer, cam, start, end, halfWidth, tint, u);
            // A low, dim edge keeps a nearly edge-on stroke readable at long range.
            if (distance > 9) {
                int edgeTint = (tint & 0x00FFFFFF) | (0x72 << 24);
                double edge = Math.min(0.035, distance * 0.0008);
                Vec3 edgeOffset = faceNormal.scale(edge);
                strip(matrix, consumer, cam, start.add(edgeOffset), end.add(edgeOffset),
                        edgeOffset, edgeTint, u);
            }
        }
    }

    private static void strip(Matrix4f matrix, VertexConsumer consumer, Vec3 cam, Vec3 a, Vec3 b,
                              Vec3 normal, int color, float u) {
        vertex(matrix, consumer, a.subtract(normal).subtract(cam), 0, 0, color);
        vertex(matrix, consumer, a.add(normal).subtract(cam), 0, 1, color);
        vertex(matrix, consumer, b.add(normal).subtract(cam), u, 1, color);
        vertex(matrix, consumer, b.subtract(normal).subtract(cam), u, 0, color);
    }

    private static void vertex(Matrix4f matrix, VertexConsumer consumer, Vec3 point, float u, float v, int color) {
        float x = (float) point.x, y = (float) point.y, z = (float) point.z;
        //?if >=1.21 {
        consumer.addVertex(matrix, x, y, z).setColor(color).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0, 1, 0);
        //?}else{
        /*consumer.vertex(matrix, x, y, z).color((color >>> 16) & 255, (color >>> 8) & 255, color & 255, color >>> 24)
                .uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(0xF000F0).normal(0, 1, 0).endVertex();
        *///?}
    }

    private static void target(Matrix4f matrix, VertexConsumer consumer, Vec3 cam,
                               ChalkTargeting.Target target, BlockPos block, VoxelShape shape) {
        if (shape.isEmpty()) return;
        Vec3 origin = Vec3.atLowerCornerOf(block).subtract(cam);
        Vec3 centre = shape.bounds().getCenter();
        double width = Math.max(0.012, Math.min(0.045, origin.length() * 0.0012));
        Colorf color = !target.valid() ? GRAY : target.snap() == ChalkTargeting.Snap.NONE ? CYAN : GREEN;
        shape.forAllEdges((x1, y1, z1, x2, y2, z2) -> {
            Vec3 a = outlineVertex(origin, centre, x1, y1, z1);
            Vec3 b = outlineVertex(origin, centre, x2, y2, z2);
            stroke(matrix, consumer, a, b, width, color);
        });
        if (target.valid() && target.snap() == ChalkTargeting.Snap.CLOSE) {
            Direction face = target.face();
            Vec3 point = ChalkGeometry.surface(target.point(), face)
                    .add(ChalkGeometry.normal(face).scale(0.03)).subtract(cam);
            diamond(matrix, consumer, point, face, 0.28, width, GREEN);
        }
    }

    private static Vec3 outlineVertex(Vec3 origin, Vec3 centre, double x, double y, double z) {
        // Lift the border clear of the surface without moving it with the crosshair.
        return origin.add(x + (x - centre.x) * 0.024, y + (y - centre.y) * 0.024, z + (z - centre.z) * 0.024);
    }

    private static void diamond(Matrix4f matrix, VertexConsumer consumer, Vec3 p, Direction face, double size,
                                double width, Colorf color) {
        Vec3 u = ChalkGeometry.uVec(face).scale(size);
        Vec3 v = ChalkGeometry.vVec(face).scale(size);
        Vec3 a = p.add(u), b = p.add(v), c = p.subtract(u), d = p.subtract(v);
        stroke(matrix, consumer, a, b, width * 0.68, color);
        stroke(matrix, consumer, b, c, width * 0.68, color);
        stroke(matrix, consumer, c, d, width * 0.68, color);
        stroke(matrix, consumer, d, a, width * 0.68, color);
    }

    private static void stroke(Matrix4f matrix, VertexConsumer consumer, Vec3 a, Vec3 b, double width, Colorf color) {
        Vec3 perpendicular = a.cross(b.subtract(a)).normalize().scale(width);
        for (Vec3 p : new Vec3[]{a.subtract(perpendicular), a.add(perpendicular), b.add(perpendicular), b.subtract(perpendicular)}) {
            Compat.consumerAddVertexColor(consumer, matrix, (float) p.x, (float) p.y, (float) p.z, color);
        }
    }
}
