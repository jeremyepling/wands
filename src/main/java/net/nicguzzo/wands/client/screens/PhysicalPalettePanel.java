package net.nicguzzo.wands.client.screens;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.compat.RcId;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.items.PaletteItem.PaletteMode;
import net.nicguzzo.wands.menues.PaletteMenu;
import net.nicguzzo.wands.menues.PhysicalPaletteEditor;
import net.nicguzzo.wands.paint.Pigments;
import static net.nicguzzo.wands.menues.PhysicalPaletteEditor.*;

final class PhysicalPalettePanel {
    static final int WIDTH = 268, HEIGHT = 226;
    private static final int SWATCHES_PER_PAGE = 10;
    private static final int DROPDOWN_TOP = 23, DROPDOWN_HEIGHT = 16, OPTION_TOP = 41, OPTION_HEIGHT = 17;
    private record Hit(int x, int y, int w, int h, int action) {}
    private record Option(Component label, int action, boolean selected) {}

    private enum Dropdown {
        PATTERN(7, 90, 112), DIRECTION(99, 79, 79), ORDER(180, 81, 81);

        private final int left, width, listWidth;

        Dropdown(int left, int width, int listWidth) {
            this.left = left;
            this.width = width;
            this.listWidth = listWidth;
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private final PaletteMenu menu;
    private final PhysicalPaletteEditor editor;
    private final Font font;
    private final int x, y;
    private final IntConsumer send;
    private int mx, my;
    private Component tooltip;
    private int dragFrom = -1;
    private boolean controlPressed;
    private Dropdown openDropdown;

    PhysicalPalettePanel(PaletteMenu menu, Font font, int x, int y, IntConsumer send) {
        this.menu = menu; this.editor = menu.physical; this.font = font; this.x = x; this.y = y; this.send = send;
    }

    private Component label(String key, Object... args) { return Compat.translatable("palette.wands." + key, args); }

    void drawBackground(GuiGraphicsExtractor gui, RcId containerTexture) {
        gui.fill(x, y, x + WIDTH, y + HEIGHT, 0xff33322f);
        gui.fill(x + 2, y + 2, x + WIDTH - 2, y + HEIGHT - 2, 0xff45433e);
        if (editor.showsInventory()) {
            Compat.blit(gui, containerTexture, x + INVENTORY_X, y + INVENTORY_Y,
                    0, 126, 176, 96, 256, 256);
            gui.text(font, Compat.translatable("container.inventory"), x + INVENTORY_X + 8,
                    y + INVENTORY_Y + 3, 0xff404040, false);
            for (int column = 0; column < 9; column++) {
                if (!editor.protectsSlot(column)) continue;
                int left = x + INVENTORY_X + 7 + column * 18;
                int top = y + INVENTORY_Y + 70;
                gui.fill(left, top, left + 18, top + 18, 0xffbc883c);
                gui.fill(left + 1, top + 1, left + 17, top + 17, 0xff8b8b8b);
                break;
            }
        }
    }

    void draw(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        mx = mouseX - x; my = mouseY - y; tooltip = null; hits.clear();
        if (editor.showsInventory()) {
            edit(gui);
            if (openDropdown != null) {
                tooltip = null;
                drawDropdownOptions(gui, openDropdown);
            }
        } else {
            choices(gui);
        }
        if (tooltip != null) Compat.renderComponentTooltip(gui, font, List.of(tooltip), mouseX, mouseY);
    }

    private void edit(GuiGraphicsExtractor gui) {
        var entries = editor.swatches();
        int n = entries.size(), selected = editor.selected;
        var mode = PaletteItem.getMode(editor.draft);
        text(gui, label(editor.automatic ? "automatic" : "saved"), 7, 6);
        button(gui, 157, 3, 51, label("sample"), SAMPLE);
        if (!editor.history().isEmpty()) button(gui, 210, 3, 51, label("history"), HISTORY);
        dropdown(gui, Dropdown.PATTERN, mode.label());
        if (mode == PaletteMode.VERTICAL_GRADIENT) {
            dropdown(gui, Dropdown.DIRECTION, label(PaletteItem.horizontal(editor.draft) ? "horizontal" : "vertical"));
            dropdown(gui, Dropdown.ORDER, label(PaletteItem.reversed(editor.draft) ? "reverse" : "forward"));
        } else if (mode == PaletteMode.GRADIENT) {
            button(gui, 99, 23, 78, label("band", editor.targetBand + 1), BAND);
            button(gui, 179, 23, 82, label("convert"), CONVERT);
        } else if (n > 0 && mode != PaletteMode.ROUND_ROBIN) {
            button(gui, 100, 23, 18, Compat.literal("−"), LESS);
            text(gui, label("share", entries.get(selected).getCount()), 122, 27);
            button(gui, 190, 23, 18, Compat.literal("+"), MORE);
        } else text(gui, label("order"), 103, 27);
        int start = selected / SWATCHES_PER_PAGE * SWATCHES_PER_PAGE;
        if (start > 0) button(gui, 5, 47, 13, Compat.literal("‹"), start - 1);
        for (int i = start; i < Math.min(n, start + SWATCHES_PER_PAGE); i++) {
            int px = 19 + 21 * (i-start);
            tile(gui, px, 44, entries.get(i), i == selected, i);
            face(gui, editor.face(i), px + 1, 45);
            int count = menu.availableCount(i);
            if (count >= 0) gui.fill(x+px+1, y+63, x+px+17, y+65, count > 0 ? 0xff81b16b : 0xffdc8178);
            if (count >= 0 && inside(px, 44, 19, 21)) tooltip = entries.get(i).getHoverName().copy().append(" · ")
                    .append(label(count == 0 ? "missing" : "available", count));
        }
        tile(gui, 231, 44, ItemStack.EMPTY, false, CARRIED_ADD);
        text(gui, Compat.literal("+"), 237, 49);
        if (inside(231, 44, 18, 18)) tooltip = label("sample_carried");
        if (start + SWATCHES_PER_PAGE < n) button(gui, 251, 47, 13, Compat.literal("›"), start + SWATCHES_PER_PAGE);
        if (n == 0) text(gui, label("blank"), 8, 49);
        if (n > 0) {
            String detail = selected+1 + "/" + n + "  " + entries.get(selected).getHoverName().getString();
            if (mode == PaletteMode.GRADIENT) detail += " · " + label("band", editor.band(selected)).getString();
            if (mode == PaletteMode.VERTICAL_GRADIENT) {
                boolean rev = PaletteItem.reversed(editor.draft);
                int first = rev ? n-1 : 0, last = rev ? 0 : n-1;
                gui.item(entries.get(first), x+7, y+68);
                text(gui, Compat.literal(PaletteItem.horizontal(editor.draft) ? "→" : "↑"), 28, 72);
                gui.item(entries.get(last), x+42, y+68);
                button(gui, 66, 67, 16, Compat.literal("−"), LESS);
                text(gui, label("share", entries.get(selected).getCount()), 86, 72);
                button(gui, 142, 67, 16, Compat.literal("+"), MORE);
                text(gui, Compat.literal(font.plainSubstrByWidth(detail, 97)), 163, 72);
            } else if (mode == PaletteMode.GRADIENT) {
                text(gui, Compat.literal(font.plainSubstrByWidth(detail, 136)), 8, 72);
                button(gui, 148, 67, 16, Compat.literal("−"), HEIGHT_LESS);
                text(gui, label("height", PaletteItem.getGradientHeight(editor.draft)), 168, 72);
                button(gui, 243, 67, 16, Compat.literal("+"), HEIGHT_MORE);
            } else text(gui, Compat.literal(font.plainSubstrByWidth(detail, 245)), 8, 72);
        }
        button(gui, 7, 88, 24, Compat.literal("‹"), LEFT);
        button(gui, 33, 88, 24, Compat.literal("›"), RIGHT);
        button(gui, 59, 88, 50, label("remove"), REMOVE);
        button(gui, 111, 88, 46, label("nearby"), SUGGEST);
        button(gui, 159, 88, 43, label("atlas"), ATLAS);
        button(gui, 204, 88, 57, label(PaletteItem.getRotate(editor.draft) ? "rotate_on" : "rotate_off"), ROTATE);
        if (!editor.automatic || editor.source == null) button(gui, 8, 204, 74, label("save"), SAVE);
        button(gui, 85, 204, 174, label("save_new"), SAVE_NEW);
        if (menu.saveFailed()) {
            gui.fill(x + 6, y + 194, x + WIDTH - 6, y + 203, 0xff45433e);
            text(gui, label("full"), 8, 195);
        }
    }

    private void dropdown(GuiGraphicsExtractor gui, Dropdown dropdown, Component value) {
        int left = x + dropdown.left;
        int top = y + DROPDOWN_TOP;
        boolean hovered = inside(dropdown.left, DROPDOWN_TOP, dropdown.width, DROPDOWN_HEIGHT);
        boolean open = dropdown == openDropdown;
        gui.fill(left, top, left + dropdown.width, top + DROPDOWN_HEIGHT, 0xff2c2a25);
        gui.fill(left + 1, top + 1, left + dropdown.width - 1, top + DROPDOWN_HEIGHT - 1,
                hovered || open ? 0xff837456 : 0xff625e53);
        String rendered = font.plainSubstrByWidth(value.getString(), dropdown.width - 16);
        gui.text(font, rendered, left + 4, top + 4, 0xfff5f1ea, false);
        int arrow = left + dropdown.width - 10;
        for (int row = 0; row < 3; row++) {
            int arrowY = top + 7 + (open ? 2 - row : row);
            gui.fill(arrow + row, arrowY, arrow + 5 - row, arrowY + 1, 0xfff5f1ea);
        }
        if (hovered && !rendered.equals(value.getString())) tooltip = value;
    }

    private List<Option> options(Dropdown dropdown) {
        var mode = PaletteItem.getMode(editor.draft);
        boolean horizontal = PaletteItem.horizontal(editor.draft);
        boolean reverse = PaletteItem.reversed(editor.draft);
        return switch (dropdown) {
            case PATTERN -> List.of(
                    new Option(PaletteMode.RANDOM.label(), PATTERN_RANDOM, mode == PaletteMode.RANDOM),
                    new Option(PaletteMode.ROUND_ROBIN.label(), PATTERN_SEQUENTIAL, mode == PaletteMode.ROUND_ROBIN),
                    new Option(PaletteMode.VERTICAL_GRADIENT.label(), PATTERN_GRADIENT,
                            mode == PaletteMode.GRADIENT || mode == PaletteMode.VERTICAL_GRADIENT),
                    new Option(PaletteMode.ORGANIC_PATCHES.label(), PATTERN_ORGANIC, mode == PaletteMode.ORGANIC_PATCHES));
            case DIRECTION -> List.of(new Option(label("vertical"), DIRECTION_VERTICAL, !horizontal),
                    new Option(label("horizontal"), DIRECTION_HORIZONTAL, horizontal));
            case ORDER -> List.of(new Option(label("forward"), ORDER_FORWARD, !reverse),
                    new Option(label("reverse"), ORDER_REVERSE, reverse));
        };
    }

    private void drawDropdownOptions(GuiGraphicsExtractor gui, Dropdown dropdown) {
        var options = options(dropdown);
        int left = x + dropdown.left;
        int right = left + dropdown.listWidth;
        gui.fill(left, y + OPTION_TOP - 1, right, y + OPTION_TOP + options.size() * OPTION_HEIGHT + 1, 0xff24231f);
        for (int index = 0; index < options.size(); index++) {
            Option option = options.get(index);
            int row = OPTION_TOP + index * OPTION_HEIGHT;
            boolean hovered = inside(dropdown.left, row, dropdown.listWidth, OPTION_HEIGHT);
            gui.fill(left + 1, y + row, right - 1, y + row + OPTION_HEIGHT, hovered ? 0xff837456 : 0xff45433e);
            if (option.selected) gui.fill(left + 2, y + row + 3, left + 4, y + row + OPTION_HEIGHT - 3, 0xffffcd76);
            String value = font.plainSubstrByWidth(option.label.getString(), dropdown.listWidth - 11);
            gui.text(font, value, left + 7, y + row + 4, 0xfff5f1ea, false);
        }
    }

    private void choices(GuiGraphicsExtractor gui) {
        text(gui, label(editor.view.name().toLowerCase(java.util.Locale.ROOT)), 8, 8);
        if (editor.view == Page.ATLAS) button(gui, 151, 4, 107, Compat.translatable("paint.wands.pigment.atlas.hue." +
                editor.hue.name().toLowerCase(java.util.Locale.ROOT)), HUE);
        var options = editor.choices();
        for (int i=0; i<12 && editor.page*12+i<options.size(); i++) {
            var face = options.get(editor.page*12+i);
            int px = 9+(i%2)*128, py = 33+(i/2)*24;
            var stack = new ItemStack(Pigments.state(face).getBlock());
            tile(gui, px, py, stack, false, i);
            face(gui, face, px+1, py+1);
            text(gui, Compat.literal(font.plainSubstrByWidth(stack.getHoverName().getString(), 103)), px+21, py+3);
            if (editor.view == Page.HISTORY) text(gui, Compat.literal(face.face().getSerializedName()), px+21, py+13);
            if (inside(px, py, 124, 20)) tooltip = Compat.literal(face.texture());

            hits.add(new Hit(px, py, 124, 20, i));
        }
        button(gui, 8, 202, 62, label("back"), BACK);
        if (editor.page>0) button(gui, 103, 202, 35, Compat.literal("‹"), PREVIOUS);
        if ((editor.page+1)*12<options.size()) button(gui, 143, 202, 35, Compat.literal("›"), NEXT);
        if (editor.view != Page.HISTORY) button(gui, 181, 202, 80, label(editor.replace ? "replace" : "add"), REPLACE);
    }

    private void face(GuiGraphicsExtractor gui, Pigments.Face face, int px, int py) {
        if (face == null) return;
        var sprite = RcId.tryParse(face.texture());
        var image = RcId.fromNamespaceAndPath(sprite.getNamespace(), "textures/" + sprite.getPath() + ".png");
        Compat.blit(gui, image, x+px, y+py, 0, 0, 16, 16, 16, 16);
    }

    private void text(GuiGraphicsExtractor gui, Component value, int px, int py) {
        gui.text(font, value, x+px, y+py, 0xfff0ece3, false);
    }
    private void tile(GuiGraphicsExtractor gui, int px, int py, ItemStack stack, boolean selected, int action) {
        gui.fill(x+px, y+py, x+px+18, y+py+18, selected ? 0xffffcd76 : inside(px,py,18,18) ? 0xffaba79c : 0xff66645d);
        gui.fill(x+px+1, y+py+1, x+px+17, y+py+17, 0xff292927);
        if (!stack.isEmpty()) {
            gui.item(stack, x+px+1, y+py+1);
            if (inside(px,py,18,18)) tooltip = stack.getHoverName();
        }
        hits.add(new Hit(px, py, 18, 18, action));
    }
    private void button(GuiGraphicsExtractor gui, int px, int py, int w, Component value, int action) {
        gui.fill(x+px, y+py, x+px+w, y+py+16, inside(px,py,w,16) ? 0xff837456 : 0xff625e53);
        var text = font.plainSubstrByWidth(value.getString(), w-2);
        gui.text(font, text, x+px+(w-font.width(text))/2, y+py+4, 0xfff5f1ea, false);
        hits.add(new Hit(px, py, w, 16, action));
    }
    private boolean inside(int px, int py, int w, int h) { return mx>=px && my>=py && mx<px+w && my<py+h; }
    boolean click(int mouseX, int mouseY) {
        mx=mouseX-x; my=mouseY-y;
        dragFrom = -1;
        controlPressed = false;
        if (editor.showsInventory() && clickDropdown()) {
            controlPressed = true;
            return true;
        }
        for (Hit hit : hits) if (inside(hit.x, hit.y, hit.w, hit.h)) {
            controlPressed = true;
            boolean swatch = editor.showsInventory() && hit.y == 44 && hit.action < editor.swatches().size();
            action(hit.action);
            if (swatch) {
                if (Compat.get_carried(menu.playerInventory.player, menu).getItem() instanceof BlockItem) {
                    action(CARRIED_REPLACE);
                } else {
                    dragFrom = hit.action;
                }
            }
            return true;
        }
        return false;
    }

    private boolean clickDropdown() {
        for (Dropdown dropdown : Dropdown.values()) {
            if (dropdown != Dropdown.PATTERN && PaletteItem.getMode(editor.draft) != PaletteMode.VERTICAL_GRADIENT) continue;
            if (inside(dropdown.left, DROPDOWN_TOP, dropdown.width, DROPDOWN_HEIGHT)) {
                openDropdown = openDropdown == dropdown ? null : dropdown;
                return true;
            }
        }
        if (openDropdown == null) return false;
        Dropdown dropdown = openDropdown;
        openDropdown = null;
        var options = options(dropdown);
        if (inside(dropdown.left, OPTION_TOP, dropdown.listWidth, options.size() * OPTION_HEIGHT)) {
            action(options.get((my - OPTION_TOP) / OPTION_HEIGHT).action);
        }
        return true;
    }

    boolean dismissDropdown() {
        if (openDropdown == null) return false;
        openDropdown = null;
        return true;
    }

    boolean controlsPointer() { return controlPressed; }

    boolean release(int mouseX, int mouseY) {
        if (!controlPressed) return false;
        controlPressed = false;
        if (dragFrom < 0 || !editor.showsInventory()) return true;
        mx = mouseX-x;
        my = mouseY-y;
        for (Hit hit : hits) {
            if (hit.y != 44 || hit.action >= editor.swatches().size() || !inside(hit.x, hit.y, hit.w, hit.h)) continue;
            int move = hit.action < dragFrom ? LEFT : RIGHT;
            for (int i=0; i < Math.abs(hit.action-dragFrom); i++) action(move);
            break;
        }
        dragFrom = -1;
        return true;
    }

    private void action(int id) {
        if (editor.action(menu, menu.playerInventory.player, id)) send.accept(id);
    }

}
