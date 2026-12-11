package net.nicguzzo.wands.menues;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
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
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.items.PaintbrushItem;
import net.nicguzzo.wands.items.PaletteItem.PaletteMode;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PigmentPalette;
import net.nicguzzo.wands.paint.Pigments;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.paint.PaintSelection;
import net.nicguzzo.wands.paint.PaintStyle;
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

//?if fabric && > 1.21{
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
//?}


public class PaletteMenu extends AbstractContainerMenu {
    private static final int MAIN_INVENTORY_SLOTS = 27;
    private static final int PLAYER_INVENTORY_SLOTS = 36;
    public static final int ROTATE = 32;
    public static final int PICKER_OPEN = 104, PICKER_BACK = 105, PICKER_PREV = 106, PICKER_NEXT = 107,
            WINDOW_LESS = 108, WINDOW_MORE = 109, PICKER_ROW = 110, PAGE_SIZE = 6, PREVIEW_WALL = 116;
    private static final String CHOICES = "BrushMenuChoices", WINDOW = "BrushMenuTextureWindow", INSPECT = "BrushMenuInspectOnly";
    // Menu data values must fit in a signed short on older targets.
    public static final int STOCK_LIMIT = Short.MAX_VALUE;
    private static final String SHOW_STOCK = "BrushMenuShowStock";
    private static final String WALL_EDITOR = "BrushMenuWallEditor";
    public record Choice(String id, String name, List<String> textures) {}
    private final List<Choice> choices = new ArrayList<>();
    private final ItemStack openedBrush;
    private final boolean brushEditor;
    private final boolean inspecting, wallEditor;
    private final PaintSelection openedLock;
    private final ItemStack openedSource;
    private boolean picking, dirty;
    private int page, textureWindow, textureCapacity;
    private List<Pigments.Face> textureSwatches = List.of();
    private ItemStack preview = ItemStack.EMPTY;
    private final List<DataSlot> stock = new ArrayList<>();
    private long nextStockCheck;
    private DataSlot saveFailure;
    void reportSaveFailure() { saveFailure.set(1); }
    public boolean saveFailed() { return saveFailure != null && saveFailure.get() != 0; }
    private List<Pigments.Face> originalTones = List.of();
    private final int containerRows=6;
    public ItemStack palette;
    public final PhysicalPaletteEditor physical;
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
        this.inventory = PaletteItem.getInventory(palette,playerInventory.player.level());
        var tags = Compat.getTags(palette);
        physical = tags.contains(PhysicalPaletteEditor.HAND) ? new PhysicalPaletteEditor(palette, playerInventory.player) : null;
        brushEditor = tags.contains(CHOICES);
        wallEditor = brushEditor && Compat.getBoolean(tags, WALL_EDITOR).orElse(false);
        var wand = wallEditor && playerInventory.player instanceof ServerPlayer server ? PlayerWand.get(server) : null;
        openedLock = wand == null ? null : wand.paintLock;
        openedSource = openedLock == null ? ItemStack.EMPTY : PaintMaterials.chosenSource(playerInventory.player,
                playerInventory.player.getMainHandItem(), openedLock.anchorState()).copy();
        var original = physical == null ? PigmentPalette.open(palette) : null;
        if (original != null) originalTones = List.copyOf(original.swatches());
        preview = wallEditor ? Compat.getCompound(tags, PaintService.DRAFT_KEY)
                .flatMap(tag -> Compat.ItemStack_read(tag, playerInventory.player.level())).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        dirty = !preview.isEmpty();
        pigments = dirty ? PigmentPalette.open(preview) : original;
        inspecting = brushEditor && Compat.getBoolean(tags, INSPECT).orElse(false);
        openedBrush = brushEditor ? playerInventory.player.getMainHandItem() : ItemStack.EMPTY;
        if (brushEditor) {
            choices.add(new Choice("", "", List.of()));
            for (var entry : Compat.getList(tags, CHOICES).orElseGet(ListTag::new)) {
                if (entry instanceof CompoundTag choice) {
                    String id = Compat.getString(choice, "Id").orElse("");
                    if (id.isEmpty()) continue;
                    var textures = java.util.stream.Stream.of("First", "Middle", "Last")
                            .flatMap(key -> Compat.getString(choice, key).stream()).toList();
                    choices.add(new Choice(id, Compat.getString(choice, "Name").orElse(""), textures));
                }
            }
            picking = pigments == null;
            textureWindow = Compat.getInt(tags, WINDOW).orElse(0);
            if (textureWindow > 0 && pigments != null) {
                textureCapacity = PaintService.textureSwatches(pigments.swatches(), pigments.source(), PigmentPalette.MAX_TONES).size();
                updateTextureSwatches();
            }
        }
        if (physical != null) {
            addPhysicalInventorySlots(playerInventory);
            saveFailure = addDataSlot(DataSlot.standalone());
            var swatches = physical.swatches();
            for (int i = 0; i < 54; i++) {
                var slot = addDataSlot(DataSlot.standalone());
                slot.set(i < swatches.size() ? physical.catalogCount(swatches.get(i).getItem()) : -1);
                stock.add(slot);
            }
            refreshStock();
            return;
        }
        if (brushEditor && Compat.getBoolean(tags, SHOW_STOCK).orElse(false)) {
            for (int i = 0; i < originalTones.size(); i++) {
                var slot = addDataSlot(DataSlot.standalone());
                slot.set(-1);
                stock.add(slot);
            }
            refreshStock();
        }
        if (isPigmentEditor()) return;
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

