package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.state.BlockState;
import net.nicguzzo.wands.compat.Compat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Bounded per-player LRU history of remembered Paintbrush selections across planes and dimensions.
 * Index 0 is the most recently recorded or recalled selection.
 */
public final class PaintMemory {
    public static final int MAX_ENTRIES = 100;
    public static final int MAX_SAVED_WALL_CELLS = 65_536;
    public static final int MAX_SAVED_TOTAL_CELLS = 262_144;
    public static final int MAX_MEMORY_TOTAL_CELLS = 524_288;

    private final List<Entry> entries = new ArrayList<>();
    private int totalCells;

    public record RecallResult(PaintSelection selection, boolean promoted, CompoundTag settings) {}

    public static final class Entry {
        private final String dimension;
        private final PaintSelection selection;
        private CompoundTag settings;
        private final Set<BlockPos> cellSet;
        private final int minX, minY, minZ, maxX, maxY, maxZ;
        private final long footprintHash;

        Entry(String dimension, PaintSelection selection, CompoundTag settings) {
            this.settings = settings;
            this.dimension = dimension == null ? "" : dimension;
            this.selection = selection;
            this.cellSet = Set.copyOf(selection.cells());
            int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
            int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
            long sum = 0L;
            long xor = 0L;
            for (BlockPos pos : selection.cells()) {
                int x = pos.getX(), y = pos.getY(), z = pos.getZ();
                if (x < x0) x0 = x;
                if (y < y0) y0 = y;
                if (z < z0) z0 = z;
                if (x > x1) x1 = x;
                if (y > y1) y1 = y;
                if (z > z1) z1 = z;
                long packed = pos.asLong();
                sum += packed;
                xor ^= Long.rotateLeft(packed, 17);
            }
            this.minX = x0;
            this.minY = y0;
            this.minZ = z0;
            this.maxX = x1;
            this.maxY = y1;
            this.maxZ = z1;
            this.footprintHash = sum * 31L + xor;
        }

        public String dimension() {
            return dimension;
        }

        public PaintSelection selection() {
            return selection;
        }

        public Set<BlockPos> cellSet() {
            return cellSet;
        }

        boolean contains(BlockPos pos) {
            if (pos == null) return false;
            int x = pos.getX(), y = pos.getY(), z = pos.getZ();
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ
                    && cellSet.contains(pos);
        }

        boolean sameFootprint(Entry other) {
            return other != null
                    && footprintHash == other.footprintHash
                    && selection.face() == other.selection.face()
                    && selection.faces().equals(other.selection.faces())
                    && selection.creative() == other.selection.creative()
                    && cellSet.size() == other.cellSet.size()
                    && minX == other.minX && minY == other.minY && minZ == other.minZ
                    && maxX == other.maxX && maxY == other.maxY && maxZ == other.maxZ
                    && dimension.equals(other.dimension)
                    && cellSet.equals(other.cellSet);
        }
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int totalCells() {
        return totalCells;
    }

    public List<Entry> entries() {
        return Collections.unmodifiableList(entries);
    }

    private static boolean withinLimit(PaintSelection selection, int limit) {
        // Connected searches store the anchor as both endpoints. Keep explicit rectangles independent.
        if (selection.anchor().equals(selection.end())) limit = PaintService.surfaceLimit(limit);
        return selection.cells().size() <= limit;
    }

