package net.nicguzzo.wands.testclient;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.nicguzzo.wands.testclient.mixin.KeyboardInput;
import net.nicguzzo.wands.testclient.mixin.MouseInput;

final class ClientInput {
    static Screen screen(Minecraft client) { return client.screen; }

    static void setScreen(Minecraft client, Screen screen) { client.setScreen(screen); }

    static void clearToasts(Minecraft client) { client.getToastManager().clear(); }

    static RenderTarget renderTarget(Minecraft client) { return client.getMainRenderTarget(); }

    static void key(Minecraft client, int key, char symbol, int action, int modifiers) {
        ((KeyboardInput) client.keyboardHandler).paletteTest$keyPress(
                client.getWindow().handle(), action, new KeyEvent(key, 0, modifiers));
    }

    static void type(Minecraft client, String text) {
        text.codePoints().forEach(c -> ((KeyboardInput) client.keyboardHandler).paletteTest$charTyped(
                client.getWindow().handle(), new CharacterEvent(c)));
    }

    static void move(Minecraft client, double x, double y) {
        ((MouseInput) client.mouseHandler).paletteTest$move(client.getWindow().handle(), x, y);
    }

    static void button(Minecraft client, MouseButtonInfo button, int action) {
        ((MouseInput) client.mouseHandler).paletteTest$button(client.getWindow().handle(), button, action);
    }

    static void scroll(Minecraft client, double vertical) {
        ((MouseInput) client.mouseHandler).paletteTest$scroll(client.getWindow().handle(), 0, vertical);
    }
}
