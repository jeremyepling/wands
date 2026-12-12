package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.GlazedTerracottaBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.WeatheringCopperFullBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.compat.claims.ClaimDispatch;
import net.nicguzzo.wands.config.WandsConfig;
import net.nicguzzo.wands.utils.WandUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Frozen surface cells. Additional walls may have a different outward face from the anchor. */
public record PaintSelection(BlockPos anchor, BlockPos end, Direction face, Block source, List<BlockPos> cells,
                             boolean capped, Set<Block> sources, Map<BlockPos, Block> variants,
                             boolean creative, BlockState anchorState, Map<BlockPos, BlockState> states,
                             Map<BlockPos, Direction> faces) {
    public PaintSelection {
        cells = List.copyOf(cells);
        sources = Set.copyOf(sources);
        variants = Map.copyOf(variants);
        states = Map.copyOf(states);
        faces = Map.copyOf(faces);
    }

    public PaintSelection(BlockPos anchor, BlockPos end, Direction face, Block source, List<BlockPos> cells,
                          boolean capped, Set<Block> sources, Map<BlockPos, Block> variants,
                          boolean creative, BlockState anchorState, Map<BlockPos, BlockState> states) {
        this(anchor, end, face, source, cells, capped, sources, variants, creative, anchorState, states, Map.of());
    }

    static final int UNLIMITED = Integer.MAX_VALUE;

    public PaintSelection(BlockPos anchor, BlockPos end, Direction face, Block source, List<BlockPos> cells, boolean capped) {
        this(anchor, end, face, source, cells, capped, Set.of(source), Map.of(), false, source.defaultBlockState(), Map.of());
    }

    public static PaintSelection corner(Level level, BlockPos pos, Direction face) {
        return corner(level, pos, face, Set.of());
    }

    public static PaintSelection corner(Level level, BlockPos pos, Direction face, Set<Block> palette) {
        return corner(level, pos, face, palette, false);
    }

    public static PaintSelection corner(Level level, BlockPos pos, Direction face, Set<Block> palette, boolean creative) {
        if (!WandUtils.isChunkLoaded(level, pos)) return null;
        Block source = level.getBlockState(pos).getBlock();
        if (source == Blocks.AIR || exposedMaterial(level, pos, face, creative) != source) return null;
        Set<Block> sources = new HashSet<>(palette);
        sources.remove(Blocks.AIR);
        sources.add(source);
        if (face == Direction.UP && source instanceof StairBlock) sources.add(BrushDepth.full(source));
        return new PaintSelection(pos, pos, face, source, List.of(pos), false, sources, Map.of(), creative,
                level.getBlockState(pos), Map.of(pos, level.getBlockState(pos)));
    }

    private PaintSelection capture(Level level, BlockPos end, List<BlockPos> cells, boolean capped) {
        Map<BlockPos, Block> variants = new HashMap<>();
        Map<BlockPos, BlockState> states = new HashMap<>();
        for (BlockPos cell : cells) {
            BlockState state = level.getBlockState(cell);
            if (!state.is(source)) variants.put(cell, state.getBlock());
            if (state != state.getBlock().defaultBlockState()) states.put(cell, state);
        }
        return new PaintSelection(anchor, end, face, source, cells, capped, sources, variants, creative, anchorState, states);
    }

    public boolean stillEligible(Level level, BlockPos pos) {
        Block original = original(pos);
        return exposedMaterial(level, pos, faceAt(pos), creative) == original
                && level.getBlockState(pos) == states.getOrDefault(pos, original.defaultBlockState());
    }

    public Block original(BlockPos pos) {
        return variants.getOrDefault(pos, source);
    }

    public Direction faceAt(BlockPos pos) {
        return faces.getOrDefault(pos, face);
    }

    /** A shared edge belongs to its first selection. Never recapture an existing cell after a world edit. */
    PaintSelection append(PaintSelection extra, int limit) {
        if (extra == null || extra.creative != creative || limit <= 0) return this;
        Set<BlockPos> seen = new HashSet<>(cells);
        List<BlockPos> combined = new ArrayList<>(cells);
        Map<BlockPos, Block> materials = new HashMap<>(variants);
        Map<BlockPos, BlockState> captured = new HashMap<>(states);
        Map<BlockPos, Direction> normals = new HashMap<>(faces);
        Set<Block> palette = new HashSet<>(sources);
        boolean truncated = capped || extra.capped;
        for (BlockPos pos : extra.cells) {
            if (!seen.add(pos)) continue;
            if (combined.size() >= limit) {
                truncated = true;
                break;
            }
            combined.add(pos);
            Block block = extra.original(pos);
            palette.add(block);
            if (block != source) materials.put(pos, block);
            if (extra.states.containsKey(pos)) captured.put(pos, extra.states.get(pos));
            Direction normal = extra.faceAt(pos);
            if (normal != face) normals.put(pos, normal);
        }
        if (combined.size() == cells.size() && truncated == capped) return this;
        return new PaintSelection(anchor, end, face, source, combined, truncated, palette, materials,
                creative, anchorState, captured, normals);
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
            if (!start.sources.contains(exposedMaterial(level, cell, start.face(), start.creative))) continue;
            if (cells.size() == limit) return start.capture(level, start.anchor(), cells, true);
            cells.add(cell);
            if (start.face() == Direction.UP && start.source() instanceof StairBlock) {
                Direction uphill = start.anchorState().getValue(StairBlock.FACING);
                for (Direction slope : List.of(uphill, uphill.getOpposite())) {
                    BlockPos next = cell.relative(slope).offset(0, slope == uphill ? 1 : -1, 0);
                    if (WandUtils.isChunkLoaded(level, next) && start.sources.contains(level.getBlockState(next).getBlock())
                            && visited.add(next))
                        frontier.addLast(next);
                }
            }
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
        if (limit == UNLIMITED) return loadedRectangle(level, start, end);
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
                if (!start.sources.contains(exposedMaterial(level, pos, face, start.creative))) continue;
                if (cells.size() >= limit) return start.capture(level, end, cells, true);
                cells.add(pos);
            }
        }
        return start.capture(level, end, cells, false);
    }

    private static PaintSelection loadedRectangle(Level level, PaintSelection start, BlockPos end) {
        BlockPos anchor = start.anchor();
        int minX = Math.min(anchor.getX(), end.getX()), maxX = Math.max(anchor.getX(), end.getX());
        int minY = Math.min(anchor.getY(), end.getY()), maxY = Math.max(anchor.getY(), end.getY());
        int minZ = Math.min(anchor.getZ(), end.getZ()), maxZ = Math.max(anchor.getZ(), end.getZ());
        var frontier = new ArrayDeque<BlockPos>();
        var visited = new HashSet<BlockPos>();
        var cells = new ArrayList<BlockPos>();
        BlockPos anchorChunk = new BlockPos(anchor.getX() & ~15, 0, anchor.getZ() & ~15);
        BlockPos endChunk = new BlockPos(end.getX() & ~15, 0, end.getZ() & ~15);
        frontier.add(anchorChunk);
        if (!endChunk.equals(anchorChunk)) frontier.add(endChunk);
        while (!frontier.isEmpty()) {
            BlockPos chunk = frontier.removeFirst();
            int x = chunk.getX(), z = chunk.getZ();
            if (x > maxX || x + 15 < minX || z > maxZ || z + 15 < minZ
                    || !visited.add(chunk) || !WandUtils.isChunkLoaded(level, x, z)) continue;
            for (int bx = Math.max(minX, x); bx <= Math.min(maxX, x + 15); bx++) {
                for (int bz = Math.max(minZ, z); bz <= Math.min(maxZ, z + 15); bz++) {
                    for (int by = minY; by <= maxY; by++) {
                        BlockPos pos = new BlockPos(bx, by, bz);
                        if (start.sources.contains(exposedMaterial(level, pos, start.face(), true))) cells.add(pos);
                    }
                }
            }
            // Stay in the loaded portions of the rectangle even when the two corners are far apart.
            frontier.add(chunk.east(16));
            frontier.add(chunk.west(16));
            frontier.add(chunk.north(16));
            frontier.add(chunk.south(16));
        }
        return start.capture(level, end, cells, false);
    }

    public static boolean eligible(Level level, BlockPos pos, Direction face, Block source) {
        return source != Blocks.AIR && exposedMaterial(level, pos, face, false) == source;
    }

    private static Block exposedMaterial(Level level, BlockPos pos, Direction face, boolean creative) {
        if (!Compat.isInsideBuildHeight(level, pos.getY()) || !level.getWorldBorder().isWithinBounds(pos)
                || !WandUtils.isChunkLoaded(level, pos)) return Blocks.AIR;
        BlockPos outside = pos.relative(face);
        if (!WandUtils.isChunkLoaded(level, outside) || !level.getBlockState(outside).isAir()) return Blocks.AIR;
        BlockState state = level.getBlockState(pos);
        boolean usable = creative ? creativeBlock(state) && pristine(level, pos, state)
                : buildingBlock(level, pos, state) || BrushDepth.dryShape(state) && state.getDestroySpeed(level, pos) >= 0;
        return usable ? state.getBlock() : Blocks.AIR;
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

    /** A brush cell can only own a single position. Partner blocks need a multi-position edit and history. */
    public static boolean creativeBlock(BlockState state) {
        Block block = state.getBlock();
        return !state.isAir() && block.asItem() != Items.AIR && !(block instanceof GameMasterBlock)
                && !WandsConfig.denied.contains(block) && !ClaimDispatch.placesOtherHalf(state)
                && !state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && !(state.hasProperty(BlockStateProperties.EXTENDED) && state.getValue(BlockStateProperties.EXTENDED))
                && !(state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE);
    }

    public static boolean supportedTarget(Level level, BlockPos pos, BlockState state) {
        for (Direction side : Direction.values()) {
            if (!WandUtils.isChunkLoaded(level, pos.relative(side))) return false;
        }
        if (level.getBlockState(pos).getFluidState() != state.getFluidState() || !state.canSurvive(level, pos)) return false;
        return !(state.getBlock() instanceof FallingBlock) || !FallingBlock.isFree(level.getBlockState(pos.below()));
    }

    // Compare serialized payloads without reading an inventory (which could unpack its loot table).
    private static boolean pristine(Level level, BlockPos pos, BlockState state) {
        if (!state.hasBlockEntity()) return true;
        BlockEntity actual = level.getBlockEntity(pos);
        if (actual == null || !(state.getBlock() instanceof EntityBlock factory)) return false;
        BlockEntity empty = factory.newBlockEntity(pos, state);
        if (empty == null || empty.getType() != actual.getType()) return false;
        empty.setLevel(level);
        //? if >= 1.21.1 {
        return actual.saveWithoutMetadata(level.registryAccess()).equals(empty.saveWithoutMetadata(level.registryAccess()));
        //? } else {
        /*return actual.saveWithoutMetadata().equals(empty.saveWithoutMetadata());
        *///? }
    }

    PaintSelection slice(int from, int to) {
        List<BlockPos> positions = cells.subList(from, to);
        Map<BlockPos, Block> materials = new HashMap<>();
        Map<BlockPos, BlockState> explicitStates = new HashMap<>();
        Map<BlockPos, Direction> normals = new HashMap<>();
        for (BlockPos position : positions) {
            if (variants.containsKey(position)) materials.put(position, variants.get(position));
            if (states.containsKey(position)) explicitStates.put(position, states.get(position));
            if (faces.containsKey(position)) normals.put(position, faces.get(position));
        }
        return withCells(positions, materials, explicitStates, normals);
    }

    PaintSelection afterPaint(Map<BlockPos, BlockState> applied) {
        Map<BlockPos, Block> updatedVariants = new HashMap<>(variants);
        Map<BlockPos, BlockState> updatedStates = new HashMap<>(states);
        applied.forEach((pos, state) -> {
            if (state.isAir()) return;
            Block block = state.getBlock();
            if (block == source) updatedVariants.remove(pos);
            else updatedVariants.put(pos, block);
            if (state == block.defaultBlockState()) updatedStates.remove(pos);
            else updatedStates.put(pos, state);
        });
        Set<Block> materials = new HashSet<>(updatedVariants.values());
        materials.add(source);
        return new PaintSelection(anchor, end, face, source, cells, capped, materials, updatedVariants,
                creative, anchorState, updatedStates, faces);
    }

    PaintSelection footprint() {
        return new PaintSelection(anchor, end, face, source, cells, capped, Set.of(source), Map.of(),
                creative, anchorState, Map.of(), faces);
    }

    PaintSelection withCells(List<BlockPos> positions, Map<BlockPos, Block> materials,
                             Map<BlockPos, BlockState> explicitStates, Map<BlockPos, Direction> normals) {
        return new PaintSelection(anchor, end, face, source, positions, capped, sources, materials,
                creative, anchorState, explicitStates, normals);
    }

    public CompoundTag encode() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Source", Compat.getBlockId(source));
        tag.putInt("Face", face.ordinal());
        tag.putIntArray("Anchor", new int[]{anchor.getX(), anchor.getY(), anchor.getZ()});
        tag.putIntArray("End", new int[]{end.getX(), end.getY(), end.getZ()});
        tag.putBoolean("Capped", capped);
        tag.putBoolean("Creative", creative);
        tag.put("AnchorState", Compat.writeBlockState(anchorState));
        List<Block> palette = new ArrayList<>(sources);
        CompoundTag identities = new CompoundTag();
        Map<Block, Integer> materialIndices = new HashMap<>();
        for (int i = 0; i < palette.size(); i++) {
            Block material = palette.get(i);
            identities.putString(Integer.toString(i), Compat.getBlockId(material));
            materialIndices.put(material, i);
        }
        tag.put("Sources", identities);
        int[] originals = new int[cells.size()];
        Map<BlockState, Integer> stateIndices = new HashMap<>();
        CompoundTag statePalette = new CompoundTag();
        int[] capturedStates = new int[cells.size()];
        int[] coords = new int[cells.size() * 3];
        int[] normals = faces.isEmpty() ? null : new int[cells.size()];
        for (int i = 0; i < cells.size(); i++) {
            BlockPos p = cells.get(i);
            if (normals != null) normals[i] = faceAt(p).ordinal();
            coords[i * 3] = p.getX();
            coords[i * 3 + 1] = p.getY();
            coords[i * 3 + 2] = p.getZ();
            originals[i] = materialIndices.getOrDefault(original(p), -1);
            BlockState state = states.get(p);
            if (state != null) capturedStates[i] = stateIndices.computeIfAbsent(state, st -> {
                int index = stateIndices.size() + 1;
                statePalette.put(Integer.toString(index), Compat.writeBlockState(st));
                return index;
            });
        }
        if (sources.size() > 1) tag.putIntArray("Originals", originals);
        if (!stateIndices.isEmpty()) {
            tag.put("States", statePalette);
            tag.putIntArray("StateIndices", capturedStates);
        }
        tag.putIntArray("Cells", coords);
        if (normals != null) tag.putIntArray("Faces", normals);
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
        int[] normals = Compat.getIntArray(tag, "Faces").orElse(null);
        if (normals != null && normals.length != coords.length / 3) return null;
        Map<BlockPos, Direction> faces = new HashMap<>();
        Direction[] directions = Direction.values();
        Map<BlockPos, Block> variants = new HashMap<>();
        var stateIndices = Compat.getIntArray(tag, "StateIndices").orElse(null);
        if (stateIndices != null && stateIndices.length != coords.length / 3) return null;
        Map<Integer, BlockState> statePalette = new HashMap<>();
        if (tag.get("States") instanceof CompoundTag data) {
            for (int i = 1; i <= data.size(); i++) {
                if (!(data.get(Integer.toString(i)) instanceof CompoundTag st)) return null;
                statePalette.put(i, Compat.readBlockState(st));
            }
        }
        Map<BlockPos, BlockState> states = new HashMap<>();
        for (int i = 0; i < coords.length; i += 3) {
            BlockPos cell = new BlockPos(coords[i], coords[i + 1], coords[i + 2]);
            cells.add(cell);
            if (normals != null && normals[i / 3] != face) {
                int index = normals[i / 3];
                if (index < 0 || index >= directions.length) return null;
                faces.put(cell, directions[index]);
            }
            if (stateIndices != null && stateIndices[i / 3] != 0) {
                BlockState state = statePalette.get(stateIndices[i / 3]);
                if (state == null) return null;
                states.put(cell, state);
            }
            if (originals != null) {
                int index = originals[i / 3];
                if (index < 0 || index >= palette.size()) return null;
                if (palette.get(index) != source) variants.put(cell, palette.get(index));
            }
        }
        return new PaintSelection(new BlockPos(anchor[0], anchor[1], anchor[2]), new BlockPos(end[0], end[1], end[2]), Direction.values()[face],
                source, cells, Compat.getBoolean(tag, "Capped").orElse(false), Set.copyOf(palette), variants,
                Compat.getBoolean(tag, "Creative").orElse(false),
                Compat.getCompound(tag, "AnchorState").map(Compat::readBlockState).orElse(source.defaultBlockState()), states, faces);
    }
}
