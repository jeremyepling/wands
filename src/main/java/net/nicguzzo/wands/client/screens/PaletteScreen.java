package net.nicguzzo.wands.client.screens;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
//?if >= 1.21.11{
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//?}
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.menues.PaletteMenu;
import net.nicguzzo.wands.compat.Compat;

import org.jetbrains.annotations.Nullable;

public class PaletteScreen extends AbstractContainerScreen<PaletteMenu> {

    private PhysicalPalettePanel physical;
    private EditBox catalogSearch;

    public PaletteScreen(PaletteMenu handler, Inventory inventory, Component title) {
        super(handler, inventory, title
                //?if >=26.1{
                ,PhysicalPalettePanel.WIDTH,
                PhysicalPalettePanel.HEIGHT
                //?}
        );
        //?if <26.1 {
        /*this.imageWidth = PhysicalPalettePanel.WIDTH;
        this.imageHeight = PhysicalPalettePanel.HEIGHT;
        *///?}
		this.inventoryLabelY = this.imageHeight - 94;
    }
    @Override
    public void init(){
        super.init();
        inventoryLabelY = titleLabelY = -999;
        physical = new PhysicalPalettePanel(menu, font, leftPos, topPos, this::sendSettings, this::focusCatalogSearch, () -> catalogSearch.setValue(""));
        var hint = Compat.translatable("palette.wands.search_blocks");
        int textPadding = 4;
        catalogSearch = new EditBox(font, leftPos + PhysicalPalettePanel.SEARCH_LEFT + textPadding,
                topPos + PhysicalPalettePanel.SEARCH_TOP + (PhysicalPalettePanel.SEARCH_HEIGHT - 8) / 2, PhysicalPalettePanel.SEARCH_WIDTH - 2 * textPadding,
                font.lineHeight, hint);
        catalogSearch.setBordered(false);
        catalogSearch.setTextColor(0xffffffff);
        catalogSearch.setHint(hint.copy().withStyle(style -> style.withColor(0xeeeeee).withItalic(true)));
        catalogSearch.setMaxLength(64);
        catalogSearch.setResponder(physical::setQuery);
        addWidget(catalogSearch);
    }

    private void sendSettings(int id) {
        var gameMode = Minecraft.getInstance().gameMode;
        if (gameMode != null) gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    @Override
    //?if >=26.1 {
    //?if >= 26.4-pre-2 {
    /*public void extractContents(GuiGraphicsExtractor gui) {
        super.extractContents(gui);
        int mouseX = gui.mouseX();
        int mouseY = gui.mouseY();
        catalogSearch.extractRenderState(gui);
    *///?} else {
    public void extractContents(GuiGraphicsExtractor gui, int mouseX, int mouseY, float delta){
        super.extractContents(gui, mouseX, mouseY, delta);
        catalogSearch.extractRenderState(gui, mouseX, mouseY, delta);
    //?}
    //?}else{
    /*public void render(GuiGraphicsExtractor gui, int mouseX, int mouseY, float delta){
        super.render(gui, mouseX, mouseY, delta);
        catalogSearch.render(gui, mouseX, mouseY, delta);
    *///?}
        physical.draw(gui, mouseX, mouseY);
        //?if <26.1 {
        /*renderTooltip(gui, mouseX, mouseY);
        *///?}
    }

    //?if >=26.1 {
    @Override
    //?if >= 26.4-pre-2 {
    /*public void extractBackground(GuiGraphicsExtractor gui) {
        super.extractBackground(gui);
    *///?} else {
    public void extractBackground(GuiGraphicsExtractor gui, int i, int j, float f) {
        super.extractBackground(gui, i, j, f);
    //?}
    //?}else{
    
    /*@Override
    protected void renderBg(GuiGraphicsExtractor gui, float f, int i, int j) {
    *///?}
        physical.drawBackground(gui);
    }

    @Override
    //?if >= 1.21.11{
    public boolean mouseClicked(MouseButtonEvent mouseButtonEvent, boolean bl)
    {
        int mouseX=(int)mouseButtonEvent.x();
        int mouseY=(int)mouseButtonEvent.y();
        int button=mouseButtonEvent.button();
    //?}else{
    /*public boolean mouseClicked(double mouseX, double mouseY, int button) {
    *///?}
        clearCatalogFocus();
        if (button == InputConstants.MOUSE_BUTTON_LEFT && physical.click((int)mouseX, (int)mouseY)) {
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT && physical.dismissDropdown()) return true;
        if (physical.overSearch(mouseX, mouseY)) {
            focusCatalogSearch();
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                //?if >= 1.21.11 {
                catalogSearch.onClick(mouseButtonEvent, bl);
                //?}else{
                /*catalogSearch.onClick(mouseX, mouseY);
                *///?}
            }
            return true;
        }
        return false;
    }

    @Override
    //?if >= 1.21.11 {
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == Compat.KEY_ESCAPE && physical != null && physical.dismissDropdown()) return true;
        if (catalogSearch != null && catalogSearch.isFocused()) {
            if (event.key() == Compat.KEY_ESCAPE) clearCatalogFocus();
            else catalogSearch.keyPressed(event);
            return true;
        }
        return super.keyPressed(event);
    }
    //?}else{
    /*public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == Compat.KEY_ESCAPE && physical != null && physical.dismissDropdown()) return true;
        if (catalogSearch != null && catalogSearch.isFocused()) {
            if (key == Compat.KEY_ESCAPE) clearCatalogFocus();
            else catalogSearch.keyPressed(key, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }
    *///?}

    @Override
    //?if >= 1.21.11 {
    public boolean charTyped(CharacterEvent event) {
        if (catalogSearch != null && catalogSearch.isFocused()) return catalogSearch.charTyped(event);
        return super.charTyped(event);
    }
    //?}else{
    /*public boolean charTyped(char character, int modifiers) {
        if (catalogSearch != null && catalogSearch.isFocused()) return catalogSearch.charTyped(character, modifiers);
        return super.charTyped(character, modifiers);
    }
    *///?}

    private void focusCatalogSearch() {
        setFocused(catalogSearch);
        catalogSearch.setFocused(true);
    }

    private void clearCatalogFocus() {
        if (getFocused() == catalogSearch) setFocused(null);
        catalogSearch.setFocused(false);
    }

    @Nullable
    public Rect2i physicalSwatchDropArea(ItemStack stack) {
        return physical != null && !stack.isEmpty() && stack.getItem() instanceof BlockItem ? physical.dropArea() : null;
    }

    public void appendPhysicalSwatch(ItemStack stack) {
        if (physicalSwatchDropArea(stack) != null) physical.pickCatalogItem(stack.getItem());
    }

    @Override
    //?if >= 1.21.11{
    public boolean mouseReleased(MouseButtonEvent mouseButtonEvent){
        return mouseButtonEvent.button() == InputConstants.MOUSE_BUTTON_LEFT
                    && physical.release((int)mouseButtonEvent.x(), (int)mouseButtonEvent.y());
    }
    //?}else{
    /*public boolean mouseReleased(double mouseX, double mouseY, int button){
        return button == InputConstants.MOUSE_BUTTON_LEFT && physical.release((int)mouseX, (int)mouseY);
    }
    *///?}
    @Override
    //?if >= 1.21.11{
    public boolean mouseDragged(MouseButtonEvent mouseButtonEvent, double d, double e){
    //?}else{
    /*public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY){
    *///?}
        return physical.controlsPointer();
    }
}
