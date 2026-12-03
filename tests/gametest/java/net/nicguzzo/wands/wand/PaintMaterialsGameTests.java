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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PigmentPalette;
import net.nicguzzo.wands.menues.PaletteMenu;
import net.nicguzzo.wands.menues.PaletteMenuData;
import net.nicguzzo.wands.paint.PaintStyle;
import net.nicguzzo.wands.paint.TonalPalette;
import net.minecraft.world.level.block.Blocks;
import net.nicguzzo.wands.paint.PaintMaterials.Distribution;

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
        for (int y = 68; y <= 71; y++) {
            test.assertTrue(selection.materialAt(new BlockPos(-81, y, 327), 68, 71).is(y < 71 ? Items.STONE : Items.SPRUCE_PLANKS),
                    "The 3:1 weights should select three stone layers and one upper spruce layer");
        }
        test.assertTrue(selection.materialAt(new BlockPos(10, 71, 7), 71, 71).isEmpty(),
                "Vertical Gradient must not supply a horizontal distribution");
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
        int middleStone = 0;
        for (int x = -32; x < 32; x++) {
            int stoneRows = 0;
            for (int y = 50; y <= 80; y++) {
                var material = selection.materialAt(new BlockPos(x, y, 0), 50, 80);
                if (material.is(Items.STONE)) {
                    stoneRows++;
                    if (y == 65) middleStone++;
                    test.assertTrue(y <= 65, "The upper half should use spruce");
                } else {
                    test.assertTrue(material.is(Items.SPRUCE_PLANKS) && y >= 65, "The lower half should use stone");
                }
            }
            test.assertTrue(stoneRows == 15 || stoneRows == 16, "Equal weights should split the 31 rows");
        }
        test.assertTrue(middleStone > 0 && middleStone < 64, "Dither should vary only the transition row");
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
        var furnace = Blocks.FURNACE.defaultBlockState().setValue(
                net.minecraft.world.level.block.FurnaceBlock.FACING, Direction.EAST);
        var generated = PigmentPalette.automatic(furnace, Direction.NORTH);
        var menu = new PaletteMenu(8, player.getInventory(), new PaletteMenuData(generated));
        var editor = menu.pigments;
        var original = java.util.List.copyOf(editor.swatches());
        var seed = editor.source();
        int initial = editor.selected();
        test.assertTrue(menu.slots.isEmpty() && original.get(initial).equals(seed) && editor.alternatives().size() == 10,
                "Automatic palette must select the clicked furnace side and show ten alternatives");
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
                        && PaletteItem.getId(PaintMaterials.palette(player, brush)).equals(PaletteItem.getId(saved)),
                "Saving should select the named nested copy and preserve each directed face, slot and original weight");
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
    public void creativePigmentCopyWorksWithoutBlankPalette(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.getAbilities().instabuild = true;
        var brush = item("paintbrush");
        player.setItemInHand(InteractionHand.MAIN_HAND, brush);
        var generated = PigmentPalette.automatic(Blocks.CLAY.defaultBlockState(), Direction.UP);
        var draft = PigmentPalette.open(generated);
        test.assertTrue(PaintMaterials.savePigments(player, generated, draft), "Creative must be able to save a first palette");
        var saved = PaintMaterials.palette(player, brush);
        test.assertTrue(!PaletteItem.getId(saved).isEmpty() && PigmentPalette.tones(saved).equals(draft.swatches()),
                "The physical Creative palette must retain its ID and all selected faces");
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
