package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.nicguzzo.wands.items.PaletteItem;

import java.util.ArrayList;
import java.util.List;

/** Artist-ordered swatches. Ordinary palette weights are independent of tonal order. */
public record TonalPalette(List<ItemStack> tones, int base, ItemStack accent) {
    public static TonalPalette from(Player player, ItemStack brush, Block source) {
        ItemStack palette = PaintMaterials.palette(player, brush);
        List<ItemStack> tones = new ArrayList<>();
        ItemStack accent = ItemStack.EMPTY;
        if (palette.isEmpty()) tones.addAll(PaintMaterials.resolve(player, brush).entries());
        else {
            var inventory = PaletteItem.getInventory(palette, player.level());
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack stack = inventory.getItem(i);
                if (!(stack.getItem() instanceof net.minecraft.world.item.BlockItem item)
                        || !Pigments.paintable(item.getBlock())) continue;
                if (i == inventory.getContainerSize() - 1) accent = stack.copyWithCount(1);
                else if (tones.stream().noneMatch(t -> t.getItem() == stack.getItem())) tones.add(stack.copyWithCount(1));
            }
        }
        int base = 0;
        while (base < tones.size() && Block.byItem(tones.get(base).getItem()) != source) base++;
        return new TonalPalette(List.copyOf(tones), base, accent);
    }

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
