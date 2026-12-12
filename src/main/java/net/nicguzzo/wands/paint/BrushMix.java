package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.nicguzzo.wands.compat.Compat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;

/** A brush's three material roles. Registry names keep a saved mix stable across world loads. */
public record BrushMix(Block main, Block variation, Block accent, int look, int detail, int seed) {
    private static final String KEY = "PaintbrushMix";

    public List<Block> blocks() {
        return List.of(main, variation, accent);
    }

    public static BrushMix read(ItemStack brush) {
        CompoundTag data = Compat.getExistingTags(brush);
        if (data == null) return null;
        CompoundTag tag = Compat.getCompound(data, KEY).orElse(null);
        if (tag == null) return null;
        BrushMix mix = new BrushMix(block(tag, "Main"), block(tag, "Variation"), block(tag, "Accent"),
                Compat.getInt(tag, "Look").orElse(-1), Compat.getInt(tag, "Detail").orElse(-1),
                Compat.getInt(tag, "Seed").orElse(0));
        return mix.valid() ? mix : null;
    }

    private static Block block(CompoundTag tag, String key) {
        return Compat.getBlockById(Compat.getString(tag, key).orElse(""));
    }

    public boolean valid() {
        return look >= 0 && look <= 2 && detail >= 0 && detail <= 2
                && main != null && variation != null && accent != null
                && blocks().stream().allMatch(block -> PaintSelection.creativeBlock(block.defaultBlockState()));
    }

    static void store(ItemStack brush, BrushMix mix) {
        CompoundTag data = Compat.getTags(brush);
        if (mix == null) {
            data.remove(KEY);
        } else {
            CompoundTag tag = new CompoundTag();
            tag.putString("Main", Compat.getBlockId(mix.main));
            tag.putString("Variation", Compat.getBlockId(mix.variation));
            tag.putString("Accent", Compat.getBlockId(mix.accent));
            tag.putInt("Look", mix.look);
            tag.putInt("Detail", mix.detail);
            tag.putInt("Seed", mix.seed);
            data.put(KEY, tag);
        }
        Compat.saveCustomData(brush, data);
    }

    private record Cell(BlockPos pos, double score) {}

    void distribute(PaintSelection selection, int intensity, BiConsumer<BlockPos, Block> place) {
        // Ranking the field gives tiny walls proportional coverage and full walls coherent patches.
        List<Cell> cells = new ArrayList<>(selection.cells().size());
        int bottom = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
        for (BlockPos pos : selection.cells()) {
            bottom = Math.min(bottom, pos.getY());
            top = Math.max(top, pos.getY());
        }
        for (BlockPos pos : selection.cells()) {
            BlockPos sample = pos.offset(seed & 1023, (seed >>> 10) & 1023, seed >>> 20);
            if (!OrganicBlend.covers(sample, intensity)) continue;
            BlockPos swatch = sample.offset(113, -31, 67);
            double score = switch (look) {
                case 1 -> OrganicBlend.field(swatch, 4);
                case 2 -> OrganicBlend.field(swatch, 5) + .55 * (top - pos.getY()) / Math.max(1, top - bottom);
                default -> OrganicBlend.field(swatch, 6);
            };
            cells.add(new Cell(pos, score));
        }
        cells.sort(Comparator.comparingDouble(Cell::score).reversed().thenComparingLong(cell -> cell.pos.asLong()));
        int varied = (int) Math.round(cells.size() * (.15 + detail * .15));
        int accented = (int) Math.round(varied / 3.0);
        for (int i = 0; i < cells.size(); i++) {
            place.accept(cells.get(i).pos, i < accented ? accent : i < varied ? variation : main);
        }
    }
}
