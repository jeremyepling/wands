package net.nicguzzo.wands.wand;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.menues.PaletteMenu;
import net.nicguzzo.wands.menues.PaletteMenuData;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PaintStyle;
import net.nicguzzo.wands.paint.PigmentAtlas;
import net.nicguzzo.wands.paint.PigmentAtlas.Hue;
import net.nicguzzo.wands.paint.PigmentPalette;
import net.nicguzzo.wands.paint.Pigments;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PigmentsGameTests implements FabricGameTest {
    private static final Set<String> SMALL_DECOR = Set.of("minecraft:flower_pot", "minecraft:potted_dandelion",
            "minecraft:decorated_pot", "minecraft:lightning_rod", "minecraft:torch", "minecraft:rose_bush",
            "minecraft:oak_sapling", "minecraft:large_fern");
    private static final Set<String> BUILDING_PIGMENTS = Set.of("minecraft:glass", "minecraft:crafting_table",
            "minecraft:oak_stairs", "minecraft:oak_slab", "minecraft:oak_trapdoor", "minecraft:furnace",
            "minecraft:blast_furnace", "minecraft:smoker", "minecraft:lodestone", "minecraft:fletching_table",
            "minecraft:powder_snow", "minecraft:soul_sand");

    @GameTest(template = EMPTY_STRUCTURE)
    public void barrelTopStaysExposedAfterTurningAWall(GameTestHelper test) {
        var west = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST);
        var side = Pigments.appearance(west, Direction.NORTH);
        var top = Pigments.appearance(west, Direction.WEST);
        test.assertTrue(side != null && top != null && !side.texture().equals(top.texture()),
                "Barrel sides and tops need independent colors");
        var turned = Pigments.orient(top, Direction.NORTH);
        test.assertTrue(turned != null && Pigments.state(turned).getValue(BarrelBlock.FACING) == Direction.NORTH,
                "A barrel top swatch should turn the lid toward the facade");
        test.assertTrue(Pigments.appearance(Pigments.state(turned), Direction.NORTH).texture().equals(top.texture()),
                "The resulting state must present the exact barrel-top sprite");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void everyPickerFaceResolvesToItsDisplayedTexture(GameTestHelper test) {
        for (Direction normal : Direction.values()) {
            for (var face : Pigments.candidates(normal)) {
                var visible = Pigments.appearance(Pigments.state(face), normal);
                test.assertTrue(visible != null && visible.texture().equals(face.texture()),
                        "Mismatched outward face for " + face.id() + " " + face.properties() + " " + normal);
            }
        }
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void nearestOnlyUsesColorAndCatalogIncludesUnusualBlocks(GameTestHelper test) {
        var catalog = Pigments.candidates(Direction.NORTH);
        Set<String> ids = new HashSet<>();
        catalog.forEach(f -> ids.add(f.id()));
        test.assertTrue(ids.containsAll(Set.of("minecraft:barrel", "minecraft:loom", "minecraft:white_wool",
                "minecraft:terracotta", "minecraft:mushroom_stem", "minecraft:dead_brain_coral_block")),
                "The color index must include functional and decorative pigments");
        var anchor = Pigments.appearance(Blocks.CLAY.defaultBlockState(), Direction.NORTH);
        var alternatives = Pigments.nearest(anchor, Direction.NORTH, 10);
        test.assertTrue(alternatives.size() == 10, "Picker should offer ten alternatives");
        var orderedDistances = catalog.stream()
                .filter(f -> !(f.id().equals(anchor.id()) && f.texture().equals(anchor.texture())))
                .mapToDouble(f -> distance(anchor, f)).sorted().limit(10).toArray();
        for (int i = 0; i < 10; i++) {
            test.assertTrue(Math.abs(orderedDistances[i] - distance(anchor, alternatives.get(i))) < 1e-10,
                    "An alternative was promoted over a closer color");
        }
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pigmentAtlasGroupsPagesAndSavesExactFaces(GameTestHelper test) {
        for (Direction normal : Direction.values()) {
            var draft = PigmentPalette.open(PigmentPalette.automatic(Blocks.STONE.defaultBlockState(), normal));
            test.assertTrue(draft.edit(PigmentPalette.ATLAS_OPEN) && draft.atlasOpen(), "Atlas should open from the editor");
            Set<Pigments.Face> seen = new HashSet<>();
            for (Hue hue : Hue.values()) {
                draft.edit(PigmentPalette.ATLAS_HUE + hue.ordinal());
                var faces = PigmentAtlas.faces(normal, hue);
                int pages = Math.max(1, (faces.size() + 39) / 40);
                test.assertTrue(draft.atlasHue() == hue && draft.atlasPages() == pages && draft.atlasPage() == 0,
                        "Selecting " + hue + " should reset the atlas to its first page for " + normal);
                test.assertFalse(draft.edit(PigmentPalette.ATLAS_PREV), "The first page must have no previous page");

                double lightness = Double.NEGATIVE_INFINITY;
                for (int page = 0; page < pages; page++) {
                    int start = page * 40;
                    var visible = draft.atlasFaces();
                    test.assertTrue(draft.atlasPage() == page && visible.equals(faces.subList(start, Math.min(start + 40, faces.size()))),
                            "Unexpected atlas page " + page + " for " + normal + " / " + hue);
                    for (var face : visible) {
                        test.assertTrue(seen.add(face) && face.face() == normal && PigmentAtlas.hue(face) == hue,
                                "Duplicate or misplaced face in " + normal + " / " + hue + ": " + face);
                        test.assertTrue(face.l() >= lightness, "Lightness must increase across atlas pages in " + hue);
                        lightness = face.l();
                    }
                    test.assertTrue(draft.edit(PigmentPalette.ATLAS_NEXT) == (page + 1 < pages),
                            "Next must stop at the last page of " + hue);
                }
            }
            test.assertTrue(seen.equals(new HashSet<>(Pigments.candidates(normal))),
                    "Every suggested catalog face must appear in the " + normal + " atlas");
        }
        assertExactAtlasSave(test);
        test.succeed();
    }

    private static void assertExactAtlasSave(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.getAbilities().instabuild = true;
        var brush = new ItemStack(Compat.getItemById("wands:paintbrush"));
        player.setItemInHand(InteractionHand.MAIN_HAND, brush);
        var seed = PigmentPalette.automatic(Blocks.STONE.defaultBlockState(), Direction.WEST);
        var menu = new PaletteMenu(8, player.getInventory(), new PaletteMenuData(seed));
        var draft = menu.pigments;
        int selected = draft.selected() == 0 ? 1 : 0;
        menu.clickMenuButton(player, PigmentPalette.SELECT + selected);
        var barrel = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST);
        var chosen = Pigments.appearance(barrel, Direction.WEST);
        test.assertTrue(chosen != null && !chosen.properties().isEmpty(), "The barrel lid must have a measured directed face");
        List<Pigments.Face> expected = new ArrayList<>(draft.swatches());
        test.assertFalse(expected.get(selected).equals(chosen), "Test requires a distinct replacement");

        var hue = PigmentAtlas.hue(chosen);
        int index = PigmentAtlas.faces(Direction.WEST, hue).indexOf(chosen);
        test.assertTrue(index >= 0, "The barrel lid is missing from the atlas");
        menu.clickMenuButton(player, PigmentPalette.ATLAS_OPEN);
        menu.clickMenuButton(player, PigmentPalette.ATLAS_HUE + hue.ordinal());
        for (int page = 0; page < index / 40; page++) menu.clickMenuButton(player, PigmentPalette.ATLAS_NEXT);
        test.assertTrue(draft.swatches().equals(expected), "Browsing must keep the current palette intact");
        expected.set(selected, chosen);
        test.assertTrue(menu.clickMenuButton(player, PigmentPalette.ATLAS_PICK + index % 40)
                        && !draft.atlasOpen() && draft.swatches().equals(expected),
                "Picking a face must return to the editor with only the selected swatch replaced");
        test.assertTrue(PaintMaterials.savePigments(player, seed, draft), "Expected the personal palette to save");
        var saved = PaintMaterials.palette(player, brush);
        var reopened = PigmentPalette.open(saved.copy());
        test.assertTrue(reopened != null && reopened.source().equals(draft.source())
                        && reopened.swatches().equals(expected) && Pigments.state(reopened.swatches().get(selected)) == barrel,
                "Saved palette must preserve the exact barrel lid block state and exposed face");
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void automaticPigmentSuggestionsFavorBuildingShapes(GameTestHelper test) {
        var sample = Blocks.DECORATED_POT.defaultBlockState();
        for (Direction normal : Direction.values()) {
            var ids = new HashSet<String>();
            Pigments.candidates(normal).forEach(face -> ids.add(face.id()));
            test.assertTrue(Collections.disjoint(ids, SMALL_DECOR),
                    "Small decor offered by the picker for " + normal);
            test.assertTrue(ids.containsAll(BUILDING_PIGMENTS),
                    "Building pigments missing from the picker for " + normal + ": "
                            + BUILDING_PIGMENTS.stream().filter(id -> !ids.contains(id)).toList());
            var library = Pigments.library(normal);
            test.assertFalse(library.isEmpty(), "Ordinary pigment libraries should remain available for " + normal);
            test.assertTrue(library.values().stream().flatMap(List::stream).noneMatch(face -> SMALL_DECOR.contains(face.id())),
                    "Small decor offered by the library for " + normal);
            var draft = PigmentPalette.open(PigmentPalette.automatic(sample, normal));
            test.assertTrue(draft != null && draft.source().id().equals("minecraft:decorated_pot"),
                    "A decorated pot should remain sampleable for " + normal);
            test.assertTrue(!draft.swatches().isEmpty() && draft.swatches().stream().noneMatch(face -> SMALL_DECOR.contains(face.id())),
                    "Sampling a decorated pot should start a ramp without small decor for " + normal);
            var alternatives = Pigments.nearest(draft.source(), normal, 10);
            test.assertTrue(alternatives.size() == 10 && alternatives.stream().noneMatch(face -> SMALL_DECOR.contains(face.id())),
                    "Small decor offered among nearest colors for " + normal);
        }
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void automaticRampContainsTargetAndIsOrdered(GameTestHelper test) {
        for (var base : java.util.List.of(Blocks.CYAN_WOOL, Blocks.ANDESITE, Blocks.PINK_TERRACOTTA, Blocks.LOOM)) {
            for (Direction normal : new Direction[]{Direction.UP, Direction.NORTH, Direction.DOWN}) {
                var anchor = Pigments.appearance(base.defaultBlockState(), normal);
                var ramp = Pigments.ramp(base.defaultBlockState(), normal);
                test.assertTrue(anchor != null && ramp.contains(anchor) && ramp.size() >= 4 && ramp.size() <= 7,
                        "Missing exposed anchor or unusable ramp for " + base + " / " + normal);
                double lightness = -1;
                for (var face : ramp) {
                    test.assertTrue(face.l() >= lightness && face.face() == normal, "Ramp orientation or ordering changed");
                    lightness = face.l();
                }
                test.assertTrue(ramp.get(ramp.size() - 1).l() - ramp.get(0).l() <= .21,
                        "Automatic paint should stay close to the source value");
            }
        }
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void automaticSpecialEffectsUseMaterialSpecificPalettesAndUprightBasalt(GameTestHelper test) {
        var brick = Blocks.STONE_BRICKS.defaultBlockState();
        var boneBlock = Blocks.BONE_BLOCK.defaultBlockState();
        var basalt = Blocks.POLISHED_BASALT.defaultBlockState();
        var quietMasonry = Pigments.ramp(brick, Direction.NORTH, PaintStyle.TEXTURE).stream()
                .map(Pigments::state).map(state -> state.getBlock()).toList();
        var quietIvory = Pigments.ramp(boneBlock, Direction.NORTH, PaintStyle.TEXTURE).stream()
                .map(Pigments::state).map(state -> state.getBlock()).toList();
        test.assertTrue(quietMasonry.containsAll(List.of(Blocks.STONE_BRICKS, Blocks.STONE, Blocks.ANDESITE))
                        && quietMasonry.stream().noneMatch(block -> block == Blocks.ACACIA_WOOD || block == Blocks.COBBLED_DEEPSLATE)
                        && quietIvory.containsAll(List.of(Blocks.BONE_BLOCK, Blocks.SMOOTH_QUARTZ, Blocks.CALCITE))
                        && !quietIvory.contains(Blocks.COBBLED_DEEPSLATE),
                "Normal Texture should use close stone and ivory palettes without introducing deep shade accents");
        for (var effect : List.of(PaintStyle.SHADOW, PaintStyle.RUNOFF)) {
            var masonry = Pigments.ramp(brick, Direction.NORTH, effect).stream().map(Pigments::state).toList();
            test.assertTrue(masonry.stream().map(state -> state.getBlock()).toList().containsAll(List.of(
                            Blocks.TUFF, Blocks.COBBLED_DEEPSLATE, Blocks.POLISHED_BASALT, Blocks.ACACIA_WOOD,
                            Blocks.STONE, Blocks.ANDESITE))
                            && masonry.stream().filter(state -> state.is(Blocks.POLISHED_BASALT)).allMatch(state ->
                            state == basalt && state.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y)
                            && masonry.stream().filter(state -> state.is(Blocks.ACACIA_WOOD))
                            .allMatch(state -> state == Blocks.ACACIA_WOOD.defaultBlockState()),
                    effect + " should use quiet masonry pigments with upright polished basalt and acacia bark");
            var bone = Pigments.ramp(boneBlock, Direction.NORTH, effect)
                    .stream().map(Pigments::state).map(state -> state.getBlock()).toList();
            test.assertTrue(bone.containsAll(List.of(Blocks.SANDSTONE, Blocks.STRIPPED_BIRCH_LOG)),
                    effect + " should keep bone in a pale sandstone and birch range");
        }
        var masonryGround = Pigments.ramp(brick, Direction.NORTH, PaintStyle.GROUND).stream()
                .map(Pigments::state).map(state -> state.getBlock()).toList();
        var boneGround = Pigments.ramp(boneBlock, Direction.NORTH, PaintStyle.GROUND)
                .stream().map(Pigments::state).map(state -> state.getBlock()).toList();
        var moss = Set.of(Blocks.MOSSY_STONE_BRICKS, Blocks.MOSSY_COBBLESTONE);
        test.assertTrue(masonryGround.stream().anyMatch(moss::contains) && boneGround.stream().noneMatch(moss::contains),
                "Ground should offer moss on compatible stone and retain neutral bone pigments");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void grayVariantsKeepTheirSeparateValueBands(GameTestHelper test) {
        var library = Pigments.library(Direction.NORTH);
        var dark = library.get("Dark gray");
        var light = library.get("Light gray");
        test.assertTrue(dark != null && light != null && dark.size() == 5 && light.size() == 5,
                "Both gray palettes should be available to the brush");
        test.assertTrue(dark.get(4).l() < light.get(0).l() && dark.get(4).l() - dark.get(0).l() < .15
                        && light.get(4).l() - light.get(0).l() < .10,
                "The dark and light palettes should each have a compact value range");
        test.succeed();
    }

    private static double distance(Pigments.Face anchor, Pigments.Face other) {
        double l = anchor.l() - other.l(), a = anchor.a() - other.a(), b = anchor.b() - other.b();
        return l * l + a * a + b * b;
    }
}
