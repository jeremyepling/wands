package net.nicguzzo.wands.paint;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.nicguzzo.wands.compat.Compat;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Client and server use the same measured face colors. All distances are squared Euclidean OKLab. */
public final class Pigments {
    public record Face(String id, String texture, Direction face, Map<String, String> properties,
                       double l, double a, double b) {
        public Face { properties = Map.copyOf(properties); }
        double distance(double light, double greenRed, double blueYellow) {
            double dl = l - light, da = a - greenRed, db = b - blueYellow;
            return dl * dl + da * da + db * db;
        }

        public double distanceTo(Face other) {
            return distance(other.l, other.a, other.b);
        }

        public boolean closeTextureTone(Face base) {
            return Math.abs(l - base.l) <= .05 && distanceTo(base) <= .055 * .055;
        }
    }

    private record Ramp(String name, List<Face> entries) {}
    private record Accent(PaintStyle style, Face reference, Ramp ramp) {}
    private static final double MAX_AUTOMATIC_TONE_SPAN = .20;
    private static final double MAX_COLOR_DISTANCE_SQUARED = .08 * .08;
    private static final double GENERATED_TONE_STEP = .026;
    private static final Comparator<Face> TONES = Comparator.comparingDouble(Face::l).thenComparing(Face::id)
            .thenComparing(Face::texture);
    private static final class Holder { static final Catalog CATALOG = new Catalog(); }

    private Pigments() {}

    /** Convert measured OKLab swatches to sRGB for the item tint. */
    public static int rgb(Face face) {
        double l = Math.pow(face.l() + .3963377774 * face.a() + .2158037573 * face.b(), 3);
        double m = Math.pow(face.l() - .1055613458 * face.a() - .0638541728 * face.b(), 3);
        double s = Math.pow(face.l() - .0894841775 * face.a() - 1.291485548 * face.b(), 3);
        return channel(4.0767416621*l - 3.3077115913*m + .2309699292*s) << 16
                | channel(-1.2684380046*l + 2.6097574011*m - .3413193965*s) << 8
                | channel(-.0041960863*l - .7034186147*m + 1.707614701*s);
    }

    private static int channel(double linear) {
        double srgb = linear <= .0031308 ? 12.92 * linear : 1.055 * Math.pow(linear, 1 / 2.4) - .055;
        return (int)Math.round(255 * Math.max(0, Math.min(1, srgb)));
    }

    /** Returns null for an unmeasured face. Never substitutes another face of a directional model. */
    public static Face appearance(BlockState state, Direction normal) {
        if (state == null || normal == null) return null;
        return Holder.CATALOG.lookup(state, normal);
    }

