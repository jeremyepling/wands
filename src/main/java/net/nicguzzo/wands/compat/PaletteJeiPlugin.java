package net.nicguzzo.wands.compat;

import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.client.screens.PaletteScreen;

@JeiPlugin
public class PaletteJeiPlugin implements IModPlugin {
    @Override
    //? if >= 1.21.11 {
    public net.minecraft.resources.Identifier getPluginUid() {
    //?} else {
    /*public net.minecraft.resources.ResourceLocation getPluginUid() {
    *///?}
        return RcId.fromNamespaceAndPath(WandsMod.MOD_ID, "palette").id();
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registry) {
        registry.addGhostIngredientHandler(PaletteScreen.class, new IGhostIngredientHandler<>() {
            @Override
            public <I> List<Target<I>> getTargetsTyped(PaletteScreen screen, ITypedIngredient<I> ingredient, boolean doStart) {
                ItemStack stack = ingredient.getItemStack().orElse(ItemStack.EMPTY);
                Rect2i area = screen.physicalSwatchDropArea(stack);
                if (area == null) return List.of();
                return List.of(new Target<>() {
                    @Override
                    public Rect2i getArea() {
                        return area;
                    }

                    @Override
                    public void accept(I value) {
                        if (value instanceof ItemStack dropped) screen.appendPhysicalSwatch(dropped);
                    }
                });
            }

            @Override
            public void onComplete() {}
        });
    }
}
