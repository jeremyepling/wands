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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.client.gui.Btn;
import net.nicguzzo.wands.client.gui.CycleToggle;
import net.nicguzzo.wands.client.gui.Spinner;
import net.nicguzzo.wands.client.gui.Wdgt;
import net.nicguzzo.wands.compat.RcId;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.items.PaletteItem.PaletteMode;
import net.nicguzzo.wands.menues.PaletteMenu;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.networking.ClientNetworking;

import net.nicguzzo.wands.WandsMod;
import java.util.Arrays;

public class PaletteScreen extends AbstractContainerScreen<PaletteMenu> {

    private static final RcId TEXTURE =RcId.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final RcId SMALL_BUTTON_TEX = RcId.fromNamespaceAndPath(WandsMod.MOD_ID,"textures/gui/small_button.png");
    private static final RcId SMALL_BUTTON_PRESSED_TEX =RcId.fromNamespaceAndPath(WandsMod.MOD_ID,"textures/gui/small_button_pressed.png");
    private static final RcId ROTATE_TEX = RcId.fromNamespaceAndPath(WandsMod.MOD_ID,"textures/gui/small_rotate.png");
    private static final int CONTROL_SPACING = 6;

    private Btn btn_rotate;
    private PigmentEditor pigments;
    private PhysicalPalettePanel physical;
    private EditBox catalogSearch;
    private CycleToggle<PaletteMode> modeToggle;
    private static final int containerRows=6;
    Spinner gradient_h;

    public PaletteScreen(PaletteMenu handler, Inventory inventory, Component title) {
        super(handler, inventory, title
                //?if >=26.1{
                ,handler.physical != null ? PhysicalPalettePanel.WIDTH : !handler.isPigmentEditor() ? 176 : PigmentEditor.WIDTH,
                handler.physical != null ? PhysicalPalettePanel.HEIGHT : !handler.isPigmentEditor() ? 114 + containerRows * 18 : PigmentEditor.HEIGHT
                //?}
        );
        //?if <26.1 {
        /*this.imageWidth = handler.physical != null ? PhysicalPalettePanel.WIDTH : !handler.isPigmentEditor() ? 176 : PigmentEditor.WIDTH;
        this.imageHeight = handler.physical != null ? PhysicalPalettePanel.HEIGHT : !handler.isPigmentEditor() ? 114 + containerRows * 18 : PigmentEditor.HEIGHT;
        *///?}
		this.inventoryLabelY = this.imageHeight - 94;
    }
    @Override
    public void init(){
        super.init();
        ItemStack palette_itemStack=this.menu.palette;
        if (menu.physical != null) {
            inventoryLabelY = titleLabelY = -999;
            physical = new PhysicalPalettePanel(menu, font, leftPos, topPos, this::sendSettings);
            var hint = Compat.translatable("palette.wands.search_blocks");
            catalogSearch = new EditBox(font, leftPos + PhysicalPalettePanel.INVENTORY_SEARCH_LEFT,
                    topPos + PhysicalPalettePanel.SEARCH_TOP, PhysicalPalettePanel.INVENTORY_SEARCH_WIDTH, 18, hint);
            catalogSearch.setHint(hint);
            catalogSearch.setMaxLength(64);
            catalogSearch.setResponder(physical::setQuery);
            addWidget(catalogSearch);
            return;
        }
        if (menu.isPigmentEditor()) {
            inventoryLabelY = titleLabelY = -999;
            pigments = new PigmentEditor(menu,
                    font, leftPos, topPos, this::sendSettings);
            return;
        }

        // Rotate button - 10x10 with small_button.png background and small_rotate.png icon (6px) centered
        btn_rotate = new Btn(SMALL_BUTTON_TEX, 10, ROTATE_TEX, 6, (mouseX, mouseY) -> {
            if(this.menu.palette!=null){
                PaletteItem.toggleRotate(palette_itemStack);

                sendSettings(PaletteMenu.ROTATE);
            }
        });
        btn_rotate.backgroundTextureSelected = SMALL_BUTTON_PRESSED_TEX;
        btn_rotate.useNineSlice = true;
        btn_rotate.withTooltip(
            Compat.translatable("tooltip.wands.palette.rotate"),
            Compat.translatable("tooltip.wands.palette.rotate_desc")
        );
        btn_rotate.x = (width/2) - 50;
        btn_rotate.y = (height/2) - 106;

        // Mode toggle - positioned to the right of rotate button, no label
        PaletteMode[] modes = {PaletteMode.RANDOM, PaletteMode.ROUND_ROBIN,
                PaletteItem.getMode(palette_itemStack) == PaletteMode.GRADIENT ? PaletteMode.GRADIENT : PaletteMode.VERTICAL_GRADIENT,
                PaletteMode.ORGANIC_PATCHES};
        Component[] modeLabels = Arrays.stream(modes).map(PaletteMode::label).toArray(Component[]::new);
        modeToggle = new CycleToggle<>(
            null,
            modes,
            modeLabels,
            () -> PaletteItem.getMode(palette_itemStack),
            mode -> {
                PaletteItem.setMode(palette_itemStack, mode);

                sendSettings(mode.ordinal());
            }
        );
        modeToggle.width = 87;
        modeToggle.height = 12;
        modeToggle.showBackground = false;
        modeToggle.drawShadow = false;
        modeToggle.valueColor = Compat.DARK_GRAY;  // Dark grey text
        modeToggle.setTooltipProvider(index -> modes[index].help());
        modeToggle.x = btn_rotate.x + btn_rotate.width + CONTROL_SPACING;
        modeToggle.y = btn_rotate.y - 1;

        // Gradient height spinner - no label, no background
        int v = PaletteItem.getGradientHeight(palette_itemStack);
        gradient_h = new Spinner(v, 1, 1000, 30, 12, null)
            .withOnChange(value -> {
                PaletteItem.setGradientHeight(palette_itemStack, value);

                ClientNetworking.SendPalette(false, false, value);
            });
        gradient_h.showBackground = false;
        gradient_h.drawShadow = false;
        gradient_h.valueColor = Compat.DARK_GRAY;
    }

