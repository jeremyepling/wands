package net.nicguzzo.wands.testclient.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(KeyboardHandler.class)
public interface KeyboardInput {
    @Invoker("keyPress")
    void paletteTest$keyPress(long handle, int action, KeyEvent event);

    @Invoker("charTyped")
    void paletteTest$charTyped(long handle, CharacterEvent event);
}
