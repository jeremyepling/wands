package net.nicguzzo.wands.paint;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.WandsMod.WandKeys;

public class OrganicBlendGameTests implements FabricGameTest {
    public static boolean hasMixedTextureCoverage(BlockPos first, int width, int height, int amount) {
        int covered = 0;
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                if (OrganicBlend.covers(first.east(x).above(y), amount)) covered++;
            }
        }
        return covered > 0 && covered < width * height;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void patchSizeAndStrengthChangeDifferentPartsOfTheField(GameTestHelper test) {
        int fineEdges = 0, coarseEdges = 0, dithered = 0, isolated = 0;
        int visitedTones = 0;
        for (int x = -64; x < 64; x++) {
            for (int y = -32; y < 32; y++) {
                BlockPos pos = new BlockPos(x, y, -35);
                int tone = OrganicBlend.tone(pos, 7, 9, 35);
                visitedTones |= 1 << tone;
                if (tone != OrganicBlend.tone(pos.east(), 7, 9, 35)
                        && tone != OrganicBlend.tone(pos.west(), 7, 9, 35)
                        && tone != OrganicBlend.tone(pos.above(), 7, 9, 35)
                        && tone != OrganicBlend.tone(pos.below(), 7, 9, 35)) isolated++;
                if (OrganicBlend.tone(pos, 7, 6, 0) != OrganicBlend.tone(pos.east(), 7, 6, 0)) fineEdges++;
                if (OrganicBlend.tone(pos, 7, 18, 0) != OrganicBlend.tone(pos.east(), 7, 18, 0)) coarseEdges++;
                int difference = Math.abs(OrganicBlend.tone(pos, 7, 9, 0) - OrganicBlend.tone(pos, 7, 9, 100));
                test.assertTrue(difference <= 1, "Blending must only mix adjacent palette tones");
                if (difference > 0) dithered++;
            }
        }
        test.assertTrue(visitedTones == 127 && fineEdges > 2 * coarseEdges, "Patch size should change the scale across all seven tones");
        test.assertTrue(isolated < 410 && dithered > 0 && dithered < 2048,
                "Dithering should soften boundaries and leave most cells untouched");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void blendWorksOnFloorsAndRemembersIndependentBrushSettings(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        ItemStack brush = new ItemStack(Compat.getItemById("wands:paintbrush"));
        PaintStyle.cycle(player, brush, -1, false);
        var style = PaintStyle.current(player, brush);
        test.assertTrue(style == PaintStyle.ORGANIC_BLEND, "Blend should be selectable on horizontal surfaces");
        int size = style.patchSize(brush), strength = style.blendStrength(brush);
        style.adjust(brush, 1, false);
        style.adjust(brush, -1, true);
        PaintStyle.cycle(player, brush, 1, false);
        PaintStyle.cycle(player, brush, -1, false);
        test.assertTrue(style.patchSize(brush.copy()) == size + 1 && style.blendStrength(brush.copy()) == strength - 5,
                "Brush should retain both blend controls after switching styles");
        test.assertTrue(PaintService.intensity(brush) == 30, "Blend should preserve ordinary painting intensity");
        test.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void simpleTextureKeepsMostOfTheBaseAndAddsPatchesAsAmountIncreases(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        ItemStack brush = new ItemStack(Compat.getItemById("wands:paintbrush"));
        var style = PaintStyle.current(player, brush);
        test.assertTrue(style == PaintStyle.TEXTURE && style.simple(brush) && style.amount(brush) == 20,
                "Fresh brushes should offer automatic Texture at low Amount");
        PaintService.adjust(player, brush, WandKeys.PAINT_INTENSITY_UP);
        test.assertTrue(style.amount(brush.copy()) == 25, "Ordinary scroll should remember Amount on the brush");

        int affected = 0, expanded = 0;
        for (int x = -64; x < 64; x++) {
            for (int y = -32; y < 32; y++) {
                var pos = new BlockPos(x, y, -35);
                if (OrganicBlend.covers(pos, 20)) {
                    affected++;
                    test.assertTrue(OrganicBlend.covers(pos, 25), "More Amount must keep previously painted cells");
                }
                if (OrganicBlend.covers(pos, 25)) expanded++;
            }
        }
        test.assertTrue(affected > 819 && affected < 2458 && expanded > affected,
                "Default Texture should leave a broad majority of blocks alone; affected " + affected);

        PaintStyle.cycleSimple(player, brush, 1, true);
        test.assertTrue(PaintStyle.current(player, brush) == PaintStyle.SHADOW && PaintStyle.SHADOW.simple(brush),
                "The original Texture should be followed by Shadow in the simple cycle");
        PaintService.adjust(player, brush, WandKeys.PAINT_INTENSITY_UP);
        test.assertTrue(PaintStyle.SHADOW.amount(brush) == 40 && PaintStyle.SHADOW.reach(brush) == 3,
                "Simple Shadow uses the same Amount control and keeps its automatic reach");
        PaintStyle.cycleSimple(player, brush, -1, true);
        test.assertTrue(PaintStyle.current(player, brush) == style && style.amount(brush) == 25,
                "Texture should keep its independent Amount after cycling through the other simple effects");
        PaintStyle.cycleSimple(player, brush, 1, false);
        test.assertTrue(PaintStyle.current(player, brush) == style && style.amount(brush) == 25,
                "Simple horizontal scroll should leave Texture active");

        PaintStyle.cycle(player, brush, -1, true);
        test.assertTrue(PaintStyle.current(player, brush) == PaintStyle.ORGANIC_BLEND,
                "Advanced reverse scroll should wrap to Organic Blend");
        for (String modeTag : new String[]{"PaintSimpleStyle", "PaintEffect"}) {
            var legacy = new ItemStack(Compat.getItemById("wands:paintbrush"));
            var oldData = new CompoundTag();
            oldData.putInt(modeTag, 8);
            oldData.putInt("PaintDistribution", 2);
            oldData.putInt("PaintAmountTEXTURE_2", 45);
            oldData.putInt("PaintAmountTEXTURE", 30);
            Compat.saveCustomData(legacy, oldData);
            test.assertTrue(PaintStyle.current(player, legacy) == style && style.amount(legacy) == 30,
                    "An older prototype brush must fall back to its original Texture and Amount from " + modeTag);
        }
        test.succeed();
    }
}
