package net.nicguzzo.wands.testclient;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.nicguzzo.wands.testclient.mixin.MouseInput;

final class ClientInput {
    static Screen screen(Minecraft client) { return client.gui.screen(); }

    static void setScreen(Minecraft client, Screen screen) { client.gui.setScreen(screen); }

    static void clearToasts(Minecraft client) { client.gui.toastManager().clear(); }

    static RenderTarget renderTarget(Minecraft client) { return client.gameRenderer.mainRenderTarget(); }

    static void key(Minecraft client, int key, char symbol, int action, int modifiers) {
        client.keyboardHandler.keyPress(client.getWindow().handle(), action, new KeyEvent(key, symbol, modifiers));
    }

    static void type(Minecraft client, String text) {
        text.codePoints().forEach(c -> client.keyboardHandler.charTyped(client.getWindow().handle(), new CharacterEvent(c)));
    }

    static void move(Minecraft client, double x, double y) {
        client.mouseHandler.onMove(client.getWindow().handle(), x, y, 0, 0);
    }

    static void button(Minecraft client, MouseButtonInfo button, int action) {
        client.mouseHandler.onButton(client.getWindow().handle(), button, action);
    }

    static void scroll(Minecraft client, double vertical) {
        ((MouseInput) client.mouseHandler).paletteTest$scroll(client.getWindow().handle(), 0, vertical);
    }
}
