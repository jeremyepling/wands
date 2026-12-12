package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.utils.WandUtils;

import java.util.HashMap;
import java.util.Map;

/** Measures the geometry immediately outside a facade. No signal depends on selection bounds. */
public final class ArchitecturalEffects {
    private ArchitecturalEffects() {}

    public static Analysis analyze(Level level, PaintSelection selection, PaintStyle style, int reach) {
        Analysis result = new Analysis(level, selection, style, reach);
        for (BlockPos cell : selection.cells()) {
            double influence = result.measure(cell);
            if (influence > 0) result.signals.put(cell, influence);
        }
        return result;
    }

    public static double influence(Level level, PaintSelection selection, BlockPos pos, PaintStyle style, int reach) {
        return selection.cells().contains(pos) ? new Analysis(level, selection, style, reach).measure(pos) : 0;
    }

    public static final class Analysis {
        private final Level level;
        private final PaintSelection selection;
        private final PaintStyle style;
        private final int reach;
        private final Map<BlockPos, BlockState> observed = new HashMap<>();
        private final Map<BlockPos, Integer> skylines = new HashMap<>();
        private final Map<BlockPos, Double> signals = new HashMap<>();
        private final Map<BlockState, Projection> shapes = new HashMap<>();

        private Analysis(Level level, PaintSelection selection, PaintStyle style, int reach) {
            this.level = level;
            this.selection = selection;
            this.style = style;
            this.reach = Math.max(0, Math.min(8, reach));
        }

        public double influence(BlockPos pos) {
            return signals.getOrDefault(pos, 0.0);
        }

        public boolean hasInfluence() {
            return !signals.isEmpty();
        }

        boolean deepGroundShade(BlockPos cell) {
            if (style != PaintStyle.GROUND || influence(cell) <= 0) return false;
            Direction face = selection.face();
            BlockPos exterior = cell.relative(face);
            for (int rise = 1; rise <= reach; rise++) {
                BlockPos inner = exterior.above(rise);
                BlockState innerState = at(inner);
                if (innerState == null) return false;
                if (projection(innerState).coverage < .75) continue;
                BlockState outerState = at(inner.relative(face));
                if (outerState != null && projection(outerState).coverage >= .75) return true;
            }
            return false;
        }

        /** Includes observations beyond the selected cells, e.g. a newly placed stair or an unloaded chunk. */
        public boolean matches(Level level, PaintSelection selection, PaintStyle style, int reach) {
            if (this.level != level || this.style != style || this.reach != Math.max(0, Math.min(8, reach))
                    || !this.selection.equals(selection)) return false;
            for (var entry : observed.entrySet()) {
                if (read(entry.getKey()) != entry.getValue()) return false;
            }
            for (var entry : skylines.entrySet()) {
                if (readSkyline(entry.getKey()) != entry.getValue()) return false;
            }
            return true;
        }

        private BlockState read(BlockPos pos) {
            if (!Compat.isInsideBuildHeight(level, pos.getY()) || !WandUtils.isChunkLoaded(level, pos)) return null;
            return level.getBlockState(pos);
        }

        private BlockState at(BlockPos pos) {
            // Null means unavailable and is also relevant when validating the cache.
            if (!observed.containsKey(pos)) observed.put(pos.immutable(), read(pos));
            return observed.get(pos);
        }

        private int readSkyline(BlockPos column) {
            if (!WandUtils.isChunkLoaded(level, column)) return Integer.MIN_VALUE;
            // MOTION_BLOCKING is synchronized with clients when chunks are sent.
            return level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
        }

        private double measure(BlockPos cell) {
            Direction face = selection.faceAt(cell);
            if (reach == 0 || face.getAxis() == Direction.Axis.Y) return 0;
            BlockState wall = at(cell);
            BlockPos outside = cell.relative(face);
            BlockState front = at(outside);
            if (wall == null || !wall.is(selection.original(cell)) || front == null || !front.isAir()) return 0;
            return switch (style) {
                case SHADOW, RUNOFF -> belowProjection(cell, outside);
                case GROUND -> aboveGround(outside, face);
                default -> 0;
            };
        }

        private double belowProjection(BlockPos cell, BlockPos outside) {
            for (int distance = 1; distance <= reach; distance++) {
                BlockPos lip = outside.above(distance);
                BlockState top = at(lip);
                if (top == null) return 0;
                Projection projection = projection(top);
                if (projection != Projection.NONE) {
                    double gap = distance - 1 + projection.bottom;
                    if (style == PaintStyle.SHADOW) return projection.coverage * fade(gap, reach);
                    return streak(lip, gap) * projection.coverage;
                }
                if (style == PaintStyle.RUNOFF) {
                    BlockState nextWall = at(cell.above(distance));
                    if (nextWall == null || !selection.sources().contains(nextWall.getBlock())) return 0;
                }
            }
            return 0;
        }

        private Projection projection(BlockState state) {
            return shapes.computeIfAbsent(state, key -> Projection.of(key, selection.face()));
        }

        private boolean endOrDrip(BlockPos lip) {
            Direction along = selection.face().getClockWise();
            BlockState left = at(lip.relative(along)), right = at(lip.relative(along.getOpposite()));
            // Unknown neighbor columns cannot establish an edge.
            if (left == null || right == null) return false;
            if (projection(left) == Projection.NONE || projection(right) == Projection.NONE) return true;
            int coordinate = lip.get(along.getAxis());
            int plane = lip.get(selection.face().getAxis());
            // One stable, irregularly spaced run per six blocks on a continuous horizontal lip.
            int offset = 1 + Math.floorMod(noise(Math.floorDiv(coordinate, 6), lip.getY(), plane), 4);
            return Math.floorMod(coordinate, 6) == offset;
        }

