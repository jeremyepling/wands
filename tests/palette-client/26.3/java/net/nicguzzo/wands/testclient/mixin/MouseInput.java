package net.nicguzzo.wands.testclient.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MouseHandler.class)
public interface MouseInput {
    @Invoker("onScroll")
    void paletteTest$scroll(long handle, double horizontal, double vertical);
}
