package net.nicguzzo.wands.client.screens;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.compat.RcId;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.items.PaletteItem.PaletteMode;
import net.nicguzzo.wands.menues.PaletteMenu;
import net.nicguzzo.wands.menues.PhysicalPaletteEditor;
import net.nicguzzo.wands.networking.ClientNetworking;
import net.nicguzzo.wands.paint.Pigments;
import static net.nicguzzo.wands.menues.PhysicalPaletteEditor.*;

final class PhysicalPalettePanel {
    static final int WIDTH = 284, HEIGHT = 236;
    private static final int LEFT_EDGE = 12, RIGHT_EDGE = WIDTH - 12;
    private static final int BUTTON_HEIGHT = 18;
    private static final int SWATCHES_PER_PAGE = 8, SWATCH_TOP = 66, SWATCH_SIZE = 18;
    private static final int ADD_LEFT = 202, DETAILS_TOP = 92, FOOTER_TOP = 214;
    private static final int DROPDOWN_TOP = 41, OPTION_TOP = 60, OPTION_HEIGHT = 16;
    private static final int PATTERN_WIDTH = 136, REVERSE_LEFT = 154, INVENTORY_ONLY_LEFT = 181;
    static final int SEARCH_LEFT = 12, SEARCH_TOP = 135, SEARCH_WIDTH = 164;
    static final int INVENTORY_SEARCH_LEFT = 188, INVENTORY_SEARCH_WIDTH = 84;
    private static final int TAB_TOP = 112, CATALOG_TOP = 156, CATALOG_COLUMNS = 13;
    private static final int TAB_ACTION = 200, CATALOG_PREV = 202, CATALOG_NEXT = 203, CATALOG_RESULT = 210;
    private static final int OUTLINE = 0xff33322f, SURFACE = 0xffc6c6c6, INK = 0xff292927;
    private static final int MUTED_INK = 0xff50504f, DIVIDER = 0xff9a9a9a, SELECTED = 0xffc28a31;
    private static final int MISSING = 0xffa2413e;
    private static final int CHOICE_SIZE = 12, CHOICE_TOP = 37, CHOICE_STEP = 24;

    private record Hit(int x, int y, int w, int h, int action, boolean swatch) {}
    private record Option(Component label, int action, boolean selected, Component help) {}

    private enum SourceTab {
        INVENTORY(12, 67, "inventory_tab"), ALL_BLOCKS(82, 70, "all_blocks");

        private final int left, width;
        private final String label;

        SourceTab(int left, int width, String label) {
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
    private boolean patternOpen;
    private SourceTab tab = SourceTab.INVENTORY;
    private String query = "";
    private List<Item> catalogResults = List.of();
    private int catalogPage;

    PhysicalPalettePanel(PaletteMenu menu, Font font, int x, int y, IntConsumer send) {
        this.menu = menu;
        this.editor = menu.physical;
        this.font = font;
        this.x = x;
        this.y = y;
        this.send = send;
        editor.browseCatalog = false;
        setQuery("");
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
        if (!editor.showsPlayerSlots()) return;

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
            if (patternOpen) {
                tooltip = List.of();
                drawDropdownOptions(gui);
            }
        } else {
            choices(gui);
        }
        if (!tooltip.isEmpty()) Compat.renderComponentTooltip(gui, font, tooltip, mouseX, mouseY);
    }

