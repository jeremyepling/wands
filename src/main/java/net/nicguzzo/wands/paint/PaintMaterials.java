package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.utils.WandUtils;

import java.util.ArrayList;
import java.util.List;

public final class PaintMaterials {
    private static final String DISTRIBUTION = "PaintDistribution";
    private static final String PALETTE = "PaintPalette";
    private static final String EXPLICIT_PALETTE = "PaintExplicitPalette";
    private static final String SOURCE_CHOICE = "PaintSourceChoice";
    private static final String BUILT_IN = "automatic", PERSONAL = "palette";
    private static final String TEXTURE_WINDOW = "PaintTextureWindow";
    private static final String SURFACE_PALETTES = "PaintSurfacePalettes";
    private static final String MATERIAL = "PaintMaterial";
    private static final String OFFHAND_PALETTE = "PaintOffhandPalette";
    private static final String OFFHAND_MATERIAL = "PaintOffhandMaterial";

    public enum Distribution {
        RANDOM("item.wands.random"),
        ORGANIC_PATCHES("item.wands.organic_patches"),
        VERTICAL_GRADIENT("item.wands.gradient");

        private final String key;

        Distribution(String key) {
            this.key = key;
        }

        public Component label() {
            return Compat.translatable(key);
        }
    }

    public static final class Selection {
        private final List<ItemStack> entries;
        private final int[] weights;
        private final Distribution distribution;
        private final Component name;

        private Selection(List<ItemStack> entries, Distribution distribution, Component name) {
            this.entries = List.copyOf(entries);
            this.weights = new int[entries.size()];
            int total = 0;
            for (int i = 0; i < weights.length; i++) {
                total += Math.max(1, Math.min(entries.get(i).getCount(), 64));
                weights[i] = total;
            }
            this.distribution = distribution;
            this.name = name;
        }

        public List<ItemStack> entries() { return entries; }
        public boolean isEmpty() { return entries.isEmpty(); }
        public Distribution distribution() { return distribution; }
        public Component name() { return name; }

        public ItemStack materialAt(BlockPos cell, int minY, int maxY) {
            int index = brushMaterialIndex(distribution, weights, cell, minY, maxY);
            return index < 0 ? ItemStack.EMPTY : entries.get(index).copyWithCount(1);
        }

        int gradientAt(BlockPos pos, Direction axis, int min, int max, boolean reverse) {
            return gradientIndex(weights, pos, axis, min, max, reverse);
        }

        ItemStack materialAt(double fraction) {
            int total = weights[weights.length - 1];
            double value = Math.min(total - 1, fraction * total);
            for (int i = 0; i < weights.length; i++) {
                if (value < weights[i]) return entries.get(i);
            }
            return ItemStack.EMPTY;
        }
    }

    private record PaletteLocation(int slot, int nestedSlot, ItemStack stack) {
        void save(Player player) {
            if (nestedSlot < 0) return;
            ItemStack shulker = player.getInventory().getItem(slot);
            var contents = Compat.get_shulker_contents(shulker);
            contents.set(nestedSlot, stack);
            Compat.set_shulker_contents(shulker, contents);
        }
    }

    private PaintMaterials() {}

    public static int textureWindow(ItemStack brush) {
        return Math.max(1, Math.min(PigmentPalette.MAX_TONES, Compat.getInt(Compat.getTags(brush), TEXTURE_WINDOW).orElse(3)));
    }

    public static void setTextureWindow(ItemStack brush, int size) {
        CompoundTag data = Compat.getTags(brush);
        data.putInt(TEXTURE_WINDOW, Math.max(1, Math.min(PigmentPalette.MAX_TONES, size)));
        Compat.saveCustomData(brush, data);
    }

    public static boolean builtInOnly(ItemStack brush) {
        return BUILT_IN.equals(Compat.getString(Compat.getTags(brush), SOURCE_CHOICE).orElse(""));
    }

    public static Distribution distribution(ItemStack brush) {
        return distribution(brush, ItemStack.EMPTY);
    }

    public static Distribution distribution(Player player, ItemStack brush) {
        return distribution(brush, palette(player, brush));
    }

