package net.nicguzzo.wands.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.nicguzzo.wands.WandsMod.WandKeys;
import net.nicguzzo.wands.chalk.ChalkColor;
import net.nicguzzo.wands.chalk.ChalkGeometry;
import net.nicguzzo.wands.chalk.ChalkLayout;
import net.nicguzzo.wands.chalk.ChalkService;
import net.nicguzzo.wands.chalk.ChalkTargeting;
import net.nicguzzo.wands.chalk.ConstructionGuideTool;
import net.nicguzzo.wands.client.handbook.HandbookCompat;
import net.nicguzzo.wands.client.render.ClientRender;
import net.nicguzzo.wands.client.screens.ChalkCloseScreen;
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
    private static final int COLOR_HUD_TICKS = 32;
    private static double scrollDelta;
    private static int colorHudTicks;

    private ChalkClient() {}

    static int targetingRange() {
        return range;
    }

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
        if (!editing(client) || !Compat.hasAltDown()) scrollDelta = 0;
        if (!editing(client)) colorHudTicks = 0;
        else if (colorHudTicks > 0) colorHudTicks--;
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
                boolean shift = client.player.isShiftKeyDown() || Compat.hasShiftDown();
                boolean alt = Compat.hasAltDown();
                if (!shift) {
                    ChalkTargeting.Target target = ChalkTargeting.pick(client.level, client.player,
                            layout(client.level), range, alt);
                    if (target != null && target.valid() && target.snap() == ChalkTargeting.Snap.CLOSE) {
                        HandbookCompat.openScreen(new ChalkCloseScreen(together -> {
                            LocalPlayer player = client.player;
                            if (player != null) {
                                sendAim(player, together ? WandKeys.CHALK_CLOSE_TOGETHER : WandKeys.CHALK_CLOSE_SEPARATE,
                                        false, alt);
                            }
                        }));
                        return true;
                    }
                }
                sendAim(client.player, WandKeys.CHALK_DRAW, shift, alt);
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

    public static boolean scroll(Minecraft client, double vertical) {
        if (!editing(client) || !Compat.hasAltDown() || vertical == 0) return false;
        if (client.options.discreteMouseScroll().get()) vertical = Math.signum(vertical);
        if (Math.signum(scrollDelta) != Math.signum(vertical)) scrollDelta = 0;
        scrollDelta += vertical;
        int steps = (int) scrollDelta;
        scrollDelta -= steps;
        if (steps != 0) {
            WandKeys key = steps > 0 ? WandKeys.CHALK_COLOR_NEXT : WandKeys.CHALK_COLOR_PREVIOUS;
            int changes = Math.abs(steps % ChalkColor.values().length);
            ItemStack stack = client.player.getMainHandItem();
            ChalkItem.setColor(stack, ChalkItem.color(stack).cycle(steps));
            for (int i = 0; i < changes; i++) {
                ClientNetworking.SendKbPacket(key.ordinal(), false, true);
            }
            colorHudTicks = COLOR_HUD_TICKS;
        }
        return true;
    }

    public static boolean sample(Minecraft client) {
        if (!editing(client) || !aiming(client) || client.level == null) return false;
        ChalkLayout layout = layout(client.level);
        ChalkTargeting.Segment segment = ChalkTargeting.segmentAt(client.level, client.player, layout,
                ChalkTargeting.clip(client.level, client.player, range), range, true);
        if (segment == null) return false;
        ChalkItem.setColor(client.player.getMainHandItem(), layout.drawings().get(segment.drawing()).edgeColor(segment.edge()));
        sendAim(client.player, WandKeys.CHALK_COLOR_SAMPLE, false, false);
        colorHudTicks = COLOR_HUD_TICKS;
        return true;
    }

    public static void sendAim(LocalPlayer player, WandKeys action, boolean shift, boolean alt) {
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
                || ExtrudeClient.equipped(client) || WandProps.getMode(stack) == WandProps.Mode.EXTRUDE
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
        if (client.level == null || !ConstructionGuideTool.showsGuides(client.player)) return false;
        if (editing(client) && colorHudTicks > 0) {
            colorHud(gui, client, ChalkItem.color(client.player.getMainHandItem()));
            return true;
        }
        if (!aiming(client)) return false;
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
                Direction face = active.face();
                int surfaceCoord = ChalkGeometry.w(target.hit().getBlockPos().relative(target.hit().getDirection()), face);
                int guideCoord = ChalkGeometry.w(target.point(), face);
                if (surfaceCoord != guideCoord) {
                    if (face == Direction.UP) {
                        hint = Compat.translatable("chalk.wands.corner_height", distance(active, target),
                                guideCoord, surfaceCoord);
                    } else {
                        hint = Compat.translatable("chalk.wands.corner_plane", distance(active, target),
                                face.getAxis().getName().toUpperCase(Locale.ROOT), guideCoord, surfaceCoord);
                    }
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
            String key = renderedBuild.drawing().face() == Direction.UP
                    ? "chalk.wands.build_line" : "chalk.wands.build_line_depth";
            hint = Compat.translatable(key, height,
                    WandsModClient.getKeyName(WandKeys.M_DEC), WandsModClient.getKeyName(WandKeys.M_INC));
        }

        int x = (client.getWindow().getGuiScaledWidth() - client.font.width(hint)) / 2;
        int y = client.getWindow().getGuiScaledHeight() - 65;
        gui.text(client.font, hint, x, y, 0xFFFFF4D7, true);
        return true;
    }

    private static void colorHud(GuiGraphicsExtractor gui, Minecraft client, ChalkColor color) {
        Component name = Compat.translatable("chalk.wands.color." + color.colorName());
        int center = client.getWindow().getGuiScaledWidth() / 2;
        int top = client.getWindow().getGuiScaledHeight() - 84;
        int halfWidth = Math.max(43, client.font.width(name) / 2 + 7);
        gui.fill(center - halfWidth, top, center + halfWidth, top + 31, 0xEA171C23);
        gui.text(client.font, name, center - client.font.width(name) / 2, top + 5, 0xFFFFF4D7, true);
        for (int offset = -2; offset <= 2; offset++) {
            int x = center + offset * 15;
            int size = offset == 0 ? 7 : 5;
            int y = top + 21;
            gui.fill(x - size, y - size, x + size, y + size,
                    offset == 0 ? 0xFFFFF4D7 : 0xFF555C64);
            gui.fill(x - size + 1, y - size + 1, x + size - 1, y + size - 1,
                    0xFF000000 | color.cycle(offset).pigment());
        }
    }

    private static String distance(ChalkLayout.Drawing drawing, ChalkTargeting.Target target) {
        Direction face = drawing.face();
        double length = ChalkGeometry.surface(drawing.last(), face)
                .distanceTo(ChalkGeometry.surface(target.point(), face));
        return String.format(Locale.ROOT, "%.1f", length);
    }
}