        private double streak(BlockPos lip, double gap) {
            if (endOrDrip(lip)) {
                double length = reach * (0.73 + 0.27 * fraction(lip));
                return fade(gap, length);
            }
            // The first row can spread onto a neighbor. Lower rows retain a single connected centre.
            if (gap >= 1.5) return 0;
            Direction along = selection.face().getClockWise();
            for (Direction step : new Direction[]{along, along.getOpposite()}) {
                BlockPos neighbor = lip.relative(step);
                BlockState state = at(neighbor);
                if (state != null && projection(state) != Projection.NONE && endOrDrip(neighbor)) {
                    return 0.35 * fade(gap, 1.5);
                }
            }
            return 0;
        }

        private double aboveGround(BlockPos outside, Direction face) {
            for (int distance = 1; distance <= reach; distance++) {
                BlockPos surface = outside.below(distance);
                BlockState state = at(surface);
                if (state == null) return 0;
                if (state.isAir() || (state.canBeReplaced() && state.getFluidState().isEmpty())) continue;
                if (!supportedTerrain(surface)) return 0;
                // Look beyond an eave for outdoor terrain, with one block of slope per column.
                BlockPos next = surface.relative(face);
                BlockPos nextGround = nearbyGround(next);
                if (nextGround == null) return 0;
                if (!openToSky(nextGround)) {
                    BlockPos beyond = nearbyGround(nextGround.relative(face));
                    if (beyond == null || !openToSky(beyond)) return 0;
                }
                return (0.80 + 0.20 * fraction(surface)) * fade(distance - 1, reach);
            }
            return 0;
        }

        private boolean openToSky(BlockPos pos) {
            BlockPos column = new BlockPos(pos.getX(), 0, pos.getZ());
            return skylines.computeIfAbsent(column, this::readSkyline) == pos.getY() + 1;
        }

        private BlockPos nearbyGround(BlockPos pos) {
            for (int offset = 1; offset >= -1; offset--) {
                BlockPos sample = pos.above(offset);
                if (terrainColumn(sample)) return sample;
            }
            return null;
        }

        private boolean terrainColumn(BlockPos pos) {
            BlockState above = at(pos.above());
            return above != null && (above.isAir() || above.canBeReplaced() && above.getFluidState().isEmpty())
                    && supportedTerrain(pos);
        }

        private boolean supportedTerrain(BlockPos pos) {
            BlockState surface = at(pos);
            if (!terrain(surface) || !terrain(at(pos.below()))) return false;
            // Stone decks often have a solid underside with air below it. Require a natural substrate there.
            return !(surface.is(BlockTags.BASE_STONE_OVERWORLD) || surface.is(BlockTags.BASE_STONE_NETHER))
                    || terrain(at(pos.below(2)));
        }
    }

    private record Projection(double bottom, double coverage) {
        private static final Projection NONE = new Projection(0, 0);

        private static Projection of(BlockState state, Direction face) {
            if (state.isAir() || !state.canOcclude() && !state.is(BlockTags.SLABS) && !state.is(BlockTags.STAIRS)
                    || state.getBlock().hasDynamicShape() || state.hasBlockEntity()) return NONE;
            // Read the state's actual stair/slab/solid collision geometry without asking neighbor chunks for shapes.
            var boxes = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
            double bottom = 0;
            int covered = 0;
            for (double depth : new double[]{0.2, 0.7}) {
                double normal = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? depth : 1 - depth;
                for (double tangent : new double[]{0.25, 0.75}) {
                    double x = face.getAxis() == Direction.Axis.X ? normal : tangent;
                    double z = face.getAxis() == Direction.Axis.Z ? normal : tangent;
                    double lowest = 1;
                    for (AABB box : boxes) {
                        if (x > box.minX && x < box.maxX && z > box.minZ && z < box.maxZ) lowest = Math.min(lowest, box.minY);
                    }
                    if (lowest < 1) {
                        bottom += lowest;
                        covered++;
                    }
                }
            }
            return covered < 2 ? NONE : new Projection(bottom / covered, covered / 4.0);
        }
    }

    private static boolean terrain(BlockState state) {
        // Newer vanilla dirt tags contain bare soils only. A living surface still seeds weathering.
        return state != null && (state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.MYCELIUM) || state.is(Blocks.PODZOL)
                || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY) || state.is(Blocks.MUD) || state.is(Blocks.BEDROCK));
    }

    private static double fade(double distance, double range) {
        return Math.max(0, 1 - distance / range);
    }

    private static double fraction(BlockPos pos) {
        return (noise(pos.getX(), pos.getY(), pos.getZ()) & 0xffff) / 65535.0;
    }

    private static int noise(int x, int y, int z) {
        long n = x * 0x632BE59BD9B4E019L + y * 0x9E3779B185EBCA87L + z * 0xC2B2AE3D27D4EB4FL;
        n = (n ^ n >>> 30) * 0xBF58476D1CE4E5B9L;
        n = (n ^ n >>> 27) * 0x94D049BB133111EBL;
        return (int) (n ^ n >>> 31);
    }
}