    private static Distribution distribution(ItemStack brush, ItemStack palette) {
        int stored = Compat.getInt(Compat.getTags(brush), DISTRIBUTION).orElse(-1);
        Distribution[] choices = Distribution.values();
        if (stored >= 0 && stored < choices.length) return choices[stored];
        return switch (PaletteItem.getMode(palette)) {
            case ORGANIC_PATCHES -> Distribution.ORGANIC_PATCHES;
            case GRADIENT, VERTICAL_GRADIENT -> Distribution.VERTICAL_GRADIENT;
            default -> Distribution.RANDOM;
        };
    }

    public static void setDistribution(ItemStack brush, Distribution distribution) {
        CompoundTag data = Compat.getTags(brush);
        data.putInt(DISTRIBUTION, distribution.ordinal());
        Compat.saveCustomData(brush, data);
    }

    public static void cycleDistribution(ItemStack brush, int step) {
        cycleDistribution(brush, distribution(brush), step);
    }

    public static void cycleDistribution(Player player, ItemStack brush, int step) {
        cycleDistribution(brush, distribution(player, brush), step);
    }

    public static void cycleDistribution(ItemStack brush, Distribution current, int step) {
        Distribution[] choices = Distribution.values();
        setDistribution(brush, choices[Math.floorMod(current.ordinal() + step, choices.length)]);
    }

    public static void rememberOffhand(Player player, ItemStack brush) {
        ItemStack offhand = player.getOffhandItem();
        if (PaletteItem.scopedOffhand(offhand)) offhand = ItemStack.EMPTY;
        CompoundTag data = Compat.getTags(brush);
        if (matchesObservedOffhand(player, offhand, data)) return;
        // Old versions wrote an observed offhand palette into both fields on lock/confirm.
        // Only a deliberate picker or cycle action should persist a palette after unequipping it.
        String oldOffhand = Compat.getString(data, OFFHAND_PALETTE).orElse("");
        if (!data.contains(SOURCE_CHOICE) && !oldOffhand.isEmpty()
                && oldOffhand.equals(Compat.getString(data, PALETTE).orElse(""))) {
            data.remove(PALETTE);
            data.remove(EXPLICIT_PALETTE);
        }
        data.remove(OFFHAND_PALETTE);
        data.remove(OFFHAND_MATERIAL);
        if (isBrushMaterial(player, offhand, brush)) {
            CompoundTag material = Compat.ItemStack_save(offhand.copyWithCount(1), player.level());
            data.put(MATERIAL, material);
            data.put(OFFHAND_MATERIAL, material.copy());
            data.remove(PALETTE);
            data.remove(EXPLICIT_PALETTE);
            data.remove(SOURCE_CHOICE);
        }
        Compat.saveCustomData(brush, data);
    }

    /** Once a picker-suppressed offhand has moved, equipping it again is a new temporary choice. */
    public static void observeOffhandChange(ServerPlayer player, ItemStack brush) {
        CompoundTag data = Compat.getTags(brush);
        if ((data.contains(OFFHAND_PALETTE) || data.contains(OFFHAND_MATERIAL))
                && !matchesObservedOffhand(player, player.getOffhandItem(), data)) {
            rememberOffhand(player, brush);
        }
    }

    public static Selection resolve(Player player, ItemStack brush) {
        return resolveSource(player, brush, chosenSource(player, brush));
    }

    public static Selection resolve(Player player, ItemStack brush, BlockState surface) {
        return resolveSource(player, brush, chosenSource(player, brush, surface));
    }

