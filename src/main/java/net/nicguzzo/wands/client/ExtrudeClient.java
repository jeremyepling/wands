package net.nicguzzo.wands.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.WandsMod.WandKeys;
import net.nicguzzo.wands.chalk.ChalkGeometry;
import net.nicguzzo.wands.chalk.ChalkLayout;
import net.nicguzzo.wands.chalk.ChalkTargeting;
import net.nicguzzo.wands.client.render.ClientRender;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.compat.LinkedMaterialStorage;
import net.nicguzzo.wands.extrude.ExtrudePreview;
import net.nicguzzo.wands.extrude.ExtrudeSelection;
import net.nicguzzo.wands.extrude.ExtrudeService;
import net.nicguzzo.wands.networking.ClientNetworking;
import net.nicguzzo.wands.wand.WandProps;

public final class ExtrudeClient {
    private enum Pending { NONE, LOCK, BUILD }

    private static ExtrudeSelection hover;
    private static ExtrudeSelection locked;
    private static ExtrudeSelection suppressedHover;
    private static Pending pending = Pending.NONE;
    private static Object boundLevel;
    private static Item boundItem;
    private static WandProps.Mode boundMode;
    private static WandProps.Action boundAction;
    private static int boundSlot = -1;
    private static int lockedHeight;
    private static int queuedWheelSteps;
    private static boolean used;

    private ExtrudeClient() {}

    public static boolean equipped(Minecraft client) {
        return holdingWand(client) && (ExtrudeService.isExtrude(client.player.getMainHandItem())
                || hover != null || locked != null || pending != Pending.NONE);
    }

    private static boolean holdingWand(Minecraft client) {
        return client.player != null && client.level != null && client.player.isAlive()
                && !client.player.isSpectator() && ExtrudeService.canExtrude(client.player.getMainHandItem());
    }

    private static int selectedSlot(Minecraft client) {
        //?if >=1.21.5 {
        return client.player.getInventory().getSelectedSlot();
        //?}else{
        /*return client.player.getInventory().selected;
        *///?}
    }

    private static boolean sameTool(Minecraft client) {
        return holdingWand(client) && WandProps.getMode(client.player.getMainHandItem()) == boundMode
                && WandProps.getAction(client.player.getMainHandItem()) == boundAction && boundLevel == client.level
                && client.player.getMainHandItem().getItem() == boundItem && selectedSlot(client) == boundSlot;
    }

    public static void tick(Minecraft client) {
        if (!client.options.keyUse.isDown()) used = false;
        if ((locked != null || pending != Pending.NONE) && !sameTool(client)) {
            cancel(client);
        }
        if (!holdingWand(client)) {
            hover = null;
            suppressedHover = null;
        }
    }

    public static boolean use(Minecraft client) {
        if (!holdingWand(client)) return false;
        if (used && client.options.keyUse.isDown()) return true;
        if (locked == null && pending == Pending.NONE) {
            suppressedHover = null;
            updateFrame(client);
        }
        if (!equipped(client)) return false;
        used = client.options.keyUse.isDown();
        if (pending != Pending.NONE && !sameTool(client)) cancel(client);
        if (locked != null && !sameTool(client)) cancel(client);
        if (pending != Pending.NONE) return true;

        if (locked != null) {
            pending = Pending.BUILD;
            ClientNetworking.SendKbPacket(WandKeys.EXTRUDE_CONFIRM.ordinal(), false, false);
        } else if (hover != null) {
            pending = Pending.LOCK;
            boundLevel = client.level;
            boundItem = client.player.getMainHandItem().getItem();
            boundSlot = selectedSlot(client);
            boundMode = WandProps.getMode(client.player.getMainHandItem());
            boundAction = WandProps.getAction(client.player.getMainHandItem());
            ChalkClient.sendAim(client.player, WandKeys.EXTRUDE_LOCK, false, false);
        }
        return true;
    }

    public static boolean scroll(Minecraft client, double amount) {
        if (amount == 0 || !isLocked() || !sameTool(client)) return false;
        if (pending == Pending.BUILD) return true;
        int next = Math.max(WandProps.Value.EXTRUDE_HEIGHT.min,
                Math.min(WandProps.Value.EXTRUDE_HEIGHT.max, lockedHeight + (amount > 0 ? 1 : -1)));
        if (next != lockedHeight) {
            lockedHeight = next;
            queuedWheelSteps++;
            var key = amount > 0 ? WandKeys.EXTRUDE_HEIGHT_UP : WandKeys.EXTRUDE_HEIGHT_DOWN;
            ClientNetworking.SendKbPacket(key.ordinal(), false, false);
            ClientRender.wand.force_render = true;
        }
        return true;
    }

    public static boolean key(Minecraft client, WandKeys key) {
        if (!equipped(client) || key != WandKeys.CLEAR) return false;
        suppressedHover = selection();
        cancel(client);
        return true;
    }

    private static void cancel(Minecraft client) {
        if ((locked != null || pending != Pending.NONE) && client.getConnection() != null) {
            ClientNetworking.SendKbPacket(WandKeys.EXTRUDE_CANCEL.ordinal(), false, false);
        }
        clear();
    }

    private static void clear() {
        locked = null;
        hover = null;
        boundLevel = null;
        boundItem = null;
        boundSlot = -1;
        queuedWheelSteps = 0;
        pending = Pending.NONE;
    }

