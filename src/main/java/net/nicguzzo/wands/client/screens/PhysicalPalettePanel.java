package net.nicguzzo.wands.client.screens;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import net.minecraft.ChatFormatting;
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
    static final int WIDTH = 284, HEIGHT = 232;
    private static final int LEFT_EDGE = 12, RIGHT_EDGE = WIDTH - 12;
    private static final int BUTTON_HEIGHT = 18;
    private static final int SWATCHES_PER_PAGE = 8, SWATCH_TOP = 66, SWATCH_SIZE = 18;
    private static final int ADD_LEFT = 202, DETAILS_TOP = 92, FOOTER_TOP = 208;
    private static final int DROPDOWN_TOP = 41, OPTION_TOP = 60, OPTION_HEIGHT = 16;
    private static final int OUTLINE = 0xff33322f, SURFACE = 0xffc6c6c6, INK = 0xff292927;
    private static final int MUTED_INK = 0xff50504f, DIVIDER = 0xff9a9a9a, SELECTED = 0xffc28a31;
    private static final int CHOICE_SIZE = 12, CHOICE_TOP = 37, CHOICE_STEP = 24;

    private record Hit(int x, int y, int w, int h, int action, boolean swatch) {}
    private record Option(Component label, int action, boolean selected, Component help) {}

    private enum Dropdown {
        PATTERN(LEFT_EDGE, 104, "pattern"), DIRECTION(122, 74, "axis"), ORDER(202, 70, "order");

        private final int left, width;
        private final String label;

        Dropdown(int left, int width, String label) {
            this.left = left;
            this.width = width;
            this.label = label;
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private final PaletteMenu menu;
    private final PhysicalPaletteEditor editor;
    private final Font font;
    private final int x, y;
    private final IntConsumer send;
    private int mx, my;
    private List<Component> tooltip = List.of();
    private int dragFrom = -1;
    private boolean controlPressed;
    private Dropdown openDropdown;

    PhysicalPalettePanel(PaletteMenu menu, Font font, int x, int y, IntConsumer send) {
        this.menu = menu;
        this.editor = menu.physical;
        this.font = font;
        this.x = x;
        this.y = y;
        this.send = send;
    }

    private static Component label(String key, Object... args) {
        return Compat.translatable("palette.wands." + key, args);
    }

    void drawBackground(GuiGraphicsExtractor gui, RcId containerTexture) {
        fill(gui, 0, 0, WIDTH, HEIGHT, OUTLINE);
        fill(gui, 1, 1, WIDTH - 2, HEIGHT - 2, 0xfff3f3f3);
        fill(gui, 2, 2, WIDTH - 2, HEIGHT - 2, SURFACE);
        fill(gui, WIDTH - 2, 2, WIDTH - 1, HEIGHT - 1, 0xff555555);
        fill(gui, 2, HEIGHT - 2, WIDTH - 1, HEIGHT - 1, 0xff555555);
        if (!editor.showsInventory()) return;

        int slotLeft = INVENTORY_X + 7;
        // The vanilla container texture supplies both slot strips. Items are drawn by the screen.
        Compat.blit(gui, containerTexture, x + slotLeft, y + INVENTORY_Y + 12,
                7, 138, 163, 55, 256, 256);
        Compat.blit(gui, containerTexture, x + slotLeft, y + INVENTORY_Y + 70,
                7, 196, 163, 19, 256, 256);
        for (int column = 0; column < 9; column++) {
            if (!editor.protectsSlot(column)) continue;
            int left = slotLeft + column * 18;
            fill(gui, left, INVENTORY_Y + 70, left + 18, INVENTORY_Y + 88, SELECTED);
            fill(gui, left + 1, INVENTORY_Y + 71, left + 17, INVENTORY_Y + 87, 0xff8b8b8b);
            break;
        }
    }

    void draw(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        mx = mouseX - x;
        my = mouseY - y;
        tooltip = List.of();
        hits.clear();
        if (editor.showsInventory()) {
            edit(gui);
            if (openDropdown != null) {
                tooltip = List.of();
                drawDropdownOptions(gui, openDropdown);
            }
        } else {
            choices(gui);
        }
        if (!tooltip.isEmpty()) Compat.renderComponentTooltip(gui, font, tooltip, mouseX, mouseY);
    }

    private void edit(GuiGraphicsExtractor gui) {
        var entries = editor.swatches();
        var mode = PaletteItem.getMode(editor.draft);
        boundedText(gui, label(editor.automatic ? "automatic" : "saved"), LEFT_EDGE, 12, 127, INK);
        button(gui, 144, 7, 66, label("sample"), SAMPLE, label("sample_help"));
        if (!editor.history().isEmpty()) button(gui, 216, 7, 56, label("history"), HISTORY, label("history_help"));
        fill(gui, LEFT_EDGE, 27, RIGHT_EDGE, 28, DIVIDER);

        dropdown(gui, Dropdown.PATTERN, mode.label(), patternHelp(mode));
        if (mode == PaletteMode.VERTICAL_GRADIENT) {
            boolean horizontal = PaletteItem.horizontal(editor.draft);
            boolean reverse = PaletteItem.reversed(editor.draft);
            dropdown(gui, Dropdown.DIRECTION, label(horizontal ? "horizontal" : "vertical"),
                    label(horizontal ? "horizontal_help" : "vertical_help"));
            dropdown(gui, Dropdown.ORDER, label(reverse ? "reverse" : "forward"),
                    label(reverse ? "reverse_help" : "forward_help"));
        } else if (mode == PaletteMode.GRADIENT) {
            caption(gui, label("legacy_bands"), 122, 30, 150);
            button(gui, 122, DROPDOWN_TOP, 74, label("band", editor.targetBand + 1), BAND, label("band_help"));
            button(gui, 202, DROPDOWN_TOP, 70, label("convert"), CONVERT, label("convert_help"));
        }

        swatches(gui, entries);
        if (!entries.isEmpty()) swatchDetails(gui, entries, mode);
        fill(gui, LEFT_EDGE, 111, RIGHT_EDGE, 112, DIVIDER);
        caption(gui, Compat.translatable("container.inventory"), LEFT_EDGE, 115, 162);
        inventoryTools(gui, entries, mode);

        fill(gui, LEFT_EDGE, 202, RIGHT_EDGE, 203, DIVIDER);
        boolean canSaveOriginal = !editor.automatic || editor.source == null;
        if (canSaveOriginal) {
            button(gui, 91, FOOTER_TOP, 56, label("save"), SAVE, !entries.isEmpty(), true, label("save_help"));
        }
        button(gui, 153, FOOTER_TOP, 119, label("save_new"), SAVE_NEW, !entries.isEmpty(), !canSaveOriginal,
                label("save_new_help"));
        if (menu.saveFailed()) {
            boundedText(gui, label("full"), LEFT_EDGE, FOOTER_TOP + 5, 75, 0xff843a34);
            if (inside(LEFT_EDGE, FOOTER_TOP, 75, BUTTON_HEIGHT)) tooltip = List.of(label("full_help"));
        }
    }

    private void swatches(GuiGraphicsExtractor gui, List<ItemStack> entries) {
        int start = editor.selected / SWATCHES_PER_PAGE * SWATCHES_PER_PAGE;
        if (start > 0) button(gui, LEFT_EDGE, SWATCH_TOP, 14, Compat.literal("‹"), start - 1, label("previous_swatches"));
        if (start + SWATCHES_PER_PAGE < entries.size()) {
            button(gui, 182, SWATCH_TOP, 14, Compat.literal("›"), start + SWATCHES_PER_PAGE, label("next_swatches"));
        }
        for (int i = start; i < Math.min(entries.size(), start + SWATCHES_PER_PAGE); i++) {
            int px = 28 + 19 * (i - start);
            var stack = entries.get(i);
            boolean hovered = inside(px, SWATCH_TOP, SWATCH_SIZE, SWATCH_SIZE + 3);
            fill(gui, px, SWATCH_TOP, px + SWATCH_SIZE, SWATCH_TOP + SWATCH_SIZE,
                    i == editor.selected ? SELECTED : hovered ? 0xfffbfbfb : DIVIDER);
            fill(gui, px + 1, SWATCH_TOP + 1, px + 17, SWATCH_TOP + 17, 0xff8b8b8b);
            sampleImage(gui, stack, editor.face(i), px + 1, SWATCH_TOP + 1);
            int count = menu.availableCount(i);
            if (count >= 0) {
                fill(gui, px + 1, SWATCH_TOP + 19, px + 17, SWATCH_TOP + 21,
                        count > 0 ? 0xff417040 : 0xffa2413e);
            }
            if (hovered) {
                List<Component> lines = new ArrayList<>();
                lines.add(stack.getHoverName());
                if (count >= 0) lines.add(label(count == 0 ? "missing" : "available", count)
                        .copy().withStyle(count == 0 ? ChatFormatting.RED : ChatFormatting.GREEN));
                if (holdingBlock()) lines.add(label("replace_carried").copy().withStyle(ChatFormatting.GRAY));
                tooltip = lines;
            }
            hits.add(new Hit(px, SWATCH_TOP, SWATCH_SIZE, SWATCH_SIZE, i, true));
        }
        if (entries.isEmpty()) caption(gui, label("blank"), LEFT_EDGE, 71, ADD_LEFT - LEFT_EDGE - 6);
        button(gui, ADD_LEFT, SWATCH_TOP, RIGHT_EDGE - ADD_LEFT, label("add_block"),
                CARRIED_ADD, holdingBlock(), false, label("sample_carried"));
    }

    private boolean holdingBlock() {
        return Compat.get_carried(menu.playerInventory.player, menu).getItem() instanceof BlockItem;
    }

    private void swatchDetails(GuiGraphicsExtractor gui, List<ItemStack> entries, PaletteMode mode) {
        int selected = editor.selected;
        var stack = entries.get(selected);
        Component detail = mode == PaletteMode.GRADIENT
                ? stack.getHoverName().copy().append(" · ").append(label("band", editor.band(selected)))
                : stack.getHoverName();
        boundedText(gui, detail, LEFT_EDGE, DETAILS_TOP + 5, 107, INK);
        button(gui, 123, DETAILS_TOP, 18, Compat.literal("‹"), LEFT, selected > 0, false, label("move_left"));
        button(gui, 142, DETAILS_TOP, 18, Compat.literal("›"), RIGHT,
                selected + 1 < entries.size(), false, label("move_right"));
        button(gui, 161, DETAILS_TOP, 18, Compat.literal("×"), REMOVE, label("remove_swatch"));
        if (mode == PaletteMode.GRADIENT) {
            int height = PaletteItem.getGradientHeight(editor.draft);
            stepper(gui, label("height", height), HEIGHT_LESS, HEIGHT_MORE,
                    height > 1, height < 1000, label("height_help"));
        } else if (mode != PaletteMode.ROUND_ROBIN) {
            int weight = stack.getCount();
            stepper(gui, label("share", weight), LESS, MORE, weight > 1, weight < 64, weightHelp(mode));
        }
    }

    private Component weightHelp(PaletteMode mode) {
        return label(mode == PaletteMode.VERTICAL_GRADIENT ? "weight_gradient_help"
                : mode == PaletteMode.ORGANIC_PATCHES ? "weight_patches_help" : "weight_random_help");
    }

    private void stepper(GuiGraphicsExtractor gui, Component value, int less, int more,
            boolean canDecrease, boolean canIncrease, Component help) {
        button(gui, 184, DETAILS_TOP, 14, Compat.literal("−"), less, canDecrease, false, help);
        button(gui, 258, DETAILS_TOP, 14, Compat.literal("+"), more, canIncrease, false, help);
        if (inside(198, DETAILS_TOP, 60, BUTTON_HEIGHT)) tooltip = List.of(value, help);
        centeredText(gui, shorten(value, 58), 198, DETAILS_TOP + 5, 60, INK);
    }

    private void inventoryTools(GuiGraphicsExtractor gui, List<ItemStack> entries, PaletteMode mode) {
        boolean canSuggest = !entries.isEmpty() && editor.face(editor.selected) != null;
        button(gui, 188, 123, 84, label("nearby"), SUGGEST, canSuggest, false, label("nearby_help"));
        button(gui, 188, 144, 84, label("atlas"), ATLAS, label("atlas_help"));
        button(gui, 188, 165, 84, label(PaletteItem.getRotate(editor.draft) ? "rotate_on" : "rotate_off"),
                ROTATE, label("rotate_help"));
        if (mode != PaletteMode.VERTICAL_GRADIENT || entries.size() < 2) return;

        boolean reverse = PaletteItem.reversed(editor.draft);
        boolean horizontal = PaletteItem.horizontal(editor.draft);
        int first = reverse ? entries.size() - 1 : 0;
        int last = reverse ? 0 : entries.size() - 1;
        sampleImage(gui, entries.get(first), editor.face(first), 201, 185);
        centeredText(gui, Compat.literal(horizontal ? "→" : "↑"), 217, 189, 26, INK);
        sampleImage(gui, entries.get(last), editor.face(last), 243, 185);
        if (inside(201, 185, 58, 16)) {
            tooltip = List.of(label(horizontal ? "preview_horizontal" : "preview_vertical"),
                    label("preview_range", entries.get(first).getHoverName(), entries.get(last).getHoverName()));
        }
    }

    private void dropdown(GuiGraphicsExtractor gui, Dropdown dropdown, Component value, Component help) {
        caption(gui, label(dropdown.label), dropdown.left, 30, dropdown.width);
        int left = dropdown.left;
        int right = left + dropdown.width;
        boolean hovered = inside(left, DROPDOWN_TOP, dropdown.width, BUTTON_HEIGHT);
        boolean open = dropdown == openDropdown;
        widget(gui, left, DROPDOWN_TOP, dropdown.width, hovered || open, true, false);
        text(gui, shorten(value, dropdown.width - 20), left + 5, DROPDOWN_TOP + 5, INK);
        for (int row = 0; row < 3; row++) {
            int arrowY = DROPDOWN_TOP + 8 + (open ? 2 - row : row);
            fill(gui, right - 11 + row, arrowY, right - 6 - row, arrowY + 1, INK);
        }
        if (hovered) tooltip = List.of(value, help);
    }

    private static Component patternHelp(PaletteMode mode) {
        return label(switch (mode) {
            case RANDOM -> "random_help";
            case ROUND_ROBIN -> "sequential_help";
            case GRADIENT -> "legacy_help";
            case VERTICAL_GRADIENT -> "gradient_help";
            case ORGANIC_PATCHES -> "patches_help";
        });
    }

    private List<Option> options(Dropdown dropdown) {
        var mode = PaletteItem.getMode(editor.draft);
        boolean horizontal = PaletteItem.horizontal(editor.draft);
        boolean reverse = PaletteItem.reversed(editor.draft);
        return switch (dropdown) {
            case PATTERN -> List.of(
                    new Option(PaletteMode.RANDOM.label(), PATTERN_RANDOM, mode == PaletteMode.RANDOM, patternHelp(PaletteMode.RANDOM)),
                    new Option(PaletteMode.ROUND_ROBIN.label(), PATTERN_SEQUENTIAL, mode == PaletteMode.ROUND_ROBIN,
                            patternHelp(PaletteMode.ROUND_ROBIN)),
                    new Option(PaletteMode.VERTICAL_GRADIENT.label(), PATTERN_GRADIENT,
                            mode == PaletteMode.GRADIENT || mode == PaletteMode.VERTICAL_GRADIENT, patternHelp(PaletteMode.VERTICAL_GRADIENT)),
                    new Option(PaletteMode.ORGANIC_PATCHES.label(), PATTERN_ORGANIC, mode == PaletteMode.ORGANIC_PATCHES,
                            patternHelp(PaletteMode.ORGANIC_PATCHES)));
            case DIRECTION -> List.of(new Option(label("vertical"), DIRECTION_VERTICAL, !horizontal, label("vertical_help")),
                    new Option(label("horizontal"), DIRECTION_HORIZONTAL, horizontal, label("horizontal_help")));
            case ORDER -> List.of(new Option(label("forward"), ORDER_FORWARD, !reverse, label("forward_help")),
                    new Option(label("reverse"), ORDER_REVERSE, reverse, label("reverse_help")));
        };
    }

    private int optionWidth(Dropdown dropdown, List<Option> options) {
        int width = dropdown.width;
        for (Option option : options) width = Math.max(width, font.width(option.label) + 24);
        return Math.min(width, RIGHT_EDGE - LEFT_EDGE);
    }

    private void drawDropdownOptions(GuiGraphicsExtractor gui, Dropdown dropdown) {
        var options = options(dropdown);
        int width = optionWidth(dropdown, options);
        int left = Math.min(dropdown.left, RIGHT_EDGE - width);
        int right = left + width;
        int bottom = OPTION_TOP + options.size() * OPTION_HEIGHT;
        fill(gui, left + 2, OPTION_TOP + 2, right + 2, bottom + 2, 0x55000000);
        fill(gui, left, OPTION_TOP, right, bottom, OUTLINE);
        for (int index = 0; index < options.size(); index++) {
            Option option = options.get(index);
            int row = OPTION_TOP + index * OPTION_HEIGHT;
            boolean hovered = inside(left, row, width, OPTION_HEIGHT);
            fill(gui, left + 1, row + (index == 0 ? 1 : 0), right - 1,
                    row + OPTION_HEIGHT - (index == options.size() - 1 ? 1 : 0),
                    hovered ? 0xfff2f2fc : option.selected ? 0xffdfdfdf : 0xffefefef);
            if (option.selected) fill(gui, left + 4, row + 4, left + 7, row + 12, SELECTED);
            text(gui, shorten(option.label, width - 16), left + 11, row + 4, INK);
            if (hovered) tooltip = List.of(option.label, option.help);
        }
    }

    private void choices(GuiGraphicsExtractor gui) {
        caption(gui, label(editor.view.name().toLowerCase(Locale.ROOT)), LEFT_EDGE, 12, 130);
        if (editor.view == Page.ATLAS) {
            var hue = Compat.translatable("paint.wands.pigment.atlas.hue." + editor.hue.name().toLowerCase(Locale.ROOT));
            button(gui, 149, 7, 123, label("hue", hue), HUE, label("hue_help"));
        }
        fill(gui, LEFT_EDGE, 27, RIGHT_EDGE, 28, DIVIDER);
        var options = editor.choices();
        int first = editor.page * CHOICE_SIZE;
        for (int i = 0; i < CHOICE_SIZE && first + i < options.size(); i++) {
            var face = options.get(first + i);
            int px = LEFT_EDGE + (i % 2) * 132;
            int py = CHOICE_TOP + (i / 2) * CHOICE_STEP;
            choice(gui, face, px, py, i);
        }
        fill(gui, LEFT_EDGE, 202, RIGHT_EDGE, 203, DIVIDER);
        button(gui, LEFT_EDGE, FOOTER_TOP, 54, label("back"), BACK, label("back_help"));
        if (options.size() > CHOICE_SIZE) {
            int pages = (options.size() + CHOICE_SIZE - 1) / CHOICE_SIZE;
            button(gui, 84, FOOTER_TOP, 18, Compat.literal("‹"), PREVIOUS,
                    editor.page > 0, false, label("previous_page"));
            centeredText(gui, label("page_count", editor.page + 1, pages), 103, FOOTER_TOP + 5, 44, INK);
            button(gui, 148, FOOTER_TOP, 18, Compat.literal("›"), NEXT,
                    editor.page + 1 < pages, false, label("next_page"));
        }
        if (editor.view != Page.HISTORY) {
            button(gui, 173, FOOTER_TOP, 99, label(editor.replace ? "replace" : "add"), REPLACE, label("choice_action_help"));
        }
    }

    private void choice(GuiGraphicsExtractor gui, Pigments.Face face, int px, int py, int index) {
        var stack = new ItemStack(Pigments.state(face).getBlock());
        var name = stack.getHoverName();
        boolean hovered = inside(px, py, 128, 22);
        fill(gui, px, py, px + 128, py + 22, hovered ? OUTLINE : DIVIDER);
        fill(gui, px + 1, py + 1, px + 127, py + 21, hovered ? 0xffefeff8 : 0xffd5d5d5);
        sampleImage(gui, stack, face, px + 3, py + 3);
        boolean history = editor.view == Page.HISTORY;
        var side = label("face." + face.face().getSerializedName());
        text(gui, shorten(name, 101), px + 23, py + (history ? 2 : 7), INK);
        if (history) text(gui, shorten(side, 101), px + 23, py + 12, MUTED_INK);
        if (hovered) {
            tooltip = List.of(name, side, label(history ? "recall_help" : editor.replace ? "replace_choice" : "add_choice"));
        }
        hits.add(new Hit(px, py, 128, 22, index, false));
    }

    private void sampleImage(GuiGraphicsExtractor gui, ItemStack stack, Pigments.Face face, int px, int py) {
        if (face == null) {
            gui.item(stack, x + px, y + py);
            return;
        }
        var sprite = RcId.tryParse(face.texture());
        var image = RcId.fromNamespaceAndPath(sprite.getNamespace(), "textures/" + sprite.getPath() + ".png");
        Compat.blit(gui, image, x + px, y + py, 0, 0, 16, 16, 16, 16);
    }

    private void fill(GuiGraphicsExtractor gui, int left, int top, int right, int bottom, int color) {
        gui.fill(x + left, y + top, x + right, y + bottom, color);
    }

    private void text(GuiGraphicsExtractor gui, Component value, int px, int py, int color) {
        gui.text(font, value, x + px, y + py, color, false);
    }

    private void centeredText(GuiGraphicsExtractor gui, Component value, int px, int py, int width, int color) {
        text(gui, value, px + (width - font.width(value)) / 2, py, color);
    }

    private Component shorten(Component value, int width) {
        if (font.width(value) <= width) return value;
        return Compat.literal(font.plainSubstrByWidth(value.getString(), width - font.width("…")) + "…");
    }

    private void boundedText(GuiGraphicsExtractor gui, Component value, int px, int py, int width, int color) {
        var visible = shorten(value, width);
        text(gui, visible, px, py, color);
        if (visible != value && inside(px, py, width, 9)) tooltip = List.of(value);
    }

    private void caption(GuiGraphicsExtractor gui, Component value, int px, int py, int width) {
        boundedText(gui, value, px, py, width, MUTED_INK);
    }

    private void widget(GuiGraphicsExtractor gui, int px, int py, int width, boolean hovered, boolean enabled, boolean primary) {
        int right = px + width;
        int bottom = py + BUTTON_HEIGHT;
        fill(gui, px, py, right, bottom, enabled ? OUTLINE : 0xff888888);
        int topEdge = !enabled ? 0xffd9d9d9 : primary ? 0xffe4edd8 : 0xfff5f5f5;
        int bottomEdge = !enabled ? 0xffaaaaaa : primary ? 0xff7c916d : 0xff888888;
        int face = !enabled ? 0xffc4c4c4 : primary ? (hovered ? 0xffdceacc : 0xffc2d4b6)
                : hovered ? 0xffe6e6f3 : 0xffd6d6d6;
        fill(gui, px + 1, py + 1, right - 1, bottom - 1, bottomEdge);
        fill(gui, px + 1, py + 1, right - 2, bottom - 2, topEdge);
        fill(gui, px + 2, py + 2, right - 2, bottom - 2, face);
    }

    private void button(GuiGraphicsExtractor gui, int px, int py, int width, Component value, int action, Component help) {
        button(gui, px, py, width, value, action, true, false, help);
    }

    private void button(GuiGraphicsExtractor gui, int px, int py, int width, Component value, int action,
            boolean enabled, boolean primary, Component help) {
        boolean hovered = inside(px, py, width, BUTTON_HEIGHT);
        widget(gui, px, py, width, hovered, enabled, primary);
        var visible = shorten(value, width - 6);
        centeredText(gui, visible, px, py + 5, width, enabled ? INK : MUTED_INK);
        if (hovered) tooltip = visible == value ? List.of(help) : List.of(value, help);
        // A disabled control still owns the click, so it cannot drop a carried stack.
        hits.add(new Hit(px, py, width, BUTTON_HEIGHT, enabled ? action : -1, false));
    }

    private boolean inside(int px, int py, int w, int h) {
        return mx >= px && my >= py && mx < px + w && my < py + h;
    }

    boolean click(int mouseX, int mouseY) {
        mx = mouseX - x;
        my = mouseY - y;
        dragFrom = -1;
        controlPressed = false;
        if (editor.showsInventory() && clickDropdown()) {
            controlPressed = true;
            return true;
        }
        for (Hit hit : hits) {
            if (!inside(hit.x, hit.y, hit.w, hit.h)) continue;
            controlPressed = true;
            if (hit.action < 0) return true;
            action(hit.action);
            if (hit.swatch) {
                if (holdingBlock()) action(CARRIED_REPLACE);
                else dragFrom = hit.action;
            }
            return true;
        }
        return false;
    }

    private boolean clickDropdown() {
        for (Dropdown dropdown : Dropdown.values()) {
            if (dropdown != Dropdown.PATTERN && PaletteItem.getMode(editor.draft) != PaletteMode.VERTICAL_GRADIENT) continue;
            if (inside(dropdown.left, DROPDOWN_TOP, dropdown.width, BUTTON_HEIGHT)) {
                openDropdown = openDropdown == dropdown ? null : dropdown;
                return true;
            }
        }
        if (openDropdown == null) return false;
        Dropdown dropdown = openDropdown;
        openDropdown = null;
        var options = options(dropdown);
        int width = optionWidth(dropdown, options);
        int left = Math.min(dropdown.left, RIGHT_EDGE - width);
        if (inside(left, OPTION_TOP, width, options.size() * OPTION_HEIGHT)) {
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
        mx = mouseX - x;
        my = mouseY - y;
        for (Hit hit : hits) {
            if (!hit.swatch || hit.action >= editor.swatches().size() || !inside(hit.x, hit.y, hit.w, hit.h)) continue;
            int move = hit.action < dragFrom ? LEFT : RIGHT;
            for (int i = 0; i < Math.abs(hit.action - dragFrom); i++) action(move);
            break;
        }
        dragFrom = -1;
        return true;
    }

    private void action(int id) {
        if (editor.action(menu, menu.playerInventory.player, id)) send.accept(id);
    }
}
