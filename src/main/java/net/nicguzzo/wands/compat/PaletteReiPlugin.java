package net.nicguzzo.wands.compat;

import java.util.stream.Stream;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.drag.DraggableStack;
import me.shedaniel.rei.api.client.gui.drag.DraggableStackVisitor;
import me.shedaniel.rei.api.client.gui.drag.DraggedAcceptorResult;
import me.shedaniel.rei.api.client.gui.drag.DraggingContext;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.screen.ScreenRegistry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.client.screens.PaletteScreen;

//? if !fabric {
/*@me.shedaniel.rei.forge.REIPluginClient
*///?}
public class PaletteReiPlugin implements REIClientPlugin {
    @Override
    public void registerScreens(ScreenRegistry registry) {
        registry.registerDraggableStackVisitor(new DraggableStackVisitor<PaletteScreen>() {
            @Override
            public <R extends Screen> boolean isHandingScreen(R screen) {
                return screen instanceof PaletteScreen;
            }

            @Override
            public Stream<BoundsProvider> getDraggableAcceptingBounds(DraggingContext<PaletteScreen> context, DraggableStack dragged) {
                if (!(dragged.getStack().getValue() instanceof ItemStack stack)) return Stream.empty();
                Rectangle area = dropArea(context.getScreen(), stack);
                if (area == null) return Stream.empty();
                return Stream.of(BoundsProvider.ofRectangle(area));
            }

            @Override
            public DraggedAcceptorResult acceptDraggedStack(DraggingContext<PaletteScreen> context, DraggableStack dragged) {
                if (!(dragged.getStack().getValue() instanceof ItemStack stack)) return DraggedAcceptorResult.PASS;
                PaletteScreen screen = context.getScreen();
                Rectangle area = dropArea(screen, stack);
                if (area == null || !area.contains(context.getCurrentPosition())) return DraggedAcceptorResult.PASS;
                screen.appendPhysicalSwatch(stack);
                return DraggedAcceptorResult.ACCEPTED;
            }
        });
    }

    private static Rectangle dropArea(PaletteScreen screen, ItemStack stack) {
        Rect2i area = screen.physicalSwatchDropArea(stack);
        return area == null ? null : new Rectangle(area.getX(), area.getY(), area.getWidth(), area.getHeight());
    }
}
