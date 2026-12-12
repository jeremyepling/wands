package net.nicguzzo.wands.wand;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.chalk.ChalkService;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.config.WandsConfig;
import net.nicguzzo.wands.items.PaintbrushItem;
import net.nicguzzo.wands.paint.BrushDepth;
import net.nicguzzo.wands.paint.BrushMix;
import net.nicguzzo.wands.paint.BrushSuggestions;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PaintSelection;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.paint.PaintStyle;
import net.nicguzzo.wands.paint.Pigments;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PaintbrushGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void creativePaintIgnoresWandCapsForSurfaceAndRectangle(GameTestHelper test) {
        var level = test.getLevel();
        var base = test.absolutePos(new BlockPos(1, 34, 4));
        int width = 12;
        int height = 24;
        int cap = 16;
        int creativeSurfaceCap = 8;
        int defaultSurfaceLimit = new WandsConfig().paintbrush_surface_limit;
        int originalLimit = WandsConfig.max_limit;
        int originalSurfaceLimit = WandsMod.config.paintbrush_surface_limit;
        var doorway = base.east(5);
        var window = base.east(8).above(8);
        var source = Blocks.OAK_PLANKS.defaultBlockState();
        var painted = Blocks.SPRUCE_PLANKS.defaultBlockState();
        var original = new LinkedHashMap<BlockPos, BlockState>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                var pos = base.offset(x, y, 0);
                var state = pos.equals(doorway) || pos.equals(doorway.above()) ? Blocks.AIR.defaultBlockState()
                        : pos.equals(window) ? Blocks.GLASS.defaultBlockState() : source;
                original.put(pos, state);
            }
        }
        WandsConfig.max_limit = cap;
        WandsMod.config.paintbrush_surface_limit = defaultSurfaceLimit;
        ServerPlayer player = null;
        try {
            test.assertTrue(defaultSurfaceLimit == 1000, "Creative Surface must default to a 1000-block limit");
            player = painter(test, 64);
            original.forEach(level::setBlockAndUpdate);
            var brush = player.getMainHandItem();
            int wallBlocks = width * height - 3;
            test.assertTrue(wallBlocks > ((PaintbrushItem) brush.getItem()).limit,
                    "Fixture must exceed the brush tier limit as well as the configured limit");

            aim(player, base);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var wand = PlayerWand.get(player);
            var survival = wand.paintLock;
            test.assertTrue(survival != null && survival.capped() && survival.cells().size() == cap,
                    "Survival must still select up to the configured block cap");
            press(player, WandsMod.WandKeys.PAINT_CANCEL);

            player.setGameMode(GameType.CREATIVE);
            WandsMod.config.paintbrush_surface_limit = creativeSurfaceCap;
            var hit = PaintService.targetHit(player, ChalkService.range());
            var cappedHover = PaintService.target(player, null, hit);
            test.assertTrue(cappedHover != null && cappedHover.capped() && cappedHover.cells().size() == creativeSurfaceCap,
                    "Creative Surface hover must stop at the configured surface limit and flag truncation");
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var cappedLock = wand.paintLock;
            test.assertTrue(cappedLock != null && cappedLock.capped() && cappedLock.cells().equals(cappedHover.cells()),
                    "Creative Surface selection must lock the same capped cells shown by hover");
            press(player, WandsMod.WandKeys.PAINT_CANCEL);

            WandsMod.config.paintbrush_surface_limit = defaultSurfaceLimit;
            var fullHover = PaintService.target(player, null, hit);
            test.assertTrue(fullHover != null && !fullHover.capped() && fullHover.cells().size() == wallBlocks,
                    "Raising the Creative Surface limit must restore the full hover selection");

            for (boolean rectangle : new boolean[]{false, true}) {
                if (rectangle) {
                    WandsMod.config.paintbrush_surface_limit = creativeSurfaceCap;
                    press(player, WandsMod.WandKeys.PAINT_MODE);
                }
                aim(player, base);
                press(player, WandsMod.WandKeys.PAINT_SELECT);
                if (rectangle) {
                    test.assertTrue(wand.paintCorner != null && wand.paintLock == null,
                            "The first Rectangle click must only set the corner");
                    aim(player, base.offset(width - 1, height - 1, 0));
                    press(player, WandsMod.WandKeys.PAINT_SELECT);
                }
                var lock = wand.paintLock;
                test.assertTrue(lock != null && !lock.capped() && lock.cells().size() == wallBlocks,
                        "Creative " + (rectangle ? "Rectangle" : "Surface") + " must select all 285 exposed planks");
                selectSpruce(player);
                test.assertTrue(PaintService.plan(player, lock).size() == wallBlocks,
                        "The brush must preview a replacement for every selected plank");
                press(player, WandsMod.WandKeys.PAINT_CONFIRM);
                for (var entry : original.entrySet()) {
                    var expected = entry.getValue() == source ? painted : entry.getValue();
                    test.assertTrue(level.getBlockState(entry.getKey()) == expected,
                            "Creative painting must change every plank and preserve openings and glass at " + entry.getKey());
                }
                test.assertTrue(player.getOffhandItem().getCount() == 64 && brush.getDamageValue() == 0,
                        "Creative painting must preserve replacement stock and brush durability");
                press(player, WandsMod.WandKeys.UNDO);
                for (var entry : original.entrySet()) {
                    test.assertTrue(level.getBlockState(entry.getKey()) == entry.getValue(),
                            "One undo must restore the entire facade at " + entry.getKey());
                }
            }
            test.succeed();
        } finally {
            WandsConfig.max_limit = originalLimit;
            WandsMod.config.paintbrush_surface_limit = originalSurfaceLimit;
            original.keySet().forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
            if (player != null) PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintSurfaceSkipsDetachedPanelsAndRechecksLockedCells(GameTestHelper test) {
        var player = painter(test, 10);
        var level = test.getLevel();
        BlockPos base = test.absolutePos(new BlockPos(1, 34, 4));
        BlockPos stale = base.above();
        BlockPos opened = base.east(2).above();
        BlockPos back = base.east(3).south().above();
        try {
            panels(level, base);
            level.setBlockAndUpdate(back, Blocks.OAK_PLANKS.defaultBlockState());
            aim(player, base.east().above());
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var lock = PlayerWand.get(player).paintLock;
            test.assertTrue(lock != null && lock.cells().size() == 9 && !lock.cells().contains(back),
                    "Surface should select the connected front panel and leave behind-hole depth alone");
            selectSpruce(player);
            test.assertTrue(countPainted(level, base) == 0 && player.getOffhandItem().getCount() == 10
                            && player.getInventory().getItem(3).getDamageValue() == 0,
                    "Locking the preview should spend no planks or tool durability");

            level.setBlockAndUpdate(stale, Blocks.OBSIDIAN.defaultBlockState());
            level.setBlockAndUpdate(opened, Blocks.AIR.defaultBlockState());
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(countPainted(level, base) == 7 && player.getOffhandItem().getCount() == 3,
                    "Apply should change and charge only the seven still-eligible cells");
            test.assertTrue(level.getBlockState(stale).is(Blocks.OBSIDIAN) && level.getBlockState(opened).isAir()
                            && level.getBlockState(back).is(Blocks.OAK_PLANKS)
                            && level.getBlockState(base.east(5).above()).is(Blocks.OAK_PLANKS),
                    "Surface should preserve the subsequent edits, the rear panel, and the disconnected panel");
            test.succeed();
        } finally {
            clear(level, base);
            level.setBlockAndUpdate(back, Blocks.AIR.defaultBlockState());
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintRectangleCrossesOpeningButPreservesDetailsAndSpendableStock(GameTestHelper test) {
        var player = painter(test, 5);
        var level = test.getLevel();
        BlockPos base = test.absolutePos(new BlockPos(1, 34, 4));
        try {
            panels(level, base);
            press(player, WandsMod.WandKeys.PAINT_MODE);
            test.assertTrue(PaintService.rectangle(player.getMainHandItem()), "Mode key should select Rectangle");
            aim(player, base);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var wand = PlayerWand.get(player);
            test.assertTrue(wand.paintCorner != null && wand.paintLock == null,
                    "The first Rectangle click should set one corner without locking or painting");
            aim(player, base.east(6).above(2));
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            test.assertTrue(wand.paintLock != null && wand.paintLock.cells().size() == 18,
                    "Rectangle should lock both disconnected source panels and exclude empty or unlike cells");
            selectSpruce(player);
            press(player, WandsMod.WandKeys.PAINT_CANCEL);
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(countPainted(level, base) == 0 && player.getOffhandItem().getCount() == 5
                            && player.getInventory().getItem(3).getDamageValue() == 0,
                    "Confirm after cancel should spend and change nothing");

            aim(player, base);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            aim(player, base.east(6).above(2));
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var rectangle = wand.paintLock;
            selectSpruce(player);
            var preview = PaintService.plan(player, rectangle);
            test.assertTrue(preview.size() == 18 && preview.values().stream().allMatch(state -> state.is(Blocks.SPRUCE_PLANKS)),
                    "The rectangle should require eighteen spruce planks before checking stock");
            int xpBefore = player.totalExperience;
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(rectangle != null && rectangle.cells().size() == 18
                            && rectangle.cells().stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.OAK_PLANKS))
                            && player.getOffhandItem().is(Items.SPRUCE_PLANKS) && player.getOffhandItem().getCount() == 5
                            && player.totalExperience == xpBefore && player.getMainHandItem().getDamageValue() == 0
                            && player.getInventory().getItem(3).getDamageValue() == 0,
                    "Five planks cannot cover the saved mix, so neither panel nor any stock or tool should change");

            player.getOffhandItem().grow(15);
            if (wand.paintLock == null) {
                aim(player, base);
                press(player, WandsMod.WandKeys.PAINT_RECALL);
            }
            test.assertTrue(wand.paintLock != null && wand.paintLock.cells().equals(rectangle.cells())
                            && PaintService.plan(player, wand.paintLock).equals(preview),
                    "Restocking should allow the same two-panel rectangle to be painted");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(countPainted(level, base) == 18 && player.getOffhandItem().is(Items.SPRUCE_PLANKS)
                            && player.getOffhandItem().getCount() == 2,
                    "Painting both panels should use exactly eighteen of the twenty spruce planks");
            test.assertTrue(level.getBlockState(base.east(3)).is(Blocks.GLASS)
                            && level.getBlockState(base.east(3).above()).isAir()
                            && level.getBlockState(base.east(3).above(2)).isAir(),
                    "Rectangle should neither recolor glass nor fill the openings");
            test.succeed();
        } finally {
            clear(level, base);
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void survivalBrushMixAppliesOnlyAfterStockIsReady(GameTestHelper test) {
        var player = painter(test, 0);
        var level = test.getLevel();
        var base = test.absolutePos(new BlockPos(1, 34, 4));
        var wand = PlayerWand.get(player);
        var inventory = player.getInventory();
        var brush = player.getMainHandItem();
        var axe = inventory.getItem(3);
        var mix = new BrushMix(Blocks.SPRUCE_PLANKS, Blocks.BIRCH_PLANKS, Blocks.JUNGLE_PLANKS, 1, 2, 431,
                BrushMix.Pattern.RANDOM);
        var dropArea = new AABB(base).inflate(8);
        boolean previousDrops = WandsMod.config.destroy_in_survival_drop;
        try {
            WandsMod.config.destroy_in_survival_drop = true;
            panels(level, base);
            for (int z = 1; z <= 2; z++) for (int y = 0; y <= 2; y++) {
                level.setBlockAndUpdate(base.offset(0, y, z), Blocks.OAK_PLANKS.defaultBlockState());
            }
            aim(player, base.east().above());
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            test.assertTrue(wand.paintLock != null && wand.paintLock.cells().size() == 9,
                    "Expected a locked nine-block oak panel");
            aimFromWest(player, base.south().above());
            press(player, WandsMod.WandKeys.PAINT_ADD);
            var lock = wand.paintLock;
            test.assertTrue(lock != null && lock.cells().size() == 15
                            && lock.faceAt(base) == Direction.NORTH && lock.faceAt(base.south()) == Direction.WEST,
                    "Adding the perpendicular panel should include six new blocks and preserve the first face of each overlap");
            press(player, WandsMod.WandKeys.PAINT_ADD);
            test.assertTrue(wand.paintLock != null && wand.paintLock.cells().equals(lock.cells()),
                    "Adding the same perpendicular panel twice must retain each cell only once");
            var combined = wand.paintLock;
            var preview = PaintService.planMix(player, combined, mix, 100);
            Map<Item, Integer> needed = new LinkedHashMap<>();
            for (var state : preview.values()) needed.merge(state.getBlock().asItem(), 1, Integer::sum);
            test.assertTrue(preview.size() == 15 && needed.size() == 3
                            && needed.containsKey(Items.SPRUCE_PLANKS) && needed.containsKey(Items.BIRCH_PLANKS)
                            && needed.containsKey(Items.JUNGLE_PLANKS), "The mix should preview all fifteen cells with all three swatches");

            var spruce = new ItemStack(Items.SPRUCE_PLANKS, needed.get(Items.SPRUCE_PLANKS) + 2);
            player.setItemInHand(InteractionHand.OFF_HAND, spruce);
            var shulker = new ItemStack(Items.SHULKER_BOX);
            var shulkerName = Component.literal("Brush stock");
            shulker.set(DataComponents.CUSTOM_NAME, shulkerName);
            var contents = Compat.get_shulker_contents(shulker);
            contents.set(6, new ItemStack(Items.BIRCH_PLANKS, needed.get(Items.BIRCH_PLANKS) + 2));
            Compat.set_shulker_contents(shulker, contents);
            inventory.setItem(4, shulker);
            var namedReserve = new ItemStack(Items.JUNGLE_PLANKS, 16);
            namedReserve.set(DataComponents.CUSTOM_NAME, Component.literal("Reserved shelf"));
            inventory.setItem(5, namedReserve);
            var spruceBefore = spruce.copy();
            var shulkerBefore = shulker.copy();
            var reserveBefore = namedReserve.copy();
            int xpBefore = player.totalExperience;
            PaintService.saveMix(player, mix, 100);
            var restored = Compat.ItemStack_read(Compat.ItemStack_save(brush, level), level).orElseThrow();
            test.assertTrue(mix.equals(BrushMix.read(restored)) && PaintStyle.TEXTURE.amount(restored, lock) == 100
                            && wand.paintLock == combined && PaintService.plan(player, combined).equals(preview),
                    "Saving should round-trip the chosen brush mix and keep the exact live preview");
            test.assertTrue(lock.cells().stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.OAK_PLANKS))
                            && ItemStack.matches(player.getOffhandItem(), spruceBefore)
                            && ItemStack.matches(inventory.getItem(4), shulkerBefore)
                            && ItemStack.matches(inventory.getItem(5), reserveBefore),
                    "Saving should leave the wall and each stock holder intact");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(lock.cells().stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.OAK_PLANKS))
                            && ItemStack.matches(player.getOffhandItem(), spruceBefore)
                            && ItemStack.matches(inventory.getItem(4), shulkerBefore)
                            && ItemStack.matches(inventory.getItem(5), reserveBefore)
                            && inventory.countItem(Items.OAK_PLANKS) == 0
                            && level.getEntitiesOfClass(ItemEntity.class, dropArea).isEmpty()
                            && player.totalExperience == xpBefore && brush.getDamageValue() == 0 && axe.getDamageValue() == 0,
                    "A shortage should prevent every replacement, withdrawal, return, drop and charge");

            inventory.setItem(6, new ItemStack(Items.JUNGLE_PLANKS, needed.get(Items.JUNGLE_PLANKS) + 2));
            if (wand.paintLock == null) {
                aim(player, base.east().above());
                press(player, WandsMod.WandKeys.PAINT_RECALL);
            }
            test.assertTrue(wand.paintLock != null && PaintService.plan(player, wand.paintLock).equals(preview),
                    "Adding the missing stock should preserve the exact proposed layout");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            test.assertTrue(preview.entrySet().stream().allMatch(entry -> level.getBlockState(entry.getKey()) == entry.getValue())
                            && level.getBlockState(base.east(5).above()).is(Blocks.OAK_PLANKS),
                    "Confirmation should paint the complete preview and leave the detached oak panel alone");
            var remainingShulker = inventory.getItem(4);
            var remainingBirch = Compat.get_shulker_contents(remainingShulker).get(6);
            var drops = level.getEntitiesOfClass(ItemEntity.class, dropArea);
            int droppedOak = drops.stream().mapToInt(entity -> entity.getItem().is(Items.OAK_PLANKS)
                    ? entity.getItem().getCount() : 0).sum();
            test.assertTrue(player.getOffhandItem().is(Items.SPRUCE_PLANKS) && player.getOffhandItem().getCount() == 2
                            && remainingBirch.is(Items.BIRCH_PLANKS) && remainingBirch.getCount() == 2
                            && shulkerName.equals(remainingShulker.get(DataComponents.CUSTOM_NAME))
                            && inventory.getItem(6).is(Items.JUNGLE_PLANKS) && inventory.getItem(6).getCount() == 2
                            && ItemStack.matches(inventory.getItem(5), reserveBefore)
                            && inventory.countItem(Items.OAK_PLANKS) + droppedOak == 15
                            && drops.stream().allMatch(entity -> entity.getItem().is(Items.OAK_PLANKS)),
                    "Each holder should pay its exact share, keeping the named reserve and returning fifteen mined oak planks");
            test.succeed();
        } finally {
            WandsMod.config.destroy_in_survival_drop = previousDrops;
            level.getEntitiesOfClass(ItemEntity.class, dropArea, entity -> entity.getItem().is(Items.OAK_PLANKS))
                    .forEach(ItemEntity::discard);
            for (int z = 1; z <= 2; z++) for (int y = 0; y <= 2; y++) {
                level.setBlockAndUpdate(base.offset(0, y, z), Blocks.AIR.defaultBlockState());
            }
            clear(level, base);
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintDepthUsesIndependentCoverageAndPreservesWallGeometry(GameTestHelper test) {
        var player = painter(test, 0);
        player.setGameMode(GameType.CREATIVE);
        var level = test.getLevel();
        var wand = PlayerWand.get(player);
        var brush = player.getMainHandItem();
        var source = Blocks.STONE_BRICKS.defaultBlockState();
        var base = test.absolutePos(new BlockPos(1, 34, 4));
        var wall = BlockPos.betweenClosedStream(base, base.offset(11, 11, 0)).map(BlockPos::immutable).toList();
        var backing = wall.stream().filter(pos -> pos.getX() >= base.getX() + 6).map(BlockPos::south).toList();
        var corners = List.of(base, base.east(11), base.above(11), base.east(11).above(11));
        var anchor = base.east(5).above(5);
        try {
            wall.forEach(pos -> level.setBlockAndUpdate(pos, source));
            backing.forEach(pos -> level.setBlockAndUpdate(pos, source));
            aim(player, anchor);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var lock = wand.paintLock;
            test.assertTrue(lock != null && lock.cells().size() == 144 && lock.face() == Direction.NORTH,
                    "Expected the entire north-facing stone brick wall");
            zeroPaintAmount(test, player, lock);
            test.assertTrue(BrushMix.read(brush) == null && PaintService.plan(player, lock).isEmpty(),
                    "A fresh automatic brush with no color coverage and flat Depth must leave the wall unchanged");

            var stairsOnly = new BrushDepth(25, 1, false, null, null, null);
            PaintService.saveDepth(player, stairsOnly);
            var restored = Compat.ItemStack_read(Compat.ItemStack_save(brush, level), level).orElseThrow();
            test.assertTrue(stairsOnly.equals(BrushDepth.read(restored)), "The saved stair Depth settings must survive an item round trip");
            var stairs = PaintService.plan(player, lock);
            test.assertTrue(!stairs.isEmpty() && stairs.size() < wall.size() && wall.containsAll(stairs.keySet())
                            && stairs.values().stream().allMatch(state -> state.is(Blocks.STONE_BRICK_STAIRS)),
                    "25% stair Depth must independently preview stone brick stairs on part of the wall at zero color intensity");
            test.assertTrue(corners.stream().noneMatch(stairs::containsKey), "Stair Depth must preserve the outer wall corners");
            var backedStairs = stairs.entrySet().stream().filter(entry -> backing.contains(entry.getKey().south()))
                    .map(Map.Entry::getValue).toList();
            test.assertTrue(backedStairs.stream().anyMatch(state -> state.getValue(StairBlock.HALF) == Half.TOP)
                            && backedStairs.stream().anyMatch(state -> state.getValue(StairBlock.HALF) == Half.BOTTOM)
                            && backedStairs.stream().map(state -> state.getValue(StairBlock.FACING)).distinct().count() > 1,
                    "Solid backing must permit both stair halves and more than one facing");
            var thinStairs = stairs.entrySet().stream().filter(entry -> !backing.contains(entry.getKey().south())).toList();
            test.assertTrue(!thinStairs.isEmpty() && thinStairs.stream().allMatch(entry ->
                            entry.getValue().isFaceSturdy(level, entry.getKey(), Direction.SOUTH)),
                    "Stairs on the thin half must keep a full rear face against the air behind the wall");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            assertDepthSurfaceMatches(test, level, wall, source, stairs);
            press(player, WandsMod.WandKeys.UNDO);
            assertDepthSurfaceMatches(test, level, wall, source, Map.of());

            aim(player, anchor);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            lock = wand.paintLock;
            test.assertTrue(lock != null && lock.cells().size() == 144, "Undo should allow the same wall to be locked again");
            zeroPaintAmount(test, player, lock);
            PaintService.saveDepth(player, new BrushDepth(100, 2, false, null, null, null));
            var walls = PaintService.plan(player, lock);
            test.assertTrue(!walls.isEmpty() && walls.entrySet().stream().allMatch(entry ->
                            backing.contains(entry.getKey().south()) && entry.getValue().is(Blocks.STONE_BRICK_WALL)),
                    "Walls-only Depth must preview stone brick walls only where solid backing supports them");
            test.assertTrue(corners.stream().noneMatch(walls::containsKey), "Wall Depth must preserve the outer wall corners");
            test.assertTrue(walls.entrySet().stream().anyMatch(entry -> {
                var east = walls.get(entry.getKey().east());
                return east != null && entry.getValue().getValue(WallBlock.EAST_WALL) != WallSide.NONE
                        && east.getValue(WallBlock.WEST_WALL) != WallSide.NONE;
            }), "Adjacent Depth wall blocks must preview their connection before confirmation");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            assertDepthSurfaceMatches(test, level, wall, source, walls);
            press(player, WandsMod.WandKeys.UNDO);
            assertDepthSurfaceMatches(test, level, wall, source, Map.of());
            test.assertTrue(backing.stream().allMatch(pos -> level.getBlockState(pos) == source) && brush.getDamageValue() == 0,
                    "Creative Depth and undo must preserve the solid backing and brush durability");

            wall.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.WHITE_WOOL.defaultBlockState()));
            aim(player, anchor);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var wool = wand.paintLock;
            test.assertTrue(wool != null && wool.cells().size() == 144, "Expected to lock the full white wool wall");
            var woolMix = new BrushMix(List.of(Blocks.WHITE_WOOL), 0, 0, 431, BrushMix.Pattern.PATCHES);
            test.assertTrue(PaintService.planMix(player, wool, woolMix, 0, null, false,
                            new BrushDepth(25, 1, false, null, null, null)).isEmpty(),
                    "White wool has no matching stair when Similar is disabled");
            var similarStairs = PaintService.planMix(player, wool, woolMix, 0, null, false,
                    new BrushDepth(25, 1, true, null, null, null));
            test.assertTrue(!similarStairs.isEmpty() && similarStairs.values().stream().allMatch(state -> {
                var measured = Pigments.appearance(state, Direction.NORTH);
                return state.getBlock() instanceof StairBlock && measured != null && measured.l() >= .80;
            }), "Similar should replace some white wool cells with light-colored stairs even at zero color intensity");
            test.succeed();
        } finally {
            var air = Blocks.AIR.defaultBlockState();
            wall.forEach(pos -> level.setBlockAndUpdate(pos, air));
            backing.forEach(pos -> level.setBlockAndUpdate(pos, air));
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintDepthPreservesHorizontalSurfacesAndRoofPitch(GameTestHelper test) {
        var player = painter(test, 0);
        player.setGameMode(GameType.CREATIVE);
        var level = test.getLevel();
        var wand = PlayerWand.get(player);
        var base = test.absolutePos(new BlockPos(1, 34, 4));
        var brick = Blocks.STONE_BRICKS.defaultBlockState();
        var floor = BlockPos.betweenClosedStream(base, base.offset(5, 0, 5)).map(BlockPos::immutable).toList();
        var roofBase = base.above(8);
        var roof = BlockPos.betweenClosedStream(roofBase, roofBase.offset(5, 0, 3))
                .map(pos -> pos.above(pos.getZ() - roofBase.getZ()).immutable()).toList();
        var roofBacking = roof.stream().map(BlockPos::below).toList();
        var roofStair = Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH);
        try {
            floor.forEach(pos -> level.setBlockAndUpdate(pos, brick));
            for (Direction face : List.of(Direction.UP, Direction.DOWN)) {
                aimVertically(player, base.offset(2, 0, 2), face);
                press(player, WandsMod.WandKeys.PAINT_SELECT);
                var lock = wand.paintLock;
                test.assertTrue(lock != null && lock.face() == face && lock.cells().size() == floor.size(),
                        "Expected to lock the horizontal stone brick surface from " + face);
                zeroPaintAmount(test, player, lock);
                PaintService.saveDepth(player, new BrushDepth(100, 4, false, null, null, null));
                var slabs = PaintService.plan(player, lock);
                SlabType expected = face == Direction.UP ? SlabType.BOTTOM : SlabType.TOP;
                test.assertTrue(!slabs.isEmpty() && floor.containsAll(slabs.keySet()) && slabs.values().stream().allMatch(state ->
                                state.is(Blocks.STONE_BRICK_SLAB) && state.getValue(SlabBlock.TYPE) == expected),
                        "Slab Depth from " + face + " must preserve the full face opposite the brush");
                press(player, WandsMod.WandKeys.PAINT_CONFIRM);
                assertDepthSurfaceMatches(test, level, floor, brick, slabs);
                press(player, WandsMod.WandKeys.UNDO);
                assertDepthSurfaceMatches(test, level, floor, brick, Map.of());
            }

            roof.forEach(pos -> level.setBlockAndUpdate(pos, roofStair));
            aimVertically(player, roofBase.offset(2, 1, 1), Direction.UP);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var pitch = wand.paintLock;
            test.assertTrue(pitch != null && pitch.face() == Direction.UP && pitch.cells().containsAll(roof)
                            && pitch.cells().size() == roof.size(),
                    "Top selection must follow the south-facing stair pitch across all four elevations");
            zeroPaintAmount(test, player, pitch);
            PaintService.saveDepth(player, new BrushDepth(25, 1, false, null, null, null));
            var roofChanges = PaintService.plan(player, pitch);
            test.assertTrue(!roofChanges.isEmpty() && roofChanges.size() < roof.size() && roof.containsAll(roofChanges.keySet())
                            && roofChanges.values().stream().allMatch(state -> state == brick),
                    "Roof Depth should flatten some straight stairs to matching full blocks and leave the remaining pitch intact");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            assertDepthSurfaceMatches(test, level, roof, roofStair, roofChanges);
            press(player, WandsMod.WandKeys.UNDO);
            assertDepthSurfaceMatches(test, level, roof, roofStair, Map.of());

            roofBacking.forEach(pos -> level.setBlockAndUpdate(pos, brick));
            aimVertically(player, roofBase.offset(2, 1, 1), Direction.UP);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var supportedPitch = wand.paintLock;
            test.assertTrue(supportedPitch != null && supportedPitch.face() == Direction.UP
                            && supportedPitch.cells().size() == roof.size() && supportedPitch.cells().containsAll(roof),
                    "Adding solid backing must still let the top selection follow the complete pitch");
            zeroPaintAmount(test, player, supportedPitch);
            PaintService.saveDepth(player, new BrushDepth(100, 1, false, null, null, null));
            var supportedChanges = PaintService.plan(player, supportedPitch);
            var reversed = roofStair.setValue(StairBlock.FACING, Direction.NORTH).setValue(StairBlock.SHAPE, StairsShape.STRAIGHT);
            test.assertTrue(supportedChanges.containsValue(brick) && supportedChanges.containsValue(reversed)
                            && roof.containsAll(supportedChanges.keySet())
                            && supportedChanges.values().stream().allMatch(state -> state == brick || state == reversed),
                    "Fully supported stair Depth must preview both full blocks and reversed straight north stairs");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            assertDepthSurfaceMatches(test, level, roof, roofStair, supportedChanges);
            press(player, WandsMod.WandKeys.UNDO);
            assertDepthSurfaceMatches(test, level, roof, roofStair, Map.of());
            test.assertTrue(roofBacking.stream().allMatch(pos -> level.getBlockState(pos) == brick),
                    "Depth and undo must preserve the solid support below the roof");
            test.succeed();
        } finally {
            var air = Blocks.AIR.defaultBlockState();
            floor.forEach(pos -> level.setBlockAndUpdate(pos, air));
            roof.forEach(pos -> level.setBlockAndUpdate(pos, air));
            roofBacking.forEach(pos -> level.setBlockAndUpdate(pos, air));
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void survivalStairDepthRequiresExactReplacementStock(GameTestHelper test) {
        var player = painter(test, 0);
        var level = test.getLevel();
        var wand = PlayerWand.get(player);
        var inventory = player.getInventory();
        var brush = player.getMainHandItem();
        var pick = new ItemStack(Items.IRON_PICKAXE);
        inventory.setItem(3, pick);
        var source = Blocks.STONE_BRICKS.defaultBlockState();
        var base = test.absolutePos(new BlockPos(1, 34, 4));
        var wall = BlockPos.betweenClosedStream(base, base.offset(7, 7, 0)).map(BlockPos::immutable).toList();
        var dropArea = new AABB(base).inflate(10);
        var anchor = base.east(3).above(3);
        try {
            wall.forEach(pos -> {
                level.setBlockAndUpdate(pos, source);
                level.setBlockAndUpdate(pos.south(), source);
            });
            aim(player, anchor);
            press(player, WandsMod.WandKeys.PAINT_SELECT);
            var lock = wand.paintLock;
            test.assertTrue(lock != null && lock.cells().size() == 64, "Expected a full Survival wall lock");
            zeroPaintAmount(test, player, lock);
            PaintService.saveDepth(player, new BrushDepth(25, 1, false, Blocks.STONE_BRICK_STAIRS, null, null));
            var stairs = PaintService.plan(player, lock);
            int required = stairs.size();
            test.assertTrue(required > 1 && required + 2 <= 64 && stairs.values().stream().allMatch(state -> state.is(Blocks.STONE_BRICK_STAIRS)),
                    "The Survival fixture must preview multiple stairs and require less than one stack");
            var stock = new ItemStack(Items.STONE_BRICK_STAIRS, required - 1);
            inventory.setItem(6, stock);
            var before = stock.copy();
            var reserve = new ItemStack(Items.STONE_BRICK_STAIRS, 3);
            reserve.set(DataComponents.CUSTOM_NAME, Component.literal("Depth stair reserve"));
            inventory.setItem(7, reserve);
            var reserveBefore = reserve.copy();
            test.assertTrue(PaintService.shortage(player, stairs) != null,
                    "The named reserve must not count toward the single missing stair");
            int experience = player.totalExperience;
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            assertDepthSurfaceMatches(test, level, wall, source, Map.of());
            test.assertTrue(ItemStack.matches(inventory.getItem(6), before) && ItemStack.matches(inventory.getItem(7), reserveBefore)
                            && inventory.countItem(Items.STONE_BRICKS) == 0
                            && level.getEntitiesOfClass(ItemEntity.class, dropArea).isEmpty() && player.totalExperience == experience
                            && brush.getDamageValue() == 0 && pick.getDamageValue() == 0,
                    "A stair shortage must leave the wall, stock, tools, experience and drops untouched");

            inventory.setItem(6, before.copyWithCount(required + 2));
            test.assertTrue(PaintService.shortage(player, stairs) == null, "The unnamed restock must cover the exact preview");
            if (wand.paintLock == null) {
                aim(player, anchor);
                press(player, WandsMod.WandKeys.PAINT_RECALL);
            }
            test.assertTrue(wand.paintLock != null && PaintService.plan(player, wand.paintLock).equals(stairs),
                    "Adding stair stock must recover the same Depth preview");
            press(player, WandsMod.WandKeys.PAINT_CONFIRM);
            assertDepthSurfaceMatches(test, level, wall, source, stairs);
            test.assertTrue(ItemStack.matches(inventory.getItem(6), before.copyWithCount(2))
                            && ItemStack.matches(inventory.getItem(7), reserveBefore)
                            && inventory.countItem(Items.STONE_BRICK_STAIRS) == 2 + reserveBefore.getCount()
                            && wall.stream().allMatch(pos -> level.getBlockState(pos.south()) == source),
                    "Survival must pay one stair per painted cell and preserve the named reserve and backing");
            test.succeed();
        } finally {
            var air = Blocks.AIR.defaultBlockState();
            wall.forEach(pos -> {
                level.setBlockAndUpdate(pos, air);
                level.setBlockAndUpdate(pos.south(), air);
            });
            level.getEntitiesOfClass(ItemEntity.class, dropArea).forEach(ItemEntity::discard);
            PlayerWand.remove_player(player);
        }
    }

    private static void zeroPaintAmount(GameTestHelper test, ServerPlayer player, PaintSelection lock) {
        for (int i = 0; i < 24; i++) press(player, WandsMod.WandKeys.PAINT_INTENSITY_DOWN);
        test.assertTrue(PaintStyle.TEXTURE.amount(player.getMainHandItem(), lock) == 0, "Expected zero color intensity");
    }

    private static void aimVertically(ServerPlayer player, BlockPos cell, Direction face) {
        Vec3 center = Vec3.atCenterOf(cell);
        player.setPos(center.x, center.y + 3 * face.getStepY() - player.getEyeHeight(), center.z);
        lookAt(player, cell);
    }

    private static void assertDepthSurfaceMatches(GameTestHelper test, ServerLevel level, List<BlockPos> surface,
            BlockState source, Map<BlockPos, BlockState> changes) {
        for (var pos : surface) {
            var actual = level.getBlockState(pos);
            var expected = changes.getOrDefault(pos, source);
            test.assertTrue(actual == expected, "Depth state at " + pos + " was " + actual + ", expected " + expected);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void brushSwapPickerGroupsMeasuredTonesWithoutUnrequestedFallback(GameTestHelper test) {
        var level = test.getLevel();
        var base = test.absolutePos(new BlockPos(1, 34, 4));
        var stone = Blocks.STONE_BRICKS.defaultBlockState();
        try {
            level.setBlockAndUpdate(base, stone);
            var selection = PaintSelection.corner(level, base, Direction.NORTH);
            var mix = new BrushMix(List.of(Blocks.STONE_BRICKS, Blocks.BIRCH_PLANKS), 0, 0, 431, BrushMix.Pattern.PATCHES);
            var suggestions = new BrushSuggestions(level, selection, stone, Map.of());
            var swaps = suggestions.swaps(mix, 0, false, "");
            test.assertTrue(!swaps.lighter().isEmpty() && !swaps.darker().isEmpty() && !swaps.other().isEmpty(),
                    "Stone bricks should offer lighter and darker related blocks and a separate Other group");
            test.assertTrue(swaps.other().stream().noneMatch(block ->
                            swaps.lighter().contains(block) || swaps.same().contains(block) || swaps.darker().contains(block)),
                    "Other candidates must be distinct from the primary tone groups");
            test.assertTrue(!swapContains(swaps, Blocks.RED_WOOL),
                    "Red wool must not appear in an unfiltered stone brick swap group");
            for (var group : List.of(swaps.lighter(), swaps.same(), swaps.darker())) {
                double previous = Double.POSITIVE_INFINITY;
                for (var block : group) {
                    double lightness = measuredLightness(block, selection);
                    test.assertTrue(block != Blocks.STONE_BRICKS && lightness <= previous,
                            "Each tone group must omit the selected reference and descend in measured lightness");
                    previous = lightness;
                }
            }
            double reference = measuredLightness(Blocks.STONE_BRICKS, selection);
            test.assertTrue(measuredLightness(swaps.lighter().getLast(), selection) > reference
                            && measuredLightness(swaps.darker().getFirst(), selection) < reference,
                    "Lighter and darker candidates must fall on the corresponding side of the selected block");
            test.assertTrue(swaps.equals(suggestions.swaps(mix.withBlocks(mix.blocks().reversed()), 1, false, "")),
                    "Selecting the stone brick row must use its measured tones when it is the second material");

            var lighter = swaps.lighter().getFirst();
            var darker = swaps.darker().getFirst();
            var stocked = new BrushSuggestions(level, selection, stone,
                    Map.of(lighter.asItem(), 1, darker.asItem(), 1, Items.STONE_BRICKS, 1));
            var stockedSwaps = stocked.swaps(mix, 0, true, "");
            test.assertTrue(stockedSwaps.lighter().equals(List.of(lighter)) && stockedSwaps.same().isEmpty()
                            && stockedSwaps.darker().equals(List.of(darker)) && stockedSwaps.other().isEmpty(),
                    "Inventory mode must exclude the already used stone bricks and all unstocked materials");

            var woolStock = new BrushSuggestions(level, selection, stone, Map.of(Items.RED_WOOL, 1));
            var noRelatedStock = woolStock.swaps(mix, 0, true, "");
            test.assertTrue(noRelatedStock.lighter().isEmpty() && noRelatedStock.same().isEmpty()
                            && noRelatedStock.darker().isEmpty() && noRelatedStock.other().isEmpty(),
                    "Inventory mode must leave the picker empty when all available stock is unrelated");
            var searched = woolStock.swaps(mix, 0, true, "red wool");
            test.assertTrue(searched.lighter().isEmpty() && searched.same().isEmpty()
                            && searched.darker().isEmpty() && searched.other().equals(List.of(Blocks.RED_WOOL)),
                    "Searching for red wool must return it in Other without treating it as a related tone");
            test.succeed();
        } finally {
            level.setBlockAndUpdate(base, Blocks.AIR.defaultBlockState());
        }
    }

    private static double measuredLightness(Block block, PaintSelection selection) {
        return measuredFace(block, selection).l();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void brushSwapPickerAdaptsToMeasuredWoolFaceColors(GameTestHelper test) {
        var level = test.getLevel();
        var base = test.absolutePos(new BlockPos(1, 34, 4));
        try {
            var white = Blocks.WHITE_WOOL.defaultBlockState();
            level.setBlockAndUpdate(base, white);
            var whiteFace = PaintSelection.corner(level, base, Direction.NORTH);
            var whiteMix = new BrushMix(List.of(Blocks.WHITE_WOOL, Blocks.CALCITE), 0, 0, 431, BrushMix.Pattern.PATCHES);
            var whiteSuggestions = new BrushSuggestions(level, whiteFace, white, Map.of());
            var whiteSwaps = whiteSuggestions.swaps(whiteMix, 0, false, "");
            test.assertTrue(List.of(whiteSwaps.lighter(), whiteSwaps.same(), whiteSwaps.darker()).stream()
                            .anyMatch(group -> group.contains(Blocks.CALCITE)),
                    "Calcite must remain a related white wool option even when another row already uses it");
            test.assertTrue(whiteSwaps.darker().contains(Blocks.BONE_BLOCK) && !swapContains(whiteSwaps, Blocks.WHITE_WOOL),
                    "The north-facing white wool scale should show the darker bone side and omit its selected reference");
            test.assertTrue(whiteSwaps.darker().contains(Blocks.LIGHT_GRAY_WOOL),
                    "The widened darker scale for white wool should include light gray wool");
            test.assertTrue(whiteSuggestions.swaps(whiteMix, 0, false, "calcite").other().contains(Blocks.CALCITE)
                            && whiteSuggestions.swaps(whiteMix, 0, false, "white wool").other().contains(Blocks.WHITE_WOOL),
                    "Name search must find both another row's material and the selected reference");
            var stockedWhite = new BrushSuggestions(level, whiteFace, white, Map.of(Items.CALCITE, 1));
            var stockedSwaps = stockedWhite.swaps(whiteMix, 0, true, "");
            test.assertTrue(List.of(stockedSwaps.lighter(), stockedSwaps.same(), stockedSwaps.darker(), stockedSwaps.other()).stream()
                            .flatMap(List::stream).toList().equals(List.of(Blocks.CALCITE))
                            && stockedWhite.swaps(whiteMix, 0, true, "calcite").other().contains(Blocks.CALCITE)
                            && stockedWhite.swaps(whiteMix, 0, true, "white wool").other().isEmpty(),
                    "Inventory mode must keep the stocked Calcite and filter unstocked blocks from normal results and name search");

            record WoolTone(Block wool, Block darker, Block unrelated) {}
            var tones = List.of(
                    new WoolTone(Blocks.YELLOW_WOOL, Blocks.YELLOW_TERRACOTTA, Blocks.BLUE_WOOL),
                    new WoolTone(Blocks.ORANGE_WOOL, Blocks.ORANGE_TERRACOTTA, Blocks.BLUE_WOOL),
                    new WoolTone(Blocks.RED_WOOL, Blocks.RED_TERRACOTTA, Blocks.BLUE_WOOL),
                    new WoolTone(Blocks.GREEN_WOOL, Blocks.GREEN_TERRACOTTA, Blocks.MAGENTA_WOOL),
                    new WoolTone(Blocks.BLUE_WOOL, Blocks.LAPIS_BLOCK, Blocks.YELLOW_WOOL));
            for (var tone : tones) {
                var source = tone.wool().defaultBlockState();
                level.setBlockAndUpdate(base, source);
                var selection = PaintSelection.corner(level, base, Direction.NORTH);
                var mix = whiteMix.withBlocks(List.of(tone.wool()));
                var swaps = new BrushSuggestions(level, selection, source, Map.of()).swaps(mix, 0, false, "");
                test.assertTrue(swaps.darker().contains(tone.darker()) && !swapContains(swaps, tone.unrelated()),
                        Compat.getBlockId(tone.wool()) + " should offer " + Compat.getBlockId(tone.darker())
                                + " as a darker shade and omit " + Compat.getBlockId(tone.unrelated()));
                if (tone.wool() == Blocks.ORANGE_WOOL) {
                    test.assertTrue(swaps.darker().contains(Blocks.BROWN_WOOL),
                            "The widened darker scale for orange wool should include brown wool");
                }
                if (tone.wool() == Blocks.YELLOW_WOOL) {
                    test.assertTrue(swaps.darker().contains(Blocks.HAY_BLOCK), "Yellow wool should offer the darker hay side");
                    test.assertTrue(swaps.other().size() >= 2, "Yellow wool should offer multiple neighboring hues");
                    var reference = measuredFace(tone.wool(), selection);
                    double previous = 0;
                    for (var block : swaps.other()) {
                        double delta = hueDistance(reference, measuredFace(block, selection));
                        test.assertTrue(delta + 1e-12 >= previous, "Neighboring hues must be ordered by absolute OKLab hue angle");
                        previous = delta;
                    }
                }
            }
            test.succeed();
        } finally {
            level.setBlockAndUpdate(base, Blocks.AIR.defaultBlockState());
        }
    }

    private static boolean swapContains(BrushSuggestions.Swaps swaps, Block block) {
        return List.of(swaps.lighter(), swaps.same(), swaps.darker(), swaps.other(), swaps.remainingMix()).stream()
                .anyMatch(group -> group.contains(block));
    }

    private static Pigments.Face measuredFace(Block block, PaintSelection selection) {
        return Pigments.appearance(block.withPropertiesOf(selection.anchorState()), selection.face());
    }

    private static double hueDistance(Pigments.Face reference, Pigments.Face candidate) {
        double referenceAngle = Math.atan2(reference.b(), reference.a());
        double candidateAngle = Math.atan2(candidate.b(), candidate.a());
        return Math.abs(Math.IEEEremainder(candidateAngle - referenceAngle, 2 * Math.PI));
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void automaticBrushMixSizesAndSavedBlocksRemainExact(GameTestHelper test) {
        var player = painter(test, 0);
        var level = test.getLevel();
        var base = test.absolutePos(new BlockPos(1, 34, 4));
        var brush = player.getMainHandItem();
        var stone = Blocks.STONE_BRICKS.defaultBlockState();
        var smallWall = BlockPos.betweenClosedStream(base, base.offset(7, 7, 0)).map(BlockPos::immutable).toList();
        var largeWall = BlockPos.betweenClosedStream(base, base.offset(11, 11, 0)).map(BlockPos::immutable).toList();
        try {
            smallWall.forEach(pos -> level.setBlockAndUpdate(pos, stone));
            var small = PaintSelection.surface(level, PaintSelection.corner(level, base, Direction.NORTH), smallWall.size());
            test.assertTrue(small.cells().size() == 64, "Expected the full 8-by-8 wall");
            var smallMix = PaintService.preview(player, small, null, brush).mix();
            test.assertTrue(smallMix != null && smallMix.blocks().size() == 3 && smallMix.blocks().stream().distinct().count() == 3,
                    "The automatic mix for 64 stone bricks should contain three distinct blocks");

            largeWall.forEach(pos -> level.setBlockAndUpdate(pos, stone));
            var large = PaintSelection.surface(level, PaintSelection.corner(level, base, Direction.NORTH), largeWall.size());
            test.assertTrue(large.cells().size() == 144, "Expected the full 12-by-12 wall");
            var largeMix = PaintService.preview(player, large, null, brush).mix();
            test.assertTrue(largeMix != null && largeMix.blocks().size() == 5 && largeMix.blocks().stream().distinct().count() == 5,
                    "The automatic mix for 144 stone bricks should contain five distinct blocks");

            var materials = List.of(Blocks.BIRCH_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.WHITE_CONCRETE,
                    Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE);
            var patterns = List.of(BrushMix.Pattern.RANDOM, BrushMix.Pattern.VERTICAL, BrushMix.Pattern.HORIZONTAL);
            for (int count = 1; count <= materials.size(); count++) {
                var blocks = materials.subList(0, count);
                for (var pattern : patterns) {
                    var mix = largeMix.withBlocks(blocks).withSeed(431).withPattern(pattern);
                    PaintService.saveMix(player, mix, 100);
                    var restored = Compat.ItemStack_read(Compat.ItemStack_save(brush, level), level).orElseThrow();
                    test.assertTrue(mix.equals(BrushMix.read(restored)) && PaintStyle.TEXTURE.amount(restored, large) == 100,
                            "Saving must retain the exact ordered list of " + count + " blocks and the " + pattern + " settings");
                    var plan = PaintService.preview(player, large, null, restored).changes();
                    test.assertTrue(plan.size() == largeWall.size() && plan.keySet().containsAll(largeWall)
                                    && plan.values().stream().allMatch(state -> blocks.contains(state.getBlock()))
                                    && plan.equals(PaintService.plan(player, large)),
                            pattern + " must preview the same full wall after reload using only its " + count + " saved blocks");
                    if (pattern == BrushMix.Pattern.RANDOM) {
                        test.assertTrue(plan.values().stream().map(BlockState::getBlock).distinct().count() == count,
                                "Random must use all " + count + " saved blocks on this wall");
                    }
                }
            }
            test.succeed();
        } finally {
            largeWall.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void brushMixPatternsUseWallDirectionAndOutdoorGround(GameTestHelper test) {
        var player = painter(test, 0);
        var level = test.getLevel();
        var face = Direction.NORTH;
        var axis = PaintMaterials.gradientAxis(face, true);
        var base = test.absolutePos(new BlockPos(10, 41, 5));
        int width = 9, height = 7, groundColumns = 5;
        var source = Blocks.STONE_BRICKS.defaultBlockState();
        var mix = new BrushMix(Blocks.COBBLESTONE, Blocks.ANDESITE, Blocks.MOSSY_COBBLESTONE, 1, 2, 431);
        var wall = new LinkedHashMap<BlockPos, BlockState>();
        var ground = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < width; x++) {
            var column = base.relative(axis, x);
            for (int y = 0; y < height; y++) wall.put(column.above(y), source);
            for (int depth = 1; depth <= 3; depth++) {
                var turf = column.relative(face, depth).below();
                if (x < groundColumns) {
                    ground.put(turf, Blocks.GRASS_BLOCK.defaultBlockState());
                    ground.put(turf.below(), Blocks.DIRT.defaultBlockState());
                    ground.put(turf.below(2), Blocks.DIRT.defaultBlockState());
                } else {
                    ground.put(turf, Blocks.STONE.defaultBlockState());
                }
            }
        }
        try {
            wall.forEach(level::setBlockAndUpdate);
            ground.forEach(level::setBlockAndUpdate);
            var selection = PaintSelection.surface(level, PaintSelection.corner(level, base, face), wall.size());
            test.assertTrue(selection != null && selection.cells().size() == wall.size(),
                    "The fixture should expose the entire north-facing wall");
            var patches = new BrushMix(source.getBlock(), mix.variation(), mix.accent(), mix.look(), mix.detail(), mix.seed());
            var fullPatches = PaintService.planMix(player, selection, patches, 100);
            test.assertTrue(fullPatches.keySet().equals(wall.keySet()) && fullPatches.values().stream()
                            .allMatch(state -> state.is(patches.variation()) || state.is(patches.accent())),
                    "Full-intensity Patches should replace every cell with a different swatch when main matches the wall");
            var reversed = new BrushMix(patches.main(), patches.accent(), patches.variation(), patches.look(), patches.detail(), patches.seed());
            test.assertTrue(PaintService.planMix(player, selection, reversed, 100).equals(fullPatches),
                    "Patches should assign tones by lightness so exchanging variation and accent keeps the layout");

            var previousPatches = PaintService.planMix(player, selection, patches, 0);
            test.assertTrue(previousPatches.isEmpty(), "Zero intensity should leave the wall alone");
            boolean sawPartialCoverage = false;
            for (int amount = 5; amount <= 100; amount += 5) {
                var currentPatches = PaintService.planMix(player, selection, patches, amount);
                test.assertTrue(currentPatches.entrySet().containsAll(previousPatches.entrySet()),
                        "Increasing Patches intensity should preserve each previously chosen position and swatch");
                sawPartialCoverage |= !currentPatches.isEmpty() && currentPatches.size() < wall.size();
                previousPatches = currentPatches;
            }
            test.assertTrue(sawPartialCoverage, "Lower Patches intensity should change only part of the wall");

            boolean shuffledLayout = false;
            for (int seed : new int[]{0x12345678, 0x29AB5678, 0x53168712}) {
                var shuffled = new BrushMix(patches.main(), patches.variation(), patches.accent(), patches.look(), patches.detail(), seed);
                var shuffledPatches = PaintService.planMix(player, selection, shuffled, 100);
                test.assertTrue(shuffledPatches.keySet().equals(fullPatches.keySet()),
                        "Shuffling Patches should preserve full-intensity coverage");
                shuffledLayout |= !shuffledPatches.equals(fullPatches);
            }
            test.assertTrue(shuffledLayout, "Shuffling Patches should change the spatial swatch arrangement");

            var vertical = PaintService.planMix(player, selection, mix.withPattern(BrushMix.Pattern.VERTICAL), 100);
            var horizontal = PaintService.planMix(player, selection, mix.withPattern(BrushMix.Pattern.HORIZONTAL), 100);
            test.assertTrue(vertical.keySet().equals(wall.keySet()) && horizontal.keySet().equals(wall.keySet())
                            && vertical.containsValue(mix.variation().defaultBlockState())
                            && horizontal.containsValue(mix.variation().defaultBlockState()),
                    "Both gradients should cover the wall at full intensity and include the middle swatch");
            for (int x = 0; x < width; x++) {
                var column = base.relative(axis, x);
                test.assertTrue(vertical.get(column).is(mix.main()) && vertical.get(column.above(height - 1)).is(mix.accent()),
                        "Vertical Gradient should run from the main at the bottom to the accent at the top");
            }
            for (int y = 0; y < height; y++) {
                var start = base.above(y);
                test.assertTrue(horizontal.get(start).is(mix.main()) && horizontal.get(start.relative(axis, width - 1)).is(mix.accent()),
                        "Horizontal Gradient should follow the wall's facing-relative gradient direction");
            }

            var weathered = PaintService.planMix(player, selection, mix.withPattern(BrushMix.Pattern.GROUND), 100);
            test.assertTrue(!weathered.isEmpty()
                            && weathered.keySet().stream().anyMatch(pos -> pos.getY() == base.getY())
                            && weathered.keySet().stream().allMatch(pos -> {
                                int column = (pos.getX() - base.getX()) * axis.getStepX()
                                        + (pos.getZ() - base.getZ()) * axis.getStepZ();
                                return wall.containsKey(pos) && column < groundColumns && pos.getY() < base.getY() + 3;
                            }),
                    "Ground Weathering should affect the wall foot near supported outdoor grass and stop at its reach or a thin deck");

            var brush = player.getMainHandItem();
            var oldMix = new CompoundTag();
            oldMix.putString("Main", Compat.getBlockId(mix.main()));
            oldMix.putString("Variation", Compat.getBlockId(mix.variation()));
            oldMix.putString("Accent", Compat.getBlockId(mix.accent()));
            oldMix.putInt("Look", mix.look());
            oldMix.putInt("Detail", mix.detail());
            oldMix.putInt("Seed", mix.seed());
            var data = Compat.getTags(brush);
            data.put("PaintbrushMix", oldMix);
            Compat.saveCustomData(brush, data);
            var restored = Compat.ItemStack_read(Compat.ItemStack_save(brush, level), level).orElseThrow();
            test.assertTrue(mix.pattern() == BrushMix.Pattern.PATCHES && mix.equals(BrushMix.read(restored)),
                    "A saved mix from before the Pattern dropdown should retain its settings and use Patches");
            test.succeed();
        } finally {
            var air = Blocks.AIR.defaultBlockState();
            wall.keySet().forEach(pos -> level.setBlockAndUpdate(pos, air));
            ground.keySet().forEach(pos -> level.setBlockAndUpdate(pos, air));
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintSettingsStayOnEachBrushAndClampIntensity(GameTestHelper test) {
        var player = painter(test, 0);
        try {
            var brush = player.getMainHandItem();
            test.assertTrue(!PaintService.rectangle(brush) && PaintService.intensity(brush) == 30,
                    "A fresh brush should retain the advanced default intensity");
            PaintMaterials.setDistribution(brush, PaintMaterials.Distribution.RANDOM);
            fullIntensity(test, player);
            for (int i = 0; i < 24; i++) press(player, WandsMod.WandKeys.PAINT_INTENSITY_DOWN);
            test.assertTrue(PaintService.intensity(brush) == 0, "Intensity should stop at zero");
            press(player, WandsMod.WandKeys.PAINT_INTENSITY_UP);
            press(player, WandsMod.WandKeys.PAINT_MODE);
            press(player, WandsMod.WandKeys.PAINT_ADVANCED_NEXT);
            test.assertTrue(PaintService.distribution(brush) == 1, "Cycle should select Organic Patches");
            press(player, WandsMod.WandKeys.PAINT_ADVANCED_NEXT);
            test.assertTrue(PaintService.distribution(brush) == 2, "Cycle should select Vertical Gradient");
            press(player, WandsMod.WandKeys.PAINT_ADVANCED_PREVIOUS);
            test.assertTrue(PaintService.distribution(brush) == 1, "Reverse scroll should restore Organic Patches");
            var saved = brush.copy();
            test.assertTrue(PaintService.rectangle(saved) && PaintService.intensity(saved) == 5
                            && PaintService.distribution(saved) == 1,
                    "A copied brush retains the selected area, distribution, and intensity");
            var fresh = new ItemStack(brush.getItem());
            test.assertTrue(!PaintService.rectangle(fresh) && PaintService.intensity(fresh) == 30
                            && PaintService.distribution(fresh) == 0,
                    "Changing one brush should not change a separate brush");
            test.succeed();
        } finally {
            PlayerWand.remove_player(player);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void paintDistributionsAndIntensityUseStableSpatialPatterns(GameTestHelper test) {
        int[] weights = {1, 2, 3};
        var random = PaintMaterials.Distribution.RANDOM;
        var patches = PaintMaterials.Distribution.ORGANIC_PATCHES;
        var gradient = PaintMaterials.Distribution.VERTICAL_GRADIENT;
        int randomNeighbors = 0, patchNeighbors = 0, thirtyPercent = 0;
        for (int x = -16; x < 16; x++) {
            for (int y = 56; y < 88; y++) {
                var cell = new BlockPos(x, y, 3);
                int randomSwatch = PaintMaterials.materialIndex(random, weights, cell, 56, 87);
                int patchSwatch = PaintMaterials.materialIndex(patches, weights, cell, 56, 87);
                if (randomSwatch == PaintMaterials.materialIndex(random, weights, cell.east(), 56, 87)) randomNeighbors++;
                if (patchSwatch == PaintMaterials.materialIndex(patches, weights, cell.east(), 56, 87)) patchNeighbors++;
                if (PaintMaterials.affects(cell, 30)) {
                    thirtyPercent++;
                    test.assertTrue(PaintMaterials.affects(cell, 65),
                            "Increasing intensity should retain all cells from the lower-intensity preview");
                }
                test.assertTrue(!PaintMaterials.affects(cell, 0) && PaintMaterials.affects(cell, 100),
                        "Zero and full intensity should affect no cells and all cells respectively");
            }
        }
        test.assertTrue(thirtyPercent > 230 && thirtyPercent < 385, "Thirty percent should sample part of the wall");
        test.assertTrue(patchNeighbors > randomNeighbors + 150,
                "Organic patches should keep adjoining cells in one swatch more often than Random");
        test.assertTrue(PaintMaterials.materialIndex(gradient, weights, new BlockPos(-20, 56, 3), 56, 87) == 0
                        && PaintMaterials.materialIndex(gradient, weights, new BlockPos(20, 72, 3), 56, 87) == 1
                        && PaintMaterials.materialIndex(gradient, weights, new BlockPos(-20, 87, 3), 56, 87) == 2,
                "Vertical gradient should follow the palette from the lowest row to the highest across X");
        test.succeed();
    }

    private static ServerPlayer painter(GameTestHelper test, int materials) {
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.SURVIVAL);
        var brush = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "paintbrush"));
        test.assertFalse(brush == Items.AIR, "Paintbrush should be registered");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(brush));
        if (materials > 0) {
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SPRUCE_PLANKS, materials));
        }
        player.getInventory().setItem(3, new ItemStack(Items.IRON_AXE));
        PlayerWand.get(player).player_data.putIntArray("Tools", new int[]{3});
        player.giveExperiencePoints(100);
        return player;
    }

    private static void selectSpruce(ServerPlayer player) {
        PaintService.saveMix(player, new BrushMix(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_PLANKS,
                Blocks.SPRUCE_PLANKS, 1, 1, 431, BrushMix.Pattern.RANDOM), 100);
    }

    private static void panels(ServerLevel level, BlockPos base) {
        for (int x = 0; x <= 6; x++) {
            for (int y = 0; y <= 2; y++) {
                var state = x != 3 ? Blocks.OAK_PLANKS.defaultBlockState()
                        : (y == 0 ? Blocks.GLASS : Blocks.AIR).defaultBlockState();
                level.setBlockAndUpdate(base.offset(x, y, 0), state);
            }
        }
    }

    private static void clear(ServerLevel level, BlockPos base) {
        for (int x = 0; x <= 6; x++) {
            for (int y = 0; y <= 2; y++) {
                level.setBlockAndUpdate(base.offset(x, y, 0), Blocks.AIR.defaultBlockState());
            }
        }
    }

    private static int countPainted(ServerLevel level, BlockPos base) {
        int count = 0;
        for (int x = 0; x <= 6; x++) {
            for (int y = 0; y <= 2; y++) {
                if (level.getBlockState(base.offset(x, y, 0)).is(Blocks.SPRUCE_PLANKS)) count++;
            }
        }
        return count;
    }

    private static void fullIntensity(GameTestHelper test, ServerPlayer player) {
        for (int i = 0; i < 24; i++) press(player, WandsMod.WandKeys.PAINT_INTENSITY_UP);
        var brush = player.getMainHandItem();
        var style = PaintStyle.current(player, brush);
        test.assertTrue((style.simple(brush) ? style.amount(brush) : PaintService.intensity(brush)) == 100,
                "Intensity should stop at one hundred percent");
    }

    private static void aim(ServerPlayer player, BlockPos cell) {
        player.setPos(cell.getX() + 0.5, cell.getY() - 1, cell.getZ() - 2.5);
        lookAt(player, cell);
    }

    private static void aimFromWest(ServerPlayer player, BlockPos cell) {
        player.setPos(cell.getX() - 2.5, cell.getY() - 1, cell.getZ() + 0.5);
        lookAt(player, cell);
    }

    private static void lookAt(ServerPlayer player, BlockPos cell) {
        Vec3 delta = Vec3.atCenterOf(cell).subtract(player.getEyePosition());
        player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        player.setXRot((float) Math.toDegrees(Math.atan2(-delta.y, Math.hypot(delta.x, delta.z))));
    }

    private static void press(ServerPlayer player, WandsMod.WandKeys key) {
        WandsMod.process_keys(player, key.ordinal(), false, false);
    }
}
