package net.nicguzzo.wands.wand;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FurnaceBlock;
import net.nicguzzo.wands.paint.Pigments;

import java.util.HashSet;
import java.util.Set;

public class PigmentsGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void furnaceSideIsStillASideAfterTurningAWall(GameTestHelper test) {
        var north = Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, Direction.NORTH);
        var side = Pigments.appearance(north, Direction.WEST);
        var front = Pigments.appearance(north, Direction.NORTH);
        test.assertTrue(side != null && front != null && !side.texture().equals(front.texture()),
                "Furnace sides and fronts need independent colors");
        var east = Pigments.orient(side, Direction.EAST);
        test.assertTrue(east != null && Pigments.state(east).getValue(FurnaceBlock.FACING) != Direction.EAST,
                "A side swatch must keep the front off the facade");
        test.assertTrue(Pigments.appearance(Pigments.state(east), Direction.EAST).texture().equals(side.texture()),
                "The resulting state must present the exact chosen sprite");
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
        test.assertTrue(ids.containsAll(Set.of("minecraft:furnace", "minecraft:loom", "minecraft:white_wool",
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
            }
        }
        test.succeed();
    }

    private static double distance(Pigments.Face anchor, Pigments.Face other) {
        double l = anchor.l() - other.l(), a = anchor.a() - other.a(), b = anchor.b() - other.b();
        return l * l + a * a + b * b;
    }
}
