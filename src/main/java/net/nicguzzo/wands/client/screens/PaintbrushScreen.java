package net.nicguzzo.wands.client.screens;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
//?if >=1.21.11 {
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//?}
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.nicguzzo.wands.client.PaintClient;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.networking.ClientNetworking;
import net.nicguzzo.wands.paint.BrushMix;
import net.nicguzzo.wands.paint.BrushDepth;
import net.nicguzzo.wands.paint.BrushMix.Pattern;
import net.nicguzzo.wands.paint.BrushSuggestions;
import net.nicguzzo.wands.paint.PaintSelection;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.paint.PaintStyle;


import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A non-pausing brush draft over the actual selected surface. Only Use mix writes the brush. */
public final class PaintbrushScreen extends Screen {
    private static final int WHITE = 0xffffffff, MUTED = 0xffc4c4c4, HIGHLIGHT = 0xffe0e0e0;
    private static final int PANEL = 148, COLS = 6, CELL = 21;
    private final PaintSelection selection;
    private final int slot;
    private final BlockState sample;
    private final BrushMix saved, initial;
    private final ItemStack draft;
    private final boolean sampling;
    private final PaintStyle originalStyle;
    private final int originalValue;
    private final List<Hit> hits = new ArrayList<>();
    private record Hit(int x, int y, int w, int h, Runnable click) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x+w && my >= y && my < y+h;
        }
    }
    private Map<Item, Integer> stock;
    private final Map<Item, Integer> needed = new LinkedHashMap<>();
    private Map<BlockPos, BlockState> plan = Map.of();
    private BrushSuggestions suggestions;
    private BrushMix mix, shown;
    private boolean edited;
    private boolean darker, depthOpen;
    private BrushDepth depth;
    private BrushDepth.Kind choosingShape;
    private List<Block> shapeChoices = List.of();
    private int shapeRow;
    private BrushMix automatic;
    private int intensity, shownIntensity = -1, editing = -1, row;
    private boolean inventory, comparing, collapsed, dragging, patternOpen;
    private EditBox search;
    private record PickerRow(String section, List<Block> blocks) {}
    private final List<PickerRow> choices = new ArrayList<>();
    private int mx, my, tipX;
    private Component tip;

    public PaintbrushScreen(PaintSelection selection, int slot, Player player, BlockState sampled,
                            BrushMix active, Map<BlockPos, BlockState> visible) {
        super(label("title"));
        this.selection = selection;
        this.slot = slot;
        draft = player.getMainHandItem().copy();
        saved = BrushMix.read(draft);
        depth = BrushDepth.read(draft);
        darker = sampled == null && PaintService.darker(draft);
        sampling = sampled != null;
        initial = sampling ? null : active;
        mix = initial;
        sample = sampled != null ? sampled : saved != null ? saved.main().defaultBlockState() : selection.anchorState();
        inventory = !selection.creative();
        originalStyle = sampling ? PaintStyle.TEXTURE : PaintService.scrollStyle(player, draft, selection);
        originalValue = intensity = PaintService.scrollValue(draft, selection, originalStyle);
        if (!sampling) {
            shown = mix;
            shownIntensity = intensity;
            setPlan(visible);
        }
    }

    public BrushMix mix() { return mix; }
    public int intensity() { return intensity; }
    public boolean darker() { return darker; }
    public BrushDepth depth() { return depth; }

    private static Component label(String key, Object... args) {
        return Compat.translatable("brush.wands." + key, args);
    }

    @Override
    protected void init() {
        search = new EditBox(font, 12, 54, 126, 16, Compat.translatable("palette.wands.search_blocks"));
        search.setHint(Compat.translatable("palette.wands.search_blocks"));
        search.setResponder(q -> refreshChoices());
        search.setVisible(editing >= 0);
        addWidget(search);
        if (choosingShape != null) pickShape(choosingShape);
            else if (editing >= 0) refreshChoices();
        if (selection.creative() && suggestions == null) rebuild(Map.of());
    }

    public void stock(Map<Item, Integer> counts) {
        stock = counts;
        rebuild(counts);
    }

    private void rebuild(Map<Item, Integer> counts) {
        suggestions = new BrushSuggestions(minecraft.level, selection, sample, counts);
        if (sampling && mix == null) mix = suggestedMix();
        if (mix == null && editing < 0) updateAutomaticRows();
        if (choosingShape != null) pickShape(choosingShape);
            else if (editing >= 0) refreshChoices();
        preview(mix);
    }

    private BrushMix suggestedMix() {
        int seed = mix == null ? 0 : mix.seed();
        Pattern pattern = mix != null ? mix.pattern() : saved != null ? saved.pattern() : Pattern.PATCHES;
        BrushMix original = !inventory && initial != null ? initial : suggestions.original(inventory);
        return original.withSeed(seed).withPattern(pattern);
    }

    private void selectTone(boolean value) {
        if (darker == value) return;
        darker = value;
        PaintService.setDarker(draft, darker);
        shown = null;
        if (mix == null) previewAutomatic();
        else preview(mix);
    }

    private void previewAutomatic() {
        setPlan(PaintService.preview(minecraft.player, selection, null, draft).changes());
        shown = null;
        if (editing < 0) updateAutomaticRows();
        if (!comparing) PaintClient.preview(this, plan);
    }

    // Older effect brushes have a live plan but no stored mix. Edit the actual materials
    // in that plan, leaving the effect intact until a row or pattern changes.
    private void updateAutomaticRows() {
        var blocks = plan.values().stream().map(BlockState::getBlock).filter(b -> !BrushDepth.shape(b)).distinct()
                .sorted((a, b) -> Integer.compare(needed.get(b.asItem()), needed.get(a.asItem())))
                .limit(BrushMix.MAX_BLOCKS).toList();
        automatic = blocks.isEmpty() ? suggestedMix() : new BrushMix(blocks, 0, 0, 0, Pattern.PATCHES);
    }

    private BrushMix rowsMix() {
        return mix == null ? automatic : mix;
    }

    private void preview(BrushMix value) {
        if (value == null) {
            if (shown != null) previewAutomatic();
            return;
        }
        if (value.equals(shown) && shownIntensity == intensity) return;
        shown = value;
        shownIntensity = intensity;
        setPlan(PaintService.planMix(minecraft.player, selection, value, intensity, null, darker, depth));
        if (!comparing) PaintClient.preview(this, plan);
    }

    private void setPlan(Map<BlockPos, BlockState> changes) {
        plan = changes;
        needed.clear();
        for (BlockState state : plan.values()) needed.merge(state.getBlock().asItem(), 1, Integer::sum);
    }

    private void compare(boolean original) {
        if (comparing == original) return;
        comparing = original;
        PaintClient.preview(this, original ? Map.of() : plan);
    }

    private void edit(int role) {
        editing = role;
        if (role < 0 && suggestions != null && mix == null && shown == null) updateAutomaticRows();
        search.setVisible(role >= 0);
        setFocused(null);
        search.setFocused(false);
        search.setValue("");
        refreshChoices();
        preview(mix);
    }

    private void refreshChoices() {
        row = 0;
        if (editing < 0) return;
        choices.clear();
        var rows = rowsMix();
        var swaps = suggestions.swaps(rows, editing, inventory, search.getValue());
        if (!search.getValue().isBlank()) {
            addSection("results", swaps.other());
            return;
        }
        var shades = new ArrayList<>(swaps.lighter());
        int anchor = shades.size() / COLS;
        shades.add(referenceBlock());
        shades.addAll(swaps.same());
        shades.addAll(swaps.darker());
        addSection("shades", shades);
        var other = new ArrayList<>(swaps.other());
        other.addAll(swaps.remainingMix());
        addSection("other", other);
        // Start near the selected block even when there are many lighter textures.
        row = Math.max(0, Math.min(choices.size() - rows(), anchor - (rows()-1)/2));
    }

    private Block referenceBlock() {
        var mix = rowsMix();
        return editing < mix.blocks().size() ? mix.blocks().get(editing) : mix.main();
    }

    private void addSection(String section, List<Block> blocks) {
        if (blocks.isEmpty()) return;
        if (!choices.isEmpty()) choices.add(new PickerRow(section, List.of()));
        for (int i = 0; i < blocks.size(); i += COLS)
            choices.add(new PickerRow(section, blocks.subList(i, Math.min(i + COLS, blocks.size()))));
    }

    private void choose(BrushMix value) {
        if (mix == null && originalStyle.hasStrength() && !originalStyle.simple(draft))
            intensity = PaintStyle.TEXTURE.amount(draft, selection);
        edited = true;
        mix = value;
        preview(mix);
    }

    private void save(BrushMix value) {
        if (PaintClient.equipped(minecraft) && PaintClient.selection() == selection) {
            if (mix == null || saved == null && !sampling && mix.equals(initial)) {
                int unit = originalStyle.hasStrength() && !originalStyle.simple(draft) ? 1 : 5;
                ClientNetworking.saveBrushScroll(slot, (intensity - originalValue) / unit, darker, depth);
            } else ClientNetworking.sendBrushMix(slot, value, intensity, darker, depth);
        }
        onClose();
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() {
        PaintClient.closeSidebar(this);
        super.removed();
    }
    @Override public void tick() {
        if (!PaintClient.equipped(minecraft) || PaintClient.selection() != selection) onClose();
    }

    //?if >=26.1 {
    //?if >= 26.4-pre-2 {
    /*@Override public void extractBackground(GuiGraphicsExtractor gui) {
        int x = gui.mouseX(), y = gui.mouseY();
        float delta = 0;
    *///?}else{
    @Override public void extractBackground(GuiGraphicsExtractor gui, int x, int y, float delta) {
    //?}
    //?}else{
    /*@Override public void render(GuiGraphicsExtractor gui, int x, int y, float delta) {
    *///?}
        mx = x;
        my = y;
        hits.clear();
        tip = null;
        tipX = mx;
        if (collapsed) {
            button(gui, 4, 4, 18, 18, Compat.literal(">"), false, () -> collapsed = false);
            return;
        }
        gui.fill(4, 4, PANEL, height-4, 0xff242424);
        gui.fill(PANEL-1, 4, PANEL, height-4, 0xff737373);
        text(gui, title, 8, 10, 55, WHITE);
        button(gui, 131, 7, 13, 14, Compat.literal("<"), false, () -> {
            edit(-1);
            collapsed = true;
        });
        if (suggestions == null) {
            text(gui, label("loading"), 10, 32, 132, MUTED);
            return;
        }
        if (button(gui, 63, 7, 66, 14, null, inventory, () -> {
            inventory = !inventory;
            if (choosingShape != null) pickShape(choosingShape);
            else if (editing >= 0) refreshChoices();
            else if (!depthOpen && !edited && mix != null && (saved == null || sampling)) {
                mix = suggestedMix();
                preview(mix);
            }
        })) tip = Compat.translatable("palette.wands.inventory_help");
        gui.fill(65, 10, 73, 18, 0xff171717);
        if (inventory) gui.fill(67, 12, 71, 16, HIGHLIGHT);
        text(gui, Compat.translatable("palette.wands.inventory"), 75, 10, 53, WHITE);
        if (depthOpen) depthPanel(gui);
        else if (editing < 0) overview(gui);
        else picker(gui, delta);
        if (tip != null) Compat.renderComponentTooltip(gui, font, List.of(tip), tipX, my);
    }

    //?if >=1.21.1 <26.1 {
    /*@Override public void renderBackground(GuiGraphicsExtractor gui, int x, int y, float delta) {}
    *///?}

    private void changeDepth(BrushDepth next) {
        depth = next;
        next.store(draft);
        shown = null;
        if (mix == null) previewAutomatic();
        else preview(mix);
    }

    private void pickShape(BrushDepth.Kind kind) {
        choosingShape = kind;
        shapeRow = 0;
        shapeChoices = kind.choices().stream()
                .filter(b -> !inventory || stock == null || stock.getOrDefault(b.asItem(), 0) > 0).toList();
    }

    private void chooseShape(Block block) {
        changeDepth(depth.with(choosingShape, block));
        choosingShape = null;
    }

    private int shapeRows() { return Math.max(1, (height-96)/CELL); }

    private void depthPanel(GuiGraphicsExtractor gui) {
        button(gui, 10, 26, 132, 20, label(choosingShape == null ? "back_mix" : "back_depth"), false, () -> {
            if (choosingShape != null) choosingShape = null;
            else depthOpen = false;
        });
        if (choosingShape != null) {
            button(gui, 10, 52, 132, 20, label("auto_shape"), depth.override(choosingShape) == null, () -> chooseShape(null));
            int start = shapeRow*COLS;
            for (int i = 0; i < shapeRows()*COLS && start+i < shapeChoices.size(); i++) {
                Block block = shapeChoices.get(start+i);
                int x = 11 + (i%COLS)*CELL, y = 78 + (i/COLS)*CELL;
                if (button(gui, x, y, 20, 20, null, block == depth.override(choosingShape), () -> chooseShape(block)))
                    tip = block.getName();
                gui.item(block.asItem().getDefaultInstance(), x+2, y+2);
            }
            if (shapeChoices.isEmpty()) text(gui, label("empty"), 10, 80, 132, MUTED);
            if (shapeChoices.size() > shapeRows()*COLS) text(gui, label("scroll_shades"), 10, height-18, 132, MUTED);
            return;
        }
        preset(gui, 10, 54, "flat", 0);
        preset(gui, 77, 54, "subtle", 5);
        preset(gui, 10, 78, "worn", 12);
        preset(gui, 77, 78, "ruined", 25);
        button(gui, 10, 102, 20, 20, Compat.literal("-"), false, () -> changeDepth(depth.amount(depth.amount()-1)));
        center(gui, label("depth_amount", depth.amount()), 30, 108, 92, WHITE);
        button(gui, 122, 102, 20, 20, Compat.literal("+"), false, () -> changeDepth(depth.amount(depth.amount()+1)));
        for (BrushDepth.Kind kind : BrushDepth.Kind.values()) {
            int y = 128 + kind.ordinal()*22;
            button(gui, 10, y, 65, 20, null, depth.enabled(kind), () -> changeDepth(depth.toggle(kind)));
            if (depth.enabled(kind)) drawCheck(gui, 14, y+5);
            else gui.fill(14, y+5, 23, y+14, 0xff171717);
            text(gui, label(kind.name().toLowerCase(java.util.Locale.ROOT)), 26, y+6, 46, WHITE);
            Block block = depth.override(kind);
            Component name = block == null ? label("auto_shape") : block.getName();
            if (button(gui, 77, y, 65, 20, name, false, () -> pickShape(kind))) tip = name;
        }
        if (button(gui, 10, 195, 132, 18, label("similar"), depth.similar(),
                () -> changeDepth(depth.toggleSimilar()))) tip = label("similar_help");
        if (depth.similar()) drawCheck(gui, 14, 199);
        if (height >= 262) text(gui, label("depth_hint"), 10, 219, 132, MUTED);
        int y = 235;
        for (var entry : needed.entrySet()) {
            Block block = Block.byItem(entry.getKey());
            if (y+18 > height-28) break;
            if (!BrushDepth.shape(block)) continue;
            gui.item(entry.getKey().getDefaultInstance(), 10, y);
            text(gui, block.getName(), 30, y+4, 80, WHITE);
            text(gui, Compat.literal("x"+entry.getValue()), 112, y+4, 30, MUTED);
            if (my >= y && my < y+18 && mx < PANEL) tip = block.getName();
            y += 18;
        }
        if (height >= 246) button(gui, 10, height-26, 132, 18, label(mix == null ? "keep" : "use"), true, () -> save(mix));
    }

    private void preset(GuiGraphicsExtractor gui, int x, int y, String key, int value) {
        button(gui, x, y, 65, 20, label(key), depth.amount() == value, () -> changeDepth(depth.amount(value)));
    }

    private void overview(GuiGraphicsExtractor gui) {
        BrushMix rows = rowsMix();
        boolean compact = height < 276;
        int header = compact ? 45 : 61;
        int stride = compact ? 18 : 20;
        int patternY = header + 18 + stride * rows.blocks().size();
        if (button(gui, 10, 26, 65, compact ? 17 : 29, label("tone.original"), !darker, () -> selectTone(false)))
            tip = label("tone.original_help");
        if (button(gui, 77, 26, 65, compact ? 17 : 29, label("tone.darker"), darker, () -> selectTone(true)))
            tip = label("tone.darker_help");
        if (!patternOpen) materials(gui, rows, header, stride);
        button(gui, 10, patternY, 132, 16, patternName(rows.pattern()), patternOpen, () -> patternOpen = !patternOpen);
        text(gui, Compat.literal(patternOpen ? "^" : "v"), 132, patternY+4, 8, HIGHLIGHT);
        boolean size = mix == null && originalStyle.hasStrength() && !originalStyle.simple(draft);
        Component amount = size ? label(originalStyle == PaintStyle.ORGANIC_BLEND ? "size" : "reach", intensity)
                : label("intensity", intensity);
        int amountY = patternY + 19;
        int y = Math.max(amountY + 12, height - 64);
        text(gui, amount, 10, amountY, 132, WHITE);
        if (!size && y >= amountY + 19) {
            gui.fill(10, amountY+12, 142, amountY+15, 0xff535353);
            gui.fill(10, amountY+12, 10+132*intensity/100, amountY+15, HIGHLIGHT);
        }
        boolean narrow = y < amountY + 44;
        int h = Math.min(16, height - 41 - y);
        button(gui, 10, narrow ? y : amountY+22, narrow ? 82 : 132, narrow ? h : 18,
                label("depth", depth.amount() == 0 ? label("flat") : Compat.literal(depth.amount()+"%")), depth.active(),
                () -> depthOpen = true);
        if (y >= amountY + 55) text(gui, label("drag"), 10, amountY+45, 132, MUTED);
        if (y >= amountY + 68) text(gui, label("swap_hint"), 10, amountY+58, 132, MUTED);
        button(gui, narrow ? 94 : 10, y, narrow ? 48 : 132, h,
                label(narrow ? "space" : comparing ? "original" : "compare"), comparing, () -> compare(!comparing));
        int missing = 0;
        if (stock != null && !selection.creative())
            for (var entry : needed.entrySet()) missing += Math.max(0, entry.getValue()-stock.getOrDefault(entry.getKey(), 0));
        Component status = missing > 0 ? label("missing", missing) : plan.isEmpty() ? label("unchanged") : label("changes", plan.size());
        text(gui, status, 10, height-39, 132, missing > 0 ? WHITE : MUTED);
        if (saved != null && button(gui, 10, height-26, 35, 18, label("reset"), false, () -> save(null)))
            tip = label("reset_help");
        int left = saved == null ? 10 : 48;
        button(gui, left, height-26, 142-left, 18, label(mix == null ? "keep" : "use"), true, () -> save(mix));
        if (patternOpen) {
            hits.clear();
            tip = null;
            for (Pattern pattern : Pattern.values()) {
                if (button(gui, 10, 66 + pattern.ordinal()*18, 132, 18, patternName(pattern), pattern == rows.pattern(), () -> {
                    patternOpen = false;
                    choose(rows.withPattern(pattern));
                })) tip = label("pattern_help." + pattern.ordinal());
            }
        }
    }

    private static Component patternName(Pattern pattern) {
        return label("pattern." + pattern.ordinal());
    }

    private void materials(GuiGraphicsExtractor gui, BrushMix rows, int header, int stride) {
        int count = rows.blocks().size();
        text(gui, label("mix"), 10, header+3, 42, WHITE);
        if (count < BrushMix.MAX_BLOCKS && button(gui, 52, header, 18, 15, Compat.literal("+"), false, () -> edit(count)))
            tip = label("add");
        button(gui, 72, header, 70, 15, label("shuffle"), false,
                () -> choose(rows.withSeed(minecraft.player.getRandom().nextInt())));
        for (int i = 0; i < count; i++) {
            int role = i, y = header + 18 + stride*i;
            Block block = rows.blocks().get(i);
            Item item = block.asItem();
            int required = needed.getOrDefault(item, 0);
            boolean repeat = rows.blocks().indexOf(block) < i;
            boolean shortfall = !selection.creative() && stock != null && required > stock.getOrDefault(item, 0);
            if (button(gui, 10, y, 114, stride-1, null, false, () -> edit(role)))
                tip = label("swap", block.getName(), required, stock == null ? "?" : stock.getOrDefault(item, 0));
            gui.item(item.getDefaultInstance(), 12, y+(stride-16)/2);
            String amount = repeat ? "-" : (shortfall ? "!" : "") + required;
            int countWidth = Math.max(20, font.width(amount) + 6);
            blockName(gui, block.getName(), y, stride, 91 - countWidth);
            center(gui, Compat.literal(amount), 124-countWidth, y+(stride-8)/2, countWidth, shortfall ? WHITE : HIGHLIGHT);
            if (count > 1 && button(gui, 126, y, 16, stride-1, Compat.literal("-"), false, () -> {
                var blocks = new ArrayList<>(rows.blocks());
                blocks.remove(role);
                choose(rows.withBlocks(blocks));
            })) tip = label("remove", block.getName());
        }
    }

    private void blockName(GuiGraphicsExtractor gui, Component name, int y, int stride, int width) {
        String value = name.getString();
        if (font.width(value) > width) {
            int split = value.lastIndexOf(' ', font.plainSubstrByWidth(value, width).length());
            if (split > 0) {
                text(gui, Compat.literal(value.substring(0, split)), 31, y+1, width, WHITE);
                text(gui, Compat.literal(value.substring(split+1)), 31, y+stride-9, width, WHITE);
                return;
            }
        }
        text(gui, name, 31, y+(stride-8)/2, width, WHITE);
    }

    private int rows() { return Math.max(1, (height-111)/CELL); }

    private void picker(GuiGraphicsExtractor gui, float delta) {
        button(gui, 10, 26, 132, 20, label("back"), false, () -> edit(-1));
        //?if >=26.4-pre-2 {
        /*search.extractRenderState(gui);
        *///?}else if >=26.1 {
        search.extractRenderState(gui, mx, my, delta);
        //?}else{
        /*search.render(gui, mx, my, delta);
        *///?}
        if (choices.isEmpty()) {
            text(gui, label("empty"), 10, 77, 132, MUTED);
            preview(mix);
            return;
        }
        int end = Math.min(choices.size(), row + rows());
        PickerRow first = choices.get(row);
        Block reference = referenceBlock();
        if (!first.blocks().isEmpty()) {
            Component heading = first.section().equals("shades") ? reference.getName() : label(first.section());
            text(gui, heading, 10, 77, 132, MUTED);
        }
        BrushMix hovered = mix;
        for (int i = row; i < end; i++) {
            PickerRow line = choices.get(i);
            int y = 90 + (i-row)*CELL;
            if (line.blocks().isEmpty()) {
                text(gui, label(line.section()), 10, y+7, 132, MUTED);
                continue;
            }
            for (int col = 0; col < line.blocks().size(); col++) {
                Block block = line.blocks().get(col);
                int x = 11 + col*CELL;
                boolean used = rowsMix().blocks().contains(block);
                if (used) {
                    gui.fill(x, y, x+20, y+20, block == reference ? WHITE : 0xff626262);
                    gui.fill(x+1, y+1, x+19, y+19, block == reference ? 0xff686868 : 0xff363636);
                    if (mx >= x && mx < x+20 && my >= y && my < y+20) {
                        tipX = x+20;
                        tip = label("used", block.getName());
                    }
                } else if (button(gui, x, y, 20, 20, null, false, () -> { choose(replace(block)); edit(-1); })) {
                    tipX = x+20;
                    hovered = replace(block);
                    tip = block.getName();
                }
                gui.item(block.asItem().getDefaultInstance(), x+2, y+1);
                gui.fill(x+1, y+17, x+19, y+19, suggestions.swatchColor(block));
                if (used) drawCheck(gui, x+11, y);
            }
        }
        preview(hovered);
        if (choices.size() == 1 && first.section().equals("shades") && first.blocks().size() == 1)
            text(gui, label("empty"), 10, 119, 132, MUTED);
        if (choices.size() > rows()) {
            int track = rows()*CELL;
            gui.fill(139, 90, 142, 90+track, 0xff444444);
            gui.fill(139, 90+row*track/choices.size(), 142, 90+end*track/choices.size(), HIGHLIGHT);
            text(gui, label("scroll_shades"), 10, height-18, 132, MUTED);
        }
    }

    private static void drawCheck(GuiGraphicsExtractor gui, int x, int y) {
        gui.fill(x, y, x+9, y+9, 0xff171717);
        for (int dx = 1; dx <= 7; dx++) {
            int top = y + 6 - Math.abs(dx - 3);
            gui.fill(x+dx, top, x+dx+1, top+2, WHITE);
        }
    }

    private BrushMix replace(Block block) {
        var blocks = new ArrayList<>(rowsMix().blocks());
        if (editing == blocks.size()) blocks.add(block);
        else blocks.set(editing, block);
        return rowsMix().withBlocks(blocks);
    }

    private void text(GuiGraphicsExtractor gui, Component value, int x, int y, int w, int color) {
        if (font.width(value) > w) value = Compat.literal(font.plainSubstrByWidth(value.getString(), w-6) + "…");
        gui.text(font, value, x, y, color, false);
    }

    private void center(GuiGraphicsExtractor gui, Component value, int x, int y, int w, int color) {
        text(gui, value, x + Math.max(2, (w-font.width(value))/2), y, w-4, color);
    }

    private boolean button(GuiGraphicsExtractor gui, int x, int y, int w, int h, Component value, boolean active, Runnable action) {
        Hit hit = new Hit(x, y, w, h, action);
        hits.add(hit);
        boolean over = hit.contains(mx, my);
        gui.fill(x, y, x+w, y+h, over ? WHITE : active ? HIGHLIGHT : 0xff626262);
        gui.fill(x+1, y+1, x+w-1, y+h-1, active ? 0xff606060 : over ? 0xff494949 : 0xff363636);
        if (value != null) center(gui, value, x, y+(h-8)/2, w, WHITE);
        return over;
    }

    @Override
    //?if >=1.21.11 {
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        double x = event.x(), y = event.y();
        if (event.button() != 0) return false;
        if (editing >= 0 && search.isMouseOver(x, y)) return super.mouseClicked(event, twice);
    //?}else{
    /*public boolean mouseClicked(double x, double y, int button) {
        if (button != 0) return false;
        if (editing >= 0 && search.isMouseOver(x, y)) return super.mouseClicked(x, y, button);
    *///?}
        setFocused(null);
        for (Hit hit : hits) if (hit.contains(x, y)) {
            hit.click.run();
            return true;
        }
        if (patternOpen) {
            patternOpen = false;
            return true;
        }
        dragging = collapsed || x > PANEL;
        return dragging;
    }

    @Override
    //?if >=1.21.11 {
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!dragging) return super.mouseDragged(event, dx, dy);
    //?}else{
    /*public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!dragging) return super.mouseDragged(x, y, button, dx, dy);
    *///?}
        minecraft.player.turn(dx*3, dy*3);
        return true;
    }

    @Override
    //?if >=1.21.11 {
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
    //?}else{
    /*public boolean mouseReleased(double x, double y, int button) {
        dragging = false;
        return super.mouseReleased(x, y, button);
    *///?}
    }

    @Override
    //?if >=1.20.2 {
    public boolean mouseScrolled(double x, double y, double horizontal, double amount) {
    //?}else{
    /*public boolean mouseScrolled(double x, double y, double amount) {
    *///?}
        if (amount == 0) return false;
        int step = amount > 0 ? 1 : -1;
        if (choosingShape != null && x <= PANEL) {
            int max = (shapeChoices.size()+COLS-1)/COLS - shapeRows();
            shapeRow = Math.max(0, Math.min(max, shapeRow-step));
        } else if (Compat.hasShiftDown()) {
            changeDepth(depth.amount(depth.amount()+step));
        } else if (editing >= 0 && x <= PANEL) {
            row = Math.max(0, Math.min(choices.size() - rows(), row-step));
        } else {
            PaintStyle style = mix == null ? originalStyle : PaintStyle.TEXTURE;
            if (mix != null) style.setAmount(draft, intensity);
            PaintService.adjust(draft, selection, style, step, false);
            intensity = PaintService.scrollValue(draft, selection, style);
            if (mix != null) preview(mix);
            else previewAutomatic();
        }
        return true;
    }

    @Override
    //?if >=1.21.11 {
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
    //?}else{
    /*public boolean keyPressed(int key, int scan, int modifiers) {
    *///?}
        if (key == Compat.KEY_ESCAPE && depthOpen) {
            if (choosingShape != null) choosingShape = null;
            else depthOpen = false;
            return true;
        }
        if (key == Compat.KEY_ESCAPE && patternOpen) {
            patternOpen = false;
            return true;
        }
        if (key == Compat.KEY_ESCAPE && editing >= 0) {
            edit(-1);
            return true;
        }
        if (key == InputConstants.KEY_SPACE && !search.isFocused()) {
            compare(true);
            return true;
        }
        //?if >=1.21.11 {
        return super.keyPressed(event);
        //?}else{
        /*return super.keyPressed(key, scan, modifiers);
        *///?}
    }

    @Override
    //?if >=1.21.11 {
    public boolean keyReleased(KeyEvent event) {
        if (event.key() == InputConstants.KEY_SPACE) compare(false);
        return super.keyReleased(event);
    //?}else{
    /*public boolean keyReleased(int key, int scan, int modifiers) {
        if (key == InputConstants.KEY_SPACE) compare(false);
        return super.keyReleased(key, scan, modifiers);
    *///?}
    }
}
