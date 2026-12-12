package net.nicguzzo.wands.wand;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.phys.AABB;
import net.nicguzzo.wands.paint.PigmentPalette;
import net.nicguzzo.wands.paint.Pigments;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.paint.ArchitecturalEffects;
import net.nicguzzo.wands.paint.BrushMix;
import net.nicguzzo.wands.paint.OrganicBlendGameTests;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PaintMemory;
import net.nicguzzo.wands.paint.PaintSelection;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.paint.PaintStyle;
import net.nicguzzo.wands.paint.PigmentAtlas;
import net.nicguzzo.wands.paint.TonalPalette;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class PaintbrushSelectionGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void lockedHorizontalGradientKeepsItsFloorDirectionWhenPlayerTurns(GameTestHelper test) {
        var player = painter(test);
        var level = test.getLevel();
        var first = test.absolutePos(new BlockPos(1, 173, 1));
        try {
            var gradient = new BrushMix(Blocks.BRICKS, Blocks.ANDESITE, Blocks.CALCITE, 1, 1, 0, BrushMix.Pattern.HORIZONTAL);
            var reverse = new BrushMix(Blocks.CALCITE, Blocks.ANDESITE, Blocks.BRICKS, 1, 1, 0, BrushMix.Pattern.HORIZONTAL);
            PaintService.saveMix(player, gradient);
            var brush = player.getMainHandItem();
            for (int x = 0; x < 15; x++) for (int z = 0; z < 5; z++)
                level.setBlockAndUpdate(first.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            var center = first.offset(7, 0, 2);
            player.setPos(center.getX() + .5, center.getY() + 2, center.getZ() + .5);
            player.setYRot(0);
            player.setXRot(90);
            var preview = PaintService.target(player, null);
            test.assertTrue(preview != null && preview.face() == Direction.UP && preview.cells().size() == 75,
                    "Expected the full exposed 15 by 5 floor with the crosshair on its center");
            var freshForward = PaintService.plan(player, preview);
            PaintService.saveMix(player, reverse);
            var freshReverse = PaintService.plan(player, preview);
            test.assertTrue(!freshForward.isEmpty() && freshForward.keySet().equals(freshReverse.keySet())
                            && !freshForward.equals(freshReverse),
                    "A fresh brush must preview both gradient directions on the same affected cells");
            PaintService.saveMix(player, gradient);
            // An old Paintbrush can still carry a pattern from its former editor.
            PaintMaterials.setDistribution(brush, PaintMaterials.Distribution.RANDOM);
            for (int i = 0; i < 20; i++) press(player, WandsMod.WandKeys.PAINT_INTENSITY_UP);
            test.assertTrue(PaintStyle.TEXTURE.amount(brush, preview) == 100, "Expected full Gradient intensity");
            var forward = PaintService.plan(player, preview);
            PaintService.saveMix(player, reverse);
            var before = PaintService.plan(player, preview);
            test.assertTrue(forward.size() == 75 && before.size() == 75,
                    "The brush's horizontal Gradient must cover the full floor in either direction");
            test.assertTrue(freshForward.entrySet().stream().allMatch(e -> forward.get(e.getKey()) == e.getValue())
                            && freshReverse.entrySet().stream().allMatch(e -> before.get(e.getKey()) == e.getValue()),
                    "Increasing coverage on an old brush must retain both directions from the fresh brush preview");
            for (int z = 0; z < 5; z++) {
                var left = first.south(z);
                var right = first.offset(14, 0, z);
                test.assertTrue(forward.get(left) != null && forward.get(right) != null
                                && forward.get(left) != forward.get(right)
                                && before.get(left) == forward.get(right) && before.get(right) == forward.get(left),
                        "Reversing the brush mix should swap the two tones at the far ends of each floor row");
            }
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var lock = PlayerWand.get(player).paintLock;
            test.assertTrue(lock != null, "Expected to lock the Gradient preview");
            player.setYRot(90);
            player.setXRot(0);
            test.assertTrue(PaintService.plan(player, lock).equals(before), "Turning rotated the locked Gradient");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            for (var cell : before.entrySet())
                test.assertTrue(level.getBlockState(cell.getKey()) == cell.getValue(),
                        "Painted floor differs from its locked preview at " + cell.getKey());
            test.succeed();
        } finally {
            for (int x = 0; x < 15; x++) for (int z = 0; z < 5; z++)
                level.setBlockAndUpdate(first.offset(x, 0, z), Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintbrushUsesConfiguredChalkReach(GameTestHelper test) {
        var level = test.getLevel();
        var player = painter(test);
        var wand = PlayerWand.get(player);
        BlockPos origin = test.absolutePos(new BlockPos(1, 150, 1));
        BlockPos wall = origin.east(40).above();
        BlockPos blocker = origin.east(20).above();
        int previousRange = WandsMod.config.chalk_reach;
        try {
            for (int x = 0; x <= 48; x += 8) level.getChunkAt(origin.east(x));
            player.setGameMode(GameType.SURVIVAL);
            player.setYRot(-90);
            player.setXRot(0);
            WandsMod.config.chalk_reach = 40;
            level.setBlockAndUpdate(wall, Blocks.STONE_BRICKS.defaultBlockState());

            player.setPos(origin.getX() + 4, origin.getY(), origin.getZ() + 0.5);
            assertBrushAim(test, player, wand, wall, "a wall 36 blocks away");
            player.setPos(origin.getX(), origin.getY(), origin.getZ() + 0.5);
            assertBrushAim(test, player, wand, wall, "a wall exactly 40 blocks away");
            player.setPos(origin.getX() - 0.01, origin.getY(), origin.getZ() + 0.5);
            assertBrushAim(test, player, wand, null, "a wall just beyond 40 blocks");

            player.setPos(origin.getX(), origin.getY(), origin.getZ() + 0.5);
            level.setBlockAndUpdate(blocker, Blocks.COBBLESTONE.defaultBlockState());
            assertBrushAim(test, player, wand, blocker, "the nearer block in front of the wall");
            level.setBlockAndUpdate(blocker, Blocks.AIR.defaultBlockState());

            player.setPos(origin.getX() + 27, origin.getY(), origin.getZ() + 0.5);
            WandsMod.config.chalk_reach = 12;
            assertBrushAim(test, player, wand, null, "a wall 13 blocks away with reach set to 12");
            WandsMod.config.chalk_reach = 14;
            assertBrushAim(test, player, wand, wall, "a wall 13 blocks away with reach set to 14");
            test.succeed();
        } finally {
            WandsMod.config.chalk_reach = previousRange;
            level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(blocker, Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    private static void assertBrushAim(GameTestHelper test, ServerPlayer player, Wand wand,
                                       BlockPos expected, String aim) {
        PaintSelection preview = PaintService.target(player, null);
        test.assertTrue(expected == null ? preview == null
                        : preview != null && preview.anchor().equals(expected) && preview.face() == Direction.WEST,
                "Unexpected Paintbrush preview when aiming at " + aim);
        press(player, WandsMod.WandKeys.PAINT_SELECT);
        test.assertTrue(java.util.Objects.equals(preview, wand.paintLock),
                "Server Paintbrush lock should match the preview when aiming at " + aim);
        press(player, WandsMod.WandKeys.PAINT_CANCEL);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintMatchPaletteFreezesMembershipAndOriginalMaterials(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos first = test.absolutePos(new BlockPos(1, 64, 4));
        BlockPos middle = first.east(), beam = first.east(3), far = first.east(4);
        var player = painter(test);
        var brush = player.getMainHandItem();
        var beamState = Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        try {
            for (int x = 0; x <= 4; x++) level.setBlockAndUpdate(first.east(x), Blocks.STONE_BRICKS.defaultBlockState());
            level.setBlockAndUpdate(middle, Blocks.COBBLESTONE.defaultBlockState());
            level.setBlockAndUpdate(beam, beamState);
            solidMix(player, Blocks.COBBLESTONE);
            aim(player, first);
            for (int i = 0; i < 16; i++) press(player, WandsMod.WandKeys.PAINT_INTENSITY_UP);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var wand = PlayerWand.get(player);
            test.assertTrue(wand.paintLock.cells().equals(List.of(first)),
                    "Exact match must stop at the first unlike swatch");
            press(player, WandsMod.WandKeys.PAINT_MATCH);
            test.assertTrue(PaintService.matchPalette(brush) && wand.paintLock == null,
                    "Changing the match rule must release the old geometry");
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            PaintSelection frozen = wand.paintLock;
            test.assertTrue(frozen != null && frozen.cells().size() == 3 && frozen.cells().contains(first.east(2))
                            && !frozen.cells().contains(beam) && !frozen.cells().contains(far)
                            && frozen.original(middle) == Blocks.COBBLESTONE
                            && frozen.equals(PaintSelection.decode(frozen.encode())),
                    "The brush mix should connect the wall up to the beam and sync its original material");

            // Even another accepted material represents a subsequent edit at this exact position.
            level.setBlockAndUpdate(middle, Blocks.STONE_BRICKS.defaultBlockState());
            solidMix(player, Blocks.ANDESITE);
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(level.getBlockState(first).is(Blocks.ANDESITE)
                            && level.getBlockState(first.east(2)).is(Blocks.ANDESITE)
                            && level.getBlockState(middle).is(Blocks.STONE_BRICKS)
                            && level.getBlockState(beam) == beamState && level.getBlockState(far).is(Blocks.STONE_BRICKS),
                    "The new mix should paint the still-valid frozen cells and preserve the edit and beam");

            aim(player, middle);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            test.assertTrue(wand.paintLock.cells().size() == 3 && wand.paintLock.cells().contains(first)
                            && wand.paintLock.original(first) == Blocks.ANDESITE,
                    "A later pass should recognize earlier painted swatches and still stop at the beam");
            press(player, WandsMod.WandKeys.PAINT_MODE);
            solidMix(player, Blocks.ANDESITE);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            test.assertTrue(wand.paintCorner != null, "Expected a first corner for the new rectangle");
            solidMix(player, Blocks.OAK_LOG);
            aim(player, far);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            test.assertTrue(wand.paintLock.cells().size() == 3 && wand.paintLock.cells().contains(first.east(2))
                            && !wand.paintLock.cells().contains(beam),
                    "The rectangle should keep the first corner's andesite filter even after the mix changes");
            test.succeed();
        } finally {
            for (int x = 0; x <= 4; x++) level.setBlockAndUpdate(first.east(x), Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintRecallKeepsAppliedSurfaceAndSkipsEdits(GameTestHelper test) {
        var level = test.getLevel();
        var player = painter(test);
        var wand = PlayerWand.get(player);
        BlockPos first = test.absolutePos(new BlockPos(1, 96, 4));
        var bottom = new ArrayList<BlockPos>();
        for (int x = 0; x < 8; x++) bottom.add(first.east(x));
        var top = bottom.stream().map(BlockPos::above).toList();
        var wall = new ArrayList<>(bottom);
        wall.addAll(top);
        var neighbor = first.east(8);
        var editedBeforeRecall = top.getLast();
        var editedAfterRecall = top.get(1);
        var andesite = Blocks.ANDESITE.defaultBlockState();
        try {
            wall.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE_BRICKS.defaultBlockState()));
            level.setBlockAndUpdate(neighbor, Blocks.OAK_LOG.defaultBlockState());

            aim(player, first);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            mixedBlocks(player, Blocks.OAK_LOG, Blocks.SPRUCE_LOG);
            test.assertTrue(wand.paintLock != null && Set.copyOf(wand.paintLock.cells()).equals(Set.copyOf(wall)),
                    "The initial lock should capture the brick wall and leave out the neighboring oak log");
            var firstPlan = PaintService.plan(player, wand.paintLock);
            test.assertTrue(firstPlan.size() == wall.size() && firstPlan.values().stream().anyMatch(state -> state.is(Blocks.OAK_LOG))
                            && firstPlan.values().stream().anyMatch(state -> state.is(Blocks.SPRUCE_LOG)),
                    "Initial paint should plan both log swatches across the original wall");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(wand.paintLock == null && firstPlan.entrySet().stream()
                            .allMatch(entry -> level.getBlockState(entry.getKey()) == entry.getValue()),
                    "The first pass should apply both previewed swatches, then release the lock");

            var rotatedBefore = firstPlan.get(editedBeforeRecall).setValue(BlockStateProperties.AXIS, Direction.Axis.X);
            var rotatedAfter = firstPlan.get(editedAfterRecall).setValue(BlockStateProperties.AXIS, Direction.Axis.X);
            level.setBlockAndUpdate(editedBeforeRecall, rotatedBefore);
            aim(player, top.getFirst());
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            solidMix(player, Blocks.ANDESITE);
            var recalled = wand.paintLock;
            test.assertTrue(recalled != null && Set.copyOf(recalled.cells()).equals(Set.copyOf(wall)),
                    "Recall from either swatch should recover the whole original oak and spruce surface");
            var expected = new HashSet<>(wall);
            expected.remove(editedBeforeRecall);
            test.assertTrue(PaintService.plan(player, recalled).keySet().equals(expected),
                    "The recalled preview should use the new swatch and skip the pre-recall edit and neighboring oak");

            level.setBlockAndUpdate(editedAfterRecall, rotatedAfter);
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            expected.remove(editedAfterRecall);
            test.assertTrue(expected.stream().allMatch(pos -> level.getBlockState(pos) == andesite)
                            && level.getBlockState(editedBeforeRecall) == rotatedBefore
                            && level.getBlockState(editedAfterRecall) == rotatedAfter
                            && level.getBlockState(neighbor).is(Blocks.OAK_LOG),
                    "Repainting should change both swatches and preserve rotations added before and after recall");

            level.setBlockAndUpdate(neighbor, andesite);
            aim(player, first);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            expected.add(neighbor);
            test.assertTrue(wand.paintLock != null && Set.copyOf(wand.paintLock.cells()).equals(expected),
                    "A fresh scan should follow the current andesite wall and include the new neighboring match");
            test.succeed();
        } finally {
            wall.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
            level.setBlockAndUpdate(neighbor, Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void originalTextureUsesLockedWallSizeUntilThePlayerSetsAmount(GameTestHelper test) {
        var level = test.getLevel();
        var player = painter(test);
        var brush = player.getMainHandItem();
        var texture = PaintStyle.TEXTURE;
        BlockPos first = test.absolutePos(new BlockPos(1, 174, 4));
        try {
            int[][] boundaries = {{64, 20}, {65, 15}, {144, 15}, {145, 10}, {324, 10}, {325, 5}};
            for (int[] boundary : boundaries) {
                var cells = new ArrayList<BlockPos>();
                for (int i = 0; i < boundary[0]; i++) cells.add(first.east(i));
                var wall = new PaintSelection(first, cells.getLast(), Direction.NORTH, Blocks.STONE_BRICKS, cells, false);
                var floor = new PaintSelection(first, cells.getLast(), Direction.UP, Blocks.STONE_BRICKS, cells, false);
                test.assertTrue(texture.amount(brush, wall) == boundary[1] && texture.amount(brush, floor) == 20,
                        "Wall defaults should follow the locked cell count without reducing floor Amount at " + cells.size());
            }
            for (int x = 0; x < 13; x++) {
                for (int y = 0; y < 8; y++) level.setBlockAndUpdate(first.east(x).above(y), Blocks.STONE_BRICKS.defaultBlockState());
            }
            aim(player, first.east(5).above(3));
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var lock = PlayerWand.get(player).paintLock;
            test.assertTrue(lock != null && lock.cells().size() == 104 && texture.amount(brush, lock) == 15,
                    "A real 104-cell lock should start at the visible size-based Amount 15");
            press(player, WandsMod.WandKeys.PAINT_INTENSITY_DOWN);
            test.assertTrue(texture.amount(brush, lock) == 10, "The first wheel adjustment should start from the lock's Amount 15");
            press(player, WandsMod.WandKeys.PAINT_CANCEL);
            test.assertTrue(texture.amount(brush.copy(), null) == 10,
                    "An explicit Amount should survive clearing the lock and copying this brush");
            test.succeed();
        } finally {
            for (int x = 0; x < 13; x++) {
                for (int y = 0; y < 8; y++) level.setBlockAndUpdate(first.east(x).above(y), Blocks.AIR.defaultBlockState());
            }
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void manuallyChosenPolishedBasaltEndKeepsItsHorizontalAxis(GameTestHelper test) {
        var level = test.getLevel();
        var player = painter(test);
        var cell = test.absolutePos(new BlockPos(1, 181, 4));
        var horizontal = Blocks.POLISHED_BASALT.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
        var basaltEnd = Pigments.appearance(horizontal, Direction.NORTH);
        try {
            test.assertTrue(basaltEnd != null && basaltEnd.texture().equals("minecraft:block/polished_basalt_top"),
                    "The manual fixture must explicitly select the visible basalt end, with horizontal axis");
            var palette = savedFacePalette(test, basaltEnd);
            test.assertTrue(Pigments.state(PigmentPalette.tones(palette).getFirst()) == horizontal,
                    "The saved Palette must retain the hand-picked horizontal end");
            level.setBlockAndUpdate(cell, Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
            aim(player, cell);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            solidMix(player, Blocks.POLISHED_BASALT);
            var selection = PlayerWand.get(player).paintLock;
            test.assertTrue(selection != null && PaintService.plan(player, selection).equals(java.util.Map.of(cell, horizontal)),
                    "A brush mix should inherit the source log's horizontal axis");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(level.getBlockState(cell) == horizontal
                            && PigmentPalette.tones(palette).equals(List.of(basaltEnd)),
                    "The brush should preserve the horizontal axis and leave the saved Palette intact");
            test.succeed();
        } finally {
            level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintArchitectureMeasuresFullSurfaceCacheReuse(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos first = test.absolutePos(new BlockPos(0, 76, 4));
        var player = painter(test);
        var brush = player.getMainHandItem();
        // Load only these fixture chunks before taking measurements.
        level.getChunkAt(first.north(3));
        level.getChunkAt(first.east(15).north(3));
        level.getChunkAt(first);
        level.getChunkAt(first.east(15));
        try {
            for (int x = 0; x < 16; x++) {
                var column = first.east(x);
                for (int y = 0; y < 8; y++) level.setBlockAndUpdate(column.above(y), Blocks.STONE_BRICKS.defaultBlockState());
                if (x != 8) level.setBlockAndUpdate(column.north().above(8), Blocks.STONE_BRICK_SLAB.defaultBlockState());
                for (int z = 1; z <= 3; z++) {
                    var ground = column.north(z).below(1 + x / 6);
                    level.setBlockAndUpdate(ground, Blocks.GRASS_BLOCK.defaultBlockState());
                    level.setBlockAndUpdate(ground.below(), Blocks.DIRT.defaultBlockState());
                }
            }
            aim(player, first.east(7).above(3));
            PaintSelection selection = PaintService.target(player, null);
            test.assertTrue(selection != null && selection.cells().size() == 128, "Expected all 16 by 8 exposed cells");
            for (var style : List.of(PaintStyle.SHADOW, PaintStyle.RUNOFF, PaintStyle.GROUND)) {
                for (int step = 0; step < PaintStyle.values().length && PaintStyle.current(player, brush) != style; step++) {
                    PaintStyle.cycle(player, brush, 1, true);
                }
                for (int step = 0; step < 8 && style.reach(brush) < 8; step++) style.adjust(brush, 1, false);
                test.assertTrue(PaintStyle.current(player, brush) == style && style.reach(brush) == 8,
                        "The measured brush must enter its requested style at maximum reach");
                var cached = ArchitecturalEffects.analyze(level, selection, style, 8);
                var expected = PaintService.plan(player, selection, cached);
                test.assertFalse(expected.isEmpty(), "Each measured style must see a real architectural feature");
                long[] rebuilt = new long[11], reused = new long[11];
                for (int i = -3; i < rebuilt.length; i++) {
                    long start = System.nanoTime();
                    var freshPlan = PaintService.plan(player, selection);
                    long middle = System.nanoTime();
                    boolean valid = cached.matches(level, selection, style, 8);
                    var cachedPlan = PaintService.plan(player, selection, cached);
                    long end = System.nanoTime();
                    test.assertTrue(valid && freshPlan.equals(expected) && cachedPlan.equals(expected),
                            "Repeated fresh and cached plans must agree cell-for-cell");
                    if (i >= 0) {
                        rebuilt[i] = middle - start;
                        reused[i] = end - middle;
                    }
                }
                Arrays.sort(rebuilt);
                Arrays.sort(reused);
                WandsMod.LOGGER.info("[Paintbrush performance] style={} cells=128 reach=8 changes={} samples={} rebuild_us={} validated_reuse_us={} java={} os={}",
                        style.name(), expected.size(), rebuilt.length, rebuilt[5] / 1000, reused[5] / 1000,
                        System.getProperty("java.version"), System.getProperty("os.name"));
            }
            test.succeed();
        } finally {
            for (int x = 0; x < 16; x++) {
                var column = first.east(x);
                for (int y = 0; y < 8; y++) level.setBlockAndUpdate(column.above(y), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(column.north().above(8), Blocks.AIR.defaultBlockState());
                for (int z = 1; z <= 3; z++) {
                    var ground = column.north(z).below(1 + x / 6);
                    level.setBlockAndUpdate(ground, Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(ground.below(), Blocks.AIR.defaultBlockState());
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    private static ServerPlayer painter(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.CREATIVE);
        player.setItemInHand(InteractionHand.MAIN_HAND, item("paintbrush"));
        return player;
    }

    private record Family(String name, Block base, Block middle, Block dark, Item tool) {}

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintShadowAndVerticalMixAcrossFiveSurvivalFamilies(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var player = painter(test);
        player.setGameMode(GameType.SURVIVAL);
        BlockPos first = test.absolutePos(new BlockPos(1, 86, 5));
        List<Family> families = List.of(
                new Family("wood", Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Items.IRON_AXE),
                new Family("sandstone", Blocks.SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.RED_SANDSTONE, Items.IRON_PICKAXE),
                new Family("brick", Blocks.BRICKS, Blocks.RED_NETHER_BRICKS, Blocks.NETHER_BRICKS, Items.IRON_PICKAXE),
                new Family("deepslate", Blocks.DEEPSLATE_BRICKS, Blocks.POLISHED_DEEPSLATE, Blocks.DEEPSLATE_TILES, Items.IRON_PICKAXE),
                new Family("stone", Blocks.STONE_BRICKS, Blocks.COBBLESTONE, Blocks.TUFF, Items.IRON_PICKAXE));
        try {
            for (int x = 0; x < 2; x++) level.setBlockAndUpdate(first.east(x).north().above(3), Blocks.STONE_BRICK_SLAB.defaultBlockState());
            for (Family family : families) {
                for (int x = 0; x < 2; x++) for (int y = 0; y < 3; y++) {
                    level.setBlockAndUpdate(first.east(x).above(y), family.base().defaultBlockState());
                }
                var inventory = player.getInventory();
                inventory.clearContent();
                var brush = item("paintbrush");
                var palette = item("palette");
                var colors = new SimpleContainer(54);
                colors.setItem(1, new ItemStack(family.dark()));
                colors.setItem(6, new ItemStack(family.middle()));
                colors.setItem(10, new ItemStack(family.base()));
                PaletteItem.setInventory(palette, colors, level);
                player.setItemInHand(InteractionHand.MAIN_HAND, brush);
                player.setItemInHand(InteractionHand.OFF_HAND, palette);
                var tool = new ItemStack(family.tool());
                inventory.setItem(3, tool);
                inventory.setItem(4, new ItemStack(family.dark(), 4));
                inventory.setItem(5, new ItemStack(family.middle(), 4));
                player.giveExperiencePoints(100);
                aim(player, first.above());
                press(player, WandsMod.WandKeys.PAINT_SELECT);
                for (int i = 0; i < PaintStyle.values().length && PaintStyle.current(player, brush) != PaintStyle.SHADOW; i++)
                    press(player, WandsMod.WandKeys.PAINT_ADVANCED_NEXT);
                press(player, WandsMod.WandKeys.PAINT_INTENSITY_DOWN);
                for (int i = 0; i < 5; i++) press(player, WandsMod.WandKeys.PAINT_STRENGTH_UP);
                test.assertTrue(PaintStyle.current(player, brush) == PaintStyle.SHADOW && PaintStyle.SHADOW.reach(brush) == 2
                                && PaintStyle.SHADOW.strength(brush) == 100,
                        family.name() + " should start with a two-block, full-strength Shadow");
                var lock = PlayerWand.get(player).paintLock;
                test.assertTrue(lock != null && lock.cells().size() == 6, "Expected six cells under the slab");
                var shadow = ArchitecturalEffects.analyze(level, lock, PaintStyle.SHADOW, 2);
                var tones = new TonalPalette(List.of(colors.getItem(1), colors.getItem(6),
                        colors.getItem(10)), 2, ItemStack.EMPTY);
                for (int x = 0; x < 2; x++) {
                    var column = first.east(x);
                    test.assertTrue(shadow.influence(column) == 0
                                    && tones.sample(column.above(), PaintStyle.SHADOW, shadow.influence(column.above()), 1).is(family.middle().asItem())
                                    && tones.sample(column.above(2), PaintStyle.SHADOW, shadow.influence(column.above(2)), 1).is(family.dark().asItem()),
                            family.name() + " should shade the two rows nearest the slab in tonal order");
                }
                PaintService.saveMix(player, new BrushMix(family.base(), family.middle(), family.dark(), 1, 1, 0,
                        BrushMix.Pattern.VERTICAL), 100);
                test.assertTrue(PaintService.plan(player, lock).size() == 4,
                        family.name() + " should preview four changes on the six-block face");
                press(player, WandsMod.WandKeys.PAINT_CONFIRM);
                for (int x = 0; x < 2; x++) {
                    var column = first.east(x);
                    test.assertTrue(level.getBlockState(column).is(family.base()) && level.getBlockState(column.above()).is(family.middle())
                                    && level.getBlockState(column.above(2)).is(family.dark()),
                            family.name() + " should place the artist's exact dark and middle tones under the slab");
                }
                var retained = PaletteItem.getInventory(palette, level);
                test.assertTrue(retained.getItem(1).is(family.dark().asItem()) && retained.getItem(1).getCount() == 1
                                && retained.getItem(6).is(family.middle().asItem()) && retained.getItem(6).getCount() == 1
                                && retained.getItem(10).is(family.base().asItem()) && retained.getItem(10).getCount() == 1
                                && inventory.getItem(4).getCount() == 2 && inventory.getItem(5).getCount() == 2
                                && brush.getDamageValue() == 4 && tool.getDamageValue() == 4,
                        family.name() + " should debit two of each material, preserve its palette and charge four uses");
                WandsMod.LOGGER.info("[Paintbrush palette] {} dark={}x2 middle={}x2 unchanged={}x2 materialsSpent=4 brushWear=4 toolWear=4",
                        family.name(), family.dark(), family.middle(), family.base());
            }
            test.succeed();
        } finally {
            for (int x = 0; x < 2; x++) {
                for (int y = 0; y < 3; y++) level.setBlockAndUpdate(first.east(x).above(y), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(first.east(x).north().above(3), Blocks.AIR.defaultBlockState());
            }
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void automaticCreativePaintCommitsItsFaceAwarePreview(GameTestHelper test) {
        var level = test.getLevel();
        var first = textureWallOrigin(test);
        var player = painter(test);
        var wall = Blocks.CYAN_WOOL.defaultBlockState();
        var brush = player.getMainHandItem();
        try {
            for (int x = 0; x < 8; x++) for (int y = 0; y < 6; y++)
                level.setBlockAndUpdate(first.east(x).above(y), wall);
            aim(player, first);
            var selection = PaintService.target(player, null);
            var changes = PaintService.plan(player, selection);
            var ramp = Pigments.ramp(wall, Direction.NORTH);
            test.assertTrue(selection.cells().size() == 48 && changes.size() > 0 && changes.size() < 48,
                    "A fresh Creative brush should preview mottling without selecting or carrying materials");
            test.assertTrue(changes.equals(PaintService.plan(player, selection))
                            && changes.values().stream().allMatch(state -> ramp.stream().anyMatch(face -> Pigments.state(face) == state)),
                    "Every planned state must belong to the clicked face's ramp and repeat on resample");
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            for (BlockPos cell : selection.cells()) test.assertTrue(level.getBlockState(cell) == changes.getOrDefault(cell, wall),
                    "Committed state diverged from preview at " + cell);
            press(player, WandsMod.WandKeys.UNDO);
            test.assertTrue(selection.cells().stream().allMatch(cell -> level.getBlockState(cell) == wall),
                    "Creative undo should restore the original 48-block facade");
            player.setItemInHand(InteractionHand.OFF_HAND, item("palette"));
            test.assertTrue(PaintService.automatic(player, brush, selection) && PaintService.plan(player, selection).equals(changes),
                    "An empty physical Palette must leave the automatic preview unchanged");
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.setGameMode(GameType.SURVIVAL);
            var survivalSelection = PaintService.target(player, null);
            test.assertTrue(PaintService.automatic(player, brush, survivalSelection)
                            && !PaintService.plan(player, survivalSelection).isEmpty(),
                    "Empty-handed Survival should preview the clicked face's Automatic palette before acquiring any stock");
            player.setGameMode(GameType.CREATIVE);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            PaintMaterials.setDistribution(brush, PaintMaterials.Distribution.RANDOM);
            var random = PaintService.plan(player, selection);
            PaintStyle.cycle(player, brush, -1, true);
            var blended = PaintService.plan(player, selection);
            test.assertTrue(PaintStyle.current(player, brush) == PaintStyle.ORGANIC_BLEND && !blended.isEmpty()
                            && blended.values().stream().allMatch(state -> ramp.stream().anyMatch(face -> Pigments.state(face) == state)),
                    "Organic Blend must use the current exposed face's automatic tones");
            PaintStyle.cycle(player, brush, 1, true);
            var generated = PigmentPalette.automatic(wall, Direction.NORTH);
            PigmentPalette.open(generated).store(generated, level);
            PaletteItem.setMode(generated, PaletteItem.PaletteMode.RANDOM);
            player.setItemInHand(InteractionHand.OFF_HAND, generated);
            test.assertTrue(!random.isEmpty() && random.equals(PaintService.plan(player, selection)),
                    "A physical Random Palette must leave the automatic Random preview unchanged");
            var before = Compat.ItemStack_save(generated, level);
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(selection.cells().stream().allMatch(cell -> level.getBlockState(cell) == random.getOrDefault(cell, wall))
                            && player.getOffhandItem() == generated && before.equals(Compat.ItemStack_save(generated, level)),
                    "Painting must match the automatic preview and preserve the held Palette");
            press(player, WandsMod.WandKeys.UNDO);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            test.assertTrue(random.equals(PaintService.plan(player, selection)), "Removing the Palette must leave Random unchanged");
            PaintStyle.cycle(player, brush, -1, true);
            test.assertTrue(blended.equals(PaintService.plan(player, selection)),
                    "Returning to Organic Blend should restore its original preview");
            test.succeed();
        } finally {
            for (int x = 0; x < 8; x++) for (int y = 0; y < 6; y++)
                level.setBlockAndUpdate(first.east(x).above(y), Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    private static BlockPos stageUndoTextureWall(GameTestHelper test, ServerPlayer player, BlockState wall) {
        var level = test.getLevel();
        var nominal = test.absolutePos(new BlockPos(2, 103, 3));
        int best = 0;
        // A covered cell can still resolve to an unsuitable material. Stage the undo case where
        // the actual default brush can change at least two cells and leave part of the wall untouched.
        for (int attempt = 0; attempt < 65; attempt++) {
            int rise = (attempt + 1) / 2;
            var first = attempt % 2 == 0 ? nominal.below(rise) : nominal.above(rise);
            if (!OrganicBlendGameTests.hasMixedTextureCoverage(first, 8, 6, 20)) continue;
            for (int x = 0; x < 8; x++) for (int y = 0; y < 6; y++)
                level.setBlockAndUpdate(first.east(x).above(y), wall);
            aim(player, first);
            var selection = PaintService.target(player, null);
            if (selection != null && selection.face() == Direction.NORTH && selection.cells().size() == 48) {
                int changed = PaintService.plan(player, selection).size();
                if (changed >= 2 && changed < 48) return first;
                best = Math.max(best, changed);
            }
            for (int x = 0; x < 8; x++) for (int y = 0; y < 6; y++)
                level.setBlockAndUpdate(first.east(x).above(y), Blocks.AIR.defaultBlockState());
        }
        test.fail("Could not stage a multi-block partial 20% Texture stroke near " + nominal + "; largest plan was " + best);
        return nominal;
    }

    private static BlockPos textureWallOrigin(GameTestHelper test) {
        var nominal = test.absolutePos(new BlockPos(2, 103, 3));
        int amount = PaintStyle.TEXTURE.amount(item("paintbrush"));
        // GameTest may place the fixture anywhere in the world-space Texture field.
        for (int rise = 0; rise <= 32; rise++) {
            var candidate = nominal.above(rise);
            if (OrganicBlendGameTests.hasMixedTextureCoverage(candidate, 8, 6, amount)) return candidate;
            candidate = nominal.below(rise);
            if (OrganicBlendGameTests.hasMixedTextureCoverage(candidate, 8, 6, amount)) return candidate;
        }
        test.fail("Could not place an 8x6 wall across the edge of a default Texture patch");
        return nominal;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void smithingTableAtlasBottomPaintsOnlyTheUnderside(GameTestHelper test) {
        var level = test.getLevel();
        var player = painter(test);
        var cell = test.absolutePos(new BlockPos(1, 122, 4));
        var stone = Blocks.STONE.defaultBlockState();
        var table = Blocks.SMITHING_TABLE.defaultBlockState();
        try {
            for (Direction direction : Direction.values()) {
                String texture = "minecraft:block/smithing_table_" + switch (direction) {
                    case DOWN -> "bottom";
                    case UP -> "top";
                    case NORTH, SOUTH -> "front";
                    case EAST, WEST -> "side";
                };
                var offered = Arrays.stream(PigmentAtlas.Hue.values())
                        .flatMap(hue -> PigmentAtlas.faces(direction, hue).stream())
                        .filter(face -> face.id().equals("minecraft:smithing_table"))
                        .map(Pigments.Face::texture).toList();
                test.assertTrue(offered.equals(List.of(texture)),
                        "Smithing table atlas for " + direction + " should offer exactly " + texture);
            }
            var bottom = Pigments.appearance(table, Direction.DOWN);
            var palette = savedFacePalette(test, bottom);
            level.setBlockAndUpdate(cell, stone);
            player.setPos(cell.getX() + .5, cell.getY() - 4, cell.getZ() + .5);
            player.setXRot(-90);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            solidMix(player, Blocks.SMITHING_TABLE);
            var selection = PlayerWand.get(player).paintLock;
            test.assertTrue(selection != null && selection.face() == Direction.DOWN
                            && PaintService.plan(player, selection).equals(java.util.Map.of(cell, table)),
                    "The selected bottom swatch should preview the smithing table from below");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(level.getBlockState(cell) == table
                            && Pigments.appearance(level.getBlockState(cell), Direction.DOWN).texture().equals(bottom.texture()),
                    "Commit should place a smithing table exposing its bottom texture");

            var savedBottom = PigmentPalette.tones(palette).getFirst();
            test.assertTrue(Pigments.orient(savedBottom, Direction.DOWN).equals(bottom)
                            && Pigments.orient(savedBottom, Direction.NORTH) == null,
                    "The saved bottom texture should only be available from below");
            test.succeed();
        } finally {
            level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    private static ItemStack savedFacePalette(GameTestHelper test, Pigments.Face chosen) {
        return savedFacePalette(test, Blocks.STONE.defaultBlockState(), chosen);
    }

    private static ItemStack savedFacePalette(GameTestHelper test, BlockState source, Pigments.Face chosen) {
        var palette = PigmentPalette.automatic(source, chosen.face());
        var tones = new ListTag();
        tones.add(PigmentPalette.write(chosen));
        var data = Compat.getTags(palette);
        data.put("PigmentTones", tones);
        Compat.saveCustomData(palette, data);
        PigmentPalette.open(palette).store(palette, test.getLevel());
        PaletteItem.getOrCreateId(palette);
        return palette;
    }

    private enum LegacySource { SCOPED, LEGACY_UUID, EXPLICIT_UUID, OFFHAND_PALETTE, OFFHAND_BLOCK, SAVED_BLOCK }

    @GameTest(template = EMPTY_STRUCTURE)
    public void legacyPaletteLinksAndOffhandItemsCannotOverrideAutomaticPaint(GameTestHelper test) {
        var player = painter(test);
        var level = test.getLevel();
        var first = test.absolutePos(new BlockPos(1, 136, 4));
        var stone = Blocks.STONE.defaultBlockState();
        var brush = player.getMainHandItem();
        try {
            for (int x = 0; x < 5; x++) level.setBlockAndUpdate(first.east(x), stone);
            aim(player, first);
            PaintStyle.TEXTURE.setAmount(brush, 100);
            var expected = PaintService.plan(player, PaintService.target(player, null));
            test.assertTrue(!expected.isEmpty() && expected.values().stream().noneMatch(state -> state.is(Blocks.GOLD_BLOCK)),
                    "The automatic stone preview must differ from the saved gold swatch");
            var saved = savedFacePalette(test, stone, Pigments.appearance(Blocks.GOLD_BLOCK.defaultBlockState(), Direction.NORTH));
            var id = PaletteItem.getId(saved);
            var original = Compat.ItemStack_save(saved, level);
            for (var scenario : LegacySource.values()) {
                var data = Compat.getTags(brush);
                data.remove("PaintMaterial");
                data.remove("PaintSurfacePalettes");
                data.remove("PaintPalette");
                data.remove("PaintExplicitPalette");
                data.remove("PaintSourceChoice");
                player.getInventory().setItem(1, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                switch (scenario) {
                    case SCOPED -> {
                        var scoped = new CompoundTag();
                        scoped.putString(Compat.getBlockId(Blocks.STONE), id);
                        data.put("PaintSurfacePalettes", scoped);
                        player.getInventory().setItem(1, saved);
                    }
                    case LEGACY_UUID, EXPLICIT_UUID -> {
                        data.putString("PaintPalette", id);
                        if (scenario == LegacySource.EXPLICIT_UUID) {
                            data.putBoolean("PaintExplicitPalette", true);
                            data.putString("PaintSourceChoice", "palette");
                        }
                        player.getInventory().setItem(1, saved);
                    }
                    case OFFHAND_PALETTE -> player.setItemInHand(InteractionHand.OFF_HAND, saved);
                    case OFFHAND_BLOCK -> player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.GOLD_BLOCK));
                    case SAVED_BLOCK -> data.put("PaintMaterial", Compat.ItemStack_save(new ItemStack(Items.GOLD_BLOCK), level));
                }
                Compat.saveCustomData(brush, data);
                press(player, WandsMod.WandKeys.PAINT_SELECT);
                var lock = PlayerWand.get(player).paintLock;
                PaintStyle.TEXTURE.setAmount(brush, 100);
                test.assertTrue(lock != null && PaintService.automatic(player, brush, lock)
                                && PaintService.plan(player, lock).equals(expected),
                        scenario + " changed the automatic preview");
                press(player, WandsMod.WandKeys.PAINT_CONFIRM);
                test.assertTrue(lock.cells().stream().allMatch(pos -> level.getBlockState(pos) == expected.getOrDefault(pos, stone))
                                && original.equals(Compat.ItemStack_save(saved, level)),
                        scenario + " changed the confirmed stroke or modified the Palette");
                press(player, WandsMod.WandKeys.UNDO);
                test.assertTrue(lock.cells().stream().allMatch(pos -> level.getBlockState(pos) == stone),
                        scenario + " failed to restore the test wall");
            }
            test.succeed();
        } finally {
            for (int x = 0; x < 5; x++) level.setBlockAndUpdate(first.east(x), Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void savedBarrelTopPlacesCorrectStateAndAnExistingFurnaceKeepsItsInventory(GameTestHelper test) {
        var level = test.getLevel();
        var player = painter(test);
        var first = test.absolutePos(new BlockPos(1, 117, 4));
        var other = first.east();
        var barrel = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST);
        var top = Pigments.appearance(barrel, Direction.WEST);
        var palette = savedFacePalette(test, top);
        var desired = barrel.setValue(BarrelBlock.FACING, Direction.NORTH);
        var sample = new ItemStack(Items.DIAMOND, 7);
        sample.set(DataComponents.CUSTOM_NAME, Component.literal("Paint custody"));
        try {
            level.setBlockAndUpdate(first, Blocks.LOOM.defaultBlockState());
            level.setBlockAndUpdate(other, Blocks.LOOM.defaultBlockState());
            test.assertTrue(Pigments.state(Pigments.orient(PigmentPalette.tones(palette).getFirst(), Direction.NORTH)) == desired,
                    "The saved barrel top must orient toward the wall face");
            aim(player, first);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            solidMix(player, Blocks.BARREL);
            var selection = PlayerWand.get(player).paintLock;
            test.assertTrue(selection != null && PaintService.plan(player, selection).equals(java.util.Map.of(first, desired, other, desired))
                            && desired.getValue(BarrelBlock.FACING) == Direction.NORTH,
                    "A barrel mix should inherit the north-facing loom orientation");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(level.getBlockState(first) == desired && level.getBlockState(other) == desired
                            && Pigments.appearance(level.getBlockState(first), Direction.NORTH).texture().equals(top.texture()),
                    "Both replacement states must still expose the selected barrel top after commit");
            var furnaceState = Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, Direction.EAST);
            level.setBlockAndUpdate(first, furnaceState);
            level.setBlockAndUpdate(other, furnaceState);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            solidMix(player, Blocks.CYAN_WOOL);
            var locked = PlayerWand.get(player).paintLock;
            test.assertTrue(locked != null && PaintService.plan(player, locked).size() == 2,
                    "Two existing empty furnaces should still be eligible as Creative sources");
            var storage = (FurnaceBlockEntity)level.getBlockEntity(first);
            storage.setItem(0, sample.copy());
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(level.getBlockEntity(first) == storage && ItemStack.matches(sample, storage.getItem(0))
                            && level.getBlockState(other).is(Blocks.CYAN_WOOL)
                            && level.getEntitiesOfClass(ItemEntity.class, new AABB(first).inflate(2), entity -> entity.getItem().is(Items.DIAMOND)).isEmpty(),
                    "A newly populated furnace must retain all seven named diamonds, leave no drops and allow the other cell");
            test.assertTrue(PaintService.target(player, null) == null, "A populated furnace cannot start a new selection");
            storage.clearContent();
            player.setGameMode(GameType.SURVIVAL);
            test.assertTrue(PaintService.target(player, null) == null, "An empty furnace remains protected in Survival");
            test.succeed();
        } finally {
            var entity = level.getBlockEntity(first);
            if (entity instanceof FurnaceBlockEntity furnace) furnace.clearContent();
            level.setBlockAndUpdate(first, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(other, Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void creativePaintAcceptsRestoredMaterialsAndPreservesSavedSwatches(GameTestHelper test) {
        var level = test.getLevel();
        var player = painter(test);
        var wall = test.absolutePos(new BlockPos(1, 124, 4));
        var source = Blocks.STONE.defaultBlockState();
        var restored = List.of(Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER, Blocks.LODESTONE, Blocks.FLETCHING_TABLE);
        try {
            aim(player, wall);
            for (Block block : restored) {
                level.setBlockAndUpdate(wall, source);
                press(player, WandsMod.WandKeys.PAINT_SELECT);
                solidMix(player, block);
                var lock = PlayerWand.get(player).paintLock;
                var preview = PaintService.plan(player, lock).get(wall);
                test.assertTrue(preview != null && preview.is(block),
                        "The explicitly selected Creative material should preview " + block);
                press(player, WandsMod.WandKeys.PAINT_CONFIRM);
                test.assertTrue(level.getBlockState(wall) == preview, "Explicit paint should place the previewed " + block);
            }

            var legacy = item("palette");
            CompoundTag data = Compat.getTags(legacy);
            data.put("PigmentSource", savedNorthFace(Blocks.FURNACE.defaultBlockState()
                    .setValue(FurnaceBlock.FACING, Direction.EAST)));
            var torch = Blocks.TORCH.defaultBlockState();
            ListTag tones = new ListTag();
            for (Block block : restored) tones.add(savedNorthFace(block.defaultBlockState()));
            tones.add(savedNorthFace(torch));
            data.put("PigmentTones", tones);
            Compat.saveCustomData(legacy, data);
            PaletteItem.getOrCreateId(legacy);
            var reopened = PigmentPalette.open(legacy);
            var expected = new ArrayList<>(restored.stream()
                    .map(block -> Pigments.appearance(block.defaultBlockState(), Direction.NORTH)).toList());
            expected.add(Pigments.appearance(torch, Direction.NORTH));
            test.assertTrue(reopened != null && reopened.source().texture().equals("minecraft:block/furnace_side")
                            && reopened.swatches().equals(expected),
                    "Previously saved swatches should keep their order and exact faces, including small decor");

            var onlyTorch = new ListTag();
            onlyTorch.add(savedNorthFace(torch));
            data = Compat.getTags(legacy);
            data.put("PigmentTones", onlyTorch);
            Compat.saveCustomData(legacy, data);
            test.assertTrue(PigmentPalette.tones(legacy).equals(List.of(Pigments.appearance(torch, Direction.NORTH))),
                    "The saved Palette must retain a lone torch");
            level.setBlockAndUpdate(wall.below(), Blocks.IRON_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(wall, source);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            solidMix(player, Blocks.TORCH);
            var lock = PlayerWand.get(player).paintLock;
            test.assertTrue(lock != null && PaintService.plan(player, lock).equals(java.util.Map.of(wall, torch)),
                    "The torch mix should preview on a supported cell");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(level.getBlockState(wall) == torch, "The torch mix should commit");
            test.succeed();
        } finally {
            level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(wall.below(), Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    private static CompoundTag savedNorthFace(BlockState state) {
        CompoundTag face = new CompoundTag();
        face.put("State", Compat.writeBlockState(state));
        face.putInt("Face", Direction.NORTH.ordinal());
        return face;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void creativeBrushChecksSupportsAndBothHalvesOfAMultipartTarget(GameTestHelper test) {
        var level = test.getLevel();
        var player = painter(test);
        var first = test.absolutePos(new BlockPos(1, 130, 3));
        var other = first.east();
        try {
            level.setBlockAndUpdate(first.below(), Blocks.IRON_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(first, Blocks.STONE_BRICKS.defaultBlockState());
            level.setBlockAndUpdate(other, Blocks.STONE_BRICKS.defaultBlockState());
            aim(player, first);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            solidMix(player, Blocks.TORCH);
            var lock = PlayerWand.get(player).paintLock;
            test.assertTrue(lock != null && lock.cells().size() == 2
                            && PaintService.plan(player, lock).equals(java.util.Map.of(first, Blocks.TORCH.defaultBlockState())),
                    "Only the supported non-cubic torch should be in the preview");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(level.getBlockState(first).is(Blocks.TORCH) && level.getBlockState(other).is(Blocks.STONE_BRICKS),
                    "A supported torch should be placed and the unsupported cell should retain its brick");
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            solidMix(player, Blocks.TORCH);
            var invalid = new BrushMix(Blocks.OAK_DOOR, Blocks.OAK_DOOR, Blocks.OAK_DOOR, 1, 1, 0);
            PaintService.saveMix(player, invalid, 100);
            test.assertTrue(!invalid.valid() && BrushMix.read(player.getMainHandItem()).main() == Blocks.TORCH,
                    "A multipart replacement must be rejected without changing the active mix");
            lock = PlayerWand.get(player).paintLock;
            test.assertTrue(lock != null && lock.anchor().equals(first) && lock.source() == Blocks.TORCH
                            && PaintService.plan(player, lock).isEmpty(),
                    "A collisionless torch can be targeted, while a door would write outside the locked cell");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(level.getBlockState(first).is(Blocks.TORCH) && level.getBlockState(first.above()).isAir(),
                    "An invalid replacement must leave both positions intact");
            test.succeed();
        } finally {
            level.setBlockAndUpdate(first, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(other, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(first.below(), Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintUndoRestoresStrokeAndAllowsRelockAndRepaint(GameTestHelper test) {
        var level = test.getLevel();
        var player = painter(test);
        var wand = PlayerWand.get(player);
        var wall = Blocks.STONE_BRICKS.defaultBlockState();
        var first = stageUndoTextureWall(test, player, wall);
        var older = first.west(3);
        var brush = player.getMainHandItem();
        try {
            level.setBlockAndUpdate(older, Blocks.STONE.defaultBlockState());
            var diamondWand = item("diamond_wand");
            WandProps.setMode(diamondWand, WandProps.Mode.FILL);
            WandProps.setAction(diamondWand, WandProps.Action.REPLACE);
            player.setItemInHand(InteractionHand.MAIN_HAND, diamondWand);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.GOLD_BLOCK));
            wand.setP1(older);
            wand.setP2(older);
            wand.do_or_preview(player, level, Blocks.STONE.defaultBlockState(), older, Direction.UP,
                    Vec3.atCenterOf(older), diamondWand, (net.nicguzzo.wands.items.WandItem) diamondWand.getItem(), false);
            test.assertTrue(level.getBlockState(older).is(Blocks.GOLD_BLOCK),
                    "Setup wand replacement should place the older history marker");

            player.setItemInHand(InteractionHand.MAIN_HAND, brush);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            var cells = new ArrayList<BlockPos>();
            for (int x = 0; x < 8; x++) {
                for (int y = 0; y < 6; y++) {
                    var pos = first.east(x).above(y);
                    cells.add(pos);
                }
            }
            aim(player, first);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var firstLock = wand.paintLock;
            test.assertTrue(firstLock != null && firstLock.cells().size() == 48,
                    "Initial lock should capture the 48-block wall");
            var firstPlan = PaintService.plan(player, firstLock);
            test.assertTrue(PaintStyle.TEXTURE.amount(brush, firstLock) == 20 && firstPlan.size() >= 2 && firstPlan.size() < 48,
                    "Expected a partial multi-block stroke at 20% Texture, got " + firstPlan.size() + " cells at " + first);
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            for (BlockPos cell : cells) {
                test.assertTrue(level.getBlockState(cell) == firstPlan.getOrDefault(cell, wall),
                        "Confirmed paint should apply the preview at " + cell);
            }

            // Preview-only adjustments, canceling, and no-op confirmation must not add undo entries.
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            press(player, WandsMod.WandKeys.PAINT_INTENSITY_UP);
            press(player, WandsMod.WandKeys.PAINT_INTENSITY_DOWN);
            press(player, WandsMod.WandKeys.PAINT_CANCEL);
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            for (int i = 0; i < 6; i++) press(player, WandsMod.WandKeys.PAINT_INTENSITY_DOWN);
            test.assertTrue(PaintStyle.TEXTURE.amount(brush, wand.paintLock) == 0,
                    "Amount should reach zero for the no-op confirmation check");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);

            // Lock again, then undo while locked: active lock must clear and stale preview cannot apply.
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            test.assertTrue(wand.paintLock != null && PaintStyle.TEXTURE.amount(brush, wand.paintLock) == 0,
                    "Recalled settings should include the zero intensity from the no-op stroke");
            for (int i = 0; i < 4; i++) press(player, WandsMod.WandKeys.PAINT_INTENSITY_UP);
            test.assertTrue(PaintStyle.TEXTURE.amount(brush, wand.paintLock) == 20,
                    "The recalled wall should be at 20% for the undo and repaint");
            press(player, WandsMod.WandKeys.UNDO);
            test.assertTrue(wand.paintLock == null, "Undo while locked must clear the stale lock");
            test.assertTrue(cells.stream().allMatch(cell -> level.getBlockState(cell) == wall),
                    "One undo must restore the entire latest confirmed paint stroke");
            test.assertTrue(level.getBlockState(older).is(Blocks.GOLD_BLOCK),
                    "Undoing the paint stroke must preserve older wand history entries");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(cells.stream().allMatch(cell -> level.getBlockState(cell) == wall),
                    "Confirm after undo-while-locked must not apply a stale preview");

            // Recall remembered geometry on the restored wall, preview, and repaint successfully.
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            var recalled = wand.paintLock;
            test.assertTrue(recalled != null && recalled.cells().size() == 48 && recalled.anchorState() == wall,
                    "Remembered surface must remain reusable with its original geometry and source after undo");
            var secondPlan = PaintService.plan(player, recalled);
            test.assertTrue(secondPlan.equals(firstPlan),
                    "Re-locking after undo must produce the full Texture preview again");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            for (BlockPos cell : cells) {
                test.assertTrue(level.getBlockState(cell) == firstPlan.getOrDefault(cell, wall),
                        "Repainting after undo must apply the stroke at " + cell);
            }

            // Undo the repaint, then undo the older wand operation to verify ordering.
            press(player, WandsMod.WandKeys.UNDO);
            test.assertTrue(cells.stream().allMatch(cell -> level.getBlockState(cell) == wall)
                            && level.getBlockState(older).is(Blocks.GOLD_BLOCK),
                    "First undo should restore the repainted wall and keep the older wand edit");
            press(player, WandsMod.WandKeys.UNDO);
            test.assertTrue(level.getBlockState(older).is(Blocks.STONE),
                    "Second undo should restore the older wand operation in order");
            test.succeed();
        } finally {
            for (int x = 0; x < 8; x++) {
                for (int y = 0; y < 6; y++) level.setBlockAndUpdate(first.east(x).above(y), Blocks.AIR.defaultBlockState());
            }
            level.setBlockAndUpdate(older, Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintHistoryReloadRestoresEachMixAndLastScrolledIntensity(GameTestHelper test) {
        var level = test.getLevel();
        var player = painter(test);
        var wand = PlayerWand.get(player);
        var brush = player.getMainHandItem();
        var a = test.absolutePos(new BlockPos(1, 142, 4));
        var b = a.above(6);
        var mixA = new BrushMix(Blocks.BRICKS, Blocks.GRANITE, Blocks.TERRACOTTA, 1, 2, 431, BrushMix.Pattern.VERTICAL);
        var mixB = new BrushMix(Blocks.TUFF, Blocks.CALCITE, Blocks.ANDESITE, 2, 1, 37, BrushMix.Pattern.RANDOM);
        try {
            for (int x = 0; x < 9; x++) {
                for (int y = 0; y < 4; y++) level.setBlockAndUpdate(a.offset(x, y, 0), Blocks.STONE_BRICKS.defaultBlockState());
                for (int y = 0; y < 8; y++) level.setBlockAndUpdate(b.offset(x, y, 0), Blocks.COBBLESTONE.defaultBlockState());
            }
            PaintService.saveMix(player, mixB, 95, true);
            aim(player, a);
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            assertOriginalPatches(test, player, 36, 20);
            PaintService.saveMix(player, mixA, 70, true);
            press(player, WandsMod.WandKeys.PAINT_INTENSITY_DOWN);
            var applied = PaintService.plan(player, wand.paintLock);
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(!applied.isEmpty() && applied.entrySet().stream()
                            .allMatch(e -> level.getBlockState(e.getKey()) == e.getValue()),
                    "The first wall must receive the scrolled custom gradient");

            aim(player, b);
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            assertOriginalPatches(test, player, 72, 15);
            PaintService.saveMix(player, mixB, 35, false);
            press(player, WandsMod.WandKeys.PAINT_INTENSITY_UP);
            press(player, WandsMod.WandKeys.PAINT_INTENSITY_UP);
            var previewB = PaintService.plan(player, wand.paintLock);
            press(player, WandsMod.WandKeys.PAINT_CANCEL);

            // Reload only persisted player data, without asking the in-memory history to save again.
            wand.paintMemory = PaintMemory.load(wand.player_data.copy());
            test.assertTrue(wand.paintMemory.size() == 2, "Both wall settings should be persisted without a third scan");
            aim(player, a);
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            test.assertTrue(wand.paintLock != null && wand.paintLock.cells().size() == 36
                            && mixA.equals(BrushMix.read(brush)) && PaintService.darker(brush)
                            && PaintStyle.TEXTURE.amount(brush, wand.paintLock) == 65,
                    "Wall A must recall its darker gradient and the last scroll before confirming");
            press(player, WandsMod.WandKeys.PAINT_CANCEL);
            aim(player, b);
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            test.assertTrue(wand.paintLock != null && wand.paintLock.cells().size() == 72
                            && mixB.equals(BrushMix.read(brush)) && !PaintService.darker(brush)
                            && PaintStyle.TEXTURE.amount(brush, wand.paintLock) == 45
                            && !previewB.isEmpty() && PaintService.plan(player, wand.paintLock).equals(previewB),
                    "Wall B must recover the Random preview and both scroll steps even after canceling");
            press(player, WandsMod.WandKeys.PAINT_CANCEL);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            assertOriginalPatches(test, player, 72, 15);
            test.succeed();
        } finally {
            for (int x = 0; x < 9; x++) {
                for (int y = 0; y < 4; y++) level.setBlockAndUpdate(a.offset(x, y, 0), Blocks.AIR.defaultBlockState());
                for (int y = 0; y < 8; y++) level.setBlockAndUpdate(b.offset(x, y, 0), Blocks.AIR.defaultBlockState());
            }
            PlayerWand.remove_player(player);
        }
    }

    private static void assertOriginalPatches(GameTestHelper test, ServerPlayer player, int cells, int amount) {
        var lock = PlayerWand.get(player).paintLock;
        var brush = player.getMainHandItem();
        test.assertTrue(lock != null && lock.cells().size() == cells, "Expected a fresh " + cells + "-cell wall");
        var mix = PaintService.preview(player, lock, null, brush).mix();
        test.assertTrue(PaintService.automatic(player, brush, lock) && PaintStyle.current(brush) == PaintStyle.TEXTURE
                        && mix != null && mix.main() == lock.anchorState().getBlock() && mix.pattern() == BrushMix.Pattern.PATCHES
                        && mix.look() == 0 && mix.detail() == 0 && mix.seed() == 0 && !PaintService.darker(brush)
                        && PaintStyle.TEXTURE.amount(brush, lock) == amount,
                "The fresh wall should start with automatic Original Patches at " + amount + "%");
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintHistoryRecallsWallABAMixedBlocksShiftFreshAndMultiWallUndo(GameTestHelper test) {
        var level = test.getLevel();
        var player = painter(test);
        var wand = PlayerWand.get(player);
        BlockPos wallABase = test.absolutePos(new BlockPos(1, 190, 4));
        BlockPos wallBBase = wallABase.east(6);
        BlockPos floorCBase = wallABase.south(4);
        BlockPos wallANeighbor = wallABase.east(4);
        var wallA = new ArrayList<BlockPos>();
        var wallB = new ArrayList<BlockPos>();
        var floorC = new ArrayList<BlockPos>();
        for (int x = 0; x < 4; x++) {
            for (int y = 0; y < 2; y++) {
                wallA.add(wallABase.east(x).above(y));
                wallB.add(wallBBase.east(x).above(y));
            }
        }
        for (int x = 0; x < 2; x++) {
            for (int z = 0; z < 2; z++) {
                floorC.add(floorCBase.east(x).south(z));
            }
        }
        try {
            wallA.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE_BRICKS.defaultBlockState()));
            wallB.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.COBBLESTONE.defaultBlockState()));
            floorC.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.OAK_PLANKS.defaultBlockState()));

            // Paint Wall A into mixed oak and spruce logs.
            aim(player, wallABase);
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            mixedBlocks(player, Blocks.OAK_LOG, Blocks.SPRUCE_LOG);
            test.assertTrue(wand.paintLock != null && Set.copyOf(wand.paintLock.cells()).equals(Set.copyOf(wallA)),
                    "Plain right-click on an unremembered Wall A should fall back to a fresh scan");
            var planA = PaintService.plan(player, wand.paintLock);
            test.assertTrue(planA.size() == wallA.size()
                            && planA.values().stream().anyMatch(s -> s.is(Blocks.OAK_LOG))
                            && planA.values().stream().anyMatch(s -> s.is(Blocks.SPRUCE_LOG)),
                    "Wall A should paint into mixed log blocks");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(PaintService.memory(wand).size() == 1, "Wall A should occupy one history slot");

            // Paint Wall B into mixed andesite and diorite.
            aim(player, wallBBase);
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            mixedBlocks(player, Blocks.ANDESITE, Blocks.DIORITE);
            test.assertTrue(wand.paintLock != null && Set.copyOf(wand.paintLock.cells()).equals(Set.copyOf(wallB)),
                    "Wall B should lock via plain right-click");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(PaintService.memory(wand).size() == 2, "Wall B should add a second history slot");

            // Paint Floor C (UP face) to cover other supported planes.
            player.setPos(floorCBase.getX() + 0.5, floorCBase.getY() + 3.0, floorCBase.getZ() + 0.5);
            player.setXRot(90);
            player.setYRot(0);
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            solidMix(player, Blocks.BIRCH_PLANKS);
            test.assertTrue(wand.paintLock != null && wand.paintLock.face() == Direction.UP
                            && Set.copyOf(wand.paintLock.cells()).equals(Set.copyOf(floorC)),
                    "Floor C should lock on the UP plane");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(PaintService.memory(wand).size() == 3, "Floor C should add a third history slot");

            // Return to Wall A (mixed blocks) and plain right-click: must recall all 8 cells and promote Wall A to index 0.
            aim(player, wallA.get(wallA.size() - 1));
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            solidMix(player, Blocks.DEEPSLATE_BRICKS);
            test.assertTrue(wand.paintLock != null && Set.copyOf(wand.paintLock.cells()).equals(Set.copyOf(wallA)),
                    "Returning to mixed Wall A should recall all 8 remembered cells");
            test.assertTrue(Set.copyOf(PaintService.memory(wand).entries().get(0).selection().cells()).equals(Set.copyOf(wallA)),
                    "Recalling Wall A must promote it to most recent");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(wallA.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.DEEPSLATE_BRICKS))
                            && PaintService.memory(wand).size() == 3,
                    "Retouching Wall A must paint all 8 cells and update the existing slot without consuming another");

            // Undo Wall A's repaint, Floor C, and Wall B; verify non-most-recent Wall B was reconciled by undo.
            press(player, WandsMod.WandKeys.UNDO);
            press(player, WandsMod.WandKeys.UNDO);
            press(player, WandsMod.WandKeys.UNDO);
            test.assertTrue(wallB.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.COBBLESTONE))
                            && floorC.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.OAK_PLANKS)),
                    "Three undos should restore Wall A's repaint, Floor C, and Wall B");
            aim(player, wallBBase);
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            test.assertTrue(wand.paintLock != null && Set.copyOf(wand.paintLock.cells()).equals(Set.copyOf(wallB))
                            && PaintService.plan(player, wand.paintLock).size() == wallB.size(),
                    "Undo reconciliation must update non-most-recent Wall B so all 8 restored cells are eligible again");
            press(player, WandsMod.WandKeys.PAINT_CANCEL);

            // Shift+right-click (PAINT_SELECT) always does a fresh scan and does not auto-merge with old Wall A.
            level.setBlockAndUpdate(wallABase, Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
            level.setBlockAndUpdate(wallABase.east(), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            level.setBlockAndUpdate(wallABase.east(2), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            level.setBlockAndUpdate(wallABase.east(3), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            level.setBlockAndUpdate(wallANeighbor, Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            aim(player, wallABase.east(3));
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var freshCells = Set.of(wallABase.east(), wallABase.east(2), wallABase.east(3), wallANeighbor);
            test.assertTrue(wand.paintLock != null && Set.copyOf(wand.paintLock.cells()).equals(freshCells)
                            && PaintService.memory(wand).size() == 4,
                    "Fresh scan should capture only the connected deepslate bricks without auto-merging old Wall A");
            press(player, WandsMod.WandKeys.PAINT_CANCEL);

            // Overlapping ownership: newest matching footprint wins at shared cell, older footprint wins at exclusive cell.
            aim(player, wallABase.east(2));
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            test.assertTrue(wand.paintLock != null && Set.copyOf(wand.paintLock.cells()).equals(freshCells),
                    "Newest matching footprint must win overlapping cell ownership");
            press(player, WandsMod.WandKeys.PAINT_CANCEL);
            aim(player, wallABase);
            press(player, WandsMod.WandKeys.PAINT_RECALL);
            test.assertTrue(wand.paintLock != null && Set.copyOf(wand.paintLock.cells()).equals(Set.copyOf(wallA)),
                    "Exclusive cell of older Wall A must still recall old Wall A");
            press(player, WandsMod.WandKeys.PAINT_CANCEL);
            test.succeed();
        } finally {
            wallA.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
            wallB.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
            floorC.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
            level.setBlockAndUpdate(wallANeighbor, Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintHistoryEnforces100CapDeduplicationDimensionsAndPersistenceMigration(GameTestHelper test) {
        var player = painter(test);
        var wand = PlayerWand.get(player);
        try {
            // 1. Legacy LastPaintArea migration.
            BlockPos legacyPos = new BlockPos(10, 70, 10);
            var legacySelection = new PaintSelection(legacyPos, legacyPos.east(), Direction.NORTH,
                    Blocks.STONE_BRICKS, List.of(legacyPos, legacyPos.east()), false,
                    Set.of(Blocks.STONE_BRICKS), Map.of(), true, Blocks.STONE_BRICKS.defaultBlockState(), Map.of());
            CompoundTag legacyWrapper = new CompoundTag();
            legacyWrapper.putString("Dimension", "minecraft:overworld");
            legacyWrapper.put("Selection", legacySelection.encode());
            CompoundTag playerData = new CompoundTag();
            playerData.put(PaintService.MEMORY_DATA_KEY, legacyWrapper);
            wand.player_data = playerData;
            wand.paintMemory = null;

            PaintMemory migrated = PaintService.memory(wand);
            test.assertTrue(migrated.size() == 1
                            && migrated.find("minecraft:overworld", Direction.NORTH, legacyPos, null, true, Integer.MAX_VALUE) != null
                            && playerData.contains(PaintService.MEMORY_HISTORY_KEY)
                            && !playerData.contains(PaintService.MEMORY_DATA_KEY),
                    "Legacy LastPaintArea must migrate cleanly to PaintAreaHistory and remove the old key");

            // 2. 100-cap eviction, LRU promotion, deduplication, and dimension/plane scoping.
            PaintMemory memory = new PaintMemory();
            List<BlockPos> anchors = new ArrayList<>();
            for (int i = 0; i < PaintMemory.MAX_ENTRIES; i++) {
                BlockPos pos = new BlockPos(i * 4, 80, 0);
                anchors.add(pos);
                String dim = (i % 2 == 0) ? "minecraft:overworld" : "minecraft:the_nether";
                Direction face = (i % 3 == 0) ? Direction.UP : Direction.NORTH;
                var sel = new PaintSelection(pos, pos, face, Blocks.STONE, List.of(pos), false,
                        Set.of(Blocks.STONE), Map.of(), true, Blocks.STONE.defaultBlockState(), Map.of());
                memory.record(dim, sel);
            }
            test.assertTrue(memory.size() == PaintMemory.MAX_ENTRIES, "History should hold 100 distinct entries");

            // Retouch entry 50 (same footprint): must update and promote to index 0 without consuming another slot.
            BlockPos pos50 = anchors.get(50);
            var updated50 = new PaintSelection(pos50, pos50, Direction.NORTH, Blocks.STONE, List.of(pos50), false,
                    Set.of(Blocks.STONE, Blocks.ANDESITE), Map.of(pos50, Blocks.ANDESITE), true,
                    Blocks.STONE.defaultBlockState(), Map.of());
            memory.record("minecraft:overworld", updated50);
            test.assertTrue(memory.size() == PaintMemory.MAX_ENTRIES
                            && memory.entries().get(0).selection().anchor().equals(pos50)
                            && memory.entries().get(0).selection().original(pos50) == Blocks.ANDESITE,
                    "Retouching the same footprint must update in place and move it to index 0");

            // Recall oldest entry 0 (overworld, UP): promotes it to index 0 so entry 1 (nether, NORTH) becomes oldest.
            BlockPos pos0 = anchors.get(0);
            var recall0 = memory.recall("minecraft:overworld", Direction.UP, pos0, null, true, Integer.MAX_VALUE);
            test.assertTrue(recall0 != null && recall0.promoted()
                            && memory.entries().get(0).selection().anchor().equals(pos0),
                    "Recalling the oldest entry must promote it to most recent");

            // Dimension isolation: overworld lookup must not match nether entry 1.
            BlockPos pos1 = anchors.get(1);
            test.assertTrue(memory.find("minecraft:overworld", Direction.NORTH, pos1, null, true, Integer.MAX_VALUE) == null
                            && memory.find("minecraft:the_nether", Direction.NORTH, pos1, null, true, Integer.MAX_VALUE) != null,
                    "Dimension lookup must remain strictly scoped to the entry's dimension");

            // Adding a 101st distinct entry evicts entry 1 (least recently used), retaining recalled entry 0.
            BlockPos pos100 = new BlockPos(999, 80, 0);
            var sel100 = new PaintSelection(pos100, pos100, Direction.NORTH, Blocks.BRICKS, List.of(pos100), false,
                    Set.of(Blocks.BRICKS), Map.of(), true, Blocks.BRICKS.defaultBlockState(), Map.of());
            memory.record("minecraft:overworld", sel100);
            test.assertTrue(memory.size() == PaintMemory.MAX_ENTRIES
                            && memory.find("minecraft:the_nether", Direction.NORTH, pos1, null, true, Integer.MAX_VALUE) == null
                            && memory.find("minecraft:overworld", Direction.UP, pos0, null, true, Integer.MAX_VALUE) != null
                            && memory.find("minecraft:overworld", Direction.NORTH, pos100, null, true, Integer.MAX_VALUE) != null,
                    "101st distinct entry must evict the least recently used slot while retaining recalled entries");

            // 3. Persistence round-trip across reconnect/world reload.
            CompoundTag saved = new CompoundTag();
            memory.save(saved);
            PaintMemory reloaded = PaintMemory.load(saved);
            test.assertTrue(reloaded.size() == PaintMemory.MAX_ENTRIES
                            && reloaded.entries().get(0).selection().anchor().equals(pos100)
                            && reloaded.find("minecraft:overworld", Direction.UP, pos0, null, true, Integer.MAX_VALUE) != null
                            && reloaded.find("minecraft:the_nether", Direction.NORTH, pos1, null, true, Integer.MAX_VALUE) == null
                            && reloaded.find("minecraft:the_nether", Direction.UP, anchors.get(3), null, true, Integer.MAX_VALUE) != null,
                    "Persisted 100-entry history must survive save/load with order and dimensions intact");

            // 4. Per-wall oversized guard preserves ordinary surfaces on save without persisting huge walls.
            PaintMemory guarded = new PaintMemory();
            BlockPos ordinaryPos = new BlockPos(5, 65, 5);
            var ordinary = new PaintSelection(ordinaryPos, ordinaryPos, Direction.NORTH, Blocks.STONE, List.of(ordinaryPos), false,
                    Set.of(Blocks.STONE), Map.of(), true, Blocks.STONE.defaultBlockState(), Map.of());
            guarded.record("minecraft:overworld", ordinary);
            var hugeCells = new ArrayList<BlockPos>(PaintMemory.MAX_SAVED_WALL_CELLS + 1);
            for (int i = 0; i <= PaintMemory.MAX_SAVED_WALL_CELLS; i++) {
                hugeCells.add(new BlockPos(i & 255, 64 + (i >> 8), 20));
            }
            var huge = new PaintSelection(hugeCells.get(0), hugeCells.get(hugeCells.size() - 1), Direction.NORTH,
                    Blocks.STONE, hugeCells, false, Set.of(Blocks.STONE), Map.of(), true,
                    Blocks.STONE.defaultBlockState(), Map.of());
            guarded.record("minecraft:overworld", huge);
            test.assertTrue(guarded.size() == 2, "Huge Creative selection must remain usable in-session alongside ordinary walls");
            CompoundTag guardedTag = new CompoundTag();
            guarded.save(guardedTag);
            PaintMemory reloadedGuarded = PaintMemory.load(guardedTag);
            test.assertTrue(reloadedGuarded.size() == 1
                            && reloadedGuarded.find("minecraft:overworld", Direction.NORTH, ordinaryPos, null, true, Integer.MAX_VALUE) != null,
                    "Per-wall persistence guard must skip oversized walls while preserving ordinary remembered surfaces");

            // 5. Multi-entry undo reconciliation updates all overlapping remembered entries without scrambling order.
            PaintMemory overlap = new PaintMemory();
            BlockPos p0 = new BlockPos(0, 64, 0), p1 = new BlockPos(1, 64, 0), p2 = new BlockPos(2, 64, 0);
            var entryA = new PaintSelection(p0, p1, Direction.NORTH, Blocks.STONE, List.of(p0, p1), false,
                    Set.of(Blocks.STONE), Map.of(), true, Blocks.STONE.defaultBlockState(), Map.of());
            var entryB = new PaintSelection(p1, p2, Direction.NORTH, Blocks.STONE, List.of(p1, p2), false,
                    Set.of(Blocks.STONE), Map.of(), true, Blocks.STONE.defaultBlockState(), Map.of());
            overlap.record("minecraft:overworld", entryA);
            overlap.record("minecraft:overworld", entryB);
            boolean reconciled = overlap.reconcile("minecraft:overworld", Map.of(
                    p0, Blocks.GRANITE.defaultBlockState(),
                    p1, Blocks.DIORITE.defaultBlockState(),
                    p2, Blocks.ANDESITE.defaultBlockState()));
            test.assertTrue(reconciled
                            && overlap.entries().get(0).selection().anchor().equals(p1)
                            && overlap.entries().get(0).selection().original(p1) == Blocks.DIORITE
                            && overlap.entries().get(0).selection().original(p2) == Blocks.ANDESITE
                            && overlap.entries().get(1).selection().anchor().equals(p0)
                            && overlap.entries().get(1).selection().original(p0) == Blocks.GRANITE
                            && overlap.entries().get(1).selection().original(p1) == Blocks.DIORITE,
                    "History reconciliation must update all affected remembered footprints while preserving recency order");
            test.succeed();
        } finally {
            PlayerWand.remove_player(player);
        }
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", id)));
    }

    private static void solidMix(ServerPlayer player, Block block) {
        mixedBlocks(player, block, block);
    }

    private static void mixedBlocks(ServerPlayer player, Block main, Block variation) {
        PaintService.saveMix(player, new BrushMix(main, variation, variation, 1, 2, 0, BrushMix.Pattern.RANDOM), 100);
    }

    private static void aim(ServerPlayer player, BlockPos cell) {
        player.setPos(cell.getX() + 0.5, cell.getY() - 1, cell.getZ() - 2.5);
        Vec3 delta = Vec3.atCenterOf(cell).subtract(player.getEyePosition());
        player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        player.setXRot((float) Math.toDegrees(Math.atan2(-delta.y, Math.hypot(delta.x, delta.z))));
    }

    private static void press(ServerPlayer player, WandsMod.WandKeys key) {
        WandsMod.process_keys(player, key.ordinal(), false, false);
    }
}
