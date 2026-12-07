package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** An ordered face-aware ramp. Ordinal interpolation preserves the artist's explicit ordering. */
final class PaintRamp {
    private final List<Pigments.Face> faces;
    private final List<BlockState> states;
    private final int[] bands;
    private final boolean measuredOrder;

    PaintRamp(List<Pigments.Face> entries, Direction face) {
        var oriented = new ArrayList<Pigments.Face>();
        for (var entry : entries) {
            var swatch = Pigments.orient(entry, face);
            if (swatch != null) oriented.add(swatch);
        }
        faces = List.copyOf(oriented);
        boolean ordered = faces.size() > 1;
        for (int i = 1; i < faces.size(); i++) {
            if (faces.get(i).l() < faces.get(i - 1).l()) ordered = false;
        }
        measuredOrder = ordered;
        states = faces.stream().map(Pigments::state).toList();
        bands = new int[states.size()];
        for (int i = 0; i < bands.length; i++) bands[i] = i + 1;
    }

    List<BlockState> states() { return states; }

    List<BlockState> textureTones(Pigments.Face base) {
        if (base == null) return List.of();
        return faces.stream()
                .filter(face -> !face.id().equals(base.id()) && Math.abs(face.l() - base.l()) <= .085)
                .sorted(Comparator.comparingDouble(face -> face.distance(base.l(), base.a(), base.b())))
                .limit(3)
                .sorted(Comparator.comparingDouble(Pigments.Face::l))
                .map(Pigments::state).toList();
    }

    record TextureTones(BlockState low, BlockState high, BlockState shade) {
        BlockState at(double field, boolean shaded) {
            if (shaded && shade != null) return shade;
            if (low == null) return high;
            return high == null || field < .5 ? low : high;
        }
    }

    TextureTones composition(Pigments.Face base, boolean automatic) {
        if (base == null) return new TextureTones(null, null, null);
        Pigments.Face low = null, high = null, shade = null;
        double lowScore = Double.POSITIVE_INFINITY;
        double highScore = Double.POSITIVE_INFINITY;
        double shadeScore = Double.POSITIVE_INFINITY;
        for (Pigments.Face candidate : faces) {
            if (candidate.id().equals(base.id()) && candidate.texture().equals(base.texture())) continue;
            double difference = candidate.l() - base.l();
            double score = candidate.distance(base.l(), base.a(), base.b());
            if (difference >= -.075 && difference < 0 && score < lowScore) {
                low = candidate;
                lowScore = score;
            }
            if (difference >= 0 && difference <= .075 && score < highScore) {
                high = candidate;
                highScore = score;
            }
            double distanceToShade = candidate.distance(base.l() - .105, base.a(), base.b());
            if (difference >= -.145 && difference < 0 && distanceToShade < shadeScore) {
                shade = candidate;
                shadeScore = distanceToShade;
            }
        }
        if (automatic && fullBlock(base)) {
            var atlas = Pigments.candidates(base.face());
            if (low == null) low = compositionTone(atlas, base, -.075, -.018, -.035);
            if (high == null) high = compositionTone(atlas, base, .018, .075, .035);
            double quietDarkness = low == null ? 0 : low.l() - base.l();
            double shadeLimit = Math.min(-.05, quietDarkness - .025);
            shade = compositionTone(faces, base, -.145, shadeLimit, -.105);
            if (shade == null) shade = compositionTone(atlas, base, -.145, shadeLimit, -.105);
        }
        if (low != null && (shade == null || shade.l() > low.l())) shade = low;
        return new TextureTones(low == null ? null : Pigments.state(low),
                high == null ? null : Pigments.state(high), shade == null ? null : Pigments.state(shade));
    }

    private static Pigments.Face compositionTone(List<Pigments.Face> candidates, Pigments.Face base,
                                                  double minLightDifference, double maxLightDifference, double target) {
        Pigments.Face best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (Pigments.Face candidate : candidates) {
            double difference = candidate.l() - base.l();
            if (candidate.id().equals(base.id()) || difference < minLightDifference || difference > maxLightDifference
                    || candidate.distance(candidate.l(), base.a(), base.b()) > .04 * .04) continue;
            double score = candidate.distance(base.l() + target, base.a(), base.b());
            if (score < bestScore && fullBlock(candidate)) {
                best = candidate;
                bestScore = score;
            }
        }
        return best;
    }

