package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/** A single stationary three-dimensional field, shared by walls, floors and subsequent strokes. */
final class OrganicBlend {
    private static final SimplexNoise NOISE = new SimplexNoise(RandomSource.create(0x43EA6D91L));

    private OrganicBlend() {}

    private static double noise(double x, double y, double z) {
        //? if < 26.3 {
        return NOISE.getValue(x, y, z);
        //? } else {
        /*return NOISE.get(x, y, z);
        *///? }
    }

    static int tone(BlockPos pos, int count, int patchSize, int strength) {
        if (count <= 1) return 0;
        double tone = field(pos, patchSize) * (count - 1);
        int lower = (int) tone;
        if (lower == count - 1) return lower;

        // Only the narrow boundary between two tonal neighbors is eligible for dithering.
        double fraction = tone - lower;
        double width = strength * .008;
        if (Math.abs(fraction - .5) >= width * .5 || width == 0) {
            return fraction < .5 ? lower : lower + 1;
        }
        int chance = (int) Math.round(100 * ((fraction - .5) / width + .5));
        return PaintMaterials.affects(pos, chance) ? lower + 1 : lower;
    }

    static boolean covers(BlockPos pos, double amount) {
        return amount >= 100 || amount > 0 && field(pos, 6) > .86 - .72 * amount / 100;
    }

    static double gradientOffset(BlockPos pos) {
        // Broad lobes move neighboring rows together; the smaller field breaks up their edges.
        double x = pos.getX(), y = pos.getY(), z = pos.getZ();
        double broad = noise(.18 * x + 17.4, .12 * y, .18 * z - 9.7);
        double edge = noise(.43 * x - 28.2, .36 * y + 11.5, .43 * z);
        return .21 * broad + .07 * edge;
    }

    static double field(BlockPos pos, int patchSize) {
        double scale = 0.51 / patchSize;
        double x = pos.getX() * scale, y = pos.getY() * scale, z = pos.getZ() * scale;

        // Warp the broad contours smoothly. Offsets decorrelate the displacement along each axis.
        double u = x + .30 * noise(x + 19.4, y, z);
        double v = y + .30 * noise(x, y - 37.2, z);
        double w = z + .30 * noise(x, y, z + 11.8);
        double broad = noise(u + 8.3, v - 5.7, w + 14.2);
        double edge = noise(2.7 * u - 31.7, 2.7 * v, 2.7 * w);
        return Math.max(0, Math.min(1, .5 + .56 * broad + .095 * edge));
    }
}
