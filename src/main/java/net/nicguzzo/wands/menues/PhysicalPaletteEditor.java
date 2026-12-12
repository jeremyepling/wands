package net.nicguzzo.wands.menues;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.nicguzzo.wands.paint.BlockCatalog;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.nicguzzo.wands.utils.WandUtils;
import net.minecraft.world.SimpleContainer;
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
    private static final String SLOT = "PaletteEditorSlot", NESTED = "PaletteEditorNestedSlot";
    private static final String STOCK_KEY = "PaletteCatalogStock";
    private static final String INVENTORY_ONLY_KEY = "PaletteInventoryOnly";
    public static final int LEFT = 90, RIGHT = 91, REMOVE = 92,
            ROTATE = 96, LESS = 97, MORE = 98, SAVE = 100, SAVE_NEW = 101,
            CONVERT = 109, BAND = 111, HEIGHT_LESS = 112, HEIGHT_MORE = 113,
            PATTERN_RANDOM = 116, PATTERN_SEQUENTIAL = 117,
            PATTERN_GRADIENT = 118, PATTERN_ORGANIC = 119, DIRECTION_VERTICAL = 120, DIRECTION_HORIZONTAL = 121,
            REVERSE_SWATCHES = 123, SOURCE_INVENTORY = 124, PATTERN_HORIZONTAL = 125, SOURCE_ALL_BLOCKS = 126;
    public final ItemStack draft;
    public final boolean automatic;
    public Face source;
    public int selected, targetBand;
    private boolean inventoryFilter;
    public boolean inventorySource() { return inventoryFilter; }
    private final PaletteLocation location;
    private final ItemStack holder, openingHand;
    private ItemStack expectedNested;
    private boolean editedSwatches;
    private final ItemStack held;
    private final List<Integer> slots = new ArrayList<>();
    private final List<ItemStack> entries = new ArrayList<>();
    private final List<Face> faces = new ArrayList<>();
    private Face suggestionSource;
    private boolean suggestionsStocked;
    private List<Face> suggestions = List.of();
    private final Map<Item, Integer> catalogStock;

    private record PaletteLocation(int slot, int nestedSlot, ItemStack stack) {
        public ItemStack holder(Player player) {
            return slot < 0 ? player.getOffhandItem() : player.getInventory().getItem(slot);
        }

        public static PaletteLocation at(Player player, int slot, int nestedSlot) {
            if (slot < -1 || slot >= 36 || nestedSlot < -1) return null;
            ItemStack parent = slot < 0 ? player.getOffhandItem() : player.getInventory().getItem(slot);
            ItemStack stack = parent;
            if (nestedSlot >= 0) {
                if (!WandUtils.is_shulker(parent)) return null;
                var contents = Compat.get_shulker_contents(parent);
                if (nestedSlot >= contents.size()) return null;
                stack = contents.get(nestedSlot);
            }
            return stack.getItem() instanceof PaletteItem ? new PaletteLocation(slot, nestedSlot, stack) : null;
        }

        public void save(Player player) {
            if (nestedSlot < 0) return;
            ItemStack shulker = holder(player);
            var contents = Compat.get_shulker_contents(shulker);
            contents.set(nestedSlot, stack);
            Compat.set_shulker_contents(shulker, contents);
        }
    }

    public static List<Item> catalog() { return BlockCatalog.ITEMS; }

    public static void open(ServerPlayer player, ItemStack item, Face sample) {
        if (!(item.getItem() instanceof PaletteItem) || player.isSpectator() || !player.isAlive()) return;
        int slot = -1;
        if (item != player.getOffhandItem()) {
            if (item != player.getMainHandItem()) return;
            //?if >= 1.21.5 {
            slot = player.getInventory().getSelectedSlot();
            //?}else{
            /*slot = player.getInventory().selected;
            *///?}
        }
        open(player, new PaletteLocation(slot, -1, item), sample);
    }

    static void open(ServerPlayer player, PaletteLocation location, Face sample) {
        ItemStack item = location.stack();
        ItemStack draft = item.copy();
        var stock = InventoryManager.availablePaletteMaterials(player, catalog(), PaletteMenu.STOCK_LIMIT);
        boolean automatic = PaletteItem.isAutomatic(item);
        if (sample != null) {
            applySample(draft, sample, player.level(), automatic, automatic && inventoryOnly(item), stock);
            if (automatic) {
                storeAutomatic(item, draft);
                location.save(player);
            }
        }
        var tag = Compat.getTags(draft);
        tag.putInt(SLOT, location.slot());
        tag.putInt(NESTED, location.nestedSlot());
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

    private static CompoundTag paletteData(ItemStack stack) {
        var stored = Compat.getTags(stack).copy();
        stored.remove(SLOT);
        stored.remove(NESTED);
        stored.remove(STOCK_KEY);
        stored.remove("PaletteSamples"); // Discard obsolete sample lists when writing an item.
        return stored;
    }

    private static void storeAutomatic(ItemStack held, ItemStack draft) {
        Compat.saveCustomData(held, paletteData(draft));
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
        tag.remove("PaletteReverse");
        tag.put("PigmentSource", PigmentPalette.write(face));
        tag.remove("PigmentSourceStyle");
        tag.put("PigmentTones", tones);
        if (automatic) tag.putBoolean("PaletteAutomatic", true);
        Compat.saveCustomData(item, tag);
    }

    PhysicalPaletteEditor(ItemStack draft, Player player) {
        // Menu construction and its opening packet can share the same input stack.
        this.draft = draft.copy();
        var tags = Compat.getTags(draft);
        this.location = PaletteLocation.at(player, Compat.getInt(tags, SLOT).orElse(-2), Compat.getInt(tags, NESTED).orElse(-1));
        this.held = location == null ? ItemStack.EMPTY : location.stack();
        this.holder = location == null ? ItemStack.EMPTY : location.holder(player);
        this.openingHand = player.getMainHandItem();
        this.expectedNested = location != null && location.nestedSlot() >= 0 ? held.copy() : ItemStack.EMPTY;
        this.automatic = PaletteItem.isAutomatic(draft);
        var counts = new HashMap<Item, Integer>();
        var packed = Compat.getIntArray(Compat.getTags(draft), STOCK_KEY).orElseGet(() -> new int[0]);
        for (int i = 0; i + 1 < packed.length; i += 2) {
            Item item = Item.byId(packed[i]);
            if (item instanceof BlockItem && packed[i + 1] > 0) counts.put(item, packed[i + 1]);
        }
        this.catalogStock = Map.copyOf(counts);
        reload(player.level());
        inventoryFilter = Compat.getBoolean(Compat.getTags(draft), INVENTORY_ONLY_KEY).orElse(automatic && source != null);
    }

    private void reload(Level level) {
        source = Compat.getCompound(Compat.getTags(draft), "PigmentSource").map(PigmentPalette::read).orElse(null);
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
        var data = Compat.getTags(draft);
        if (data.contains("PaletteReverse")) {
            if (PaletteItem.reversed(draft) && PaletteItem.getMode(draft) == PaletteMode.VERTICAL_GRADIENT) {
                Collections.reverse(entries);
                Collections.reverse(faces);
            }
            data.remove("PaletteReverse");
            Compat.saveCustomData(draft, data);
        }
    }

    public boolean valid(Player player) {
        if (!player.isAlive() || player.isSpectator() || location == null || location.holder(player) != holder
                || player.getMainHandItem() != openingHand) return false;
        if (location.nestedSlot() < 0) return true;
        var current = PaletteLocation.at(player, location.slot(), location.nestedSlot());
        return current != null && current.stack().getCount() == expectedNested.getCount()
                && Compat.is_same_with_components(current.stack(), expectedNested);
    }

    private void syncPalette(ServerPlayer player) {
        location.save(player);
        if (location.nestedSlot() >= 0) expectedNested = held.copy();
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
    }
    public int catalogCount(Item item) { return catalogStock.getOrDefault(item, 0); }
    public List<ItemStack> swatches() { return Collections.unmodifiableList(entries); }
    public Face face(int index) { return faces.get(index); }
    public int band(int index) { return slots.get(index) / 9 + 1; }
    public Direction side() { return source == null ? Direction.NORTH : source.face(); }
    private Face appearance(ItemStack stack) { return Pigments.appearance(Block.byItem(stack.getItem()).defaultBlockState(), side()); }
    public List<Face> similar() {
        Face current = entries.isEmpty() ? null : faces.get(selected);
        boolean stocked = inventorySource();
        if (stocked != suggestionsStocked || !java.util.Objects.equals(current, suggestionSource)) {
            suggestionsStocked = stocked;
            suggestionSource = current;
            suggestions = Pigments.similar(current, side());
            if (stocked && !suggestions.isEmpty()) {
                // A texture may be shared by several blocks. Offer the stocked variant.
                var available = new HashMap<Face, Face>();
                for (Face face : Pigments.candidates(side())) {
                    if (catalogCount(Pigments.state(face).getBlock().asItem()) > 0)
                        available.putIfAbsent(Pigments.pickerFace(face), face);
                }
                suggestions = suggestions.stream().map(available::get).filter(java.util.Objects::nonNull).toList();
            }
        }
        return suggestions;
    }

    public boolean action(PaletteMenu menu, Player player, int id) {
        if (player instanceof ServerPlayer && (player.containerMenu != menu || !valid(player))) return false;
        if (id >= 0 && id < entries.size()) { selected = id; targetBand = band(id)-1; return true; }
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
            case REVERSE_SWATCHES -> {
                if (entries.size() < 2) return false;
                Collections.reverse(entries);
                Collections.reverse(faces);
                selected = entries.size() - 1 - selected;
                targetBand = band(selected) - 1;
                editedSwatches = true;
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
            case BAND -> targetBand = (targetBand+1)%6;
            case HEIGHT_LESS, HEIGHT_MORE -> PaletteItem.setGradientHeight(draft, Math.max(1, Math.min(1000,
                    PaletteItem.getGradientHeight(draft) + (id == HEIGHT_MORE ? 1 : -1))));
            case CONVERT -> {
                if (PaletteItem.getMode(draft) != PaletteItem.PaletteMode.GRADIENT) return false;
                convertBands();
            }
            case SOURCE_INVENTORY, SOURCE_ALL_BLOCKS -> {
                boolean inventoryOnly = id == SOURCE_INVENTORY;
                if (inventorySource() == inventoryOnly) return true;
                inventoryFilter = inventoryOnly;
                setInventoryOnly(draft, inventoryOnly);
                if (!automatic) return true;
                if (source != null && !editedSwatches) {
                    applySample(draft, source, player.level(), true, inventoryOnly, catalogStock);
                    reload(player.level());
                }
                if (player instanceof ServerPlayer server) {
                    // Update the generated swatches without copying unsaved settings from the draft.
                    var updated = held.copy();
                    setInventoryOnly(updated, inventoryOnly);
                    if (source != null) applySample(updated, source, player.level(), true, inventoryOnly, catalogStock);
                    storeAutomatic(held, updated);
                    syncPalette(server);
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
        if (id == LEFT || id == RIGHT || id == REMOVE || id == LESS || id == MORE || id == CONVERT)
            editedSwatches = true;
        return true;
    }

    boolean pickSimilar(Player player, int index) {
        if (player instanceof ServerPlayer && !valid(player)) return false;
        var choices = similar();
        if (index < 0 || index >= choices.size()) return false;
        Face face = choices.get(index);
        return append(new ItemStack(Pigments.state(face).getBlock()), face);
    }

    boolean pickCatalogItem(Player player, Item item) {
        if (!(item instanceof BlockItem) || player instanceof ServerPlayer && !valid(player)) return false;
        var stack = new ItemStack(item);
        return append(stack, appearance(stack));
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

    public boolean canAppend() {
        if (slots.size() >= 54) return false;
        if (PaletteItem.getMode(draft) != PaletteMode.GRADIENT) return true;
        for (int slot = targetBand * 9; slot < (targetBand + 1) * 9; slot++) {
            if (!slots.contains(slot)) return true;
        }
        return false;
    }

    private boolean append(ItemStack sample, Face face) {
        if (!canAppend()) return false;
        boolean bands = PaletteItem.getMode(draft) == PaletteMode.GRADIENT;
        int first = bands ? targetBand * 9 : 0;
        int end = bands ? first + 9 : 54;
        int index = 0;
        while (index < slots.size() && slots.get(index) < end) index++;
        int slot = index == 0 ? first : Math.max(first, slots.get(index - 1) + 1);
        if (slot == end) {
            // Compact sparse legacy slots inside this band to keep the new swatch last.
            slot = first;
            for (int i = 0; i < index; i++) {
                if (slots.get(i) >= first) slots.set(i, slot++);
            }
        }
        slots.add(index, slot);
        entries.add(index, sample);
        faces.add(index, face);
        selected = index;
        editedSwatches = true;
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
        var data = paletteData(result);
        data.remove(INVENTORY_ONLY_KEY);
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
        syncPalette(player);
        player.closeContainer();
        return true;
    }
}
