package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Artist-ordered swatches. Ordinary palette weights are independent of tonal order. */
public record TonalPalette(List<ItemStack> tones, int base, ItemStack accent) {
    public ItemStack sample(BlockPos pos, PaintStyle style, double influence, double strength) {
        double amount = Math.min(1, Math.max(0, influence * strength));
        if (amount <= 0) return ItemStack.EMPTY;
        if (style != PaintStyle.SHADOW && !accent.isEmpty()
                && PaintMaterials.affects(pos.offset(173, 37, -91), (int)(amount * 55))) return accent;
        double steps = base * amount;
        int darker = (int) steps;
        if (PaintMaterials.affects(pos, (int)Math.round((steps - darker) * 100))) darker++;
        return darker <= 0 ? ItemStack.EMPTY : tones.get(base - darker);
    }
}
