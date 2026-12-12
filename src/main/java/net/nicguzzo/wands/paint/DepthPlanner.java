package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.nicguzzo.wands.paint.BrushDepth.Kind;

import java.util.*;

/** Apply relief to the color plan, including cells left unchanged by color intensity. */
final class DepthPlanner {
    private record Cell(BlockPos pos, int rank, int roll) {}
    private record Material(Block block, Direction face, Kind kind) {}

    static Map<BlockPos, BlockState> apply(Level level, PaintSelection selection, Map<BlockPos, BlockState> colors,
                                             BrushDepth depth, int seed) {
        if (!depth.active()) return colors;
        var changes = new LinkedHashMap<>(colors);
        var cells = new HashSet<>(selection.cells());
        var shapes = new HashMap<Material, Optional<Block>>();
        var candidates = new ArrayList<Cell>();
        for (BlockPos pos : selection.cells()) {
            Direction face = selection.faceAt(pos);
            if (!selection.stillEligible(level, pos) || changes.containsKey(pos.relative(face))) continue;
            BlockState current = level.getBlockState(pos);
            if (!current.getFluidState().isEmpty() || current.hasBlockEntity()) continue;
            if (current.getBlock() instanceof StairBlock && face == Direction.UP) {
                // Carry the existing roof pitch through ordinary color changes.
                BlockState color = changes.get(pos);
                if (color != null) {
                    Block stair = resolve(shapes, depth, color.getBlock(), face, Kind.STAIRS);
                    if (stair == null) changes.remove(pos);
                    else put(level, selection, changes, pos, stair.withPropertiesOf(current));
                }
            } else if (!current.isCollisionShapeFullBlock(level, pos)) continue;
            if (corner(cells, pos, face) && !(current.getBlock() instanceof StairBlock)) continue;
            BlockPos sample = pos.offset(seed & 1023, (seed >>> 10) & 1023, seed >>> 20);
            int roll = PaintMaterials.materialValue(PaintMaterials.Distribution.RANDOM, 1_000_000, sample);
            int noise = (int) (OrganicBlend.field(sample.offset(47, 13, 89), 3) * 250_000);
            int rank = noise + PaintMaterials.materialValue(PaintMaterials.Distribution.RANDOM, 750_000,
                    sample.offset(53, 71, -31));
            candidates.add(new Cell(pos, rank, roll));
        }
        candidates.sort(Comparator.comparingInt(Cell::rank).thenComparingLong(c -> c.pos.asLong()));
        int target = Math.max(1, Math.round(candidates.size() * depth.amount() / 100f));
        int placed = 0;
        for (Cell cell : candidates) {
            if (placed >= target) break;
            BlockPos pos = cell.pos;
            Direction face = selection.faceAt(pos);
            BlockState current = level.getBlockState(pos);
            BlockState color = colors.getOrDefault(pos, current);
            boolean roof = current.getBlock() instanceof StairBlock;
            if (!roof && !color.isCollisionShapeFullBlock(level, pos)) continue;
            if (!PaintSelection.supportedTarget(level, pos, current)) continue;
            BlockPos behind = pos.relative(face.getOpposite());
            BlockState backing = changes.getOrDefault(behind, level.getBlockState(behind));
            boolean backed = backing.isCollisionShapeFullBlock(level, behind) && !cells.contains(behind);
            if (roof && depth.enabled(Kind.STAIRS)) {
                if (current.getValue(StairBlock.SHAPE) != StairsShape.STRAIGHT) continue;
                // Reverse an occasional backed step along the same axis. Turning across
                // the slope can also reshape the unselected stairs beside it.
                Direction pitch = current.getValue(StairBlock.FACING);
                if (backed && placed % 3 == 1
                        && !(level.getBlockState(pos.relative(pitch)).getBlock() instanceof StairBlock)
                        && !(level.getBlockState(pos.relative(pitch.getOpposite())).getBlock() instanceof StairBlock)) {
                    Block stair = resolve(shapes, depth, color.getBlock(), face, Kind.STAIRS);
                    if (stair != null && put(level, selection, changes, pos,
                            stair.withPropertiesOf(current).setValue(StairBlock.FACING, pitch.getOpposite()))) {
                        placed++;
                        continue;
                    }
                }
                Block full = BrushDepth.full(color.getBlock());
                if (!(full instanceof StairBlock) && full.defaultBlockState().isCollisionShapeFullBlock(level, pos)
                        && put(level, selection, changes, pos, full.defaultBlockState())) placed++;
                continue;
            }
            Kind[] kinds = Kind.values();
            for (int index = 0; index < kinds.length; index++) {
                Kind kind = kinds[(cell.roll + index) % kinds.length];
                boolean horizontal = face.getAxis() == Direction.Axis.Y;
                if (!depth.enabled(kind) || kind == Kind.WALLS && (horizontal || !backed)
                        || kind == Kind.SLABS && !horizontal && !backed) continue;
                Block shape = resolve(shapes, depth, color.getBlock(), face, kind);
                if (shape == null || !compatibleNeighbors(level, changes, pos, face, kind)) continue;
                BlockState state = orient(shape.defaultBlockState(), face, backed, cell.roll / 3);
                state = Block.updateFromNeighbourShapes(state, level, pos);
                if (!backed && !state.isFaceSturdy(level, pos, face.getOpposite())) continue;
                if (put(level, selection, changes, pos, state)) {
                    placed++;
                    break;
                }
            }
        }
        return changes;
    }

