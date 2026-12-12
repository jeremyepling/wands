package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.compat.Compat;


public final class PaintMaterials {
    private static final String DISTRIBUTION = "PaintDistribution";
    private static final String TEXTURE_WINDOW = "PaintTextureWindow";

    public enum Distribution {
        RANDOM("item.wands.random"),
        ORGANIC_PATCHES("item.wands.organic_patches"),
        VERTICAL_GRADIENT("item.wands.gradient");

        private final String key;

        Distribution(String key) {
            this.key = key;
        }

        public Component label() {
            return Compat.translatable(key);
        }
    }

    private PaintMaterials() {}

    static boolean hasTextureWindow(ItemStack brush) {
        return Compat.getTags(brush).contains(TEXTURE_WINDOW);
    }

    public static int textureWindow(ItemStack brush) {
        return Math.max(1, Math.min(PigmentPalette.MAX_TONES, Compat.getInt(Compat.getTags(brush), TEXTURE_WINDOW).orElse(3)));
    }

    public static Distribution distribution(ItemStack brush) {
        int stored = Compat.getInt(Compat.getTags(brush), DISTRIBUTION).orElse(-1);
        Distribution[] choices = Distribution.values();
        return stored >= 0 && stored < choices.length ? choices[stored] : Distribution.RANDOM;
    }

    public static void setDistribution(ItemStack brush, Distribution distribution) {
        CompoundTag data = Compat.getTags(brush);
        data.putInt(DISTRIBUTION, distribution.ordinal());
        Compat.saveCustomData(brush, data);
    }

    public static void cycleDistribution(ItemStack brush, int step) {
        cycleDistribution(brush, distribution(brush), step);
    }

    public static void cycleDistribution(ItemStack brush, Distribution current, int step) {
        Distribution[] choices = Distribution.values();
        setDistribution(brush, choices[Math.floorMod(current.ordinal() + step, choices.length)]);
    }

    public static boolean affects(BlockPos cell, int intensity) {
        return bucket(hash(cell.getX(), cell.getY(), cell.getZ(), 0x9E3779B97F4A7C15L), 100) < intensity;
    }

    public static int brushMaterialIndex(Distribution distribution, int[] thresholds, BlockPos cell, int minY, int maxY) {
        if (distribution != Distribution.VERTICAL_GRADIENT) return materialIndex(distribution, thresholds, cell, minY, maxY);
        if (thresholds.length == 0 || maxY < minY) return -1;
        double height = maxY - (double) minY + 1;
        double row = (cell.getY() - (double) minY + .5) / height;
        // Sample toward the middle so a wall can omit extreme swatches even at full intensity.
        double tone = .13 + .74 * row + OrganicBlend.gradientOffset(cell);
        int total = thresholds[thresholds.length - 1];
        int value = Math.max(0, Math.min(total - 1, (int) (tone * total)));
        return weightedIndex(thresholds, value);
    }

    public static int materialIndex(Distribution distribution, int[] thresholds, BlockPos cell, int minY, int maxY) {
        if (thresholds.length == 0) return -1;
        int total = thresholds[thresholds.length - 1];
        int value;
        switch (distribution) {
            case VERTICAL_GRADIENT -> {
                if (minY >= maxY) return -1;
                if (cell.getY() <= minY) value = 0;
                else if (cell.getY() >= maxY) value = total - 1;
                else {
                    long row = (long) cell.getY() - minY;
                    long height = (long) maxY - minY + 1;
                    int jitter = bucket(hash(cell.getX(), 0, cell.getZ(), 0xD1B54A32D192ED03L), 513) - 256;
                    // Sample each row at its centre with up to a quarter-block of lateral dither.
                    value = (int) ((row * 1024 + 512 + jitter) * total / (height * 1024));
                }
            }
            default -> value = materialValue(distribution, total, cell);
        }
        return weightedIndex(thresholds, value);
    }

    public static Direction gradientAxis(Direction face, boolean horizontal) {
        if (!horizontal) return Direction.UP;
        return face == null || face.getAxis() == Direction.Axis.Y ? Direction.EAST : face.getCounterClockWise();
    }

    public static int coordinate(BlockPos pos, Direction axis) {
        return pos.get(axis.getAxis()) * axis.getAxisDirection().getStep();
    }

    public static int gradientIndex(int[] weights, BlockPos cell, Direction axis, int min, int max, boolean reverse) {
        if (weights.length == 0) return -1;
        int total = weights[weights.length - 1];
        double tone = .5;
        int dominant = -1;
        if (max > min) {
            int coordinate = coordinate(cell, axis);
            double t = (coordinate - (double)min) / (max - (double)min);
            if (t <= 0) tone = 0;
            else if (t >= 1) tone = 1;
            else {
                dominant = weightedIndex(weights, Math.min(total - 1, (int)((reverse ? 1-t : t)*total)));
                double share = (weights[dominant] - (dominant == 0 ? 0 : weights[dominant-1])) / (double)total;
                double offset = OrganicBlend.gradientOffset(cell) * Math.min(share * 1.6, 8.0 / (max-min));
                tone = Math.max(0, Math.min(1, t + offset));
            }
        }
        int value = Math.min(total - 1, (int)((reverse ? 1-tone : tone) * total));
        int index = weightedIndex(weights, value);
        return dominant < 0 ? index : Math.max(dominant-1, Math.min(dominant+1, index));
    }

    private static int weightedIndex(int[] thresholds, int value) {
        for (int i = 0; i < thresholds.length; i++) {
            if (value < thresholds[i]) return i;
        }
        return -1;
    }

    static int materialValue(Distribution distribution, int total, BlockPos cell) {
        return distribution == Distribution.ORGANIC_PATCHES ? organicCell(cell, total)
                : bucket(hash(cell.getX(), cell.getY(), cell.getZ(), 0xC13FA9A902A6328FL), total);
    }

    private static int organicCell(BlockPos cell, int total) {
        int size = 5;
        int gridX = Math.floorDiv(cell.getX(), size);
        int gridY = Math.floorDiv(cell.getY(), size);
        int gridZ = Math.floorDiv(cell.getZ(), size);
        int nearest = Integer.MAX_VALUE;
        long chosen = 0;
        // Jitter cell centres in three dimensions so patches stay coherent on floors and walls.
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int x = gridX + dx, y = gridY + dy, z = gridZ + dz;
                    long center = hash(x, y, z, 0x91E10DA5C79E7B1DL);
                    int a = (int) (x * (long) size - cell.getX()) + bucket(center, size);
                    int b = (int) (y * (long) size - cell.getY()) + bucket(center >>> 8, size);
                    int c = (int) (z * (long) size - cell.getZ()) + bucket(center >>> 16, size);
                    int distance = a * a + b * b + c * c;
                    if (distance < nearest) {
                        nearest = distance;
                        chosen = hash(x, y, z, 0xD6E8FEB86659FD93L);
                    }
                }
            }
        }
        return bucket(chosen, total);
    }

    private static long hash(int x, int y, int z, long salt) {
        long value = salt ^ x * 0x632BE59BD9B4E019L ^ y * 0x9E3779B185EBCA87L ^ z * 0xC2B2AE3D27D4EB4FL;
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }

    private static int bucket(long hash, int bound) {
        return (int) Long.remainderUnsigned(hash, bound);
    }
}
