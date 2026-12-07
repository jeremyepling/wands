//?if = 26.1.2 {
package net.nicguzzo.wands.client.camera;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

import static net.nicguzzo.wands.client.camera.ArchitectsCamera.*;
import static net.nicguzzo.wands.client.camera.CameraBook.*;

public final class CameraOverlay {
    static final int WALNUT = 0xff34241e;
    static final int BRASS = 0xffba9056;
    static final int PAPER = 0xffeddbb4;
    private static String status = "";
    private static long statusAt;

    private CameraOverlay() {}

    static void setStatus(String value) {
        status = value;
        statusAt = now();
    }

    public static boolean render(GuiGraphicsExtractor gui) {
        if (!active() && !selector) return false;
        int w = gui.guiWidth(), h = gui.guiHeight();
        if (active()) {
            drawComparison(gui, w, h);
            drawFrame(gui, w, h);
        }
        if (selector) drawSelector(gui, w, h);
        return active();
    }

    private static void drawComparison(GuiGraphicsExtractor gui, int w, int h) {
        if (comparison == Comparison.LIVE || selected == null) return;
        boolean split = comparison == Comparison.SPLIT;
        int edge = split ? (int) (w * divider) : w;
        gui.enableScissor(0, 0, edge, h);
        boolean drawn = CameraPlates.draw(gui, selected.plate(), 0, 0, w, h, CameraPlates.wantsGrayscale());
        gui.disableScissor();
        if (!drawn) {
            compare(Comparison.LIVE);
            message("Could not read the photographic plate.");
        } else if (split) {
            gui.fill(edge - 1, 4, edge, h - 4, BRASS);
            caption(gui, "Plate", 9, h - 38);
            caption(gui, "Live", edge + 7, h - 38);
        }
    }

    private static void drawFrame(GuiGraphicsExtractor gui, int w, int h) {
        int inset = (int) (12 * (1f - Mth.clamp((now() - raisedAt) / 180f, 0, 1)));
        int side = Math.max(2, inset);
        gui.fill(0, 0, w, side, WALNUT);
        gui.fill(0, h - side, w, h, WALNUT);
        gui.fill(0, side, side, h - side, WALNUT);
        gui.fill(w - side, side, w, h - side, WALNUT);
        for (int x : new int[]{0, w - 18}) {
            gui.fill(x, 0, x + 18, 2, BRASS);
            gui.fill(x, h - 2, x + 18, h, BRASS);
        }
        for (int x : new int[]{0, w - 2}) {
            gui.fill(x, 0, x + 2, 18, BRASS);
            gui.fill(x, h - 18, x + 2, h, BRASS);
        }
        if (comparison == Comparison.LIVE) {
            gui.fill(w / 2 - 4, h / 2, w / 2 + 5, h / 2 + 1, 0x99ffe5ac);
            gui.fill(w / 2, h / 2 - 4, w / 2 + 1, h / 2 + 5, 0x99ffe5ac);
        }
        float turn = (1 - Mth.clamp((now() - lensAt) / 180f, 0, 1)) * 0.65f;
        var icon = CameraPlates.id("textures/item/lens_" + lens.name().toLowerCase(Locale.ROOT) + ".png");
        gui.pose().pushMatrix().translate(15, 15).rotate(turn).translate(-15, -15);
        gui.blit(RenderPipelines.GUI_TEXTURED, icon, 7, 7, 0, 0, 16, 16, 16, 16);
        gui.pose().popMatrix();
        double distance = game().player.getEyePosition().distanceTo(position());
        caption(gui, String.format(Locale.ROOT, "%s%s   %.1f m   Y %.1f", lens.label,
                CameraPlates.limitedLens() ? " (clear fallback)" : "", distance, position().y), 26, 10);
        String mode = flying && comparison == Comparison.LIVE
                ? (mount(currentPose()) == Mount.TRIPOD ? "Tripod" : "Balloon") + " · Use to deploy · Scroll speed"
                : (selected == null ? "" : selected.name() + " · ")
                  + (comparison == Comparison.SPLIT ? "Scroll divider" : comparison == Comparison.PLATE ? "Photographic plate" : "Scroll zoom");
        caption(gui, now() - statusAt < 2200 ? status : mode, 8, h - 25);
        caption(gui, viewKey().getString() + " hold · Plates    " + lensKey().getString() + " · Lens    "
                + net.nicguzzo.wands.client.WandsModClient.wand_menu_km.getTranslatedKeyMessage().getString() + " · Manage", 8, h - 13);
        if (book.transitionMillis > 0) {
            int fade = (int) (140 * (1 - Mth.clamp((now() - viewCutAt) / (float) book.transitionMillis, 0, 1)));
            if (fade > 0) gui.fill(2, 2, w - 2, h - 2, fade << 24 | 0x001c1512);
        }
        float shutter = 1f - Mth.clamp((now() - shutterAt) / 150f, 0, 1);
        if (shutter > 0) {
            int blade = (int) (h * 0.5f * shutter);
            gui.fill(0, 0, w, blade, 0xff1c1512);
            gui.fill(0, h - blade, w, h, 0xff1c1512);
        }
    }

    private static void drawSelector(GuiGraphicsExtractor gui, int w, int h) {
        List<View> views = dimensionViews();
        View focus = book.find(book.selected);
        int index = Math.max(0, views.indexOf(focus));
        int count = Math.min(5, Math.max(1, (w - 14) / 66));
        int start = Mth.clamp(index - count / 2, 0, Math.max(0, views.size() - count));
        int shown = Math.min(count, views.size());
        int x = (w - shown * 66) / 2, y = h - 81;
        if (shown == 0) {
            caption(gui, "No saved cameras here", w / 2 - 50, y + 15);
            return;
        }
        for (int i = 0; i < shown; i++) {
            View view = views.get(start + i);
            boolean available = available(view.pose().position());
            gui.fill(x, y, x + 63, y + 48, view.equals(focus) ? BRASS : WALNUT);
            gui.fill(x + 2, y + 2, x + 61, y + 35, 0xff241a16);
            CameraPlates.thumbnail(gui, view.plate(), x + 3, y + 3, 57, 32);
            gui.fill(x + 3, y + 39, x + 9, y + 45, 0xff000000 | COLORS[view.color()]);
            gui.text(game().font, game().font.plainSubstrByWidth(view.name(), 47), x + 12, y + 38,
                    available ? PAPER : 0xffa79a91, false);
            x += 66;
        }
        caption(gui, "Scroll to select · Release to view", Math.max(8, w / 2 - 75), y - 13);
    }

    static void caption(GuiGraphicsExtractor gui, String text, int x, int y) {
        var font = game().font;
        String clipped = font.plainSubstrByWidth(text, Math.max(0, gui.guiWidth() - x - 5));
        gui.fill(x - 2, y - 1, x + font.width(clipped) + 2, y + 9, 0xbb241914);
        gui.text(font, Component.literal(clipped), x, y, PAPER, false);
    }
}
//?}
