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
        player.getInventory().setItem(spareSlot, new ItemStack(Items.OAK_PLANKS, 16));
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
    public void extrudeWholeOutlineTogetherVsSeparateDeduplicatesCornersAndInvalidatesOnErase(GameTestHelper test) {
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
            // Drawing 0: closed 4x4 square with extrudeTogether = true.
            layout.applyPoint(origin, ChalkColor.WHITE, Direction.UP);
            layout.applyPoint(origin.east(3), ChalkColor.WHITE, Direction.UP);
            layout.applyPoint(origin.east(3).south(3), ChalkColor.WHITE, Direction.UP);
            layout.applyPoint(origin.south(3), ChalkColor.WHITE, Direction.UP);
            layout.applyPoint(origin, ChalkColor.WHITE, Direction.UP, true);

            // Drawing 1: closed 4x4 square with extrudeTogether = false (edge-by-edge).
            layout.applyPoint(sepOrigin, ChalkColor.YELLOW, Direction.UP);
            layout.applyPoint(sepOrigin.east(3), ChalkColor.YELLOW, Direction.UP);
            layout.applyPoint(sepOrigin.east(3).south(3), ChalkColor.YELLOW, Direction.UP);
            layout.applyPoint(sepOrigin.south(3), ChalkColor.YELLOW, Direction.UP);
            layout.applyPoint(sepOrigin, ChalkColor.YELLOW, Direction.UP, false);

            // Lock Drawing 0 (together), move beyond reach, and confirm height 2 -> exact 24 blocks & durability.
            player.setPos(origin.getX() + 1.5, origin.getY(), origin.getZ() - 2.5);
            aim(player, origin.east());
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(playerWand.extrusion != null && playerWand.extrusion.selection().whole()
                            && playerWand.extrusion.selection().edge() == -1
                            && playerWand.extrusion.selection().length() == 12,
                    "Targeting a together outline must lock the whole perimeter");

            player.setPos(origin.getX() + 1.5, origin.getY(), origin.getZ() - retreat - 0.5);
            player.setYRot(180);
            player.setXRot(0);
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            for (BlockPos cell : squarePerimeter) {
                test.assertTrue(level.getBlockState(cell).is(Blocks.OAK_PLANKS)
                                && level.getBlockState(cell.above()).is(Blocks.OAK_PLANKS),
                        "Together extrusion must place both layers at perimeter cell " + cell);
            }
            for (int x = 1; x <= 2; x++) {
                for (int z = 1; z <= 2; z++) {
                    test.assertTrue(level.getBlockState(origin.offset(x, 0, z)).isAir()
                                    && level.getBlockState(origin.offset(x, 1, z)).isAir(),
                            "Together extrusion must never fill the interior");
                }
            }
            test.assertTrue(player.getOffhandItem().isEmpty() && diamondWand.getDamageValue() == 24,
                    "Survival stock and durability must charge 24 unique perimeter cells with deduplicated corners");

            // Ordinary Chalk fill still fills the interior of the together outline.
            player.setGameMode(GameType.CREATIVE);
            WandProps.setMode(diamondWand, WandProps.Mode.DIRECTION);
            WandProps.setAction(diamondWand, WandProps.Action.PLACE);
            WandProps.setVal(diamondWand, WandProps.Value.REACH_DISTANCE, 10);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.BIRCH_PLANKS));
            player.setPos(origin.getX() + 1.5, origin.getY() + 3.0, origin.getZ() + 1.5);
            aim(player, Vec3.atBottomCenterOf(origin.east().south()).add(0, -0.002, 0));
            press(player, WandsMod.WandKeys.CHALK_BUILD);
            test.assertTrue(level.getBlockState(origin.east().south()).is(Blocks.BIRCH_PLANKS),
                    "Ordinary Chalk fill must remain intact on a together outline");

            // Drawing 1 (separate): locks only one edge and builds only that edge.
            WandProps.setMode(diamondWand, WandProps.Mode.EXTRUDE);
            WandProps.setVal(diamondWand, WandProps.Value.EXTRUDE_HEIGHT, 1);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS));
            player.setPos(sepOrigin.getX() + 1.5, sepOrigin.getY(), sepOrigin.getZ() - 2.5);
            aim(player, sepOrigin.east());
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(playerWand.extrusion != null && !playerWand.extrusion.selection().whole()
                            && playerWand.extrusion.selection().edge() == 0,
                    "Targeting an edge-by-edge outline must lock only one edge");
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            for (int x = 0; x <= 3; x++) {
                test.assertTrue(level.getBlockState(sepOrigin.east(x)).is(Blocks.OAK_PLANKS),
                        "Edge-by-edge extrusion must build the targeted edge");
            }
            test.assertTrue(level.getBlockState(sepOrigin.south()).isAir()
                            && level.getBlockState(sepOrigin.east(3).south()).isAir(),
                    "Edge-by-edge extrusion must not build adjoining edges");

            // Erasing an edge invalidates a previously locked whole outline.
            for (BlockPos cell : squarePerimeter) {
                level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(cell.above(), Blocks.AIR.defaultBlockState());
            }
            player.setPos(origin.getX() + 1.5, origin.getY(), origin.getZ() - 2.5);
            aim(player, origin.east());
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            test.assertTrue(playerWand.extrusion != null && playerWand.extrusion.selection().whole(),
                    "Whole outline should lock before erase");
            test.assertTrue(layout.erase(0, 0), "Erasing one edge reopens the together outline");
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            test.assertTrue(playerWand.extrusion == null && level.getBlockState(origin).isAir(),
                    "Erasing an edge must invalidate a locked whole outline before confirmation");

            // Restore and verify wooden wand placement cap (32) + second pass + Creative undo.
            test.assertTrue(layout.undo(), "Undo should restore the closed together outline");
            ItemStack woodWand = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "wooden_wand")));
            WandProps.setMode(woodWand, WandProps.Mode.EXTRUDE);
            WandProps.setAction(woodWand, WandProps.Action.PLACE);
            WandProps.setVal(woodWand, WandProps.Value.EXTRUDE_HEIGHT, 4);
            player.setItemInHand(InteractionHand.MAIN_HAND, woodWand);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
            press(player, WandsMod.WandKeys.EXTRUDE_CONFIRM);
            int placedFirst = 0;
            for (int y = 0; y < 4; y++) {
                for (BlockPos cell : squarePerimeter) {
                    if (level.getBlockState(cell.above(y)).is(Blocks.OAK_PLANKS)) placedFirst++;
                }
            }
            test.assertTrue(placedFirst == 32, "First pass should stop at wooden wand limit 32, placed " + placedFirst);
            press(player, WandsMod.WandKeys.EXTRUDE_LOCK);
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
            test.assertTrue(afterUndo == 32, "Creative undo should revert only the second pass, remaining " + afterUndo);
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
    public void extrudeWholeOutlinePreservesAllSixSignedFaces(GameTestHelper test) {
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

                var layout = new ChalkLayout();
                layout.applyPoint(p0, ChalkColor.WHITE, face);
                layout.applyPoint(p1, ChalkColor.WHITE, face);
                layout.applyPoint(p2, ChalkColor.WHITE, face);
                layout.applyPoint(p3, ChalkColor.WHITE, face);
                layout.applyPoint(p0, ChalkColor.WHITE, face, true);

                var perimeter = ExtrudeGeometry.perimeter(layout.drawings().getFirst().points(), face);
                test.assertTrue(perimeter.size() == 8 && !perimeter.contains(interior),
                        "3x3 closed outline on " + face + " must have 8 perimeter cells and exclude center");
                for (BlockPos cell : perimeter) {
                    level.setBlockAndUpdate(cell.relative(face.getOpposite()), Blocks.STONE.defaultBlockState());
                }

                var selection = new ExtrudeSelection(0, -1, p0, p3, p0.relative(face.getOpposite()),
                        face, layout.drawings().getFirst().points());
                var decoded = ExtrudeSelection.decode(selection.encode());
                test.assertTrue(selection.equals(decoded) && decoded.whole() && decoded.face() == face
                                && decoded.length() == 8 && decoded.resolve(layout) == layout.drawings().getFirst(),
                        "Whole-outline ExtrudeSelection must round-trip and resolve on " + face);

                var wrongFace = new ExtrudeSelection(0, -1, p0, p3, p0.relative(face),
                        face.getOpposite(), layout.drawings().getFirst().points());
                test.assertTrue(wrongFace.resolve(layout) == null,
                        "Whole-outline ExtrudeSelection must reject the opposite face on " + face);

                wand.doExtrude(player, level, wandStack, wandItem, selection, 2);
                for (BlockPos cell : perimeter) {
                    test.assertTrue(level.getBlockState(cell).is(Blocks.OAK_PLANKS)
                                    && level.getBlockState(cell.relative(face, 1)).is(Blocks.OAK_PLANKS),
                            "Whole-outline depth 2 must extrude outward along " + face + " at " + cell);
                    test.assertTrue(level.getBlockState(cell.relative(face, 2)).isAir(),
                            "Whole-outline depth 2 must stop after two layers on " + face);
                    test.assertTrue(level.getBlockState(cell.relative(face.getOpposite())).is(Blocks.STONE),
                            "Whole-outline extrusion must never replace support blocks behind " + face);
                }
                test.assertTrue(level.getBlockState(interior).isAir()
                                && level.getBlockState(interior.relative(face, 1)).isAir(),
                        "Whole-outline extrusion must leave interior empty on " + face);

                for (BlockPos cell : perimeter) {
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
