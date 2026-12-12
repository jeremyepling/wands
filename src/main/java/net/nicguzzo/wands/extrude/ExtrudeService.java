package net.nicguzzo.wands.extrude;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.nicguzzo.wands.WandsMod.WandKeys;
import net.nicguzzo.wands.chalk.ChalkLayout;
import net.nicguzzo.wands.chalk.ChalkService;
import net.nicguzzo.wands.chalk.ChalkTargeting;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.WandItem;
import net.nicguzzo.wands.networking.Networking;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.utils.WandUtils;
import net.nicguzzo.wands.wand.PlayerWand;
import net.nicguzzo.wands.wand.Wand;
import net.nicguzzo.wands.wand.WandProps;

import java.util.ArrayList;
import java.util.List;

public final class ExtrudeService {
    public static final String SYNC_KEY = "ExtrudeSelection";
    private static final String HEIGHT = "Height";

    public record Lock(Level level, ItemStack stack, ExtrudeSelection selection,
                       List<ChalkLayout.Drawing> sources, WandProps.Mode mode, WandProps.Action action) {
        public static Lock create(Level level, ItemStack stack, ExtrudeSelection selection,
                                  ChalkLayout layout, WandProps.Mode mode, WandProps.Action action) {
            List<ChalkLayout.Drawing> snapshot = new ArrayList<>(selection.edgeCount());
            for (ExtrudeSelection.EdgeRef ref : selection.edges()) {
                snapshot.add(layout.drawings().get(ref.drawing()));
            }
            return new Lock(level, stack, selection, List.copyOf(snapshot), mode, action);
        }

        public boolean matches(ChalkLayout layout) {
            if (selection.resolve(layout) == null) return false;
            List<ExtrudeSelection.EdgeRef> refs = selection.edges();
            if (refs.size() != sources.size()) return false;
            for (int i = 0; i < refs.size(); i++) {
                int di = refs.get(i).drawing();
                if (di < 0 || di >= layout.drawings().size() || layout.drawings().get(di) != sources.get(i)) {
                    return false;
                }
            }
            return true;
        }
    }

    private ExtrudeService() {}

    public static boolean isExtrude(ItemStack stack) {
        return stack.getItem() instanceof WandItem && WandProps.getMode(stack) == WandProps.Mode.EXTRUDE;
    }

    public static boolean canExtrude(ItemStack stack) {
        return stack.getItem() instanceof WandItem && !PaintService.isBrush(stack)
                && (!isExtrude(stack) || WandProps.getAction(stack) == WandProps.Action.PLACE);
    }

    public static ChalkTargeting.BuildTarget target(Level level, Player player,
                                                   Wand wand, ChalkLayout layout, double range) {
        ItemStack stack = player.getMainHandItem();
        if (!canExtrude(stack) || layout.drawings().isEmpty()) return null;
        if (isExtrude(stack)) return ChalkTargeting.extrudeTarget(level, player, layout, range);
        if (wand == null || wand.pin.isActive() || wand.getP1() != null || player.isShiftKeyDown()) return null;
        return ChalkTargeting.markedBlock(level, player, layout, range);
    }

    public static void handle(ServerPlayer player, WandKeys command) {
        Wand wand = PlayerWand.get(player);
        if (wand == null) return;
        ItemStack stack = player.getMainHandItem();
        Lock lock = wand.extrusion;
        if (!player.isAlive() || player.isSpectator() || !canExtrude(stack)) {
            cancel(player, wand);
            return;
        }

        Level level = Compat.player_level(player);
        ChalkLayout layout = ChalkService.layout(player);
        if (lock != null && (!sameTool(player, lock) || !lock.matches(layout))) {
            wand.extrusion = null;
            lock = null;
        }

        switch (command) {
            case EXTRUDE_LOCK, EXTRUDE_LOCK_CONNECTED -> {
                if (lock == null) {
                    var target = target(level, player, wand, layout, ChalkService.range());
                    boolean connected = command == WandKeys.EXTRUDE_LOCK_CONNECTED;
                    ExtrudeSelection selection = ExtrudeSelection.from(layout, target, connected);
                    if (selection != null) {
                        wand.extrusion = Lock.create(level, stack, selection, layout,
                                WandProps.getMode(stack), WandProps.getAction(stack));
                    }
                }
            }
            case EXTRUDE_HEIGHT_UP, EXTRUDE_HEIGHT_DOWN -> {
                if (lock != null) {
                    WandProps.setVal(stack, WandProps.Value.EXTRUDE_HEIGHT,
                            height(stack) + (command == WandKeys.EXTRUDE_HEIGHT_UP ? 1 : -1));
                    player.inventoryMenu.broadcastChanges();
                }
            }
            case EXTRUDE_CONFIRM -> {
                wand.extrusion = null;
                if (lock != null) {
                    if (WandUtils.isChunkLoaded(level, lock.selection().anchor())) {
                        wand.doExtrude(player, level, stack, (WandItem) stack.getItem(), lock.selection(), height(stack));
                    } else {
                        Compat.displayClientMessage(player, Compat.translatable("wands.message.unloaded_chunks"), true);
                    }
                }
            }
            case EXTRUDE_CANCEL -> wand.extrusion = null;
            default -> { return; }
        }
        sync(player, wand);
    }

    public static void cancelIfChanged(ServerPlayer player) {
        Wand wand = PlayerWand.get(player);
        if (wand != null && wand.extrusion != null
                && (!player.isAlive() || player.isSpectator() || !sameTool(player, wand.extrusion))) {
            cancel(player, wand);
        }
    }

    private static boolean sameTool(ServerPlayer player, Lock lock) {
        ItemStack held = player.getMainHandItem();
        return held == lock.stack() && Compat.player_level(player) == lock.level() && WandProps.getMode(held) == lock.mode() && WandProps.getAction(held) == lock.action();
    }

    private static void cancel(ServerPlayer player, Wand wand) {
        if (wand.extrusion != null) {
            wand.extrusion = null;
            sync(player, wand);
        }
    }

    public static int height(ItemStack stack) {
        return WandProps.getVal(stack, WandProps.Value.EXTRUDE_HEIGHT);
    }

    private static void sync(ServerPlayer player, Wand wand) {
        CompoundTag packet = new CompoundTag();
        packet.putIntArray(SYNC_KEY, wand.extrusion == null ? new int[0] : wand.extrusion.selection().encode());
        packet.putInt(HEIGHT, height(player.getMainHandItem()));
        Networking.SendPlayerData(player, packet);
    }

    public static ExtrudeSelection readSelection(CompoundTag packet) {
        return packet.get(SYNC_KEY) instanceof IntArrayTag selection
                ? ExtrudeSelection.decode(selection.getAsIntArray()) : null;
    }

    public static int readHeight(CompoundTag packet) {
        return Compat.getInt(packet, HEIGHT).orElse(WandProps.Value.EXTRUDE_HEIGHT.def);
    }
}
