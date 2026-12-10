package net.nicguzzo.wands.paint;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.paint.Pigments.Face;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** A menu-local draft. Store states and exposed sides so the same pigment can be recovered after a reload. */
public final class PigmentPalette {
    public static final int MAX_TONES = 53;
    public static final int MATCHES = 10;
    public static final int SELECT = 0, CHOOSE = 64, REPLACE = 80, ADD = 81, REMOVE = 82,
            LEFT = 83, RIGHT = 84, SORT = 85, RESET = 86, SAVE = 87;
    // Menu button IDs fit even the older one-byte protocol. Picks are relative to the open page.
    public static final int ATLAS_PICK = 0, ATLAS_OPEN = 88, ATLAS_BACK = 89,
            ATLAS_PREV = 90, ATLAS_NEXT = 91, ATLAS_HUE = 92;
    public static final int ATLAS_PAGE_SIZE = 40;
    private static final PigmentAtlas.Hue[] HUES = PigmentAtlas.Hue.values();
    private static final String SOURCE = "PigmentSource", SOURCE_STYLE = "PigmentSourceStyle", TONES = "PigmentTones";
    private final Face source;
    private final PaintStyle sourceStyle;
    private final List<Face> swatches;
    private final List<Face> automatic;
    private List<Face> alternatives;
    private int selected, candidate;
    private PigmentAtlas.Hue atlasHue;
    private int atlasPage;

    private PigmentPalette(Face source, PaintStyle sourceStyle, List<Face> initial) {
        this.source = source;
        this.sourceStyle = sourceStyle;
        automatic = Pigments.ramp(Pigments.state(source), source.face(), sourceStyle);
        swatches = new ArrayList<>(initial.isEmpty() ? automatic : initial);
        select(Math.max(0, swatches.indexOf(source)));
    }

    public static boolean isPersonal(ItemStack item) {
        return item.getItem() instanceof PaletteItem && Compat.getTags(item).contains(SOURCE);
    }

    static boolean matchesSource(ItemStack item, Block source) {
        return item.getItem() instanceof PaletteItem
                && Compat.getCompound(Compat.getTags(item), SOURCE)
                    .flatMap(tag -> Compat.getCompound(tag, "State"))
                    .filter(state -> Compat.readBlockState(state).is(source))
                    .isPresent();
    }

    public static List<Face> tones(ItemStack item) {
        if (!isPersonal(item)) return List.of();
        var saved = Compat.getList(Compat.getTags(item), TONES);
        if (saved.isEmpty()) return List.of();
        List<Face> result = new ArrayList<>();
        for (int i = 0; i < Math.min(MAX_TONES, saved.get().size()); i++) {
            if (saved.get().get(i) instanceof CompoundTag entry) {
                Face face = read(entry);
                if (face != null) result.add(face);
            }
        }
        return List.copyOf(result);
    }

    public static PigmentPalette open(ItemStack item) {
        if (!isPersonal(item)) return null;
        Face seed = Compat.getCompound(Compat.getTags(item), SOURCE).map(PigmentPalette::read).orElse(null);
        int style = Compat.getInt(Compat.getTags(item), SOURCE_STYLE).orElse(-1);
        PaintStyle sourceStyle = style >= 0 && style < PaintStyle.values().length ? PaintStyle.values()[style] : null;
        return seed == null ? null : new PigmentPalette(seed, sourceStyle, tones(item));
    }

    public static ItemStack automatic(BlockState state, Direction normal) {
        return automatic(state, normal, null);
    }

    public static ItemStack automatic(BlockState state, Direction normal, PaintStyle style) {
        Face face = Pigments.appearance(state, normal);
        if (face == null) return ItemStack.EMPTY;
        var draft = new ItemStack(Compat.getItemById("wands:palette"));
        CompoundTag data = Compat.getTags(draft);
        data.put(SOURCE, write(face));
        if (style != null) data.putInt(SOURCE_STYLE, style.ordinal());
        Compat.saveCustomData(draft, data);
        return draft;
    }

    public static Face read(CompoundTag data) {
        var state = Compat.getCompound(data, "State");
        int side = Compat.getInt(data, "Face").orElse(-1);
        if (state.isEmpty() || side < 0 || side >= Direction.values().length) return null;
        return Pigments.appearance(Compat.readBlockState(state.get()), Direction.values()[side]);
    }

    public static CompoundTag write(Face face) {
        CompoundTag data = new CompoundTag();
        data.put("State", Compat.writeBlockState(Pigments.state(face)));
        data.putInt("Face", face.face().ordinal());
        return data;
    }

    public void store(ItemStack item, Level level) {
        var slots = new SimpleContainer(54);
        ListTag tones = new ListTag();
        for (int i = 0; i < swatches.size(); i++) {
            Face face = swatches.get(i);
            tones.add(write(face));
            slots.setItem(i, new ItemStack(Pigments.state(face).getBlock()));
        }
        PaletteItem.setInventory(item, slots, level);
        CompoundTag tag = Compat.getTags(item);
        tag.put(SOURCE, write(source));
        if (sourceStyle != null) tag.putInt(SOURCE_STYLE, sourceStyle.ordinal());
        else tag.remove(SOURCE_STYLE);
        tag.put(TONES, tones);
        Compat.saveCustomData(item, tag);
        PaletteItem.updateAppearance(item, swatches.stream().map(face -> new ItemStack(Pigments.state(face).getBlock())).toList(), level);
    }

