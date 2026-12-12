package net.nicguzzo.wands.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
//?if <1.21.11 {
/*import net.minecraft.client.gui.Font;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.PaletteItem;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
*///?}

/** Older item model formats cannot read custom component colors. */
@Mixin(GuiGraphicsExtractor.class)
abstract class PaletteIconMixin {
    //?if <1.21.11 {
    /*@Inject(method = "renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V", at = @At("TAIL"))
    private void wands$swatches(Font font, ItemStack stack, int x, int y, String count, CallbackInfo ci) {
        if (!(stack.getItem() instanceof PaletteItem) || PaletteItem.isAutomatic(stack)) return;
        int[] colors = Compat.getIntArray(Compat.getTags(stack), "PaletteColors").orElse(null);
        if (colors == null) return;
        var gui = (net.minecraft.client.gui.GuiGraphics)(Object)this;
        gui.pose().pushPose();
        gui.pose().translate(0, 0, 200);
        for (int i = 0; i < Math.min(3, colors.length); i++)
            gui.fill(x + 2 + 4*i, y + 12, x + 6 + 4*i, y + 15, colors[i]);
        gui.pose().popPose();
    }
    *///?}
}
