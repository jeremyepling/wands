package net.nicguzzo.wands.chalk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.server.level.ServerPlayer;
//?if <1.21.1 {
/*import net.minecraft.world.InteractionHand;
*///?}
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.ChalkItem;
import net.nicguzzo.wands.items.WandItem;
import net.nicguzzo.wands.networking.Networking;
import net.nicguzzo.wands.wand.PlayerWand;
import net.nicguzzo.wands.wand.Wand;
import net.nicguzzo.wands.wand.WandProps;

/** Server authority for private, dimension-scoped chalk and its wand actions. */
public final class ChalkService {
    public static final int DEFAULT_RANGE = 40;
    public static final int MAX_RANGE = 128;
    public static final int MAX_WALL_HEIGHT = 16;
    public static final String DATA_KEY = "ChalkDrawings";
    public static final String SYNC_KEY = "ChalkGuideUpdate";
    public static final String RANGE_KEY = "ChalkRange";
    private static final int MAX_DIMENSIONS = 24;

    private ChalkService() {}

    public static int range() {
        return Math.max(1, Math.min(MAX_RANGE, WandsMod.config.chalk_reach));
    }

    public static String dimension(Level level) {
        //?if >=1.21.11 {
        return level.dimension().identifier().toString();
        //?}else{
        /*return level.dimension().location().toString();
        *///?}
    }

    public static CompoundTag guides(CompoundTag playerData) {
        if (playerData != null && playerData.get(DATA_KEY) instanceof CompoundTag data) return data;
        return new CompoundTag();
    }

    public static ChalkLayout read(CompoundTag guides, String dimension) {
        if (guides.get(dimension) instanceof IntArrayTag points) return ChalkLayout.load(points.getAsIntArray());
        return new ChalkLayout();
    }

    public static ChalkLayout layout(ServerPlayer player) {
        Wand wand = PlayerWand.get(player);
        if (wand == null) return new ChalkLayout();
        String dimension = dimension(Compat.player_level(player));
        return wand.chalkLayouts.computeIfAbsent(dimension, key -> read(guides(wand.player_data), key));
    }

    public static void sync(ServerPlayer player, Wand wand) {
        CompoundTag packet = new CompoundTag();
        packet.putBoolean(SYNC_KEY, true);
        packet.put(DATA_KEY, guides(wand.player_data).copy());
        packet.putInt(RANGE_KEY, range());
        Networking.SendPlayerData(player, packet);
    }

    public static int readRange(CompoundTag packet) {
        //?if >=1.21.2 {
        int range = packet.getInt(RANGE_KEY).orElse(DEFAULT_RANGE);
        //?}else{
        /*int range = packet.contains(RANGE_KEY) ? packet.getInt(RANGE_KEY) : DEFAULT_RANGE;
        *///?}
        return Math.max(1, Math.min(MAX_RANGE, range));
    }

