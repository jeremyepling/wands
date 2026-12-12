package net.nicguzzo.wands.paint;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.paint.Pigments.Face;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.StreamSupport;

/** A searchable set of paint targets for a single surface and inventory snapshot. */
public final class BrushSuggestions {
    private static final class Catalog {
        static final List<Block> BLOCKS = StreamSupport.stream(BuiltInRegistries.ITEM.spliterator(), false)
                .filter(BlockItem.class::isInstance).map(Block::byItem).distinct()
                .sorted(Comparator.comparing(Compat::getBlockId)).toList();
    }

    private final Direction normal;
    private final BlockState sample;
    private final Block main;
    private final Map<Item, Integer> stock;
    private final List<Block> catalog;
    private final Map<Block, Face> faces = new HashMap<>();
    private final Map<Face, List<Block>> textureVariants = new HashMap<>();
    private final Map<Face, List<Block>> matches = new HashMap<>();

    public BrushSuggestions(Level level, PaintSelection selection, BlockState sample, Map<Item, Integer> stock) {
        this(level, selection, sample, stock, Catalog.BLOCKS);
    }

    private BrushSuggestions(Level level, PaintSelection selection, BlockState sample, Map<Item, Integer> stock,
                             Collection<Block> blocks) {
        this.normal = selection.face();
        this.sample = sample;
        this.main = sample.getBlock();
        this.stock = Map.copyOf(stock);
        var eligible = new ArrayList<Block>();
        for (Block block : blocks) {
            BlockState state = block.withPropertiesOf(selection.anchorState());
            if (!eligible(level, selection, state)) continue;
            eligible.add(block);
            Face face = Pigments.appearance(state, normal);
            if (face == null) continue;
            faces.put(block, face);
            Face representative = Pigments.pickerFace(face);
            if (representative != null)
                textureVariants.computeIfAbsent(representative, unused -> new ArrayList<>()).add(block);
        }
        this.catalog = List.copyOf(eligible);
    }

    private static boolean eligible(Level level, PaintSelection selection, BlockState state) {
        // Texture aliases include buttons, slabs and furnace sides. Never propose those as wall filler.
        if (selection.creative()) return PaintSelection.creativeBlock(state) && !state.hasBlockEntity()
                && state.canOcclude() && state.getFluidState().isEmpty()
                && state.isCollisionShapeFullBlock(level, selection.anchor())
                && !(state.getBlock() instanceof net.minecraft.world.level.block.FallingBlock);
        return state.getLightEmission() == selection.anchorState().getLightEmission()
                && PaintSelection.buildingBlock(level, selection.anchor(), state);
    }

    /** A fresh stroke only needs the automatic ramp unless it has no usable tones. */
    static BrushMix clean(Level level, PaintSelection selection) {
        BlockState sample = selection.anchorState();
        var suggestions = new BrushSuggestions(level, selection, sample, Map.of(), rampBlocks(sample, selection.face()));
        var clean = suggestions.clean(false);
        if (clean.variation() != clean.main()) return clean;
        return new BrushSuggestions(level, selection, sample, Map.of()).clean(false);
    }

    private static Set<Block> rampBlocks(BlockState sample, Direction normal) {
        var candidates = new LinkedHashSet<Block>();
        for (Face tone : Pigments.ramp(sample, normal, PaintStyle.TEXTURE)) {
            Face oriented = Pigments.orient(tone, normal);
            if (oriented != null) candidates.add(Pigments.state(oriented).getBlock());
        }
        return candidates;
    }

    public BrushMix clean(boolean inventoryOnly) {
        Face reference = Pigments.appearance(sample, normal);
        var tones = new ArrayList<Block>();
        if (reference != null) {
            var textures = new HashSet<String>();
            textures.add(reference.texture());
            addTones(tones, textures, rampBlocks(sample, normal), reference, inventoryOnly);
            if (tones.isEmpty()) addTones(tones, textures, ranked(reference), reference, inventoryOnly);
        }
        Block variation = tones.isEmpty() ? main : tones.get(0);
        Block accent = tones.size() < 2 ? variation : tones.get(1);
        return new BrushMix(main, variation, accent, 0, 0, 0);
    }

