package net.nicguzzo.wands.wand;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FurnaceBlock;
import net.nicguzzo.wands.paint.Pigments;

import java.util.HashSet;
import java.util.Set;

public class PigmentsGameTests implements FabricGameTest {
    private static final Set<String> RESTRICTED = Set.of("minecraft:furnace", "minecraft:blast_furnace",
            "minecraft:smoker", "minecraft:lodestone", "minecraft:fletching_table");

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
    public void restrictedOutputsAreAbsentFromEveryPickerFaceAndLibrary(GameTestHelper test) {
        for (Direction normal : Direction.values()) {
            test.assertTrue(Pigments.candidates(normal).stream().noneMatch(face -> RESTRICTED.contains(face.id())),
                    "Blocked pigment offered by the picker for " + normal);
            var library = Pigments.library(normal);
            test.assertFalse(library.isEmpty(), "Ordinary pigment libraries should remain available for " + normal);
            test.assertTrue(library.values().stream().flatMap(java.util.List::stream)
                            .noneMatch(face -> RESTRICTED.contains(face.id())),
                    "Blocked pigment offered by the library for " + normal);
            var stone = Blocks.STONE.defaultBlockState();
            test.assertTrue(Pigments.ramp(stone, normal).stream().noneMatch(face -> RESTRICTED.contains(face.id())),
                    "Blocked pigment offered in an automatic stone ramp for " + normal);
        }
        var existing = Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, Direction.EAST);
        var input = Pigments.appearance(existing, Direction.NORTH);
        var replacements = Pigments.ramp(existing, Direction.NORTH);
        test.assertTrue(input != null && input.texture().equals("minecraft:block/furnace_side")
                        && !replacements.isEmpty() && replacements.stream().noneMatch(face -> RESTRICTED.contains(face.id())),
                "A restricted output should still be sampled as a source face and offer allowed replacements");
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