    static Selection resolveSource(Player player, ItemStack brush, ItemStack source) {
        Distribution mode = distribution(brush, source);
        if (source.getItem() instanceof PaletteItem) {
            var container = PaletteItem.getInventory(source, player.level());
            List<ItemStack> entries = new ArrayList<>();
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (isMaterial(stack)) entries.add(stack);
            }
            return new Selection(entries, mode, source.getHoverName());
        }
        return isMaterial(source)
                ? new Selection(List.of(source.copyWithCount(1)), mode, source.getHoverName())
                : new Selection(List.of(), mode, Compat.literal(""));
    }

    private static boolean isMaterial(ItemStack stack) {
        return !stack.isEmpty() && Block.byItem(stack.getItem()) != Blocks.AIR;
    }

    private static boolean isBrushMaterial(Player player, ItemStack stack, ItemStack brush) {
        // A carried shulker supplies its contents. Survival paint cannot replace a cell with a container.
        if (!Compat.is_creative(player) && WandUtils.is_shulker(stack)) return false;
        return isMaterial(stack) && (!PaintStyle.GROUND.simple(brush)
                || !stack.is(Blocks.GLOW_LICHEN.asItem()) && !stack.is(Blocks.VINE.asItem()));
    }

    public static ItemStack palette(Player player, ItemStack brush) {
        ItemStack source = chosenSource(player, brush);
        return source.getItem() instanceof PaletteItem ? source : ItemStack.EMPTY;
    }

    public static ItemStack palette(Player player, ItemStack brush, BlockState surface) {
        ItemStack source = chosenSource(player, brush, surface);
        return source.getItem() instanceof PaletteItem ? source : ItemStack.EMPTY;
    }

    public static ItemStack chosenSource(Player player, ItemStack brush, BlockState surface) {
        ItemStack chosen = chosenSource(player, brush);
        return chosen.isEmpty() && surface != null && !builtInOnly(brush) ? scopedPalette(player, surface) : chosen;
    }

    public static ItemStack scopedPalette(Player player, BlockState surface) {
        ItemStack brush = player.getMainHandItem();
        String preferred = Compat.getCompound(Compat.getTags(brush), SURFACE_PALETTES)
                .flatMap(tag -> Compat.getString(tag, Compat.getBlockId(surface.getBlock()))).orElse("");
        ItemStack first = ItemStack.EMPTY;
        for (PaletteLocation location : palettes(player)) {
            if (PaletteItem.isAutomatic(location.stack()) || !PigmentPalette.matchesSource(location.stack(), surface.getBlock())) continue;
            if (preferred.isEmpty() || preferred.equals(PaletteItem.getId(location.stack()))) return location.stack();
            if (first.isEmpty()) first = location.stack();
        }
        return first;
    }

    static ItemStack chosenSource(Player player, ItemStack brush) {
        ItemStack offhand = player.getOffhandItem();
        CompoundTag data = Compat.getTags(brush);
        boolean scopedOffhand = PaletteItem.scopedOffhand(offhand);
        boolean usable = !scopedOffhand && (offhand.getItem() instanceof PaletteItem || isBrushMaterial(player, offhand, brush));
        if (usable && !matchesObservedOffhand(player, offhand, data)) return offhand;
        if (builtInOnly(brush)) return ItemStack.EMPTY;
        String id = Compat.getString(data, PALETTE).orElse("");
        boolean legacyOffhand = !data.contains(SOURCE_CHOICE) && !id.isEmpty()
                && id.equals(Compat.getString(data, OFFHAND_PALETTE).orElse(""));
        PaletteLocation location = legacyOffhand ? null : findPalette(player, id);
        // Old brushes also used PaintPalette for saves from the automatic editor.
        if (location != null && !(scopedOffhand && location.stack() == offhand)
                && (!PigmentPalette.isPersonal(location.stack())
                || Compat.getBoolean(data, EXPLICIT_PALETTE).orElse(false))) return location.stack();
        ItemStack remembered = readMaterial(player, data, MATERIAL);
        if (legacyOffhand && usable) return offhand;
        return isBrushMaterial(player, remembered, brush) ? remembered : ItemStack.EMPTY;
    }

    private static boolean matchesObservedOffhand(Player player, ItemStack offhand, CompoundTag data) {
        if (offhand.getItem() instanceof PaletteItem) {
            String id = PaletteItem.getId(offhand);
            return !id.isEmpty() && Compat.getString(data, OFFHAND_PALETTE).orElse("").equals(id);
        }
        if (isMaterial(offhand)) {
            return Compat.is_same_with_components(offhand, readMaterial(player, data, OFFHAND_MATERIAL));
        }
        return !data.contains(OFFHAND_PALETTE) && !data.contains(OFFHAND_MATERIAL);
    }

    private static ItemStack readMaterial(Player player, CompoundTag data, String key) {
        return Compat.getCompound(data, key).flatMap(tag -> Compat.ItemStack_read(tag, player.level()))
                .orElse(ItemStack.EMPTY);
    }

    public static boolean cyclePalette(ServerPlayer player, ItemStack brush) {
        List<PaletteLocation> palettes = palettes(player);
        if (palettes.isEmpty()) return false;
        ItemStack current = palette(player, brush);
        String id = PaletteItem.getId(current);
        int currentIndex = -1;
        for (int i = 0; i < palettes.size(); i++) {
            if (palettes.get(i).stack() == current
                    || !id.isEmpty() && id.equals(PaletteItem.getId(palettes.get(i).stack()))) {
                currentIndex = i;
                break;
            }
        }
        PaletteLocation next = palettes.get((currentIndex + 1) % palettes.size());
        String nextId = PaletteItem.getOrCreateId(next.stack());
        next.save(player);
        return selectPalette(player, brush, nextId);
    }

    /** Select an owned item by identity so a later edit or inventory move is picked up on both sides. */
    public static boolean selectPalette(ServerPlayer player, ItemStack brush, String id) {
        if (!PaintService.isBrush(brush) || player.getMainHandItem() != brush) return false;
        PaletteLocation choice = id.isEmpty() ? null : findPalette(player, id);
        if (!id.isEmpty() && choice == null) return false;
        PaintService.setWallDraft(player, null);
        if (choice != null) {
            PaletteItem.setScopedOffhand(choice.stack(), false);
            choice.save(player);
        }
        CompoundTag data = Compat.getTags(brush);
        data.putString(SOURCE_CHOICE, id.isEmpty() ? BUILT_IN : PERSONAL);
        data.remove(MATERIAL);
        data.remove(OFFHAND_PALETTE);
        data.remove(OFFHAND_MATERIAL);
        if (id.isEmpty()) {
            data.remove(PALETTE);
            data.remove(EXPLICIT_PALETTE);
        } else {
            data.putString(PALETTE, id);
            data.putBoolean(EXPLICIT_PALETTE, true);
        }
        ItemStack offhand = player.getOffhandItem();
        if (offhand.getItem() instanceof PaletteItem) {
            data.putString(OFFHAND_PALETTE, PaletteItem.getOrCreateId(offhand));
        } else if (isBrushMaterial(player, offhand, brush)) {
            data.put(OFFHAND_MATERIAL, Compat.ItemStack_save(offhand.copyWithCount(1), player.level()));
        }
        Compat.saveCustomData(brush, data);
        player.inventoryMenu.broadcastChanges();
        return true;
    }

    public static List<ItemStack> personalPalettes(Player player) {
        return palettes(player).stream().map(PaletteLocation::stack).filter(stack -> PigmentPalette.isPersonal(stack) && !PaletteItem.isAutomatic(stack)).toList();
    }

    public static void savePaletteEdits(Player player, ItemStack palette) {
        PaletteLocation location = findPalette(player, PaletteItem.getId(palette));
        if (location != null && location.nestedSlot() >= 0) {
            new PaletteLocation(location.slot(), location.nestedSlot(), palette).save(player);
        }
    }

    /** Save to the original personal palette or to an unused physical palette for a first copy. */
    public static boolean savePigments(ServerPlayer player, ItemStack opened, PigmentPalette draft) {
        String originalId = PaletteItem.getId(opened);
        PaletteLocation target;
        if (originalId.isEmpty()) {
            target = palettes(player).stream()
                    .filter(p -> !PigmentPalette.isPersonal(p.stack())
                            && PaletteItem.getInventory(p.stack(), player.level()).isEmpty())
                    .findFirst().orElse(null);
            if (target == null && Compat.is_creative(player)) {
                int free = player.getInventory().getFreeSlot();
                if (free >= 0) {
                    var palette = new ItemStack(Compat.getItemById("wands:palette"));
                    target = new PaletteLocation(free, -1, palette);
                    player.getInventory().setItem(free, palette);
                }
            }
        } else {
            target = findPalette(player, originalId);
            if (target != null && !PigmentPalette.isPersonal(target.stack())) target = null;
        }
        if (target == null) {
            String reason = !originalId.isEmpty() ? "missing" : Compat.is_creative(player) ? "space" : "blank";
            Compat.displayClientMessage(player, Compat.translatable("paint.wands.pigment." + reason), false);
            return false;
        }
        ItemStack palette = target.stack();
        draft.store(palette, player.level());
        if (originalId.isEmpty() && palette == player.getOffhandItem()) {
            // Filling a blank already held here does not choose it as a global paint source.
            PaletteItem.setScopedOffhand(palette, true);
        }
        String savedId = PaletteItem.getOrCreateId(palette);
        target.save(player);
        ItemStack brush = player.getMainHandItem();
        if (originalId.isEmpty() && PaintService.isBrush(brush)) {
            CompoundTag settings = Compat.getTags(brush);
            var preferred = Compat.getCompound(settings, SURFACE_PALETTES).orElseGet(CompoundTag::new);
            preferred.putString(Compat.getBlockId(Pigments.state(draft.source()).getBlock()), savedId);
            settings.put(SURFACE_PALETTES, preferred);
            if (builtInOnly(brush)) settings.remove(SOURCE_CHOICE);
            Compat.saveCustomData(brush, settings);
        }
        player.inventoryMenu.broadcastChanges();
        return true;
    }

    private static PaletteLocation findPalette(Player player, String id) {
        if (id.isEmpty()) return null;
        ItemStack offhand = player.getOffhandItem();
        if (id.equals(PaletteItem.getId(offhand))) return new PaletteLocation(-1, -1, offhand);
        for (PaletteLocation location : palettes(player)) {
            if (id.equals(PaletteItem.getId(location.stack()))) return location;
        }
        return null;
    }

    private static List<PaletteLocation> palettes(Player player) {
        List<PaletteLocation> palettes = new ArrayList<>();
        ItemStack offhand = player.getOffhandItem();
        if (offhand.getItem() instanceof PaletteItem) palettes.add(new PaletteLocation(-1, -1, offhand));
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.getItem() instanceof PaletteItem) {
                palettes.add(new PaletteLocation(slot, -1, stack));
            } else if (WandUtils.is_shulker(stack)) {
                var nested = Compat.get_shulker_contents(stack);
                for (int i = 0; i < nested.size(); i++) {
                    ItemStack child = nested.get(i);
                    if (child.getItem() instanceof PaletteItem) palettes.add(new PaletteLocation(slot, i, child));
                }
            }
        }
        return palettes;
    }

    public static boolean affects(BlockPos cell, int intensity) {
        return bucket(hash(cell.getX(), cell.getY(), cell.getZ(), 0x9E3779B97F4A7C15L), 100) < intensity;
    }

    static int brushMaterialIndex(Distribution distribution, int[] thresholds, BlockPos cell, int minY, int maxY) {
        if (distribution != Distribution.VERTICAL_GRADIENT) return materialIndex(distribution, thresholds, cell, minY, maxY);
        if (thresholds.length == 0 || maxY < minY) return -1;
        double height = maxY - (double) minY + 1;
        double row = (cell.getY() - (double) minY + .5) / height;
        // Sample toward the middle so a wall can omit extreme swatches even at full intensity.
        double tone = .13 + .74 * row + OrganicBlend.gradientOffset(cell);
        int total = thresholds[thresholds.length - 1];
        int value = Math.max(0, Math.min(total - 1, (int) (tone * total)));
        return weightedIndex(thresholds, value);
    }

    public static int materialIndex(Distribution distribution, int[] thresholds, BlockPos cell, int minY, int maxY) {
        if (thresholds.length == 0) return -1;
        int total = thresholds[thresholds.length - 1];
        int value;
        switch (distribution) {
            case VERTICAL_GRADIENT -> {
                if (minY >= maxY) return -1;
                if (cell.getY() <= minY) value = 0;
                else if (cell.getY() >= maxY) value = total - 1;
                else {
                    long row = (long) cell.getY() - minY;
                    long height = (long) maxY - minY + 1;
                    int jitter = bucket(hash(cell.getX(), 0, cell.getZ(), 0xD1B54A32D192ED03L), 513) - 256;
                    // Sample each row at its centre with up to a quarter-block of lateral dither.
                    value = (int) ((row * 1024 + 512 + jitter) * total / (height * 1024));
                }
            }
            default -> value = materialValue(distribution, total, cell);
        }
        return weightedIndex(thresholds, value);
    }

    public static Direction gradientAxis(Direction face, boolean horizontal) {
        if (!horizontal) return Direction.UP;
        return face == null || face.getAxis() == Direction.Axis.Y ? Direction.EAST : face.getCounterClockWise();
    }

    public static Component gradientCaption(ItemStack palette, List<ItemStack> entries, Direction face) {
        if (entries.isEmpty()) return Compat.literal("");
        boolean reverse = PaletteItem.reversed(palette);
        var axis = gradientAxis(face, PaletteItem.horizontal(palette));
        return Compat.translatable("palette.wands.direction." + axis.getSerializedName()).append(" · ")
                .append(entries.get(reverse ? entries.size()-1 : 0).getHoverName()).append(" → ")
                .append(entries.get(reverse ? 0 : entries.size()-1).getHoverName());
    }

    public static int coordinate(BlockPos pos, Direction axis) {
        return pos.get(axis.getAxis()) * axis.getAxisDirection().getStep();
    }

    public static int gradientIndex(int[] weights, BlockPos cell, Direction axis, int min, int max, boolean reverse) {
        if (weights.length == 0) return -1;
        int total = weights[weights.length - 1];
        double tone = .5;
        int dominant = -1;
        if (max > min) {
            int coordinate = coordinate(cell, axis);
            double t = (coordinate - (double)min) / (max - (double)min);
            if (t <= 0) tone = 0;
            else if (t >= 1) tone = 1;
            else {
                dominant = weightedIndex(weights, Math.min(total - 1, (int)((reverse ? 1-t : t)*total)));
                double share = (weights[dominant] - (dominant == 0 ? 0 : weights[dominant-1])) / (double)total;
                double offset = OrganicBlend.gradientOffset(cell) * Math.min(share * 1.6, 8.0 / (max-min));
                tone = Math.max(0, Math.min(1, t + offset));
            }
        }
        int value = Math.min(total - 1, (int)((reverse ? 1-tone : tone) * total));
        int index = weightedIndex(weights, value);
        return dominant < 0 ? index : Math.max(dominant-1, Math.min(dominant+1, index));
    }

    private static int weightedIndex(int[] thresholds, int value) {
        for (int i = 0; i < thresholds.length; i++) {
            if (value < thresholds[i]) return i;
        }
        return -1;
    }

    static int materialValue(Distribution distribution, int total, BlockPos cell) {
        return distribution == Distribution.ORGANIC_PATCHES ? organicCell(cell, total)
                : bucket(hash(cell.getX(), cell.getY(), cell.getZ(), 0xC13FA9A902A6328FL), total);
    }

    private static int organicCell(BlockPos cell, int total) {
        int size = 5;
        int gridX = Math.floorDiv(cell.getX(), size);
        int gridY = Math.floorDiv(cell.getY(), size);
        int gridZ = Math.floorDiv(cell.getZ(), size);
        int nearest = Integer.MAX_VALUE;
        long chosen = 0;
        // Jitter cell centres in three dimensions so patches stay coherent on floors and walls.
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int x = gridX + dx, y = gridY + dy, z = gridZ + dz;
                    long center = hash(x, y, z, 0x91E10DA5C79E7B1DL);
                    int a = (int) (x * (long) size - cell.getX()) + bucket(center, size);
                    int b = (int) (y * (long) size - cell.getY()) + bucket(center >>> 8, size);
                    int c = (int) (z * (long) size - cell.getZ()) + bucket(center >>> 16, size);
                    int distance = a * a + b * b + c * c;
                    if (distance < nearest) {
                        nearest = distance;
                        chosen = hash(x, y, z, 0xD6E8FEB86659FD93L);
                    }
                }
            }
        }
        return bucket(chosen, total);
    }

    private static long hash(int x, int y, int z, long salt) {
        long value = salt ^ x * 0x632BE59BD9B4E019L ^ y * 0x9E3779B185EBCA87L ^ z * 0xC2B2AE3D27D4EB4FL;
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }

    private static int bucket(long hash, int bound) {
        return (int) Long.remainderUnsigned(hash, bound);
    }
}