    private void edit(GuiGraphicsExtractor gui) {
        var entries = editor.swatches();
        var mode = PaletteItem.getMode(editor.draft);
        boundedText(gui, label(editor.automatic ? "automatic" : "saved"), LEFT_EDGE, 12, 88, INK);
        sampleHeader(gui);
        if (!editor.history().isEmpty()) button(gui, 216, 7, 56, label("history"), HISTORY, label("history_help"));
        fill(gui, LEFT_EDGE, 27, RIGHT_EDGE, 28, DIVIDER);

        dropdown(gui, patternLabel(mode), patternHelp(mode));
        if (mode == PaletteMode.VERTICAL_GRADIENT) {
            boolean reverse = PaletteItem.reversed(editor.draft);
            button(gui, REVERSE_LEFT, DROPDOWN_TOP, 22, Compat.literal("⇄"),
                    reverse ? ORDER_FORWARD : ORDER_REVERSE, true, reverse,
                    label(reverse ? "reverse_toggle_on" : "reverse_toggle_off"));
        } else if (mode == PaletteMode.GRADIENT) {
            if (!editor.automatic) caption(gui, label("legacy_bands"), 154, 30, 118);
            button(gui, 154, DROPDOWN_TOP, 47, label("band", editor.targetBand + 1), BAND, label("band_help"));
            button(gui, 205, DROPDOWN_TOP, 67, label("convert"), CONVERT, label("convert_help"));
        }
        if (editor.automatic) checkbox(gui, mode == PaletteMode.GRADIENT ? 28 : DROPDOWN_TOP);

        int missing = swatches(gui, entries);
        if (!entries.isEmpty()) swatchDetails(gui, entries, mode);
        sourceTabs(gui, entries);
        catalog(gui);

        fill(gui, LEFT_EDGE, 211, RIGHT_EDGE, 212, DIVIDER);
        boolean canSaveOriginal = !editor.automatic || editor.source == null;
        if (canSaveOriginal) {
            button(gui, 91, FOOTER_TOP, 56, label("save"), SAVE, !entries.isEmpty(), true, label("save_help"));
        }
        button(gui, 153, FOOTER_TOP, 119, label("save_new"), SAVE_NEW, !entries.isEmpty(), !canSaveOriginal,
                label("save_new_help"));
        if (menu.saveFailed()) {
            boundedText(gui, label("full"), LEFT_EDGE, FOOTER_TOP + 5, 75, 0xff843a34);
            if (inside(LEFT_EDGE, FOOTER_TOP, 75, BUTTON_HEIGHT)) tooltip = List.of(label("full_help"));
        } else if (missing > 0) {
            if (!canSaveOriginal && mode == PaletteMode.VERTICAL_GRADIENT && entries.size() > 1) gradientPreview(gui, entries);
            int left = canSaveOriginal ? LEFT_EDGE : 82;
            var status = label("missing_count", missing);
            boundedText(gui, status, left, FOOTER_TOP + 5, canSaveOriginal ? 75 : 66, 0xff843a34);
            if (inside(left, FOOTER_TOP, font.width(status), BUTTON_HEIGHT)) {
                tooltip = List.of(status, label("missing_help"));
            }
        } else if (mode == PaletteMode.VERTICAL_GRADIENT && entries.size() > 1) gradientPreview(gui, entries);
    }

    private void sampleHeader(GuiGraphicsExtractor gui) {
        int left = 106;
        var face = editor.source;
        if (face == null) {
            if (editor.automatic) caption(gui, label("sample_hint"), left, 12, RIGHT_EDGE - left);
            return;
        }
        int right = editor.history().isEmpty() ? RIGHT_EDGE : 210;
        fill(gui, left, 7, left + 18, 25, DIVIDER);
        var block = Pigments.state(face).getBlock();
        faceImage(gui, face, left + 1, 8);
        var title = label(editor.automatic ? "sampled_block" : "source_block", block.getName());
        boundedText(gui, title, left + 22, 12, right - left - 22, INK);
        if (inside(left, 7, right - left, 18)) {
            tooltip = List.of(title, label("face." + face.face().getSerializedName()), label("sample_hint"));
        }
    }

