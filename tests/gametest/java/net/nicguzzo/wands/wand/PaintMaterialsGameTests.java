package net.nicguzzo.wands.wand;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PigmentPalette;
import net.nicguzzo.wands.menues.PaletteMenu;
import net.nicguzzo.wands.menues.PaletteMenuData;
import net.nicguzzo.wands.menues.PhysicalPaletteEditor;
import net.nicguzzo.wands.paint.Pigments;
import net.nicguzzo.wands.paint.PaintStyle;
import net.nicguzzo.wands.paint.TonalPalette;
import net.minecraft.world.level.block.Blocks;
import net.nicguzzo.wands.paint.PaintMaterials.Distribution;

import java.util.Arrays;

public class PaintMaterialsGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void brushSelectsPaletteWithoutChangingWandOffhand(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var brush = item("paintbrush");
        var spruce = palette(test, new ItemStack(Items.SPRUCE_PLANKS), ItemStack.EMPTY);
        var stone = palette(test, new ItemStack(Items.STONE), ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.MAIN_HAND, brush);
        player.setItemInHand(InteractionHand.OFF_HAND, spruce);
        player.getInventory().setItem(12, stone);
        test.assertTrue(chosen(player, brush).is(Items.SPRUCE_PLANKS), "Fresh brush should use explicit offhand");

        test.assertTrue(PaintMaterials.cyclePalette(player, brush), "Need a selectable palette in the inventory");
        PaintMaterials.rememberOffhand(player, brush);
        test.assertTrue(PaintMaterials.palette(player, brush) == stone && chosen(player, brush).is(Items.STONE),
                "Cycling and observing the same offhand must keep the selected stone palette");
        test.assertTrue(player.getOffhandItem() == spruce && player.getInventory().getItem(12) == stone,
                "Brush cycling must keep the wand offhand and saved palette in their slots");
        player.setItemInHand(InteractionHand.MAIN_HAND, item("diamond_wand"));
        test.assertTrue(player.getOffhandItem() == spruce, "The wand still has its spruce palette after the brush cycle");

        var restoredBrush = brush.copy();
        player.setItemInHand(InteractionHand.MAIN_HAND, restoredBrush);
        test.assertTrue(chosen(player, restoredBrush).is(Items.STONE),
                "The brush item must remember its palette through a copied stack and tool swap");
        var temporary = palette(test, new ItemStack(Items.BRICKS), ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, temporary);
        PaintMaterials.rememberOffhand(player, restoredBrush);
        test.assertTrue(chosen(player, restoredBrush).is(Items.BRICKS), "Equipping a new offhand palette must override the saved choice");
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        player.getInventory().setItem(13, temporary);
        PaintMaterials.rememberOffhand(player, restoredBrush);
        test.assertTrue(chosen(player, restoredBrush).is(Items.STONE), "Removing the temporary palette must restore the saved choice");
        var material = new ItemStack(Items.DIRT, 8);
        material.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Material sample"));
        player.setItemInHand(InteractionHand.OFF_HAND, material);
        test.assertTrue(chosen(player, restoredBrush).is(Items.DIRT), "A deliberate offhand change must override the cycle");
        PaintMaterials.rememberOffhand(player, restoredBrush);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        PaintMaterials.rememberOffhand(player, restoredBrush);
        var remembered = chosen(player, restoredBrush);
        test.assertTrue(remembered.is(Items.DIRT) && remembered.getCount() == 1
                        && remembered.getHoverName().getString().equals("Material sample") && material.getCount() == 8,
                "Remembering a material must preserve its components without removing or resizing the physical source");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void brushResolvesAndEditsTheSavedPaletteInAShulker(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var brush = item("paintbrush");
        var shulker = new ItemStack(Items.SHULKER_BOX);
        var slots = Compat.get_shulker_contents(shulker);
        slots.set(4, palette(test, new ItemStack(Items.STONE), ItemStack.EMPTY));
        Compat.set_shulker_contents(shulker, slots);
        player.setItemInHand(InteractionHand.MAIN_HAND, brush);
        player.getInventory().setItem(17, shulker);
        test.assertTrue(PaintMaterials.cyclePalette(player, brush), "A saved palette in a shulker should be selectable");
        var active = PaintMaterials.palette(player, brush);
        test.assertTrue(active.getItem() instanceof PaletteItem && !PaletteItem.getId(active).isBlank(),
                "The stored physical palette must get a stable identity");
        PaletteItem.setMode(active, PaletteItem.PaletteMode.ORGANIC_PATCHES);
        PaintMaterials.savePaletteEdits(player, active);
        var retained = Compat.get_shulker_contents(shulker).get(4);
        test.assertTrue(PaletteItem.getMode(retained) == PaletteItem.PaletteMode.ORGANIC_PATCHES
                        && PaintMaterials.resolve(player, brush.copy()).distribution() == Distribution.ORGANIC_PATCHES
                        && player.getInventory().getItem(17) == shulker && player.getOffhandItem().isEmpty(),
                "Shared edits must stay in the original nested palette rather than a duplicate in the brush");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void weightedGradientReadsFirstSlotAtBottom(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var brush = item("paintbrush");
        var palette = palette(test, new ItemStack(Items.STONE, 3), new ItemStack(Items.SPRUCE_PLANKS));
        PaletteItem.setMode(palette, PaletteItem.PaletteMode.VERTICAL_GRADIENT);
        player.setItemInHand(InteractionHand.OFF_HAND, palette);
        var selection = PaintMaterials.resolve(player, brush);
        int[] weighted = {3, 4};
        for (int y = 68; y <= 71; y++) {
            int wandIndex = PaintMaterials.materialIndex(Distribution.VERTICAL_GRADIENT, weighted, new BlockPos(-81, y, 327), 68, 71);
            test.assertTrue(wandIndex == (y < 71 ? 0 : 1),
                    "An ordinary wand should still place three weighted stone rows and one upper spruce row");
        }
        test.assertTrue(PaintMaterials.materialIndex(Distribution.VERTICAL_GRADIENT, weighted, new BlockPos(10, 71, 7), 71, 71) < 0,
                "The ordinary wand calculation must still reject an empty vertical range");
        int[] stoneRows = new int[4];
        for (int x = -64; x < 64; x++) {
            for (int z = 16; z < 32; z++) {
                for (int row = 0; row < stoneRows.length; row++) {
                    var material = selection.materialAt(new BlockPos(x, 68 + row, z), 68, 71);
                    test.assertTrue(material.is(Items.STONE) || material.is(Items.SPRUCE_PLANKS),
                            "The Paintbrush should use only the two specified palette entries");
                    if (material.is(Items.STONE)) stoneRows[row]++;
                }
            }
        }
        test.assertTrue(stoneRows[0] > stoneRows[3] && Arrays.stream(stoneRows).sum() > 4096,
                "The weight and lower placement of the first Paintbrush swatch should survive blending: "
                        + Arrays.toString(stoneRows));

        var singleRow = palette(test, new ItemStack(Items.COBBLESTONE), new ItemStack(Items.STONE, 16));
        var grid = PaletteItem.getInventory(singleRow, test.getLevel());
        grid.setItem(19, new ItemStack(Items.SPRUCE_PLANKS));
        PaletteItem.setInventory(singleRow, grid, test.getLevel());
        PaletteItem.setMode(singleRow, PaletteItem.PaletteMode.VERTICAL_GRADIENT);
        player.setItemInHand(InteractionHand.OFF_HAND, singleRow);
        var oneRowSelection = PaintMaterials.resolve(player, brush);
        for (int x = -16; x <= 16; x++) {
            test.assertTrue(oneRowSelection.materialAt(new BlockPos(x, 71, 7), 71, 71).is(Items.STONE),
                    "A one-row Paintbrush selection should sample the middle of the weighted palette");
        }
        player.setItemInHand(InteractionHand.OFF_HAND, palette);
        PaintMaterials.setDistribution(brush, Distribution.RANDOM);
        var random = PaintMaterials.resolve(player, brush);
        int stone = 0;
        for (int x = -64; x < 64; x++) {
            for (int z = -64; z < 64; z++) {
                var cell = new BlockPos(x, 71, z);
                if (random.materialAt(cell, 68, 71).is(Items.STONE)) stone++;
            }
        }
        test.assertTrue(stone > 11_795 && stone < 12_780,
                "Weighted Random should choose stone roughly 75% of the 16,384 spatial samples, got " + stone);
        test.assertTrue(PaletteItem.getMode(palette) == PaletteItem.PaletteMode.VERTICAL_GRADIENT,
                "The brush distribution override must preserve the source palette mode");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void equalGradientWeightsSplitATallWall(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var brush = item("paintbrush");
        var palette = palette(test, new ItemStack(Items.STONE), new ItemStack(Items.SPRUCE_PLANKS));
        PaletteItem.setMode(palette, PaletteItem.PaletteMode.VERTICAL_GRADIENT);
        player.setItemInHand(InteractionHand.OFF_HAND, palette);
        var selection = PaintMaterials.resolve(player, brush);
        int[] even = {1, 2};
        int wandMiddleStone = 0;
        int[] brushStoneByRow = new int[31];
        for (int x = -32; x < 32; x++) {
            int wandStoneRows = 0;
            for (int y = 50; y <= 80; y++) {
                var pos = new BlockPos(x, y, 0);
                if (PaintMaterials.materialIndex(Distribution.VERTICAL_GRADIENT, even, pos, 50, 80) == 0) {
                    wandStoneRows++;
                    if (y == 65) wandMiddleStone++;
                    test.assertTrue(y <= 65, "The ordinary wand should keep stone across the lower half");
                } else {
                    test.assertTrue(y >= 65, "The ordinary wand should keep spruce across the upper half");
                }
                var brushMaterial = selection.materialAt(pos, 50, 80);
                test.assertTrue(brushMaterial.is(Items.STONE) || brushMaterial.is(Items.SPRUCE_PLANKS),
                        "A Paintbrush should use one of the two explicit gradient swatches on every cell");
                if (brushMaterial.is(Items.STONE)) brushStoneByRow[y - 50]++;
            }
            test.assertTrue(wandStoneRows == 15 || wandStoneRows == 16, "Equal weights should split the ordinary wand's 31 rows");
        }
        test.assertTrue(wandMiddleStone > 0 && wandMiddleStone < 64, "The ordinary wand should dither just the middle row");
        int mixedRows = 0;
        for (int stone : brushStoneByRow) if (stone > 0 && stone < 64) mixedRows++;
        int totalStone = Arrays.stream(brushStoneByRow).sum();
        test.assertTrue(mixedRows >= 3 && brushStoneByRow[10] > brushStoneByRow[20]
                        && brushStoneByRow[14] < 64 && brushStoneByRow[16] > 0
                        && totalStone > 800 && totalStone < 1184,
                "Equal weights should blend both ways across several Paintbrush rows while keeping the overall vertical order and balance");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void orderedGradientHasDominantRegionsAndAnInterlockingEdge(GameTestHelper test) {
        int[] weights = {1, 2};
        int[] stoneByRow = new int[31];
        int neighboringChanges = 0;
        int mixedPairCount = 0;
        for (int row = 0; row < stoneByRow.length; row++) {
            int changes = 0;
            boolean previousStone = false;
            for (int x = -32; x < 32; x++) {
                int tone = PaintMaterials.gradientIndex(weights, new BlockPos(x, 50 + row, -13), Direction.UP, 50, 80, false);
                test.assertTrue(tone == 0 || tone == 1, "Gradient selected a missing swatch");
                boolean stone = tone == 0;
                if (stone) stoneByRow[row]++;
                if (x > -32 && previousStone != stone) changes++;
                previousStone = stone;
            }
            if (stoneByRow[row] != 0 && stoneByRow[row] != 64) {
                neighboringChanges += changes;
                mixedPairCount += 63;
            }
        }
        test.assertTrue(stoneByRow[0] == 64 && stoneByRow[30] == 0
                        && stoneByRow[7] > 48 && stoneByRow[23] < 16,
                "Both ends should remain dominated by their ordered tone: " + Arrays.toString(stoneByRow));
        test.assertTrue(mixedPairCount >= 2 * 63 && neighboringChanges * 3 < mixedPairCount,
                "The transition must extend over multiple rows with most neighboring cells sharing a tone: "
                        + neighboringChanges + " changes among " + mixedPairCount + " adjacent cells");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void tonalOrderAndAccentAreExplicit(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var brush = item("paintbrush");
        var palette = item("palette");
        var grid = new SimpleContainer(54);
        grid.setItem(0, new ItemStack(Items.TUFF));
        grid.setItem(1, new ItemStack(Items.COBBLESTONE));
        grid.setItem(2, new ItemStack(Items.ANDESITE));
        grid.setItem(53, new ItemStack(Items.MOSSY_COBBLESTONE));
        PaletteItem.setInventory(palette, grid, test.getLevel());
        player.setItemInHand(InteractionHand.OFF_HAND, palette);
        var tones = TonalPalette.from(player, brush, Blocks.ANDESITE);
        var pos = BlockPos.ZERO;
        test.assertTrue(tones.sample(pos, PaintStyle.SHADOW, 1, 1).is(Items.TUFF), "Deepest shadow uses darkest tone");
        test.assertTrue(tones.sample(pos, PaintStyle.SHADOW, 0.5, 1).is(Items.COBBLESTONE), "Half shadow selects middle tone");
        test.assertTrue(tones.sample(pos, PaintStyle.RUNOFF, 1, 0).isEmpty(), "Zero strength preserves original");
        test.assertTrue(tones.accent().is(Items.MOSSY_COBBLESTONE), "The accent is outside the tonal range");
        grid.setItem(0, new ItemStack(Items.COBBLESTONE));
        grid.setItem(1, new ItemStack(Items.TUFF));
        PaletteItem.setInventory(palette, grid, test.getLevel());
        var edited = TonalPalette.from(player, brush, Blocks.ANDESITE);
        test.assertTrue(edited.sample(pos, PaintStyle.SHADOW, 1, 1).is(Items.COBBLESTONE), "Manual order controls server choice");
        int first = 0, second = 0;
        for (int x = 0; x < 128; x++) {
            var cell = pos.east(x);
            if (!edited.sample(cell, PaintStyle.SHADOW, 0.2, 1).isEmpty()) first++;
            if (!edited.sample(cell, PaintStyle.SHADOW, 0.4, 1).isEmpty()) second++;
        }
        test.assertTrue(first > 0 && second > first && second < 128, "Tonal transitions dither monotonically");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pigmentEditorSavesOrderedFacesWithoutOverwritingWeightedPalette(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.getAbilities().instabuild = false;
        var brush = item("paintbrush");
        player.setItemInHand(InteractionHand.MAIN_HAND, brush);
        var weighted = palette(test, new ItemStack(Items.BRICKS, 7), ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, weighted);
        var barrel = Blocks.BARREL.defaultBlockState().setValue(
                net.minecraft.world.level.block.BarrelBlock.FACING, Direction.NORTH);
        var generated = PigmentPalette.automatic(barrel, Direction.NORTH);
        var menu = new PaletteMenu(8, player.getInventory(), new PaletteMenuData(generated));
        player.containerMenu = menu;
        var editor = menu.pigments;
        var original = java.util.List.copyOf(editor.swatches());
        var seed = editor.source();
        int initial = editor.selected();
        test.assertTrue(menu.slots.isEmpty() && original.get(initial).equals(seed) && editor.alternatives().size() == 10,
                "Automatic palette must select the clicked barrel top and show ten alternatives");
        test.assertTrue(!PaintMaterials.savePigments(player, generated, editor)
                        && PaletteItem.getInventory(weighted, test.getLevel()).getItem(3).getCount() == 7,
                "Survival must keep the weighted palette when no blank palette is available");
        var blank = item("palette");
        blank.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Facade study"));
        var shulker = new ItemStack(Items.SHULKER_BOX);
        var contents = Compat.get_shulker_contents(shulker);
        contents.set(4, blank);
        Compat.set_shulker_contents(shulker, contents);
        player.getInventory().setItem(12, shulker);

        var addition = editor.alternatives().get(4);
        menu.clickMenuButton(player, PigmentPalette.CHOOSE + 4);
        menu.clickMenuButton(player, PigmentPalette.ADD);
        test.assertTrue(editor.swatches().get(initial + 1).equals(addition), "Add should insert the chosen face after the tone");
        var replacement = editor.alternatives().get(2);
        menu.clickMenuButton(player, PigmentPalette.CHOOSE + 2);
        menu.clickMenuButton(player, PigmentPalette.REPLACE);
        menu.clickMenuButton(player, PigmentPalette.LEFT);
        test.assertTrue(editor.swatches().get(initial).equals(replacement)
                        && editor.swatches().get(initial + 1).equals(seed), "Replace and move must preserve both face identities");

        test.assertTrue(PaintMaterials.savePigments(player, generated, editor), "Expected a personal copy in the blank slot");
        var saved = Compat.get_shulker_contents(shulker).get(4);
        var reopened = PigmentPalette.open(saved.copy());
        test.assertTrue(reopened.swatches().equals(editor.swatches()) && reopened.source().equals(seed)
                        && !seed.properties().isEmpty() && saved.getHoverName().getString().equals("Facade study")
                        && player.getOffhandItem() == weighted && PaletteItem.getInventory(weighted, test.getLevel()).getItem(3).getCount() == 7
                        && PaintMaterials.palette(player, brush, barrel) == weighted,
                "Saving should preserve the named nested copy and the explicitly held weighted palette");
        reopened.edit(PigmentPalette.SELECT + initial);
        reopened.edit(PigmentPalette.RIGHT);
        reopened.edit(PigmentPalette.REMOVE);
        test.assertTrue(reopened.swatches().equals(original), "Move and remove should restore the original slot order");
        reopened.edit(PigmentPalette.LEFT);
        reopened.edit(PigmentPalette.SORT);
        for (int i = 1; i < reopened.swatches().size(); i++) {
            test.assertTrue(reopened.swatches().get(i).l() >= reopened.swatches().get(i - 1).l(), "Sort must use face lightness");
        }
        reopened.edit(PigmentPalette.REMOVE);
        reopened.edit(PigmentPalette.RESET);
        test.assertTrue(reopened.swatches().equals(original) && PaintMaterials.savePigments(player, saved, reopened)
                        && PigmentPalette.tones(Compat.get_shulker_contents(shulker).get(4)).equals(original),
                "Reset must restore and persist the automatic suggestion to the same personal Palette");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void physicalPaletteSaveRetriesWithoutSpendingOrReplacingTheOriginal(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var automatic = item("palette");
        PaletteItem.setMode(automatic, PaletteItem.PaletteMode.VERTICAL_GRADIENT);

        var stock = new ItemStack(Items.BRICKS, 11);
        stock.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Facade reserve"));
        var inv = player.getInventory();
        for (int slot = 0; slot < 36; slot++) inv.setItem(slot, new ItemStack(Items.STICK, 64));
        inv.setItem(9, new ItemStack(Items.BRICKS, 3));
        player.setItemInHand(InteractionHand.MAIN_HAND, automatic);
        player.setItemInHand(InteractionHand.OFF_HAND, stock);
        var menu = sample(test, player, Blocks.BRICKS.defaultBlockState());
        var tones = menu.physical.swatches().stream().map(ItemStack::getItem).toList();
        menu.clickMenuButton(player, PhysicalPaletteEditor.PATTERN_RANDOM);
        test.assertTrue(PaletteItem.getMode(menu.physical.draft) == PaletteItem.PaletteMode.RANDOM,
                "Selecting Random should set that pattern on the draft");
        menu.clickMenuButton(player, PhysicalPaletteEditor.PATTERN_HORIZONTAL);
        menu.clickMenuButton(player, PhysicalPaletteEditor.ORDER_REVERSE);
        var before = Compat.ItemStack_save(automatic, test.getLevel());
        menu.clickMenuButton(player, PhysicalPaletteEditor.SAVE_NEW);
        test.assertTrue(player.containerMenu == menu && player.getMainHandItem() == automatic
                        && before.equals(Compat.ItemStack_save(automatic, test.getLevel()))
                        && menu.physical.swatches().stream().map(ItemStack::getItem).toList().equals(tones)
                        && inv.countItem(automatic.getItem()) == 1 && stock.getCount() == 11,
                "Saving to a full inventory must leave the held Palette, its draft, and the named material intact");
        inv.setItem(8, ItemStack.EMPTY);
        menu.clickMenuButton(player, PhysicalPaletteEditor.SAVE_NEW);
        var saved = inv.getItem(8);
        test.assertTrue(saved.getItem() instanceof PaletteItem && !PaletteItem.isAutomatic(saved)
                        && inv.countItem(automatic.getItem()) == 2 && PaletteItem.isAutomatic(automatic)
                        && before.equals(Compat.ItemStack_save(automatic, test.getLevel())),
                "After freeing one slot, exactly one separate Saved Palette should appear there");
        var grid = PaletteItem.getInventory(saved, test.getLevel());
        var persisted = new java.util.ArrayList<Item>();
        for (int i = 0; i < grid.getContainerSize(); i++) if (!grid.getItem(i).isEmpty()) persisted.add(grid.getItem(i).getItem());
        test.assertTrue(persisted.equals(tones) && PaletteItem.getMode(saved) == PaletteItem.PaletteMode.VERTICAL_GRADIENT
                        && PaletteItem.horizontal(saved) && PaletteItem.reversed(saved)
                        && player.getOffhandItem() == stock && stock.getCount() == 11 && inv.getItem(9).getCount() == 3
                        && stock.getHoverName().getString().equals("Facade reserve")
                        && test.getLevel().getBlockState(test.absolutePos(new BlockPos(1, 2, 1))).is(Blocks.BRICKS),
                "Save must preserve the entire visible Gradient and keep the sampled block and stock in place");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void horizontalPatternConvertsLegacyBandsOnlyWhenSaved(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var held = item("palette");
        var grid = new SimpleContainer(54);
        grid.setItem(1, new ItemStack(Items.CALCITE));
        grid.setItem(20, new ItemStack(Items.STONE));
        grid.setItem(47, new ItemStack(Items.DEEPSLATE, 3));
        grid.setItem(51, new ItemStack(Items.TUFF, 2));
        PaletteItem.setInventory(held, grid, test.getLevel());
        PaletteItem.setMode(held, PaletteItem.PaletteMode.GRADIENT);
        PaletteItem.setGradientHeight(held, 17);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        var original = Compat.ItemStack_save(held, test.getLevel());
        PaletteItem.openPaletteMenu(player);
        var menu = (PaletteMenu) player.containerMenu;
        var legacyOrder = java.util.List.of(Items.CALCITE, Items.STONE, Items.DEEPSLATE, Items.TUFF);
        test.assertTrue(PaletteItem.getMode(menu.physical.draft) == PaletteItem.PaletteMode.GRADIENT
                        && PaletteItem.getGradientHeight(menu.physical.draft) == 17
                        && menu.physical.swatches().stream().map(ItemStack::getItem).toList().equals(legacyOrder),
                "Opening the legacy Palette should preserve its seventeen-block height and original band order");
        menu.clickMenuButton(player, PhysicalPaletteEditor.PATTERN_HORIZONTAL);
        var bottomToTop = java.util.List.of(Items.DEEPSLATE, Items.TUFF, Items.STONE, Items.CALCITE);
        test.assertTrue(PaletteItem.getMode(menu.physical.draft) == PaletteItem.PaletteMode.VERTICAL_GRADIENT
                        && PaletteItem.horizontal(menu.physical.draft)
                        && menu.physical.swatches().stream().map(ItemStack::getItem).toList().equals(bottomToTop)
                        && original.equals(Compat.ItemStack_save(held, test.getLevel())),
                "Choosing Horizontal gradient should convert the draft bottom-to-top and leave the held item intact");
        menu.clickMenuButton(player, PhysicalPaletteEditor.SAVE);
        PaletteItem.openPaletteMenu(player);
        var saved = ((PaletteMenu) player.containerMenu).physical;
        test.assertTrue(PaletteItem.getMode(held) == PaletteItem.PaletteMode.VERTICAL_GRADIENT && PaletteItem.horizontal(held)
                        && saved.swatches().stream().map(ItemStack::getItem).toList().equals(bottomToTop)
                        && saved.swatches().stream().map(ItemStack::getCount).toList().equals(java.util.List.of(3, 2, 1, 1)),
                "Reopening the saved horizontal Palette should retain the converted order and original swatch weights");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void physicalPaletteSamplesOnlyObtainableStockAndRemembersItsFilter(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var held = item("palette");
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        var source = Blocks.BRICKS.defaultBlockState();
        var menu = sample(test, player, source);
        test.assertTrue(menu.physical.swatches().isEmpty(), "An empty Survival inventory must produce an empty stocked ramp");
        player.closeContainer();
        var shulker = new ItemStack(Items.SHULKER_BOX);
        var contents = Compat.get_shulker_contents(shulker);
        contents.set(6, new ItemStack(Items.BRICKS, 13));
        Compat.set_shulker_contents(shulker, contents);
        player.getInventory().setItem(12, shulker);
        menu = sample(test, player, source);
        var stock = menu.physical.swatches();
        test.assertTrue(stock.size() == 1 && stock.getFirst().is(Items.BRICKS) && menu.physical.catalogCount(Items.BRICKS) == 13,
                "The default filter should find the thirteen nested bricks and exclude unowned materials");
        menu.clickMenuButton(player, PhysicalPaletteEditor.INVENTORY_ONLY);
        var fullRamp = menu.physical.swatches().stream().map(ItemStack::getItem).toList();
        test.assertTrue(fullRamp.stream().anyMatch(i -> i != Items.BRICKS),
                "Disabling Inventory only should regenerate the current sample from the atlas");
        player.closeContainer();
        var restored = Compat.ItemStack_read(Compat.ItemStack_save(held, test.getLevel()), test.getLevel()).orElseThrow();
        player.setItemInHand(InteractionHand.MAIN_HAND, restored);
        menu = sample(test, player, source);
        test.assertTrue(menu.physical.swatches().stream().map(ItemStack::getItem).toList().equals(fullRamp),
                "The full-atlas preference should survive serializing and resampling the same Palette");
        menu.clickMenuButton(player, PhysicalPaletteEditor.INVENTORY_ONLY);
        test.assertTrue(menu.physical.swatches().size() == 1 && menu.physical.swatches().getFirst().is(Items.BRICKS)
                        && Compat.get_shulker_contents(player.getInventory().getItem(12)).get(6).getCount() == 13,
                "Restoring Inventory only should refit the swatches while all thirteen bricks stay in their shulker");
        test.succeed();
    }

    private static PaletteMenu sample(GameTestHelper test, net.minecraft.server.level.ServerPlayer player,
                                      net.minecraft.world.level.block.state.BlockState state) {
        var pos = test.absolutePos(new BlockPos(1, 2, 1));
        test.getLevel().setBlockAndUpdate(pos, state);
        var face = Direction.NORTH;
        var hit = new net.minecraft.world.phys.BlockHitResult(
                net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0, 0, -.5), face, pos, false);
        var context = new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        player.getMainHandItem().getItem().useOn(context);
        test.assertTrue(player.containerMenu instanceof PaletteMenu, "Using the mainhand Palette should open its editor");
        var menu = (PaletteMenu) player.containerMenu;
        test.assertTrue(menu.physical != null && Pigments.appearance(state, face).equals(menu.physical.source),
                "The physical editor should immediately show the sampled face");
        return menu;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void physicalPaletteRemembersOnlyItsRecentFacesAfterSerialization(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var automatic = item("palette");
        player.setItemInHand(InteractionHand.MAIN_HAND, automatic);
        var materials = java.util.List.of(Blocks.STONE, Blocks.BRICKS, Blocks.DIRT, Blocks.CLAY, Blocks.CALCITE,
                Blocks.TUFF, Blocks.OAK_LOG, Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.GRANITE,
                Blocks.DIORITE, Blocks.ANDESITE, Blocks.DEEPSLATE, Blocks.MOSS_BLOCK);
        var newestFirst = new java.util.ArrayList<Pigments.Face>();
        for (var block : materials) {
            var menu = sample(test, player, block.defaultBlockState());
            newestFirst.add(0, Pigments.appearance(block.defaultBlockState(), Direction.NORTH));
            if (newestFirst.size() > 12) newestFirst.remove(12);
            test.assertTrue(menu.physical.history().equals(newestFirst), "Wrong recent faces after sampling " + block);
            player.closeContainer();
        }
        var restored = Compat.ItemStack_read(Compat.ItemStack_save(automatic, test.getLevel()), test.getLevel()).orElseThrow();
        player.setItemInHand(InteractionHand.MAIN_HAND, restored);
        PaletteItem.openPaletteMenu(player);
        var menu = (PaletteMenu) player.containerMenu;
        menu.clickMenuButton(player, PhysicalPaletteEditor.HISTORY);
        test.assertTrue(menu.physical.choices().equals(newestFirst), "History should survive a serialized item round trip");
        var oldest = newestFirst.get(11);
        menu.clickMenuButton(player, 11);
        var recalled = (PaletteMenu) player.containerMenu;
        test.assertTrue(oldest.equals(recalled.physical.source) && recalled.physical.history().size() == 12
                        && recalled.physical.history().get(0).equals(oldest)
                        && recalled.physical.history().stream().distinct().count() == 12,
                "Recalling the oldest visible sample should restore that face and promote it without duplication");
        player.closeContainer();
        player.setItemInHand(InteractionHand.MAIN_HAND, item("palette"));
        PaletteItem.openPaletteMenu(player);
        test.assertTrue(((PaletteMenu) player.containerMenu).physical.history().isEmpty(),
                "Sampling on one Palette must not populate a separate item");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void manualPaletteCopiesNamedSwatchesAndPreservesTheirMaterial(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var held = item("palette");
        var reserve = new ItemStack(Items.BRICKS, 19);
        reserve.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Batch 17"));
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.getInventory().setItem(5, reserve.copy());
        player.getInventory().setItem(6, new ItemStack(Items.CALCITE, 4));
        PaletteItem.openPaletteMenu(player);
        var menu = (PaletteMenu) player.containerMenu;
        test.assertTrue(menu.physical.swatches().isEmpty(), "Fresh Palette should open an empty manual draft");
        menu.clicked(27 + 5, 0, ClickType.PICKUP, player);
        menu.clickMenuButton(player, PhysicalPaletteEditor.CARRIED_ADD);
        test.assertTrue(menu.physical.swatches().size() == 1 && menu.physical.swatches().getFirst().getCount() == 1
                        && ItemStack.isSameItemSameComponents(menu.physical.swatches().getFirst(), reserve)
                        && menu.getCarried().getCount() == 19 && player.getInventory().getItem(5).isEmpty(),
                "Adding a sample should copy a single named reference while all nineteen bricks stay on the cursor");
        menu.clicked(27 + 5, 0, ClickType.PICKUP, player);
        menu.clickMenuButton(player, PhysicalPaletteEditor.MORE);
        menu.clicked(27 + 6, 0, ClickType.PICKUP, player);
        menu.clickMenuButton(player, PhysicalPaletteEditor.CARRIED_ADD);
        menu.clicked(27 + 6, 0, ClickType.PICKUP, player);
        menu.clickMenuButton(player, PhysicalPaletteEditor.LEFT);
        menu.clickMenuButton(player, PhysicalPaletteEditor.SAVE);
        var slots = PaletteItem.getInventory(held, test.getLevel());
        test.assertTrue(!PaletteItem.isAutomatic(held) && slots.getItem(0).is(Items.CALCITE)
                        && slots.getItem(1).is(Items.BRICKS) && slots.getItem(1).getCount() == 2
                        && slots.getItem(1).getHoverName().getString().equals("Batch 17"),
                "The manual Saved Palette should keep its edited order, weight, and sample components");
        test.assertTrue(player.getInventory().countItem(held.getItem()) == 1
                        && player.getInventory().getItem(5).is(Items.BRICKS) && player.getInventory().getItem(5).getCount() == 19
                        && player.getInventory().getItem(5).getHoverName().getString().equals("Batch 17")
                        && menu.getCarried().isEmpty()
                        && player.getInventory().getItem(6).getCount() == 4,
                "Saving the manual draft must preserve the named physical material and keep a single Palette");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void physicalPaletteTransfersRealStacksAndReturnsTheCursorOnClose(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var inventory = player.getInventory();
        var held = item("palette");
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        var stock = new ItemStack(Items.BRICKS, 19);
        stock.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Masonry batch"));
        inventory.setItem(9, stock.copy());
        inventory.setItem(4, new ItemStack(Items.CALCITE, 4));
        PaletteItem.openPaletteMenu(player);
        var menu = (PaletteMenu) player.containerMenu;
        menu.clicked(0, 1, ClickType.PICKUP, player);
        test.assertTrue(menu.getCarried().getCount() == 10 && inventory.getItem(9).getCount() == 9,
                "Right-click should split the nineteen real bricks into ten carried and nine in the backpack");
        menu.clicked(27 + 4, 0, ClickType.PICKUP, player);
        test.assertTrue(menu.getCarried().is(Items.CALCITE) && menu.getCarried().getCount() == 4
                        && inventory.getItem(4).getCount() == 10 && ItemStack.isSameItemSameComponents(stock, inventory.getItem(4)),
                "A left click on the occupied hotbar slot should exchange its calcite for the named bricks");
        menu.clickMenuButton(player, PhysicalPaletteEditor.CARRIED_ADD);
        menu.clicked(1, 0, ClickType.PICKUP, player);
        menu.clicked(27 + 4, 0, ClickType.QUICK_MOVE, player);
        test.assertTrue(inventory.getItem(4).isEmpty() && inventory.getItem(9).getCount() == 19
                        && ItemStack.isSameItemSameComponents(stock, inventory.getItem(9)),
                "Shift-click should merge the hotbar bricks back into the named backpack stack");
        menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
        int hotbar = -1;
        for (int i = 0; i < 9; i++) if (inventory.getItem(i).is(Items.BRICKS)) hotbar = i;
        test.assertTrue(inventory.getItem(9).isEmpty() && hotbar >= 0 && inventory.getItem(hotbar).getCount() == 19,
                "Shift-click from the backpack must move all bricks into the hotbar");
        menu.clicked(27 + hotbar, 0, ClickType.PICKUP, player);
        menu.clickMenuButton(player, PhysicalPaletteEditor.CARRIED_REPLACE);
        test.assertTrue(menu.physical.swatches().size() == 1 && menu.physical.swatches().getFirst().getCount() == 1
                        && ItemStack.isSameItemSameComponents(stock, menu.physical.swatches().getFirst())
                        && menu.getCarried().getCount() == 19 && ItemStack.isSameItemSameComponents(stock, menu.getCarried()),
                "Replacing the calcite swatch must copy one named brick while the cursor keeps all nineteen");
        player.closeContainer();
        int namedBricks = 0;
        for (int i = 0; i < 36; i++) {
            if (ItemStack.isSameItemSameComponents(stock, inventory.getItem(i))) namedBricks += inventory.getItem(i).getCount();
        }
        test.assertTrue(menu.getCarried().isEmpty() && inventory.countItem(Items.BRICKS) == 19
                        && namedBricks == 19 && inventory.getItem(10).getCount() == 4
                        && inventory.getItem(10).is(Items.CALCITE) && player.getMainHandItem() == held,
                "Closing must return all named bricks, keep all four calcite and leave the Palette in hand");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void physicalPaletteProtectsOnlyTheHandBeingEdited(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var inventory = player.getInventory();
        inventory.selected = 3;
        var held = item("palette");
        inventory.setItem(9, new ItemStack(Items.BRICKS, 7));
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        PaletteItem.openPaletteMenu(player);
        var menu = (PaletteMenu) player.containerMenu;
        menu.clicked(27 + 3, 0, ClickType.PICKUP, player);
        menu.clicked(27 + 3, 0, ClickType.QUICK_MOVE, player);
        menu.clicked(27 + 3, 40, ClickType.SWAP, player);
        menu.clicked(0, 3, ClickType.SWAP, player);
        test.assertTrue(menu.getCarried().isEmpty() && player.getMainHandItem() == held && player.getOffhandItem().isEmpty()
                        && inventory.getItem(9).is(Items.BRICKS) && inventory.getItem(9).getCount() == 7,
                "Pickup, shift-click, F and a number-key swap must leave the open mainhand Palette in slot four");
        menu.clicked(0, 2, ClickType.SWAP, player);
        test.assertTrue(inventory.getItem(9).isEmpty() && inventory.getItem(2).is(Items.BRICKS)
                        && inventory.getItem(2).getCount() == 7, "Other number keys should still swap normally");
        player.closeContainer();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, held);
        PaletteItem.openPaletteMenu(player);
        menu = (PaletteMenu) player.containerMenu;
        menu.clicked(27 + 2, 40, ClickType.SWAP, player);
        test.assertTrue(player.getOffhandItem() == held && inventory.getItem(2).is(Items.BRICKS)
                        && inventory.getItem(2).getCount() == 7, "F must preserve an open offhand Palette and the hovered stack");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void creativePigmentCopyWorksWithoutBlankPalette(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.getAbilities().instabuild = true;
        var brush = item("paintbrush");
        player.setItemInHand(InteractionHand.MAIN_HAND, brush);
        var generated = PigmentPalette.automatic(Blocks.CLAY.defaultBlockState(), Direction.UP);
        var draft = PigmentPalette.open(generated);
        test.assertTrue(PaintMaterials.savePigments(player, generated, draft), "Creative must be able to save a first palette");
        var saved = PaintMaterials.palette(player, brush, Blocks.CLAY.defaultBlockState());
        test.assertTrue(!PaletteItem.getId(saved).isEmpty() && PigmentPalette.tones(saved).equals(draft.swatches()),
                "The physical Creative palette must retain its ID and all selected faces");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void savingIntoHeldBlankPaletteOnlySelectsItsSourceMaterial(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var brush = item("paintbrush");
        player.setItemInHand(InteractionHand.MAIN_HAND, brush);
        player.setItemInHand(InteractionHand.OFF_HAND, item("palette"));
        var stone = Blocks.STONE.defaultBlockState();
        var oak = Blocks.OAK_PLANKS.defaultBlockState();
        var generated = PigmentPalette.automatic(stone, Direction.NORTH);
        test.assertTrue(PaintMaterials.savePigments(player, generated, PigmentPalette.open(generated)),
                "The blank already held should accept the personal stone palette");
        PaintMaterials.rememberOffhand(player, brush);
        test.assertTrue(PaintMaterials.palette(player, brush, stone) == player.getOffhandItem()
                        && PaintMaterials.palette(player, brush, oak).isEmpty(),
                "Saving into an offhand blank must not force the stone palette onto oak");
        test.assertTrue(PaintMaterials.cyclePalette(player, brush)
                        && PaintMaterials.palette(player, brush, oak) == player.getOffhandItem(),
                "An explicit palette selection should still override the target material");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void brushRemembersArchitecturalSettingsPerStyle(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var brush = item("paintbrush");
        for (int i = 0; i < 3; i++) PaintStyle.cycle(player, brush, 1, true);
        test.assertTrue(PaintStyle.current(player, brush) == PaintStyle.SHADOW, "Shadow follows Gradient");
        PaintStyle.SHADOW.adjust(brush, 1, false);
        PaintStyle.SHADOW.adjust(brush, -1, true);
        PaintStyle.cycle(player, brush, 1, true);
        test.assertTrue(PaintStyle.current(player, brush) == PaintStyle.RUNOFF && PaintStyle.RUNOFF.reach(brush) == 5,
                "Runoff has its own default reach");
        PaintStyle.cycle(player, brush, -1, true);
        test.assertTrue(PaintStyle.SHADOW.reach(brush.copy()) == 4 && PaintStyle.SHADOW.strength(brush.copy()) == 70,
                "Reach and strength survive tool copies and style changes");
        test.succeed();
    }

    private static ItemStack chosen(net.minecraft.world.entity.player.Player player, ItemStack brush) {
        return PaintMaterials.resolve(player, brush).materialAt(new BlockPos(0, 2, 0), 1, 4);
    }

    private static ItemStack item(String name) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("wands", name));
        return new ItemStack(item);
    }

    private static ItemStack palette(GameTestHelper test, ItemStack first, ItemStack second) {
        var palette = item("palette");
        var grid = new SimpleContainer(54);
        grid.setItem(3, first);
        grid.setItem(18, second);
        PaletteItem.setInventory(palette, grid, test.getLevel());
        return palette;
    }
}