    private void addPhysicalInventorySlots(Inventory inventory) {
        for (int row = 0; row < 4; row++) {
            for (int column = 0; column < 9; column++) {
                int inventoryIndex = row == 3 ? column : (row + 1) * 9 + column;
                int x = PhysicalPaletteEditor.INVENTORY_X + 8 + column * 18;
                int y = PhysicalPaletteEditor.INVENTORY_Y + 13 + (row == 3 ? 58 : row * 18);
                addSlot(new Slot(inventory, inventoryIndex, x, y) {
                    @Override
                    public boolean isActive() {
                        return physical.showsPlayerSlots();
                    }

                    @Override
                    public boolean mayPickup(Player player) {
                        return isActive() && !physical.protectsSlot(inventoryIndex);
                    }

                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return isActive() && !physical.protectsSlot(inventoryIndex);
                    }
                });
            }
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
        ItemStack brush = player.getMainHandItem();
        if (!(brush.getItem() instanceof PaintbrushItem)) return;
        PaintService.cancelIfChanged(player);
        var wand = PlayerWand.get(player);
        PaintSelection selected = wand != null && wand.paintLock != null ? wand.paintLock
                : PaintService.target(player, wand == null ? null : wand.paintCorner);
        ItemStack active = PaintMaterials.palette(player, brush, selected == null ? null : selected.anchorState());
        if (!inspectTarget && !active.isEmpty() && !PigmentPalette.isPersonal(active)
                && (selected == null || !PaletteItem.getInventory(active, player.level()).isEmpty())) {
            Compat.open_menu(player, active, 1);
            return;
        }
        PaintStyle style = PaintStyle.current(player, brush);
        boolean personal = PigmentPalette.isPersonal(active);
        ItemStack draft = personal ? active.copy() : selected == null ? ItemStack.EMPTY
                : PigmentPalette.automatic(selected.anchorState(), selected.face(), style);
        if (draft.isEmpty()) draft = new ItemStack(Compat.getItemById("wands:palette"));
        var data = Compat.getTags(draft);
        var choices = new ListTag();
        for (ItemStack stack : PaintMaterials.personalPalettes(player)) {
            var choice = new CompoundTag();
            String id = PaletteItem.getId(stack);
            if (id.isEmpty()) continue;
            choice.putString("Id", id);
            var model = PigmentPalette.open(stack);
            if (model == null) continue;
            var itemName = stack.getHoverName();
            String name = itemName.equals(new ItemStack(stack.getItem()).getHoverName()) ? model.name().getString() : itemName.getString();
            var swatches = model.swatches();
            choice.putString("First", swatches.get(0).texture());
            choice.putString("Middle", swatches.get(swatches.size() / 2).texture());
            choice.putString("Last", swatches.get(swatches.size() - 1).texture());
            choice.putString("Name", name + " · " + Pigments.state(model.source()).getBlock().getName().getString());
            choices.add(choice);
        }
        data.put(CHOICES, choices);
        if (wand != null && wand.paintLock != null) {
            data.putBoolean(WALL_EDITOR, true);
            if (wand.paintDraft != null)
                data.put(PaintService.DRAFT_KEY, Compat.ItemStack_save(wand.paintDraft.palette(), player.level()));
        }
        if (!personal) {
            if (!PaintService.automatic(player, brush, selected)) data.putBoolean(INSPECT, true);
            else {
                if (!Compat.is_creative(player)) data.putBoolean(SHOW_STOCK, true);
                if (style == PaintStyle.TEXTURE) data.putInt(WINDOW, PaintMaterials.textureWindow(brush));
            }
        }
        Compat.saveCustomData(draft, data);
        Compat.open_menu(player, draft, 1);
    }

