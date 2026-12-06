package net.nicguzzo.wands.client.screens;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.nicguzzo.wands.client.gui.Wdgt;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.compat.RcId;
import net.nicguzzo.wands.paint.PigmentPalette;
import net.nicguzzo.wands.paint.Pigments;
import net.nicguzzo.wands.paint.Pigments.Face;

import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;

/** Face picker inside the Palette menu. Each edit is replayed by the server against its own draft. */
final class PigmentEditor {
    static final int WIDTH = 250, HEIGHT = 176;
    private static final int ROW = 10, STEP = 23, MARGIN = 10;
    private static final int PRIMARY = 0xFFF2EAD9, SECONDARY = 0xFFC3BDB2, SELECTED = 0xFFFFCA74;

    private record Control(int id, int x, int y, int width, String key) {}
    private static final List<Control> CONTROLS = List.of(
            new Control(PigmentPalette.REPLACE, 10, 119, 50, "replace"),
            new Control(PigmentPalette.ADD, 63, 119, 40, "add"),
            new Control(PigmentPalette.REMOVE, 106, 119, 48, "remove"),
            new Control(PigmentPalette.LEFT, 157, 119, 40, "left"),
            new Control(PigmentPalette.RIGHT, 200, 119, 40, "right"),
            new Control(PigmentPalette.SORT, 10, 146, 64, "sort"),
            new Control(PigmentPalette.RESET, 77, 146, 55, "reset"),
            new Control(PigmentPalette.SAVE, 135, 146, 105, "save_copy"));

    private final PigmentPalette draft;
    private final boolean personal;
    private final Font font;
    private final int x, y;
    private final IntConsumer send;

    PigmentEditor(PigmentPalette draft, boolean personal, Font font, int x, int y, IntConsumer send) {
        this.draft = draft;
        this.personal = personal;
        this.font = font;
        this.x = x;
        this.y = y;
        this.send = send;
    }

    private static Component label(String key) { return Compat.translatable("paint.wands.pigment." + key); }

    void draw(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        gui.fill(x, y, x + WIDTH, y + HEIGHT, 0xFF282722);
        gui.fill(x, y, x + WIDTH, y + 2, SELECTED);
        gui.text(font, label(personal ? "personal" : "automatic"), x + MARGIN, y + 9, PRIMARY, false);
        Face source = draft.source();
        var sourceLabel = Compat.literal(draft.name().getString() + "  ·  ").append(blockName(source));
        gui.text(font, sourceLabel, x + MARGIN, y + 23, SECONDARY, false);

        gui.text(font, label("order"), x + MARGIN, y + 42, SECONDARY, false);
        int start = (draft.selected() / ROW) * ROW;
        if (draft.swatches().size() > ROW) {
            button(gui, 181, 36, 26, Compat.literal("<"), start > 0, mouseX, mouseY);
            button(gui, 211, 36, 26, Compat.literal(">"), start + ROW < draft.swatches().size(), mouseX, mouseY);
        }
        int hoverTone = drawRow(gui, draft.swatches(), start, draft.selected(), 55, mouseX, mouseY);
        Component closest = Compat.translatable("paint.wands.pigment.matches_for", blockName(draft.swatches().get(draft.selected())));
        gui.text(font, font.plainSubstrByWidth(closest.getString(), WIDTH - 2 * MARGIN), x + MARGIN, y + 81, SECONDARY, false);
        int hoverMatch = drawRow(gui, draft.alternatives(), 0, draft.candidate(), 94, mouseX, mouseY);

        for (Control c : CONTROLS) {
            Component title = label(c.id == PigmentPalette.SAVE && personal ? "save" : c.key);
            button(gui, c.x, c.y, c.width, title, draft.enabled(c.id), mouseX, mouseY);
        }
        if (!draft.alternatives().isEmpty()) {
            Component next = Compat.translatable("paint.wands.pigment.chosen", blockName(draft.alternatives().get(draft.candidate())));
            gui.text(font, font.plainSubstrByWidth(next.getString(), WIDTH - 2 * MARGIN), x + MARGIN, y + 165, PRIMARY, false);
        }
        if (hoverTone >= 0) tooltip(gui, draft.swatches().get(hoverTone), hoverTone, false, mouseX, mouseY);
        if (hoverMatch >= 0) tooltip(gui, draft.alternatives().get(hoverMatch), hoverMatch, true, mouseX, mouseY);
    }

