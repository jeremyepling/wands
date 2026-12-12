package net.nicguzzo.wands.wand;

import java.util.HashSet;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.chalk.ChalkColor;
import net.nicguzzo.wands.chalk.ChalkGeometry;
import net.nicguzzo.wands.chalk.ChalkLayout;
import net.nicguzzo.wands.chalk.ChalkService;
import net.nicguzzo.wands.chalk.ChalkTargeting;
import net.nicguzzo.wands.extrude.ExtrudeGeometry;
import net.nicguzzo.wands.extrude.ExtrudeSelection;
import net.nicguzzo.wands.items.WandItem;

public class ExtrudeGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void extrudeDiagonalIsJoinedAndIncludesBothEndpoints(GameTestHelper test) {
        BlockPos first = new BlockPos(-5, -24, 9);
        BlockPos last = first.east(5).north(3);
        var footprint = ExtrudeGeometry.footprint(first, last);
        test.assertTrue(footprint.size() == 9 && new HashSet<>(footprint).size() == 9,
                "A five by three diagonal needs nine unique columns for a face-connected wall");
        test.assertTrue(footprint.containsAll(List.of(first, last)),
                "The guide's two endpoints must both produce columns");
        for (int i = 1; i < footprint.size(); i++) {
            test.assertTrue(footprint.get(i - 1).distManhattan(footprint.get(i)) == 1,
                    "The diagonal should never join two blocks by a corner only");
        }
        test.assertTrue(footprint.equals(ExtrudeGeometry.footprint(last, first)),
                "Reversing an open guide should preserve diagonal placement and order");
        var wall = ExtrudeGeometry.wall(first, last, 5);
        test.assertTrue(new HashSet<>(wall).size() == 45 && wall.contains(first.above(4)) && wall.contains(last.above(4))
                        && !wall.contains(first.below()) && !wall.contains(last.above(5)),
                "Five layers should start at the stored guide elevation and include both ends");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void extrudeLocksOneEdgeSpendsOnlyPlacedBlocksAndSupportsCreativeUndo(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.SURVIVAL);
        ItemStack wand = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "diamond_wand")));
        WandProps.setMode(wand, WandProps.Mode.EXTRUDE);
        WandProps.setAction(wand, WandProps.Action.PLACE);
        WandProps.setVal(wand, WandProps.Value.REACH_DISTANCE, 12);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS, 3));
        BlockPos first = test.absolutePos(new BlockPos(1, 33, 2));
        BlockPos end = first.east(4);
        BlockPos adjoining = end.south(3);
        BlockPos midway = first.east(2);
        BlockPos obstruction = first.east();
        try {
            for (int x = 0; x <= 4; x++) {
                for (int z = 0; z <= 3; z++) {
                    level.setBlockAndUpdate(first.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                }
            }
            level.setBlockAndUpdate(obstruction, Blocks.BEDROCK.defaultBlockState());
            player.setPos(midway.getX() + 0.5, first.getY(), first.getZ() - 1.5);
            var layout = ChalkService.layout(player);
            layout.applyPoint(first, ChalkColor.RED);
            layout.applyPoint(end, ChalkColor.YELLOW);
            layout.applyPoint(adjoining, ChalkColor.LIGHT_BLUE);
            layout.finish();

            test.assertTrue(height(wand) == 4, "An older wand with no Extrude height should default to four");
            aim(player, midway);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            press(player, WandsMod.WandKeys.EXTRUDE_HEIGHT_UP);
            test.assertTrue(height(wand) == 5 && height(wand.copy()) == 5,
                    "Wheel-up should persist height five in this wand's data");
            press(player, WandsMod.WandKeys.EXTRUDE_HEIGHT_DOWN);
            test.assertTrue(height(wand) == 4, "Wheel-down should lower height by one");
            press(player, WandsMod.WandKeys.EXTRUDE_HEIGHT_UP);
            press(player, WandsMod.WandKeys.EXTRUDE_CANCEL);
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(countWall(player, first, end) == 0 && player.getOffhandItem().getCount() == 3,
                    "Cancellation should keep the entire wall and stock unchanged");

            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(countWall(player, first, end) == 0, "Locking should only preview the segment");
            aim(player, midway.south(2));
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(countWall(player, first, end) == 3 && player.getOffhandItem().isEmpty() && wand.getDamageValue() == 3,
                    "Confirm should use the locked segment and account for exactly three successful placements");
            test.assertTrue(level.getBlockState(obstruction).is(Blocks.BEDROCK)
                            && level.getBlockState(adjoining).isAir(),
                    "Confirm should preserve an obstruction and avoid adjacent guide edges");

            player.setGameMode(GameType.CREATIVE);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS, 5));
            aim(player, midway);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(countWall(player, first, end) == 24 && player.getOffhandItem().getCount() == 5,
                    "Creative should fill the remainder of the wall without charging the existing cells or supplies");
            test.assertTrue(level.getBlockState(first.above(4)).is(Blocks.OAK_PLANKS)
                            && level.getBlockState(end.above(4)).is(Blocks.OAK_PLANKS),
                    "The two endpoints should reach the remembered fifth layer");
            press(player, WandsMod.WandKeys.UNDO);
            test.assertTrue(countWall(player, first, end) == 3 && level.getBlockState(obstruction).is(Blocks.BEDROCK),
                    "Creative undo should remove only its own placements");
            test.assertTrue(layout.drawings().getFirst().points().equals(List.of(first, end, adjoining)),
                    "Extrude and undo should keep the source guide intact");
            test.succeed();
        } finally {
            for (int x = 0; x <= 4; x++) {
                for (int z = 0; z <= 3; z++) {
                    for (int y = -1; y <= 4; y++) {
                        level.setBlockAndUpdate(first.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void contextualExtrudeLocksMarkedBlocksWithoutChangingTheWandMode(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.CREATIVE);
        var wand = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "diamond_wand")));
        WandProps.setMode(wand, WandProps.Mode.LINE);
        WandProps.setAction(wand, WandProps.Action.REPLACE);
        WandProps.setVal(wand, WandProps.Value.REACH_DISTANCE, 12);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS));
        BlockPos first = test.absolutePos(new BlockPos(1, 39, 2));
        BlockPos end = first.east(3);
        BlockPos adjoining = end.south(3);
        BlockPos midpoint = first.east();
        Vec3 offCenter = Vec3.atBottomCenterOf(midpoint).add(0.31, -0.002, 0.43);
        var playerWand = PlayerWand.get(player);
        try {
            for (int x = 0; x <= 3; x++) {
                for (int z = 0; z <= 3; z++) {
                    level.setBlockAndUpdate(first.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                }
            }
            var layout = ChalkService.layout(player);
            layout.applyPoint(first);
            layout.applyPoint(end, ChalkColor.RED);
            layout.applyPoint(adjoining, ChalkColor.YELLOW);
            layout.finish();
            player.setPos(midpoint.getX() + 0.5, first.getY(), midpoint.getZ() - 2.5);

            aim(player, midpoint);
            var marked = ChalkTargeting.clip(level, player, 12);
            test.assertTrue(marked != null && marked.getBlockPos().equals(midpoint.below()),
                    "The fixture should first aim directly at the marked floor block");
            aim(player, midpoint.south(2));
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(playerWand.extrusion == null,
                    "A lock request after aiming away from the marked block must not reuse the old guide");

            var brush = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "paintbrush")));
            player.setItemInHand(InteractionHand.MAIN_HAND, brush);
            aim(player, offCenter);
            var offCenterHit = ChalkTargeting.clip(level, player, 12);
            test.assertTrue(offCenterHit != null && offCenterHit.getBlockPos().equals(midpoint.below())
                            && offCenterHit.getLocation().z > midpoint.getZ() + 0.9,
                    "The off-center test ray should stay on the marked block near its far edge");
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(playerWand.extrusion == null, "A Paintbrush cannot lock Extrude on a marked block");

            player.setItemInHand(InteractionHand.MAIN_HAND, wand);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            var lock = playerWand.extrusion;
            test.assertTrue(lock != null && lock.selection().from().equals(first) && lock.selection().to().equals(end)
                            && countWall(player, first, end) == 0,
                    "A Line wand aimed near the edge of a chalk-marked block should lock just that wall");
            test.assertTrue(WandProps.getMode(wand) == WandProps.Mode.LINE && WandProps.getAction(wand) == WandProps.Action.REPLACE,
                    "Contextual lock should keep the saved mode and action");

            WandProps.setMode(wand, WandProps.Mode.DIRECTION);
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(playerWand.extrusion == null && countWall(player, first, end) == 0,
                    "Changing the saved mode should cancel the locked wall before confirmation");

            WandProps.setMode(wand, WandProps.Mode.LINE);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(playerWand.extrusion != null, "The same marked block should still offer contextual Extrude");
            aim(player, midpoint.south(2));
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            var intended = ExtrudeGeometry.wall(first, end, 4);
            test.assertTrue(playerWand.extrusion == null && intended.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.OAK_PLANKS))
                            && level.getBlockState(end.south()).isAir() && level.getBlockState(adjoining).isAir(),
                    "Confirmation from away should finish only the locked wall and release it");
            test.assertTrue(WandProps.getMode(wand) == WandProps.Mode.LINE && WandProps.getAction(wand) == WandProps.Action.REPLACE,
                    "Building the contextual wall should keep the saved mode and action");
            test.succeed();
        } finally {
            for (int x = 0; x <= 3; x++) {
                for (int z = 0; z <= 3; z++) {
                    for (int y = -1; y <= 3; y++) {
                        level.setBlockAndUpdate(first.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void extrudeRejectsBeyondGuideRangeAndStaleLocks(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.CREATIVE);
        ItemStack wand = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "wooden_wand")));
        WandProps.setMode(wand, WandProps.Mode.EXTRUDE);
        WandProps.setAction(wand, WandProps.Action.PLACE);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS));
        BlockPos first = test.absolutePos(new BlockPos(1, 32, 2));
        BlockPos end = first.east(8);
        BlockPos midpoint = first.east(4);
        var layout = ChalkService.layout(player);
        layout.applyPoint(first);
        layout.applyPoint(end, ChalkColor.RED);
        layout.finish();

        try {
            for (int x = 0; x <= 8; x++) {
                level.setBlockAndUpdate(first.offset(x, -1, 0), Blocks.STONE.defaultBlockState());
            }
            int outsideGuideRange = ChalkService.range() + 8;
            for (int z = 0; z <= outsideGuideRange + 8; z += 8) {
                level.getChunkAt(midpoint.north(z));
            }
            player.setPos(midpoint.getX() + 0.5, first.getY(), first.getZ() - outsideGuideRange - 0.5);
            aim(player, midpoint);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(PlayerWand.get(player).extrusion == null,
                    "The loaded guide cannot be locked beyond Chalk range");
            player.setPos(midpoint.getX() + 0.5, first.getY(), first.getZ() - 1.5);
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(countWall(player, first, end) == 0,
                    "A lock beyond the Chalk guide range cannot be confirmed after walking closer");

            player.setPos(midpoint.getX() + 0.5, first.getY(), first.getZ() - 1.5);
            aim(player, midpoint);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            player.setItemInHand(InteractionHand.MAIN_HAND, wand.copy());
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(countWall(player, first, end) == 0,
                    "A distinct wand in the same slot cannot confirm the previous wand's lock");

            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(layout.erase(0, 0), "Erase the source edge after locking");
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(countWall(player, first, end) == 0, "An erased edge cannot be extruded");

            test.assertTrue(layout.undo(), "Restore the guide");
            WandProps.setVal(player.getMainHandItem(), WandProps.Value.REACH_DISTANCE, 3);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(PlayerWand.get(player).extrusion != null, "The nearby player can lock the restored guide");
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            int placed = countWall(player, first, end);
            test.assertTrue(placed == 32, "The first use should stop at the wooden wand limit of 32, placed " + placed);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(PlayerWand.get(player).extrusion != null, "The partially built guide should be selectable");
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            placed = countWall(player, first, end);
            test.assertTrue(placed == 36, "Confirm again to place the four remaining blocks, total " + placed);
            test.succeed();
        } finally {
            for (int x = 0; x <= 8; x++) {
                for (int y = -1; y <= 4; y++) {
                    level.setBlockAndUpdate(first.offset(x, y, 0), Blocks.AIR.defaultBlockState());
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void extrudeConfirmsBeyondReachFromLockedGuide(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.SURVIVAL);
        var wand = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "diamond_wand")));
        WandProps.setMode(wand, WandProps.Mode.EXTRUDE);
        WandProps.setAction(wand, WandProps.Action.PLACE);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS, 12));
        BlockPos first = test.absolutePos(new BlockPos(1, 34, 2));
        BlockPos end = first.east(2);
        BlockPos midpoint = first.east();
        var layout = ChalkService.layout(player);
        layout.applyPoint(first);
        layout.applyPoint(end, ChalkColor.LIGHT_BLUE);
        layout.finish();

        try {
            for (int x = 0; x <= 2; x++) {
                level.setBlockAndUpdate(first.east(x).below(), Blocks.STONE.defaultBlockState());
            }
            int retreat = ChalkService.range() + 6;
            for (int z = 0; z <= retreat + 8; z += 8) {
                level.getChunkAt(midpoint.north(z));
            }
            player.setPos(midpoint.getX() + 0.5, first.getY(), midpoint.getZ() - 12.5);
            aim(player, midpoint);
            double selectionDistance = player.getEyePosition().distanceTo(Vec3.atBottomCenterOf(midpoint));
            test.assertTrue(selectionDistance > ChalkTargeting.wandRange(player) && selectionDistance < ChalkService.range(),
                    "The guide starts within Chalk range and beyond the ordinary wand's reach");
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(PlayerWand.get(player).extrusion != null && countWall(player, first, end) == 0,
                    "Locking a distant guide should only select it");

            player.setPos(midpoint.getX() + 0.5, first.getY(), midpoint.getZ() - retreat - 0.5);
            player.setYRot(180);
            player.setXRot(0);
            test.assertTrue(player.getEyePosition().distanceTo(Vec3.atBottomCenterOf(midpoint)) > ChalkService.range(),
                    "Confirmation occurs facing away and beyond both targeting ranges");
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(countWall(player, first, end) == 12 && player.getOffhandItem().isEmpty()
                            && wand.getDamageValue() == 12,
                    "Confirm should place all twelve cells and debit exactly twelve planks and wand durability");
            test.assertTrue(PlayerWand.get(player).extrusion == null, "Placement should consume the lock");
            test.succeed();
        } finally {
            for (int x = 0; x <= 2; x++) {
                for (int y = -1; y <= 3; y++) {
                    level.setBlockAndUpdate(first.offset(x, y, 0), Blocks.AIR.defaultBlockState());
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void extrudeIntersectionKeepsOneEdgeAndDoesNotChargeSharedCells(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.SURVIVAL);
        ItemStack wand = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "diamond_wand")));
        WandProps.switchMode(wand, WandProps.Mode.EXTRUDE);
        WandProps.setVal(wand, WandProps.Value.REACH_DISTANCE, 10);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS, 15));
        int spareSlot = 20;
        BlockPos junction = test.absolutePos(new BlockPos(3, 35, 3));
        try {
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    level.setBlockAndUpdate(junction.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                }
            }
            var layout = ChalkService.layout(player);
            layout.applyPoint(junction.west(2));
            layout.applyPoint(junction.east(2), ChalkColor.RED);
            layout.finish();
            layout.applyPoint(junction.north(2));
            layout.applyPoint(junction.south(2), ChalkColor.PURPLE);
            layout.finish();

            player.setPos(junction.getX() + 0.5, junction.getY(), junction.getZ() - 3.5);
            aim(player, junction);
            var hit = ChalkTargeting.extrudeTarget(level, player, layout, 14.5);
            test.assertTrue(hit != null && hit.drawing() == layout.drawings().getFirst() && hit.edge() == 0,
                    "At an exact tie the targeting order should choose one consistent edge");
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            for (int step = 0; step < 20; step++) press(player, WandsMod.WandKeys.EXTRUDE_HEIGHT_UP);
            test.assertTrue(height(wand) == 16, "Wheel-up must clamp at 16");
            for (int step = 0; step < 20; step++) press(player, WandsMod.WandKeys.EXTRUDE_HEIGHT_DOWN);
            test.assertTrue(height(wand) == 1, "Wheel-down must clamp at one");
            press(player, WandsMod.WandKeys.EXTRUDE_HEIGHT_UP);
            press(player, WandsMod.WandKeys.EXTRUDE_HEIGHT_UP);
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(countWall(player, junction.west(2), junction.east(2)) == 15
                            && level.getBlockState(junction.south()).isAir() && player.getOffhandItem().isEmpty(),
                    "The first confirm should build only one wall from the selected oak planks");

            player.getInventory().setItem(spareSlot, new ItemStack(Items.OAK_PLANKS, 16));
            player.setPos(junction.getX() + 3.5, junction.getY(), junction.getZ() + 1.5);
            aim(player, junction.south());
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(player.getInventory().getItem(spareSlot).getCount() == 4 && wand.getDamageValue() == 27,
                    "The perpendicular wall should remember oak and pay for twelve new cells, excluding the shared three");
            for (BlockPos cell : ExtrudeGeometry.wall(junction.north(2), junction.south(2), 3)) {
                test.assertTrue(level.getBlockState(cell).is(Blocks.OAK_PLANKS), "Missing perpendicular wall cell " + cell);
            }
            test.succeed();
        } finally {
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    for (int y = -1; y <= 2; y++) {
                        level.setBlockAndUpdate(junction.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void extrudeAllSixNormalsOutwardConnectedDiagonalsAndSelectionSerialization(GameTestHelper test) {
        for (Direction face : Direction.values()) {
            BlockPos first = new BlockPos(-7, 18, -11);
            BlockPos last = ChalkGeometry.pos(face,
                    ChalkGeometry.u(first, face) + 5,
                    ChalkGeometry.v(first, face) - 3,
                    ChalkGeometry.w(first, face));
            var footprint = ExtrudeGeometry.footprint(first, last, face);
            test.assertTrue(footprint.size() == 9 && new HashSet<>(footprint).size() == 9,
                    "A 5x3 diagonal on " + face + " must produce nine unique connected cells");
            test.assertTrue(footprint.containsAll(List.of(first, last)),
                    "Both endpoints must be present in the footprint on " + face);
            for (int i = 1; i < footprint.size(); i++) {
                test.assertTrue(footprint.get(i - 1).distManhattan(footprint.get(i)) == 1,
                        "Diagonal cells must be face-connected on " + face);
            }
            test.assertTrue(footprint.equals(ExtrudeGeometry.footprint(last, first, face)),
                    "Reversing endpoints must produce the exact same connected raster on " + face);

            var depthOne = ExtrudeGeometry.wall(first, last, face, 1);
            test.assertTrue(depthOne.equals(footprint),
                    "Depth 1 must use only the first exterior layer on " + face);

            var depthThree = ExtrudeGeometry.wall(first, last, face, 3);
            test.assertTrue(depthThree.size() == 27 && new HashSet<>(depthThree).size() == 27,
                    "Depth 3 must produce 27 unique cells on " + face);
            for (BlockPos cell : footprint) {
                test.assertTrue(depthThree.contains(cell)
                                && depthThree.contains(cell.relative(face, 1))
                                && depthThree.contains(cell.relative(face, 2)),
                        "Depth 3 must extrude outward along " + face);
                test.assertFalse(depthThree.contains(cell.relative(face.getOpposite())),
                        "Extrude must never include the anchor surface behind " + face);
            }

            // Selection serialization round-trips each signed face.
            var selection = new ExtrudeSelection(0, 0, first, last, first.relative(face.getOpposite()), face);
            var decoded = ExtrudeSelection.decode(selection.encode());
            test.assertTrue(selection.equals(decoded) && decoded.length() == 9,
                    "ExtrudeSelection must round-trip face " + face + " and compute planar length");
        }

        // Legacy 11-int ExtrudeSelection decodes with Direction.UP.
        int[] legacy = {0, 0, 1, 2, 3, 5, 2, 3, 1, 1, 3};
        var decodedLegacy = ExtrudeSelection.decode(legacy);
        test.assertTrue(decodedLegacy != null && decodedLegacy.face() == Direction.UP
                        && decodedLegacy.from().equals(new BlockPos(1, 2, 3)),
                "Legacy 11-int ExtrudeSelection must default to Direction.UP");
        int[] badFace = {0, 0, 1, 2, 3, 5, 2, 3, 1, 1, 3, 99};
        test.assertTrue(ExtrudeSelection.decode(badFace) == null,
                "Invalid face ID in ExtrudeSelection must be rejected");

        // Server-side face verification distinguishes overlapping guides on opposite faces.
        BlockPos a = new BlockPos(4, 20, 4), b = new BlockPos(8, 20, 4);
        var layout = new ChalkLayout();
        layout.applyPoint(a, Direction.NORTH);
        layout.applyPoint(b, Direction.NORTH);
        layout.finish();
        var wrongFaceSelection = new ExtrudeSelection(0, 0, a, b, a.north(), Direction.SOUTH);
        var rightFaceSelection = new ExtrudeSelection(0, 0, a, b, a.south(), Direction.NORTH);
        test.assertTrue(wrongFaceSelection.resolve(layout) == null,
                "Locked selection must fail verification when source drawing has the opposite face");
        test.assertTrue(rightFaceSelection.resolve(layout) == layout.drawings().getFirst(),
                "Locked selection must resolve when source drawing matches face and endpoints");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void extrudeSixFacesPreviewPlacementConsistencyAndNoSupportReplacement(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.CREATIVE);
        ItemStack wandStack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "diamond_wand")));
        WandProps.setMode(wandStack, WandProps.Mode.EXTRUDE);
        WandProps.setAction(wandStack, WandProps.Action.PLACE);
        WandProps.setVal(wandStack, WandProps.Value.REACH_DISTANCE, 10);
        player.setItemInHand(InteractionHand.MAIN_HAND, wandStack);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS));
        var wand = PlayerWand.get(player);
        var wandItem = (WandItem) wandStack.getItem();

        BlockPos base = test.absolutePos(new BlockPos(4, 36, 4));
        // Keep player away from placement boxes so player bounding box never blocks cells.
        player.setPos(base.getX() - 6.5, base.getY(), base.getZ() - 6.5);
        try {
            // 1. Verify all 6 signed normals: depth 1, depth 3, exact raster consistency, and no support replacement.
            for (Direction face : Direction.values()) {
                BlockPos end = ChalkGeometry.pos(face,
                        ChalkGeometry.u(base, face) + 2,
                        ChalkGeometry.v(base, face) + 1,
                        ChalkGeometry.w(base, face));
                var footprint = ExtrudeGeometry.footprint(base, end, face);
                for (BlockPos cell : footprint) {
                    level.setBlockAndUpdate(cell.relative(face.getOpposite()), Blocks.STONE.defaultBlockState());
                }
                var selection = new ExtrudeSelection(0, 0, base, end, base.relative(face.getOpposite()), face);
                wand.doExtrude(player, level, wandStack, wandItem, selection, 1);
                for (BlockPos cell : footprint) {
                    test.assertTrue(level.getBlockState(cell).is(Blocks.OAK_PLANKS),
                            "Depth 1 should place in the first exterior layer for " + face);
                    test.assertTrue(level.getBlockState(cell.relative(face, 1)).isAir(),
                            "Depth 1 must not extrude past the first exterior layer for " + face);
                    test.assertTrue(level.getBlockState(cell.relative(face.getOpposite())).is(Blocks.STONE),
                            "Depth 1 must never replace anchor surface for " + face);
                }

                var expected = ExtrudeGeometry.wall(base, end, face, 3);
                wand.doExtrude(player, level, wandStack, wandItem, selection, 3);
                for (BlockPos cell : expected) {
                    test.assertTrue(level.getBlockState(cell).is(Blocks.OAK_PLANKS),
                            "Depth 3 placement must match ExtrudeGeometry.wall cell " + cell + " on " + face);
                }
                for (BlockPos cell : footprint) {
                    test.assertTrue(level.getBlockState(cell.relative(face, 3)).isAir(),
                            "Depth 3 must stop after three outward layers for " + face);
                    test.assertTrue(level.getBlockState(cell.relative(face.getOpposite())).is(Blocks.STONE),
                            "Depth 3 must never replace anchor surface for " + face);
                }
                for (BlockPos cell : expected) level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
                for (BlockPos cell : footprint) level.setBlockAndUpdate(cell.relative(face.getOpposite()), Blocks.AIR.defaultBlockState());
            }

            // 2. Player targets a side wall (NORTH) and underside ceiling (DOWN) with overlapping opposite-face guide.
            BlockPos wallStart = base.offset(0, 0, 3);
            BlockPos wallEnd = wallStart.east(2).above();
            for (int x = 0; x <= 2; x++) {
                for (int y = 0; y <= 1; y++) {
                    level.setBlockAndUpdate(wallStart.offset(x, y, 1), Blocks.STONE.defaultBlockState());
                }
            }
            var layout = ChalkService.layout(player);
            // Opposite-face SOUTH guide at the same coordinates, followed by the target NORTH guide.
            layout.applyPoint(wallStart, Direction.SOUTH);
            layout.applyPoint(wallEnd, Direction.SOUTH);
            layout.finish();
            layout.applyPoint(wallStart, Direction.NORTH);
            layout.applyPoint(wallEnd, Direction.NORTH);
            layout.finish();

            WandProps.setVal(wandStack, WandProps.Value.EXTRUDE_HEIGHT, 2);
            player.setPos(wallStart.getX() + 1.5, wallStart.getY(), wallStart.getZ() - 3.5);
            aim(player, new Vec3(wallStart.getX() + 1.5, wallStart.getY() + 0.95, wallStart.getZ() + 1.0));
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(wand.extrusion != null && wand.extrusion.selection().face() == Direction.NORTH,
                    "Targeting the NORTH wall face must lock the NORTH guide, not the opposite SOUTH guide");
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            for (BlockPos cell : ExtrudeGeometry.wall(wallStart, wallEnd, Direction.NORTH, 2)) {
                test.assertTrue(level.getBlockState(cell).is(Blocks.OAK_PLANKS),
                        "Locked NORTH wall should extrude two blocks north at " + cell);
            }
            for (int x = 0; x <= 2; x++) {
                for (int y = 0; y <= 1; y++) {
                    test.assertTrue(level.getBlockState(wallStart.offset(x, y, 1)).is(Blocks.STONE),
                            "NORTH extrusion must never replace the stone support wall");
                }
            }
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(wand.extrusion != null && wand.extrusion.selection().face() == Direction.NORTH,
                    "Targeting the partially built NORTH extrusion must still lock the NORTH guide");
            press(player, WandsMod.WandKeys.EXTRUDE_CANCEL);

            // Underside ceiling (DOWN) targeting and outward downward extrusion.
            BlockPos ceilStart = base.offset(0, 4, 0);
            BlockPos ceilEnd = ceilStart.east(2);
            for (int x = 0; x <= 2; x++) {
                level.setBlockAndUpdate(ceilStart.offset(x, 1, 0), Blocks.STONE.defaultBlockState());
            }
            layout.applyPoint(ceilStart, Direction.DOWN);
            layout.applyPoint(ceilEnd, Direction.DOWN);
            layout.finish();
            player.setPos(ceilStart.getX() + 1.5, ceilStart.getY() - 3.5, ceilStart.getZ() + 0.5);
            aim(player, Vec3.atCenterOf(ceilStart.east().above()).add(0, -0.5, 0));
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(wand.extrusion != null && wand.extrusion.selection().face() == Direction.DOWN,
                    "Targeting the ceiling underside must lock the DOWN guide");
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            for (BlockPos cell : ExtrudeGeometry.wall(ceilStart, ceilEnd, Direction.DOWN, 2)) {
                test.assertTrue(level.getBlockState(cell).is(Blocks.OAK_PLANKS),
                        "Locked DOWN ceiling should extrude two blocks downward at " + cell);
            }
            for (int x = 0; x <= 2; x++) {
                test.assertTrue(level.getBlockState(ceilStart.offset(x, 1, 0)).is(Blocks.STONE),
                        "DOWN extrusion must never replace the stone ceiling");
            }
            test.succeed();
        } finally {
            for (int x = -4; x <= 6; x++) {
                for (int y = -4; y <= 6; y++) {
                    for (int z = -4; z <= 6; z++) {
                        level.setBlockAndUpdate(base.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void extrudeConnectedScopeSingleVsGroupDeduplicatesCornersCapsAndInvalidatesOnEdit(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.SURVIVAL);

        BlockPos origin = test.absolutePos(new BlockPos(1, 44, 1));
        BlockPos sepOrigin = origin.east(6);

        // 1. Pure perimeter & self-intersection deduplication checks (no interior).
        var squarePts = List.of(origin, origin.east(3), origin.east(3).south(3), origin.south(3));
        var squarePerimeter = ExtrudeGeometry.perimeter(squarePts, Direction.UP);
        test.assertTrue(squarePerimeter.size() == 12 && new HashSet<>(squarePerimeter).size() == 12
                        && !squarePerimeter.contains(origin.east().south())
                        && !squarePerimeter.contains(origin.east(2).south(2)),
                "A 4x4 closed perimeter must have 12 unique edge cells and exclude the interior");
        var crossedPts = List.of(origin, origin.east(4).south(4), origin.south(4), origin.east(4));
        var crossedPerimeter = ExtrudeGeometry.perimeter(crossedPts, Direction.UP);
        test.assertTrue(new HashSet<>(crossedPerimeter).size() == crossedPerimeter.size()
                        && crossedPerimeter.contains(origin.east(2).south(2)),
                "Self-intersecting closed perimeter must deduplicate intersection cells");

        ItemStack diamondWand = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "diamond_wand")));
        WandProps.setMode(diamondWand, WandProps.Mode.EXTRUDE);
        WandProps.setAction(diamondWand, WandProps.Action.PLACE);
        WandProps.setVal(diamondWand, WandProps.Value.EXTRUDE_HEIGHT, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, diamondWand);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS, 24));
        var playerWand = PlayerWand.get(player);

        try {
            for (int x = 0; x <= 10; x++) {
                for (int z = 0; z <= 4; z++) {
                    level.setBlockAndUpdate(origin.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                }
            }
            int retreat = ChalkService.range() + 6;
            for (int z = 0; z <= retreat + 8; z += 8) {
                level.getChunkAt(origin.north(z));
            }

            var layout = ChalkService.layout(player);
            // Drawing 0: closed 4x4 WHITE square (no preference stored on Chalk).
            layout.applyPoint(origin, ChalkColor.WHITE, Direction.UP);
            layout.applyPoint(origin.east(3), ChalkColor.WHITE, Direction.UP);
            layout.applyPoint(origin.east(3).south(3), ChalkColor.WHITE, Direction.UP);
            layout.applyPoint(origin.south(3), ChalkColor.WHITE, Direction.UP);
            layout.applyPoint(origin, ChalkColor.WHITE, Direction.UP);

            // Drawing 1: closed 4x4 YELLOW square.
            layout.applyPoint(sepOrigin, ChalkColor.YELLOW, Direction.UP);
            layout.applyPoint(sepOrigin.east(3), ChalkColor.YELLOW, Direction.UP);
            layout.applyPoint(sepOrigin.east(3).south(3), ChalkColor.YELLOW, Direction.UP);
            layout.applyPoint(sepOrigin.south(3), ChalkColor.YELLOW, Direction.UP);
            layout.applyPoint(sepOrigin, ChalkColor.YELLOW, Direction.UP);

            // Lock Drawing 0 with CONNECTED scope, move beyond reach, and confirm height 2 -> exact 24 blocks & durability.
            player.setPos(origin.getX() + 1.5, origin.getY(), origin.getZ() - 2.5);
            aim(player, origin.east());
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK_CONNECTED);
            test.assertTrue(playerWand.extrusion != null && playerWand.extrusion.selection().connected()
                            && playerWand.extrusion.selection().edgeCount() == 4
                            && playerWand.extrusion.selection().length() == 12,
                    "Connected lock on a uniform closed square must select all 4 edges with 12 unique columns");

            player.setPos(origin.getX() + 1.5, origin.getY(), origin.getZ() - retreat - 0.5);
            player.setYRot(180);
            player.setXRot(0);
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            for (BlockPos cell : squarePerimeter) {
                test.assertTrue(level.getBlockState(cell).is(Blocks.OAK_PLANKS)
                                && level.getBlockState(cell.above()).is(Blocks.OAK_PLANKS),
                        "Connected extrusion must place both layers at perimeter cell " + cell);
            }
            for (int x = 1; x <= 2; x++) {
                for (int z = 1; z <= 2; z++) {
                    test.assertTrue(level.getBlockState(origin.offset(x, 0, z)).isAir()
                                    && level.getBlockState(origin.offset(x, 1, z)).isAir(),
                            "Connected extrusion must never auto-fill the interior");
                }
            }
            test.assertTrue(player.getOffhandItem().isEmpty() && diamondWand.getDamageValue() == 24,
                    "Survival stock and durability must charge 24 unique perimeter cells with deduplicated corners");

            // Ordinary Chalk fill still fills the interior of the closed outline.
            player.setGameMode(GameType.CREATIVE);
            WandProps.setMode(diamondWand, WandProps.Mode.DIRECTION);
            WandProps.setAction(diamondWand, WandProps.Action.PLACE);
            WandProps.setVal(diamondWand, WandProps.Value.REACH_DISTANCE, 10);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.BIRCH_PLANKS));
            player.setPos(origin.getX() + 1.5, origin.getY() + 3.0, origin.getZ() + 1.5);
            aim(player, Vec3.atBottomCenterOf(origin.east().south()).add(0, -0.002, 0));
            press(player, WandsMod.WandKeys.CHALK_BUILD);
            test.assertTrue(level.getBlockState(origin.east().south()).is(Blocks.BIRCH_PLANKS),
                    "Ordinary Chalk fill must remain intact on a closed outline");

            // Single-edge lock on Drawing 1 (default scope): locks only 1 edge, and a queued EXTRUDE_LOCK_CONNECTED
            // while already locked must NOT silently grow the locked operation.
            WandProps.setMode(diamondWand, WandProps.Mode.EXTRUDE);
            WandProps.setVal(diamondWand, WandProps.Value.EXTRUDE_HEIGHT, 1);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS));
            player.setPos(sepOrigin.getX() + 1.5, sepOrigin.getY(), sepOrigin.getZ() - 2.5);
            aim(player, sepOrigin.east());
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(playerWand.extrusion != null && !playerWand.extrusion.selection().connected()
                            && playerWand.extrusion.selection().edgeCount() == 1
                            && playerWand.extrusion.selection().edge() == 0,
                    "Single-edge lock must select only the targeted edge");
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK_CONNECTED);
            test.assertTrue(playerWand.extrusion != null && !playerWand.extrusion.selection().connected()
                            && playerWand.extrusion.selection().edgeCount() == 1,
                    "A queued connected lock request must not silently grow an already locked operation");
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            for (int x = 0; x <= 3; x++) {
                test.assertTrue(level.getBlockState(sepOrigin.east(x)).is(Blocks.OAK_PLANKS),
                        "Single-edge extrusion must build the targeted edge");
            }
            test.assertTrue(level.getBlockState(sepOrigin.south()).isAir()
                            && level.getBlockState(sepOrigin.east(3).south()).isAir(),
                    "Single-edge extrusion must not build adjoining edges");

            // Erasing an edge invalidates a previously locked connected group.
            for (BlockPos cell : squarePerimeter) {
                level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(cell.above(), Blocks.AIR.defaultBlockState());
            }
            player.setPos(origin.getX() + 1.5, origin.getY(), origin.getZ() - 2.5);
            aim(player, origin.east());
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK_CONNECTED);
            test.assertTrue(playerWand.extrusion != null && playerWand.extrusion.selection().connected(),
                    "Connected group should lock before erase");
            test.assertTrue(layout.erase(0, 2), "Erasing any edge in the locked group mutates the source drawing");
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(playerWand.extrusion == null && level.getBlockState(origin).isAir(),
                    "Erasing an edge must invalidate a locked connected group before confirmation");

            // Restore and verify wooden wand placement cap (32) + second pass + single-transaction Creative undo.
            test.assertTrue(layout.undo(), "Undo should restore the closed outline");
            ItemStack woodWand = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "wooden_wand")));
            WandProps.setMode(woodWand, WandProps.Mode.EXTRUDE);
            WandProps.setAction(woodWand, WandProps.Action.PLACE);
            WandProps.setVal(woodWand, WandProps.Value.EXTRUDE_HEIGHT, 4);
            player.setItemInHand(InteractionHand.MAIN_HAND, woodWand);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK_CONNECTED);
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            int placedFirst = 0;
            for (int y = 0; y < 4; y++) {
                for (BlockPos cell : squarePerimeter) {
                    if (level.getBlockState(cell.above(y)).is(Blocks.OAK_PLANKS)) placedFirst++;
                }
            }
            test.assertTrue(placedFirst == 32, "First pass should stop at wooden wand limit 32, placed " + placedFirst);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK_CONNECTED);
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            int placedSecond = 0;
            for (int y = 0; y < 4; y++) {
                for (BlockPos cell : squarePerimeter) {
                    if (level.getBlockState(cell.above(y)).is(Blocks.OAK_PLANKS)) placedSecond++;
                }
            }
            test.assertTrue(placedSecond == 48, "Second pass should place remaining 16 blocks, total " + placedSecond);
            press(player, WandsMod.WandKeys.UNDO);
            int afterUndo = 0;
            for (int y = 0; y < 4; y++) {
                for (BlockPos cell : squarePerimeter) {
                    if (level.getBlockState(cell.above(y)).is(Blocks.OAK_PLANKS)) afterUndo++;
                }
            }
            test.assertTrue(afterUndo == 32, "Creative undo should revert the entire second pass in one transaction, remaining " + afterUndo);
            test.succeed();
        } finally {
            for (int x = 0; x <= 10; x++) {
                for (int z = 0; z <= 4; z++) {
                    for (int y = -1; y <= 4; y++) {
                        level.setBlockAndUpdate(origin.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void extrudeConnectedSameColorGraphBoundariesAndMixedColors(GameTestHelper test) {
        BlockPos origin = new BlockPos(0, 48, 0);
        var layout = new ChalkLayout();

        // Drawing 0: Mixed-color closed 4x4 square on UP face at y=48:
        // edge 0: (0,0)->(4,0) RED
        // edge 1: (4,0)->(4,4) RED
        // edge 2: (4,4)->(0,4) YELLOW  <-- color boundary!
        // edge 3: (0,4)->(0,0) RED
        layout.applyPoint(origin, ChalkColor.RED, Direction.UP);
        layout.applyPoint(origin.east(4), ChalkColor.RED, Direction.UP);
        layout.applyPoint(origin.east(4).south(4), ChalkColor.RED, Direction.UP);
        layout.applyPoint(origin.south(4), ChalkColor.YELLOW, Direction.UP);
        layout.applyPoint(origin, ChalkColor.RED, Direction.UP);

        // Drawing 1: Open RED T-join stem starting at midpoint (2,0) of edge 0 going north to (2,-3).
        layout.applyPoint(origin.east(2), ChalkColor.RED, Direction.UP);
        layout.applyPoint(origin.east(2).north(3), ChalkColor.RED, Direction.UP);
        layout.finish();

        // Drawing 2: Open RED diagonal from (2,-3) to (6,-1) (shared endpoint with Drawing 1).
        layout.applyPoint(origin.east(2).north(3), ChalkColor.RED, Direction.UP);
        layout.applyPoint(origin.east(6).north(1), ChalkColor.RED, Direction.UP);
        layout.finish();

        // Drawing 3: Open RED T-join onto the diagonal Drawing 2 at its midpoint (4,-2) going east to (7,-2).
        layout.applyPoint(origin.east(4).north(2), ChalkColor.RED, Direction.UP);
        layout.applyPoint(origin.east(7).north(2), ChalkColor.RED, Direction.UP);
        layout.finish();

        // Drawing 4: Plain X-crossing RED line across Drawing 1's stem ((0,-1)->(3,-1) crosses (2,0)->(2,-3) at (2,-1) with NO endpoint).
        layout.applyPoint(origin.north(1), ChalkColor.RED, Direction.UP);
        layout.applyPoint(origin.east(3).north(1), ChalkColor.RED, Direction.UP);
        layout.finish();

        // Drawing 5: 1-block gap RED line at (5,0)->(8,0) (gap from (4,0)).
        layout.applyPoint(origin.east(5), ChalkColor.RED, Direction.UP);
        layout.applyPoint(origin.east(8), ChalkColor.RED, Direction.UP);
        layout.finish();

        // Drawing 6: Nearer parallel RED line on UP face at y=49 (different plane w!).
        layout.applyPoint(origin.above(), ChalkColor.RED, Direction.UP);
        layout.applyPoint(origin.above().east(4), ChalkColor.RED, Direction.UP);
        layout.finish();

        // Drawing 7: Opposite signed face (DOWN) RED line at exact same coordinates y=48.
        layout.applyPoint(origin, ChalkColor.RED, Direction.DOWN);
        layout.applyPoint(origin.east(4), ChalkColor.RED, Direction.DOWN);
        layout.finish();

        // Traverse from Drawing 0, edge 0 (RED):
        // Must include: D0 edges 0,1,3 (3 RED edges, NOT edge 2 YELLOW) + D1 edge 0 (T-join) + D2 edge 0 (shared endpoint) + D3 edge 0 (diagonal T-join) = 6 edges.
        // Must exclude: D0 edge 2 (YELLOW), D4 (plain X-crossing), D5 (gap), D6 (parallel plane), D7 (opposite face).
        var redGroup = ExtrudeSelection.connectedEdges(layout, 0, 0);
        test.assertTrue(redGroup.size() == 6, "Expected 6 connected RED edges across drawings, got " + redGroup.size());
        var redSel = new ExtrudeSelection(0, 0, origin, origin.east(4), origin.below(), Direction.UP, true, redGroup);
        test.assertTrue(redSel.containsEdge(0, 0) && redSel.containsEdge(0, 1) && redSel.containsEdge(0, 3)
                        && redSel.containsEdge(1, 0) && redSel.containsEdge(2, 0) && redSel.containsEdge(3, 0),
                "Connected RED group must include all touching same-color edges via endpoints and T-joins");
        test.assertFalse(redSel.containsEdge(0, 2), "Color change to YELLOW must stop traversal");
        test.assertFalse(redSel.containsEdge(4, 0), "Plain X-crossing without an endpoint must not connect");
        test.assertFalse(redSel.containsEdge(5, 0), "A 1-block gap must not connect");
        test.assertFalse(redSel.containsEdge(6, 0), "Parallel geometry on a different plane must not connect");
        test.assertFalse(redSel.containsEdge(7, 0), "Opposite signed face must not connect");

        // Traverse from Drawing 0, edge 2 (YELLOW): must contain ONLY that single YELLOW edge.
        var yellowGroup = ExtrudeSelection.connectedEdges(layout, 0, 2);
        test.assertTrue(yellowGroup.size() == 1 && yellowGroup.getFirst().drawing() == 0 && yellowGroup.getFirst().edge() == 2,
                "Targeting the isolated YELLOW edge in a mixed-color outline must select only that edge");

        // Group encode/decode round-trip and validation.
        var decoded = ExtrudeSelection.decode(redSel.encode());
        test.assertTrue(redSel.equals(decoded) && decoded.connected() && decoded.edgeCount() == 6
                        && decoded.resolve(layout) == layout.drawings().getFirst(),
                "Connected ExtrudeSelection must round-trip encode/decode and resolve against layout");

        // Editing a secondary drawing in the group (erasing D3) must invalidate resolve().
        test.assertTrue(layout.delete(3), "Deleting secondary drawing in locked group should succeed");
        test.assertTrue(decoded.resolve(layout) == null,
                "Deleting a secondary drawing referenced by a locked group must invalidate resolve()");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void extrudeConnectedPreservesAllSixSignedFacesAndPreviewParity(GameTestHelper test) {
        var level = test.getLevel();
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.CREATIVE);
        ItemStack wandStack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "diamond_wand")));
        WandProps.setMode(wandStack, WandProps.Mode.EXTRUDE);
        WandProps.setAction(wandStack, WandProps.Action.PLACE);
        player.setItemInHand(InteractionHand.MAIN_HAND, wandStack);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS));
        var wand = PlayerWand.get(player);
        var wandItem = (WandItem) wandStack.getItem();

        BlockPos base = test.absolutePos(new BlockPos(4, 52, 4));
        player.setPos(base.getX() - 6.5, base.getY(), base.getZ() - 6.5);
        try {
            for (Direction face : Direction.values()) {
                int u0 = ChalkGeometry.u(base, face);
                int v0 = ChalkGeometry.v(base, face);
                int w0 = ChalkGeometry.w(base, face);
                BlockPos p0 = ChalkGeometry.pos(face, u0, v0, w0);
                BlockPos p1 = ChalkGeometry.pos(face, u0 + 2, v0, w0);
                BlockPos p2 = ChalkGeometry.pos(face, u0 + 2, v0 + 2, w0);
                BlockPos p3 = ChalkGeometry.pos(face, u0, v0 + 2, w0);
                BlockPos interior = ChalkGeometry.pos(face, u0 + 1, v0 + 1, w0);
                // T-join branch from midpoint of p0->p1 going in -v direction.
                BlockPos tMid = ChalkGeometry.pos(face, u0 + 1, v0, w0);
                BlockPos tEnd = ChalkGeometry.pos(face, u0 + 1, v0 - 2, w0);

                var layout = new ChalkLayout();
                layout.applyPoint(p0, ChalkColor.WHITE, face);
                layout.applyPoint(p1, ChalkColor.WHITE, face);
                layout.applyPoint(p2, ChalkColor.WHITE, face);
                layout.applyPoint(p3, ChalkColor.WHITE, face);
                layout.applyPoint(p0, ChalkColor.WHITE, face);
                layout.applyPoint(tMid, ChalkColor.WHITE, face);
                layout.applyPoint(tEnd, ChalkColor.WHITE, face);
                layout.finish();

                var group = ExtrudeSelection.connectedEdges(layout, 0, 0);
                var selection = new ExtrudeSelection(0, 0, p0, p1, p0.relative(face.getOpposite()),
                        face, true, group);
                var footprint = selection.footprint();
                // 3x3 closed perimeter (8) + 2 new cells of T-join (tMid deduplicated) = 10 unique cells.
                test.assertTrue(group.size() == 5 && footprint.size() == 10 && selection.length() == 10
                                && !footprint.contains(interior),
                        "Connected outline + T-join on " + face + " must have 5 edges and 10 deduplicated cells");
                for (BlockPos cell : footprint) {
                    level.setBlockAndUpdate(cell.relative(face.getOpposite()), Blocks.STONE.defaultBlockState());
                }

                var decoded = ExtrudeSelection.decode(selection.encode());
                test.assertTrue(selection.equals(decoded) && decoded.connected() && decoded.face() == face
                                && decoded.length() == 10 && decoded.resolve(layout) == layout.drawings().getFirst(),
                        "Connected ExtrudeSelection must round-trip and resolve on " + face);

                var wrongFace = new ExtrudeSelection(0, 0, p0, p1, p0.relative(face),
                        face.getOpposite(), true, group);
                test.assertTrue(wrongFace.resolve(layout) == null,
                        "Connected ExtrudeSelection must reject the opposite face on " + face);

                // Preview parity: collect expected cells via ExtrudeGeometry.forEachCell and compare against placement.
                var expectedCells = new HashSet<BlockPos>();
                ExtrudeGeometry.forEachCell(selection, 2, cell -> {
                    expectedCells.add(cell);
                    return true;
                });
                test.assertTrue(expectedCells.size() == 20, "Depth 2 over 10 unique columns must produce 20 unique cells on " + face);

                wand.doExtrude(player, level, wandStack, wandItem, selection, 2);
                for (BlockPos cell : expectedCells) {
                    test.assertTrue(level.getBlockState(cell).is(Blocks.OAK_PLANKS),
                            "Placed block must match preview cell " + cell + " on " + face);
                }
                for (BlockPos cell : footprint) {
                    test.assertTrue(level.getBlockState(cell.relative(face, 2)).isAir(),
                            "Depth 2 must stop after two outward layers on " + face);
                    test.assertTrue(level.getBlockState(cell.relative(face.getOpposite())).is(Blocks.STONE),
                            "Connected extrusion must never replace support blocks behind " + face);
                }
                test.assertTrue(level.getBlockState(interior).isAir()
                                && level.getBlockState(interior.relative(face, 1)).isAir(),
                        "Connected extrusion must leave interior empty on " + face);

                for (BlockPos cell : footprint) {
                    level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(cell.relative(face, 1), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(cell.relative(face.getOpposite()), Blocks.AIR.defaultBlockState());
                }
            }
            test.succeed();
        } finally {
            for (int x = -3; x <= 5; x++) {
                for (int y = -3; y <= 5; y++) {
                    for (int z = -3; z <= 5; z++) {
                        level.setBlockAndUpdate(base.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    private static int countWall(ServerPlayer player, BlockPos first, BlockPos end) {
        int count = 0;
        for (int x = first.getX(); x <= end.getX(); x++) {
            for (int y = 0; y < 5; y++) {
                if (player.level().getBlockState(new BlockPos(x, first.getY() + y, first.getZ())).is(Blocks.OAK_PLANKS)) count++;
            }
        }
        return count;
    }

    private static int height(ItemStack wand) {
        return WandProps.getVal(wand, WandProps.Value.EXTRUDE_HEIGHT);
    }

    private static void press(ServerPlayer player, WandsMod.WandKeys key) {
        WandsMod.process_keys(player, key.ordinal(), false, false);
    }

    private static void aim(ServerPlayer player, BlockPos position) {
        aim(player, Vec3.atBottomCenterOf(position).add(0, -0.002, 0));
    }

    private static void aim(ServerPlayer player, Vec3 target) {
        Vec3 direction = target.subtract(player.getEyePosition());
        player.setYRot((float) Math.toDegrees(Math.atan2(-direction.x, direction.z)));
        player.setXRot((float) Math.toDegrees(Math.atan2(-direction.y, Math.hypot(direction.x, direction.z))));
    }
}
