package net.nicguzzo.wands.paint;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.compat.Compat;

public class OrganicBlendGameTests implements FabricGameTest {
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
}
