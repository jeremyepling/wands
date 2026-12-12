package net.nicguzzo.wands.client.screens;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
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
    static final int WIDTH = 284, HEIGHT = 195;
    private static final int LEFT_EDGE = 12, RIGHT_EDGE = WIDTH - 12;
    private static final int BUTTON_HEIGHT = 20;
    private static final int SWATCH_LEFT = 8, SWATCHES_PER_PAGE = 8, SWATCH_TOP = 33, SWATCH_SIZE = 18;
    private static final int FOOTER_TOP = 171;
    private static final int OPTION_HEIGHT = 20;
    private static final int PATTERN_LEFT = 55, PATTERN_TOP = 7, PATTERN_WIDTH = 110;
    private static final int OPTIONS_TOP = PATTERN_TOP + BUTTON_HEIGHT + 1;
    static final int SEARCH_LEFT = LEFT_EDGE, SEARCH_TOP = 62, SEARCH_WIDTH = 180;
    static final int SEARCH_HEIGHT = 16;
    private static final int INVENTORY_LEFT = 200, CATALOG_LEFT = 20, CATALOG_TOP = 85, PAGER_LEFT = 249;
    private static final int CATALOG_FRAME_TOP = 79, CATALOG_FRAME_BOTTOM = 163;
    private static final int CATALOG_COLUMNS = 12, PAGE_SIZE = CATALOG_COLUMNS * 4;
    private static final int FOCUS_SEARCH = 199, CATALOG_PREV = 203, CATALOG_NEXT = 204, CATALOG_RESULT = 210;
    private static final int INK = 0xff404040, WHITE = 0xffffffff, MISSING = 0xffa2413e;
    private static final RcId CHEST = RcId.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final RcId SEARCH = RcId.withDefaultNamespace("textures/gui/container/creative_inventory/tab_item_search.png");
    //? if >= 1.21 {
    private static final RcId BUTTON = RcId.withDefaultNamespace("widget/button");
    private static final RcId BUTTON_HOVERED = RcId.withDefaultNamespace("widget/button_highlighted");
    private static final RcId BUTTON_DISABLED = RcId.withDefaultNamespace("widget/button_disabled");
    private static final RcId CHECKBOX = RcId.withDefaultNamespace("textures/gui/sprites/widget/checkbox.png");
    private static final RcId CHECKBOX_HOVER = RcId.withDefaultNamespace("textures/gui/sprites/widget/checkbox_highlighted.png");
    private static final RcId CHECKED = RcId.withDefaultNamespace("textures/gui/sprites/widget/checkbox_selected.png");
    private static final RcId CHECKED_HOVER = RcId.withDefaultNamespace("textures/gui/sprites/widget/checkbox_selected_highlighted.png");
    //? } else {
    /*private static final RcId WIDGETS = RcId.withDefaultNamespace("textures/gui/widgets.png");
    private static final RcId CHECKBOX = RcId.withDefaultNamespace("textures/gui/checkbox.png");
    *///? }

    private record Hit(int x, int y, int w, int h, int action, boolean swatch) {}
    private record Option(Component label, int action, boolean selected, Component help) {}

    private record Choice(Item item, Pigments.Face face, int rank) {}

    private final List<Hit> hits = new ArrayList<>();
    private final PaletteMenu menu;
    private final PhysicalPaletteEditor editor;
    private final Font font;
    private final int x, y;
    private final IntConsumer send;
    private final Runnable focusSearch, clearSearch;
    private int mx, my;
    private List<Component> tooltip = List.of();
    private int dragFrom = -1;
    private Hit catalogPress;
    private boolean controlPressed;
    private boolean patternOpen;
    private String query = "";
    private List<Choice> results = List.of();
    private List<Pigments.Face> similarFaces;
    private int catalogPage;

    PhysicalPalettePanel(PaletteMenu menu, Font font, int x, int y, IntConsumer send, Runnable focusSearch, Runnable clearSearch) {
        this.menu = menu;
        this.editor = menu.physical;
        this.font = font;
        this.x = x;
        this.y = y;
        this.send = send;
        this.focusSearch = focusSearch;
        this.clearSearch = clearSearch;
        setQuery("");
    }

    private static Component label(String key, Object... args) {
        return Compat.translatable("palette.wands." + key, args);
    }

    void drawBackground(GuiGraphicsExtractor gui) {
        container(gui, 0, 0, WIDTH, HEIGHT);
        Compat.blitRegion(gui, SEARCH, x + SEARCH_LEFT, y + SEARCH_TOP, SEARCH_WIDTH, SEARCH_HEIGHT,
                80, 4, 90, 12, 256, 256);
    }

    // Resize the flat parts of the chest texture, keeping its four-pixel corner bevels intact.
    private void container(GuiGraphicsExtractor gui, int left, int top, int width, int height) {
        containerRow(gui, left, top, width, 4, 0, 4);
        containerRow(gui, left, top + 4, width, height - 8, 8, 1);
        containerRow(gui, left, top + height - 4, width, 4, 218, 4);
    }

    private void containerRow(GuiGraphicsExtractor gui, int left, int top, int width, int height, int v, int sourceHeight) {
        Compat.blitRegion(gui, CHEST, x + left, y + top, 4, height, 0, v, 4, sourceHeight, 256, 256);
        Compat.blitRegion(gui, CHEST, x + left + 4, y + top, width - 8, height, 4, v, 168, sourceHeight, 256, 256);
        Compat.blitRegion(gui, CHEST, x + left + width - 4, y + top, 4, height, 172, v, 4, sourceHeight, 256, 256);
    }

    private void slot(GuiGraphicsExtractor gui, int left, int top) {
        Compat.blit(gui, CHEST, x + left, y + top, 7, 17, 18, 18, 256, 256);
    }

    boolean overSearch(double mouseX, double mouseY) {
        double left = x + SEARCH_LEFT, top = y + SEARCH_TOP;
        return mouseX >= left && mouseX < left + SEARCH_WIDTH && mouseY >= top && mouseY < top + SEARCH_HEIGHT;
    }

    void draw(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        mx = mouseX - x;
        my = mouseY - y;
        tooltip = List.of();
        hits.clear();
        edit(gui);
        if (patternOpen) {
            tooltip = List.of();
            drawDropdownOptions(gui);
        }
        if (catalogPress != null && !inside(catalogPress.x, catalogPress.y, catalogPress.w, catalogPress.h)) {
            int index = catalogPress.action - CATALOG_RESULT;
            gui.item(results.get(index).item.getDefaultInstance(), mouseX - 8, mouseY - 8);
        } else if (!tooltip.isEmpty()) Compat.renderComponentTooltip(gui, font, tooltip, mouseX, mouseY);
    }

    private void edit(GuiGraphicsExtractor gui) {
        var entries = editor.swatches();
        var mode = PaletteItem.getMode(editor.draft);
        boundedText(gui, Compat.translatable("item.wands.palette"), SWATCH_LEFT, PATTERN_TOP + 5, PATTERN_LEFT - SWATCH_LEFT - 3, INK);
        dropdown(gui, patternLabel(mode), patternHelp(mode));
        if (mode == PaletteMode.GRADIENT) {
            button(gui, 199, PATTERN_TOP, 37, label("band", editor.targetBand + 1), BAND, label("band_help"));
            button(gui, 237, PATTERN_TOP, 35, label("convert"), CONVERT, label("convert_help"));
        }

        int missing = swatches(gui, entries);
        if (!entries.isEmpty()) swatchControls(gui, entries, mode);
        inventoryFilter(gui);
        catalog(gui);

        boolean canSaveOriginal = !editor.automatic || editor.source == null;
        if (canSaveOriginal) {
            button(gui, 189, FOOTER_TOP, 30, label("save"), SAVE, !entries.isEmpty(), label("save_help"));
        }
        button(gui, 220, FOOTER_TOP, 52, label("save_new"), SAVE_NEW, !entries.isEmpty(),
                label("save_new_help"));
        if (menu.saveFailed() || missing > 0) {
            var status = menu.saveFailed() ? label("full") : label("missing_count", missing);
            int statusWidth = mode == PaletteMode.GRADIENT && !entries.isEmpty() ? 80 : 172;
            boundedText(gui, status, LEFT_EDGE, FOOTER_TOP + 5, statusWidth, 0xff843a34);
            if (inside(LEFT_EDGE, FOOTER_TOP, statusWidth, BUTTON_HEIGHT)) {
                tooltip = List.of(status, label(menu.saveFailed() ? "full_help" : "missing_help"));
            }
        }
    }

    private int swatches(GuiGraphicsExtractor gui, List<ItemStack> entries) {
        int missing = 0;
        int start = editor.selected / SWATCHES_PER_PAGE * SWATCHES_PER_PAGE;
        for (int i = 0; i < entries.size(); i++) {
            int count = menu.availableCount(i);
            if (count == 0) missing++;
            if (i < start || i >= start + SWATCHES_PER_PAGE) continue;
            int px = SWATCH_LEFT + 19 * (i - start);
            var stack = entries.get(i);
            boolean hovered = inside(px, SWATCH_TOP, SWATCH_SIZE, SWATCH_SIZE + 3);
            if (i == editor.selected) fill(gui, px - 1, SWATCH_TOP - 1, px + 19, SWATCH_TOP + 19, WHITE);
            slot(gui, px, SWATCH_TOP);
            sampleImage(gui, stack, editor.face(i), px + 1, SWATCH_TOP + 1);
            if (hovered) fill(gui, px + 1, SWATCH_TOP + 1, px + 17, SWATCH_TOP + 17, 0x80ffffff);
            if (count >= 0) {
                fill(gui, px + 1, SWATCH_TOP + 19, px + 17, SWATCH_TOP + 21,
                        count > 0 ? 0xff417040 : MISSING);
            }
            if (count == 0) {
                fill(gui, px + 11, SWATCH_TOP, px + 18, SWATCH_TOP + 9, MISSING);
                fill(gui, px + 14, SWATCH_TOP + 1, px + 15, SWATCH_TOP + 5, 0xffffffff);
                fill(gui, px + 14, SWATCH_TOP + 6, px + 15, SWATCH_TOP + 7, 0xffffffff);
            }
            if (hovered) tooltip = List.of(stack.getHoverName());
            hits.add(new Hit(px, SWATCH_TOP, SWATCH_SIZE, SWATCH_SIZE, i, true));
        }
        if (editor.canAppend()) {
            int left = appendLeft();
            boolean hovered = inside(left, SWATCH_TOP, SWATCH_SIZE, SWATCH_SIZE);
            slot(gui, left, SWATCH_TOP);
            if (hovered) fill(gui, left + 1, SWATCH_TOP + 1, left + 17, SWATCH_TOP + 17, 0x80ffffff);
            centeredText(gui, Compat.literal("+"), left, SWATCH_TOP + 5, SWATCH_SIZE, INK);
            if (hovered) tooltip = List.of(label("add_block"), label("drop_swatch"));
            hits.add(new Hit(left, SWATCH_TOP, SWATCH_SIZE, SWATCH_SIZE, FOCUS_SEARCH, false));
        }
        if (entries.isEmpty()) {
            caption(gui, label(editor.source != null && editor.inventorySource() && editor.automatic ? "empty_ramp" : "blank"),
                    SWATCH_LEFT + 23, SWATCH_TOP + 5, RIGHT_EDGE - LEFT_EDGE - 23);
        }
        return missing;
    }

    private int appendLeft() {
        int start = editor.selected / SWATCHES_PER_PAGE * SWATCHES_PER_PAGE;
        return SWATCH_LEFT + 19 * Math.min(SWATCHES_PER_PAGE, editor.swatches().size() - start);
    }

    Rect2i dropArea() {
        if (patternOpen || !editor.canAppend()) return null;
        return new Rect2i(x + appendLeft(), y + SWATCH_TOP, SWATCH_SIZE, SWATCH_SIZE);
    }

    private void swatchControls(GuiGraphicsExtractor gui, List<ItemStack> entries, PaletteMode mode) {
        int selected = editor.selected;
        int start = selected / SWATCHES_PER_PAGE * SWATCHES_PER_PAGE;
        if (start > 0) button(gui, 169, PATTERN_TOP, 13, Compat.literal("‹"), start - 1, label("previous_swatches"));
        if (start + SWATCHES_PER_PAGE < entries.size()) {
            button(gui, 184, PATTERN_TOP, 13, Compat.literal("›"), start + SWATCHES_PER_PAGE, label("next_swatches"));
        }
        button(gui, 184, SWATCH_TOP, 12, Compat.literal("⇄"), REVERSE_SWATCHES,
                entries.size() >= 2, label("reverse_help"));
        button(gui, 197, SWATCH_TOP, 12, Compat.literal("‹"), LEFT, selected > 0, label("move_left"));
        button(gui, 210, SWATCH_TOP, 12, Compat.literal("›"), RIGHT,
                selected + 1 < entries.size(), label("move_right"));
        button(gui, 223, SWATCH_TOP, 12, Compat.literal("×"), REMOVE, label("remove_swatch"));
        if (mode == PaletteMode.GRADIENT) {
            int height = PaletteItem.getGradientHeight(editor.draft);
            var help = label("height_help");
            var value = label("height", height);
            button(gui, 96, FOOTER_TOP, 14, Compat.literal("−"), HEIGHT_LESS, height > 1, help);
            button(gui, 170, FOOTER_TOP, 14, Compat.literal("+"), HEIGHT_MORE, height < 1000, help);
            if (inside(110, FOOTER_TOP, 60, BUTTON_HEIGHT)) tooltip = List.of(value, help);
            centeredText(gui, shorten(value, 58), 110, FOOTER_TOP + 5, 60, INK);
        } else if (mode != PaletteMode.ROUND_ROBIN) {
            int weight = entries.get(selected).getCount();
            var help = weightHelp(mode);
            button(gui, 237, SWATCH_TOP, 11, Compat.literal("−"), LESS, weight > 1, help);
            centeredText(gui, Compat.literal(Integer.toString(weight)), 248, SWATCH_TOP + 5, 12, INK);
            button(gui, 260, SWATCH_TOP, 12, Compat.literal("+"), MORE, weight < 64, help);
            if (inside(248, SWATCH_TOP, 12, BUTTON_HEIGHT)) {
                tooltip = List.of(label("share", weight), help);
            }
        }
    }

    private Component weightHelp(PaletteMode mode) {
        return label(mode == PaletteMode.VERTICAL_GRADIENT ? "weight_gradient_help"
                : mode == PaletteMode.ORGANIC_PATCHES ? "weight_patches_help" : "weight_random_help");
    }

    private void inventoryFilter(GuiGraphicsExtractor gui) {
        container(gui, LEFT_EDGE - 3, CATALOG_FRAME_TOP, RIGHT_EDGE - LEFT_EDGE + 6, CATALOG_FRAME_BOTTOM - CATALOG_FRAME_TOP);
        boolean checked = editor.inventorySource();
        boolean hovered = inside(INVENTORY_LEFT, SEARCH_TOP, RIGHT_EDGE - INVENTORY_LEFT, SEARCH_HEIGHT);
        //? if >= 1.21 {
        RcId texture = checked ? (hovered ? CHECKED_HOVER : CHECKED) : (hovered ? CHECKBOX_HOVER : CHECKBOX);
        Compat.blitRegion(gui, texture, x + INVENTORY_LEFT, y + SEARCH_TOP, 16, 16, 0, 0, 20, 20, 20, 20);
        //? } else {
        /*Compat.blitRegion(gui, CHECKBOX, x + INVENTORY_LEFT, y + SEARCH_TOP, 16, 16,
                hovered ? 20 : 0, checked ? 20 : 0, 20, 20, 64, 64);
        *///? }
        caption(gui, label("inventory"), INVENTORY_LEFT + 20, SEARCH_TOP + 4, RIGHT_EDGE - INVENTORY_LEFT - 20);
        if (hovered) tooltip = List.of(label("inventory_help"));
        hits.add(new Hit(INVENTORY_LEFT, SEARCH_TOP, RIGHT_EDGE - INVENTORY_LEFT, SEARCH_HEIGHT,
                checked ? SOURCE_ALL_BLOCKS : SOURCE_INVENTORY, false));
    }

    void setQuery(String query) {
        this.query = query.strip().toLowerCase(Locale.ROOT).replace('_', ' ');
        refreshCatalog();
    }

    private void refreshCatalog() {
        catalogPage = 0;
        catalogPress = null;
        hits.removeIf(hit -> hit.action >= CATALOG_PREV);
        var matches = new ArrayList<Choice>();
        similarFaces = editor.swatches().isEmpty() ? null : editor.similar();
        if (similarFaces == null) {
            boolean stocked = editor.inventorySource();
            for (Item item : PhysicalPaletteEditor.catalog()) {
                if ((!stocked || editor.catalogCount(item) > 0) && matchesQuery(item))
                    matches.add(new Choice(item, null, -1));
            }
        } else {
            // Search and paging must preserve the server's unfiltered rank, including directional faces.
            for (int rank = 0; rank < similarFaces.size(); rank++) {
                var face = similarFaces.get(rank);
                var item = Pigments.state(face).getBlock().asItem();
                if (matchesQuery(item)) matches.add(new Choice(item, face, rank));
            }
        }
        results = matches;
    }

    private boolean matchesQuery(Item item) {
        if (query.isEmpty()) return true;
        String name = item.getDefaultInstance().getHoverName().getString().toLowerCase(Locale.ROOT);
        String id = BuiltInRegistries.ITEM.getKey(item).toString().replace('_', ' ');
        return name.contains(query) || id.contains(query);
    }

    private void catalog(GuiGraphicsExtractor gui) {
        if (similarFaces != (editor.swatches().isEmpty() ? null : editor.similar())) refreshCatalog();
        int size = results.size();
        int pages = Math.max(1, (size + PAGE_SIZE - 1) / PAGE_SIZE);
        button(gui, PAGER_LEFT, 100, 20, Compat.literal("↑"), CATALOG_PREV,
                catalogPage > 0, label("previous_page"));
        button(gui, PAGER_LEFT, 122, 20, Compat.literal("↓"), CATALOG_NEXT,
                catalogPage + 1 < pages, label("next_page"));
        if (size == 0) {
            caption(gui, label(!query.isEmpty() ? "no_results" : similarFaces != null ? "no_similar" : "no_stock"), CATALOG_LEFT,
                    CATALOG_TOP + 6, PAGER_LEFT - LEFT_EDGE - 4);
            return;
        }
        int first = catalogPage * PAGE_SIZE;
        for (int index = first; index < Math.min(first + PAGE_SIZE, size); index++) {
            int local = index - first;
            int px = CATALOG_LEFT + local % CATALOG_COLUMNS * 18;
            int py = CATALOG_TOP + local / CATALOG_COLUMNS * 18;
            var result = results.get(index);
            var face = result.face;
            var item = result.item;
            var stack = item.getDefaultInstance();
            int count = editor.catalogCount(item);
            boolean hovered = inside(px, py, 18, 18);
            slot(gui, px, py);
            sampleImage(gui, stack, face, px + 1, py + 1);
            if (hovered) fill(gui, px + 1, py + 1, px + 17, py + 17, 0x80ffffff);
            if (hovered) tooltip = List.of(stack.getHoverName(), label(count == 0 ? "missing" : "available", count)
                    .copy().withStyle(count == 0 ? ChatFormatting.RED : ChatFormatting.GREEN), label("add_choice"));
            hits.add(new Hit(px, py, 18, 18, CATALOG_RESULT + index, false));
        }
    }

    private Component patternLabel(PaletteMode mode) {
        return mode == PaletteMode.VERTICAL_GRADIENT
                ? label(PaletteItem.horizontal(editor.draft) ? "horizontal_gradient" : "vertical_gradient") : mode.label();
    }

    private void dropdown(GuiGraphicsExtractor gui, Component value, Component help) {
        int right = PATTERN_LEFT + PATTERN_WIDTH;
        boolean hovered = inside(PATTERN_LEFT, PATTERN_TOP, PATTERN_WIDTH, BUTTON_HEIGHT);
        widget(gui, PATTERN_LEFT, PATTERN_TOP, PATTERN_WIDTH, hovered, true);
        buttonLabel(gui, shorten(value, PATTERN_WIDTH - 13), PATTERN_LEFT, PATTERN_TOP, PATTERN_WIDTH - 8, true);
        for (int row = 0; row < 3; row++) {
            int arrowY = PATTERN_TOP + 8 + (patternOpen ? 2 - row : row);
            fill(gui, right - 8 + row, arrowY, right - 3 - row, arrowY + 1, WHITE);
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
        return Math.min(width, RIGHT_EDGE - PATTERN_LEFT);
    }

    private void drawDropdownOptions(GuiGraphicsExtractor gui) {
        var options = options();
        int width = optionWidth(options);
        int left = PATTERN_LEFT;
        int top = OPTIONS_TOP;
        for (int index = 0; index < options.size(); index++) {
            Option option = options.get(index);
            int row = top + index * OPTION_HEIGHT;
            boolean hovered = inside(left, row, width, OPTION_HEIGHT);
            widget(gui, left, row, width, hovered, true);
            if (option.selected) gui.text(font, Compat.literal("✔"), x + left + 4, y + row + 6, WHITE, true);
            buttonLabel(gui, shorten(option.label, width - 24), left + 8, row, width - 8, true);
            if (hovered) tooltip = List.of(option.label, option.help);
        }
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
        boundedText(gui, value, px, py, width, INK);
    }

    private void widget(GuiGraphicsExtractor gui, int px, int py, int width, boolean hovered, boolean enabled) {
        //? if >= 1.21 {
        var sprite = !enabled ? BUTTON_DISABLED : hovered ? BUTTON_HOVERED : BUTTON;
        //? if >= 26.4 {
        /*gui.blitSprite(net.minecraft.client.gui.GuiPipeline.TEXTURED, sprite.id(), x + px, y + py, width, BUTTON_HEIGHT);
        *///? } else if >= 1.21.11 {
        gui.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, sprite.id(), x + px, y + py, width, BUTTON_HEIGHT);
        //? } else {
        /*gui.blitSprite(sprite.id(), x + px, y + py, width, BUTTON_HEIGHT);
        *///? }
        //? } else {
        /*int v = !enabled ? 46 : hovered ? 86 : 66;
        int half = width / 2;
        Compat.blit(gui, WIDGETS, x + px, y + py, 0, v, half, BUTTON_HEIGHT, 256, 256);
        Compat.blit(gui, WIDGETS, x + px + half, y + py, 200 - (width - half), v, width - half, BUTTON_HEIGHT, 256, 256);
        *///? }
    }

    private void buttonLabel(GuiGraphicsExtractor gui, Component value, int px, int py, int width, boolean enabled) {
        gui.text(font, value, x + px + (width - font.width(value)) / 2, y + py + (BUTTON_HEIGHT - 8) / 2,
                enabled ? WHITE : 0xffa0a0a0, true);
    }

    private void button(GuiGraphicsExtractor gui, int px, int py, int width, Component value, int action, Component help) {
        button(gui, px, py, width, value, action, true, help);
    }

    private void button(GuiGraphicsExtractor gui, int px, int py, int width, Component value, int action,
            boolean enabled, Component help) {
        boolean hovered = inside(px, py, width, BUTTON_HEIGHT);
        widget(gui, px, py, width, hovered, enabled);
        var visible = shorten(value, width - (width <= 14 ? 4 : 6));
        buttonLabel(gui, visible, px, py, width, enabled);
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
        catalogPress = null;
        controlPressed = false;
        if (clickDropdown()) {
            controlPressed = true;
            return true;
        }
        for (Hit hit : hits) {
            if (!inside(hit.x, hit.y, hit.w, hit.h)) continue;
            controlPressed = true;
            if (hit.action < 0) return true;
            if (hit.action >= CATALOG_RESULT) {
                catalogPress = hit;
                return true;
            }
            action(hit.action);
            if (hit.swatch) dragFrom = hit.action;
            return true;
        }
        return false;
    }

    private boolean clickDropdown() {
        if (inside(PATTERN_LEFT, PATTERN_TOP, PATTERN_WIDTH, BUTTON_HEIGHT)) {
            patternOpen = !patternOpen;
            return true;
        }
        if (!dismissDropdown()) return false;
        var options = options();
        if (inside(PATTERN_LEFT, OPTIONS_TOP, optionWidth(options), options.size() * OPTION_HEIGHT)) {
            action(options.get((my - OPTIONS_TOP) / OPTION_HEIGHT).action);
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
        mx = mouseX - x;
        my = mouseY - y;
        boolean onOutline = !patternOpen && editor.canAppend() && inside(appendLeft(), SWATCH_TOP, SWATCH_SIZE, SWATCH_SIZE);
        if (!controlPressed) return false;
        controlPressed = false;
        if (catalogPress != null) {
            Hit from = catalogPress;
            catalogPress = null;
            if (onOutline || inside(from.x, from.y, from.w, from.h)) action(from.action);
            return true;
        }
        if (dragFrom < 0) return true;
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
        if (id == FOCUS_SEARCH) {
            focusSearch.run();
            return;
        }
        if (id == CATALOG_PREV || id == CATALOG_NEXT) {
            catalogPage += id == CATALOG_PREV ? -1 : 1;
            return;
        }
        if (id >= CATALOG_RESULT) {
            int index = id - CATALOG_RESULT;
            if (index >= results.size()) return;
            var choice = results.get(index);
            if (choice.face != null) pickCatalogItem(PaletteMenu.similarPick(choice.rank));
            else pickCatalogItem(choice.item);
            return;
        }
        if (editor.action(menu, menu.playerInventory.player, id)) {
            send.accept(id);
            if (id == SOURCE_INVENTORY || id == SOURCE_ALL_BLOCKS) refreshCatalog();
        }
    }

    void pickCatalogItem(Item item) {
        pickCatalogItem(BuiltInRegistries.ITEM.getKey(item).toString());
    }

    private void pickCatalogItem(String itemId) {
        if (menu.pickCatalogItem(menu.playerInventory.player, itemId)) {
            ClientNetworking.SendPaletteCatalogPick(menu.containerId, itemId);
            clearSearch.run();
        }
    }
}