    public static BlockState state(Face entry) {
        if (entry == null) return Blocks.AIR.defaultBlockState();
        BlockState state = Compat.getBlockById(entry.id).defaultBlockState();
        for (var field : entry.properties.entrySet()) {
            Property<?> property = state.getBlock().getStateDefinition().getProperty(field.getKey());
            if (property == null) return Blocks.AIR.defaultBlockState();
            state = set(state, property, field.getValue());
            if (state.isAir()) return state;
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState set(BlockState state, Property<T> property, String value) {
        return property.getValue(value).map(v -> state.setValue(property, v)).orElse(Blocks.AIR.defaultBlockState());
    }

    private static <T extends Comparable<T>> String value(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static boolean matches(BlockState state, Face entry) {
        for (var field : entry.properties.entrySet()) {
            Property<?> prop = state.getBlock().getStateDefinition().getProperty(field.getKey());
            if (prop == null || !value(state, prop).equals(field.getValue())) return false;
        }
        return true;
    }

    public static List<Face> ramp(BlockState state, Direction normal) { return resolve(state, normal).entries; }
    public static String paletteName(BlockState state, Direction normal) { return resolve(state, normal).name; }

    private static List<Face> colorFamily(Face anchor) {
        var tones = ramp(state(anchor), anchor.face);
        return tones.isEmpty() ? List.of(anchor) : tones;
    }

    /** Fit the same tonal targets using obtainable material variants, including equivalent textures. */
    public static List<Face> stockedRamp(Face anchor, Set<net.minecraft.world.item.Item> stock) {
        if (stock.isEmpty()) return List.of();
        var candidates = candidates(anchor.face).stream()
                .filter(face -> stock.contains(state(face).getBlock().asItem())).toList();
        var chosen = new LinkedHashMap<String, Face>();
        if (stock.contains(state(anchor).getBlock().asItem())) chosen.put(anchor.id, anchor);
        for (Face target : colorFamily(anchor)) {
            var closest = candidates.stream().min(Comparator.comparingDouble(f -> f.distance(target.l, target.a, target.b)));
            closest.filter(f -> f.distance(target.l, target.a, target.b) <= .14 * .14)
                    .ifPresent(f -> chosen.putIfAbsent(f.id, f));
        }
        if (chosen.isEmpty()) candidates.stream().min(Comparator.comparingDouble(f -> f.distance(anchor.l, anchor.a, anchor.b)))
                .ifPresent(f -> chosen.put(f.id, f));
        return chosen.values().stream().sorted(TONES).limit(7).toList();
    }

    public static List<Face> ramp(BlockState state, Direction normal, PaintStyle style) {
        return resolve(state, normal, style).entries;
    }

    public static String paletteName(BlockState state, Direction normal, PaintStyle style) {
        return resolve(state, normal, style).name;
    }

    private static Ramp resolve(BlockState state, Direction normal, PaintStyle style) {
        Face anchor = appearance(state, normal);
        if (anchor == null || style == null) return resolve(state, normal);
        return Holder.CATALOG.styleCache.get(style).computeIfAbsent(anchor,
                key -> Holder.CATALOG.forBrush(key, style));
    }

    static Face uprightBasalt(Face swatch) {
        if (swatch == null || !(swatch.id.equals("minecraft:basalt") || swatch.id.equals("minecraft:polished_basalt"))) return swatch;
        return appearance(Compat.getBlockById(swatch.id).defaultBlockState(), swatch.face);
    }

    private static Ramp resolve(BlockState state, Direction normal) {
        Face anchor = appearance(state, normal);
        return anchor == null ? new Ramp("", List.of()) : Holder.CATALOG.cache.computeIfAbsent(anchor, Holder.CATALOG::resolve);
    }

    /** Same visible texture, oriented toward the newly exposed side if this state can present it there. */
    public static Face orient(Face entry, Direction normal) {
        if (entry == null || normal == null) return null;
        if (entry.face == normal) return entry;
        Face current = appearance(state(entry), normal);
        if (current != null && current.texture.equals(entry.texture)) return current;
        return Holder.CATALOG.measured.get(normal).stream()
                .filter(f -> f.id.equals(entry.id) && f.texture.equals(entry.texture)).findFirst().orElse(null);
    }

    public static Map<String, List<Face>> library(Direction normal) {
        Map<String, List<Face>> palettes = new LinkedHashMap<>();
        for (Ramp ramp : Holder.CATALOG.library.get(normal)) palettes.put(ramp.name, ramp.entries);
        return java.util.Collections.unmodifiableMap(palettes);
    }

    public static List<Face> candidates(Direction normal) { return Holder.CATALOG.pool.get(normal); }

    static List<Face> pickerFaces(Direction normal) { return Holder.CATALOG.picker.get(normal); }

    /** The offered swatch for this measured face, including faces from existing personal palettes. */
    public static Face pickerFace(Face face) { return Holder.CATALOG.representatives.get(face); }

    /** Start with the automatic swatches, then match textures across the selected tonal range. */
    public static List<Face> similar(Face selected, Direction normal) {
        return ranked(selected, normal, MAX_COLOR_DISTANCE_SQUARED);
    }

    public static List<Face> nearest(Face selected, Direction normal, int count) {
        if (count <= 0) return List.of();
        return ranked(selected, normal, Double.POSITIVE_INFINITY).stream().limit(count).toList();
    }

    private static List<Face> ranked(Face selected, Direction normal, double maxDistance) {
        if (selected == null || normal == null) return List.of();
        Face oriented = orient(selected, normal);
        Face current = pickerFace(oriented);
        Face anchor = oriented == null ? selected : oriented;
        var family = colorFamily(anchor);
        var swatches = new LinkedHashSet<Face>();
        for (Face tone : family) {
            Face representative = pickerFace(orient(tone, normal));
            if (representative != null && !representative.equals(current)
                    && distanceToFamily(representative, anchor, family) <= maxDistance) swatches.add(representative);
        }

        record Match(Face face, double distance) {}
        var alternatives = pickerFaces(normal).stream()
                .filter(f -> !f.equals(current) && !swatches.contains(f))
                .map(f -> new Match(f, distanceToFamily(f, anchor, family)))
                .filter(match -> match.distance() <= maxDistance)
                .sorted(Comparator.comparingDouble(Match::distance))
                .map(Match::face);
        return java.util.stream.Stream.concat(swatches.stream(), alternatives).toList();
    }

    private static double toneDistance(Face candidate, Face anchor, double lightness) {
        return candidate.distance(lightness, anchor.a, anchor.b);
    }

    private static double distanceToFamily(Face face, Face anchor, List<Face> family) {
        // Use the ramp's lightness levels, keeping the selected color just as in automatic generation.
        // Otherwise a near match (e.g. a yellowish green for emerald) can pull in unrelated colors.
        double best = Double.POSITIVE_INFINITY;
        for (Face tone : family) best = Math.min(best, toneDistance(face, anchor, tone.l));
        return best;
    }

    private static final class Catalog {
        final Set<Block> fullCubeModels = blocksFrom("full_cube_models");
        final Set<Block> survivalExclusions = blocksFrom("survival_exclusions");
        final Map<Block, List<Face>> byBlock = new HashMap<>();
        final Map<Direction, List<Face>> measured = new EnumMap<>(Direction.class);
        final Map<Direction, List<Face>> pool = new EnumMap<>(Direction.class);
        final Map<Direction, List<Face>> picker = new EnumMap<>(Direction.class);
        final Map<Face, Face> representatives = new HashMap<>();
        final Map<Direction, List<Ramp>> library = new EnumMap<>(Direction.class);
        final Map<Face, Ramp> cache = new ConcurrentHashMap<>();
        final Map<PaintStyle, Map<Face, Ramp>> styleCache = new EnumMap<>(PaintStyle.class);
        final List<Accent> accents = new ArrayList<>();
        final Set<String> brushPaletteNames = new HashSet<>();

        Catalog() {
            for (PaintStyle style : PaintStyle.values()) styleCache.put(style, new ConcurrentHashMap<>());
            for (Direction normal : Direction.values()) {
                measured.put(normal, new ArrayList<>());
                library.put(normal, new ArrayList<>());
            }
            var catalog = json("faces").getAsJsonArray();
            Face[][] rows = new Face[catalog.size()][Direction.values().length];
            for (int i = 0; i < rows.length; i++) {
                JsonObject data = catalog.get(i).getAsJsonObject();
                Map<String, String> properties = new HashMap<>();
                if (data.has("properties")) data.getAsJsonObject("properties").entrySet()
                        .forEach(e -> properties.put(e.getKey(), e.getValue().getAsString()));
                JsonElement faces = data.get("face");
                if (faces.isJsonArray()) {
                    for (var f : faces.getAsJsonArray()) add(rows[i], data, properties, f.getAsString());
                } else add(rows[i], data, properties, faces.getAsString());
            }
            for (var entries : byBlock.values()) {
                entries.sort(Comparator.comparingInt((Face f) -> f.properties.size()).reversed());
            }
            var groups = json("picker").getAsJsonObject();
            for (Direction normal : Direction.values())
                indexPicker(rows, normal, groups.getAsJsonArray(normal.getSerializedName()));
            loadPalettes("palettes");
            loadPalettes("study_palettes");
            loadPalettes("brush_palettes");
        }

        private void indexPicker(Face[][] rows, Direction normal, JsonArray groups) {
            var swatches = new ArrayList<Face>();
            var materials = new ArrayList<Face>();
            for (var group : groups) {
                Face representative = null;
                Set<String> blocks = new HashSet<>();
                var indices = group.getAsJsonArray();
                for (var index : indices) {
                    Face face = rows[index.getAsInt()][normal.ordinal()];
                    if (face == null) continue;
                    // A more specific multipart selector can override this row on the resolved state.
                    BlockState candidate = state(face);
                    Face visible = lookup(candidate, normal);
                    if (visible == null || !visible.texture.equals(face.texture)) continue;
                    measured.get(normal).add(face);
                    if (suggested(candidate) && blocks.add(face.id)) {
                        materials.add(face);
                        if (representative == null) representative = face;
                    }
                }
                if (representative != null) {
                    swatches.add(representative);
                    for (var index : indices) {
                        Face alias = rows[index.getAsInt()][normal.ordinal()];
                        if (alias != null) representatives.put(alias, representative);
                    }
                }
            }
            picker.put(normal, List.copyOf(swatches));
            pool.put(normal, List.copyOf(materials));
        }

        private boolean suggested(BlockState state) {
            Block block = state.getBlock();
            if (block instanceof GameMasterBlock || survivalExclusions.contains(block)) return false;
            if (block instanceof StairBlock || block instanceof SlabBlock || block instanceof TrapDoorBlock
                    || fullCubeModels.contains(block)) return true;
            // Renderer-backed cubes can lack model elements. Plants can have a cube-sized picking outline alone.
            return state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                    && Block.isShapeFullBlock(state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
        }

        private Face lookup(BlockState state, Direction normal) {
            var entries = byBlock.get(state.getBlock());
            if (entries == null) return null;
            for (Face entry : entries) {
                if (entry.face == normal && matches(state, entry)) return entry;
            }
            return null;
        }

        private void loadPalettes(String resource) {
            for (JsonElement row : json(resource).getAsJsonArray()) {
                JsonObject palette = row.getAsJsonObject();
                for (Direction normal : Direction.values()) {
                    List<Face> faces = new ArrayList<>();
                    for (JsonElement swatch : palette.getAsJsonArray("entries")) {
                        String id = swatch.isJsonObject() ? swatch.getAsJsonObject().get("id").getAsString() : swatch.getAsString();
                        String texture = swatch.isJsonObject() && swatch.getAsJsonObject().has("texture")
                                ? swatch.getAsJsonObject().get("texture").getAsString() : null;
                        var variants = byBlock.get(Compat.getBlockById(id));
                        if (variants == null) continue;
                        BlockState def = Compat.getBlockById(id).defaultBlockState();
                        if (texture == null) {
                            Face visible = lookup(def, normal);
                            if (visible != null && suggested(state(visible))) faces.add(visible);
                        } else {
                            pool.get(normal).stream().filter(f -> f.id.equals(variants.get(0).id) && f.texture.equals(texture))
                                    .findFirst().ifPresent(faces::add);
                        }
                    }
                    if (faces.size() >= 4) {
                        faces.sort(TONES);
                        Ramp ramp = new Ramp(palette.get("name").getAsString(), List.copyOf(faces));
                        library.get(normal).add(ramp);
                        if (palette.has("styles")) {
                            brushPaletteNames.add(ramp.name);
                            Face reference = lookup(Compat.getBlockById(palette.get("reference_block").getAsString())
                                    .defaultBlockState(), normal);
                            if (reference != null) for (JsonElement style : palette.getAsJsonArray("styles")) {
                                accents.add(new Accent(PaintStyle.valueOf(style.getAsString()), reference, ramp));
                            }
                        }
                    }
                }
            }
        }

        private void add(Face[] directions, JsonObject row, Map<String, String> props, String normal) {
            Face face = new Face(row.get("id").getAsString(), row.get("texture").getAsString(),
                    Direction.valueOf(normal.toUpperCase(java.util.Locale.ROOT)), props,
                    row.get("l").getAsDouble(), row.get("a").getAsDouble(), row.get("b").getAsDouble());
            BlockState candidate = state(face);
            if (candidate.isAir()) return;
            byBlock.computeIfAbsent(candidate.getBlock(), ignored -> new ArrayList<>()).add(face);
            directions[face.face.ordinal()] = face;
        }

        private Ramp resolve(Face anchor) {
            Ramp best = null;
            double bestScore = Double.POSITIVE_INFINITY;
            for (Ramp candidate : library.get(anchor.face)) {
                if (brushPaletteNames.contains(candidate.name)) continue;
                var entries = candidate.entries;
                double score = 0;
                double nearest = Double.POSITIVE_INFINITY;
                for (Face f : entries) {
                    nearest = Math.min(nearest, f.distance(anchor.l, anchor.a, anchor.b));
                    score += f.distance(f.l, anchor.a, anchor.b);
                }
                double darkest = entries.get(0).l;
                double lightest = entries.get(entries.size() - 1).l;
                double span = Math.max(lightest, anchor.l) - Math.min(darkest, anchor.l);
                if (nearest > MAX_COLOR_DISTANCE_SQUARED || span > MAX_AUTOMATIC_TONE_SPAN
                        || anchor.l < darkest - .025 || anchor.l > lightest + .025) continue;
                score = 2 * nearest + score / entries.size();
                if (score < bestScore) { bestScore = score; best = candidate; }
            }
            List<Face> result = new ArrayList<>();
            if (suggested(state(anchor))) result.add(anchor);
            if (best != null) {
                best.entries.stream().filter(f -> !(f.id.equals(anchor.id) && f.texture.equals(anchor.texture)))
                        .forEach(result::add);
            } else {
                Set<Face> used = new HashSet<>();
                for (int step : new int[]{-1, 1, -2, 2, -3, 3}) {
                    double target = Math.max(0, Math.min(1, anchor.l + step * GENERATED_TONE_STEP));
                    if (Math.abs(target - anchor.l) < .015) continue;
                    Face closest = null;
                    double error = Double.POSITIVE_INFINITY;
                    for (Face f : pool.get(anchor.face)) {
                        if ((f.l - anchor.l) * step <= 0 || Math.abs(f.l - anchor.l) > 4 * GENERATED_TONE_STEP
                                || used.contains(f)
                                || f.id.equals(anchor.id) && f.texture.equals(anchor.texture)) continue;
                        double distance = toneDistance(f, anchor, target);
                        if (distance < error) { error = distance; closest = f; }
                    }
                    if (closest != null) { result.add(closest); used.add(closest); }
                }
            }
            // A sampled technical block can fall outside the tonal range of all obtainable materials.
            if (result.isEmpty()) picker.get(anchor.face).stream()
                    .min(Comparator.comparingDouble(f -> f.distance(anchor.l, anchor.a, anchor.b)))
                    .ifPresent(result::add);
            result.sort(TONES);
            // Keep both extremes and the targeted face. Remove the least distinct interior neighbors first.
            while (result.size() > 7) {
                int redundant = -1;
                double separation = Double.POSITIVE_INFINITY;
                for (int i = 1; i < result.size() - 1; i++) {
                    Face f = result.get(i);
                    if (f.equals(anchor)) continue;
                    Face left = result.get(i - 1), right = result.get(i + 1);
                    double gap = Math.min(f.distance(left.l, left.a, left.b), f.distance(right.l, right.a, right.b));
                    if (gap < separation) { separation = gap; redundant = i; }
                }
                result.remove(redundant);
            }
            return new Ramp(best == null ? "Automatic" : best.name, List.copyOf(result));
        }

        private Ramp forBrush(Face anchor, PaintStyle style) {
            // Only suggest these studies close to the demonstrated surface color.
            double bestDistance = .055 * .055;
            Ramp chosen = null;
            for (Accent accent : accents) {
                if (accent.style != style || accent.reference.face != anchor.face) continue;
                double distance = anchor.distance(accent.reference.l, accent.reference.a, accent.reference.b);
                if (distance < bestDistance) {
                    chosen = accent.ramp;
                    bestDistance = distance;
                }
            }
            if (chosen == null) chosen = cache.computeIfAbsent(anchor, this::resolve);
            List<Face> tones = new ArrayList<>();
            if (suggested(state(anchor))) tones.add(anchor);
            for (Face swatch : chosen.entries) {
                if (swatch.id.equals(anchor.id) && swatch.texture.equals(anchor.texture)) continue;
                Face oriented = uprightBasalt(swatch);
                if (oriented != null && !tones.contains(oriented)) tones.add(oriented);
            }
            tones.sort(TONES);
            return new Ramp(chosen.name, List.copyOf(tones));
        }
    }

    private static Set<Block> blocksFrom(String name) {
        Set<Block> blocks = new HashSet<>();
        for (JsonElement id : json(name).getAsJsonArray()) {
            Block block = Compat.getBlockById(id.getAsString());
            if (block != Blocks.AIR) blocks.add(block);
        }
        return blocks;
    }

    private static JsonElement json(String name) {
        String path = "/assets/wands/pigments/" + name + ".json";
        try (var reader = new InputStreamReader(Objects.requireNonNull(Pigments.class.getResourceAsStream(path), path),
                StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("Cannot load " + path, ex);
        }
    }
}