    public Face source() { return source; }
    public int selected() { return selected; }
    public int candidate() { return candidate; }
    public List<Face> swatches() { return Collections.unmodifiableList(swatches); }
    public List<Face> alternatives() { return alternatives; }

    public boolean atlasOpen() { return atlasHue != null; }
    public PigmentAtlas.Hue atlasHue() { return atlasHue; }
    public int atlasPage() { return atlasPage; }
    public int atlasPages() {
        if (!atlasOpen()) return 0;
        return (PigmentAtlas.faces(source.face(), atlasHue).size() + ATLAS_PAGE_SIZE - 1) / ATLAS_PAGE_SIZE;
    }
    public List<Face> atlasFaces() {
        if (!atlasOpen()) return List.of();
        List<Face> group = PigmentAtlas.faces(source.face(), atlasHue);
        int start = atlasPage * ATLAS_PAGE_SIZE;
        return group.subList(start, Math.min(group.size(), start + ATLAS_PAGE_SIZE));
    }

    private void select(int slot) {
        selected = slot;
        alternatives = Pigments.nearest(swatches.get(selected), source.face(), MATCHES);
        candidate = 0;
    }

    public boolean enabled(int action) {
        if (atlasOpen()) {
            if (action >= ATLAS_HUE && action < ATLAS_HUE + HUES.length)
                return !PigmentAtlas.faces(source.face(), HUES[action - ATLAS_HUE]).isEmpty();
            return switch (action) {
                case ATLAS_BACK -> true;
                case ATLAS_PREV -> atlasPage > 0;
                case ATLAS_NEXT -> atlasPage + 1 < atlasPages();
                default -> action >= ATLAS_PICK && action < ATLAS_PICK + atlasFaces().size();
            };
        }
        return switch (action) {
            case LEFT -> selected > 0;
            case RIGHT -> selected + 1 < swatches.size();
            case REMOVE -> swatches.size() > 1;
            case REPLACE -> !alternatives.isEmpty() && !swatches.get(selected).equals(alternatives.get(candidate));
            case ADD -> swatches.size() < MAX_TONES && !alternatives.isEmpty();
            case SORT, RESET, SAVE, ATLAS_OPEN -> true;
            default -> action >= SELECT && action < SELECT + swatches.size()
                    || action >= CHOOSE && action < CHOOSE + alternatives.size();
        };
    }

    public boolean edit(int action) {
        if (!enabled(action)) return false;
        if (atlasOpen()) {
            if (action == ATLAS_BACK) atlasHue = null;
            else if (action == ATLAS_PREV) atlasPage--;
            else if (action == ATLAS_NEXT) atlasPage++;
            else if (action >= ATLAS_HUE) {
                atlasHue = HUES[action - ATLAS_HUE];
                atlasPage = 0;
            } else {
                swatches.set(selected, atlasFaces().get(action - ATLAS_PICK));
                atlasHue = null;
                select(selected);
            }
        } else if (action == ATLAS_OPEN) {
            Face selectedTone = swatches.get(selected);
            Face representative = Pigments.pickerFace(selectedTone);
            Face tone = representative == null ? selectedTone : representative;
            atlasHue = PigmentAtlas.hue(tone);
            atlasPage = Math.max(0, PigmentAtlas.faces(source.face(), atlasHue).indexOf(tone)) / ATLAS_PAGE_SIZE;
        } else if (action >= SELECT && action < SELECT + swatches.size()) {
            select(action - SELECT);
        } else if (action >= CHOOSE && action < CHOOSE + alternatives.size()) {
            candidate = action - CHOOSE;
        } else {
            switch (action) {
                case REPLACE -> { swatches.set(selected, alternatives.get(candidate)); select(selected); }
                case ADD -> { swatches.add(selected + 1, alternatives.get(candidate)); select(selected + 1); }
                case REMOVE -> { swatches.remove(selected); select(Math.min(selected, swatches.size() - 1)); }
                case LEFT, RIGHT -> {
                    int next = selected + (action == LEFT ? -1 : 1);
                    Collections.swap(swatches, selected, next);
                    select(next);
                }
                case SORT -> {
                    Face current = swatches.get(selected);
                    swatches.sort(Comparator.comparingDouble(Face::l));
                    select(swatches.indexOf(current));
                }
                case RESET -> {
                    swatches.clear();
                    swatches.addAll(automatic);
                    select(Math.max(0, swatches.indexOf(source)));
                }
                default -> { return false; }
            }
        }
        return true;
    }

    public Component name() {
        return Compat.literal(Pigments.paletteName(Pigments.state(source), source.face(), sourceStyle));
    }
}
