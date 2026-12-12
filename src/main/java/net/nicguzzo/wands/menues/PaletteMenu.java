package net.nicguzzo.wands.menues;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.wand.PlayerWand;
import net.nicguzzo.wands.wand.InventoryManager;
import net.minecraft.server.level.ServerPlayer;
//?if fabric{
import net.nicguzzo.wands.loaders.fabric.FabricEntrypoint;
//?}
//?if neoforge{
/*import static net.nicguzzo.wands.loaders.neoforge.NeoforgeEntrypoint.PALETTE_MENU_TYPE;
*///?}
//?if forge{
/*import static net.nicguzzo.wands.loaders.forge.ForgeEntrypoint.PALETTE_MENU_TYPE;
*///?}

public class PaletteMenu extends AbstractContainerMenu {
    public static final int STOCK_LIMIT = Short.MAX_VALUE;
    public final ItemStack palette;
    public final PhysicalPaletteEditor physical;
    public final Inventory playerInventory;
    private final List<DataSlot> stock = new ArrayList<>();
    private final DataSlot saveFailure;
    private long nextStockCheck;

//?if neoforge{
        
    /*//? if >= 1.21 {
    public PaletteMenu(int containerId, Inventory playerInventory, net.minecraft.network.RegistryFriendlyByteBuf extraData) {
            this(containerId, playerInventory, Compat.readItemStackFromBuf(extraData, playerInventory));
    }
    //?} else {
    /^public PaletteMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
            this(containerId, playerInventory, Compat.readItemStackFromBuf(extraData, playerInventory));
    }
    ^///?}
    public PaletteMenu(int containerId, Inventory playerInventory, ItemStack _palette) {
            super(PALETTE_MENU_TYPE.get(), containerId);
            this.palette=_palette;
*///?}else{

    //?if> 1.21{
    public PaletteMenu(int containerId,Inventory playerInventory, PaletteMenuData extraData) {
        super(FabricEntrypoint.PALETTE_MENU_TYPE,containerId);
        this.palette= extraData.item();
    //?}else{
        /*//?if forge{
        /^public PaletteMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
            this(containerId, playerInventory, buf.readItem());
        }
        public PaletteMenu(int containerId, Inventory playerInventory, ItemStack _palette) {
            super(PALETTE_MENU_TYPE.get(), containerId);
            this.palette=_palette;
        ^///?}else{
            public PaletteMenu(int syncId, Inventory playerInventory, FriendlyByteBuf buf) {
                this(syncId, playerInventory, buf.readItem());
            }
            public PaletteMenu(int syncId, Inventory playerInventory, ItemStack _palette) {
            super(FabricEntrypoint.PALETTE_MENU_TYPE, syncId);
            this.palette=_palette;
        //?}
    *///?}
//?}
        this.playerInventory = playerInventory;
        physical = new PhysicalPaletteEditor(palette, playerInventory.player);
        saveFailure = addDataSlot(DataSlot.standalone());
        var swatches = physical.swatches();
        for (int i = 0; i < 54; i++) {
            var slot = addDataSlot(DataSlot.standalone());
            slot.set(i < swatches.size() ? physical.catalogCount(swatches.get(i).getItem()) : -1);
            stock.add(slot);
        }
        refreshStock();
    }

    public static void openForBrush(ServerPlayer player) {
        ItemStack brush = player.getMainHandItem();
        if (!PaintService.isBrush(brush) || player.isSpectator() || !player.isAlive()) return;
        PaintService.cancelIfChanged(player);
        var wand = PlayerWand.get(player);
        var target = wand != null && wand.paintLock != null ? wand.paintLock
                : PaintService.target(player, wand == null ? null : wand.paintCorner);
        var location = PaintMaterials.editorPalette(player, brush, target == null ? null : target.anchorState());
        if (location == null) {
            Compat.displayClientMessage(player, Compat.translatable("palette.wands.no_palette"), true);
            return;
        }
        PhysicalPaletteEditor.open(player, location, null);
    }

    void reportSaveFailure() { saveFailure.set(1); }
    public boolean saveFailed() { return saveFailure.get() != 0; }

    public int availableCount(int index) {
        return index < 0 || index >= stock.size() ? -1 : stock.get(index).get();
    }

    private void refreshStock() {
        if (!(playerInventory.player instanceof ServerPlayer server)) return;
        long now = server.level().getGameTime();
        if (now < nextStockCheck || !physical.valid(server)) return;
        nextStockCheck = now + 20;
        var items = physical.swatches().stream().map(ItemStack::getItem).toList();
        var counts = InventoryManager.availablePaletteMaterials(server, items, STOCK_LIMIT);
        for (int i = 0; i < stock.size(); i++) {
            stock.get(i).set(i < items.size() ? counts.getOrDefault(items.get(i), 0) : -1);
        }
    }

    @Override
    public void broadcastChanges() {
        refreshStock();
        super.broadcastChanges();
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        boolean changed = physical.action(this, player, id);
        if (changed) nextStockCheck = 0;
        return changed;
    }

    // Use the catalog packet for every page. Menu button IDs are also used by editor controls.
    private static final String SIMILAR_PREFIX = "#similar:";

    public static String similarPick(int index) { return SIMILAR_PREFIX + index; }

    public boolean pickCatalogItem(Player player, String itemId) {
        if (player.containerMenu != this || itemId == null) return false;
        if (itemId.startsWith(SIMILAR_PREFIX)) {
            int index;
            try {
                index = Integer.parseInt(itemId.substring(SIMILAR_PREFIX.length()));
            } catch (NumberFormatException malformed) {
                return false;
            }
            if (!physical.pickSimilar(player, index)) return false;
        } else if (!physical.pickCatalogItem(player, Compat.getItemById(itemId))) return false;
        nextStockCheck = 0;
        return true;
    }

    @Override
    public boolean stillValid(Player player) { return physical.valid(player); }

    @Override
    public void clicked(int slotIndex, int button, ContainerInput actionType, Player player) {
        // Swatches are material references. The rack has no inventory slots.
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) { return ItemStack.EMPTY; }
}