    private static boolean fullBlock(Pigments.Face face) {
        BlockState state = Pigments.state(face);
        return state.canOcclude() && state.getFluidState().isEmpty()
                && state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) >= 0
                && state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                && PaintSelection.creativeBlock(state);
    }

    private int anchor(Pigments.Face surface) {
        if (surface == null) return faces.size();
        for (int i = 0; i < faces.size(); i++) {
            var swatch = faces.get(i);
            if (swatch.id().equals(surface.id()) && swatch.texture().equals(surface.texture())) return i;
        }
        return faces.size();
    }

    BlockState shadow(BlockPos pos, Pigments.Face surface, double amount) {
        if (faces.isEmpty() || amount <= 0) return null;
        if (measuredOrder && surface != null) {
            double darkest = Math.min(surface.l(), faces.get(0).l());
            return lightness(pos, surface, surface.l() + amount * (darkest - surface.l()));
        }
        int base = anchor(surface);
        double steps = base * Math.min(1, amount);
        int darken = (int) steps;
        if (PaintMaterials.affects(pos, (int) Math.round((steps - darken) * 100))) darken++;
        return darken == 0 ? null : states.get(base - darken);
    }

    BlockState ordinary(BlockPos pos, Pigments.Face surface, PaintMaterials.Distribution distribution, int minY, int maxY) {
        if (faces.isEmpty()) return null;
        if (!measuredOrder) {
            int index = PaintMaterials.materialIndex(distribution, bands, pos, minY, maxY);
            return index < 0 ? null : states.get(index);
        }
        if (surface == null) return null;
        if (distribution == PaintMaterials.Distribution.VERTICAL_GRADIENT) {
            int index = PaintMaterials.materialIndex(distribution, bands, pos, minY, maxY);
            return index < 0 ? null : samePigment(surface, index) ? null : states.get(index);
        }
        // Center ordinary mottling on this surface's own lightness; the endpoints remain available for effects.
        int sample = PaintMaterials.materialValue(distribution, 101, pos);
        double target = surface.l() + (sample / 50.0 - 1) * .105;
        int upper = 0;
        while (upper + 1 < faces.size() && faces.get(upper).l() < target) upper++;
        int index = upper;
        if (upper > 0 && faces.get(upper).l() > target) {
            double low = faces.get(upper - 1).l();
            double mix = (target - low) / (faces.get(upper).l() - low);
            if (!PaintMaterials.affects(pos.offset(71, -13, 137), (int)Math.round(100 * mix))) index--;
        }
        return samePigment(surface, index) ? null : states.get(index);
    }

    private boolean samePigment(Pigments.Face surface, int index) {
        return surface.id().equals(faces.get(index).id()) && surface.texture().equals(faces.get(index).texture());
    }

    private BlockState lightness(BlockPos pos, Pigments.Face surface, double target) {
        if (target == surface.l()) return null;
        boolean darker = target < surface.l();
        int near = -1, far = -1;
        double nearLight = surface.l(), farLight = darker ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        for (int i = 0; i < faces.size(); i++) {
            double light = faces.get(i).l();
            if (darker ? light >= surface.l() : light <= surface.l()) continue;
            if (darker ? light >= target : light <= target) {
                if (darker ? light < nearLight : light > nearLight) {
                    near = i;
                    nearLight = light;
                }
            } else if (darker ? light > farLight : light < farLight) {
                far = i;
                farLight = light;
            }
        }
        int selected = near;
        if (far >= 0 && PaintMaterials.affects(pos.offset(71, -13, 137),
                (int)Math.round(100 * (target - nearLight) / (farLight - nearLight)))) selected = far;
        return selected < 0 ? null : states.get(selected);
    }
}
