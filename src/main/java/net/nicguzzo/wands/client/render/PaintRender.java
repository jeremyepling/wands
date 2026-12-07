package net.nicguzzo.wands.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.client.PaintClient;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.paint.PaintSelection;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.utils.Colorf;
import org.joml.Matrix4f;

import java.util.HashSet;
import java.util.List;

final class PaintRender {
    private static final Colorf TARGET = new Colorf(1f, .83f, .42f, .85f);
    private static final Colorf LOCKED = new Colorf(.42f, .95f, .79f, .95f);
    private static PaintSelection outlined;
    private static List<Edge> edges = List.of();

    private record Edge(BlockPos cell, Direction outer, Direction along) {}
    private PaintRender() {}

    static void render(Minecraft client, PoseStack pose) {
        PaintSelection selection = PaintClient.selection();
        if (selection == null) {
            outlined = null;
            edges = List.of();
            return;
        }
        //?if >=26.2 {
        /*var camera = client.gameRenderer.mainCamera();
        *///?}else{
        var camera = client.gameRenderer.getMainCamera();
        //?}
        if (!camera.isInitialized()) return;
        boolean drawBoundary = !PaintClient.locked() || PaintClient.changes().isEmpty();
        if (drawBoundary && outlined != selection) {
            var cells = new HashSet<>(selection.cells());
            var border = new java.util.ArrayList<Edge>();
            Direction face = selection.face();
            Direction u = face.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
            Direction v = face.getAxis() == Direction.Axis.Y ? Direction.SOUTH : Direction.UP;
            for (BlockPos cell : selection.cells()) {
                for (Direction outer : Direction.values()) {
                    if (outer.getAxis() != face.getAxis() && !cells.contains(cell.relative(outer))) {
                        border.add(new Edge(cell, outer, outer.getAxis() == u.getAxis() ? v : u));
                    }
                }
            }
            edges = List.copyOf(border);
            outlined = selection;
        }

        var origin = selection.anchor();
        var face = selection.face();
        var eye = Compat.getCameraPosition(camera);
        pose.pushPose();
        pose.translate(origin.getX() - eye.x + face.getStepX() * .008,
                origin.getY() - eye.y + face.getStepY() * .008,
                origin.getZ() - eye.z + face.getStepZ() * .008);
        var changes = PaintClient.changes();
        float shade = switch (face) {
            case UP -> 1.0f;
            case DOWN -> 0.5f;
            case NORTH, SOUTH -> 0.8f;
            case EAST, WEST -> 0.6f;
        };
        if (!changes.isEmpty()) ClientRender.submitGeometry(pose, 1, (matrices, vertices) -> {
            for (var entry : changes.entrySet()) {
                BlockPos cell = entry.getKey();
                RenderUtils.random.setSeed(cell.asLong());
                boolean attachment = cell.get(face.getAxis()) != origin.get(face.getAxis());
                BlockPos exterior = attachment ? cell : cell.relative(face);
                int sky = client.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, exterior);
                int block = client.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, exterior);
                if (attachment) block = Math.max(block, entry.getValue().getLightEmission());
                int light = sky << 20 | block << 4;
                RenderUtils.renderFace(matrices, vertices, entry.getValue(), cell.getX() - origin.getX(),
                        cell.getY() - origin.getY(), cell.getZ() - origin.getZ(), face, light, shade, cell);
            }
        });
        Colorf color = PaintClient.locked() || PaintClient.showingRemembered() ? LOCKED : TARGET;
        boolean rectangle = !PaintClient.showingRemembered() && PaintService.rectangle(client.player.getMainHandItem());
        List<Edge> boundary = edges;
        if (drawBoundary) ClientRender.submitGeometry(pose, 0, (matrices, vertices) -> {
            if (rectangle) drawRectangle(matrices.last().pose(), vertices, selection, color);
            for (var edge : boundary) drawEdge(matrices.last().pose(), vertices, origin, face, edge, color);
        });
        pose.popPose();
    }

    private static void drawRectangle(Matrix4f matrix, VertexConsumer vertices, PaintSelection selection, Colorf color) {
        BlockPos delta = selection.end().subtract(selection.anchor());
        Direction face = selection.face();
        float x1 = Math.min(0, delta.getX()), x2 = Math.max(0, delta.getX()) + 1;
        float y1 = Math.min(0, delta.getY()), y2 = Math.max(0, delta.getY()) + 1;
        float z1 = Math.min(0, delta.getZ()), z2 = Math.max(0, delta.getZ()) + 1;
        switch (face.getAxis()) {
            case X -> x1 = x2 = face.getStepX() > 0 ? 1 : 0;
            case Y -> y1 = y2 = face.getStepY() > 0 ? 1 : 0;
            case Z -> z1 = z2 = face.getStepZ() > 0 ? 1 : 0;
        }
        RenderUtils.preview_block(matrix, vertices, x1, y1, z1, x2, y2, z2, color, false);
    }

    private static Vec3 offset(Direction direction, double amount) {
        return new Vec3(direction.getStepX() * amount, direction.getStepY() * amount, direction.getStepZ() * amount);
    }

    private static void drawEdge(Matrix4f matrix, VertexConsumer vertices, BlockPos origin, Direction face, Edge edge, Colorf color) {
        Vec3 centre = Vec3.atCenterOf(edge.cell().subtract(origin)).add(offset(face, .505)).add(offset(edge.outer(), .5));
        Vec3 a = centre.subtract(offset(edge.along(), .5)), b = centre.add(offset(edge.along(), .5));
        Vec3 inward = offset(edge.outer(), -.045);
        // Maintain the front-face winding for walls, ceilings and floors.
        if (b.subtract(a).cross(inward).dot(offset(face, 1)) < 0) {
            Vec3 swap = a; a = b; b = swap;
        }
        vertex(matrix, vertices, a, color);
        vertex(matrix, vertices, b, color);
        vertex(matrix, vertices, b.add(inward), color);
        vertex(matrix, vertices, a.add(inward), color);
    }

    private static void vertex(Matrix4f matrix, VertexConsumer vertices, Vec3 point, Colorf color) {
        Compat.consumerAddVertexColor(vertices, matrix, (float) point.x, (float) point.y, (float) point.z, color);
    }
}
