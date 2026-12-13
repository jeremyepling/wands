//?if = 26.1.2 {
package net.nicguzzo.wands.client.camera;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static net.nicguzzo.wands.client.camera.ArchitectsCamera.*;
import static net.nicguzzo.wands.client.camera.CameraBook.*;

public final class CameraMountRender {
    private static final int[][] FACES = {{0, 1, 2, 3}, {5, 4, 7, 6}, {4, 0, 3, 7}, {1, 5, 6, 2}, {3, 2, 6, 7}, {4, 5, 1, 0}};
    private static final int[][] NORMALS = {{0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
    private static final int WOOD = 0, BRASS = 1, BELLOWS = 2, GLASS = 3, CANVAS = 4, ROPE = 5, FLAG = 6;
    private static final int WHITE = 0xffffffff;

    private CameraMountRender() {}

    public static void render(PoseStack matrices, MultiBufferSource.BufferSource buffers, Vec3 eye) {
        if (book == null || book.visibility == Visibility.HIDDEN || CameraPlates.capturing()
                || comparison != Comparison.LIVE || (book.visibility == Visibility.TOOLS && !active()
                && (game().player == null || !(game().player.getMainHandItem().getItem() instanceof net.nicguzzo.wands.items.ArchitectsCameraItem)))) return;

        var layer = RenderTypes.entityCutout(CameraPlates.id("textures/entity/architects_camera.png"));
        boolean submitted = false;
        for (View view : dimensionViews()) {
            Vec3 point = view.pose().position();
            if (eye.distanceToSqr(point) > 96 * 96 || eye.distanceToSqr(point) < 1.4
                    || active() && selected != null && selected.id().equals(view.id()) && !flying
                    || !game().level.hasChunkAt(BlockPos.containing(point))) continue;
            int light = LevelRenderer.getLightCoords(game().level, BlockPos.containing(point));
            float animation = view.id().equals(deployed) ? Mth.clamp((now() - deployedAt) / 350f, 0.12f, 1) : 1;
            matrices.pushPose();
            matrices.translate(point.x - eye.x, point.y - eye.y, point.z - eye.z);
            matrices.mulPose(Axis.YP.rotationDegrees(-view.pose().yaw()));
            matrices.translate(0, -0.13, -0.32);
            VertexConsumer out = buffers.getBuffer(layer);
            if (view.mount() == Mount.BALLOON) {
                float wave = (float) Math.sin((now() % 4000L) * Math.PI / 2000);
                matrices.translate(0, wave * 0.09, 0);
                matrices.mulPose(Axis.ZP.rotationDegrees(wave * 5));
                balloon(matrices, out, light, animation);
            } else {
                double floor = groundY(view.pose());
                float height = Double.isFinite(floor) ? Mth.clamp((float) (point.y - 0.13 - floor), 0.12f, 2.3f) : 1;
                tripod(matrices, out, light, height, animation);
            }
            matrices.pushPose();
            matrices.mulPose(Axis.XP.rotationDegrees(view.pose().pitch()));
            camera(matrices, out, light, 0xff000000 | COLORS[view.color()]);
            matrices.popPose();
            matrices.popPose();
            submitted = true;
        }
        if (submitted) buffers.endBatch(layer);
    }

    private static void camera(PoseStack m, VertexConsumer out, int light, int flag) {
        box(m, out, -.25f, -.18f, -.18f, .25f, .18f, -.06f, WOOD, WHITE, light);
        box(m, out, -.22f, -.14f, -.06f, .22f, .14f, .16f, BELLOWS, WHITE, light);
        for (int i = 0; i < 4; i++) {
            float z = i * .055f - .048f;
            box(m, out, -.24f, -.16f, z, .24f, .16f, z + .025f, BELLOWS, 0xffb6857b, light);
        }
        box(m, out, -.24f, -.17f, .16f, .24f, .17f, .22f, WOOD, WHITE, light);
        box(m, out, -.126f, -.118f, .22f, .126f, .118f, .32f, BRASS, WHITE, light);
        box(m, out, -.156f, -.146f, .29f, .156f, .146f, .34f, BRASS, WHITE, light);
        box(m, out, -.108f, -.10f, .34f, .108f, .10f, .348f, GLASS, WHITE, light);
        box(m, out, -.235f, .12f, .218f, -.17f, .166f, .229f, BRASS, WHITE, light);
        box(m, out, .17f, -.166f, .218f, .235f, -.12f, .229f, BRASS, WHITE, light);
        rod(m, out, new Vector3f(.23f, .08f, -.12f), new Vector3f(.35f, .28f, -.12f), .013f, WOOD, light);
        box(m, out, .34f, .17f, -.135f, .54f, .29f, -.1f, FLAG, flag, light);
    }

    private static void tripod(PoseStack m, VertexConsumer out, int light, float height, float opening) {
        box(m, out, -.21f, -.23f, -.17f, .21f, -.17f, .19f, WOOD, WHITE, light);
        float spread = Math.min(.48f, height * .55f) * opening;
        for (int i = 0; i < 3; i++) {
            double angle = i * Math.TAU / 3;
            float dx = (float) Math.sin(angle), dz = (float) Math.cos(angle);
            rod(m, out, new Vector3f(dx * .11f, -.20f, dz * .11f),
                    new Vector3f(dx * spread, -Math.max(.24f, height), dz * spread), .035f, WOOD, light);
        }
        box(m, out, -.12f, -.27f, -.12f, .12f, -.23f, .12f, BRASS, WHITE, light);
    }

    private static void balloon(PoseStack m, VertexConsumer out, int light, float opening) {
        m.pushPose();
        m.scale(opening, opening, opening);
        box(m, out, -.34f, .59f, -.29f, .34f, 1.06f, .29f, CANVAS, WHITE, light);
        box(m, out, -.27f, 1.06f, -.22f, .27f, 1.15f, .22f, CANVAS, WHITE, light);
        box(m, out, -.24f, .47f, -.2f, .24f, .59f, .2f, CANVAS, 0xffd5ba92, light);
        for (int x : new int[]{-1, 1}) {
            for (int z : new int[]{-1, 1}) {
                rod(m, out, new Vector3f(x * .23f, .13f, z * .16f), new Vector3f(x * .29f, .64f, z * .24f),
                        .012f, ROPE, light);
            }
        }
        m.popPose();
    }

    private static void rod(PoseStack m, VertexConsumer out, Vector3f from, Vector3f to, float r, int tile, int light) {
        Vector3f axis = new Vector3f(to).sub(from);
        float length = axis.length();
        m.pushPose();
        m.translate(from.x, from.y, from.z);
        m.mulPose(new Quaternionf().rotationTo(0, 1, 0, axis.x / length, axis.y / length, axis.z / length));
        box(m, out, -r, 0, -r, r, length, r, tile, WHITE, light);
        m.popPose();
    }

    private static void box(PoseStack m, VertexConsumer out, float x0, float y0, float z0, float x1, float y1, float z1,
                            int tile, int color, int light) {
        float[][] p = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0},
                {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
        var transform = m.last();
        for (int face = 0; face < FACES.length; face++) {
            int[] n = NORMALS[face];
            for (int index = 3; index >= 0; index--) {
                var v = p[FACES[face][index]];
                float u = (tile * 16 + ((index == 1 || index == 2) ? 15.5f : .5f)) / 128;
                float t = (index < 2 ? 15.5f : .5f) / 16;
                out.addVertex(transform, v[0], v[1], v[2]).setColor(color).setUv(u, t)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(transform, n[0], n[1], n[2]);
            }
        }
    }
}
//?}
