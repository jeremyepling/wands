package net.nicguzzo.wands.client.screens;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.nicguzzo.wands.client.gui.Wdgt;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.compat.RcId;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.menues.PaletteMenu;
import net.nicguzzo.wands.paint.PigmentAtlas.Hue;
import net.nicguzzo.wands.paint.PigmentPalette;
import net.nicguzzo.wands.paint.Pigments;
import net.nicguzzo.wands.paint.Pigments.Face;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;

/** Face picker inside the Palette menu. Each edit is replayed by the server against its own draft. */
final class PigmentEditor {
    static final int WIDTH = 250, HEIGHT = 176;
    private static final int ROW = 10, STEP = 23, MARGIN = 10;
    private static final int TILE = 20, ATLAS_TOP = 61, ATLAS_ROW_STEP = 21;
    private static final int HUES_PER_ROW = 5, HUE_WIDTH = 44, HUE_STEP = 46;
    private static final int BUTTON_HEIGHT = 18;
    private static final int PRIMARY = 0xFFF2EAD9, SECONDARY = 0xFFC3BDB2, SELECTED = 0xFFFFCA74;

    private record Control(int id, int x, int y, int width, String key) {}
    private static final Control PREVIEW = new Control(PaletteMenu.PREVIEW_WALL, 140, 158, 100, "preview_wall");
    private static final Control BROWSE = new Control(PigmentPalette.ATLAS_OPEN, 160, 4, 80, "atlas.browse");
    private static final List<Control> ATLAS_NAVIGATION = List.of(
            new Control(PigmentPalette.ATLAS_BACK, 10, 151, 50, "atlas.back"),
            new Control(PigmentPalette.ATLAS_PREV, 109, 151, 38, "atlas.prev"),
            new Control(PigmentPalette.ATLAS_NEXT, 203, 151, 37, "atlas.next"));
    private static final List<Control> HUE_CONTROLS = Arrays.stream(Hue.values())
            .map(hue -> new Control(PigmentPalette.ATLAS_HUE + hue.ordinal(),
                    MARGIN + hue.ordinal() % HUES_PER_ROW * HUE_STEP,
                    21 + hue.ordinal() / HUES_PER_ROW * 19,
                    HUE_WIDTH, "atlas.hue." + hue.name().toLowerCase(Locale.ROOT)))
            .toList();
    private static final List<Control> CONTROLS = List.of(
            new Control(PigmentPalette.REPLACE, 10, 119, 50, "replace"),
            new Control(PigmentPalette.ADD, 63, 119, 40, "add"),
            new Control(PigmentPalette.REMOVE, 106, 119, 48, "remove"),
            new Control(PigmentPalette.LEFT, 157, 119, 40, "left"),
            new Control(PigmentPalette.RIGHT, 200, 119, 40, "right"),
            new Control(PigmentPalette.SORT, 10, 139, 64, "sort"),
            new Control(PigmentPalette.RESET, 77, 139, 55, "reset"),
            new Control(PigmentPalette.SAVE, 135, 139, 105, "save_copy"));

    private final PaletteMenu menu;
    private final PigmentPalette draft;
    private final boolean personal;
    private final Font font;
    private final int x, y;
    private final IntConsumer send;

    PigmentEditor(PaletteMenu menu, Font font, int x, int y, IntConsumer send) {
        this.menu = menu;
        this.draft = menu.pigments;
        this.personal = !PaletteItem.getId(menu.palette).isEmpty();
        this.font = font;
        this.x = x;
        this.y = y;
        this.send = send;
    }

    private static Component label(String key) { return Compat.translatable("paint.wands.pigment." + key); }

