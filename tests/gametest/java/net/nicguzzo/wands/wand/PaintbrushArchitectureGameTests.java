package net.nicguzzo.wands.wand;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.paint.ArchitecturalEffects;
import net.nicguzzo.wands.paint.PaintSelection;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.paint.PaintStyle;

public class PaintbrushArchitectureGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void paintArchitectureUsesPartialProjectionsAndReach(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos cell = test.absolutePos(new BlockPos(2, 38, 6));
        BlockPos lip = cell.north().above(2);
        BlockPos beside = cell.east(2);
        level.getChunkAt(cell.north(4));
        try {
            wall(level, cell, 3, 3);
            var selection = PaintSelection.surface(level, PaintSelection.corner(level, cell, Direction.NORTH), 25);
            test.assertTrue(effect(level, selection, cell, PaintStyle.SHADOW, 3) == 0,
                    "Flat source face has no recessed shadow without a projection");
            level.setBlockAndUpdate(lip, Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
            test.assertTrue(effect(level, selection, cell, PaintStyle.SHADOW, 1) == 0
                            && effect(level, selection, cell, PaintStyle.SHADOW, 4) > 0,
                    "A projecting top slab should shade the exposed wall only within the chosen reach");
            test.assertTrue(effect(level, selection, beside, PaintStyle.SHADOW, 4) == 0,
                    "The bare neighboring wall column should not inherit shade from the sill");

            level.setBlockAndUpdate(lip, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
            var analysis = ArchitecturalEffects.analyze(level, selection, PaintStyle.SHADOW, 4);
            test.assertTrue(analysis.influence(cell) > 0 && analysis.matches(level, selection, PaintStyle.SHADOW, 4),
                    "A projecting stair collision shape should cast a shadow");
            set(level, lip, Blocks.AIR);
            test.assertTrue(!analysis.matches(level, selection, PaintStyle.SHADOW, 4)
                            && effect(level, selection, cell, PaintStyle.SHADOW, 4) == 0,
                    "Removing a projection should invalidate the shadow result");
            test.succeed();
        } finally {
            eraseWall(level, cell, 3, 3);
            set(level, lip, Blocks.AIR);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintArchitectureRunoffFollowsEdgesWithoutCrossingAnOpening(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos base = test.absolutePos(new BlockPos(2, 39, 5));
        BlockPos lip = base.north().above(4);
        BlockPos wet = base.above(1);
        BlockPos opening = base.above(2);
        level.getChunkAt(base.north(4));
        try {
            wall(level, base, 3, 5);
            set(level, lip, Blocks.SPRUCE_PLANKS);
            var selection = PaintSelection.surface(level, PaintSelection.corner(level, wet, Direction.NORTH), 25);
            test.assertTrue(effect(level, selection, wet, PaintStyle.RUNOFF, 5) > 0,
                    "Runoff should travel down an exposed column below the projecting end");
            set(level, opening, Blocks.AIR);
            test.assertTrue(effect(level, selection, wet, PaintStyle.RUNOFF, 5) == 0,
                    "Runoff must not cross the new opening in the source column");
            test.assertTrue(effect(level, selection, opening.above(), PaintStyle.RUNOFF, 5) > 0,
                    "The remaining source above the new opening should still receive runoff");
            test.succeed();
        } finally {
            eraseWall(level, base, 3, 5);
            set(level, lip, Blocks.AIR);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintArchitectureGroundFollowsTerrainAndRejectsThinPlatforms(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos cell = test.absolutePos(new BlockPos(2, 41, 5));
        BlockPos floating = cell.east(6);
        level.getChunkAt(cell.north(4));
        level.getChunkAt(floating.north(4));
        try {
            wall(level, cell, 3, 5);
            wall(level, floating, 3, 5);
            var selection = PaintSelection.surface(level, PaintSelection.corner(level, cell, Direction.NORTH), 25);
            var floatingSelection = PaintSelection.surface(level, PaintSelection.corner(level, floating, Direction.NORTH), 25);
            for (int z = 1; z <= 3; z++) {
                BlockPos grass = cell.north(z).below(z == 1 ? 1 : 2);
                set(level, grass, Blocks.GRASS_BLOCK);
                set(level, grass.below(), Blocks.DIRT);
                set(level, grass.below(2), Blocks.DIRT);
                set(level, floating.north(z).below(), Blocks.STONE);
            }
            test.assertTrue(effect(level, selection, cell, PaintStyle.GROUND, 3) > 0
                            && effect(level, selection, cell.above(4), PaintStyle.GROUND, 3) == 0,
                    "Ground should affect the foot of a supported one-block terrain slope and fade above reach");
            test.assertTrue(effect(level, floatingSelection, floating, PaintStyle.GROUND, 3) == 0,
                    "An elevated stone platform without supporting terrain cannot seed Ground");
            for (var style : new PaintStyle[]{PaintStyle.SHADOW, PaintStyle.RUNOFF, PaintStyle.GROUND}) {
                test.assertTrue(effect(level, floatingSelection, floating.above(2), style, 3) == 0,
                        "Flat floating wall should have no " + style + " influence");
            }
            test.succeed();
        } finally {
            eraseWall(level, cell, 3, 5);
            eraseWall(level, floating, 3, 5);
            for (int z = 1; z <= 3; z++) {
                for (int y = 1; y <= 4; y++) set(level, cell.north(z).below(y), Blocks.AIR);
                set(level, floating.north(z).below(), Blocks.AIR);
            }
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintArchitectureRefreshesAnEditedLockedPreviewBeforeSpending(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos first = test.absolutePos(new BlockPos(1, 42, 5));
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.SURVIVAL);
        var brush = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "paintbrush"));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(brush));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.POLISHED_DEEPSLATE, 64));
        player.getInventory().setItem(3, new ItemStack(Items.IRON_PICKAXE));
        player.giveExperiencePoints(100);
        try {
            wall(level, first, 12, 5);
            BlockPos anchor = first.east(5).above(2);
            player.setPos(anchor.getX() + 0.5, anchor.getY() - 1, anchor.getZ() - 2.5);
            Vec3 delta = Vec3.atCenterOf(anchor).subtract(player.getEyePosition());
            player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            player.setXRot((float) Math.toDegrees(Math.atan2(-delta.y, Math.hypot(delta.x, delta.z))));
            for (int i = 0; i < 3; i++) {
                WandsMod.process_keys(player, WandsMod.WandKeys.PAINT_ADVANCED_NEXT.ordinal(), false, false);
            }
            test.assertTrue(PaintStyle.current(player, player.getMainHandItem()) == PaintStyle.SHADOW,
                    "Three normal distribution increments should select Shadow from a fresh brush");
            WandsMod.process_keys(player, WandsMod.WandKeys.PAINT_SELECT.ordinal(), false, false);
            var wand = PlayerWand.get(player);
            test.assertTrue(wand.paintLock != null && wand.paintExpected.isEmpty(),
                    "A flat wall can be locked but does not begin with a Shadow plan");

            for (int x = 0; x < 12; x++) set(level, first.offset(x, 5, -1), Blocks.SPRUCE_PLANKS);
            var changed = PaintService.plan(player, wand.paintLock);
            test.assertFalse(changed.isEmpty(), "Adding an eave should make a nonempty refreshed Shadow");
            WandsMod.process_keys(player, WandsMod.WandKeys.PAINT_CONFIRM.ordinal(), false, false);
            test.assertTrue(wand.paintLock != null && wand.paintExpected.equals(changed)
                            && player.getOffhandItem().getCount() == 64
                            && player.getInventory().getItem(3).getDamageValue() == 0,
                    "An environmental edit must refresh and keep the lock without spending material or tool durability");
            test.assertTrue(changed.keySet().stream().allMatch(p -> level.getBlockState(p).is(Blocks.STONE_BRICKS)),
                    "The first confirmation after the edit must leave every changed cell untouched");
            WandsMod.process_keys(player, WandsMod.WandKeys.PAINT_CONFIRM.ordinal(), false, false);
            test.assertTrue(wand.paintLock == null && player.getOffhandItem().getCount() == 64 - changed.size()
                            && changed.entrySet().stream().allMatch(e -> level.getBlockState(e.getKey()) == e.getValue()),
                    "A second confirmation must apply and debit exactly the re-previewed Shadow");
            test.succeed();
        } finally {
            eraseWall(level, first, 12, 5);
            for (int x = 0; x < 12; x++) set(level, first.offset(x, 5, -1), Blocks.AIR);
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintMatchPaletteFreezesTheOriginalMaterialAtEachCell(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos first = test.absolutePos(new BlockPos(1, 43, 5));
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.CREATIVE);
        var brush = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "paintbrush"));
        var paletteItem = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "palette"));
        ItemStack palette = new ItemStack(paletteItem);
        var tones = java.util.List.of(Blocks.POLISHED_DEEPSLATE, Blocks.STONE_BRICKS, Blocks.SMOOTH_STONE);
        var slots = new SimpleContainer(tones.size());
        for (int i = 0; i < tones.size(); i++) slots.setItem(i, new ItemStack(tones.get(i).asItem()));
        PaletteItem.setInventory(palette, slots, level);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(brush));
        player.setItemInHand(InteractionHand.OFF_HAND, palette);
        try {
            wall(level, first, 6, 4);
            for (int x = 3; x < 6; x++) {
                for (int y = 0; y < 4; y++) set(level, first.offset(x, y, 0), Blocks.SMOOTH_STONE);
            }
            BlockPos anchor = first.east().above();
            player.setPos(anchor.getX() + 0.5, anchor.getY() - 1, anchor.getZ() - 2.5);
            Vec3 delta = Vec3.atCenterOf(anchor).subtract(player.getEyePosition());
            player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            player.setXRot((float) Math.toDegrees(Math.atan2(-delta.y, Math.hypot(delta.x, delta.z))));
            WandsMod.process_keys(player, WandsMod.WandKeys.PAINT_MATCH.ordinal(), false, false);
            test.assertTrue(PaintService.matchPalette(player.getMainHandItem()), "Match Palette should be active");
            for (int i = 0; i < 16; i++) WandsMod.process_keys(player, WandsMod.WandKeys.PAINT_INTENSITY_UP.ordinal(), false, false);
            WandsMod.process_keys(player, WandsMod.WandKeys.PAINT_SELECT.ordinal(), false, false);
            var locked = PlayerWand.get(player).paintLock;
            test.assertTrue(locked != null && locked.cells().size() == 24 && locked.sources().size() == 3,
                    "Match Palette should take both adjoining palette materials as one surface");
            var originalPlan = PaintService.plan(player, locked);
            var candidate = originalPlan.entrySet().stream().filter(entry -> !entry.getKey().equals(anchor))
                    .findFirst().orElseThrow();
            BlockPos stale = candidate.getKey();
            Block original = level.getBlockState(stale).getBlock();
            Block edited = tones.stream().filter(tone -> tone != original && !candidate.getValue().is(tone))
                    .findFirst().orElseThrow();
            test.assertTrue(locked.original(stale) == original, "Lock must remember the original block identity");
            set(level, stale, edited);
            var cleanedPlan = PaintService.plan(player, locked);
            test.assertTrue(!cleanedPlan.containsKey(stale) && cleanedPlan.size() == originalPlan.size() - 1,
                    "A different permitted swatch is still a stale cell, with the other cells still paintable");
            WandsMod.process_keys(player, WandsMod.WandKeys.PAINT_CONFIRM.ordinal(), false, false);
            test.assertTrue(level.getBlockState(stale).is(edited)
                            && cleanedPlan.entrySet().stream().allMatch(entry -> level.getBlockState(entry.getKey()) == entry.getValue()),
                    "Commit should preserve the post-lock palette edit and apply the remaining plan");
            test.succeed();
        } finally {
            eraseWall(level, first, 6, 4);
            PlayerWand.remove_player(player);
        }
    }

    private static double effect(ServerLevel level, PaintSelection selection, BlockPos cell, PaintStyle style, int reach) {
        return ArchitecturalEffects.influence(level, selection, cell, style, reach);
    }

    private static void wall(ServerLevel level, BlockPos first, int width, int height) {
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) set(level, first.offset(x, y, 0), Blocks.STONE_BRICKS);
        }
    }

    private static void eraseWall(ServerLevel level, BlockPos first, int width, int height) {
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) set(level, first.offset(x, y, 0), Blocks.AIR);
        }
    }

    private static void set(ServerLevel level, BlockPos pos, Block block) {
        level.setBlockAndUpdate(pos, block.defaultBlockState());
    }
}
