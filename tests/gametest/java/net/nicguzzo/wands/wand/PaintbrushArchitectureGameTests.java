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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.WandsMod.WandKeys;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.paint.BrushMix;
import net.nicguzzo.wands.paint.ArchitecturalEffects;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PaintSelection;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.paint.PaintStyle;
import net.nicguzzo.wands.paint.Pigments;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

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
    public void smallWallShadowAndGradientKeepGentlerAutomaticTones(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.CREATIVE);
        BlockPos first = test.absolutePos(new BlockPos(1, 160, 5));
        try {
            var small = measureWallTones(test, player, first, 6, 3);
            var large = measureWallTones(test, player, interlockingWallOrigin(test, first, 16, 12), 16, 12);
            test.assertTrue(small.simpleShadow() > 0 && small.advancedShadow() > 0
                            && small.simpleShadow() <= .055 + 1e-6 && small.advancedShadow() <= .055 + 1e-6
                            && small.simpleShadow() < large.simpleShadow() && small.advancedShadow() < large.advancedShadow()
                            && small.gradient() > 0 && small.gradient() <= .11 + 1e-6 && small.gradient() < large.gradient(),
                    "Automatic stone-brick tones should stay closer to the base on the 6x3 wall than on the 16x12 wall"
                            + " (small=" + small + ", large=" + large + ")");
            test.succeed();
        } finally {
            PlayerWand.remove_player(player);
        }
    }

    // The painterly edge varies with world coordinates. A narrow facade can cross a nearly level part.
    private static BlockPos interlockingWallOrigin(GameTestHelper test, BlockPos first, int width, int height) {
        int[] thresholds = {3, 4};
        for (int offset = 0; offset < 64; offset++) {
            var origin = first.east(offset * width);
            boolean previousMixed = false;
            for (int y = 1; y < height - 1; y++) {
                int tones = 0;
                for (int x = 0; x < width; x++) {
                    int index = PaintMaterials.gradientIndex(thresholds, origin.offset(x, y, 0), Direction.UP,
                            origin.getY(), origin.getY() + height - 1, false);
                    tones |= 1 << index;
                }
                boolean mixed = tones == 3;
                if (mixed && previousMixed) return origin;
                previousMixed = mixed;
            }
        }
        test.fail("Could not find a 16x12 facade with interlocking rows in the 3:1 gradient");
        return first;
    }

    private record TonalSpans(double simpleShadow, double advancedShadow, double gradient) {}

    private static TonalSpans measureWallTones(GameTestHelper test, ServerPlayer player, BlockPos first, int width, int height) {
        var level = test.getLevel();
        var brush = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "paintbrush")));
        player.setItemInHand(InteractionHand.MAIN_HAND, brush);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        BlockPos base = first.east(width / 2 - 1);
        BlockPos openTop = first.east(width - 2).above(height - 1);
        var bricks = Blocks.STONE_BRICKS.defaultBlockState();
        double source = lightness(bricks);
        try {
            wall(level, first, width, height);
            for (int x = 0; x < width / 2; x++) set(level, first.east(x).above(height).north(), Blocks.SPRUCE_PLANKS);
            aimNorthFace(player, base.above());
            press(player, WandKeys.PAINT_SELECT);
            press(player, WandKeys.PAINT_DISTRIBUTION);
            var lock = PlayerWand.get(player).paintLock;
            test.assertTrue(lock != null && lock.cells().size() == width * height && PaintStyle.current(player, brush) == PaintStyle.SHADOW,
                    "The enclosed and open sides of the wall must both be locked in simple Shadow");
            for (int amount = 35; amount < 100; amount += 5) press(player, WandKeys.PAINT_INTENSITY_UP);
            var simple = PaintService.plan(player, lock);
            press(player, WandKeys.PAINT_ADVANCED_NEXT);
            press(player, WandKeys.PAINT_ADVANCED_PREVIOUS);
            test.assertTrue(PaintStyle.current(player, brush) == PaintStyle.SHADOW && !PaintStyle.SHADOW.simple(brush),
                    "Advanced reverse scroll from Runoff should select advanced Shadow");
            for (int strength = 75; strength < 100; strength += 5) press(player, WandKeys.PAINT_STRENGTH_UP);
            var advanced = PaintService.plan(player, lock);
            test.assertTrue(!simple.containsKey(openTop) && !advanced.containsKey(openTop),
                    "An uncovered top row cell should remain original in either Shadow mode");
            // A single covered brick may retain its original tone. Compare the darkest shade
            // actually present on each wall, under the same half-width overhang.
            double simpleDrop = source - simple.values().stream().mapToDouble(PaintbrushArchitectureGameTests::lightness).min().orElse(source);
            double advancedDrop = source - advanced.values().stream().mapToDouble(PaintbrushArchitectureGameTests::lightness).min().orElse(source);

            press(player, WandKeys.PAINT_ADVANCED_PREVIOUS);
            test.assertTrue(PaintStyle.current(player, brush) == PaintStyle.GRADIENT,
                    "Advanced reverse scroll from Shadow should select Gradient");
            for (int intensity = 30; intensity < 100; intensity += 5) press(player, WandKeys.PAINT_INTENSITY_UP);
            var gradient = PaintService.plan(player, lock);
            var bands = gradientBands(gradient, first, width, height, bricks);
            test.assertTrue(gradient.equals(PaintService.plan(player, lock)) && bands.meanSpan() > 0,
                    "A stable plan should keep the average upper row lighter than the average lower row");
            if (height > 3) {
                test.assertTrue(bands.mixedRows() >= height / 2 && bands.interlockedRows() >= 3
                                && bands.solidSlabs() == 0 && bands.mixedEndpoint(),
                        "The taller gradient should interlock adjacent tones without broad uniform rows or forced endpoints: " + bands);
            }
            if (height == 3) {
                test.assertTrue(java.util.stream.Stream.of(simple, advanced, gradient).flatMap(plan -> plan.values().stream())
                                .allMatch(state -> Math.abs(lightness(state) - source) <= .055 + 1e-6),
                        "Every automatic swatch on the small wall should stay within 0.055 OKLab lightness of the brick");
            }

            var chosen = new SimpleContainer(54);
            chosen.setItem(0, new ItemStack(Items.POLISHED_DEEPSLATE, height == 3 ? 1 : 3));
            chosen.setItem(1, new ItemStack(Items.QUARTZ_BLOCK));
            var palette = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "palette")));
            PaletteItem.setInventory(palette, chosen, level);
            PaletteItem.setMode(palette, PaletteItem.PaletteMode.VERTICAL_GRADIENT);
            player.setItemInHand(InteractionHand.OFF_HAND, palette);
            var manual = new java.util.HashMap<BlockPos, BlockState>();
            int[] weights = {chosen.getItem(0).getCount(), chosen.getItem(0).getCount() + 1};
            for (var cell : lock.cells()) {
                int index = PaintMaterials.gradientIndex(weights, cell, Direction.UP, first.getY(), first.getY() + height - 1, false);
                manual.put(cell, Block.byItem(chosen.getItem(index).getItem()).defaultBlockState());
            }
            var manualBands = gradientBands(manual, first, width, height, bricks);
            long dark = manual.values().stream().filter(state -> state.is(Blocks.POLISHED_DEEPSLATE)).count();
            test.assertTrue(manual.size() == width * height && dark > 0 && dark < manual.size()
                            && (height == 3 ? manualBands.meanSpan() > bands.meanSpan()
                                    : dark > manual.size() / 2 && manualBands.interlockedRows() > 0),
                    "Independent Palette gradients should retain endpoint contrast and weighted transitions: " + manualBands);
            test.assertTrue(gradient.equals(PaintService.plan(player, lock)),
                    "An offhand Palette must not replace the automatic gradient");
            var tags = Compat.getTags(brush);
            String id = PaletteItem.getOrCreateId(palette);
            tags.putString("PaintPalette", id);
            tags.putString("PaintOffhandPalette", id);
            tags.putBoolean("PaintExplicitPalette", true);
            tags.putString("PaintSourceChoice", "palette");
            var surfaces = new net.minecraft.nbt.CompoundTag();
            surfaces.putString(Compat.getBlockId(bricks.getBlock()), id);
            tags.put("PaintSurfacePalettes", surfaces);
            var sample = new ItemStack(Items.QUARTZ_BLOCK);
            tags.put("PaintMaterial", Compat.ItemStack_save(sample, level));
            Compat.saveCustomData(brush, tags);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.getInventory().setItem(12, palette);
            test.assertTrue(gradient.equals(PaintService.plan(player, lock)),
                    "Old material and Palette tags must not reactivate inventory Palettes or saved samples");
            var shulker = new ItemStack(Items.SHULKER_BOX);
            var slots = Compat.get_shulker_contents(shulker);
            slots.set(4, palette);
            Compat.set_shulker_contents(shulker, slots);
            player.getInventory().setItem(12, shulker);
            test.assertTrue(gradient.equals(PaintService.plan(player, lock)),
                    "A legacy Palette reference must stay inactive inside a shulker");
            player.setItemInHand(InteractionHand.OFF_HAND, sample);
            test.assertTrue(gradient.equals(PaintService.plan(player, lock)),
                    "Offhand blocks must supply stock without selecting a brush color");
            player.getInventory().setItem(12, ItemStack.EMPTY);
            return new TonalSpans(simpleDrop, advancedDrop, bands.meanSpan());
        } finally {
            press(player, WandKeys.PAINT_CANCEL);
            eraseWall(level, first, width, height);
            for (int x = 0; x < width / 2; x++) set(level, first.east(x).above(height).north(), Blocks.AIR);
        }
    }

    private record GradientBands(double meanSpan, int mixedRows, int interlockedRows, int solidSlabs, boolean mixedEndpoint) {}

    private static GradientBands gradientBands(Map<BlockPos, BlockState> plan, BlockPos first,
                                                int width, int height, BlockState source) {
        Set<Double> previous = Set.of();
        int mixedRows = 0, interlockedRows = 0, solidSlabs = 0;
        boolean mixedEndpoint = false;
        double bottom = 0, top = 0;
        for (int y = 0; y < height; y++) {
            var tones = new HashSet<Double>();
            double total = 0;
            for (int x = 0; x < width; x++) {
                double tone = lightness(plan.getOrDefault(first.offset(x, y, 0), source));
                tones.add(tone);
                total += tone;
            }
            if (tones.size() > 1) mixedRows++;
            if (tones.stream().filter(previous::contains).count() > 1) interlockedRows++;
            if (tones.size() == 1 && tones.equals(previous)) solidSlabs++;
            if (y == 0) bottom = total / width;
            if (y == height - 1) top = total / width;
            if ((y == 0 || y == height - 1) && tones.size() > 1) mixedEndpoint = true;
            previous = tones;
        }
        return new GradientBands(top - bottom, mixedRows, interlockedRows, solidSlabs, mixedEndpoint);
    }

    private static double lightness(BlockState state) {
        return Pigments.appearance(state, Direction.NORTH).l();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void mixedGroundKeepsPlantsSparseAndAccountsForEachPlacedMaterial(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        PlayerWand.add_player(player);
        player.setGameMode(GameType.SURVIVAL);
        player.giveExperiencePoints(200);
        var brush = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", "paintbrush")));
        player.setItemInHand(InteractionHand.MAIN_HAND, brush);
        player.getInventory().setItem(3, new ItemStack(Items.DIAMOND_PICKAXE));
        int protectedSlot = 6, lichenSlot = 7, vineSlot = 8, pigmentSlot = 9;
        var namedLichen = new ItemStack(Items.GLOW_LICHEN);
        namedLichen.set(DataComponents.CUSTOM_NAME, Component.literal("Workshop growth stock"));
        player.getInventory().setItem(protectedSlot, namedLichen);
        player.getInventory().setItem(lichenSlot, new ItemStack(Items.GLOW_LICHEN, 2));
        player.getInventory().setItem(vineSlot, new ItemStack(Items.VINE));
        BlockPos first = test.absolutePos(new BlockPos(1, 168, 5));
        int width = 48, height = 5, shadeFrom = 2, shadeTo = 27;
        BlockPos anchor = first.east(12).above(3);
        BlockPos occupied = first.north();
        BlockPos alreadyGrowing = first.east().north();
        var facingBack = MultifaceBlock.getFaceProperty(Direction.SOUTH);
        var existingLichen = Blocks.GLOW_LICHEN.defaultBlockState().setValue(facingBack, true);
        var brick = Blocks.STONE_BRICKS.defaultBlockState();
        var wand = PlayerWand.get(player);
        try {
            for (int x = -1; x <= width; x++) {
                level.getChunkAt(first.east(x).north(5));
                level.getChunkAt(first.east(x).south());
            }
            wall(level, first, width, height);
            for (int x = 0; x < width; x++) {
                for (int depth = 1; depth <= 4; depth++) {
                    var grass = first.east(x).north(depth).below();
                    set(level, grass.below(), Blocks.DIRT);
                    set(level, grass, Blocks.GRASS_BLOCK);
                }
                if (x >= shadeFrom && x <= shadeTo) {
                    set(level, first.east(x).above(2).north(), Blocks.SPRUCE_PLANKS);
                    set(level, first.east(x).above(2).north(2), Blocks.SPRUCE_PLANKS);
                }
            }
            set(level, occupied, Blocks.GLASS);
            level.setBlockAndUpdate(alreadyGrowing, existingLichen);
            aimNorthFace(player, anchor);
            press(player, WandKeys.PAINT_SELECT);
            var lock = wand.paintLock;
            test.assertTrue(lock != null && lock.face() == Direction.NORTH, "Expected a lock on the north-facing bricks");
            selectMixedGround(test, player);
            var plan = PaintService.plan(player, lock);
            long lichen = plan.values().stream().filter(state -> state.is(Blocks.GLOW_LICHEN)).count();
            long vines = plan.values().stream().filter(state -> state.is(Blocks.VINE)).count();
            long pigment = plan.size() - lichen - vines;
            test.assertTrue(lichen >= 3 && vines > 0 && vines < lichen && pigment > lichen + vines
                            && plan.size() < lock.cells().size() && plan.values().stream().anyMatch(PaintbrushArchitectureGameTests::mossPigment)
                            && plan.equals(PaintService.plan(player, lock)),
                    "Ground should leave original brick visible and repeat its mix of earthy and green pigments, sparse lichen and rarer vines"
                            + " (pigment=" + pigment + ", lichen=" + lichen + ", vines=" + vines + ")");
            test.assertTrue(plan.entrySet().stream().allMatch(entry -> {
                var pos = entry.getKey();
                var state = entry.getValue();
                if (!wallGrowth(state)) return lock.cells().contains(pos);
                if (!lock.cells().contains(pos.south()) || plan.containsKey(pos.south()) || !level.getBlockState(pos).isAir()) return false;
                int column = pos.getX() - first.getX();
                return state.is(Blocks.VINE) ? state.getValue(VineBlock.SOUTH) && pos.getY() < first.getY() + 2
                        && column >= shadeFrom && column <= shadeTo : state.getValue(facingBack);
            }), "Plants should occupy clear exterior positions and vines must attach only beneath the deep part of the eave");

            var lateGlass = plan.entrySet().stream().filter(entry -> entry.getValue().is(Blocks.GLOW_LICHEN))
                    .map(Map.Entry::getKey).findFirst().orElseThrow();
            set(level, lateGlass, Blocks.GLASS);
            var refreshed = PaintService.plan(player, lock);
            var moss = refreshed.values().stream().filter(PaintbrushArchitectureGameTests::mossPigment).findFirst().orElseThrow();
            var mossItem = moss.getBlock().asItem();
            player.getInventory().setItem(pigmentSlot, new ItemStack(mossItem));
            press(player, WandKeys.PAINT_CONFIRM);
            test.assertTrue(wand.paintLock == lock && !refreshed.containsKey(lateGlass) && refreshed.equals(wand.paintExpected)
                            && player.getInventory().getItem(lichenSlot).getCount() == 2
                            && player.getInventory().getItem(vineSlot).getCount() == 1
                            && player.getInventory().getItem(pigmentSlot).getCount() == 1
                            && protectedLichenIntact(player.getInventory().getItem(protectedSlot)),
                    "A new obstruction should refresh the mixed preview without spending or altering stock");
            press(player, WandKeys.PAINT_CONFIRM);
            long placedLichen = appliedCount(level, refreshed, Items.GLOW_LICHEN);
            long placedVines = appliedCount(level, refreshed, Items.VINE);
            long placedMoss = appliedCount(level, refreshed, mossItem);
            test.assertTrue(wand.paintLock == null && placedLichen == 2 && placedVines == 1 && placedMoss == 1
                            && player.getInventory().getItem(lichenSlot).isEmpty() && player.getInventory().getItem(vineSlot).isEmpty()
                            && player.getInventory().getItem(pigmentSlot).isEmpty()
                            && protectedLichenIntact(player.getInventory().getItem(protectedSlot)),
                    "Mixed Survival should debit each successful placement independently and preserve named stock"
                            + " (lichen=" + placedLichen + ", vines=" + placedVines + ", moss=" + placedMoss + ")");
            press(player, WandKeys.PAINT_CONFIRM);
            test.assertTrue(appliedCount(level, refreshed, Items.GLOW_LICHEN) == placedLichen
                            && appliedCount(level, refreshed, Items.VINE) == placedVines
                            && appliedCount(level, refreshed, mossItem) == placedMoss && level.getBlockState(occupied).is(Blocks.GLASS)
                            && level.getBlockState(lateGlass).is(Blocks.GLASS) && level.getBlockState(alreadyGrowing) == existingLichen,
                    "Repeated confirmation must preserve material, glass and pre-existing growth");

            refreshed.forEach((pos, state) -> level.setBlockAndUpdate(pos, wallGrowth(state) ? Blocks.AIR.defaultBlockState() : brick));
            player.setGameMode(GameType.CREATIVE);
            press(player, WandKeys.PAINT_SELECT);
            var creativeLock = wand.paintLock;
            test.assertTrue(creativeLock != null, "Restored workshop should lock again in Creative");
            selectMixedGround(test, player);
            var creative = PaintService.plan(player, creativeLock);
            test.assertTrue(creative.values().stream().anyMatch(PaintbrushArchitectureGameTests::wallGrowth)
                            && creative.values().stream().anyMatch(PaintbrushArchitectureGameTests::mossPigment),
                    "Creative should preview both categories in one action");
            press(player, WandKeys.PAINT_CONFIRM);
            test.assertTrue(creative.entrySet().stream().allMatch(entry -> level.getBlockState(entry.getKey()) == entry.getValue()),
                    "Creative apply must match the full mixed preview exactly");
            press(player, WandKeys.UNDO);
            test.assertTrue(creative.entrySet().stream().allMatch(entry -> wallGrowth(entry.getValue())
                            ? level.getBlockState(entry.getKey()).isAir() : level.getBlockState(entry.getKey()) == brick)
                            && level.getBlockState(occupied).is(Blocks.GLASS) && level.getBlockState(lateGlass).is(Blocks.GLASS)
                            && level.getBlockState(alreadyGrowing) == existingLichen,
                    "One Creative undo should restore the original pigment and remove only the newly attached plants");
            press(player, WandKeys.PAINT_RECALL);
            var recalled = wand.paintLock;
            test.assertTrue(recalled != null && PaintService.plan(player, recalled).equals(creative),
                    "Recalling after Ground Weathering undo should restore the full mixed preview including plants");
            press(player, WandKeys.PAINT_CONFIRM);
            test.assertTrue(creative.entrySet().stream().allMatch(entry -> level.getBlockState(entry.getKey()) == entry.getValue()),
                    "Repainting Ground Weathering after undo should reapply both pigment and plants");
            press(player, WandKeys.UNDO);
            test.assertTrue(creative.entrySet().stream().allMatch(entry -> wallGrowth(entry.getValue())
                            ? level.getBlockState(entry.getKey()).isAir() : level.getBlockState(entry.getKey()) == brick),
                    "Undoing the repainted Ground Weathering stroke should restore the wall and remove plants again");
            test.succeed();
        } finally {
            eraseWall(level, first, width, height);
            for (int x = 0; x < width; x++) {
                for (int depth = 1; depth <= 4; depth++) {
                    for (int y = -2; y < height; y++) set(level, first.offset(x, y, -depth), Blocks.AIR);
                }
            }
            PlayerWand.remove_player(player);
        }
    }

    private static void selectMixedGround(GameTestHelper test, ServerPlayer player) {
        for (int i = 0; i < 3; i++) press(player, WandKeys.PAINT_DISTRIBUTION);
        test.assertTrue(PaintStyle.current(player, player.getMainHandItem()) == PaintStyle.GROUND,
                "The standard simple cycle should select mixed Ground without another finish control");
        for (int amount = 35; amount < 100; amount += 5) press(player, WandKeys.PAINT_INTENSITY_UP);
        test.assertTrue(PaintStyle.GROUND.amount(player.getMainHandItem()) == 100,
                "The locked Ground preview should reach full intensity");
    }

    private static boolean wallGrowth(BlockState state) {
        return state.is(Blocks.GLOW_LICHEN) || state.is(Blocks.VINE);
    }

    private static boolean mossPigment(BlockState state) {
        return state.is(Blocks.MOSSY_STONE_BRICKS) || state.is(Blocks.MOSSY_COBBLESTONE);
    }

    private static long appliedCount(ServerLevel level, Map<BlockPos, BlockState> plan, Item material) {
        return plan.entrySet().stream().filter(entry -> entry.getValue().getBlock().asItem() == material
                && level.getBlockState(entry.getKey()) == entry.getValue()).count();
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
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SPRUCE_PLANKS, 64));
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
            var stock = changed.values().stream().collect(java.util.stream.Collectors.groupingBy(
                    state -> state.getBlock().asItem(), java.util.stream.Collectors.counting()));
            int slot = 9;
            for (var entry : stock.entrySet()) {
                player.getInventory().setItem(slot++, new ItemStack(entry.getKey(), entry.getValue().intValue()));
            }
            WandsMod.process_keys(player, WandsMod.WandKeys.PAINT_CONFIRM.ordinal(), false, false);
            test.assertTrue(wand.paintLock != null && wand.paintExpected.equals(changed)
                            && player.getOffhandItem().getCount() == 64
                            && stock.entrySet().stream().allMatch(e -> player.getInventory().countItem(e.getKey()) == e.getValue())
                            && player.getInventory().getItem(3).getDamageValue() == 0,
                    "An environmental edit must refresh and keep the lock without spending material or tool durability");
            test.assertTrue(changed.keySet().stream().allMatch(p -> level.getBlockState(p).is(Blocks.STONE_BRICKS)),
                    "The first confirmation after the edit must leave every changed cell untouched");
            WandsMod.process_keys(player, WandsMod.WandKeys.PAINT_CONFIRM.ordinal(), false, false);
            test.assertTrue(wand.paintLock == null && player.getOffhandItem().getCount() == 64
                            && stock.keySet().stream().allMatch(item -> player.getInventory().countItem(item) == 0)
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
        var mix = new BrushMix(Blocks.POLISHED_DEEPSLATE, Blocks.STONE_BRICKS, Blocks.SMOOTH_STONE,
                1, 1, 431, BrushMix.Pattern.RANDOM);
        var tones = mix.blocks();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(brush));
        PaintService.saveMix(player, mix, 100);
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
