package net.nicguzzo.wands.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.nicguzzo.wands.WandsMod.WandKeys;
import net.nicguzzo.wands.chalk.ChalkGeometry;
import net.nicguzzo.wands.chalk.ChalkLayout;
import net.nicguzzo.wands.chalk.ChalkService;
import net.nicguzzo.wands.chalk.ChalkTargeting;
import net.nicguzzo.wands.chalk.ConstructionGuideTool;
import net.nicguzzo.wands.client.render.ClientRender;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.ChalkItem;
import net.nicguzzo.wands.items.WandItem;
import net.nicguzzo.wands.networking.ClientNetworking;
import net.nicguzzo.wands.wand.WandProps;

import java.util.Locale;

public final class ChalkClient {
    private static CompoundTag guides = new CompoundTag();
    private static ChalkLayout current = new ChalkLayout();
    private static String dimension;
    private static int range = ChalkService.DEFAULT_RANGE;
    private static int height = 1;
    private static boolean used;
    private static ChalkTargeting.Target renderedTarget;
    private static ChalkTargeting.Segment renderedSegment;
    private static ChalkTargeting.BuildTarget renderedBuild;
    private static final ChalkLayout EMPTY = new ChalkLayout();

    private ChalkClient() {}

    public static void receive(CompoundTag packet) {
        guides = ChalkService.guides(packet);
        dimension = null;
        range = ChalkService.readRange(packet);
        renderedTarget = null;
        renderedSegment = null;
        renderedBuild = null;
    }

    public static ChalkLayout layout(Level level) {
        String key = ChalkService.dimension(level);
        if (!key.equals(dimension)) {
            current = ChalkService.read(guides, key);
            dimension = key;
        }
        return current;
    }

    private static boolean editing(Minecraft client) {
        return client.player != null && !client.player.isSpectator()
                && client.player.getMainHandItem().getItem() instanceof ChalkItem;
    }

    private static boolean aiming(Minecraft client) {
        return client.options.getCameraType() == CameraType.FIRST_PERSON;
    }

    public static void tick(Minecraft client) {
        if (!client.options.keyUse.isDown()) used = false;
        if (client.getConnection() == null) {
            guides = new CompoundTag();
            current = EMPTY;
            dimension = null;
            renderedTarget = null;
            renderedSegment = null;
            renderedBuild = null;
            height = 1;
        }
    }

    public static boolean use(Minecraft client) {
        if (client.player == null || client.level == null || client.player.isSpectator()) return false;
        if (editing(client)) {
            if (aiming(client) && (!used || !client.options.keyUse.isDown())) {
                used = client.options.keyUse.isDown();
                sendAim(client.player, WandKeys.CHALK_DRAW, client.player.isShiftKeyDown() || Compat.hasShiftDown(), Compat.hasAltDown());
            }
            return true;
        }

        if (buildTarget(client) != null) {
            if (!used || !client.options.keyUse.isDown()) {
                used = client.options.keyUse.isDown();
                sendAim(client.player, WandKeys.CHALK_BUILD, false, false);
            }
            return true;
        }
        return false;
    }

    public static boolean attack(Minecraft client) {
        if (!editing(client)) return false;
        if (aiming(client)) sendAim(client.player, WandKeys.CHALK_ERASE, client.player.isShiftKeyDown() || Compat.hasShiftDown(), false);
        return true;
    }

    public static boolean blocksMining(Minecraft client) {
        return editing(client);
    }

    private static void sendAim(LocalPlayer player, WandKeys action, boolean shift, boolean alt) {
        // Mouse input is handled before the normal movement packet. Send this look first so
        // the server can replay the same ray without trusting a client-specified block position.
        //?if >= 1.21.2 {
        player.connection.send(new ServerboundMovePlayerPacket.Rot(player.getYRot(), player.getXRot(),
                player.onGround(), player.horizontalCollision));
        //?}else{
        /*player.connection.send(new ServerboundMovePlayerPacket.Rot(player.getYRot(), player.getXRot(),
                player.onGround()));
        *///?}
        ClientNetworking.SendKbPacket(action.ordinal(), shift, alt);
    }

    public static boolean key(Minecraft client, WandKeys key) {
        if (editing(client) && (key == WandKeys.CLEAR || key == WandKeys.UNDO)) {
            ClientNetworking.SendKbPacket(key.ordinal(), false, false);
            return true;
        }
        if (key == WandKeys.M_INC || key == WandKeys.M_DEC) {
            ChalkTargeting.BuildTarget guide = buildTarget(client);
            if (guide == null || guide.fill()) return false;
            if (key == WandKeys.M_INC) {
                height = Math.min(ChalkService.MAX_WALL_HEIGHT, height + 1);
                ClientNetworking.SendKbPacket(WandKeys.CHALK_HEIGHT_UP.ordinal(), false, false);
            } else {
                height = Math.max(1, height - 1);
                ClientNetworking.SendKbPacket(WandKeys.CHALK_HEIGHT_DOWN.ordinal(), false, false);
            }
            return true;
        }
        return false;
    }

