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
    private boolean darker;
    private int materialPage;
    private int intensity, shownIntensity = -1, editing = -1, row;
    private boolean inventory, comparing, collapsed, dragging, similar, patternOpen;
    private EditBox search;
    private List<Block> choices = List.of();
    private int mx, my;
    private Component tip;

    public PaintbrushScreen(PaintSelection selection, int slot, Player player, BlockState sampled,
                            BrushMix active, Map<BlockPos, BlockState> visible) {
        super(label("title"));
        this.selection = selection;
        this.slot = slot;
        draft = player.getMainHandItem().copy();
        saved = BrushMix.read(draft);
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
        if (editing >= 0) refreshChoices();
        if (selection.creative() && suggestions == null) rebuild(Map.of());
    }

    public void stock(Map<Item, Integer> counts) {
        stock = counts;
        rebuild(counts);
    }

    private void rebuild(Map<Item, Integer> counts) {
        suggestions = new BrushSuggestions(minecraft.level, selection, sample, counts);
        if (sampling && mix == null) mix = suggestedMix();
        if (editing >= 0) refreshChoices();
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
        if (!comparing) PaintClient.preview(this, plan);
    }

    private void preview(BrushMix value) {
        if (value == null || (value.equals(shown) && shownIntensity == intensity)) return;
        shown = value;
        shownIntensity = intensity;
        setPlan(PaintService.planMix(minecraft.player, selection, value, intensity, null, darker));
        if (!comparing) PaintClient.preview(this, plan);
    }

    private void setPlan(Map<BlockPos, BlockState> changes) {
        plan = changes;
        materialPage = 0;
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
        similar = suggestions.hasSimilarSwaps(mix, editing, inventory);
        choices = suggestions.swaps(mix, editing, inventory, search.getValue());
    }

    private void choose(BrushMix value) {
        if (mix == null && originalStyle.hasStrength() && !originalStyle.simple(draft))
            intensity = PaintStyle.TEXTURE.amount(draft, selection);
        mix = value;
        preview(mix);
    }

    private void save(BrushMix value) {
        if (PaintClient.equipped(minecraft) && PaintClient.selection() == selection) {
            if (mix == null) {
                int unit = originalStyle.hasStrength() && !originalStyle.simple(draft) ? 1 : 5;
                ClientNetworking.saveBrushScroll(slot, (intensity - originalValue) / unit, darker);
            } else ClientNetworking.sendBrushMix(slot, value, intensity, darker);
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
            if (editing >= 0) refreshChoices();
            else if (mix != null) choose(suggestedMix());
        })) tip = Compat.translatable("palette.wands.inventory_help");
        gui.fill(65, 10, 73, 18, 0xff171717);
        if (inventory) gui.fill(67, 12, 71, 16, HIGHLIGHT);
        text(gui, Compat.translatable("palette.wands.inventory"), 75, 10, 53, WHITE);
        if (editing < 0) overview(gui);
        else picker(gui, delta);
        if (tip != null) Compat.renderComponentTooltip(gui, font, List.of(tip), mx, my);
    }

    //?if >=1.21.1 <26.1 {
    /*@Override public void renderBackground(GuiGraphicsExtractor gui, int x, int y, float delta) {}
    *///?}

    private void overview(GuiGraphicsExtractor gui) {
        if (button(gui, 10, 26, 65, 29, label("tone.original"), !darker, () -> selectTone(false)))
            tip = label("tone.original_help");
        if (button(gui, 77, 26, 65, 29, label("tone.darker"), darker, () -> selectTone(true)))
            tip = label("tone.darker_help");
        if (mix == null) currentMaterials(gui);
        else {
            if (!patternOpen) materials(gui);
            button(gui, 10, 156, 132, 16, patternName(mix.pattern()), patternOpen, () -> patternOpen = true);
            text(gui, Compat.literal(patternOpen ? "^" : "v"), 132, 160, 8, HIGHLIGHT);
        }
        boolean size = mix == null && originalStyle.hasStrength() && !originalStyle.simple(draft);
        Component amount = size ? label(originalStyle == PaintStyle.ORGANIC_BLEND ? "size" : "reach", intensity)
                : label("intensity", intensity);
        text(gui, amount, 10, 176, 132, WHITE);
        if (!size && height >= 256) {
            gui.fill(10, 188, 142, 191, 0xff535353);
            gui.fill(10, 188, 10+132*intensity/100, 191, HIGHLIGHT);
        }
        if (height >= 280) text(gui, label("drag"), 10, 199, 132, MUTED);
        if (mix != null && height >= 296) text(gui, label("swap_hint"), 10, 212, 132, MUTED);
        int y = Math.max(186, height - 64);
        button(gui, 10, y, 132, Math.min(16, height - 41 - y), label(comparing ? "original" : "compare"), comparing, () -> compare(!comparing));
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
                if (button(gui, 10, 66 + pattern.ordinal()*18, 132, 18, patternName(pattern), pattern == mix.pattern(), () -> {
                    patternOpen = false;
                    choose(mix.withPattern(pattern));
                })) tip = label("pattern_help." + pattern.ordinal());
            }
        }
    }

    private void currentMaterials(GuiGraphicsExtractor gui) {
        text(gui, label("current"), 10, 66, 98, WHITE);
        if (needed.size() > 24) {
            button(gui, 110, 61, 32, 15, Compat.literal((materialPage+1) + "/" + ((needed.size()+23)/24)),
                    false, () -> materialPage = (materialPage+1) % ((needed.size()+23)/24));
        }
        int i = 0;
        for (Item item : needed.keySet()) {
            int index = i++ - materialPage*24;
            if (index < 0) continue;
            if (index == 24) break;
            int x = 10 + index % COLS * CELL, y = 80 + index / COLS * CELL;
            gui.item(item.getDefaultInstance(), x, y);
            if (mx >= x && mx < x + 16 && my >= y && my < y + 16)
                tip = item.getDefaultInstance().getHoverName();
        }
        button(gui, 10, 156, 132, 16, label("customize"), false, () -> choose(suggestedMix()));
    }

    private static Component patternName(Pattern pattern) {
        return label("pattern." + pattern.ordinal());
    }

    private void materials(GuiGraphicsExtractor gui) {
        text(gui, label("mix"), 10, 64, 58, WHITE);
        button(gui, 72, 61, 70, 15, label("shuffle"), false, () -> {
            choose(mix.withSeed(minecraft.player.getRandom().nextInt()));
        });
        for (int i = 0; i < 3; i++) {
            int role = i, y = 79 + 25*i;
            Block block = mix.blocks().get(i);
            Item item = block.asItem();
            int count = needed.getOrDefault(item, 0);
            boolean repeat = mix.blocks().indexOf(block) < i;
            boolean shortfall = !selection.creative() && stock != null && count > stock.getOrDefault(item, 0);
            if (button(gui, 10, y, 132, 23, null, false, () -> edit(role)))
                tip = label("swap", block.getName(), count, stock == null ? "?" : stock.getOrDefault(item, 0));
            gui.item(item.getDefaultInstance(), 13, y+3);
            text(gui, block.getName(), 32, y+3, 84, WHITE);
            text(gui, label("role." + i), 32, y+13, 88, MUTED);
            if (shortfall && !repeat) text(gui, Compat.literal("!"), 105, y+13, 6, WHITE);
            center(gui, Compat.literal(repeat ? "-" : Integer.toString(count)), 114, y+8, 28, shortfall ? WHITE : HIGHLIGHT);
        }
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
        text(gui, label(similar ? "similar" : "eligible"), 10, 77, 132, MUTED);
        BrushMix hovered = mix;
        for (int i = 0; i < rows()*COLS && i + row*COLS < choices.size(); i++) {
            int x = 11 + i%COLS*CELL, y = 90 + i/COLS*CELL;
            Block block = choices.get(i + row*COLS);
            var blocks = new ArrayList<>(mix.blocks());
            blocks.set(editing, block);
            BrushMix next = new BrushMix(blocks.get(0), blocks.get(1), blocks.get(2), mix.look(), mix.detail(), mix.seed(), mix.pattern());
            if (button(gui, x, y, 20, 20, null, false, () -> { choose(next); edit(-1); })) {
                hovered = next;
                tip = block.getName();
            }
            gui.item(block.asItem().getDefaultInstance(), x+2, y+2);
        }
        preview(hovered);
        if (choices.isEmpty()) text(gui, label("empty"), 10, 94, 132, WHITE);
        else text(gui, label("range", row*COLS+1, Math.min(choices.size(), (row+rows())*COLS), choices.size()), 10, height-18, 132, MUTED);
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
        if (editing >= 0 && x <= PANEL) {
            row = Math.max(0, Math.min((choices.size()+COLS-1)/COLS - rows(), row-step));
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