    public static void handle(ServerPlayer player, WandsMod.WandKeys key, boolean shift, boolean alt) {
        if (player.isSpectator() || !player.isAlive()) return;
        Wand wand = PlayerWand.get(player);
        if (wand == null) return;
        Level level = Compat.player_level(player);
        ItemStack held = player.getMainHandItem();
        if (held.getItem() instanceof WandItem item) {
            if (WandProps.getMode(held) == WandProps.Mode.EXTRUDE) return;
            if (key == WandsMod.WandKeys.CHALK_HEIGHT_UP) {
                wand.chalkHeight = Math.min(MAX_WALL_HEIGHT, wand.chalkHeight + 1);
            } else if (key == WandsMod.WandKeys.CHALK_HEIGHT_DOWN) {
                wand.chalkHeight = Math.max(1, wand.chalkHeight - 1);
            } else if (key == WandsMod.WandKeys.CHALK_BUILD && WandProps.getAction(held) == WandProps.Action.PLACE) {
                double range = ChalkTargeting.wandRange(player);
                ChalkTargeting.BuildTarget target = ChalkTargeting.buildTarget(level, player, layout(player), range);
                if (target != null) {
                    BlockHitResult hit = target.hit();
                    BlockPos anchor = hit.getBlockPos();
                    wand.doGuide(player, level, level.getBlockState(anchor), anchor, target.drawing().face(), hit.getLocation(),
                            held, item, target, wand.chalkHeight, range);
                    WandsMod.send_state(player, wand);
                }
            }
            return;
        }
        if (!(held.getItem() instanceof ChalkItem)) return;
        switch (key) {
            case CHALK_COLOR_NEXT, CHALK_COLOR_PREVIOUS -> {
                int step = key == WandsMod.WandKeys.CHALK_COLOR_NEXT ? 1 : -1;
                selectColor(player, held, ChalkItem.color(held).cycle(step));
                return;
            }
            case CHALK_COLOR_SAMPLE -> {
                ChalkLayout layout = layout(player);
                ChalkTargeting.Segment segment = pointedSegment(level, player, layout);
                if (segment != null) {
                    selectColor(player, held, layout.drawings().get(segment.drawing()).edgeColor(segment.edge()));
                }
                return;
            }
            default -> {}
        }

        String dimension = dimension(level);
        CompoundTag data = guides(wand.player_data);
        if (!data.contains(dimension) && data.size() >= MAX_DIMENSIONS) return;
        ChalkLayout layout = layout(player);
        boolean changed = switch (key) {
            case CHALK_DRAW -> shift ? layout.finish() : addPoint(level, player, layout, alt, ChalkItem.color(held));
            case CHALK_CLOSE_TOGETHER -> closeOutline(level, player, layout, alt, ChalkItem.color(held), true);
            case CHALK_CLOSE_SEPARATE -> closeOutline(level, player, layout, alt, ChalkItem.color(held), false);
            case CHALK_ERASE -> erase(level, player, layout, shift);
            case CLEAR -> layout.finish();
            case UNDO -> layout.undo();
            default -> false;
        };
        if (changed) {
            if (layout.drawings().isEmpty()) data.remove(dimension);
            else data.putIntArray(dimension, layout.save());
            wand.player_data.put(DATA_KEY, data);
            sync(player, wand);
        }
    }

    private static void selectColor(ServerPlayer player, ItemStack held, ChalkColor color) {
        ChalkItem.setColor(held, color);
        player.inventoryMenu.broadcastChanges();
    }

    private static boolean addPoint(Level level, ServerPlayer player, ChalkLayout layout, boolean free, ChalkColor color) {
        ChalkTargeting.Target target = ChalkTargeting.pick(level, player, layout, range(), free);
        if (target == null || !target.valid() || target.snap() == ChalkTargeting.Snap.CLOSE) return false;
        if (target.snap() == ChalkTargeting.Snap.RESUME) return layout.resume(target.drawing(), target.point());
        boolean stroke = layout.active() != null;
        boolean changed = layout.applyPoint(target.point(), color, target.face());
        if (changed && stroke && !Compat.is_creative(player)) {
            hurtChalk(player);
        }
        return changed;
    }

    private static boolean closeOutline(Level level, ServerPlayer player, ChalkLayout layout,
                                        boolean free, ChalkColor color, boolean extrudeTogether) {
        ChalkLayout.Drawing active = layout.active();
        if (active == null || active.points().size() < 3) return false;
        ChalkTargeting.Target target = ChalkTargeting.pick(level, player, layout, range(), free);
        if (target == null || !target.valid()
                || target.snap() != ChalkTargeting.Snap.CLOSE
                || target.drawing() != layout.activeIndex()
                || target.face() != active.face()
                || !target.point().equals(active.first())) {
            return false;
        }
        boolean changed = layout.applyPoint(target.point(), color, target.face(), extrudeTogether);
        if (changed && !Compat.is_creative(player)) {
            hurtChalk(player);
        }
        return changed;
    }

    private static void hurtChalk(ServerPlayer player) {
        //?if >=1.21.1 {
        player.getMainHandItem().hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
        //?}else{
        /*player.getMainHandItem().hurtAndBreak(1, player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        *///?}
    }

    private static ChalkTargeting.Segment pointedSegment(Level level, ServerPlayer player, ChalkLayout layout) {
        int range = range();
        return ChalkTargeting.segmentAt(level, player, layout, ChalkTargeting.clip(level, player, range), range, true);
    }

    private static boolean erase(Level level, ServerPlayer player, ChalkLayout layout, boolean wholeDrawing) {
        ChalkTargeting.Segment segment = pointedSegment(level, player, layout);
        return segment != null && (wholeDrawing ? layout.delete(segment.drawing())
                : layout.erase(segment.drawing(), segment.edge()));
    }
}
