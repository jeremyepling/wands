package net.nicguzzo.wands.menues;

import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.ReportedException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.items.PaletteItem.PaletteMode;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PigmentPalette;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.paint.PaintSelection;
import net.nicguzzo.wands.paint.PaintStyle;
import net.nicguzzo.wands.wand.PlayerWand;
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

//?if fabric && > 1.21{
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
//?}


public class PaletteMenu extends AbstractContainerMenu {
    public static final int ROTATE = 32;
    private final int containerRows=6;
    public ItemStack palette;
    public final PigmentPalette pigments;
    private final SimpleContainer inventory;
    public final Inventory playerInventory;
    private static final int CUSTOM_SLOT_COUNT = 27;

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
        this.pigments = PigmentPalette.open(palette);
        this.inventory = PaletteItem.getInventory(palette,playerInventory.player.level());
        if (pigments != null) return;
        if (palette.getItem() instanceof PaletteItem) {
            int k = 18;
            this.addPaletteGrid(inventory, 8, k);
            int l = k + this.containerRows * k + 13;
            this.addStandardInventorySlots(playerInventory, 8, l);
        } else {
            Player player = playerInventory.player;
            this.removed(player);
        }
    }

    private void addPaletteGrid(Container container, int i, int j) {
		for (int k = 0; k < 6; k++) {
			for (int l = 0; l < 9; l++) {
				this.addSlot(new Slot(container, l + k * 9, i + l * 18, j + k * 18));
			}
		}
	}

    public static void openForBrush(ServerPlayer player, boolean inspectTarget) {
        ItemStack active = PaintMaterials.palette(player, player.getMainHandItem());
        if (!inspectTarget && PigmentPalette.isPersonal(active)) {
            Compat.open_menu(player, active, 1);
            return;
        }
        boolean weighted = !active.isEmpty() && !PaletteItem.getInventory(active, player.level()).isEmpty();
        if (inspectTarget || !weighted) {
            PaintService.cancelIfChanged(player);
            var wand = PlayerWand.get(player);
            PaintSelection selected = wand != null && wand.paintLock != null ? wand.paintLock
                    : PaintService.target(player, wand == null ? null : wand.paintCorner);
            if (selected != null) {
                var draft = PaintMaterials.scopedPalette(player, selected.anchorState());
                if (draft.isEmpty()) {
                    draft = PigmentPalette.automatic(selected.anchorState(), selected.face(),
                            PaintStyle.current(player, player.getMainHandItem()));
                }
                if (!draft.isEmpty()) {
                    Compat.open_menu(player, draft, 1);
                    return;
                }
            }
        }
        if (!inspectTarget && !active.isEmpty()) Compat.open_menu(player, active, 1);
        else Compat.displayClientMessage(player, Compat.translatable("paint.wands.pigment.aim"), true);
    }
    @Override
    public void slotsChanged(Container inventory) {
        super.slotsChanged(inventory);
        this.broadcastChanges();
        //PaletteItem.setInventory(palette,this.inventory);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (pigments != null) {
            if (player.isSpectator() || !player.isAlive()) return false;
            if (id != PigmentPalette.SAVE) return pigments.edit(id);
            if (pigments.enabled(id) && player instanceof ServerPlayer server && server.containerMenu == this
                    && PaintMaterials.savePigments(server, palette, pigments)) {
                var wand = PlayerWand.get(server);
                if (wand != null) PaintService.rememberPreview(server, wand);
                server.closeContainer();
                return true;
            }
            return false;
        }
        if (!(palette.getItem() instanceof PaletteItem)) return false;
        PaletteMode[] modes = PaletteMode.values();
        if (id >= 0 && id < modes.length) PaletteItem.setMode(palette, modes[id]);
        else if (id == ROTATE) PaletteItem.toggleRotate(palette);
        else return false;
        PaintMaterials.savePaletteEdits(player, palette);
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            serverPlayer.inventoryMenu.broadcastChanges();
        }
        return true;
    }

    private void saveGrid(Player player) {
        PaletteItem.setInventory(palette, this.inventory, player.level());
        if (!player.level().isClientSide()) PaintMaterials.savePaletteEdits(player, palette);
    }

    @Override
    public void removed(Player player) {
        if (pigments != null) return;
        Inventory inventory = Compat.get_inventory(player);
        //?if >= 1.21.11 {
            if (!inventory.getSelectedItem().isEmpty())
        //?}else{
        /*if (!inventory.getSelected().isEmpty())
        *///?}
        {
            Compat.set_carried(player, this, ItemStack.EMPTY);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return this.inventory.stillValid(player);
    }

    boolean can_pickup(ItemStack itemStack) {
        Item item = itemStack.getItem();
        Block blk = Block.byItem(item);
        return itemStack.isStackable() /*&& item.canBeNested()*/ && blk != Blocks.AIR;
    }

    void insert(ItemStack itemStack) {
        for (int o = 0; o < this.inventory.getContainerSize(); ++o) {
            Slot slot = this.slots.get(o);
            if (slot.getItem().isEmpty()) {
                slot.set(itemStack);
                slot.setChanged();
                break;
            }
        }
    }

    @Override
    public void clicked(int slotIndex, int button, ContainerInput actionType, Player player) {
        if (pigments != null) return;
        //System.out.println("clicked "+button+" index "+slotIndex +" action: "+actionType);
        //return;
        try {

            if (actionType != ContainerInput.QUICK_CRAFT && button == 1) {
                Compat.set_carried(player, this, ItemStack.EMPTY);
            }

            if (slotIndex >= 0 && slotIndex < 90) {
                Slot slot = this.slots.get(slotIndex);
                if (actionType == ContainerInput.QUICK_CRAFT) {
                    if (slotIndex < this.inventory.getContainerSize()) {
                        ItemStack itemStack = Compat.get_carried(player, this);
                        slot.set(itemStack);
                        saveGrid(player);
                        return;

                    }
                }
                if (slot != null) {
                    //slot.hasStack()
                    if (actionType == ContainerInput.CLONE) {
                        ItemStack itemStack = slot.getItem();
                        ItemStack itemStack2 = itemStack.copy();
                        if (can_pickup(itemStack2)) {
                            itemStack2.setCount(1);
                            Compat.set_carried(player, this, itemStack2);
                        }
                    }
                    //System.out.println("itemStack2: "+itemStack);
                    if (button == 1) {
                        if (slotIndex < 54) {
                            if (actionType == ContainerInput.PICKUP) {
                                ItemStack itemStack = slot.getItem();
                                if (!itemStack.isEmpty()) {
                                    //System.out.println("empty");
                                    slot.set(ItemStack.EMPTY);
                                    slot.setChanged();
                                }
                            }
                        }
                        saveGrid(player);
                        return;
                    }
                    if (button == 0) {
                        if (slotIndex < 54) {
                            if (actionType == ContainerInput.PICKUP || actionType == ContainerInput.QUICK_CRAFT) {

                                ItemStack itemStack = slot.getItem();
                                if (!itemStack.isEmpty()) {
                                    //System.out.println("empty");
                                    //slot.set(ItemStack.EMPTY);
                                    ItemStack itemStack2 = itemStack.copy();
                                    if (can_pickup(itemStack2)) {
                                        itemStack2.setCount(1);
                                        Compat.set_carried(player, this, itemStack2);
                                    }
                                } else {
                                    itemStack = Compat.get_carried(player, this);
                                    if (!itemStack.isEmpty()) {
                                        slot.set(itemStack);
                                        Compat.set_carried(player, this, ItemStack.EMPTY);
                                    }
                                    //this.setCarried(ItemStack.EMPTY);
                                }
                                slot.setChanged();
                            }
                        } else {
                            if (actionType == ContainerInput.PICKUP || actionType == ContainerInput.QUICK_MOVE) {
                                ItemStack itemStack = slot.getItem();
                                ItemStack itemStack2 = itemStack.copy();
                                if (can_pickup(itemStack2)) {
                                    itemStack2.setCount(1);
                                    if (actionType == ContainerInput.PICKUP) {
                                        Compat.set_carried(player, this, itemStack2);
                                    } else {
                                        insert(itemStack2);
                                    }
                                }
                            }
                            //if(!itemStack.isEmpty())
                            {
                                //    insert(itemStack);
                                //ItemStack itemStack2=itemStack.copy();
                                //itemStack2.setCount(1);
                                //slot.set(itemStack2);
                            }
                        }
                    }
                }
            }
            saveGrid(player);
        } catch (Exception var8) {
            CrashReport crashReport = CrashReport.forThrowable(var8, "Container click");
            CrashReportCategory crashReportCategory = crashReport.addCategory("Click info");
            crashReportCategory.setDetail("Menu Type", () -> {
                return this.getType() != null ? BuiltInRegistries.MENU.getKey(this.getType()).toString() : "<no type>";
            });
            crashReportCategory.setDetail("Menu Class", () -> {
                return this.getClass().getCanonicalName();
            });
            crashReportCategory.setDetail("Slot Count", (Object) this.slots.size());
            crashReportCategory.setDetail("Slot", (Object) slotIndex);
            crashReportCategory.setDetail("Button", (Object) button);
            crashReportCategory.setDetail("Type", (Object) actionType);
            throw new ReportedException(crashReport);
        }
        return;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    //?if < 1.21.11{
    
    /*private void addInventoryHotbarSlots(Container container, int i, int j) {
        for(int k = 0; k < 9; ++k) {
            this.addSlot(new Slot(container, k, i + k * 18, j));
        }
    }

    private void addInventoryExtendedSlots(Container container, int i, int j) {
        for(int k = 0; k < 3; ++k) {
            for(int l = 0; l < 9; ++l) {
                this.addSlot(new Slot(container, l + (k + 1) * 9, i + l * 18, j + k * 18));
            }
        }
    }

    private void addStandardInventorySlots(Container container, int i, int j) {
        this.addInventoryExtendedSlots(container, i, j);
        this.addInventoryHotbarSlots(container, i, j + 58);
    }
    
    *///?}
}