    private void sendSettings(int id) {
        var gameMode = Minecraft.getInstance().gameMode;
        if (gameMode != null) gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    @Override
    //?if >=26.1 {
    public void extractContents(GuiGraphicsExtractor gui, int mouseX, int mouseY, float delta){
        super.extractContents(gui, mouseX, mouseY, delta);
    //?}else{
    /*public void render(GuiGraphicsExtractor gui, int mouseX, int mouseY, float delta){
        super.render(gui, mouseX, mouseY, delta);
    *///?}
        if (physical != null) {
            //?if >=26.1 {
            catalogSearch.extractRenderState(gui, mouseX, mouseY, delta);
            //?}else{
            /*catalogSearch.render(gui, mouseX, mouseY, delta);
            *///?}
            physical.draw(gui, mouseX, mouseY);
            //?if <26.1 {
            /*renderTooltip(gui, mouseX, mouseY);
            *///?}
            return;
        }
        if (pigments != null) {
            pigments.draw(gui, mouseX, mouseY);
            return;
        }
        if(this.menu.palette!=null){
            PaletteMode mode = PaletteItem.getMode(this.menu.palette);

            // Update rotate button selected state
            CompoundTag tag = Compat.getTags(this.menu.palette);
            //boolean rot = tag.getBoolean("rotate").orElse(false);
            boolean rot = Compat.getBoolean(tag,"rotate").orElse(false);
            btn_rotate.selected = rot;

            if (Minecraft.getInstance().player.getMainHandItem().getItem() instanceof net.nicguzzo.wands.items.PaintbrushItem) {
                Component order = Compat.translatable("paint.wands.tones");
                gui.text(font, order, (width - font.width(order)) / 2, Math.max(1, topPos - 11), 0xFFFFFFFF, true);
            }

            // Render controls
            btn_rotate.render(gui, this.font, mouseX, mouseY);
            modeToggle.render(gui, this.font, mouseX, mouseY);

            // Show gradient height spinner only in gradient mode
            if(mode == PaletteMode.GRADIENT){
                gradient_h.x = modeToggle.x + modeToggle.width;
                gradient_h.y = modeToggle.y;
                gradient_h.render(gui, this.font, mouseX, mouseY);
            }

            // Render widget tooltips using vanilla tooltip rendering
            Wdgt hoveredWidget = null;
            if (btn_rotate.shouldShowTooltip(mouseX, mouseY)) {
                hoveredWidget = btn_rotate;
            } else if (modeToggle.shouldShowTooltip(mouseX, mouseY)) {
                hoveredWidget = modeToggle;
            }
            if (hoveredWidget != null) {
                Compat.renderComponentTooltip(gui, font, hoveredWidget.getTooltipLines(), mouseX, mouseY);
            }
        }
        //?if <26.1
        //this.renderTooltip(gui, mouseX, mouseY);
    }

    //?if >=26.1 {
    @Override
    public void extractBackground(GuiGraphicsExtractor gui, int i, int j, float f) {
        super.extractBackground(gui, i, j, f);
    //?}else{
    
    /*@Override
    protected void renderBg(GuiGraphicsExtractor gui, float f, int i, int j) {
    *///?}
        if (physical != null) {
            physical.drawBackground(gui, TEXTURE);
            return;
        }
        if (menu.isPigmentEditor()) return;
        int x = (width - imageWidth) / 2;
        int y = (height - imageHeight) / 2;

        //gui.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, 0.0F, 0.0F, this.imageWidth, containerRows * 18 + 17, 256, 256);
		//gui.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y + containerRows * 18 + 17, 0.0F, 126.0F, this.imageWidth, 96, 256, 256);

        Compat.blit(gui, TEXTURE, x, y, 0.0F, 0.0F, this.imageWidth, containerRows * 18 + 17, 256, 256);
        Compat.blit(gui, TEXTURE, x, y + containerRows * 18 + 17, 0.0F, 126.0F, this.imageWidth, 96, 256, 256);

        //gui.blit(RenderType::guiTextured, TEXTURE, x, y, 0.0F, 0.0F, this.imageWidth, this.imageHeight, 256, 256);

    }
    boolean is_hovering(int i, int j, int k, int l, double d, double e) {
        int m = this.leftPos;
        int n = this.topPos;
        d -= (double)m;
        e -= (double)n;
        return d >= (double)(i - 1) && d < (double)(i + k + 1) && e >= (double)(j - 1) && e < (double)(j + l + 1);
    }
    public final Slot find_slot(double d, double e) {
        for(int i = 0; i < this.menu.slots.size(); ++i) {
            Slot slot = (Slot)this.menu.slots.get(i);
            if (is_hovering(slot.x, slot.y, 16, 16, d, e) && slot.isActive()) {
                return slot;
            }
        }
        return null;
    }
    @Override
    //?if >= 1.21.11{
    public boolean mouseClicked(MouseButtonEvent mouseButtonEvent, boolean bl)
    {
        int mouseX=(int)mouseButtonEvent.x();
        int mouseY=(int)mouseButtonEvent.y();
        int button=mouseButtonEvent.button();
        boolean hasShiftDown=mouseButtonEvent.hasShiftDown();
    //?}else{
    /*public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean hasShiftDown=hasShiftDown();
    *///?}
        if (physical != null) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT && physical.click((int)mouseX, (int)mouseY)) {
                clearCatalogFocus();
                layoutCatalogSearch();
                return true;
            }
            if (button != InputConstants.MOUSE_BUTTON_LEFT && physical.dismissDropdown()) return true;
            if (catalogSearch.isVisible() && catalogSearch.isMouseOver(mouseX, mouseY)) {
                setFocused(catalogSearch);
                catalogSearch.setFocused(true);
                //?if >= 1.21.11 {
                catalogSearch.mouseClicked(mouseButtonEvent, bl);
                //?}else{
                /*catalogSearch.mouseClicked(mouseX, mouseY, button);
                *///?}
                return true;
            }
            clearCatalogFocus();
            //?if >= 1.21.11 {
            return super.mouseClicked(mouseButtonEvent, bl);
            //?}else{
            /*return super.mouseClicked(mouseX, mouseY, button);
            *///?}
        }
        if (pigments != null) return button == InputConstants.MOUSE_BUTTON_LEFT && pigments.click((int)mouseX, (int)mouseY);
        btn_rotate.click((int)mouseX, (int)mouseY);
        modeToggle.click((int)mouseX, (int)mouseY);
        if(PaletteItem.getMode(this.menu.palette) == PaletteMode.GRADIENT) {
            gradient_h.click((int)mouseX, (int)mouseY);
        }
        Slot slot = this.find_slot(mouseX, mouseY);
        if(slot!=null){
            int menuButton = containerButton(button);
            switch(menuButton){
                case 0:
                    if (hasShiftDown) {
                        this.slotClicked(slot, slot.index, menuButton, ContainerInput.QUICK_MOVE);
                    }else{
                        this.slotClicked(slot, slot.index, menuButton, ContainerInput.PICKUP);
                    }

                break;
                case 1:
                    this.slotClicked(slot, slot.index, menuButton, ContainerInput.PICKUP);

                break;
                case 2:
                    this.slotClicked(slot, slot.index, menuButton, ContainerInput.CLONE);

                break;
            }
        }
        return true;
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

