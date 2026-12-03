package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GlazedTerracottaBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.WeatheringCopperFullBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.config.WandsConfig;
import net.nicguzzo.wands.utils.WandUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One layer on the clicked face. The captured membership and source are frozen on lock. */
public record PaintSelection(BlockPos anchor, BlockPos end, Direction face, Block source, List<BlockPos> cells,
                             boolean capped, Set<Block> sources, Map<BlockPos, Block> variants) {
    public PaintSelection {
        cells = List.copyOf(cells);
        sources = Set.copyOf(sources);
        variants = Map.copyOf(variants);
    }

    public PaintSelection(BlockPos anchor, BlockPos end, Direction face, Block source, List<BlockPos> cells, boolean capped) {
        this(anchor, end, face, source, cells, capped, Set.of(source), Map.of());
    }

    public static PaintSelection corner(Level level, BlockPos pos, Direction face) {
        return corner(level, pos, face, Set.of());
    }

    public static PaintSelection corner(Level level, BlockPos pos, Direction face, Set<Block> palette) {
        if (!WandUtils.isChunkLoaded(level, pos)) return null;
        Block source = level.getBlockState(pos).getBlock();
        if (!eligible(level, pos, face, source)) return null;
        Set<Block> sources = new HashSet<>(palette);
        sources.remove(Blocks.AIR);
        sources.add(source);
        return new PaintSelection(pos, pos, face, source, List.of(pos), false, sources, Map.of());
    }

    private PaintSelection capture(Level level, BlockPos end, List<BlockPos> cells, boolean capped) {
        Map<BlockPos, Block> variants = new HashMap<>();
        if (sources.size() > 1) {
            for (BlockPos cell : cells) {
                Block original = level.getBlockState(cell).getBlock();
                if (original != source) variants.put(cell, original);
            }
        }
        return new PaintSelection(anchor, end, face, source, cells, capped, sources, variants);
    }

    public boolean stillEligible(Level level, BlockPos pos) {
        return eligible(level, pos, face, original(pos));
    }

    public Block original(BlockPos pos) {
        return variants.getOrDefault(pos, source);
    }

    public static PaintSelection surface(Level level, PaintSelection start, int limit) {
        if (limit <= 0) return null;
        ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        List<BlockPos> cells = new ArrayList<>();
        frontier.add(start.anchor());
        visited.add(start.anchor());
        while (!frontier.isEmpty()) {
            BlockPos cell = frontier.removeFirst();
            if (!start.sources.contains(exposedMaterial(level, cell, start.face()))) continue;
            if (cells.size() == limit) return start.capture(level, start.anchor(), cells, true);
            cells.add(cell);
            for (Direction step : Direction.values()) {
                if (step.getAxis() == start.face().getAxis()) continue;
                BlockPos neighbor = cell.relative(step);
                if (visited.add(neighbor)) frontier.addLast(neighbor);
            }
        }
        return start.capture(level, start.anchor(), cells, false);
    }

    public static PaintSelection rectangle(Level level, PaintSelection start, BlockPos end, Direction face, int limit) {
        BlockPos anchor = start.anchor();
        Direction.Axis normal = face.getAxis();
        if (face != start.face() || anchor.get(normal) != end.get(normal) || limit <= 0) return null;
        List<BlockPos> cells = new ArrayList<>();
        // Walking between clicks can select a huge sparse rectangle. Bound world lookups as well as results.
        long remaining = Math.max((long) limit * 16, WandsConfig.max_limit);
        Direction.Axis across = normal == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
        Direction.Axis along = normal == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y;
        int width = end.get(across) - anchor.get(across);
        int height = end.get(along) - anchor.get(along);
        for (int row = 0; row <= Math.abs(height); row++) {
            BlockPos first = anchor.relative(along, row * Integer.signum(height));
            for (int col = 0; col <= Math.abs(width); col++) {
                BlockPos pos = first.relative(across, col * Integer.signum(width));
                if (remaining-- <= 0) return start.capture(level, end, cells, true);
                if (!start.sources.contains(exposedMaterial(level, pos, face))) continue;
                if (cells.size() >= limit) return start.capture(level, end, cells, true);
                cells.add(pos);
            }
        }
        return start.capture(level, end, cells, false);
    }

    public static boolean eligible(Level level, BlockPos pos, Direction face, Block source) {
        return source != Blocks.AIR && exposedMaterial(level, pos, face) == source;
    }

    private static Block exposedMaterial(Level level, BlockPos pos, Direction face) {
        if (!Compat.isInsideBuildHeight(level, pos.getY()) || !level.getWorldBorder().isWithinBounds(pos)
                || !WandUtils.isChunkLoaded(level, pos)) return Blocks.AIR;
        BlockPos outside = pos.relative(face);
        if (!WandUtils.isChunkLoaded(level, outside) || !level.getBlockState(outside).isAir()) return Blocks.AIR;
        BlockState state = level.getBlockState(pos);
        return buildingBlock(level, pos, state) ? state.getBlock() : Blocks.AIR;
    }

    /** Start with ordinary masonry and building pillars. Interactive blocks need explicit semantics. */
    public static boolean buildingBlock(Level level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        return (block.getClass() == Block.class || block instanceof RotatedPillarBlock
                || block instanceof GlazedTerracottaBlock || block instanceof WeatheringCopperFullBlock)
                && state.canOcclude() && !state.hasBlockEntity() && state.getFluidState().isEmpty()
                && state.isCollisionShapeFullBlock(level, pos) && state.getDestroySpeed(level, pos) >= 0
                && !WandsConfig.denied.contains(block);
    }

    public CompoundTag encode() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Source", Compat.getBlockId(source));
        tag.putInt("Face", face.ordinal());
        tag.putIntArray("Anchor", new int[]{anchor.getX(), anchor.getY(), anchor.getZ()});
        tag.putIntArray("End", new int[]{end.getX(), end.getY(), end.getZ()});
        tag.putBoolean("Capped", capped);
        List<Block> palette = new ArrayList<>(sources);
        CompoundTag identities = new CompoundTag();
        for (int i = 0; i < palette.size(); i++) identities.putString(Integer.toString(i), Compat.getBlockId(palette.get(i)));
        tag.put("Sources", identities);
        int[] originals = new int[cells.size()];
        int[] coords = new int[cells.size() * 3];
        for (int i = 0; i < cells.size(); i++) {
            BlockPos p = cells.get(i);
            coords[i * 3] = p.getX();
            coords[i * 3 + 1] = p.getY();
            coords[i * 3 + 2] = p.getZ();
            originals[i] = palette.indexOf(original(p));
        }
        if (sources.size() > 1) tag.putIntArray("Originals", originals);
        tag.putIntArray("Cells", coords);
        return tag;
    }

    public static PaintSelection decode(CompoundTag tag) {
        Block source = Compat.getBlockById(Compat.getString(tag, "Source").orElse(""));
        int face = Compat.getInt(tag, "Face").orElse(-1);
        int[] anchor = Compat.getIntArray(tag, "Anchor").orElse(null);
        int[] end = Compat.getIntArray(tag, "End").orElse(null);
        int[] coords = Compat.getIntArray(tag, "Cells").orElse(null);
        if (source == Blocks.AIR || face < 0 || face >= Direction.values().length || anchor == null
                || anchor.length != 3 || end == null || end.length != 3 || coords == null || coords.length % 3 != 0) return null;
        List<BlockPos> cells = new ArrayList<>();
        List<Block> palette = new ArrayList<>();
        if (tag.get("Sources") instanceof CompoundTag ids) {
            for (int i = 0; i < ids.size(); i++) {
                Block block = Compat.getBlockById(Compat.getString(ids, Integer.toString(i)).orElse(""));
                if (block == Blocks.AIR) return null;
                palette.add(block);
            }
        }
        if (palette.isEmpty()) palette.add(source);
        int[] originals = Compat.getIntArray(tag, "Originals").orElse(null);
        if (originals != null && originals.length != coords.length / 3) return null;
        Map<BlockPos, Block> variants = new HashMap<>();
        for (int i = 0; i < coords.length; i += 3) {
            BlockPos cell = new BlockPos(coords[i], coords[i + 1], coords[i + 2]);
            cells.add(cell);
            if (originals != null) {
                int index = originals[i / 3];
                if (index < 0 || index >= palette.size()) return null;
                if (palette.get(index) != source) variants.put(cell, palette.get(index));
            }
        }
        return new PaintSelection(new BlockPos(anchor[0], anchor[1], anchor[2]), new BlockPos(end[0], end[1], end[2]), Direction.values()[face],
                source, cells, Compat.getBoolean(tag, "Capped").orElse(false), Set.copyOf(palette), variants);
    }
}
