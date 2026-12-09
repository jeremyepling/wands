package net.nicguzzo.wands.wand;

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
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.chalk.ChalkColor;
import net.nicguzzo.wands.chalk.ChalkGeometry;
import net.nicguzzo.wands.chalk.ChalkLayout;
import net.nicguzzo.wands.chalk.ChalkService;
import net.nicguzzo.wands.chalk.ChalkTargeting;
import net.nicguzzo.wands.chalk.ConstructionGuideTool;
import net.nicguzzo.wands.items.ChalkItem;

public class ChalkGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkShapelessSurvivalRecipe(GameTestHelper test) {
        var level = test.getLevel();
        var recipeId = ResourceLocation.fromNamespaceAndPath("wands", "chalk");
        var ingredients = List.of(new ItemStack(Items.CLAY_BALL), new ItemStack(Items.BONE_MEAL));
        for (var order : List.of(ingredients, ingredients.reversed())) {
            var input = CraftingInput.of(2, 1, order);
            var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
            test.assertTrue(recipe.isPresent() && recipe.get().id().equals(recipeId),
                    "Clay and bone meal should match the registered Chalk recipe in either order");
            ItemStack result = recipe.get().value().assemble(input, level.registryAccess());
            test.assertTrue(result.is(chalkItem().getItem()) && result.getCount() == 1
                            && result.getMaxDamage() == 4096 && result.getDamageValue() == 0,
                    "Crafting should produce one fresh Chalk with high durability");
        }
        test.succeed();
    }
    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkEraseReopenResumeAndUndo(GameTestHelper test) {
        BlockPos a = point(1, 1);
        BlockPos b = point(7, 1);
        BlockPos c = point(7, 6);
        BlockPos d = point(1, 6);
        var layout = new ChalkLayout();

        test.assertTrue(layout.applyPoint(a) && layout.applyPoint(b), "First two distinct points should be accepted");
        test.assertFalse(layout.applyPoint(b), "Same point twice should not create a zero-length segment");
        test.assertFalse(layout.applyPoint(a), "Two points should not form a closed outline");
        test.assertFalse(layout.applyPoint(c.above()), "A drawing must keep its original elevation");
        test.assertTrue(layout.applyPoint(c) && layout.applyPoint(d) && layout.applyPoint(a), "Four-corner outline should close");
        test.assertTrue(layout.active() == null && layout.drawings().get(0).edgeCount() == 4,
                "Closing should finish the active drawing and preserve its closing edge");

        test.assertTrue(layout.erase(0, 0), "Erasing one edge of a closed outline should succeed");
        test.assertTrue(layout.drawings().get(0).points().equals(List.of(b, c, d, a))
                        && !layout.drawings().get(0).closed(),
                "Erasing must open the outline and keep the other three edges in order");
        test.assertTrue(layout.resume(0, b) && layout.active().last().equals(b),
                "Right-clicking the first endpoint should reverse and resume the open outline");
        test.assertTrue(layout.applyPoint(a) && layout.drawings().get(0).closed(),
                "Resuming and targeting the other endpoint should close the repaired outline");
        test.assertTrue(layout.undo() && layout.active() != null && layout.active().last().equals(b),
                "Undoing closure should restore the active open drawing");
        test.assertTrue(layout.finish() && layout.active() == null && layout.drawings().get(0).edgeCount() == 3,
                "Finishing should keep committed edges and clear the active preview");
        test.assertTrue(layout.erase(0, 1) && layout.drawings().size() == 2
                        && layout.drawings().stream().allMatch(drawing -> drawing.edgeCount() == 1 && !drawing.closed()),
                "Erasing an interior edge should leave both independent pieces");
        test.assertTrue(layout.delete(0) && layout.drawings().size() == 1 && layout.undo() && layout.drawings().size() == 2,
                "Deleting a drawing should preserve other drawings and support undo");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkConcaveFillAndCrossingGuards(GameTestHelper test) {
        var concave = List.of(point(0, 0), point(8, 0), point(8, 3), point(3, 3), point(3, 8), point(0, 8));
        var lShape = close(concave);
        test.assertTrue(lShape.drawings().get(0).fillable(), "A concave L-shaped outline should be eligible to fill");
        assertRasterMatchesPointInPolygon(test, lShape.drawings().get(0));
        var diagonalNotch = List.of(point(-26, 48), point(-17, 48), point(-17, 56), point(-20, 56),
                point(-22, 51), point(-25, 56), point(-26, 56));
        assertRasterMatchesPointInPolygon(test, close(diagonalNotch).drawings().get(0));
        int footprintCells = 0;
        for (int x = 0; x <= 8; x++) {
            for (int z = 0; z <= 8; z++) {
                boolean expected = x <= 3 || z <= 3;
                boolean actual = ChalkGeometry.contains(concave, x + 0.5, z + 0.5);
                test.assertTrue(expected == actual, "Unexpected L-shaped footprint membership at " + x + ", " + z);
                if (actual) footprintCells++;
            }
        }
        test.assertTrue(footprintCells == 56, "L-shaped footprint must include its boundary and exclude the missing corner");

        var crossed = List.of(point(0, 0), point(7, 5), point(0, 5), point(5, 0));
        var draft = new ChalkLayout();
        for (BlockPos p : crossed) {
            test.assertTrue(draft.applyPoint(p), "Crossing guide segments should remain editable");
        }
        test.assertTrue(draft.applyPoint(crossed.getFirst()) && draft.drawings().get(0).closed(),
                "Crossing geometry may be stored as a closed drawing");
        test.assertFalse(draft.drawings().get(0).fillable(), "Crossing outline must never be eligible to fill");
        test.assertFalse(ChalkGeometry.simple(List.of(point(0, 0), point(0, 7), point(0, 2), point(3, 0))),
                "A collinear edge that doubles back must not count as simple");

        List<BlockPos> line = ChalkGeometry.line(point(1, 1), point(5, 3));
        test.assertTrue(line.equals(List.of(point(1, 1), point(2, 2), point(3, 2), point(4, 3), point(5, 3))),
                "A diagonal should map to the same contiguous block positions as its preview");
        test.assertTrue(line.equals(ChalkGeometry.line(point(5, 3), point(1, 1))),
                "Resuming an outline in the opposite direction must preserve the diagonal's placement cells");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkSerializationRetainsCommittedAndActiveDrawings(GameTestHelper test) {
        var layout = new ChalkLayout();
        BlockPos a = new BlockPos(-27, -36, 14);
        BlockPos b = a.east(6);
        BlockPos c = b.north(5);
        test.assertTrue(layout.applyPoint(a) && layout.applyPoint(b) && layout.applyPoint(c) && layout.applyPoint(a),
                "Closed drawing at negative coordinates should be accepted");

        BlockPos next = new BlockPos(3, 108, -12);
        test.assertTrue(layout.applyPoint(next) && layout.applyPoint(next.south(4)),
                "Different drawings may have independent elevations");
        int[] encoded = layout.save();
        var restored = ChalkLayout.load(encoded);
        test.assertTrue(restored.drawings().equals(layout.drawings()) && restored.activeIndex() == 1,
                "Reload must restore both drawings and the active endpoint");
        test.assertTrue(restored.applyPoint(next.east(4).south(4))
                        && restored.active().last().equals(next.east(4).south(4)),
                "A restored open drawing should remain editable");
        test.assertTrue(ChalkLayout.load(new int[]{1, 0, 1, 0, 512, 0}).drawings().isEmpty(),
                "Truncated persistence data should be safely rejected");
        test.assertTrue(ChalkLayout.load(new int[]{0, 0, 0}).drawings().isEmpty(),
                "Unknown persistence versions should be safely rejected");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkOverlayRequiresCompatibleMainHandItem(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        ItemStack chalk = chalkItem();
        ItemStack wand = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "stone_wand")));
        player.getInventory().setItem(12, chalk.copy());
        player.setItemInHand(InteractionHand.OFF_HAND, wand.copy());
        for (var item : List.of(Items.IRON_PICKAXE, Items.IRON_SWORD, Items.DIRT, Items.BREAD)) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
            test.assertFalse(ConstructionGuideTool.showsGuides(player), item + " should hide construction guides");
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        test.assertFalse(ConstructionGuideTool.showsGuides(player), "An empty main hand should hide owned guides");
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        test.assertTrue(ConstructionGuideTool.showsGuides(player), "A selected wand should show construction guides");
        player.setItemInHand(InteractionHand.MAIN_HAND, chalk);
        test.assertTrue(ConstructionGuideTool.showsGuides(player), "Selected Chalk should show construction guides");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkRaycastRangeAndSolidOcclusion(GameTestHelper test) {
        var level = test.getLevel();
        BlockPos origin = test.absolutePos(new BlockPos(1, 32, 1));
        var player = test.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, chalkItem());
        player.setPos(origin.getX() + 0.01, origin.getY(), origin.getZ() + 0.5);
        player.setXRot(0);
        player.setYRot(-90);
        for (int x = 0; x <= 48; x += 8) {
            level.getChunkAt(origin.east(x));
        }
        level.getChunkAt(origin.west());
        var hitPos = origin.east(40).above();
        var outside = hitPos.east();
        var wall = origin.east(7).above();
        level.setBlockAndUpdate(hitPos, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(outside, Blocks.STONE.defaultBlockState());

        var hit = ChalkTargeting.clip(level, player, 40);
        test.assertTrue(hit != null && hit.getBlockPos().equals(hitPos),
                "A survival player should target the stone face 39.99 blocks away");
        player.setPos(origin.getX() - 0.01, origin.getY(), origin.getZ() + 0.5);
        test.assertTrue(ChalkTargeting.clip(level, player, 40) == null, "A stone face at 40.01 blocks must be rejected");
        player.setPos(origin.getX() + 0.01, origin.getY(), origin.getZ() + 0.5);
        test.assertTrue(ChalkTargeting.clip(level, player, 39) == null, "Configured range below the target should reject it");
        test.assertTrue(player.blockInteractionRange() < 10, "Chalk must not modify vanilla survival block reach");
        player.setGameMode(GameType.CREATIVE);
        hit = ChalkTargeting.clip(level, player, 40);
        test.assertTrue(hit != null && hit.getBlockPos().equals(hitPos), "Creative targeting should use the same Chalk range");
        level.setBlockAndUpdate(wall, Blocks.BLACK_CONCRETE.defaultBlockState());
        hit = ChalkTargeting.clip(level, player, 40);
        test.assertTrue(hit != null && hit.getBlockPos().equals(wall), "Intervening solid geometry must be hit first");
        level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(hitPos, Blocks.AIR.defaultBlockState());
        test.assertTrue(ChalkTargeting.clip(level, player, 40) == null, "A face past 40 blocks must not be a Chalk target");
        level.setBlockAndUpdate(outside, Blocks.AIR.defaultBlockState());
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkLongDistanceSnapAndFreePlacement(GameTestHelper test) {
        var level = test.getLevel();
        BlockPos origin = test.absolutePos(new BlockPos(1, 35, 1));
        BlockPos first = origin.east(37).above();
        BlockPos neighbor = first.south();
        level.setBlockAndUpdate(first.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(neighbor.below(), Blocks.STONE.defaultBlockState());
        for (int x = 0; x <= 48; x += 8) {
            level.getChunkAt(origin.east(x));
            level.getChunkAt(origin.east(x).south());
        }
        var player = test.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, chalkItem());
        player.setPos(origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5);
        aim(player, Vec3.atBottomCenterOf(first).add(0, -0.002, 0.54));

        var layout = new ChalkLayout();
        test.assertTrue(layout.applyPoint(first) && layout.applyPoint(first.west(6).north(4))
                        && layout.applyPoint(first.west(8).south(3)), "Three committed vertices should be available");
        var snapped = ChalkTargeting.pick(level, player, layout, 40, false);
        test.assertTrue(snapped != null && snapped.valid() && snapped.hit().getBlockPos().equals(neighbor.below())
                        && snapped.snap() == ChalkTargeting.Snap.CLOSE && snapped.point().equals(first),
                "Aiming into a neighboring cell at 37 blocks should snap back to the closing point");
        var free = ChalkTargeting.pick(level, player, layout, 40, true);
        test.assertTrue(free != null && free.valid() && free.snap() == ChalkTargeting.Snap.NONE
                        && free.point().equals(neighbor), "The free-placement modifier should preserve the exact new cell");
        aim(player, Vec3.atBottomCenterOf(first).add(0, -0.002, 0));
        var exact = ChalkTargeting.pick(level, player, layout, 40, true);
        test.assertTrue(exact != null && exact.valid() && exact.snap() == ChalkTargeting.Snap.CLOSE
                        && exact.point().equals(first), "Directly targeting the first point must close even with free placement");
        test.assertTrue(layout.applyPoint(exact.point()) && layout.drawings().get(0).closed(),
                "Committing the displayed snap should close the drawing");
        level.setBlockAndUpdate(first.below(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(neighbor.below(), Blocks.AIR.defaultBlockState());
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkServerRejectsRangeAndIsolatesPlayerOwnership(GameTestHelper test) {
        var level = test.getLevel();
        var owner = test.makeMockServerPlayerInLevel();
        var guest = test.makeMockServerPlayerInLevel();
        test.assertFalse(owner.getUUID().equals(guest.getUUID()), "The fixture requires two distinct player identities");
        PlayerWand.add_player(owner);
        PlayerWand.add_player(guest);
        BlockPos origin = test.absolutePos(new BlockPos(1, 38, 1));
        BlockPos permitted = origin.east(36).above();
        BlockPos outOfRange = origin.east(41).above();
        BlockPos secondPoint = origin.east(31).south(3).above();
        int previousRange = WandsMod.config.chalk_reach;
        try {
            WandsMod.config.chalk_reach = 40;
            for (int x = 0; x <= 48; x += 8) level.getChunkAt(origin.east(x));
            for (ServerPlayer player : List.of(owner, guest)) {
                player.setGameMode(GameType.SURVIVAL);
                player.setPos(origin.getX() + 0.01, origin.getY(), origin.getZ() + 0.5);
                player.setXRot(0);
                player.setYRot(-90);
            }
            owner.setItemInHand(InteractionHand.MAIN_HAND, chalkItem());
            owner.getInventory().setItem(12, new ItemStack(Items.REDSTONE, 3));
            level.setBlockAndUpdate(outOfRange, Blocks.STONE.defaultBlockState());
            press(owner, WandsMod.WandKeys.CHALK_DRAW);
            test.assertTrue(ChalkService.layout(owner).drawings().isEmpty(),
                    "A client draw command cannot commit a position outside the configured range");
            level.setBlockAndUpdate(permitted, Blocks.STONE.defaultBlockState());
            press(owner, WandsMod.WandKeys.CHALK_DRAW);
            var ownLayout = ChalkService.layout(owner);
            test.assertTrue(ownLayout.active() != null && ownLayout.active().first().equals(permitted.west()),
                    "Server must commit its own exact raycast result inside reach");
            ItemStack chalk = owner.getMainHandItem();
            test.assertTrue(chalk.getMaxDamage() == 4096 && chalk.getDamageValue() == 0,
                    "Chalk should have high durability and starting a guide should cost none");
            level.setBlockAndUpdate(secondPoint, Blocks.STONE.defaultBlockState());
            aim(owner, Vec3.atCenterOf(secondPoint));
            press(owner, WandsMod.WandKeys.CHALK_DRAW);
            test.assertTrue(ownLayout.active().edgeCount() == 1 && chalk.getDamageValue() == 1 && chalk.getCount() == 1,
                    "A committed segment should spend exactly one Chalk durability");
            test.assertTrue(owner.getInventory().getItem(12).is(Items.REDSTONE)
                            && owner.getInventory().getItem(12).getCount() == 3,
                    "Drawing must not consume any inventory material");
            String dimension = ChalkService.dimension(level);
            var serialized = ChalkService.guides(PlayerWand.get(owner).player_data);
            test.assertTrue(ChalkService.read(serialized.copy(), dimension).drawings().equals(ownLayout.drawings()),
                    "A legitimate server action should update the owner’s per-dimension persistent data");
            test.assertTrue(ChalkService.read(serialized, "different_dimension").drawings().isEmpty(),
                    "A guide stored in this dimension must not appear in another dimension");

            guest.setItemInHand(InteractionHand.MAIN_HAND, chalkItem());
            press(guest, WandsMod.WandKeys.UNDO);
            press(guest, WandsMod.WandKeys.CHALK_ERASE);
            test.assertTrue(ChalkService.layout(guest).drawings().isEmpty() && ownLayout.active() != null,
                    "A second player must not receive or mutate the first player's drawing");
            guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            guest.setItemInHand(InteractionHand.OFF_HAND, chalkItem());
            press(guest, WandsMod.WandKeys.CHALK_DRAW);
            test.assertTrue(ChalkService.layout(guest).drawings().isEmpty(),
                    "A forged draw command with Chalk only in the offhand must be ignored");
            test.succeed();
        } finally {
            level.setBlockAndUpdate(permitted, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(outOfRange, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(secondPoint, Blocks.AIR.defaultBlockState());
            WandsMod.config.chalk_reach = previousRange;
            PlayerWand.remove_player(owner);
            PlayerWand.remove_player(guest);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkWandFillSurvivalPartialMaterialAccounting(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.SURVIVAL);
        var stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "diamond_wand")));
        WandProps.setMode(stack, WandProps.Mode.DIRECTION);
        WandProps.setAction(stack, WandProps.Action.PLACE);
        WandProps.setVal(stack, WandProps.Value.REACH_DISTANCE, 10);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS, 5));
        player.getInventory().setItem(12, new ItemStack(Items.BIRCH_PLANKS, 6));
        BlockPos start = test.absolutePos(new BlockPos(1, 34, 1));
        BlockPos blocked = start.east(2);
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                level.setBlockAndUpdate(start.offset(x, -1, z), Blocks.STONE.defaultBlockState());
            }
        }
        level.setBlockAndUpdate(blocked, Blocks.BEDROCK.defaultBlockState());
        player.setPos(start.getX() - 1.5, start.getY(), start.getZ() + 2.5);
        for (int x = -4; x <= 16; x += 4) level.getChunkAt(start.offset(x, 0, 2));
        aim(player, Vec3.atBottomCenterOf(start.east().south(2)).add(0, -0.002, 0));

        var layout = ChalkService.layout(player);
        layout.applyPoint(start);
        layout.applyPoint(start.east(4));
        layout.applyPoint(start.east(4).south(4));
        layout.applyPoint(start.south(4));
        layout.applyPoint(start);
        float previousXp = WandsMod.config.blocks_per_xp;
        try {
            WandsMod.config.blocks_per_xp = 0;
            var selected = ChalkTargeting.buildTarget(level, player, layout, ChalkTargeting.wandRange(player));
            test.assertTrue(selected != null && selected.fill(),
                    "The crosshair should resolve to the guide interior");
            press(player, WandsMod.WandKeys.CHALK_BUILD);
            int placed = 0;
            for (int x = 0; x < 5; x++) {
                for (int z = 0; z < 5; z++) {
                    if (level.getBlockState(start.offset(x, 0, z)).is(Blocks.OAK_PLANKS)) placed++;
                }
            }
            test.assertTrue(placed == 5 && player.getOffhandItem().isEmpty(),
                    "Limited survival stock must produce exactly five placed planks and a five-plank debit");
            test.assertTrue(stack.getDamageValue() == placed,
                    "The wand must spend durability only on successful guide placements");
            test.assertTrue(player.getInventory().getItem(12).getCount() == 6
                            && level.getBlockState(blocked).is(Blocks.BEDROCK),
                    "A fill must preserve existing construction and unrelated building materials");
            test.assertTrue(layout.drawings().size() == 1 && layout.drawings().get(0).closed(),
                    "Building from the guide must keep it available for future work");
            test.succeed();
        } finally {
            for (int x = 0; x < 5; x++) {
                for (int z = 0; z < 5; z++) {
                    level.setBlockAndUpdate(start.offset(x, 0, z), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(start.offset(x, -1, z), Blocks.AIR.defaultBlockState());
                }
            }
            WandsMod.config.blocks_per_xp = previousXp;
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkColorsSurviveMigrationEraseResumeAndUndo(GameTestHelper test) {
        BlockPos a = point(1, 1);
        BlockPos b = point(7, 1);
        BlockPos c = point(7, 6);
        BlockPos d = point(1, 6);
        int[] oldData = {1, -1, 1, 1, 4, 1, 2, 1, 7, 2, 1, 7, 2, 6, 1, 2, 6};
        var layout = ChalkLayout.load(oldData);
        var migrated = layout.drawings().getFirst();
        test.assertTrue(migrated.points().equals(List.of(a, b, c, d)) && migrated.closed(),
                "A version-one closed drawing should retain its exact points");
        assertColors(test, migrated, ChalkColor.WHITE, ChalkColor.WHITE, ChalkColor.WHITE, ChalkColor.WHITE);

        test.assertTrue(layout.erase(0, 0) && layout.resume(0, a) && layout.applyPoint(b, ChalkColor.YELLOW),
                "A migrated drawing can replace an erased white edge with a colored one");
        assertColors(test, layout.drawings().getFirst(), ChalkColor.WHITE, ChalkColor.WHITE, ChalkColor.WHITE, ChalkColor.YELLOW);
        BlockPos e = point(12, 3);
        BlockPos f = point(16, 6);
        BlockPos g = point(19, 6);
        test.assertTrue(layout.applyPoint(e, ChalkColor.RED) && layout.applyPoint(f, ChalkColor.LIGHT_BLUE)
                        && layout.applyPoint(g, ChalkColor.PURPLE), "Mixed-color open drawing should be accepted");
        var loaded = ChalkLayout.load(layout.save());
        test.assertTrue(loaded.drawings().equals(layout.drawings()) && loaded.activeIndex() == 1,
                "The color-aware format should preserve a migrated drawing and an active drawing");
        test.assertTrue(loaded.finish() && loaded.resume(1, e) && loaded.active().points().equals(List.of(g, f, e)),
                "Resuming from the first point should reverse the open drawing");
        assertColors(test, loaded.active(), ChalkColor.PURPLE, ChalkColor.LIGHT_BLUE);
        test.assertTrue(loaded.erase(1, 0), "Erase the purple segment only");
        assertColors(test, loaded.active(), ChalkColor.LIGHT_BLUE);
        test.assertTrue(loaded.undo(), "Undo the erase");
        assertColors(test, loaded.active(), ChalkColor.PURPLE, ChalkColor.LIGHT_BLUE);
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkServerCyclesAndSamplesWithoutChangingActiveDrawing(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.SURVIVAL);
        ItemStack chalk = chalkItem();
        player.setItemInHand(InteractionHand.MAIN_HAND, chalk);
        var layout = ChalkService.layout(player);
        BlockPos first = test.absolutePos(new BlockPos(1, 34, 3));
        BlockPos last = first.east(6);
        BlockPos sample = first.east(3);
        BlockPos active = last.south(4);
        BlockPos continuation = active.east(2);
        try {
            level.setBlockAndUpdate(sample.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(continuation.below(), Blocks.STONE.defaultBlockState());
            player.setPos(sample.getX() + 0.5, sample.getY(), sample.getZ() - 2.5);
            test.assertTrue(ChalkItem.color(chalk) == ChalkColor.WHITE, "Fresh Chalk should default to white");
            press(player, WandsMod.WandKeys.CHALK_COLOR_PREVIOUS);
            test.assertTrue(ChalkItem.color(chalk) == ChalkColor.PURPLE, "Scrolling back from white should wrap");
            for (ChalkColor color : ChalkColor.values()) {
                press(player, WandsMod.WandKeys.CHALK_COLOR_NEXT);
                test.assertTrue(ChalkItem.color(chalk) == color, "Unexpected next color, expected " + color);
            }

            layout.applyPoint(first, ChalkColor.YELLOW);
            layout.applyPoint(last, ChalkColor.YELLOW);
            layout.finish();
            layout.applyPoint(active, ChalkColor.RED);
            aim(player, Vec3.atBottomCenterOf(sample).add(0, -0.002, 0));
            press(player, WandsMod.WandKeys.CHALK_COLOR_SAMPLE);
            test.assertTrue(ChalkItem.color(chalk) == ChalkColor.YELLOW && chalk.getDamageValue() == 0,
                    "Sampling should copy the selected edge's color without using Chalk durability");
            test.assertTrue(layout.active().points().equals(List.of(active)),
                    "Sampling another drawing should preserve the active guide");
            aim(player, Vec3.atBottomCenterOf(continuation).add(0, -0.002, 0));
            press(player, WandsMod.WandKeys.CHALK_DRAW);
            test.assertTrue(layout.active().points().equals(List.of(active, continuation)),
                    "Drawing after sampling should continue the original guide");
            assertColors(test, layout.active(), ChalkColor.YELLOW);
            test.assertTrue(chalk.getDamageValue() == 1, "Only the new segment should use Chalk durability");
            test.succeed();
        } finally {
            level.setBlockAndUpdate(sample.below(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(continuation.below(), Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkPersistencePreservesAllSixFacesAndDefaultsLegacyToUp(GameTestHelper test) {
        var layout = new ChalkLayout();
        for (Direction face : Direction.values()) {
            BlockPos start = new BlockPos(-12, 24, -8);
            BlockPos uStep = ChalkGeometry.pos(face, ChalkGeometry.u(start, face) + 4, ChalkGeometry.v(start, face),
                    ChalkGeometry.w(start, face));
            BlockPos uvStep = ChalkGeometry.pos(face, ChalkGeometry.u(start, face) + 4, ChalkGeometry.v(start, face) + 3,
                    ChalkGeometry.w(start, face));
            BlockPos vStep = ChalkGeometry.pos(face, ChalkGeometry.u(start, face), ChalkGeometry.v(start, face) + 3,
                    ChalkGeometry.w(start, face));

            test.assertTrue(layout.applyPoint(start, ChalkColor.RED, face), "Start point should be accepted on " + face);
            test.assertFalse(layout.applyPoint(uStep, ChalkColor.RED, face.getOpposite()),
                    "Active drawing must not switch faces partway through");
            test.assertFalse(layout.applyPoint(uStep.relative(face), ChalkColor.RED, face),
                    "Active drawing must stay in its captured plane on " + face);
            test.assertTrue(layout.applyPoint(uStep, ChalkColor.YELLOW, face)
                            && layout.applyPoint(uvStep, ChalkColor.LIGHT_BLUE, face)
                            && layout.applyPoint(vStep, ChalkColor.GREEN, face),
                    "Coplanar points should be accepted on " + face);
            if (face != Direction.EAST) {
                test.assertTrue(layout.applyPoint(start, ChalkColor.PURPLE, face),
                        "Closing should succeed on " + face);
                var closed = layout.drawings().getLast();
                test.assertTrue(closed.closed() && closed.fillable() && closed.face() == face,
                        "Closed simple outline should preserve face " + face);
            }
        }

        var restored = ChalkLayout.load(layout.save());
        test.assertTrue(restored.drawings().equals(layout.drawings()) && restored.activeIndex() == layout.activeIndex(),
                "V3 persistence should preserve all six faces, colors, and active drawing");
        for (int i = 0; i < Direction.values().length; i++) {
            test.assertTrue(restored.drawings().get(i).face() == Direction.values()[i],
                    "Restored face mismatch at index " + i);
        }

        // Verify erase, resume, and undo preserve a non-UP face.
        test.assertTrue(restored.finish() && restored.erase(2, 0) && restored.drawings().get(2).face() == Direction.NORTH,
                "Erasing an edge on a NORTH drawing must preserve its face");
        BlockPos reopenEnd = restored.drawings().get(2).first();
        test.assertTrue(restored.resume(2, reopenEnd) && restored.active().face() == Direction.NORTH,
                "Resuming a NORTH drawing must preserve its face");
        test.assertTrue(restored.undo() && restored.drawings().get(2).face() == Direction.NORTH,
                "Undoing resume must keep the drawing's face");

        // Legacy v1 and v2 formats must decode with Direction.UP.
        int[] v1 = {1, -1, 1, 1, 3, 0, 5, 0, 4, 5, 0, 4, 5, 4};
        var loadedV1 = ChalkLayout.load(v1);
        test.assertTrue(loadedV1.drawings().size() == 1 && loadedV1.drawings().getFirst().face() == Direction.UP,
                "Legacy v1 data must default to UP");

        int[] v2 = {2, -1, 1, 0, 2, 0, 5, 0, 4, 5, 0, ChalkColor.YELLOW.id()};
        var loadedV2 = ChalkLayout.load(v2);
        test.assertTrue(loadedV2.drawings().size() == 1 && loadedV2.drawings().getFirst().face() == Direction.UP
                        && loadedV2.drawings().getFirst().edgeColor(0) == ChalkColor.YELLOW,
                "Legacy v2 data must default to UP and preserve colors");

        int[] badFace = {3, -1, 1, 0, 9, 2, 0, 5, 0, 4, 5, 0, ChalkColor.WHITE.id()};
        test.assertTrue(ChalkLayout.load(badFace).drawings().isEmpty(),
                "Out-of-range face IDs in v3 persistence data must be rejected");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkPlayerTargetingSideAndUndersideCapturesFaceAndStaysPlanar(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.CREATIVE);
        player.setItemInHand(InteractionHand.MAIN_HAND, chalkItem());

        BlockPos origin = test.absolutePos(new BlockPos(2, 34, 6));
        // A 4x4 stone wall at z = origin.z + 2 (NORTH face points toward -Z).
        BlockPos wallBase = origin.south(2);
        // A 4x4 stone ceiling at y = origin.y + 4 (DOWN face points toward -Y).
        BlockPos ceilingBase = origin.above(4);
        BlockPos floorBlock = origin.below();
        try {
            for (int x = 0; x < 4; x++) {
                for (int y = 0; y < 4; y++) {
                    level.setBlockAndUpdate(wallBase.offset(x, y, 0), Blocks.STONE.defaultBlockState());
                }
                for (int z = -2; z <= 1; z++) {
                    level.setBlockAndUpdate(ceilingBase.offset(x, 0, z), Blocks.STONE.defaultBlockState());
                }
            }
            level.setBlockAndUpdate(floorBlock, Blocks.STONE.defaultBlockState());
            player.setPos(origin.getX() + 1.5, origin.getY(), origin.getZ() - 1.5);

            // 1. First click on NORTH wall captures Direction.NORTH in the first exterior layer.
            BlockPos wallFirst = wallBase.offset(0, 1, 0);
            BlockPos wallSecond = wallBase.offset(2, 3, 0);
            aim(player, Vec3.atCenterOf(wallFirst).add(0, 0, -0.5));
            press(player, WandsMod.WandKeys.CHALK_DRAW);
            var layout = ChalkService.layout(player);
            test.assertTrue(layout.active() != null && layout.active().face() == Direction.NORTH
                            && layout.active().first().equals(wallFirst.north()),
                    "First click on a NORTH wall must capture Direction.NORTH in the exterior layer");

            // 2. Aiming at the floor (UP face) must not switch or wrap planes mid-drawing.
            aim(player, Vec3.atCenterOf(floorBlock).add(0, 0.5, 0));
            var wrongFace = ChalkTargeting.pick(level, player, layout, ChalkService.range(), true);
            test.assertTrue(wrongFace != null && !wrongFace.valid(),
                    "Targeting an incompatible face during an active side drawing must be invalid");
            press(player, WandsMod.WandKeys.CHALK_DRAW);
            test.assertTrue(layout.active().points().size() == 1 && layout.active().face() == Direction.NORTH,
                    "Clicking an incompatible face must not commit a point or switch planes");

            // 3. Second click on NORTH wall commits a planar vertical segment.
            aim(player, Vec3.atCenterOf(wallSecond).add(0, 0, -0.5));
            press(player, WandsMod.WandKeys.CHALK_DRAW);
            test.assertTrue(layout.active().points().equals(List.of(wallFirst.north(), wallSecond.north()))
                            && layout.active().face() == Direction.NORTH,
                    "Second click on the same NORTH wall must commit a planar edge");
            layout.finish();

            // 4. Underside (DOWN) ceiling drawing captures Direction.DOWN beneath the ceiling.
            BlockPos ceilFirst = ceilingBase.offset(0, 0, -1);
            BlockPos ceilSecond = ceilingBase.offset(2, 0, 1);
            aim(player, Vec3.atCenterOf(ceilFirst).add(0, -0.5, 0));
            press(player, WandsMod.WandKeys.CHALK_DRAW);
            test.assertTrue(layout.active() != null && layout.active().face() == Direction.DOWN
                            && layout.active().first().equals(ceilFirst.below()),
                    "First click on a ceiling underside must capture Direction.DOWN in the layer below");
            aim(player, Vec3.atCenterOf(ceilSecond).add(0, -0.5, 0));
            press(player, WandsMod.WandKeys.CHALK_DRAW);
            test.assertTrue(layout.active().points().equals(List.of(ceilFirst.below(), ceilSecond.below()))
                            && layout.active().face() == Direction.DOWN,
                    "Ceiling drawing must remain planar beneath the ceiling");
            layout.finish();

            // 5. Surface coordinates sit on the supporting boundary lifted slightly outward for all six faces.
            BlockPos cell = new BlockPos(5, 10, -3);
            for (Direction face : Direction.values()) {
                Vec3 rendered = ChalkGeometry.surface(cell, face);
                Vec3 center = Vec3.atCenterOf(cell);
                double dot = rendered.subtract(center).dot(ChalkGeometry.normal(face));
                test.assertTrue(Math.abs(dot - (-0.482)) < 1.0e-6,
                        "Rendered surface must sit 0.018 outward from the supporting boundary on " + face);
            }

            // 6. Closed vertical NORTH guide fills vertically in its plane and never horizontally.
            BlockPos v0 = wallBase.north();
            BlockPos v1 = v0.east(2);
            BlockPos v2 = v1.above(2);
            BlockPos v3 = v0.above(2);
            test.assertTrue(layout.applyPoint(v0, Direction.NORTH) && layout.applyPoint(v1, Direction.NORTH)
                            && layout.applyPoint(v2, Direction.NORTH) && layout.applyPoint(v3, Direction.NORTH)
                            && layout.applyPoint(v0, Direction.NORTH),
                    "Closed vertical 3x3 guide on NORTH wall should be accepted");
            var wand = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "diamond_wand")));
            WandProps.setMode(wand, WandProps.Mode.DIRECTION);
            WandProps.setAction(wand, WandProps.Action.PLACE);
            WandProps.setVal(wand, WandProps.Value.REACH_DISTANCE, 10);
            player.setItemInHand(InteractionHand.MAIN_HAND, wand);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS));
            aim(player, Vec3.atCenterOf(wallBase.offset(1, 1, 0)).add(0, 0, -0.5));
            press(player, WandsMod.WandKeys.CHALK_BUILD);
            for (int x = 0; x <= 2; x++) {
                for (int y = 0; y <= 2; y++) {
                    test.assertTrue(level.getBlockState(v0.offset(x, y, 0)).is(Blocks.OAK_PLANKS),
                            "Vertical guide fill should place planks in the NORTH exterior plane at " + x + "," + y);
                    test.assertTrue(level.getBlockState(wallBase.offset(x, y, 0)).is(Blocks.STONE),
                            "Vertical guide fill must never replace the stone support wall");
                }
            }
            test.assertTrue(level.getBlockState(v0.north()).isAir(),
                    "Vertical guide fill must not spill horizontally outside its plane");
            test.succeed();
        } finally {
            for (int x = 0; x < 4; x++) {
                for (int y = -1; y <= 4; y++) {
                    for (int z = -2; z <= 2; z++) {
                        level.setBlockAndUpdate(origin.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chalkCloseOutlinePreferenceValidationAndMigration(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.SURVIVAL);
        ItemStack chalk = chalkItem();
        player.setItemInHand(InteractionHand.MAIN_HAND, chalk);

        BlockPos origin = test.absolutePos(new BlockPos(2, 42, 2));
        BlockPos p0 = origin;
        BlockPos p1 = origin.east(3);
        BlockPos p2 = origin.east(3).south(3);
        BlockPos p3 = origin.south(3);
        BlockPos wrongTarget = origin.east(2).south(1);
        try {
            for (int x = 0; x <= 4; x++) {
                for (int z = 0; z <= 4; z++) {
                    level.setBlockAndUpdate(origin.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                }
            }
            player.setPos(origin.getX() - 1.5, origin.getY(), origin.getZ() + 1.5);

            // Draw four corners of an open square (3 committed edges -> 3 durability spent).
            for (BlockPos corner : List.of(p0, p1, p2, p3)) {
                aim(player, Vec3.atBottomCenterOf(corner).add(0, -0.002, 0));
                press(player, WandsMod.WandKeys.CHALK_DRAW);
            }
            var layout = ChalkService.layout(player);
            test.assertTrue(layout.active() != null && layout.active().points().equals(List.of(p0, p1, p2, p3))
                            && chalk.getDamageValue() == 3,
                    "Four open corners should remain active and spend three durability");

            // Aiming at a nearby non-closing block must reject the close command without spending durability.
            aim(player, Vec3.atBottomCenterOf(wrongTarget).add(0, -0.002, 0));
            press(player, WandsMod.WandKeys.CHALK_CLOSE_TOGETHER);
            test.assertTrue(layout.active() != null && !layout.drawings().getFirst().closed()
                            && chalk.getDamageValue() == 3,
                    "Close request aimed at a wrong nearby target must be rejected with zero durability cost");

            // Forged close request with Chalk only in offhand must be rejected.
            aim(player, Vec3.atBottomCenterOf(p0).add(0, -0.002, 0));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            player.setItemInHand(InteractionHand.OFF_HAND, chalk);
            press(player, WandsMod.WandKeys.CHALK_CLOSE_TOGETHER);
            test.assertTrue(layout.active() != null && !layout.drawings().getFirst().closed()
                            && chalk.getDamageValue() == 3,
                    "Close request without Chalk in main hand must be rejected");

            // Ordinary CHALK_DRAW aimed at the valid first point must keep the outline open without spending durability.
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.MAIN_HAND, chalk);
            press(player, WandsMod.WandKeys.CHALK_DRAW);
            test.assertTrue(layout.active() != null && !layout.drawings().getFirst().closed()
                            && chalk.getDamageValue() == 3,
                    "Ordinary CHALK_DRAW on a closing snap must keep the outline open and preserve durability");

            // Valid closing snap with Chalk in main hand closes with extrudeTogether = true.
            press(player, WandsMod.WandKeys.CHALK_CLOSE_TOGETHER);
            test.assertTrue(layout.active() == null && layout.drawings().getFirst().closed()
                            && layout.drawings().getFirst().extrudeTogether()
                            && chalk.getDamageValue() == 4,
                    "Valid CHALK_CLOSE_TOGETHER must close the outline, preserve preference, and spend 1 durability");

            // Repeating close when no drawing is active must be ignored.
            press(player, WandsMod.WandKeys.CHALK_CLOSE_TOGETHER);
            test.assertTrue(chalk.getDamageValue() == 4, "Closing with no active outline must cost no durability");

            // Erasing an edge reopens and clears extrudeTogether; re-closing with SEPARATE sets edge-by-edge.
            test.assertTrue(layout.erase(0, 0) && !layout.drawings().getFirst().closed()
                            && !layout.drawings().getFirst().extrudeTogether(),
                    "Erasing an edge of a together outline must reopen it and reset extrudeTogether");
            BlockPos reopenFirst = layout.drawings().getFirst().first();
            BlockPos reopenLast = layout.drawings().getFirst().last();
            test.assertTrue(layout.resume(0, reopenLast), "Resuming the reopened outline should succeed");
            aim(player, Vec3.atBottomCenterOf(reopenFirst).add(0, -0.002, 0));
            press(player, WandsMod.WandKeys.CHALK_CLOSE_SEPARATE);
            test.assertTrue(layout.active() == null && layout.drawings().getFirst().closed()
                            && !layout.drawings().getFirst().extrudeTogether()
                            && chalk.getDamageValue() == 5,
                    "Closing with CHALK_CLOSE_SEPARATE must store edge-by-edge preference");

            // Persistence migration: v1, v2, and v3 closed drawings default to edge-by-edge.
            int[] v1Closed = {1, -1, 1, 1, 3, 0, 5, 0, 4, 5, 0, 4, 5, 4};
            int[] v2Closed = {2, -1, 1, 1, 3, 0, 5, 0, 4, 5, 0, 4, 5, 4,
                    ChalkColor.WHITE.id(), ChalkColor.RED.id(), ChalkColor.YELLOW.id()};
            int[] v3Closed = {3, -1, 1, 1, ChalkGeometry.faceId(Direction.NORTH), 3,
                    0, 5, 0, 4, 5, 0, 4, 8, 0,
                    ChalkColor.WHITE.id(), ChalkColor.RED.id(), ChalkColor.YELLOW.id()};
            for (int[] legacy : List.of(v1Closed, v2Closed, v3Closed)) {
                var migrated = ChalkLayout.load(legacy);
                test.assertTrue(migrated.drawings().size() == 1 && migrated.drawings().getFirst().closed()
                                && !migrated.drawings().getFirst().extrudeTogether(),
                        "Legacy saved closed drawings must default to edge-by-edge");
            }
            int[] invalidV3Flag = {3, -1, 1, 2, ChalkGeometry.faceId(Direction.UP), 3,
                    0, 5, 0, 4, 5, 0, 4, 5, 4,
                    ChalkColor.WHITE.id(), ChalkColor.RED.id(), ChalkColor.YELLOW.id()};
            test.assertTrue(ChalkLayout.load(invalidV3Flag).drawings().isEmpty(),
                    "Flag 2 must be rejected in v3 persistence data");

            // V4 round-trip preserves together, separate, open, faces, and colors.
            var v4 = new ChalkLayout();
            v4.applyPoint(p0, ChalkColor.RED, Direction.NORTH);
            v4.applyPoint(p0.east(3), ChalkColor.YELLOW, Direction.NORTH);
            v4.applyPoint(p0.east(3).above(3), ChalkColor.GREEN, Direction.NORTH);
            v4.applyPoint(p0, ChalkColor.PURPLE, Direction.NORTH, true);
            v4.applyPoint(p0, ChalkColor.WHITE, Direction.DOWN);
            v4.applyPoint(p1, ChalkColor.WHITE, Direction.DOWN);
            v4.applyPoint(p2, ChalkColor.WHITE, Direction.DOWN);
            v4.applyPoint(p0, ChalkColor.WHITE, Direction.DOWN, false);
            var restored = ChalkLayout.load(v4.save());
            test.assertTrue(restored.drawings().equals(v4.drawings())
                            && restored.drawings().get(0).extrudeTogether()
                            && restored.drawings().get(0).face() == Direction.NORTH
                            && !restored.drawings().get(1).extrudeTogether()
                            && restored.drawings().get(1).face() == Direction.DOWN,
                    "V4 persistence must preserve per-drawing extrudeTogether preference and faces");
            test.succeed();
        } finally {
            for (int x = 0; x <= 4; x++) {
                for (int z = 0; z <= 4; z++) {
                    level.setBlockAndUpdate(origin.offset(x, -1, z), Blocks.AIR.defaultBlockState());
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    private static void assertColors(GameTestHelper test, ChalkLayout.Drawing drawing, ChalkColor... colors) {
        test.assertTrue(drawing.edgeCount() == colors.length, "Unexpected number of segments");
        for (int edge = 0; edge < colors.length; edge++) {
            test.assertTrue(drawing.edgeColor(edge) == colors[edge], "Unexpected color on edge " + edge);
        }
    }

    private static ChalkLayout close(List<BlockPos> points) {
        var layout = new ChalkLayout();
        points.forEach(layout::applyPoint);
        layout.applyPoint(points.getFirst());
        return layout;
    }

    private static void assertRasterMatchesPointInPolygon(GameTestHelper test, ChalkLayout.Drawing drawing) {
        test.assertTrue(drawing.fillable(), "Scanline fixture must be a fillable outline");
        for (int z = drawing.minZ - 1; z <= drawing.maxZ + 1; z++) {
            var row = ChalkGeometry.fillRow(drawing, z);
            for (int x = drawing.minX; x <= drawing.maxX; x++) {
                boolean contains = ChalkGeometry.contains(drawing.points(), x + 0.5, z + 0.5);
                test.assertTrue(row.get(x - drawing.minX) == contains, "Scanline mismatch at " + x + ", " + z);
            }
        }
    }

    private static void press(ServerPlayer player, WandsMod.WandKeys key) {
        WandsMod.process_keys(player, key.ordinal(), false, false);
    }

    private static void aim(ServerPlayer player, Vec3 target) {
        Vec3 direction = target.subtract(player.getEyePosition());
        player.setYRot((float) Math.toDegrees(Math.atan2(-direction.x, direction.z)));
        player.setXRot((float) Math.toDegrees(Math.atan2(-direction.y, Math.hypot(direction.x, direction.z))));
    }

    private static ItemStack chalkItem() {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "chalk")));
    }

    private static BlockPos point(int x, int z) {
        return new BlockPos(x, 2, z);
    }
}