    public static int height() {
        return height;
    }

    public static ChalkTargeting.BuildTarget buildTarget(Minecraft client) {
        if (client.player == null || client.level == null || !aiming(client)
                || client.player.isSpectator() || client.player.isShiftKeyDown() || Compat.hasControlDown()) return null;
        ItemStack stack = client.player.getMainHandItem();
        if (!(stack.getItem() instanceof WandItem) || WandProps.getAction(stack) != WandProps.Action.PLACE
                || ClientRender.wand.pin.isActive() || ClientRender.wand.getP1() != null) return null;
        return ChalkTargeting.buildTarget(client.level, client.player, layout(client.level),
                ChalkTargeting.wandRange(client.player));
    }

    public static void updateFrame(Minecraft client) {
        renderedTarget = null;
        renderedSegment = null;
        renderedBuild = null;
        if (!aiming(client)) return;
        if (editing(client)) {
            ChalkLayout layout = layout(client.level);
            renderedTarget = ChalkTargeting.pick(client.level, client.player, layout, range, Compat.hasAltDown());
            if (renderedTarget != null) {
                renderedSegment = ChalkTargeting.segmentAt(client.level, client.player, layout,
                        renderedTarget.hit(), range, true);
            }
        } else {
            renderedBuild = buildTarget(client);
        }
    }

    public static ChalkTargeting.Target target() {
        return renderedTarget;
    }

    public static ChalkTargeting.Segment segment() {
        return renderedSegment;
    }

    public static ChalkTargeting.BuildTarget build() {
        return renderedBuild;
    }

    public static boolean hud(GuiGraphicsExtractor gui) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || !ConstructionGuideTool.showsGuides(client.player) || !aiming(client)) return false;
        Component hint;
        if (editing(client)) {
            ChalkLayout layout = layout(client.level);
            ChalkLayout.Drawing active = layout.active();
            ChalkTargeting.Target target = renderedTarget;
            ChalkLayout.Drawing selected = renderedSegment == null || renderedSegment.drawing() >= layout.drawings().size()
                    ? null : layout.drawings().get(renderedSegment.drawing());
            if (active == null && selected != null && selected.closed() && !selected.fillable()) {
                hint = Compat.translatable("chalk.wands.outline_crosses");
            } else if (target == null || !target.valid()) {
                if (active == null) hint = Compat.translatable("chalk.wands.aim", range);
                else hint = Compat.translatable("chalk.wands.finish");
            } else if (active != null && target.snap() == ChalkTargeting.Snap.CLOSE) {
                hint = Compat.translatable("chalk.wands.close", distance(active, target));
            } else if (target.snap() == ChalkTargeting.Snap.RESUME) {
                hint = Compat.translatable("chalk.wands.resume");
            } else if (active != null) {
                int terrainY = target.hit().getBlockPos().relative(target.hit().getDirection()).getY();
                if (terrainY != target.point().getY()) {
                    hint = Compat.translatable("chalk.wands.corner_height", distance(active, target),
                            target.point().getY(), terrainY);
                } else {
                    hint = Compat.translatable("chalk.wands.corner", distance(active, target));
                }
            } else if (renderedSegment != null) {
                hint = Compat.translatable("chalk.wands.connect_erase");
            } else {
                hint = Compat.translatable("chalk.wands.start", String.format(Locale.ROOT, "%.1f",
                        client.player.getEyePosition().distanceTo(target.hit().getLocation())));
            }
        } else if (renderedBuild == null) {
            return false;
        } else if (renderedBuild.fill()) {
            hint = Compat.translatable("chalk.wands.fill");
        } else {
            hint = Compat.translatable("chalk.wands.build_line", height,
                    WandsModClient.getKeyName(WandKeys.M_DEC), WandsModClient.getKeyName(WandKeys.M_INC));
        }

        int x = (client.getWindow().getGuiScaledWidth() - client.font.width(hint)) / 2;
        int y = client.getWindow().getGuiScaledHeight() - 65;
        gui.text(client.font, hint, x, y, 0xFFFFF4D7, true);
        return true;
    }

    private static String distance(ChalkLayout.Drawing drawing, ChalkTargeting.Target target) {
        double length = ChalkGeometry.surface(drawing.last()).distanceTo(ChalkGeometry.surface(target.point()));
        return String.format(Locale.ROOT, "%.1f", length);
    }
}
