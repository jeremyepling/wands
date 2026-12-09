package net.nicguzzo.wands.client.screens;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.nicguzzo.wands.client.ChalkClient;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.ChalkItem;

import java.util.function.Consumer;

public final class ChalkCloseScreen extends Screen {
    private static final Component TITLE = Compat.translatable("screen.wands.chalk_close.title");
    private static final Component TOGETHER = Compat.translatable("screen.wands.chalk_close.together");
    private static final Component SEPARATE = Compat.translatable("screen.wands.chalk_close.separate");

    private final Consumer<Boolean> onChoose;
    private boolean decided;
    private int panelW = 204;
    private int panelH = 78;

    public ChalkCloseScreen(Consumer<Boolean> onChoose) {
        super(TITLE);
        this.onChoose = onChoose;
    }

    @Override
    protected void init() {
        super.init();
        int btnW = Math.max(180, Math.max(this.font.width(TOGETHER), this.font.width(SEPARATE)) + 24);
        this.panelW = btnW + 24;
        this.panelH = 78;
        int panelX = (this.width - panelW) / 2;
        int panelY = (this.height - panelH) / 2;
        int btnX = panelX + (panelW - btnW) / 2;

        this.addRenderableWidget(Button.builder(TOGETHER, button -> choose(true))
                .bounds(btnX, panelY + 26, btnW, 20)
                .build());
        this.addRenderableWidget(Button.builder(SEPARATE, button -> choose(false))
                .bounds(btnX, panelY + 50, btnW, 20)
                .build());
    }

    private void choose(boolean together) {
        if (decided) return;
        decided = true;
        this.onClose();
        this.onChoose.accept(together);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null
                || !(client.player.getMainHandItem().getItem() instanceof ChalkItem)
                || ChalkClient.layout(client.level).active() == null) {
            this.onClose();
        }
    }

    @Override
    //?if >= 26.1 {
    public void extractBackground(GuiGraphicsExtractor gui, int mouseX, int mouseY, float delta) {
        super.extractBackground(gui, mouseX, mouseY, delta);
        drawPanel(gui);
    }
    //?} else {
    /*public void render(GuiGraphicsExtractor gui, int mouseX, int mouseY, float delta) {
        drawPanel(gui);
        super.render(gui, mouseX, mouseY, delta);
    }
    *///?}

    //?if >= 1.21.1 < 26.1 {
    /*@Override
    public void renderBackground(GuiGraphicsExtractor gui, int mouseX, int mouseY, float delta) {
        // Handled in render()
    }
    *///?}

    private void drawPanel(GuiGraphicsExtractor gui) {
        int panelX = (this.width - panelW) / 2;
        int panelY = (this.height - panelH) / 2;
        gui.fill(0, 0, this.width, this.height, 0x60000000);
        gui.fill(panelX - 1, panelY - 1, panelX + panelW + 1, panelY + panelH + 1, 0xFF555555);
        gui.fill(panelX, panelY, panelX + panelW, panelY + panelH, WandScreen.COLOR_PANEL_BACKGROUND);
        int tw = this.font.width(this.title);
        gui.text(this.font, this.title, panelX + (panelW - tw) / 2, panelY + 9, WandScreen.COLOR_TEXT_PRIMARY, false);
    }
}