    void draw(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        gui.fill(x, y, x + WIDTH, y + HEIGHT, 0xFF282722);
        gui.fill(x, y, x + WIDTH, y + 2, SELECTED);
        if (menu.picking()) {
            drawPicker(gui, mouseX, mouseY);
            return;
        }
        if (draft.atlasOpen()) {
            drawAtlas(gui, mouseX, mouseY);
            return;
        }
        Component activePalette = label(!personal && !menu.previewDraft().isEmpty() ? "unsaved"
                : menu.inspecting() ? "inspecting" : personal ? "personal" : "automatic");
        if (menu.brushEditor()) button(gui, 10, 4, 144, activePalette.copy().append("  ▾"), true, mouseX, mouseY);
        else gui.text(font, activePalette, x + MARGIN, y + 9, PRIMARY, false);
        drawControl(gui, BROWSE, mouseX, mouseY);
        Face source = draft.source();
        var sourceLabel = Compat.literal(draft.name().getString() + "  ·  ").append(blockName(source));
        gui.text(font, sourceLabel, x + MARGIN, y + 23, SECONDARY, false);

        if (menu.textureControls()) {
            gui.text(font, Compat.translatable("paint.wands.pigment.texture_count", menu.textureSwatches().size()),
                    x + MARGIN + 10, y + 42, SECONDARY, false);
            gui.fill(x + MARGIN, y + 46, x + MARGIN + 7, y + 48, SELECTED);
            button(gui, 133, 36, 20, Compat.literal("−"), menu.editorEnabled(PaletteMenu.WINDOW_LESS), mouseX, mouseY);
            button(gui, 157, 36, 22, Compat.literal("+"), menu.editorEnabled(PaletteMenu.WINDOW_MORE), mouseX, mouseY);
        } else gui.text(font, label("order"), x + MARGIN, y + 42, SECONDARY, false);
        int start = (draft.selected() / ROW) * ROW;
        if (draft.swatches().size() > ROW) {
            button(gui, 181, 36, 26, Compat.literal("<"), start > 0, mouseX, mouseY);
            button(gui, 211, 36, 26, Compat.literal(">"), start + ROW < draft.swatches().size(), mouseX, mouseY);
        }
        int hoverTone = drawRow(gui, draft.swatches(), start, draft.selected(), 55, mouseX, mouseY);
        for (int i = start; i < Math.min(start + ROW, draft.swatches().size()); i++) {
            int count = menu.availableCount(i);
            if (count < 0) continue;
            int left = x + MARGIN + (i - start) * STEP + TILE - 8;
            int top = y + 55 + TILE - 8;
            gui.fill(left, top, left + 8, top + 8, count > 0 ? 0xFF265B38 : 0xFF802D29);
            gui.fill(left + 1, top + 3, left + 7, top + 5, PRIMARY);
            if (count > 0) gui.fill(left + 3, top + 1, left + 5, top + 7, PRIMARY);
        }
        if (menu.textureControls()) {
            for (int i = start; i < Math.min(start + ROW, draft.swatches().size()); i++) {
                if (!menu.textureSwatches().contains(draft.swatches().get(i))) continue;
                int left = x + MARGIN + (i - start) * STEP;
                gui.fill(left, y + 76, left + TILE, y + 78, SELECTED);
            }
        }
        Component closest = Compat.translatable("paint.wands.pigment.matches_for", blockName(draft.swatches().get(draft.selected())));
        gui.text(font, font.plainSubstrByWidth(closest.getString(), WIDTH - 2 * MARGIN), x + MARGIN, y + 81, SECONDARY, false);
        int hoverMatch = drawRow(gui, draft.alternatives(), 0, draft.candidate(), 94, mouseX, mouseY);

        for (Control c : CONTROLS) {
            Component title = label(c.id == PigmentPalette.SAVE && personal ? "save" : c.key);
            button(gui, c.x, c.y, c.width, title, draft.enabled(c.id), mouseX, mouseY);
        }
        if (menu.wallEditor()) button(gui, PREVIEW.x, PREVIEW.y, PREVIEW.width, label(PREVIEW.key), true, mouseX, mouseY);
        if (!draft.alternatives().isEmpty()) {
            Component next = Compat.translatable("paint.wands.pigment.chosen", blockName(draft.alternatives().get(draft.candidate())));
            gui.text(font, font.plainSubstrByWidth(next.getString(), menu.wallEditor() ? PREVIEW.x - 2 * MARGIN : WIDTH - 2 * MARGIN), x + MARGIN, y + 165, PRIMARY, false);
        }
        if (hoverTone >= 0) indexedTooltip(gui, draft.swatches().get(hoverTone), hoverTone, "slot", mouseX, mouseY);
        if (hoverMatch >= 0) indexedTooltip(gui, draft.alternatives().get(hoverMatch), hoverMatch, "rank", mouseX, mouseY);
    }

