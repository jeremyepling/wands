package net.nicguzzo.wands.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.nicguzzo.wands.client.screens.PaintbrushScreen;
import net.nicguzzo.wands.paint.BrushMix;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.WandsMod.WandKeys;
import net.nicguzzo.wands.config.WandsConfig.HudMode;
import net.nicguzzo.wands.compat.RcId;
import net.nicguzzo.wands.mixin.KeyMappingAccessor;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.PaintbrushItem;
import net.nicguzzo.wands.networking.ClientNetworking;
import net.nicguzzo.wands.paint.ArchitecturalEffects;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PaintSelection;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.paint.PaintStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class PaintClient {
    private static final int MAX_CACHED_FOOTPRINTS = 16;
    private static final int MAX_CACHED_CELLS = 65_536;
    private static final int QUERY_TIMEOUT_TICKS = 20;
    private static PaintSelection hover, corner, lock;
    private static final PaintService.SelectionSync SELECTION_SYNC = new PaintService.SelectionSync();
    private static final PaintService.SelectionSync MEMORY_SYNC = new PaintService.SelectionSync(PaintService.MEMORY_SYNC_KEY);
    private static final List<CachedFootprint> memoryCache = new ArrayList<>();
    private static int cachedMemoryCells;
    private static int memoryVersion = -1;
    private static boolean hasAnyMemory, memoryQueryInFlight, lastCreative;
    private static long memoryQueryTimeout;
    private static BlockPos pendingQueryPos, queriedMissPos;
    private static Direction pendingQueryFace, queriedMissFace;
    private static boolean onRemembered, usingRemembered;
    private static ItemStack previewBrush = ItemStack.EMPTY, previewOffhand = ItemStack.EMPTY, previewPalette = ItemStack.EMPTY;
    private static ItemStack lastDraft = ItemStack.EMPTY, wallDraft = ItemStack.EMPTY;
    private static Map<BlockPos, BlockState> changes = Map.of();
    private static Component shortage;
    private static PaintMaterials.Selection material;
    private static ArchitecturalEffects.Analysis geometry;
    private static boolean palette, automatic;
    private static String automaticName = "";
    private static PaintStyle style = PaintStyle.TEXTURE;
    private static Object level;
    private static int slot = -1;
    private static BlockPos lastHit;
    private static Direction lastFace;
    private static boolean used, pending, suppressHover;
    private static boolean openAfterSelection;
    private static BlockState sample;
    private static int stockRequest;
    private static PaintbrushScreen sidebar;
    private static BrushMix previewMix;
    private static long refresh;
    private static final int TEXT = 0xFFF5E7CA;
    private static final int WARNING = 0xFFFFB597;

    private PaintClient() {}

    public static boolean equipped(Minecraft mc) {
        return mc.player != null && mc.level != null && mc.player.isAlive() && !mc.player.isSpectator()
                && mc.player.getMainHandItem().getItem() instanceof PaintbrushItem;
    }

    private static int slot(Minecraft mc) {
        //?if >=1.21.5 {
        return mc.player.getInventory().getSelectedSlot();
        //?}else{
        /*return mc.player.getInventory().selected;
        *///?}
    }

    public static PaintSelection selection() { return lock == null ? hover : lock; }
    public static boolean showingRemembered() { return !locked() && usingRemembered; }
    public static boolean locked() { return lock != null; }
    public static Map<BlockPos, BlockState> changes() { return changes; }

    private static void openSidebar(Minecraft mc) {
        if (sidebar != null) return;
        if (pending) {
            openAfterSelection = true;
            return;
        }
        if (!locked()) {
            if (PaintService.targetHit(mc.player, ChalkClient.targetingRange()) == null) {
                Compat.displayClientMessage(mc.player, Compat.translatable("brush.wands.aim"), true);
                return;
            }
            openAfterSelection = pending = true;
            WandKeys select = sample != null ? WandKeys.PAINT_SAMPLE : corner == null ? WandKeys.PAINT_RECALL : WandKeys.PAINT_SELECT;
            ChalkClient.sendAim(mc.player, select, false, false);
            return;
        }
        if (!wallDraft.isEmpty()) {
            Compat.displayClientMessage(mc.player, Compat.translatable("brush.wands.draft"), true);
            return;
        }
        sidebar = new PaintbrushScreen(lock, slot, mc.player, sample, previewMix, changes);
        sample = null;
        //?if >=26.2 {
        /*mc.gui.setScreen(sidebar);
        *///?}else{
        mc.setScreen(sidebar);
        //?}
        ClientNetworking.requestBrushStock(slot, ++stockRequest);
    }

    public static void receiveBrushStock(int request, Map<Item, Integer> stock) {
        if (sidebar != null && request == stockRequest) sidebar.stock(stock);
    }

    public static void preview(PaintbrushScreen screen, Map<BlockPos, BlockState> plan) {
        if (sidebar != screen) return;
        changes = plan;
        PaintTerrain.update(plan, lock);
    }

    public static void closeSidebar(PaintbrushScreen screen) {
        if (sidebar != screen) return;
        sidebar = null;
        Minecraft mc = Minecraft.getInstance();
        if (equipped(mc) && level == mc.level && slot == slot(mc)) update(mc, true);
    }

    private static final class CachedFootprint {
        final PaintSelection selection;
        final Set<BlockPos> cells;
        final int minX, minY, minZ, maxX, maxY, maxZ;

        CachedFootprint(PaintSelection selection) {
            this.selection = selection;
            this.cells = Set.copyOf(selection.cells());
            int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
            int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
            for (BlockPos pos : selection.cells()) {
                int x = pos.getX(), y = pos.getY(), z = pos.getZ();
                if (x < x0) x0 = x;
                if (y < y0) y0 = y;
                if (z < z0) z0 = z;
                if (x > x1) x1 = x;
                if (y > y1) y1 = y;
                if (z > z1) z1 = z;
            }
            this.minX = x0;
            this.minY = y0;
            this.minZ = z0;
            this.maxX = x1;
            this.maxY = y1;
            this.maxZ = z1;
        }

        boolean contains(BlockPos pos) {
            if (pos == null) return false;
            int x = pos.getX(), y = pos.getY(), z = pos.getZ();
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ
                    && cells.contains(pos);
        }
    }

    public static void tick(Minecraft mc) {
        if (!mc.options.keyUse.isDown()) used = false;
        boolean creative = mc.player != null && Compat.is_creative(mc.player);
        if (!equipped(mc) || level != mc.level || slot != slot(mc) || creative != lastCreative) {
            if (level != null && mc.getConnection() != null && (corner != null || lock != null || pending)) send(WandKeys.PAINT_CANCEL);
            reset();
            if (!equipped(mc)) return;
            level = mc.level;
            slot = slot(mc);
            lastCreative = creative;
            requestMemory(mc, PaintService.targetHit(mc.player, ChalkClient.targetingRange()));
        }
        if (sidebar == null) update(mc, false);
    }

    private static void reset() {
        sidebar = null;
        previewMix = null;
        openAfterSelection = false;
        sample = null;
        SELECTION_SYNC.reset();
        MEMORY_SYNC.reset();
        memoryCache.clear();
        cachedMemoryCells = 0;
        memoryVersion = -1;
        hasAnyMemory = memoryQueryInFlight = onRemembered = usingRemembered = lastCreative = false;
        memoryQueryTimeout = 0;
        pendingQueryPos = queriedMissPos = null;
        pendingQueryFace = queriedMissFace = null;
        previewBrush = previewOffhand = previewPalette = lastDraft = wallDraft = ItemStack.EMPTY;
        level = null;
        material = null;
        geometry = null;
        slot = -1;
        lastHit = null;
        lastFace = null;
        hover = corner = lock = null;
        changes = Map.of();
        PaintTerrain.update(changes, lock);
        shortage = null;
        refresh = 0;
        pending = suppressHover = used = false;
    }

    private static void requestMemory(Minecraft mc, BlockHitResult hit) {
        if (mc.getConnection() == null || mc.player == null || mc.level == null) return;
        pendingQueryPos = hit == null ? null : hit.getBlockPos();
        pendingQueryFace = hit == null ? null : hit.getDirection();
        memoryQueryInFlight = true;
        memoryQueryTimeout = mc.level.getGameTime() + QUERY_TIMEOUT_TICKS;
        ChalkClient.sendAim(mc.player, WandKeys.PAINT_REQUEST_MEMORY, false, false);
    }

    private static PaintSelection findCachedRemembered(Minecraft mc, BlockHitResult hit, BlockPos point, Direction face) {
        if (corner != null || point == null || face == null || memoryCache.isEmpty()) return null;
        BlockPos growthBacking = PaintService.growthBackingHit(mc.level, hit);
        for (int i = 0; i < memoryCache.size(); i++) {
            CachedFootprint entry = memoryCache.get(i);
            if (entry.contains(point) && entry.selection.faceAt(point) == face
                    || growthBacking != null && entry.contains(growthBacking) && entry.selection.faceAt(growthBacking) == face) {
                return entry.selection;
            }
        }
        return null;
    }

    private static void cacheRemembered(PaintSelection fp) {
        CachedFootprint entry = new CachedFootprint(fp);
        for (int i = 0; i < memoryCache.size(); i++) {
            CachedFootprint existing = memoryCache.get(i);
            if (existing.selection.face() == fp.face()
                    && existing.selection.faces().equals(fp.faces())
                    && existing.cells.size() == entry.cells.size()
                    && existing.cells.equals(entry.cells)) {
                cachedMemoryCells -= existing.cells.size();
                memoryCache.remove(i);
                break;
            }
        }
        memoryCache.add(0, entry);
        cachedMemoryCells += entry.cells.size();
        while (memoryCache.size() > MAX_CACHED_FOOTPRINTS
                || (memoryCache.size() > 1 && cachedMemoryCells > MAX_CACHED_CELLS)) {
            CachedFootprint removed = memoryCache.remove(memoryCache.size() - 1);
            cachedMemoryCells -= removed.cells.size();
        }
    }

    private static void update(Minecraft mc, boolean force) {
        ItemStack brush = mc.player.getMainHandItem();
        if (pending) return;
        ItemStack draft = wallDraft;
        if (lock == null) {
            BlockHitResult hit = PaintService.targetHit(mc.player, ChalkClient.targetingRange());
            BlockPos point = hit == null ? null : hit.getBlockPos();
            Direction face = hit == null ? null : hit.getDirection();
            boolean moved = !Objects.equals(point, lastHit) || face != lastFace;
            if (moved) suppressHover = false;
            PaintSelection matched = findCachedRemembered(mc, hit, point, face);
            onRemembered = matched != null;
            if (corner == null && !onRemembered && hasAnyMemory && point != null && face != null
                    && !mc.player.isShiftKeyDown()) {
                boolean alreadyMissed = point.equals(queriedMissPos) && face == queriedMissFace;
                if (memoryQueryInFlight && mc.level.getGameTime() >= memoryQueryTimeout) {
                    memoryQueryInFlight = false;
                }
                if (!alreadyMissed && !memoryQueryInFlight) {
                    requestMemory(mc, hit);
                }
            }
            boolean reuse = onRemembered && !mc.player.isShiftKeyDown();
            if (!moved && !force && reuse == usingRemembered && mc.level.getGameTime() < refresh) return;
            if (suppressHover) hover = null;
            else if (reuse) hover = matched;
            else hover = PaintService.target(mc.player, corner, hit);
            usingRemembered = reuse;
            lastHit = point;
            lastFace = face;
        } else if (!force && draft == lastDraft && mc.level.getGameTime() < refresh
                && Compat.is_same_with_components(previewBrush, brush)
                && Compat.is_same_with_components(previewOffhand, mc.player.getOffhandItem())) {
            return;
        }
        lastDraft = draft;
        refresh = mc.level.getGameTime() + 4;
        ItemStack offhand = mc.player.getOffhandItem();
        PaintSelection selected = selection();
        var surface = selected == null ? null : selected.anchorState();
        ItemStack currentPalette = draft.isEmpty() ? PaintMaterials.palette(mc.player, brush, surface) : draft;
        BrushMix mix = draft.isEmpty() ? BrushMix.read(brush) : null;
        boolean groundMix = mix != null && mix.pattern() == BrushMix.Pattern.GROUND;
        PaintStyle nextStyle = mix == null ? PaintStyle.current(brush, currentPalette) : groundMix ? PaintStyle.GROUND : PaintStyle.TEXTURE;
        boolean observesGeometry = locked() && (groundMix || nextStyle.usesGeometry(lock.face()));
        boolean geometryCurrent = !observesGeometry
                || geometry != null && geometry.matches(mc.level, lock, nextStyle, nextStyle.reach(brush));
        if (locked() && !force && Compat.is_same_with_components(previewBrush, brush)
                && Compat.is_same_with_components(previewOffhand, offhand)
                && Compat.is_same_with_components(previewPalette, currentPalette) && geometryCurrent) {
            shortage = changes.isEmpty() ? null : PaintService.shortage(mc.player, changes);
            return;
        }
        if (locked()) {
            previewBrush = brush.copy();
            previewOffhand = offhand.copy();
        }
        previewPalette = currentPalette.copy();
        style = nextStyle;
        boolean simple = style.simple(brush);
        material = PaintMaterials.resolve(mc.player, brush, surface);
        automatic = draft.isEmpty() && PaintService.automatic(mc.player, brush, selected);
        palette = !simple && !currentPalette.isEmpty();
        automaticName = !simple && selected != null && automatic
                ? net.nicguzzo.wands.paint.Pigments.paletteName(selected.anchorState(), selected.face(), style) : "";
        if (!observesGeometry) geometry = null;
        else if (!geometryCurrent) {
            geometry = ArchitecturalEffects.analyze(mc.level, selected, style, style.reach(brush));
        }
        var preview = PaintService.preview(mc.player, lock, geometry, draft, brush);
        previewMix = preview.mix();
        changes = preview.changes();
        PaintTerrain.update(changes, lock);
        shortage = changes.isEmpty() ? null : PaintService.shortage(mc.player, changes);
    }

    public static void receive(CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (!equipped(mc) || level != mc.level || slot != slot(mc)) return;
        if (data.contains(PaintService.MEMORY_SYNC_KEY)) {
            if (!Compat.getString(data, PaintService.MEMORY_DIMENSION_KEY).orElse("")
                    .equals(net.nicguzzo.wands.chalk.ChalkService.dimension(mc.level))) return;
            int version = Compat.getInt(data, PaintService.MEMORY_VERSION_KEY).orElse(0);
            if (version < memoryVersion) return;
            var memory = MEMORY_SYNC.receive(data);
            if (memory != null) {
                boolean hasAny = Compat.getBoolean(data, PaintService.MEMORY_ANY_KEY).orElse(memory.lock() != null);
                if (version > memoryVersion) {
                    memoryVersion = version;
                    memoryCache.clear();
                    cachedMemoryCells = 0;
                    queriedMissPos = null;
                    queriedMissFace = null;
                }
                hasAnyMemory = hasAny;
                memoryQueryInFlight = false;
                PaintSelection fp = memory.lock();
                if (fp != null && !fp.cells().isEmpty()) {
                    cacheRemembered(fp);
                    if (pendingQueryPos != null && pendingQueryPos.equals(queriedMissPos)
                            && pendingQueryFace == queriedMissFace) {
                        queriedMissPos = null;
                        queriedMissFace = null;
                    }
                } else {
                    queriedMissPos = pendingQueryPos;
                    queriedMissFace = pendingQueryFace;
                }
                pendingQueryPos = null;
                pendingQueryFace = null;
                refresh = 0;
            }
            return;
        }
        var update = SELECTION_SYNC.receive(data);
        if (update == null) return;
        corner = update.corner();
        lock = update.lock();
        wallDraft = lock == null ? ItemStack.EMPTY : Compat.getCompound(data, PaintService.DRAFT_KEY)
                .flatMap(tag -> Compat.ItemStack_read(tag, mc.level)).orElse(ItemStack.EMPTY);
        pending = false;
        update(mc, true);
        if (openAfterSelection) {
            openAfterSelection = false;
            if (locked()) openSidebar(mc);
            else if (corner != null) Compat.displayClientMessage(mc.player, Compat.translatable("paint.wands.opposite"), true);
        }
    }

    public static boolean use(Minecraft mc) {
        if (!equipped(mc)) return false;
        if (level != mc.level || slot != slot(mc) || Compat.is_creative(mc.player) != lastCreative) tick(mc);
        if (!locked() && !onRemembered && mc.player.isShiftKeyDown() && mc.hitResult instanceof BlockHitResult hit
                && net.nicguzzo.wands.compat.RefinedStorage.bind(new net.minecraft.world.item.context.UseOnContext(
                        mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit))) return false;
        if (!wallDraft.isEmpty() || pending || (used && mc.options.keyUse.isDown())) return true;
        used = mc.options.keyUse.isDown();
        if (suppressHover) refresh = 0;
        suppressHover = false;
        if (!locked()) update(mc, false);
        if (locked()) {
            pending = true;
            ChalkClient.sendAim(mc.player, WandKeys.PAINT_CONFIRM, false, false);
        } else if (corner != null || mc.player.isShiftKeyDown()) {
            if (selection() != null) {
                pending = true;
                ChalkClient.sendAim(mc.player, WandKeys.PAINT_SELECT, false, false);
            }
        } else if (selection() != null || PaintService.targetHit(mc.player, ChalkClient.targetingRange()) != null) {
            pending = true;
            ChalkClient.sendAim(mc.player, WandKeys.PAINT_RECALL, false, false);
        }
        return true;
    }

    private static void send(WandKeys action) { ClientNetworking.SendKbPacket(action.ordinal(), false, false); }

    public static boolean scroll(Minecraft mc, double amount) {
        if (!equipped(mc) || amount == 0) return false;
        boolean mix = BrushMix.read(mc.player.getMainHandItem()) != null;
        if (!mix && Compat.hasAltDown()) {
            if (Compat.hasShiftDown()) {
                send(amount > 0 ? WandKeys.PAINT_ADVANCED_NEXT : WandKeys.PAINT_ADVANCED_PREVIOUS);
            } else {
                send(amount > 0 ? WandKeys.PAINT_DISTRIBUTION : WandKeys.PAINT_DISTRIBUTION_PREVIOUS);
            }
            return true;
        }
        if (!locked()) return false;
        ItemStack brush = mc.player.getMainHandItem();
        PaintStyle current = style;
        boolean shiftAction = !mix && !current.simple(brush) && current.hasStrength() && Compat.hasShiftDown();
        WandKeys adjustment = shiftAction
                ? (amount > 0 ? WandKeys.PAINT_STRENGTH_UP : WandKeys.PAINT_STRENGTH_DOWN)
                : (amount > 0 ? WandKeys.PAINT_INTENSITY_UP : WandKeys.PAINT_INTENSITY_DOWN);
        PaintService.adjust(mc.player, brush, adjustment, lock);
        update(mc, true);
        send(adjustment);
        return true;
    }

    public static boolean sample(Minecraft mc) {
        if (!equipped(mc)) return false;
        if (pending || sidebar != null) return true;
        BlockHitResult hit = PaintService.targetHit(mc.player, ChalkClient.targetingRange());
        if (hit == null) return true;
        if (locked()) {
            pending = true;
            ChalkClient.sendAim(mc.player, WandKeys.PAINT_ADD, false, false);
            return true;
        }
        sample = mc.level.getBlockState(hit.getBlockPos());
        openSidebar(mc);
        return true;
    }

    public static boolean key(Minecraft mc, WandKeys key) {
        if (!equipped(mc)) return false;
        switch (key) {
            case MODE, CLEAR -> {
                SELECTION_SYNC.reset();
                corner = lock = hover = null;
                wallDraft = ItemStack.EMPTY;
                changes = Map.of();
                PaintTerrain.update(changes, lock);
                shortage = null;
                suppressHover = key == WandKeys.CLEAR;
                if (key == WandKeys.CLEAR) send(WandKeys.PAINT_CANCEL);
                else send(Compat.hasShiftDown() ? WandKeys.PAINT_MATCH : WandKeys.PAINT_MODE);
            }
            case PALETTE_MENU -> {
                if (Compat.hasShiftDown()) ChalkClient.sendAim(mc.player, key, true, false);
                else {
                    sample = null;
                    openSidebar(mc);
                }
            }
            case UNDO -> ClientNetworking.SendKbPacket(key.ordinal(), Compat.hasShiftDown(), Compat.hasAltDown());
            case MENU, CYCLE_PALETTE, PALETTE_MODE -> send(key);
            default -> {}
        }
        return true;
    }

    public static boolean hud(GuiGraphicsExtractor gui) {
        Minecraft mc = Minecraft.getInstance();
        if (!equipped(mc)) return false;
        if (sidebar != null) return true;
        if (WandsMod.config.hud_mode == HudMode.OFF) return true;
        ItemStack brush = mc.player.getMainHandItem();
        if (wallDraft.isEmpty() && BrushMix.read(brush) != null) {
            controls(gui, mc, locked() ? "apply_mix" : corner != null ? "opposite" : "select");
            if (shortage != null) draw(gui, mc, shortage, mc.getWindow().getGuiScaledHeight() - 71, WARNING);
            return true;
        }
        if (material == null) update(mc, true);
        if (material == null) return true;
        boolean rectangle = PaintService.rectangle(brush);
        int y = mc.getWindow().getGuiScaledHeight() - 71;
        if (locked() && !wallDraft.isEmpty()) {
            controls(gui, mc, lockedAction(brush));
            return true;
        }
        if (style.simple(brush)) {
            simpleHud(gui, mc, brush, rectangle, y);
            return true;
        }
        String hint = locked() ? lockedAction(brush)
                : onRemembered ? "reuse" : corner != null ? "opposite" : rectangle ? "corner" : "select";
        controls(gui, mc, hint);
        if (shortage != null) { y -= 11; draw(gui, mc, shortage, y, WARNING); }
        if (material.isEmpty() && automaticName.isEmpty()) {
            y -= 11;
            draw(gui, mc, Compat.translatable(automatic ? "paint.wands.pigment.aim" : "paint.wands.choose"), y, TEXT);
        }
        if (style == PaintStyle.ORGANIC_BLEND || !material.isEmpty() || !automaticName.isEmpty()) {
            y -= 11;
            Component settings;
            if (style == PaintStyle.ORGANIC_BLEND) {
                settings = Compat.translatable("paint.wands.organic_blend", style.patchSize(brush), style.blendStrength(brush));
            } else if (style.architectural()) {
                String key = style.name().toLowerCase(Locale.ROOT);
                settings = Compat.translatable("paint.wands." + key, style.reach(brush), style.strength(brush));
            } else if (!automaticName.isEmpty()) {
                settings = Compat.translatable("paint.wands.material", automaticName, material.distribution().label(), PaintService.intensity(brush));
            } else settings = palette ? Compat.translatable("paint.wands.material", material.name(),
                    net.nicguzzo.wands.items.PaletteItem.getMode(previewPalette).label(), PaintService.intensity(brush))
                    : Compat.translatable("paint.wands.intensity", PaintService.intensity(brush));
            draw(gui, mc, settings, y, TEXT);
        }
        Component mode = Compat.translatable(rectangle ? "paint.wands.rectangle" : "paint.wands.surface");
        Component title = Compat.translatable("paint.wands.heading", mode);
        PaintSelection selected = selection();
        if (selected != null) {
            if (rectangle) {
                BlockPos a = selected.anchor(), b = selected.end();
                Direction.Axis normal = selected.face().getAxis();
                int width = 1 + Math.abs(normal == Direction.Axis.X ? a.getZ() - b.getZ() : a.getX() - b.getX());
                int height = 1 + Math.abs(normal == Direction.Axis.Y ? a.getZ() - b.getZ() : a.getY() - b.getY());
                title = Compat.translatable("paint.wands.dimensions", mode, width, height);
            }
            ItemStack source = previewPalette;
            boolean savedGradient = style == PaintStyle.GRADIENT && source.getItem() instanceof net.nicguzzo.wands.items.PaletteItem
                    && !material.entries().isEmpty();
            if (savedGradient) {
                y -= 11;
                draw(gui, mc, PaintMaterials.gradientCaption(source, material.entries(), selected.face()), y, TEXT);
            }
            if (!savedGradient && style.requiresWall() && selected.face().getAxis() == Direction.Axis.Y) {
                y -= 11;
                draw(gui, mc, Compat.translatable(style.architectural() ? "paint.wands.effect_wall" : "paint.wands.gradient_wall"), y, WARNING);
            } else if (selected.capped()) {
                y -= 11;
                draw(gui, mc, Compat.translatable("paint.wands.limit"), y, WARNING);
            }
        }
        if (PaintService.matchPalette(brush)) {
            y -= 11;
            draw(gui, mc, Compat.translatable("paint.wands.match"), y, TEXT);
        }
        draw(gui, mc, title, y - 11, 0xFFFFFFFF);
        return true;
    }

    public record HudSnapshot(List<String> center, List<String> controls) {}

    private record SimpleHudLine(Component text, int yOffset, int color) {}

    private record SimpleHudPlan(List<SimpleHudLine> center, String action) {}

    public static HudSnapshot hudSnapshot(Minecraft mc) {
        if (!equipped(mc) || WandsMod.config.hud_mode == HudMode.OFF) return new HudSnapshot(List.of(), List.of());
        ItemStack brush = mc.player.getMainHandItem();
        if (material == null) update(mc, true);
        if (material == null) return new HudSnapshot(List.of(), List.of());
        if (locked() && !wallDraft.isEmpty()) {
            return new HudSnapshot(List.of(), controlLabels(controlRows(mc, lockedAction(brush))));
        }
        if (style.simple(brush)) {
            SimpleHudPlan plan = planSimpleHud(brush, PaintService.rectangle(brush));
            List<String> center = plan.center().stream().map(line -> line.text().getString()).toList();
            return new HudSnapshot(center, controlLabels(controlRows(mc, plan.action())));
        }
        String hint = locked() ? lockedAction(brush)
                : onRemembered ? "reuse" : corner != null ? "opposite" : PaintService.rectangle(brush) ? "corner" : "select";
        return new HudSnapshot(List.of(), controlLabels(controlRows(mc, hint)));
    }

    private static String lockedAction(ItemStack brush) {
        if (style.simple(brush)) return style == PaintStyle.GROUND ? "apply_ground" : "apply_amount";
        if (style == PaintStyle.ORGANIC_BLEND) return "apply_blend";
        return style.architectural() ? "apply_effect" : "apply";
    }

    private static List<String> controlLabels(List<WandsModClient.HudHint> rows) {
        return rows.stream().map(WandsModClient.HudHint::label).toList();
    }

    private static SimpleHudPlan planSimpleHud(ItemStack brush, boolean rectangle) {
        String mode = style.name().toLowerCase(Locale.ROOT);
        Component name = Compat.translatable("paint.wands.mode." + mode);
        PaintSelection selected = selection();
        boolean ground = style == PaintStyle.GROUND;
        boolean texture = style == PaintStyle.TEXTURE;
        List<SimpleHudLine> lines = new ArrayList<>();
        if (!texture) {
            Component amount = Compat.translatable("paint.wands.amount", name, style.amount(brush, selected));
            lines.add(new SimpleHudLine(amount, -11, 0xFFFFFFFF));
        }
        String warning = null;
        String hint;
        if (!locked() && onRemembered) {
            hint = "reuse";
        } else if (selected != null && style.requiresWall() && selected.face().getAxis() == Direction.Axis.Y) {
            warning = "effect_wall";
            hint = null;
        } else if (!ground && material.isEmpty() && !automatic) {
            hint = "choose";
        } else if (selected == null && corner == null) {
            hint = style.requiresWall() ? "effect_wall" : null;
        } else if (style.architectural() && geometry != null && !geometry.hasInfluence()) {
            warning = "no_feature." + mode;
            hint = null;
        } else {
            if (selected != null && selected.capped()) warning = "limit";
            if (locked()) hint = ground ? "apply_ground" : "apply_amount";
            else hint = corner != null ? "opposite" : rectangle ? "corner" : "select";
        }
        boolean centeredHint = "choose".equals(hint) || "effect_wall".equals(hint);
        if (centeredHint) {
            lines.add(new SimpleHudLine(Compat.translatable("paint.wands." + hint), 0, TEXT));
        }
        int warningOffset = texture ? (centeredHint ? -11 : 0) : (hint == null ? 0 : -22);
        if (warning != null) {
            lines.add(new SimpleHudLine(Compat.translatable("paint.wands." + warning), warningOffset, WARNING));
        }
        if (shortage != null) {
            int shortageOffset = warning != null ? warningOffset - 11 : (texture ? (centeredHint ? -11 : 0) : -22);
            lines.add(new SimpleHudLine(shortage, shortageOffset, WARNING));
        }
        return new SimpleHudPlan(lines, centeredHint ? null : hint);
    }

    private static void simpleHud(GuiGraphicsExtractor gui, Minecraft mc, ItemStack brush, boolean rectangle, int y) {
        SimpleHudPlan plan = planSimpleHud(brush, rectangle);
        for (SimpleHudLine line : plan.center()) draw(gui, mc, line.text(), y + line.yOffset(), line.color());
        controls(gui, mc, plan.action());
    }

    private static List<WandsModClient.HudHint> controlRows(Minecraft mc, String action) {
        List<WandsModClient.HudHint> rows = new ArrayList<>();
        if (action != null) {
            switch (action) {
                case "apply_mix" -> {
                    rows.add(control("intensity", Compat.translatable("paint.wands.controls.scroll").getString()
                            + " " + PaintStyle.TEXTURE.amount(mc.player.getMainHandItem(), lock) + "%"));
                    rows.add(mouseControl("paint", mc.options.keyUse, "", ""));
                }
                case "apply_amount", "apply_ground", "apply_blend", "apply_effect", "apply" -> {
                    boolean blend = action.equals("apply_blend");
                    boolean effect = action.equals("apply_effect");
                    String adjustment = blend ? "size" : effect ? "reach" : action.equals("apply") ? "intensity" : "amount";
                    String scroll = Compat.translatable("paint.wands.controls.scroll").getString();
                    String label = Compat.translatable("paint.wands.controls." + adjustment).getString();
                    if (action.equals("apply_amount") && style == PaintStyle.TEXTURE) {
                        label += " " + style.amount(mc.player.getMainHandItem(), selection()) + "%";
                    }
                    rows.add(new WandsModClient.HudHint(label, scroll, null, ""));
                    if (blend || effect) rows.add(control(blend ? "blend" : "strength", "Shift+" + scroll));
                    if (wallDraft.isEmpty()) {
                        rows.add(mouseControl(action.equals("apply_ground") ? "weather" : "paint", mc.options.keyUse, "", ""));
                    }
                }
                case "reuse" -> {
                    rows.add(mouseControl("reuse", mc.options.keyUse, "", ""));
                    rows.add(mouseControl("find", mc.options.keyUse, "Shift+", ""));
                }
                default -> rows.add(mouseControl(action, mc.options.keyUse, "", ""));
            }
        }
        rows.add(control("looks", WandsModClient.getKeyName(WandKeys.PALETTE_MENU)));
        rows.add(mouseControl(locked() ? "add_surface" : "sample", mc.options.keyPickItem, "", ""));
        rows.add(control("palette", "Shift+" + WandsModClient.getKeyName(WandKeys.PALETTE_MENU)));
        if (locked() || corner != null) rows.add(new WandsModClient.HudHint(Compat.translatable("wands.hud.clear").getString(),
                WandsModClient.getKeyName(WandKeys.CLEAR), null, ""));
        return rows;
    }

    private static void controls(GuiGraphicsExtractor gui, Minecraft mc, String action) {
        List<WandsModClient.HudHint> rows = controlRows(mc, action);
        int width = 0;
        for (var row : rows) width = Math.max(width, row.width(mc.font));
        var layout = WandsModClient.hudLayout(mc.font, mc.getWindow().getGuiScaledWidth(),
                mc.getWindow().getGuiScaledHeight(), width, rows.size(), 0);
        int y = layout.y();
        for (var row : rows) {
            row.draw(gui, mc.font, layout.x(), y);
            y += layout.lineSpacing();
        }
    }

    private static WandsModClient.HudHint control(String action, String key) {
        return new WandsModClient.HudHint(Compat.translatable("paint.wands.controls." + action).getString(), key, null, "");
    }

    private static WandsModClient.HudHint mouseControl(String action, KeyMapping binding, String prefix, String suffix) {
        var key = ((KeyMappingAccessor) binding).wands_getKey();
        RcId icon = switch (key.getName()) {
            case "key.mouse.right" -> ModeInstructionOverlay.RIGHT_CLICK_TEX;
            case "key.mouse.middle" -> ModeInstructionOverlay.MIDDLE_CLICK_TEX;
            default -> null;
        };
        if (icon == null) prefix += binding.getTranslatedKeyMessage().getString();
        return new WandsModClient.HudHint(Compat.translatable("paint.wands.controls." + action).getString(), prefix, icon, suffix);
    }

    private static void draw(GuiGraphicsExtractor gui, Minecraft mc, Component line, int y, int color) {
        gui.text(mc.font, line, (mc.getWindow().getGuiScaledWidth() - mc.font.width(line)) / 2, y, color, true);
    }
}
