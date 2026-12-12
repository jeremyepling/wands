package net.nicguzzo.wands.paint;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.nicguzzo.wands.compat.Compat;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Independent of the color mix. A null override means match each cell's material. */
public record BrushDepth(int amount, int mask, boolean similar, Block stairs, Block walls, Block slabs) {
    public static final BrushDepth FLAT = new BrushDepth(0, 3, false, null, null, null);
    static final String KEY = "PaintDepth";

    public enum Kind {
        STAIRS(StairBlock.class, "_stairs"), WALLS(WallBlock.class, "_wall"), SLABS(SlabBlock.class, "_slab");

        private final Class<? extends Block> type;
        private final String suffix;
        Kind(Class<? extends Block> type, String suffix) {
            this.type = type;
            this.suffix = suffix;
        }

        public int bit() { return 1 << ordinal(); }
        public boolean accepts(Block block) { return type.isInstance(block); }
        public List<Block> choices() {
            return Catalog.BLOCKS.stream().filter(this::accepts).filter(BrushDepth::usable).toList();
        }
    }

    private static final class Catalog {
        static final List<Block> BLOCKS = BlockCatalog.ITEMS.stream().map(Block::byItem).distinct()
                .sorted(Comparator.comparing(Compat::getBlockId)).toList();
    }

    public boolean enabled(Kind kind) { return (mask & kind.bit()) != 0; }
    public boolean active() { return amount > 0 && mask != 0; }
    public BrushDepth amount(int value) {
        return new BrushDepth(Math.max(0, Math.min(100, value)), mask, similar, stairs, walls, slabs);
    }
    public BrushDepth toggle(Kind kind) { return new BrushDepth(amount, mask ^ kind.bit(), similar, stairs, walls, slabs); }
    public BrushDepth toggleSimilar() { return new BrushDepth(amount, mask, !similar, stairs, walls, slabs); }
    public Block override(Kind kind) {
        return switch (kind) { case STAIRS -> stairs; case WALLS -> walls; case SLABS -> slabs; };
    }
    public BrushDepth with(Kind kind, Block block) {
        return new BrushDepth(amount, mask | kind.bit(), similar, kind == Kind.STAIRS ? block : stairs,
                kind == Kind.WALLS ? block : walls, kind == Kind.SLABS ? block : slabs);
    }

    static boolean usable(Block block) {
        BlockState state = block.defaultBlockState();
        return !state.hasBlockEntity() && state.getFluidState().isEmpty() && PaintSelection.creativeBlock(state);
    }

    public static boolean shape(Block block) {
        return block instanceof StairBlock || block instanceof WallBlock || block instanceof SlabBlock;
    }

    static boolean dryShape(BlockState state) {
        Block block = state.getBlock();
        return (block instanceof StairBlock || block instanceof WallBlock
                || block instanceof SlabBlock && state.getValue(SlabBlock.TYPE) != SlabType.DOUBLE)
                && state.getFluidState().isEmpty() && !state.hasBlockEntity() && usable(block);
    }

    public boolean valid() {
        if (amount < 0 || amount > 100 || mask < 0 || mask > 7) return false;
        for (Kind kind : Kind.values()) {
            Block block = override(kind);
            if (block != null && (!kind.accepts(block) || !usable(block))) return false;
        }
        return true;
    }

    public static BrushDepth read(ItemStack stack) {
        CompoundTag data = Compat.getExistingTags(stack);
        if (data == null || !(data.get(KEY) instanceof CompoundTag tag)) return FLAT;
        BrushDepth depth = new BrushDepth(Compat.getInt(tag, "Amount").orElse(0), Compat.getInt(tag, "Mask").orElse(3),
                Compat.getBoolean(tag, "Similar").orElse(false), read(tag, Kind.STAIRS), read(tag, Kind.WALLS), read(tag, Kind.SLABS));
        return depth.valid() ? depth : FLAT;
    }

    private static Block read(CompoundTag data, Kind kind) {
        return Compat.getString(data, kind.name()).map(Compat::getBlockById).filter(kind::accepts).orElse(null);
    }

    public void store(ItemStack stack) {
        CompoundTag data = Compat.getTags(stack);
        if (equals(FLAT)) data.remove(KEY);
        else {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Amount", amount);
            tag.putInt("Mask", mask);
            tag.putBoolean("Similar", similar);
            for (Kind kind : Kind.values())
                if (override(kind) != null) tag.putString(kind.name(), Compat.getBlockId(override(kind)));
            data.put(KEY, tag);
        }
        Compat.saveCustomData(stack, data);
    }

    // Bounded wire format: amount, shape flags, then three optional registry ids.
    public List<Integer> encode() {
        return List.of(amount, mask | (similar ? 8 : 0), id(stairs), id(walls), id(slabs));
    }

    private static int id(Block block) { return block == null ? 0 : BuiltInRegistries.BLOCK.getId(block); }

    public static BrushDepth decode(List<Integer> values) {
        if (values.size() != 5 || values.get(1) < 0 || values.get(1) > 15) return null;
        var depth = new BrushDepth(values.get(0), values.get(1) & 7, (values.get(1) & 8) != 0,
                block(values.get(2)), block(values.get(3)), block(values.get(4)));
        return depth.valid() && depth.encode().equals(values) ? depth : null;
    }

    private static Block block(int id) { return id == 0 ? null : BuiltInRegistries.BLOCK.byId(id); }

    private static String family(Block block) {
        String id = Compat.getBlockId(block);
        for (Kind kind : Kind.values()) {
            if (kind.accepts(block) && id.endsWith(kind.suffix)) return id.substring(0, id.length() - kind.suffix.length());
        }
        if (id.endsWith("_planks")) return id.substring(0, id.length()-7);
        if (id.endsWith("_bricks") || id.endsWith("_tiles") || id.equals("minecraft:bricks"))
            return id.substring(0, id.length()-1);
        return id.equals("minecraft:quartz_block") ? "minecraft:quartz" : id;
    }

    static Block full(Block block) {
        String family = family(block);
        for (String suffix : List.of("", "s", "_planks", "_block")) {
            Block candidate = Compat.getBlockById(family + suffix);
            if (!candidate.defaultBlockState().isAir() && family(candidate).equals(family)
                    && candidate.defaultBlockState().canOcclude() && usable(candidate)) return candidate;
        }
        return block;
    }

    private record Match(Block original, Direction face, Kind kind) {}
    private static final Map<Match, List<Block>> NEAREST = new ConcurrentHashMap<>();

    Block resolve(Block material, Direction normal, Kind kind) {
        if (!enabled(kind)) return null;
        if (override(kind) != null) return override(kind);
        Block exact = Compat.getBlockById(family(material) + kind.suffix);
        if (kind.accepts(exact) && usable(exact)) return exact;
        if (!similar) return null;
        return NEAREST.computeIfAbsent(new Match(material, normal, kind), match -> {
            var reference = Pigments.appearance(material.defaultBlockState(), normal);
            if (reference == null) return List.of();
            return Catalog.BLOCKS.stream().filter(kind::accepts)
                    .filter(b -> distance(reference, b, normal) <= .12 * .12)
                    .sorted(Comparator.comparingDouble(b -> distance(reference, b, normal))).toList();
        }).stream().filter(BrushDepth::usable).findFirst().orElse(null);
    }

    private static double distance(Pigments.Face reference, Block block, Direction normal) {
        // The color catalog measures whole faces. A shape often has no entry of its own.
        var face = Pigments.appearance(full(block).defaultBlockState(), normal);
        return face == null ? Double.POSITIVE_INFINITY : reference.distanceTo(face);
    }
}
