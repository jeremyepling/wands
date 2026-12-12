package net.nicguzzo.wands.paint;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.paint.Pigments.Face;

import java.util.ArrayList;
import java.util.List;

/** Stored block states and exposed sides preserve the palette's pigments across a reload. */
public final class PigmentPalette {
    public static final int MAX_TONES = 53;
    private static final String SOURCE = "PigmentSource", SOURCE_STYLE = "PigmentSourceStyle", TONES = "PigmentTones";
    private final Face source;
    private final PaintStyle sourceStyle;
    private final List<Face> swatches;

    private PigmentPalette(Face source, PaintStyle sourceStyle, List<Face> initial) {
        this.source = source;
        this.sourceStyle = sourceStyle;
        swatches = initial.isEmpty() ? Pigments.ramp(Pigments.state(source), source.face(), sourceStyle) : List.copyOf(initial);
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
        for (int i = 0; i < Math.min(54, saved.get().size()); i++) {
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
    public List<Face> swatches() { return swatches; }
}