    public int availableCount(int toneIndex) {
        return dirty || toneIndex < 0 || toneIndex >= stock.size() ? -1 : stock.get(toneIndex).get();
    }

    private void refreshStock() {
        if (physical != null && playerInventory.player instanceof ServerPlayer server) {
            long now = server.level().getGameTime();
            if (now < nextStockCheck || !physical.valid(server)) return;
            nextStockCheck = now + 20;
            var items = physical.swatches().stream().map(ItemStack::getItem).toList();
            var counts = InventoryManager.availablePaletteMaterials(server, items, STOCK_LIMIT);
            for (int i = 0; i < stock.size(); i++) stock.get(i).set(i < items.size() ? counts.getOrDefault(items.get(i), 0) : -1);
            return;
        }
        if (stock.isEmpty() || dirty || picking || !(playerInventory.player instanceof ServerPlayer player)
                || player.getMainHandItem() != openedBrush) return;
        long now = player.level().getGameTime();
        if (now < nextStockCheck) return;
        nextStockCheck = now + 20;
        var materials = originalTones.stream().map(face -> Pigments.state(face).getBlock().asItem()).toList();
        var available = InventoryManager.availableMaterials(player, openedBrush, materials, STOCK_LIMIT);
        for (int i = 0; i < stock.size(); i++) stock.get(i).set(available.getOrDefault(materials.get(i), 0));
    }

    @Override
    public void broadcastChanges() {
        refreshStock();
        super.broadcastChanges();
    }

    public boolean isPigmentEditor() { return pigments != null || brushEditor; }
    public boolean picking() { return picking; }
    public boolean wallEditor() { return wallEditor; }
    public boolean inspecting() { return inspecting; }
    public boolean brushEditor() { return brushEditor; }
    public int page() { return page; }
    public int pages() { return (choices.size() + PAGE_SIZE - 1) / PAGE_SIZE; }
    public List<Choice> visibleChoices() {
        int first = page * PAGE_SIZE;
        return choices.subList(first, Math.min(first + PAGE_SIZE, choices.size()));
    }
    public ItemStack previewDraft() { return preview; }
    private void updateTextureSwatches() {
        textureSwatches = PaintService.textureSwatches(pigments.swatches(), pigments.source(), textureWindow);
    }
    public List<Pigments.Face> textureSwatches() { return textureSwatches; }
    public boolean textureControls() { return textureWindow > 0 && pigments != null && !dirty; }

    public boolean editorEnabled(int id) {
        if (picking) return switch (id) {
            case PICKER_PREV -> page > 0;
            case PICKER_NEXT -> page + 1 < pages();
            case PICKER_BACK -> pigments != null;
            default -> id >= PICKER_ROW && id < PICKER_ROW + visibleChoices().size();
        };
        if (id == PREVIEW_WALL) return wallEditor && pigments != null && !pigments.atlasOpen();
        if (id == PICKER_OPEN) return brushEditor && !pigments.atlasOpen();
        if (id == WINDOW_LESS || id == WINDOW_MORE) return textureControls() && !pigments.atlasOpen()
                && (id == WINDOW_LESS ? textureWindow > 1 : textureSwatches.size() < textureCapacity);
        return pigments != null && pigments.enabled(id);
    }

    private void refreshLock(Player player) {
        if (player instanceof ServerPlayer server) {
            var wand = PlayerWand.get(server);
            if (wand != null) PaintService.rememberPreview(server, wand);
        }
    }

