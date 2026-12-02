package net.nicguzzo.wands.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.WandsMod.WandKeys;
import net.nicguzzo.wands.chalk.ChalkLayout;
import net.nicguzzo.wands.chalk.ChalkTargeting;
import net.nicguzzo.wands.client.render.ClientRender;
import net.nicguzzo.wands.compat.Compat;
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
    private static int boundSlot = -1;
    private static int lockedHeight;
    private static int queuedWheelSteps;
    private static boolean used;

    private ExtrudeClient() {}

    public static boolean equipped(Minecraft client) {
        return client.player != null && client.level != null && client.player.isAlive()
                && !client.player.isSpectator() && ExtrudeService.isExtrude(client.player.getMainHandItem());
    }

    private static int selectedSlot(Minecraft client) {
        //?if >=1.21.5 {
        return client.player.getInventory().getSelectedSlot();
        //?}else{
        /*return client.player.getInventory().selected;
        *///?}
    }

    private static boolean sameTool(Minecraft client) {
        return equipped(client) && boundLevel == client.level
                && client.player.getMainHandItem().getItem() == boundItem && selectedSlot(client) == boundSlot;
    }

    public static void tick(Minecraft client) {
        if (!client.options.keyUse.isDown()) used = false;
        if ((locked != null || pending != Pending.NONE) && !sameTool(client)) {
            cancel(client);
        }
        if (!equipped(client)) {
            hover = null;
            suppressedHover = null;
        }
    }

    public static boolean use(Minecraft client) {
        if (!equipped(client)) return false;
        if (used && client.options.keyUse.isDown()) return true;
        used = client.options.keyUse.isDown();
        if (pending != Pending.NONE && !sameTool(client)) cancel(client);
        if (locked != null && !sameTool(client)) cancel(client);
        if (pending != Pending.NONE) return true;

        if (locked != null) {
            pending = Pending.BUILD;
            ClientNetworking.SendKbPacket(WandKeys.EXTRUDE_CONFIRM.ordinal(), false, false);
        } else {
            suppressedHover = null;
            updateFrame(client);
            if (hover != null) {
                pending = Pending.LOCK;
                boundLevel = client.level;
                boundItem = client.player.getMainHandItem().getItem();
                boundSlot = selectedSlot(client);
                ChalkClient.sendAim(client.player, WandKeys.EXTRUDE_LOCK, false, false);
            }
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
        if (!equipped(client) || client.options.getCameraType() != CameraType.FIRST_PERSON) return;
        if (locked != null && !sameTool(client)) return;
        if (locked == null) {
            ChalkLayout layout = ChalkClient.layout(client.level);
            hover = ExtrudeSelection.from(layout, ChalkTargeting.extrudeTarget(client.level, client.player,
                    layout, ChalkTargeting.wandRange(client.player)));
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
        return ExtrudeService.isExtrude(stack) ? ExtrudeService.height(stack) : WandProps.Value.EXTRUDE_HEIGHT.def;
    }

    public static ChalkTargeting.Segment highlightedSegment(ChalkLayout layout) {
        ExtrudeSelection selected = selection();
        return equipped(Minecraft.getInstance()) && selected != null && selected.resolve(layout) != null
                ? new ChalkTargeting.Segment(selected.drawing(), selected.edge()) : null;
    }

    public static boolean highlightRaised() {
        ExtrudeSelection selected = selection();
        return selected != null && selected.anchor().getY() >= selected.from().getY();
    }

    public static boolean hud(GuiGraphicsExtractor gui) {
        Minecraft client = Minecraft.getInstance();
        if (!equipped(client) || client.options.getCameraType() != CameraType.FIRST_PERSON) return false;
        ExtrudeSelection selected = selection();
        int y = client.getWindow().getGuiScaledHeight() - 80;
        if (selected == null) {
            draw(gui, client, Compat.translatable("extrude.wands.aim"), y + 15, 0xFFFFF1D9);
            return true;
        }

        draw(gui, client, Compat.translatable("extrude.wands.dimensions", selected.length(), height(client)),
                y, 0xFFFFFFFF);
        ExtrudePreview preview = ClientRender.wand.extrudePreview;
        MutableComponent materials = Compat.literal("");
        for (int i = 0; i < Math.min(2, preview.materials().size()); i++) {
            ExtrudePreview.Material material = preview.materials().get(i);
            if (i != 0) materials.append("  ·  ");
            Component name = Compat.translatable(material.item().getDescriptionId());
            materials.append(Compat.is_creative(client.player)
                    ? Compat.translatable("extrude.wands.material_creative", material.needed(), name)
                    : Compat.translatable("extrude.wands.material", material.needed(), name, material.carried()));
        }
        if (preview.materials().size() > 2) {
            materials.append("  ·  ").append(Compat.translatable("extrude.wands.other_materials", preview.materials().size() - 2));
        }
        if (preview.materials().isEmpty()) materials.append(Compat.translatable("extrude.wands.nothing_needed"));
        draw(gui, client, materials, y + 11, 0xFFFFE7BB);

        if (preview.deferred() > 0 || preview.outsideReach() > 0 || !preview.obstructed().isEmpty()) {
            MutableComponent status = Compat.literal("");
            if (!preview.obstructed().isEmpty()) status.append(Compat.translatable("extrude.wands.obstructed", preview.obstructed().size()));
            if (preview.outsideReach() > 0) appendStatus(status, Compat.translatable("extrude.wands.outside", preview.outsideReach()));
            if (preview.deferred() > 0) appendStatus(status, Compat.translatable("extrude.wands.deferred", preview.deferred()));
            draw(gui, client, status, y + 22, 0xFFFFB597);
            y += 10;
        }
        draw(gui, client, Compat.translatable(isLocked() ? "extrude.wands.build" : "extrude.wands.lock"),
                y + 23, isLocked() ? 0xFFD7FFE9 : 0xFFF0E5D2);
        return true;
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