    private int swatches(GuiGraphicsExtractor gui, List<ItemStack> entries) {
        int missing = 0;
        int start = editor.selected / SWATCHES_PER_PAGE * SWATCHES_PER_PAGE;
        if (start > 0) button(gui, LEFT_EDGE, SWATCH_TOP, 14, Compat.literal("‹"), start - 1, label("previous_swatches"));
        if (start + SWATCHES_PER_PAGE < entries.size()) {
            button(gui, 182, SWATCH_TOP, 14, Compat.literal("›"), start + SWATCHES_PER_PAGE, label("next_swatches"));
        }
        for (int i = 0; i < entries.size(); i++) {
            int count = menu.availableCount(i);
            if (count == 0) missing++;
            if (i < start || i >= start + SWATCHES_PER_PAGE) continue;
            int px = 28 + 19 * (i - start);
            var stack = entries.get(i);
            boolean hovered = inside(px, SWATCH_TOP, SWATCH_SIZE, SWATCH_SIZE + 3);
            fill(gui, px, SWATCH_TOP, px + SWATCH_SIZE, SWATCH_TOP + SWATCH_SIZE,
                    i == editor.selected ? SELECTED : hovered ? 0xfffbfbfb : DIVIDER);
            fill(gui, px + 1, SWATCH_TOP + 1, px + 17, SWATCH_TOP + 17, 0xff8b8b8b);
            sampleImage(gui, stack, editor.face(i), px + 1, SWATCH_TOP + 1);
            if (count >= 0) {
                fill(gui, px + 1, SWATCH_TOP + 19, px + 17, SWATCH_TOP + 21,
                        count > 0 ? 0xff417040 : MISSING);
            }
            if (count == 0) {
                fill(gui, px + 11, SWATCH_TOP, px + 18, SWATCH_TOP + 9, MISSING);
                fill(gui, px + 14, SWATCH_TOP + 1, px + 15, SWATCH_TOP + 5, 0xffffffff);
                fill(gui, px + 14, SWATCH_TOP + 6, px + 15, SWATCH_TOP + 7, 0xffffffff);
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
        if (entries.isEmpty()) {
            caption(gui, label(editor.source != null && editor.inventoryOnly && editor.automatic ? "empty_ramp" : "blank"),
                    LEFT_EDGE, 71, ADD_LEFT - LEFT_EDGE - 6);
        }
        button(gui, ADD_LEFT, SWATCH_TOP, RIGHT_EDGE - ADD_LEFT, label("add_block"),
                CARRIED_ADD, holdingBlock(), false, label("sample_carried"));
        return missing;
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

    private void checkbox(GuiGraphicsExtractor gui, int top) {
        boolean hovered = inside(INVENTORY_ONLY_LEFT, top, RIGHT_EDGE - INVENTORY_ONLY_LEFT, BUTTON_HEIGHT);
        int left = INVENTORY_ONLY_LEFT;
        int checkTop = top + 4;
        fill(gui, left, checkTop, left + 10, checkTop + 10, OUTLINE);
        fill(gui, left + 1, checkTop + 1, left + 9, checkTop + 9, hovered ? 0xfff2f2fc : 0xffdedede);
        if (editor.inventoryOnly) {
            fill(gui, left + 2, checkTop + 5, left + 4, checkTop + 7, INK);
            fill(gui, left + 4, checkTop + 5, left + 5, checkTop + 8, INK);
            fill(gui, left + 5, checkTop + 4, left + 6, checkTop + 7, INK);
            fill(gui, left + 6, checkTop + 3, left + 8, checkTop + 5, INK);
        }
        var title = label("inventory_only");
        text(gui, shorten(title, RIGHT_EDGE - left - 13), left + 13, top + 5, INK);
        if (hovered) tooltip = List.of(title, label("inventory_only_help1"), label("inventory_only_help2"));
        hits.add(new Hit(left, top, RIGHT_EDGE - left, BUTTON_HEIGHT, INVENTORY_ONLY, false));
    }

    private void sourceTabs(GuiGraphicsExtractor gui, List<ItemStack> entries) {
        fill(gui, LEFT_EDGE, 130, RIGHT_EDGE, 131, DIVIDER);
        for (SourceTab candidate : SourceTab.values()) {
            var title = label(candidate.label);
            boolean hovered = inside(candidate.left, TAB_TOP, candidate.width, BUTTON_HEIGHT);
            widget(gui, candidate.left, TAB_TOP, candidate.width, hovered, true, candidate == tab);
            centeredText(gui, shorten(title, candidate.width - 6), candidate.left, TAB_TOP + 5, candidate.width, INK);
            if (hovered) tooltip = List.of(title, label(candidate.label + "_help"));
            hits.add(new Hit(candidate.left, TAB_TOP, candidate.width, BUTTON_HEIGHT, TAB_ACTION + candidate.ordinal(), false));
        }
        boolean canSuggest = !entries.isEmpty() && editor.face(editor.selected) != null;
        button(gui, 156, TAB_TOP, 51, label("nearby_short"), SUGGEST, canSuggest, false, label("nearby_help"));
        boolean rotate = PaletteItem.getRotate(editor.draft);
        button(gui, 210, TAB_TOP, 62, label("rotate_short"), ROTATE, true, rotate,
                label(rotate ? "rotate_on" : "rotate_off"));
    }

    boolean showsCatalog() { return editor.showsInventory(); }
    boolean showsAllBlocks() { return tab == SourceTab.ALL_BLOCKS; }

    void setQuery(String query) {
        this.query = query.strip().toLowerCase(Locale.ROOT).replace('_', ' ');
        catalogPage = 0;
        catalogResults = PhysicalPaletteEditor.catalog().stream()
                .filter(item -> tab == SourceTab.ALL_BLOCKS || editor.catalogCount(item) > 0)
                .filter(this::matchesQuery).toList();
    }

    private boolean matchesQuery(Item item) {
        if (query.isEmpty()) return true;
        String name = item.getDefaultInstance().getHoverName().getString().toLowerCase(Locale.ROOT);
        String id = BuiltInRegistries.ITEM.getKey(item).toString().replace('_', ' ');
        return name.contains(query) || id.contains(query);
    }

    private void catalog(GuiGraphicsExtractor gui) {
        boolean all = showsAllBlocks();
        int columns = all ? CATALOG_COLUMNS : 4;
        int pageSize = columns * 2;
        int pages = Math.max(1, (catalogResults.size() + pageSize - 1) / pageSize);
        int pagerTop = all ? SEARCH_TOP : 192;
        int pagerLeft = all ? 182 : INVENTORY_SEARCH_LEFT;
        button(gui, pagerLeft, pagerTop, 18, Compat.literal("‹"), CATALOG_PREV,
                catalogPage > 0, false, label("previous_page"));
        centeredText(gui, label("page_count", catalogPage + 1, pages), pagerLeft + 18, pagerTop + 5,
                254 - pagerLeft - 18, INK);
        button(gui, 254, pagerTop, 18, Compat.literal("›"), CATALOG_NEXT,
                catalogPage + 1 < pages, false, label("next_page"));
        if (catalogResults.isEmpty()) {
            caption(gui, label(query.isEmpty() ? "no_stock" : "no_results"), all ? LEFT_EDGE : INVENTORY_SEARCH_LEFT,
                    CATALOG_TOP + 6, all ? 260 : INVENTORY_SEARCH_WIDTH);
            return;
        }
        int first = catalogPage * pageSize;
        for (int index = first; index < Math.min(first + pageSize, catalogResults.size()); index++) {
            int local = index - first;
            int px = (all ? LEFT_EDGE : INVENTORY_SEARCH_LEFT + 2) + local % columns * 20;
            int py = all ? CATALOG_TOP + local / columns * 22 : 154 + local / columns * 18;
            var item = catalogResults.get(index);
            var stack = item.getDefaultInstance();
            int count = editor.catalogCount(item);
            boolean hovered = inside(px, py, 18, 18);
            fill(gui, px, py, px + 18, py + 18, hovered ? OUTLINE : DIVIDER);
            fill(gui, px + 1, py + 1, px + 17, py + 17, hovered ? 0xfff2f2fc : 0xffa6a6a6);
            gui.item(stack, x + px + 1, y + py + 1);
            if (hovered) tooltip = List.of(stack.getHoverName(), label(count == 0 ? "missing" : "available", count)
                    .copy().withStyle(count == 0 ? ChatFormatting.RED : ChatFormatting.GREEN), label("add_choice"));
            hits.add(new Hit(px, py, 18, 18, CATALOG_RESULT + index, false));
        }
    }

    private void stepper(GuiGraphicsExtractor gui, Component value, int less, int more,
            boolean canDecrease, boolean canIncrease, Component help) {
        button(gui, 184, DETAILS_TOP, 14, Compat.literal("−"), less, canDecrease, false, help);
        button(gui, 258, DETAILS_TOP, 14, Compat.literal("+"), more, canIncrease, false, help);
        if (inside(198, DETAILS_TOP, 60, BUTTON_HEIGHT)) tooltip = List.of(value, help);
        centeredText(gui, shorten(value, 58), 198, DETAILS_TOP + 5, 60, INK);
    }

    private void gradientPreview(GuiGraphicsExtractor gui, List<ItemStack> entries) {
        boolean reverse = PaletteItem.reversed(editor.draft);
        boolean horizontal = PaletteItem.horizontal(editor.draft);
        int first = reverse ? entries.size() - 1 : 0;
        int last = reverse ? 0 : entries.size() - 1;
        sampleImage(gui, entries.get(first), editor.face(first), LEFT_EDGE, FOOTER_TOP + 1);
        centeredText(gui, Compat.literal(horizontal ? "→" : "↑"), 28, FOOTER_TOP + 5, 26, INK);
        sampleImage(gui, entries.get(last), editor.face(last), 54, FOOTER_TOP + 1);
        if (inside(LEFT_EDGE, FOOTER_TOP, 58, BUTTON_HEIGHT)) {
            tooltip = List.of(label(horizontal ? "preview_horizontal" : "preview_vertical"),
                    label("preview_range", entries.get(first).getHoverName(), entries.get(last).getHoverName()));
        }
    }

    private Component patternLabel(PaletteMode mode) {
        return mode == PaletteMode.VERTICAL_GRADIENT
                ? label(PaletteItem.horizontal(editor.draft) ? "horizontal_gradient" : "vertical_gradient") : mode.label();
    }

    private void dropdown(GuiGraphicsExtractor gui, Component value, Component help) {
        caption(gui, label("pattern"), LEFT_EDGE, 30, PATTERN_WIDTH);
        int right = LEFT_EDGE + PATTERN_WIDTH;
        boolean hovered = inside(LEFT_EDGE, DROPDOWN_TOP, PATTERN_WIDTH, BUTTON_HEIGHT);
        widget(gui, LEFT_EDGE, DROPDOWN_TOP, PATTERN_WIDTH, hovered || patternOpen, true, false);
        text(gui, shorten(value, PATTERN_WIDTH - 20), LEFT_EDGE + 5, DROPDOWN_TOP + 5, INK);
        for (int row = 0; row < 3; row++) {
            int arrowY = DROPDOWN_TOP + 8 + (patternOpen ? 2 - row : row);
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

    private List<Option> options() {
        var mode = PaletteItem.getMode(editor.draft);
        boolean horizontal = PaletteItem.horizontal(editor.draft);
        return List.of(
                new Option(PaletteMode.RANDOM.label(), PATTERN_RANDOM, mode == PaletteMode.RANDOM, patternHelp(PaletteMode.RANDOM)),
                new Option(PaletteMode.ROUND_ROBIN.label(), PATTERN_SEQUENTIAL, mode == PaletteMode.ROUND_ROBIN,
                        patternHelp(PaletteMode.ROUND_ROBIN)),
                new Option(label("vertical_gradient"), PATTERN_GRADIENT, mode == PaletteMode.VERTICAL_GRADIENT && !horizontal,
                        label("vertical_help")),
                new Option(label("horizontal_gradient"), PATTERN_HORIZONTAL, mode == PaletteMode.VERTICAL_GRADIENT && horizontal,
                        label("horizontal_help")),
                new Option(PaletteMode.ORGANIC_PATCHES.label(), PATTERN_ORGANIC, mode == PaletteMode.ORGANIC_PATCHES,
                        patternHelp(PaletteMode.ORGANIC_PATCHES)));
    }

    private int optionWidth(List<Option> options) {
        int width = PATTERN_WIDTH;
        for (Option option : options) width = Math.max(width, font.width(option.label) + 24);
        return Math.min(width, RIGHT_EDGE - LEFT_EDGE);
    }

    private void drawDropdownOptions(GuiGraphicsExtractor gui) {
        var options = options();
        int width = optionWidth(options);
        int left = LEFT_EDGE;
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
        if (face == null) gui.item(stack, x + px, y + py);
        else faceImage(gui, face, px, py);
    }

    private void faceImage(GuiGraphicsExtractor gui, Pigments.Face face, int px, int py) {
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
        if (inside(LEFT_EDGE, DROPDOWN_TOP, PATTERN_WIDTH, BUTTON_HEIGHT)) {
            patternOpen = !patternOpen;
            return true;
        }
        if (!dismissDropdown()) return false;
        var options = options();
        if (inside(LEFT_EDGE, OPTION_TOP, optionWidth(options), options.size() * OPTION_HEIGHT)) {
            action(options.get((my - OPTION_TOP) / OPTION_HEIGHT).action);
        }
        return true;
    }

    boolean dismissDropdown() {
        if (!patternOpen) return false;
        patternOpen = false;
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
        if (id >= TAB_ACTION && id < CATALOG_PREV) {
            tab = SourceTab.values()[id - TAB_ACTION];
            editor.browseCatalog = showsAllBlocks();
            setQuery(query);
            return;
        }
        if (id == CATALOG_PREV || id == CATALOG_NEXT) {
            catalogPage += id == CATALOG_PREV ? -1 : 1;
            return;
        }
        if (id >= CATALOG_RESULT) {
            int index = id - CATALOG_RESULT;
            if (index < catalogResults.size()) {
                String itemId = BuiltInRegistries.ITEM.getKey(catalogResults.get(index)).toString();
                if (menu.pickCatalogItem(menu.playerInventory.player, itemId)) {
                    ClientNetworking.SendPaletteCatalogPick(menu.containerId, itemId);
                }
            }
            return;
        }
        if (editor.action(menu, menu.playerInventory.player, id)) send.accept(id);
    }
}