    public boolean editorAction(Player player, int id) {
        if (player.isSpectator() || !player.isAlive() || !editorEnabled(id)) return false;
        if (player instanceof ServerPlayer server && (server.containerMenu != this
                || brushEditor && (server.getMainHandItem() != openedBrush || !(openedBrush.getItem() instanceof PaintbrushItem)))) return false;
        if (player instanceof ServerPlayer server && wallEditor && (id == PREVIEW_WALL || id == PigmentPalette.SAVE)) {
            PaintService.cancelIfChanged(server);
            var wand = PlayerWand.get(server);
            if (openedLock == null || wand == null || wand.paintLock != openedLock || !Compat.is_same_with_components(
                    openedSource, PaintMaterials.chosenSource(server, openedBrush, openedLock.anchorState()))) return false;
        }
        switch (id) {
            case PREVIEW_WALL -> {
                if (player instanceof ServerPlayer server) {
                    PaintService.setWallDraft(server, dirty ? new PaintService.WallDraft(preview, openedSource) : null);
                    server.closeContainer();
                }
            }
            case PICKER_OPEN -> { picking = true; page = 0; }
            case PICKER_BACK -> picking = false;
            case PICKER_NEXT -> page++;
            case PICKER_PREV -> page--;
            case WINDOW_LESS, WINDOW_MORE -> {
                textureWindow += id == WINDOW_MORE ? 1 : -1;
                updateTextureSwatches();
                if (player instanceof ServerPlayer server) {
                    PaintMaterials.setTextureWindow(openedBrush, textureWindow);
                    server.inventoryMenu.broadcastChanges();
                    refreshLock(server);
                }
            }
            case PigmentPalette.SAVE -> {
                if (player instanceof ServerPlayer server) {
                    if (!PaintMaterials.savePigments(server, palette, pigments)) return false;
                    PaintService.setWallDraft(server, null);
                    server.closeContainer();
                }
            }
            default -> {
                if (picking) {
                    if (player instanceof ServerPlayer server) {
                        String idToUse = visibleChoices().get(id - PICKER_ROW).id();
                        if (!PaintMaterials.selectPalette(server, openedBrush, idToUse)) return false;
                        openForBrush(server, true);
                    }
                } else {
                    var before = List.copyOf(pigments.swatches());
                    if (!pigments.edit(id)) return false;
                    if (!before.equals(pigments.swatches())) {
                        dirty = !pigments.swatches().equals(originalTones);
                        preview = ItemStack.EMPTY;
                        if (dirty) {
                            preview = palette.copy();
                            var data = Compat.getTags(preview);
                            data.remove(CHOICES);
                            data.remove(WINDOW);
                            data.remove(INSPECT);
                            data.remove(SHOW_STOCK);
                            data.remove(WALL_EDITOR);
                            data.remove(PaintService.DRAFT_KEY);
                            Compat.saveCustomData(preview, data);
                            pigments.store(preview, player.level());
                        }
                    }
                }
            }
        }
        return true;
    }
    @Override
    public void slotsChanged(Container inventory) {
        super.slotsChanged(inventory);
        this.broadcastChanges();
        //PaletteItem.setInventory(palette,this.inventory);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (physical != null) {
            boolean changed = physical.action(this, player, id);
            if (changed) nextStockCheck = 0;
            return changed;
        }
        if (isPigmentEditor()) return editorAction(player, id);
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

    public boolean pickCatalogItem(Player player, String itemId) {
        if (physical == null || player.containerMenu != this || !physical.pickCatalogItem(player, Compat.getItemById(itemId))) {
            return false;
        }
        nextStockCheck = 0;
        return true;
    }

    private void saveGrid(Player player) {
        PaletteItem.setInventory(palette, this.inventory, player.level());
        if (!player.level().isClientSide()) PaintMaterials.savePaletteEdits(player, palette);
    }

    @Override
    public void removed(Player player) {
        if (physical != null) {
            super.removed(player);
            return;
        }
        if (isPigmentEditor()) {
            preview = ItemStack.EMPTY;
            refreshLock(player);
            return;
        }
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
        return physical == null ? this.inventory.stillValid(player) : physical.valid(player);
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
        if (physical != null) {
            if (physical.showsInventory()
                    && (!(player instanceof ServerPlayer) || physical.valid(player))
                    && (actionType != ContainerInput.SWAP || !physical.protectsSlot(button))) {
                super.clicked(slotIndex, button, actionType, player);
            }
            return;
        }
        if (isPigmentEditor()) return;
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
        if (physical == null || index < 0 || index >= PLAYER_INVENTORY_SLOTS) return ItemStack.EMPTY;
        Slot sourceSlot = slots.get(index);
        if (!sourceSlot.hasItem() || !sourceSlot.mayPickup(player)) return ItemStack.EMPTY;

        ItemStack stack = sourceSlot.getItem();
        ItemStack original = stack.copy();
        boolean fromMainInventory = index < MAIN_INVENTORY_SLOTS;
        int start = fromMainInventory ? MAIN_INVENTORY_SLOTS : 0;
        int end = fromMainInventory ? PLAYER_INVENTORY_SLOTS : MAIN_INVENTORY_SLOTS;
        if (!moveItemStackTo(stack, start, end, false)) return ItemStack.EMPTY;

        if (stack.isEmpty()) sourceSlot.set(ItemStack.EMPTY);
        else sourceSlot.setChanged();
        sourceSlot.onTake(player, stack);
        return original;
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