    private void drawPicker(GuiGraphicsExtractor gui, int mx, int my) {
        gui.text(font, label("choose_palette"), x + MARGIN, y + 9, PRIMARY, false);
        if (draft == null) gui.text(font, label("aim_to_edit"), x + MARGIN, y + 17, SECONDARY, false);
        var rows = menu.visibleChoices();
        for (int i = 0; i < rows.size(); i++) {
            var choice = rows.get(i);
            int top = 26 + i * 20;
            String title = choice.id().isEmpty() ? label("automatic").getString() : choice.name();
            boolean hover = inside(mx, my, MARGIN, top, 230, BUTTON_HEIGHT);
            gui.fill(x + MARGIN, y + top, x + 240, y + top + BUTTON_HEIGHT, hover ? 0xFF736549 : 0xFF524C40);
            gui.text(font, font.plainSubstrByWidth(title, 172), x + 15, y + top + 5, PRIMARY, false);
            for (int j = 0; j < choice.textures().size(); j++) {
                RcId sprite = RcId.tryParse(choice.textures().get(j));
                if (sprite == null) continue;
                RcId image = RcId.fromNamespaceAndPath(sprite.getNamespace(), "textures/" + sprite.getPath() + ".png");
                Compat.blit(gui, image, x + 188 + 17 * j, y + top + 1, 0, 0, 16, 16, 16, 16);
            }
            if (draft != null && !menu.inspecting() && choice.id().equals(PaletteItem.getId(menu.palette)))
                gui.fill(x + MARGIN, y + top, x + MARGIN + 2, y + top + BUTTON_HEIGHT, SELECTED);
        }
        button(gui, 10, 151, 50, label("atlas.back"), menu.editorEnabled(PaletteMenu.PICKER_BACK), mx, my);
        button(gui, 109, 151, 38, label("atlas.prev"), menu.editorEnabled(PaletteMenu.PICKER_PREV), mx, my);
        button(gui, 203, 151, 37, label("atlas.next"), menu.editorEnabled(PaletteMenu.PICKER_NEXT), mx, my);
        Component page = Compat.translatable("paint.wands.pigment.atlas.page", menu.page() + 1, menu.pages());
        gui.text(font, page, x + 175 - font.width(page) / 2, y + 156, SECONDARY, false);
    }

    private void drawAtlas(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        var side = label("atlas.face." + draft.source().face().getSerializedName());
        var title = Compat.translatable("paint.wands.pigment.atlas.title", side);
        gui.text(font, title, x + MARGIN, y + 8, PRIMARY, false);
        Component order = label("atlas.order");
        gui.text(font, order, x + WIDTH - MARGIN - font.width(order), y + 8, SECONDARY, false);
        for (Control control : HUE_CONTROLS) {
            drawControl(gui, control, mouseX, mouseY);
            if (control.id == PigmentPalette.ATLAS_HUE + draft.atlasHue().ordinal()) {
                int underline = y + control.y + BUTTON_HEIGHT - 2;
                gui.fill(x + control.x, underline, x + control.x + control.width, underline + 2, SELECTED);
            }
        }

        List<Face> faces = draft.atlasFaces();
        Face current = Pigments.pickerFace(draft.swatches().get(draft.selected()));
        int selected = current == null ? -1 : faces.indexOf(current);
        int hovered = -1;
        for (int start = 0; start < faces.size(); start += ROW) {
            int face = drawRow(gui, faces, start, selected, atlasRowTop(start), mouseX, mouseY);
            if (face >= 0) hovered = face;
        }
        for (Control control : ATLAS_NAVIGATION) drawControl(gui, control, mouseX, mouseY);
        Component page = Compat.translatable("paint.wands.pigment.atlas.page", draft.atlasPage() + 1, draft.atlasPages());
        gui.text(font, page, x + 175 - font.width(page) / 2, y + 156, SECONDARY, false);
        if (hovered >= 0) {
            Face face = faces.get(hovered);
            tooltip(gui, face, blockName(face), mouseX, mouseY);
        }
    }

    private static int atlasRowTop(int index) {
        return ATLAS_TOP + (index / ROW) * ATLAS_ROW_STEP;
    }

    private void drawControl(GuiGraphicsExtractor gui, Control control, int mx, int my) {
        button(gui, control.x, control.y, control.width, label(control.key), draft.enabled(control.id), mx, my);
    }

    private void button(GuiGraphicsExtractor gui, int left, int top, int width, Component text, boolean active, int mx, int my) {
        boolean hover = inside(mx, my, left, top, width, BUTTON_HEIGHT);
        gui.fill(x + left, y + top, x + left + width, y + top + BUTTON_HEIGHT,
                active ? hover ? 0xFF736549 : 0xFF524C40 : 0xFF37352F);
        gui.text(font, text, x + left + (width - font.width(text)) / 2, y + top + 5,
                active ? PRIMARY : 0xFF848079, false);
    }

