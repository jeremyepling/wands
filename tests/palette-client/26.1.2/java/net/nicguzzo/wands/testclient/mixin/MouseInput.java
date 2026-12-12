package net.nicguzzo.wands.testclient.mixin;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MouseHandler.class)
public interface MouseInput {
    @Invoker("onMove")
    void paletteTest$move(long handle, double x, double y);

    @Invoker("onButton")
    void paletteTest$button(long handle, MouseButtonInfo button, int action);

    @Invoker("onScroll")
    void paletteTest$scroll(long handle, double horizontal, double vertical);
}
