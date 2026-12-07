package net.nicguzzo.wands.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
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
                    if (Math.abs(drawing.first().getY() - cam.y) > VIEW_RADIUS
                            || !drawing.nearby(cam.x, cam.z, VIEW_RADIUS)) continue;
                    for (int edge = 0; edge < drawing.edgeCount(); edge++) {
                        boolean erasing = erase != null && erase.drawing() == i && erase.edge() == edge;
                        boolean building = build != null && build.drawing() == drawing && (build.fill() || build.edge() == edge);
                        boolean extruding = extrude != null && extrude.drawing() == i && extrude.edge() == edge;
                        Vec3 a = ChalkGeometry.surface(drawing.points().get(edge));
                        Vec3 b = ChalkGeometry.surface(drawing.edgeEnd(edge));
                        int tint = 0xCE000000 | drawing.edgeColor(edge).pigment();
                        line(matrix, consumer, cam, a, b, tint, false, 0, 1);
                        boolean raised = (building && build.hit().getLocation().y > a.y + 0.6)
                                || (extruding && extrudeRaised);
                        if (raised) {
                            a = a.add(0, 1, 0);
                            b = b.add(0, 1, 0);
                            line(matrix, consumer, cam, a, b, tint, false, 0, 1);
                        }
                        if (building || erasing || extruding) {
                            int highlight = building ? SELECTED : erasing ? ERASE : EXTRUDE;
                            rails(matrix, consumer, cam, a, b, highlight, 0.15, false);
                            if (extruding && locked) rails(matrix, consumer, cam, a, b, highlight, 0.27, true);
                        }
                    }
                    if (editing) {
                        for (BlockPos p : drawing.points()) {
                            Vec3 at = ChalkGeometry.surface(p).add(0, 0.004, 0);
                            if (at.distanceToSqr(cam) <= VIEW_RADIUS * VIEW_RADIUS) {
                                strip(matrix, consumer, cam, at.add(-0.105, 0, 0), at.add(0.105, 0, 0),
                                        new Vec3(0, 0, 0.036), WHITE, 1);
                                strip(matrix, consumer, cam, at.add(0, 0.001, -0.105), at.add(0, 0.001, 0.105),
                                        new Vec3(0.036, 0, 0), WHITE, 1);
                            }
                        }
                    }
                }
                if (active != null && target != null && target.valid()) {
                    line(matrix, consumer, cam, ChalkGeometry.surface(active.last()),
                            ChalkGeometry.surface(target.point()), preview, true, 0.009, 1);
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
                              int tint, double spacing, boolean dashed) {
        Vec3 direction = b.subtract(a).normalize();
        Vec3 offset = new Vec3(-direction.z, 0, direction.x).scale(spacing);
        line(matrix, consumer, cam, a.add(offset), b.add(offset), tint, dashed, 0.014, 0.48);
        line(matrix, consumer, cam, a.subtract(offset), b.subtract(offset), tint, dashed, 0.014, 0.48);
    }

    private static void line(Matrix4f matrix, VertexConsumer consumer, Vec3 cam, Vec3 a, Vec3 b,
                             int tint, boolean dashed, double raise, double widthScale) {
        Vec3 nearest = ChalkGeometry.nearest(cam, a, b);
        double distance = nearest.distanceTo(cam);
        if (distance > VIEW_RADIUS) return;
        Vec3 delta = b.subtract(a);
        double length = delta.length();
        if (length < 1.0e-6) return;
        Vec3 dir = delta.scale(1 / length);
        Vec3 flat = new Vec3(-dir.z, 0, dir.x);
        double width = Math.max(0.042, Math.min(0.071, distance * 0.0016)) * widthScale;
        Vec3 normal = flat.scale(width);
        double cycle = dashed ? 0.72 : 2;
        double markLength = dashed ? 0.45 : 2;
        a = a.add(0, raise, 0);
        for (double t = 0; t < length; t += cycle) {
            double next = Math.min(t + markLength, length);
            Vec3 start = a.add(dir.scale(t)), end = a.add(dir.scale(next));
            if (ChalkGeometry.nearest(cam, start, end).distanceToSqr(cam) > VIEW_RADIUS * VIEW_RADIUS) continue;
            float u = (float) ((next - t) / markLength);
            strip(matrix, consumer, cam, start, end, normal, tint, u);
            // A low, dim edge keeps a nearly edge-on ground stroke readable at long range.
            if (distance > 9) {
                int edgeTint = (tint & 0x00FFFFFF) | (0x72 << 24);
                double edge = Math.min(0.035, distance * 0.0008);
                strip(matrix, consumer, cam, start.add(0, edge, 0), end.add(0, edge, 0),
                        new Vec3(0, edge, 0), edgeTint, u);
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
            Vec3 point = ChalkGeometry.surface(target.point()).add(0, 0.03, 0).subtract(cam);
            diamond(matrix, consumer, point, 0.28, width, GREEN);
        }
    }

    private static Vec3 outlineVertex(Vec3 origin, Vec3 centre, double x, double y, double z) {
        // Lift the border clear of the surface without moving it with the crosshair.
        return origin.add(x + (x - centre.x) * 0.024, y + (y - centre.y) * 0.024, z + (z - centre.z) * 0.024);
    }

    private static void diamond(Matrix4f matrix, VertexConsumer consumer, Vec3 p, double size,
                                double width, Colorf color) {
        Vec3 a = p.add(size, 0, 0), b = p.add(0, 0, size), c = p.add(-size, 0, 0), d = p.add(0, 0, -size);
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