    private static Block resolve(Map<Material, Optional<Block>> cache, BrushDepth depth, Block block,
                                 Direction face, Kind kind) {
        return cache.computeIfAbsent(new Material(block, face, kind),
                key -> Optional.ofNullable(depth.resolve(block, face, kind))).orElse(null);
    }

    private static boolean corner(Set<BlockPos> cells, BlockPos pos, Direction face) {
        for (Direction d : List.of(Direction.EAST, Direction.UP, Direction.SOUTH)) {
            if (d.getAxis() == face.getAxis()) continue;
            if (cells.contains(pos.relative(d)) && cells.contains(pos.relative(d.getOpposite()))) return false;
        }
        return true;
    }

    private static boolean compatibleNeighbors(Level level, Map<BlockPos, BlockState> changes, BlockPos pos,
                                               Direction face, Kind kind) {
        // Keep generated connections stable during sequential placement. A row of
        // wall pieces connects just as it would to the solid neighbors it replaces.
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            BlockState before = level.getBlockState(neighbor);
            BlockState after = changes.getOrDefault(neighbor, before);
            if (before.getBlock() instanceof WallBlock || before.getBlock() instanceof StairBlock) return false;
            if (after.getBlock() instanceof WallBlock && kind == Kind.WALLS
                    && dir.getAxis() != Direction.Axis.Y && dir.getAxis() != face.getAxis()) continue;
            if (BrushDepth.dryShape(after)) return false;
        }
        return true;
    }

    private static BlockState orient(BlockState state, Direction face, boolean backed, int roll) {
        if (state.getBlock() instanceof WallBlock) return state;
        boolean floor = face.getAxis() == Direction.Axis.Y;
        boolean top = floor ? face == Direction.DOWN : (roll & 1) == 0;
        if (state.getBlock() instanceof SlabBlock)
            return state.setValue(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM);
        Direction facing = face.getOpposite();
        if (floor) facing = Direction.from2DDataValue((roll / 2) % 4);
        else if (backed) {
            int turn = (roll / 2) % 4;
            if (turn == 1) facing = face.getClockWise();
            if (turn == 2) facing = face.getCounterClockWise();
        }
        return state.setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM);
    }

    private static boolean put(Level level, PaintSelection selection, Map<BlockPos, BlockState> changes,
                               BlockPos pos, BlockState state) {
        BlockState current = level.getBlockState(pos);
        if (current == state) {
            changes.remove(pos);
            return false;
        }
        if (!PaintSelection.supportedTarget(level, pos, state) || !PaintSelection.creativeBlock(state)
                || !selection.creative() && (current.getLightEmission() != state.getLightEmission()
                || !BrushDepth.dryShape(state) && !PaintSelection.buildingBlock(level, pos, state))) return false;
        changes.put(pos, state);
        return true;
    }
}