    public static void receive(CompoundTag packet) {
        Minecraft client = Minecraft.getInstance();
        ExtrudeSelection accepted = ExtrudeService.readSelection(packet);
        if (!sameTool(client) || accepted == null) {
            clear();
        } else if (pending == Pending.LOCK || locked != null) {
            locked = accepted;
            if (pending == Pending.LOCK) pending = Pending.NONE;
            if (queuedWheelSteps > 0) queuedWheelSteps--;
            if (queuedWheelSteps == 0) lockedHeight = ExtrudeService.readHeight(packet);
        }
        ClientRender.wand.force_render = true;
    }

    public static void updateFrame(Minecraft client) {
        hover = null;
        if (!holdingWand(client) || client.options.getCameraType() != CameraType.FIRST_PERSON) return;
        if (locked != null && !sameTool(client)) return;
        if (locked == null) {
            ChalkLayout layout = ChalkClient.layout(client.level);
            if (!ExtrudeService.isExtrude(client.player.getMainHandItem()) && Compat.hasControlDown()) return;
            hover = ExtrudeSelection.from(layout, ExtrudeService.target(client.level, client.player,
                    ClientRender.wand, layout, ChalkClient.targetingRange()));
            if (hover != null && hover.sameEdge(suppressedHover)) hover = null;
            else suppressedHover = null;
        }
    }

    public static ExtrudeSelection selection() {
        return locked != null && sameTool(Minecraft.getInstance()) ? locked : hover;
    }

    public static boolean isLocked() {
        return locked != null;
    }

    public static int height(Minecraft client) {
        if (locked != null && sameTool(client)) return lockedHeight;
        ItemStack stack = client.player == null ? ItemStack.EMPTY : client.player.getMainHandItem();
        return ExtrudeService.canExtrude(stack) ? ExtrudeService.height(stack) : WandProps.Value.EXTRUDE_HEIGHT.def;
    }

    public static ChalkTargeting.Segment highlightedSegment(ChalkLayout layout) {
        ExtrudeSelection selected = selection();
        return equipped(Minecraft.getInstance()) && selected != null && selected.resolve(layout) != null
                ? new ChalkTargeting.Segment(selected.drawing(), selected.edge()) : null;
    }

    public static boolean highlightRaised() {
        ExtrudeSelection selected = selection();
        if (selected == null) return false;
        Direction face = selected.face();
        int step = face.getAxisDirection().getStep();
        return (ChalkGeometry.w(selected.anchor(), face) - ChalkGeometry.w(selected.from(), face)) * step >= 0;
    }

    public static boolean hud(GuiGraphicsExtractor gui) {
        Minecraft client = Minecraft.getInstance();
        if (!equipped(client) || client.options.getCameraType() != CameraType.FIRST_PERSON) return false;
        ExtrudeSelection selected = selection();
        // Keep the last row above the vanilla item-name toast when switching to the wand.
        int y = client.getWindow().getGuiScaledHeight() - 71;
        if (selected == null) {
            draw(gui, client, Compat.translatable("extrude.wands.aim"), y, 0xFFFFF1D9);
            return true;
        }

        boolean locked = isLocked();
        boolean up = selected.face() == Direction.UP;
        String actionKey = locked
                ? (up ? "extrude.wands.build" : "extrude.wands.build_outward")
                : selected.whole() ? "extrude.wands.lock_outline"
                : (up ? "extrude.wands.lock" : "extrude.wands.lock_outward");
        draw(gui, client, Compat.translatable(actionKey),
                y, locked ? 0xFFD7FFE9 : 0xFFF0E5D2);
        ExtrudePreview preview = ClientRender.wand.extrudePreview;
        if (preview.deferred() > 0 || !preview.obstructed().isEmpty()) {
            MutableComponent status = Compat.literal("");
            if (!preview.obstructed().isEmpty()) status.append(Compat.translatable("extrude.wands.obstructed", preview.obstructed().size()));
            if (preview.deferred() > 0) appendStatus(status, Compat.translatable("extrude.wands.deferred", preview.deferred()));
            y -= 11;
            draw(gui, client, status, y, 0xFFFFB597);
        }
        Component shortage = materialShortage(client, preview);
        if (shortage != null) {
            y -= 11;
            draw(gui, client, shortage, y, 0xFFFFB597);
        }
        draw(gui, client, Compat.translatable("extrude.wands.dimensions", selected.length(), height(client)),
                y - 11, 0xFFFFFFFF);
        return true;
    }

    private static Component materialShortage(Minecraft client, ExtrudePreview preview) {
        if (Compat.is_creative(client.player)) return null;
        MutableComponent text = Compat.literal("");
        int shortages = 0;
        for (ExtrudePreview.Material material : preview.materials()) {
            long missing = material.needed() - material.carried();
            if (missing <= 0) continue;
            // A source the client cannot count may cover the deficit. Confirmation checks it on the server.
            if (shortages == 0 && LinkedMaterialStorage.maySupplyAdditionalMaterials(
                    client.player, client.player.getMainHandItem())) return null;
            if (++shortages <= 2) {
                appendStatus(text, Compat.translatable("extrude.wands.material_shortage",
                        missing, Compat.translatable(material.item().getDescriptionId())));
            }
        }
        if (shortages > 2) appendStatus(text, Compat.translatable("extrude.wands.other_materials", shortages - 2));
        return shortages == 0 ? null : text;
    }

    private static void appendStatus(MutableComponent text, Component next) {
        if (!text.getString().isEmpty()) text.append("  ·  ");
        text.append(next);
    }

    private static void draw(GuiGraphicsExtractor gui, Minecraft client, Component text, int y, int color) {
        int x = (client.getWindow().getGuiScaledWidth() - client.font.width(text)) / 2;
        gui.text(client.font, text, x, y, color, true);
    }
}