    private void clearCatalogFocus() {
        if (getFocused() == catalogSearch) setFocused(null);
        catalogSearch.setFocused(false);
    }

    private void layoutCatalogSearch() {
        boolean all = physical.showsAllBlocks();
        catalogSearch.setVisible(physical.showsCatalog());
        catalogSearch.setX(leftPos + (all ? PhysicalPalettePanel.SEARCH_LEFT : PhysicalPalettePanel.INVENTORY_SEARCH_LEFT));
        int searchWidth = all ? PhysicalPalettePanel.SEARCH_WIDTH : PhysicalPalettePanel.INVENTORY_SEARCH_WIDTH;
        if (catalogSearch.getWidth() != searchWidth) {
            catalogSearch.setWidth(searchWidth);
            //?if >= 1.21 {
            catalogSearch.moveCursorToStart(false);
            catalogSearch.moveCursorToEnd(false);
            //?}else{
            /*catalogSearch.moveCursorToStart();
            catalogSearch.moveCursorToEnd();
            *///?}
        }
    }

    // Inventory actions use the same IDs on GLFW and SDL, even though native mouse buttons differ.
    private static int containerButton(int mouseButton) {
        return switch (mouseButton) {
            case InputConstants.MOUSE_BUTTON_LEFT -> 0;
            case InputConstants.MOUSE_BUTTON_RIGHT -> 1;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> 2;
            default -> -1;
        };
    }
    @Override
    //?if >= 1.21.11{
    public boolean mouseReleased(MouseButtonEvent mouseButtonEvent){
        if (physical != null) {
            return mouseButtonEvent.button() == InputConstants.MOUSE_BUTTON_LEFT
                    && physical.release((int)mouseButtonEvent.x(), (int)mouseButtonEvent.y())
                    || super.mouseReleased(mouseButtonEvent);
        }
        return true;
    }
    //?}else{
    /*public boolean mouseReleased(double mouseX, double mouseY, int button){
        if (physical != null) {
            return button == InputConstants.MOUSE_BUTTON_LEFT && physical.release((int)mouseX, (int)mouseY)
                    || super.mouseReleased(mouseX, mouseY, button);
        }
        return true;
    }
    *///?}
    @Override
    //?if >= 1.21.11{
    public boolean mouseDragged(MouseButtonEvent mouseButtonEvent, double d, double e){
        int mouseX=(int)mouseButtonEvent.x();
        int mouseY=(int)mouseButtonEvent.y();
        int button=mouseButtonEvent.button();
    //?}else{
    /*public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY){
    *///?}
        if (physical != null) {
            //?if >= 1.21.11 {
            return physical.controlsPointer() || super.mouseDragged(mouseButtonEvent, d, e);
            //?}else{
            /*return physical.controlsPointer() || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
            *///?}
        }
        int menuButton = containerButton(button);
        if (pigments != null || menuButton < 0) return true;
        Slot slot = this.find_slot(mouseX, mouseY);
        if(slot!=null){
            Minecraft client=Minecraft.getInstance();
            ItemStack itemStack = Compat.get_carried(client.player,this.menu);
            if(itemStack != ItemStack.EMPTY && slot.getItem() == ItemStack.EMPTY){
                this.slotClicked(slot, slot.index, menuButton, ContainerInput.QUICK_CRAFT);

            }
        }
        return true;
    }
}