    public boolean hasAny(String dimension, boolean creative, int limit) {
        if (dimension == null || limit <= 0) return false;
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.dimension.equals(dimension)
                    && entry.selection.creative() == creative
                    && withinLimit(entry.selection, limit)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Records a selection as the most recent entry.
     * Retouching an identical footprint updates that slot and moves it to index 0 without consuming a new slot.
     * Returns true if footprint membership or recency order changed.
     */
    public boolean record(String dimension, PaintSelection selection) {
        return record(dimension, selection, new CompoundTag());
    }

    boolean record(String dimension, PaintSelection selection, CompoundTag settings) {
        if (selection == null || selection.cells().isEmpty()) return false;
        Entry next = new Entry(dimension, selection, settings);
        int existingIndex = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).sameFootprint(next)) {
                existingIndex = i;
                break;
            }
        }
        if (existingIndex == 0) {
            entries.set(0, next);
            return false;
        }
        if (existingIndex > 0) {
            Entry old = entries.remove(existingIndex);
            totalCells -= old.selection.cells().size();
        }
        entries.add(0, next);
        totalCells += next.selection.cells().size();
        trim();
        return true;
    }

    /** Finds the newest matching selection without changing recency order. */
    public PaintSelection find(String dimension, Direction face, BlockPos pos, BlockPos growthBacking,
                               boolean creative, int limit) {
        int index = findIndex(dimension, face, pos, growthBacking, creative, limit);
        return index >= 0 ? entries.get(index).selection : null;
    }

    /** Finds the newest matching selection and promotes it to index 0 (most recent). */
    public RecallResult recall(String dimension, Direction face, BlockPos pos, BlockPos growthBacking,
                               boolean creative, int limit) {
        int index = findIndex(dimension, face, pos, growthBacking, creative, limit);
        if (index < 0) return null;
        Entry entry = entries.get(index);
        if (index == 0) return new RecallResult(entry.selection, false, entry.settings.copy());
        entries.remove(index);
        entries.add(0, entry);
        return new RecallResult(entry.selection, true, entry.settings.copy());
    }

    private int findIndex(String dimension, Direction face, BlockPos pos, BlockPos growthBacking,
                          boolean creative, int limit) {
        if (dimension == null || face == null || pos == null || limit <= 0) return -1;
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            PaintSelection sel = entry.selection;
            if (sel.creative() != creative
                    || !withinLimit(sel, limit) || !entry.dimension.equals(dimension)) {
                continue;
            }
            if (entry.contains(pos) && sel.faceAt(pos) == face
                    || entry.contains(growthBacking) && sel.faceAt(growthBacking) == face) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Updates every remembered entry in {@code dimension} whose cells overlap {@code changed},
     * preserving their recency order.
     */
    public boolean reconcile(String dimension, Map<BlockPos, BlockState> changed) {
        if (dimension == null || changed == null || changed.isEmpty()) return false;
        boolean anyUpdated = false;
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (!entry.dimension.equals(dimension)) continue;
            Map<BlockPos, BlockState> updated = null;
            if (changed.size() <= entry.cellSet.size()) {
                for (Map.Entry<BlockPos, BlockState> change : changed.entrySet()) {
                    BlockPos pos = change.getKey();
                    if (entry.contains(pos)) {
                        if (updated == null) updated = new HashMap<>();
                        updated.put(pos, change.getValue());
                    }
                }
            } else {
                for (BlockPos cell : entry.selection.cells()) {
                    BlockState state = changed.get(cell);
                    if (state != null) {
                        if (updated == null) updated = new HashMap<>();
                        updated.put(cell, state);
                    }
                }
            }
            if (updated != null && !updated.isEmpty()) {
                entries.set(i, new Entry(entry.dimension, entry.selection.afterPaint(updated), entry.settings));
                anyUpdated = true;
            }
        }
        return anyUpdated;
    }

    private void trim() {
        while (entries.size() > MAX_ENTRIES) {
            Entry removed = entries.remove(entries.size() - 1);
            totalCells -= removed.selection.cells().size();
        }
        // Always retain at least the most recent selection so huge Creative surfaces stay usable in-session.
        while (entries.size() > 1 && totalCells > MAX_MEMORY_TOTAL_CELLS) {
            Entry removed = entries.remove(entries.size() - 1);
            totalCells -= removed.selection.cells().size();
        }
    }

    /** The locked selection is always the promoted entry. Scrolling only changes
     * its small settings tag, without re-encoding up to 100 lists of cells. */
    void updateSettings(PaintSelection lock, CompoundTag settings, CompoundTag playerData) {
        if (entries.isEmpty() || entries.get(0).selection != lock) return;
        Entry active = entries.get(0);
        if (settings.equals(active.settings)) return;
        active.settings = settings;
        if (playerData == null || lock.cells().size() > MAX_SAVED_WALL_CELLS) return;
        Compat.getList(playerData, PaintService.MEMORY_HISTORY_KEY)
                .filter(list -> !list.isEmpty())
                .flatMap(list -> Compat.getListCompound(list, 0))
                .ifPresent(item -> item.put("Settings", settings.copy()));
    }

    public void save(CompoundTag playerData) {
        if (playerData == null) return;
        playerData.remove(PaintService.MEMORY_DATA_KEY);
        ListTag list = new ListTag();
        int savedCells = 0;
        for (int i = 0; i < entries.size() && list.size() < MAX_ENTRIES; i++) {
            Entry entry = entries.get(i);
            int cellCount = entry.selection.cells().size();
            if (cellCount <= 0 || cellCount > MAX_SAVED_WALL_CELLS) continue;
            if (savedCells + cellCount > MAX_SAVED_TOTAL_CELLS) break;
            CompoundTag item = new CompoundTag();
            item.putString("Dimension", entry.dimension);
            item.put("Selection", entry.selection.encode());
            item.put("Settings", entry.settings.copy());
            list.add(item);
            savedCells += cellCount;
        }
        if (list.isEmpty()) {
            playerData.remove(PaintService.MEMORY_HISTORY_KEY);
        } else {
            playerData.put(PaintService.MEMORY_HISTORY_KEY, list);
        }
    }

    public static PaintMemory load(CompoundTag playerData) {
        PaintMemory memory = new PaintMemory();
        if (playerData == null) return memory;
        if (playerData.contains(PaintService.MEMORY_HISTORY_KEY)) {
            Compat.getList(playerData, PaintService.MEMORY_HISTORY_KEY).ifPresent(list -> {
                int loadedCells = 0;
                for (int i = 0; i < list.size() && memory.entries.size() < MAX_ENTRIES; i++) {
                    CompoundTag item = Compat.getListCompound(list, i).orElse(null);
                    if (item == null) continue;
                    Entry entry = decodeEntry(item);
                    if (entry == null) continue;
                    int cellCount = entry.selection.cells().size();
                    if (loadedCells + cellCount > MAX_SAVED_TOTAL_CELLS) break;
                    if (memory.containsSameFootprint(entry)) continue;
                    memory.entries.add(entry);
                    memory.totalCells += cellCount;
                    loadedCells += cellCount;
                }
            });
            return memory;
        }
        // Clean migration from legacy single-wall LastPaintArea.
        if (playerData.get(PaintService.MEMORY_DATA_KEY) instanceof CompoundTag legacy) {
            Entry entry = decodeEntry(legacy);
            if (entry != null) {
                memory.entries.add(entry);
                memory.totalCells += entry.selection.cells().size();
            }
        }
        return memory;
    }

    private boolean containsSameFootprint(Entry candidate) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).sameFootprint(candidate)) return true;
        }
        return false;
    }

    private static Entry decodeEntry(CompoundTag data) {
        if (data == null || !(data.get("Selection") instanceof CompoundTag selectionTag)) return null;
        if (Compat.getIntArray(selectionTag, "Cells")
                .filter(cells -> cells.length > 0 && cells.length <= 3 * MAX_SAVED_WALL_CELLS)
                .isEmpty()) {
            return null;
        }
        PaintSelection selection = PaintSelection.decode(selectionTag);
        if (selection == null || selection.cells().isEmpty()) return null;
        return new Entry(Compat.getString(data, "Dimension").orElse(""), selection,
                Compat.getCompound(data, "Settings").map(CompoundTag::copy).orElseGet(CompoundTag::new));
    }
}