    private void button(GuiGraphicsExtractor gui, int left, int top, int width, Component text, boolean active, int mx, int my) {
        boolean hover = inside(mx, my, left, top, width, 18);
        gui.fill(x + left, y + top, x + left + width, y + top + 18,
                active ? hover ? 0xFF736549 : 0xFF524C40 : 0xFF37352F);
        gui.text(font, text, x + left + (width - font.width(text)) / 2, y + top + 5,
                active ? PRIMARY : 0xFF848079, false);
    }

    private int drawRow(GuiGraphicsExtractor gui, List<Face> faces, int start, int selected, int top, int mx, int my) {
        int hovered = -1;
        for (int i = start; i < Math.min(faces.size(), start + ROW); i++) {
            int left = MARGIN + (i - start) * STEP;
            boolean hover = inside(mx, my, left, top, 20, 20);
            if (hover) hovered = i;
            gui.fill(x + left, y + top, x + left + 20, y + top + 20, i == selected ? SELECTED
                    : hover ? PRIMARY : 0xFF58544D);
            RcId sprite = RcId.tryParse(faces.get(i).texture());
            RcId image = RcId.fromNamespaceAndPath(sprite.getNamespace(), "textures/" + sprite.getPath() + ".png");
            Compat.blit(gui, image, x + left + 2, y + top + 2, 0, 0, 16, 16, 16, 16);
        }
        return hovered;
    }

    private static Component blockName(Face face) {
        return Compat.translatable(Pigments.state(face).getBlock().getDescriptionId());
    }

    private void tooltip(GuiGraphicsExtractor gui, Face face, int index, boolean match, int mx, int my) {
        Component title = Compat.translatable("paint.wands.pigment." + (match ? "rank" : "slot"), index + 1, blockName(face));
        String properties = face.properties().entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(", "));
        Component side = Compat.literal(face.face().getSerializedName() + (properties.isEmpty() ? "" : " · " + properties));
        Compat.renderComponentTooltip(gui, font, List.of(title, side, Compat.literal(face.texture())), mx, my);
    }

    boolean click(int mx, int my) {
        int start = draft.selected() / ROW * ROW;
        if (draft.swatches().size() > ROW) {
            if (inside(mx, my, 181, 36, 26, 18) && start > 0) return action(PigmentPalette.SELECT + start - ROW);
            if (inside(mx, my, 211, 36, 26, 18) && start + ROW < draft.swatches().size())
                return action(PigmentPalette.SELECT + start + ROW);
        }
        for (int col = 0; col < ROW; col++) {
            int left = MARGIN + col * STEP;
            if (inside(mx, my, left, 55, 20, 20) && start + col < draft.swatches().size())
                return action(PigmentPalette.SELECT + start + col);
            if (inside(mx, my, left, 94, 20, 20) && col < draft.alternatives().size())
                return action(PigmentPalette.CHOOSE + col);
        }
        for (Control c : CONTROLS) {
            if (inside(mx, my, c.x, c.y, c.width, 18)) return action(c.id);
        }
        return true;
    }

    private boolean action(int id) {
        if (draft.enabled(id) && (id == PigmentPalette.SAVE || draft.edit(id))) {
            Wdgt.playClickSound();
            send.accept(id);
        }
        return true;
    }

    private boolean inside(int mx, int my, int left, int top, int w, int h) {
        return mx >= x + left && mx < x + left + w && my >= y + top && my < y + top + h;
    }
}