    private int drawRow(GuiGraphicsExtractor gui, List<Face> faces, int start, int selected, int top, int mx, int my) {
        int hovered = -1;
        for (int i = start; i < Math.min(faces.size(), start + ROW); i++) {
            int left = MARGIN + (i - start) * STEP;
            boolean hover = inside(mx, my, left, top, TILE, TILE);
            if (hover) hovered = i;
            gui.fill(x + left, y + top, x + left + TILE, y + top + TILE, i == selected ? SELECTED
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

    private void indexedTooltip(GuiGraphicsExtractor gui, Face face, int index, String key, int mx, int my) {
        var title = Compat.translatable("paint.wands.pigment." + key, index + 1, blockName(face));
        int count = key.equals("slot") ? menu.availableCount(index) : -1;
        if (count == 0) title.append(" · ").append(label("missing_stock"));
        if (count > 0) title.append(" · ").append(Compat.translatable("paint.wands.pigment.available_stock",
                count == PaletteMenu.STOCK_LIMIT ? count + "+" : Integer.toString(count)));
        tooltip(gui, face, title, mx, my);
    }

    private void tooltip(GuiGraphicsExtractor gui, Face face, Component title, int mx, int my) {
        String properties = face.properties().entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(", "));
        Component side = Compat.literal(face.face().getSerializedName() + (properties.isEmpty() ? "" : " · " + properties));
        Compat.renderComponentTooltip(gui, font, List.of(title, side, Compat.literal(face.texture())), mx, my);
    }

    boolean click(int mx, int my) {
        if (menu.picking()) {
            for (int i = 0; i < menu.visibleChoices().size(); i++)
                if (inside(mx, my, MARGIN, 26 + i * 20, 230, BUTTON_HEIGHT)) return action(PaletteMenu.PICKER_ROW + i);
            if (inside(mx, my, 10, 151, 50, BUTTON_HEIGHT)) return action(PaletteMenu.PICKER_BACK);
            if (inside(mx, my, 109, 151, 38, BUTTON_HEIGHT)) return action(PaletteMenu.PICKER_PREV);
            if (inside(mx, my, 203, 151, 37, BUTTON_HEIGHT)) return action(PaletteMenu.PICKER_NEXT);
            return true;
        }
        if (draft.atlasOpen()) return clickAtlas(mx, my);
        if (menu.brushEditor() && inside(mx, my, 10, 4, 144, BUTTON_HEIGHT)) return action(PaletteMenu.PICKER_OPEN);
        if (menu.textureControls()) {
            if (inside(mx, my, 133, 36, 20, BUTTON_HEIGHT)) return action(PaletteMenu.WINDOW_LESS);
            if (inside(mx, my, 157, 36, 22, BUTTON_HEIGHT)) return action(PaletteMenu.WINDOW_MORE);
        }
        if (menu.wallEditor() && inside(mx, my, PREVIEW)) return action(PREVIEW.id);
        if (inside(mx, my, BROWSE)) return action(BROWSE.id);
        int start = draft.selected() / ROW * ROW;
        if (draft.swatches().size() > ROW) {
            if (inside(mx, my, 181, 36, 26, 18) && start > 0) return action(PigmentPalette.SELECT + start - ROW);
            if (inside(mx, my, 211, 36, 26, 18) && start + ROW < draft.swatches().size())
                return action(PigmentPalette.SELECT + start + ROW);
        }
        for (int col = 0; col < ROW; col++) {
            int left = MARGIN + col * STEP;
            if (inside(mx, my, left, 55, TILE, TILE) && start + col < draft.swatches().size())
                return action(PigmentPalette.SELECT + start + col);
            if (inside(mx, my, left, 94, TILE, TILE) && col < draft.alternatives().size())
                return action(PigmentPalette.CHOOSE + col);
        }
        for (Control c : CONTROLS) {
            if (inside(mx, my, c)) return action(c.id);
        }
        return true;
    }

    private boolean clickAtlas(int mx, int my) {
        for (Control control : HUE_CONTROLS) {
            if (inside(mx, my, control)) return action(control.id);
        }
        for (Control control : ATLAS_NAVIGATION) {
            if (inside(mx, my, control)) return action(control.id);
        }
        int size = draft.atlasFaces().size();
        for (int i = 0; i < size; i++) {
            int left = MARGIN + (i % ROW) * STEP;
            if (inside(mx, my, left, atlasRowTop(i), TILE, TILE)) return action(PigmentPalette.ATLAS_PICK + i);
        }
        return true;
    }

    private boolean action(int id) {
        if (menu.editorAction(menu.playerInventory.player, id)) {
            Wdgt.playClickSound();
            send.accept(id);
        }
        return true;
    }

    private boolean inside(int mx, int my, int left, int top, int w, int h) {
        return mx >= x + left && mx < x + left + w && my >= y + top && my < y + top + h;
    }

    private boolean inside(int mx, int my, Control control) {
        return inside(mx, my, control.x, control.y, control.width, BUTTON_HEIGHT);
    }
}
