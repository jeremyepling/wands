package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** An ordered face-aware ramp. Ordinal interpolation preserves the artist's explicit ordering. */
final class PaintRamp {
    private final List<Pigments.Face> faces;
    private final List<BlockState> states;
    private final BlockState[] statesBySwatch;
    private final int[] bands;
    private final boolean measuredOrder;

    PaintRamp(List<Pigments.Face> entries, Direction face) {
        var oriented = new ArrayList<Pigments.Face>();
        statesBySwatch = new BlockState[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            var swatch = Pigments.orient(entries.get(i), face);
            if (swatch != null) {
                oriented.add(swatch);
                statesBySwatch[i] = Pigments.state(swatch);
            }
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

    BlockState swatchState(int index) {
        return index < statesBySwatch.length ? statesBySwatch[index] : null;
    }

    /** Smaller panels have fewer rows over which to develop contrast. Keep the clicked tone as the anchor. */
    PaintRamp forSurface(Pigments.Face anchor, int cells) {
        if (cells >= 144 || anchor == null || faces.isEmpty()) return this;
        double fraction = Math.max(0, cells - 36) / 108.0;
        double fullRange = faces.stream().mapToDouble(face -> Math.abs(face.l() - anchor.l())).max().orElse(0);
        double range = .055 + fraction * (fullRange - .055);
        if (range >= fullRange) return this;
        return new PaintRamp(faces.stream().filter(face -> Math.abs(face.l() - anchor.l()) <= range).toList(), anchor.face());
    }

    static List<Pigments.Face> textureSwatches(List<Pigments.Face> faces, Pigments.Face base, int window) {
        if (base == null) return List.of();
        return faces.stream()
                .filter(face -> !face.id().equals(base.id()) && (window > 3 || Math.abs(face.l() - base.l()) <= .05
                        && face.distance(base.l(), base.a(), base.b()) <= .055 * .055))
                .sorted(Comparator.comparingDouble(face -> face.distance(base.l(), base.a(), base.b())))
                .limit(Math.max(1, window))
                .sorted(Comparator.comparingDouble(Pigments.Face::l))
                .toList();
    }

    List<BlockState> textureTones(Pigments.Face base, int window) {
        return textureSwatches(faces, base, window).stream().map(Pigments::state).toList();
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
            int index = PaintMaterials.brushMaterialIndex(distribution, bands, pos, minY, maxY);
            return index < 0 ? null : states.get(index);
        }
        if (surface == null) return null;
        if (distribution == PaintMaterials.Distribution.VERTICAL_GRADIENT) {
            int index = PaintMaterials.brushMaterialIndex(distribution, bands, pos, minY, maxY);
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