    /** Both variations keep Clean's base and first match, widening only the accent. */
    public BrushMix[] looks(BrushMix clean, boolean inventoryOnly) {
        Block worn = clean.accent(), rustic = clean.accent();
        Face reference = Pigments.appearance(sample, normal);
        Face variation = faces.get(clean.variation()), accent = faces.get(clean.accent());
        if (reference != null && variation != null && accent != null) {
            var tones = new ArrayList<Block>();
            var textures = new HashSet<String>();
            textures.add(reference.texture());
            textures.add(variation.texture());
            textures.add(accent.texture());
            addTones(tones, textures, rampBlocks(sample, normal), reference, inventoryOnly);
            if (tones.size() < 2) addTones(tones, textures, ranked(reference), reference, inventoryOnly);
            double span = Math.abs(accent.l() - variation.l());
            var wider = tones.stream()
                    .filter(block -> Math.abs(faces.get(block).l() - variation.l()) > span)
                    .sorted(Comparator.comparingDouble(block -> Math.abs(faces.get(block).l() - variation.l())))
                    .toList();
            if (!wider.isEmpty()) {
                worn = wider.get((wider.size() - 1) / 2);
                rustic = wider.get(wider.size() - 1);
            }
        }
        return new BrushMix[]{clean,
                new BrushMix(clean.main(), clean.variation(), worn, 1, 1, clean.seed(), clean.pattern()),
                new BrushMix(clean.main(), clean.variation(), rustic, 2, 2, clean.seed(), clean.pattern())};
    }

    private void addTones(List<Block> tones, Set<String> textures, Collection<Block> candidates,
                          Face reference, boolean inventoryOnly) {
        candidates.stream()
                .filter(block -> block != main && faces.containsKey(block) && (!inventoryOnly || count(block) > 0))
                .filter(block -> faces.get(block).closeTextureTone(reference))
                .sorted(Comparator.comparingDouble(block -> faces.get(block).distanceTo(reference)))
                .forEachOrdered(block -> {
                    if (textures.add(faces.get(block).texture())) tones.add(block);
                });
    }

    private int count(Block block) {
        return stock.getOrDefault(block.asItem(), 0);
    }

    /** Keep the color matcher's ranking, including eligible inventory variants of the same texture. */
    private List<Block> ranked(Face reference) {
        if (reference == null) return List.of();
        return matches.computeIfAbsent(reference, face -> {
            var blocks = new LinkedHashSet<Block>();
            for (Face similar : Pigments.similar(face, normal))
                blocks.addAll(textureVariants.getOrDefault(similar, List.of()));
            return List.copyOf(blocks);
        });
    }

    private List<Block> similarSwaps(BrushMix mix, int role, boolean inventoryOnly) {
        Block selected = switch (role) {
            case 1 -> mix.variation();
            case 2 -> mix.accent();
            default -> mix.main();
        };
        Face reference = faces.get(selected);
        if (reference == null && selected == main) reference = Pigments.appearance(sample, normal);
        return availableSwaps(ranked(reference), mix, inventoryOnly);
    }

    private List<Block> availableSwaps(List<Block> candidates, BrushMix mix, boolean inventoryOnly) {
        Set<Block> used = new HashSet<>(List.of(mix.main(), mix.variation(), mix.accent()));
        return candidates.stream().filter(block -> !used.contains(block) && (!inventoryOnly || count(block) > 0)).toList();
    }

    public boolean hasSimilarSwaps(BrushMix mix, int role, boolean inventoryOnly) {
        return !similarSwaps(mix, role, inventoryOnly).isEmpty();
    }

    public List<Block> swaps(BrushMix mix, int role, boolean inventoryOnly, String query) {
        List<Block> candidates = similarSwaps(mix, role, inventoryOnly);
        if (candidates.isEmpty()) candidates = availableSwaps(catalog, mix, inventoryOnly);
        String needle = query.strip().toLowerCase(Locale.ROOT);
        return candidates.stream()
                .filter(block -> needle.isEmpty()
                        || block.getName().getString().toLowerCase(Locale.ROOT).contains(needle)
                        || Compat.getBlockId(block).contains(needle))
                .toList();
    }
}
