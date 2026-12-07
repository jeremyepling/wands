package net.nicguzzo.wands.wand;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.WandsMod.WandKeys;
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
    public void groundGrowthAttachesOutsideTheWallAndSpendsOnlySuccessfulSurvivalPlacements(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.SURVIVAL);
        player.giveExperiencePoints(100);
        var brush = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "paintbrush")));
        player.setItemInHand(InteractionHand.MAIN_HAND, brush);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.POLISHED_DEEPSLATE, 64));
        var namedLichen = new ItemStack(Items.GLOW_LICHEN);
        namedLichen.set(DataComponents.CUSTOM_NAME, Component.literal("Workshop growth stock"));
        int protectedSlot = 6;
        int supplySlot = 7;
        player.getInventory().setItem(protectedSlot, namedLichen);
        player.getInventory().setItem(supplySlot, new ItemStack(Items.GLOW_LICHEN, 2));
        BlockPos first = test.absolutePos(new BlockPos(1, 168, 5));
        BlockPos anchor = first.east(6).above();
        BlockPos occupied = first.north();
        BlockPos alreadyGrowing = first.east().north();
        var attached = MultifaceBlock.getFaceProperty(Direction.SOUTH);
        var existingLichen = Blocks.GLOW_LICHEN.defaultBlockState().setValue(attached, true);
        var wand = PlayerWand.get(player);
        try {
            for (int x = -1; x <= 12; x++) level.getChunkAt(first.east(x).north(4));
            wall(level, first, 12, 4);
            for (int x = 0; x < 12; x++) {
                for (int depth = 1; depth <= 3; depth++) {
                    var grass = first.east(x).north(depth).below();
                    set(level, grass.below(), Blocks.DIRT);
                    set(level, grass, Blocks.GRASS_BLOCK);
                }
            }
            set(level, occupied, Blocks.GLASS);
            level.setBlockAndUpdate(alreadyGrowing, existingLichen);
            aimNorthFace(player, anchor);
            for (int i = 0; i < 3; i++) press(player, WandKeys.PAINT_DISTRIBUTION);
            test.assertTrue(PaintStyle.current(player, brush) == PaintStyle.GROUND
                            && PaintStyle.groundGrowth(brush) == PaintStyle.GroundGrowth.PIGMENT,
                    "Ground should keep pigment as its default finish");
            press(player, WandKeys.PAINT_SELECT);
            var lock = wand.paintLock;
            test.assertTrue(lock != null && lock.face() == Direction.NORTH, "The test should lock the north side of the brick wall");
            for (int amount = 35; amount < 100; amount += 5) press(player, WandKeys.PAINT_INTENSITY_UP);
            var pigment = PaintService.plan(player, lock);
            test.assertTrue(!pigment.isEmpty() && lock.cells().containsAll(pigment.keySet()),
                    "Default Ground should still preview pigment on the original backing blocks");

            press(player, WandKeys.PAINT_STRENGTH_UP);
            var lichen = PaintService.plan(player, lock);
            test.assertTrue(PaintStyle.groundGrowth(brush) == PaintStyle.GroundGrowth.GLOW_LICHEN
                            && lichen.size() > 2 && lichen.entrySet().stream().allMatch(entry ->
                            lock.cells().contains(entry.getKey().south()) && level.getBlockState(entry.getKey()).isAir()
                                    && entry.getValue().is(Blocks.GLOW_LICHEN) && entry.getValue().getValue(attached)),
                    "Lichen must preview outside the wall, attached south from each empty destination to the brick");
            test.assertTrue(player.getInventory().getItem(supplySlot).getCount() == 2
                            && protectedLichenIntact(player.getInventory().getItem(protectedSlot)),
                    "Opting into growth and previewing must preserve both plain supplies and protected named lichen");
            var lateGlass = lichen.keySet().stream().filter(pos -> !pos.south().equals(anchor)).findFirst().orElseThrow();
            set(level, lateGlass, Blocks.GLASS);
            var refreshedLichen = PaintService.plan(player, lock);
            press(player, WandKeys.PAINT_CONFIRM);
            test.assertTrue(wand.paintLock == lock && refreshedLichen.size() >= 2 && !refreshedLichen.containsKey(lateGlass)
                            && refreshedLichen.equals(wand.paintExpected) && player.getInventory().getItem(supplySlot).getCount() == 2
                            && protectedLichenIntact(player.getInventory().getItem(protectedSlot)),
                    "An obstructed destination should refresh the plan without charging either stock");
            press(player, WandKeys.PAINT_CONFIRM);
            long placed = lichen.entrySet().stream().filter(entry -> level.getBlockState(entry.getKey()) == entry.getValue()).count();
            long lichenBlocks = refreshedLichen.keySet().stream().filter(pos -> level.getBlockState(pos).is(Blocks.GLOW_LICHEN)).count();
            var stockRemaining = player.getInventory().getItem(supplySlot);
            var protectedRemaining = player.getInventory().getItem(protectedSlot);
            var pigmentRemaining = player.getOffhandItem();
            test.assertTrue(wand.paintLock == null && placed == 2 && stockRemaining.isEmpty()
                            && protectedLichenIntact(protectedRemaining) && pigmentRemaining.getCount() == 64,
                    "Survival should place only two lichen and debit only its plain stock"
                            + " (exact states=" + placed + ", lichen blocks=" + lichenBlocks
                            + ", refreshed plan=" + refreshedLichen.size() + ", lock still present=" + (wand.paintLock != null)
                            + ", plain supply=" + stockRemaining + ", protected supply=" + protectedRemaining
                            + " named " + protectedRemaining.getHoverName().getString()
                            + ", offhand=" + pigmentRemaining + ", brush wear=" + brush.getDamageValue()
                            + ", XP level=" + player.experienceLevel + ", XP total=" + player.totalExperience + ")");
            press(player, WandKeys.PAINT_CONFIRM);
            test.assertTrue(lichen.entrySet().stream().filter(entry -> level.getBlockState(entry.getKey()) == entry.getValue()).count() == placed
                            && level.getBlockState(occupied).is(Blocks.GLASS) && level.getBlockState(lateGlass).is(Blocks.GLASS)
                            && level.getBlockState(alreadyGrowing) == existingLichen,
                    "Repeated confirmation must preserve material, glass and pre-existing growth");

            player.setGameMode(GameType.CREATIVE);
            aimNorthFace(player, first.east(6).above(3));
            press(player, WandKeys.PAINT_SELECT);
            var creativeLock = wand.paintLock;
            test.assertTrue(creativeLock != null, "The brick wall should remain selectable after decorating it");
            press(player, WandKeys.PAINT_STRENGTH_UP);
            var vines = PaintService.plan(player, creativeLock);
            test.assertTrue(PaintStyle.groundGrowth(brush) == PaintStyle.GroundGrowth.VINES && !vines.isEmpty()
                            && vines.entrySet().stream().allMatch(entry -> creativeLock.cells().contains(entry.getKey().south())
                            && level.getBlockState(entry.getKey()).isAir() && entry.getValue().is(Blocks.VINE)
                            && entry.getValue().getValue(VineBlock.SOUTH)),
                    "Vines should preview as a separate wall attachment and avoid the preceding lichen");
            press(player, WandKeys.PAINT_CONFIRM);
            test.assertTrue(vines.entrySet().stream().allMatch(entry -> level.getBlockState(entry.getKey()) == entry.getValue())
                            && player.getOffhandItem().getCount() == 64,
                    "Creative application should match the vine preview without charging pigment stock");
            press(player, WandKeys.UNDO);
            test.assertTrue(vines.keySet().stream().allMatch(pos -> level.getBlockState(pos).isAir())
                            && lichen.entrySet().stream().filter(entry -> level.getBlockState(entry.getKey()) == entry.getValue()).count() == placed
                            && level.getBlockState(occupied).is(Blocks.GLASS) && level.getBlockState(lateGlass).is(Blocks.GLASS)
                            && level.getBlockState(alreadyGrowing) == existingLichen
                            && lock.cells().stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.STONE_BRICKS)),
                    "Creative undo should remove its vines and preserve all original brick, glass and earlier lichen");

            var unsupported = vines.keySet().stream().filter(pos -> vines.containsKey(pos.above())).findFirst().orElseThrow();
            level.setBlockAndUpdate(unsupported.above(), vines.get(unsupported.above()));
            set(level, unsupported.south(), Blocks.AIR);
            test.assertTrue(vines.get(unsupported).canSurvive(level, unsupported),
                    "A hanging vine would survive from the vine above even after its original wall support is removed");
            WandsMod.process_keys(player, WandKeys.UNDO.ordinal(), true, false);
            test.assertTrue(level.getBlockState(unsupported).isAir() && player.getOffhandItem().getCount() == 64
                            && vines.entrySet().stream().filter(entry -> !entry.getKey().equals(unsupported))
                            .allMatch(entry -> level.getBlockState(entry.getKey()) == entry.getValue()),
                    "Redo should restore the still-supported vines without recreating the attachment on removed brick");
            test.succeed();
        } finally {
            eraseWall(level, first, 12, 4);
            for (int x = 0; x < 12; x++) {
                for (int depth = 1; depth <= 3; depth++) {
                    for (int y = -2; y < 4; y++) set(level, first.offset(x, y, -depth), Blocks.AIR);
                }
            }
            PlayerWand.remove_player(player);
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

    private static void press(ServerPlayer player, WandKeys key) {
        WandsMod.process_keys(player, key.ordinal(), false, false);
    }

    private static boolean protectedLichenIntact(ItemStack stack) {
        return stack.is(Items.GLOW_LICHEN) && stack.getCount() == 1
                && stack.getHoverName().getString().equals("Workshop growth stock");
    }

    private static void aimNorthFace(ServerPlayer player, BlockPos anchor) {
        player.setPos(anchor.getX() + .5, anchor.getY() - 1, anchor.getZ() - 2.5);
        Vec3 delta = Vec3.atCenterOf(anchor).subtract(player.getEyePosition());
        player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        player.setXRot((float) Math.toDegrees(Math.atan2(-delta.y, Math.hypot(delta.x, delta.z))));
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
