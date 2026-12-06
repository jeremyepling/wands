package net.nicguzzo.wands.paint;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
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
    private static final String SOURCE = "PigmentSource", TONES = "PigmentTones";
    private final Face source;
    private final List<Face> swatches;
    private final List<Face> automatic;
    private List<Face> alternatives;
    private int selected, candidate;

    private PigmentPalette(Face source, List<Face> initial) {
        this.source = source;
        automatic = Pigments.ramp(Pigments.state(source), source.face());
        swatches = new ArrayList<>(initial.isEmpty() ? automatic : initial);
        select(Math.max(0, swatches.indexOf(source)));
    }

    public static boolean isPersonal(ItemStack item) {
        return item.getItem() instanceof PaletteItem && Compat.getTags(item).contains(SOURCE);
    }

    public static List<Face> tones(ItemStack item) {
        if (!isPersonal(item)) return List.of();
        var saved = Compat.getList(Compat.getTags(item), TONES);
        if (saved.isEmpty()) return List.of();
        List<Face> result = new ArrayList<>();
        for (int i = 0; i < Math.min(MAX_TONES, saved.get().size()); i++) {
            if (saved.get().get(i) instanceof CompoundTag entry) {
                Face face = read(entry);
                if (face != null && Pigments.paintable(Pigments.state(face).getBlock())) result.add(face);
            }
        }
        return List.copyOf(result);
    }

    public static PigmentPalette open(ItemStack item) {
        if (!isPersonal(item)) return null;
        Face seed = Compat.getCompound(Compat.getTags(item), SOURCE).map(PigmentPalette::read).orElse(null);
        return seed == null ? null : new PigmentPalette(seed, tones(item));
    }

    public static ItemStack automatic(BlockState state, Direction normal) {
        Face face = Pigments.appearance(state, normal);
        if (face == null) return ItemStack.EMPTY;
        var draft = new ItemStack(Compat.getItemById("wands:palette"));
        CompoundTag data = Compat.getTags(draft);
        data.put(SOURCE, write(face));
        Compat.saveCustomData(draft, data);
        return draft;
    }

    private static Face read(CompoundTag data) {
        var state = Compat.getCompound(data, "State");
        int side = Compat.getInt(data, "Face").orElse(-1);
        if (state.isEmpty() || side < 0 || side >= Direction.values().length) return null;
        return Pigments.appearance(Compat.readBlockState(state.get()), Direction.values()[side]);
    }

    private static CompoundTag write(Face face) {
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
        tag.put(TONES, tones);
        Compat.saveCustomData(item, tag);
    }

    public Face source() { return source; }
    public int selected() { return selected; }
    public int candidate() { return candidate; }
    public List<Face> swatches() { return Collections.unmodifiableList(swatches); }
    public List<Face> alternatives() { return alternatives; }

    private void select(int slot) {
        selected = slot;
        alternatives = Pigments.nearest(swatches.get(selected), source.face(), MATCHES);
        candidate = 0;
    }

    public boolean enabled(int action) {
        return switch (action) {
            case LEFT -> selected > 0;
            case RIGHT -> selected + 1 < swatches.size();
            case REMOVE -> swatches.size() > 1;
            case REPLACE -> !alternatives.isEmpty() && !swatches.get(selected).equals(alternatives.get(candidate));
            case ADD -> swatches.size() < MAX_TONES && !alternatives.isEmpty();
            case SORT, RESET, SAVE -> true;
            default -> action >= SELECT && action < SELECT + swatches.size()
                    || action >= CHOOSE && action < CHOOSE + alternatives.size();
        };
    }

    public boolean edit(int action) {
        if (!enabled(action)) return false;
        if (action >= SELECT && action < SELECT + swatches.size()) {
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
        return Compat.literal(Pigments.paletteName(Pigments.state(source), source.face()));
    }
}
