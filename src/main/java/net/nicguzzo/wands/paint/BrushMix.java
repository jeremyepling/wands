package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.nicguzzo.wands.compat.Compat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.function.BiConsumer;

/** A brush's three material roles. Registry names keep a saved mix stable across world loads. */
public record BrushMix(Block main, Block variation, Block accent, int look, int detail, int seed, Pattern pattern) {
    // Append only. Indices are saved on brushes and sent in settings packets.
    public enum Pattern { PATCHES, RANDOM, VERTICAL, HORIZONTAL, GROUND }

    public BrushMix(Block main, Block variation, Block accent, int look, int detail, int seed) {
        this(main, variation, accent, look, detail, seed, Pattern.PATCHES);
    }

    public BrushMix withSeed(int value) {
        return new BrushMix(main, variation, accent, look, detail, value, pattern);
    }

    public BrushMix withPattern(Pattern value) {
        return new BrushMix(main, variation, accent, look, detail, seed, value);
    }

    private static final String KEY = "PaintbrushMix";

    public List<Block> blocks() {
        return List.of(main, variation, accent);
    }

    public static BrushMix read(ItemStack brush) {
        CompoundTag data = Compat.getExistingTags(brush);
        if (data == null) return null;
        CompoundTag tag = Compat.getCompound(data, KEY).orElse(null);
        if (tag == null) return null;
        int pattern = Compat.getInt(tag, "Pattern").orElse(0);
        if (pattern < 0 || pattern >= Pattern.values().length) return null;
        BrushMix mix = new BrushMix(block(tag, "Main"), block(tag, "Variation"), block(tag, "Accent"),
                Compat.getInt(tag, "Look").orElse(-1), Compat.getInt(tag, "Detail").orElse(-1),
                Compat.getInt(tag, "Seed").orElse(0), Pattern.values()[pattern]);
        return mix.valid() ? mix : null;
    }

    private static Block block(CompoundTag tag, String key) {
        return Compat.getBlockById(Compat.getString(tag, key).orElse(""));
    }

    public boolean valid() {
        return pattern != null && look >= 0 && look <= 2 && detail >= 0 && detail <= 2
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
            tag.putInt("Pattern", mix.pattern.ordinal());
            data.put(KEY, tag);
        }
        Compat.saveCustomData(brush, data);
    }

    private record Cell(BlockPos pos, double score) {}

    private BlockPos sample(BlockPos pos) {
        return pos.offset(seed & 1023, (seed >>> 10) & 1023, seed >>> 20);
    }

    private Direction axis(Direction face) {
        if (pattern == Pattern.HORIZONTAL) return PaintMaterials.gradientAxis(face, true);
        return face.getAxis() == Direction.Axis.Y ? Direction.SOUTH : Direction.UP;
    }

    private void gradient(PaintSelection selection, int intensity, BiConsumer<BlockPos, Block> place) {
        var spans = new EnumMap<Direction, IntSummaryStatistics>(Direction.class);
        for (BlockPos pos : selection.cells()) {
            Direction axis = axis(selection.faceAt(pos));
            spans.computeIfAbsent(axis, ignored -> new IntSummaryStatistics()).accept(PaintMaterials.coordinate(pos, axis));
        }
        List<Block> materials = blocks();
        int[] weights = { 1, 2, 3 };
        for (BlockPos pos : selection.cells()) {
            BlockPos sample = sample(pos);
            if (!PaintMaterials.affects(sample, intensity)) continue;
            Direction axis = axis(selection.faceAt(pos));
            var span = spans.get(axis);
            // Shift both bounds with the sample so Shuffle only moves the irregular band edges.
            int offset = PaintMaterials.coordinate(sample, axis) - PaintMaterials.coordinate(pos, axis);
            int index = PaintMaterials.gradientIndex(weights, sample, axis, span.getMin()+offset, span.getMax()+offset, false);
            place.accept(pos, materials.get(index));
        }
    }

    private void patches(PaintSelection selection, int intensity, BiConsumer<BlockPos, Block> place) {
        // The existing surface supplies the base color outside the coverage mask.
        var tones = blocks().stream().distinct()
                .filter(block -> block != selection.anchorState().getBlock() || block != main)
                .sorted(Comparator.comparingDouble(block -> {
                    var face = Pigments.appearance(block.withPropertiesOf(selection.anchorState()), selection.face());
                    return face == null ? .5 : face.l();
                })).toList();
        if (tones.isEmpty()) return;
        for (BlockPos pos : selection.cells()) {
            BlockPos sample = sample(pos);
            if (!OrganicBlend.covers(sample, intensity)) continue;
            int tone = OrganicBlend.tone(sample.offset(113, -31, 67), tones.size(), 6, 35);
            place.accept(pos, tones.get(tone));
        }
    }

    void distribute(PaintSelection selection, int intensity, ArchitecturalEffects.Analysis ground, BiConsumer<BlockPos, Block> place) {
        if (intensity <= 0) return;
        if (pattern == Pattern.PATCHES) {
            patches(selection, intensity, place);
            return;
        }
        if (pattern == Pattern.VERTICAL || pattern == Pattern.HORIZONTAL) {
            gradient(selection, intensity, place);
            return;
        }
        List<Cell> cells = new ArrayList<>(selection.cells().size());
        for (BlockPos pos : selection.cells()) {
            BlockPos sample = sample(pos);
            if (pattern == Pattern.RANDOM) {
                if (PaintMaterials.affects(sample, intensity))
                    cells.add(new Cell(pos, PaintMaterials.materialValue(PaintMaterials.Distribution.RANDOM, 1_000_000, sample)));
                continue;
            }
            double influence = ground.influence(pos);
            if (influence > 0) cells.add(new Cell(pos, .60 * influence + .40 * OrganicBlend.field(sample, 5)));
        }
        cells.sort(Comparator.comparingDouble(Cell::score).reversed().thenComparingLong(cell -> cell.pos.asLong()));
        if (pattern == Pattern.GROUND) {
            int count = Math.round(cells.size() * (intensity / 100f));
            for (int i = 0; i < count; i++) {
                BlockPos pos = cells.get(i).pos();
                double tone = OrganicBlend.field(sample(pos).offset(113, -31, 67), 4);
                place.accept(pos, tone < .2 + detail * .1 ? accent : variation);
            }
            return;
        }
        int varied = (int) Math.round(cells.size() * (.15 + detail * .15));
        int accented = (int) Math.round(varied / 3.0);
        for (int i = 0; i < cells.size(); i++) {
            place.accept(cells.get(i).pos, i < accented ? accent : i < varied ? variation : main);
        }
    }
}
