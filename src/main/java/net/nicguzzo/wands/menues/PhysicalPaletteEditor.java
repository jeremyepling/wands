package net.nicguzzo.wands.menues;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.items.PaletteItem.PaletteMode;
import net.nicguzzo.wands.paint.PigmentPalette;
import net.nicguzzo.wands.paint.Pigments;
import net.nicguzzo.wands.paint.Pigments.Face;
import net.nicguzzo.wands.wand.InventoryManager;

/** The opening message carries a private draft. Automatic sampling repeats independently of saved edits. */
public final class PhysicalPaletteEditor {
    static final String HAND = "PaletteEditorHand";
    public static final int INVENTORY_X = 5, INVENTORY_Y = 119;
    private static final String HISTORY_KEY = "PaletteSamples";
    private static final String STOCK_KEY = "PaletteCatalogStock";
    private static final String INVENTORY_ONLY_KEY = "PaletteInventoryOnly";
    public static final int LEFT = 90, RIGHT = 91, REMOVE = 92,
            ROTATE = 96, LESS = 97, MORE = 98, REPLACE = 99, SAVE = 100, SAVE_NEW = 101,
            HISTORY = 102, SUGGEST = 103, PREVIOUS = 105, NEXT = 106, BACK = 107,
            CONVERT = 109, SAMPLE = 110, BAND = 111, HEIGHT_LESS = 112, HEIGHT_MORE = 113,
            CARRIED_ADD = 114, CARRIED_REPLACE = 115, PATTERN_RANDOM = 116, PATTERN_SEQUENTIAL = 117,
            PATTERN_GRADIENT = 118, PATTERN_ORGANIC = 119, DIRECTION_VERTICAL = 120, DIRECTION_HORIZONTAL = 121,
            ORDER_FORWARD = 122, ORDER_REVERSE = 123, INVENTORY_ONLY = 124, PATTERN_HORIZONTAL = 125;
    public enum Page { EDIT, HISTORY, NEARBY }
    public final ItemStack draft;
    public final boolean automatic;
    public Face source;
    public int selected, page, targetBand;
    public boolean replace;
    public boolean inventoryOnly, browseCatalog;
    public Page view = Page.EDIT;
    private final InteractionHand hand;
    private final ItemStack held;
    private final int protectedInventorySlot;
    private final List<Integer> slots = new ArrayList<>();
    private final List<ItemStack> entries = new ArrayList<>();
    private final List<Face> faces = new ArrayList<>();
    private List<Face> recent;
    private List<Face> suggestions = List.of();
    private final Map<Item, Integer> catalogStock;

    private static class BlockCatalog {
        private static final List<Item> ITEMS = java.util.stream.StreamSupport.stream(BuiltInRegistries.ITEM.spliterator(), false)
                .filter(BlockItem.class::isInstance)
                .sorted(java.util.Comparator.comparing(item -> BuiltInRegistries.ITEM.getKey(item).toString())).toList();
    }

    public static List<Item> catalog() { return BlockCatalog.ITEMS; }

    public static void open(ServerPlayer player, ItemStack item, Face sample) {
        if (!(item.getItem() instanceof PaletteItem) || player.isSpectator() || !player.isAlive()) return;
        var hand = player.getMainHandItem() == item ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (player.getItemInHand(hand) != item) return;
        ItemStack draft = item.copy();
        var stock = InventoryManager.availablePaletteMaterials(player, catalog(), PaletteMenu.STOCK_LIMIT);
        boolean automatic = PaletteItem.isAutomatic(item);
        if (sample != null) {
            applySample(draft, sample, player.level(), automatic, automatic && inventoryOnly(item), stock);
            if (automatic) storeAutomatic(item, draft);
        }
        var tag = Compat.getTags(draft);
        tag.putInt(HAND, hand.ordinal());
        tag.putIntArray(STOCK_KEY, stock.entrySet().stream().filter(entry -> entry.getValue() > 0)
                .flatMapToInt(entry -> java.util.stream.IntStream.of(BuiltInRegistries.ITEM.getId(entry.getKey()), entry.getValue()))
                .toArray());
        Compat.saveCustomData(draft, tag);
        player.inventoryMenu.broadcastChanges();
        Compat.open_menu(player, draft, 1);
    }

