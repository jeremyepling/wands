package net.nicguzzo.wands.wand;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.paint.ArchitecturalEffects;
import net.nicguzzo.wands.paint.PaintSelection;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.paint.PaintStyle;

import java.util.Arrays;
import java.util.List;

public class PaintbrushSelectionGameTests implements FabricGameTest {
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
            var palette = item("palette");
            swatch(level, palette, new ItemStack(Items.COBBLESTONE));
            player.setItemInHand(InteractionHand.OFF_HAND, palette);
            aim(player, first);
            for (int i = 0; i < 14; i++) press(player, WandsMod.WandKeys.PAINT_INTENSITY_UP);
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
                    "The palette swatch should connect the wall up to the beam and sync its original material");

            // Even another accepted material represents a subsequent edit at this exact position.
            level.setBlockAndUpdate(middle, Blocks.STONE_BRICKS.defaultBlockState());
            swatch(level, palette, new ItemStack(Items.ANDESITE));
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(level.getBlockState(first).is(Blocks.ANDESITE)
                            && level.getBlockState(first.east(2)).is(Blocks.ANDESITE)
                            && level.getBlockState(middle).is(Blocks.STONE_BRICKS)
                            && level.getBlockState(beam) == beamState && level.getBlockState(far).is(Blocks.STONE_BRICKS),
                    "The new palette should paint the still-valid frozen cells and preserve the edit and beam");

            aim(player, middle);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            test.assertTrue(wand.paintLock.cells().size() == 3 && wand.paintLock.cells().contains(first)
                            && wand.paintLock.original(first) == Blocks.ANDESITE,
                    "A later pass should recognize earlier painted swatches and still stop at the beam");
            press(player, WandsMod.WandKeys.PAINT_MODE);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            test.assertTrue(wand.paintCorner != null, "Expected a first corner for the new rectangle");
            swatch(level, palette, new ItemStack(Items.OAK_LOG));
            aim(player, far);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            test.assertTrue(wand.paintLock.cells().size() == 3 && wand.paintLock.cells().contains(first.east(2))
                            && !wand.paintLock.cells().contains(beam),
                    "The rectangle should keep the first corner's andesite filter even after the palette changes");
            test.succeed();
        } finally {
            for (int x = 0; x <= 4; x++) level.setBlockAndUpdate(first.east(x), Blocks.AIR.defaultBlockState());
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
            var palette = item("palette");
            swatch(level, palette, new ItemStack(Items.POLISHED_DEEPSLATE));
            player.setItemInHand(InteractionHand.OFF_HAND, palette);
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
    public void paintShadowUsesFiveManuallyOrderedSurvivalPalettes(GameTestHelper test) {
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
                for (int i = 0; i < 3; i++) press(player, WandsMod.WandKeys.PAINT_DISTRIBUTION);
                press(player, WandsMod.WandKeys.PAINT_INTENSITY_DOWN);
                for (int i = 0; i < 5; i++) press(player, WandsMod.WandKeys.PAINT_STRENGTH_UP);
                test.assertTrue(PaintStyle.current(player, brush) == PaintStyle.SHADOW && PaintStyle.SHADOW.reach(brush) == 2
                                && PaintStyle.SHADOW.strength(brush) == 100,
                        family.name() + " should start with a two-block, full-strength Shadow");
                press(player, WandsMod.WandKeys.PAINT_SELECT);
                var lock = PlayerWand.get(player).paintLock;
                test.assertTrue(lock != null && lock.cells().size() == 6 && PaintService.plan(player, lock).size() == 4,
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

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", id)));
    }

    private static void swatch(ServerLevel level, ItemStack palette, ItemStack swatch) {
        var container = new SimpleContainer(54);
        container.setItem(0, swatch);
        PaletteItem.setInventory(palette, container, level);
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