    private static boolean inventoryOnly(ItemStack item) {
        return Compat.getBoolean(Compat.getTags(item), INVENTORY_ONLY_KEY).orElse(true);
    }

    private static void storeAutomatic(ItemStack held, ItemStack draft) {
        var stored = Compat.getTags(draft).copy();
        stored.remove(HAND);
        stored.remove(STOCK_KEY);
        Compat.saveCustomData(held, stored);
    }

    private static void applySample(ItemStack item, Face face, Level level, boolean automatic,
            boolean fromInventory, Map<Item, Integer> stock) {
        var ramp = fromInventory ? Pigments.stockedRamp(face, stock.entrySet().stream()
                .filter(entry -> entry.getValue() > 0).map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet()))
                : Pigments.ramp(Pigments.state(face), face.face());
        // Include both ends of long catalog ramps in a compact initial suggestion.
        int size = Math.min(7, ramp.size());
        var grid = new SimpleContainer(54);
        var tones = new ListTag();
        for (int i = 0; i < size; i++) {
            Face tone = ramp.get(size == 1 ? 0 : (int)Math.round(i * (ramp.size() - 1.0) / (size - 1)));
            grid.setItem(i, new ItemStack(Pigments.state(tone).getBlock()));
            tones.add(PigmentPalette.write(tone));
        }
        PaletteItem.setInventory(item, grid, level);
        if (!Compat.getTags(item).contains("PaletteAutomatic")) PaletteItem.setMode(item, PaletteItem.PaletteMode.VERTICAL_GRADIENT);
        var tag = Compat.getTags(item);
        tag.put("PigmentSource", PigmentPalette.write(face));
        tag.remove("PigmentSourceStyle");
        tag.put("PigmentTones", tones);
        if (automatic) {
            tag.putBoolean("PaletteAutomatic", true);
            var history = new ListTag();
            history.add(PigmentPalette.write(face));
            for (Face earlier : history(item)) {
                if (!earlier.equals(face) && history.size() < 12) history.add(PigmentPalette.write(earlier));
            }
            tag.put(HISTORY_KEY, history);
        }
        Compat.saveCustomData(item, tag);
    }

    public static List<Face> history(ItemStack item) {
        var result = new ArrayList<Face>();
        for (var entry : Compat.getList(Compat.getTags(item), HISTORY_KEY).orElseGet(ListTag::new)) {
            if (entry instanceof CompoundTag compound) {
                Face face = PigmentPalette.read(compound);
                if (face != null && !result.contains(face)) result.add(face);
            }
            if (result.size() == 12) break;
        }
        return List.copyOf(result);
    }

    PhysicalPaletteEditor(ItemStack draft, Player player) {
        this.draft = draft;
        this.hand = Compat.getInt(Compat.getTags(draft), HAND).orElse(0) == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        this.held = player.getItemInHand(hand);
        //?if >=1.21.5 {
        int selectedSlot = player.getInventory().getSelectedSlot();
        //?}else{
        /*int selectedSlot = player.getInventory().selected;
        *///?}
        this.protectedInventorySlot = hand == InteractionHand.MAIN_HAND ? selectedSlot : Inventory.SLOT_OFFHAND;
        this.automatic = PaletteItem.isAutomatic(held);
        this.inventoryOnly = inventoryOnly(draft);
        var counts = new HashMap<Item, Integer>();
        var packed = Compat.getIntArray(Compat.getTags(draft), STOCK_KEY).orElseGet(() -> new int[0]);
        for (int i = 0; i + 1 < packed.length; i += 2) {
            Item item = Item.byId(packed[i]);
            if (item instanceof BlockItem && packed[i + 1] > 0) counts.put(item, packed[i + 1]);
        }
        this.catalogStock = Map.copyOf(counts);
        reload(player.level());
    }

    private void reload(Level level) {
        source = Compat.getCompound(Compat.getTags(draft), "PigmentSource").map(PigmentPalette::read).orElse(null);
        recent = history(draft);
        slots.clear();
        entries.clear();
        faces.clear();
        var grid = PaletteItem.getInventory(draft, level);
        var tones = PigmentPalette.tones(draft);
        for (int i = 0; i < grid.getContainerSize(); i++) {
            var stack = grid.getItem(i);
            if (stack.isEmpty()) continue;
            var face = entries.size() < tones.size() ? tones.get(entries.size()) : null;
            slots.add(i);
            entries.add(stack);
            faces.add(face != null && Pigments.state(face).getBlock().asItem() == stack.getItem() ? face : appearance(stack));
        }
        selected = 0;
        page = 0;
        view = Page.EDIT;
    }

    public boolean valid(Player player) { return player.isAlive() && !player.isSpectator() && player.getItemInHand(hand) == held; }
    public boolean showsInventory() { return view == Page.EDIT; }
    public boolean showsPlayerSlots() { return showsInventory() && !browseCatalog; }
    public int catalogCount(Item item) { return catalogStock.getOrDefault(item, 0); }
    public boolean protectsSlot(int inventoryIndex) { return inventoryIndex == protectedInventorySlot; }
    public List<ItemStack> swatches() { return Collections.unmodifiableList(entries); }
    public Face face(int index) { return faces.get(index); }
    public List<Face> history() { return recent; }
    public int band(int index) { return slots.get(index) / 9 + 1; }
    public Direction side() { return source == null ? Direction.NORTH : source.face(); }
    private Face appearance(ItemStack stack) { return Pigments.appearance(Block.byItem(stack.getItem()).defaultBlockState(), side()); }
    public List<Face> choices() {
        return switch (view) {
            case HISTORY -> recent;
            case NEARBY -> suggestions;
            default -> List.of();
        };
    }

    public boolean action(PaletteMenu menu, Player player, int id) {
        if (player instanceof ServerPlayer && (player.containerMenu != menu || !valid(player))) return false;
        if (view != Page.EDIT) {
            if (id == BACK) view = Page.EDIT;
            else if (id == NEXT && (page + 1) * 12 < choices().size()) page++;
            else if (id == PREVIOUS && page > 0) page--;
            else if (id >= 0 && id < 12 && page * 12 + id < choices().size()) {
                Face face = choices().get(page * 12 + id);
                if (view == Page.HISTORY) {
                    if (player instanceof ServerPlayer server) open(server, held, face);
                } else {
                    if (!put(new ItemStack(Pigments.state(face).getBlock()), face, replace)) return false;
                    view = Page.EDIT;
                }
            } else return false;
            return true;
        }
        if (id >= 0 && id < entries.size()) { selected = id; targetBand = band(id)-1; return true; }
        if (id == CARRIED_ADD || id == CARRIED_REPLACE) {
            var stack = Compat.get_carried(player, menu);
            if (id == CARRIED_REPLACE && entries.isEmpty()) return false;
            return stack.getItem() instanceof BlockItem
                    && put(stack.copyWithCount(1), appearance(stack), id == CARRIED_REPLACE);
        }
        switch (id) {
            case LEFT, RIGHT -> {
                int other = selected + (id == LEFT ? -1 : 1);
                if (other < 0 || other >= entries.size()) return false;
                Collections.swap(entries, selected, other);
                Collections.swap(faces, selected, other);
                selected = other;
            }
            case REMOVE -> {
                if (entries.isEmpty()) return false;
                entries.remove(selected); faces.remove(selected); slots.remove(selected);
                selected = Math.max(0, Math.min(selected, entries.size() - 1));
            }
            case PATTERN_RANDOM -> PaletteItem.setPattern(draft, PaletteMode.RANDOM);
            case PATTERN_SEQUENTIAL -> PaletteItem.setPattern(draft, PaletteMode.ROUND_ROBIN);
            case PATTERN_GRADIENT, PATTERN_HORIZONTAL -> {
                if (PaletteItem.getMode(draft) == PaletteMode.GRADIENT
                        || Compat.getBoolean(Compat.getTags(draft), "PaletteHeightBands").orElse(false)) convertBands();
                else PaletteItem.setMode(draft, PaletteMode.VERTICAL_GRADIENT);
                PaletteItem.setHorizontal(draft, id == PATTERN_HORIZONTAL);
            }
            case PATTERN_ORGANIC -> PaletteItem.setPattern(draft, PaletteMode.ORGANIC_PATCHES);
            case DIRECTION_VERTICAL, DIRECTION_HORIZONTAL -> {
                if (PaletteItem.getMode(draft) != PaletteMode.VERTICAL_GRADIENT) return false;
                PaletteItem.setHorizontal(draft, id == DIRECTION_HORIZONTAL);
            }
            case ORDER_FORWARD, ORDER_REVERSE -> {
                if (PaletteItem.getMode(draft) != PaletteMode.VERTICAL_GRADIENT) return false;
                PaletteItem.setReverse(draft, id == ORDER_REVERSE);
            }
            case ROTATE -> PaletteItem.toggleRotate(draft);
            case LESS, MORE -> {
                if (entries.isEmpty()) return false;
                var stack = entries.get(selected);
                if (PaletteItem.getMode(draft) == PaletteItem.PaletteMode.RANDOM) {
                    var data = Compat.getTags(draft); data.putBoolean("PaletteWeightedRandom", true); Compat.saveCustomData(draft, data);
                }
                stack.setCount(Math.max(1, Math.min(64, stack.getCount() + (id == MORE ? 1 : -1))));
            }
            case REPLACE -> replace = !replace;
            case HISTORY -> { if (recent.isEmpty()) return false; view = Page.HISTORY; page = 0; }
            case SUGGEST -> {
                if (faces.isEmpty() || faces.get(selected) == null) return false;
                suggestions = Pigments.nearest(faces.get(selected), side(), 12);
                view = Page.NEARBY; page = 0;
            }
            case BAND -> targetBand = (targetBand+1)%6;
            case HEIGHT_LESS, HEIGHT_MORE -> PaletteItem.setGradientHeight(draft, Math.max(1, Math.min(1000,
                    PaletteItem.getGradientHeight(draft) + (id == HEIGHT_MORE ? 1 : -1))));
            case CONVERT -> {
                if (PaletteItem.getMode(draft) != PaletteItem.PaletteMode.GRADIENT) return false;
                convertBands();
            }
            case SAMPLE -> { if (player instanceof ServerPlayer server) server.closeContainer(); }
            case INVENTORY_ONLY -> {
                if (!automatic) return false;
                inventoryOnly = !inventoryOnly;
                setInventoryOnly(draft, inventoryOnly);
                if (source != null) {
                    applySample(draft, source, player.level(), true, inventoryOnly, catalogStock);
                    reload(player.level());
                }
                if (player instanceof ServerPlayer) {
                    // Update the generated swatches without copying unsaved settings from the draft.
                    var updated = held.copy();
                    setInventoryOnly(updated, inventoryOnly);
                    if (source != null) applySample(updated, source, player.level(), true, inventoryOnly, catalogStock);
                    storeAutomatic(held, updated);
                    player.inventoryMenu.broadcastChanges();
                }
            }
            case SAVE, SAVE_NEW -> {
                if (entries.isEmpty() || id == SAVE && automatic && source != null) return false;
                if (player instanceof ServerPlayer server) {
                    boolean success = save(server, id == SAVE_NEW);
                    if (!success) menu.reportSaveFailure();
                    return success;
                }
            }
            default -> { return false; }
        }
        return true;
    }

    boolean pickCatalogItem(Player player, Item item) {
        if (!showsInventory() || !(item instanceof BlockItem) || player instanceof ServerPlayer && !valid(player)) return false;
        var stack = new ItemStack(item);
        return put(stack, appearance(stack), false);
    }

    private static void setInventoryOnly(ItemStack stack, boolean value) {
        var data = Compat.getTags(stack);
        data.putBoolean(INVENTORY_ONLY_KEY, value);
        Compat.saveCustomData(stack, data);
    }

    private void convertBands() {
        // The old top row is the high endpoint. Preserve order within each band.
        var order = java.util.stream.IntStream.range(0, slots.size()).boxed()
                .sorted(java.util.Comparator.comparingInt((Integer i) -> band(i)).reversed()).toList();
        var sorted = order.stream().map(entries::get).toList();
        var oriented = order.stream().map(faces::get).toList();
        entries.clear();
        entries.addAll(sorted);
        faces.clear();
        faces.addAll(oriented);
        var data = Compat.getTags(draft);
        data.remove("PaletteHeightBands");
        Compat.saveCustomData(draft, data);
        PaletteItem.setMode(draft, PaletteItem.PaletteMode.VERTICAL_GRADIENT);
    }

    private boolean put(ItemStack sample, Face face, boolean replaceSelected) {
        if (replaceSelected && !entries.isEmpty()) {
            int weight = entries.get(selected).getCount();
            entries.set(selected, sample.copyWithCount(weight)); faces.set(selected, face);
        } else {
            if (slots.size() == 54) return false;
            boolean bands = PaletteItem.getMode(draft) == PaletteItem.PaletteMode.GRADIENT;
            int slot = bands ? targetBand*9 : 0;
            while (slots.contains(slot)) slot++;
            if (bands && slot >= (targetBand+1)*9) return false;
            int index = 0;
            while (index < slots.size() && slots.get(index) < slot) index++;
            slots.add(index, slot); entries.add(index, sample); faces.add(index, face);
            selected = index;
        }
        return true;
    }

    private boolean save(ServerPlayer player, boolean copy) {
        int free = copy ? player.getInventory().getFreeSlot() : -1;
        if (copy && free < 0) {
            Compat.displayClientMessage(player, Compat.translatable("paint.wands.pigment.space"), false);
            return false;
        }
        var result = draft.copyWithCount(1);
        var grid = new SimpleContainer(54);
        for (int i = 0; i < entries.size(); i++) grid.setItem(slots.get(i), entries.get(i).copy());
        PaletteItem.setInventory(result, grid, player.level());
        var data = Compat.getTags(result);
        data.remove(HAND);
        data.remove(STOCK_KEY);
        data.remove(INVENTORY_ONLY_KEY);
        data.remove(HISTORY_KEY);
        data.remove("PaletteAutomatic");
        if (automatic) data.putBoolean("PaletteWeightedRandom", true);
        if (copy) { data.remove("PaletteId"); data.remove("PigmentScopedOffhand"); }
        if (faces.stream().allMatch(java.util.Objects::nonNull)) {
            var tones = new ListTag();
            faces.forEach(face -> tones.add(PigmentPalette.write(face)));
            data.put("PigmentTones", tones);
            data.put("PigmentSource", PigmentPalette.write(source == null ? faces.get(0) : source));
        } else {
            data.remove("PigmentTones"); data.remove("PigmentSource"); data.remove("PigmentSourceStyle");
        }
        Compat.saveCustomData(result, data);
        PaletteItem.getOrCreateId(result);
        if (copy) player.getInventory().setItem(free, result);
        else Compat.saveCustomData(held, Compat.getTags(result));
        PaletteItem.updateAppearance(copy ? result : held, entries, player.level());
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        player.closeContainer();
        return true;
    }
}
