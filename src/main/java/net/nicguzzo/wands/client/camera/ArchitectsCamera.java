//?if = 26.1.2 {
package net.nicguzzo.wands.client.camera;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.client.WandsModClient;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.ArchitectsCameraItem;
import net.nicguzzo.wands.items.CameraLensItem;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static net.nicguzzo.wands.client.camera.CameraBook.*;

public final class ArchitectsCamera {
    enum Comparison { LIVE, PLATE, SPLIT }

    private static KeyMapping switchView;
    private static KeyMapping switchLens;
    private static KeyMapping shutter;
    private static KeyMapping comparisonKey;

    static CameraBook book;
    static View selected;
    private static ClientLevel level;
    private static ClientPacketListener permittedConnection;
    private static UUID permittedWorld;
    private static boolean serverBlockCollision = true;
    private static Path attemptedLocation;
    private static Pose pose;
    private static Pose transitionOrigin;
    private static long transitionAt;
    static long raisedAt;
    static long shutterAt;
    static long viewCutAt;
    static long lensAt;
    static long deployedAt;
    static UUID deployed;
    static Lens lens = Lens.CLEAR;
    static Comparison comparison = Comparison.LIVE;
    static boolean flying;
    static boolean selector;
    private static boolean wasSwitchDown;
    private static int switchTicks;
    private static boolean waitingForUseRelease;
    static double speed = 0.75;
    static float divider = 0.5f;
    private static long lastFlightFrame;
    private static boolean handheldRaise;
    private static float playerHealth;

    private ArchitectsCamera() {}

    public static void registerKeys() {
        switchView = register("camera_view", GLFW.GLFW_KEY_F6);
        switchLens = register("camera_lens", GLFW.GLFW_KEY_L);
        shutter = register("camera_shutter", GLFW.GLFW_KEY_F8);
        comparisonKey = register("camera_compare", GLFW.GLFW_KEY_F9);
    }

    private static KeyMapping register(String name, int key) {
        KeyMapping mapping = Compat.newKeyMapping("key.wands." + name, key, WandsModClient.tab);
        Compat.register_key(mapping);
        return mapping;
    }

    static Minecraft game() {
        return Minecraft.getInstance();
    }

    public static boolean active() {
        return pose != null && game().level == level && game().player != null;
    }

    private static boolean allowed(Minecraft client) {
        return client.player != null && client.gameMode != null && client.player.isAlive()
                && (client.player.isCreative() || client.gameMode.getPlayerMode() == GameType.SURVIVAL
                && holdingCamera(client))
                && !client.player.isPassenger() && !client.player.isSleeping() && !client.player.isUsingItem()
                && client.getCameraEntity() == client.player
                && !WandsMod.config.disable_architects_camera
                && (client.getSingleplayerServer() != null || client.getConnection() != null
                && client.getConnection() == permittedConnection && permittedWorld != null);
    }

    private static boolean holdingCamera(Minecraft client) {
        return client.player != null && client.player.getMainHandItem().getItem() instanceof ArchitectsCameraItem;
    }

    private static boolean canUseLens(Lens candidate) {
        var player = game().player;
        return candidate == Lens.CLEAR || player != null && (player.isCreative()
                || player.getInventory().contains(CameraLensItem::isGrayscale));
    }

    private static boolean blockCollision() {
        return game().getSingleplayerServer() != null
                ? WandsMod.config.architects_camera_block_collision
                : serverBlockCollision;
    }

    public static boolean use(Minecraft client) {
        if (active()) return true;
        if (!holdingCamera(client)) return false;
        if (waitingForUseRelease) return true;
        if (!allowed(client) || book == null) {
            message("Camera Mode requires Survival or Creative, world permission, and idle hands.");
            return true;
        }
        var p = client.player;
        Pose start = new Pose(p.getEyePosition(), p.getYRot(), p.getXRot(), client.options.fov().get());
        if (!available(start.position())) return true;
        selected = null;
        flying = true;
        lens = Lens.CLEAR;
        begin(start);
        handheldRaise = true;
        waitingForUseRelease = true;
        return true;
    }

    private static void begin(Pose start) {
        if (!active()) {
            raisedAt = now();
            playerHealth = game().player.getHealth() + game().player.getAbsorptionAmount();
            lastFlightFrame = 0;
            if (game().gameMode != null) game().gameMode.stopDestroyBlock();
            game().player.playSound(SoundEvents.SPYGLASS_USE, 0.6f, 0.9f);
        }
        pose = start;
    }

    public static boolean leave() {
        if (pose == null && !selector) return false;
        if (active()) discardGameClicks(game());
        pose = null;
        handheldRaise = false;
        transitionOrigin = null;
        selected = null;
        selector = false;
        switchTicks = 0;
        wasSwitchDown = false;
        comparison = Comparison.LIVE;
        flying = false;
        waitingForUseRelease = game().options.keyUse.isDown();
        CameraPlates.cancelCapture();
        return true;
    }

    public static void tick(Minecraft client) {
        if (client.getConnection() != permittedConnection) {
            permittedConnection = null;
            permittedWorld = null;
            serverBlockCollision = true;
        }
        if (!active() && !client.options.keyUse.isDown()) waitingForUseRelease = false;
        if (client.level != level) {
            closeObservation(client);
            CameraPlates.clearTextures();
            level = client.level;
        }
        loadBook(client);
        if (!allowed(client) || book == null) {
            closeObservation(client);
            return;
        }
        if (active()) {
            float health = client.player.getHealth() + client.player.getAbsorptionAmount();
            if (health < playerHealth) {
                closeObservation(client);
                message("Camera Mode closed because you took damage.");
                return;
            }
            playerHealth = health;
            if (!canUseLens(lens)) lens = Lens.CLEAR;
        }
        if (active() && !available(currentPose().position())) {
            closeObservation(client);
            message("Camera view is unavailable.");
        }
        if (client.screen != null || client.getOverlay() != null) {
            switchTicks = 0;
            wasSwitchDown = false;
            selector = false;
            return;
        }

        boolean down = switchView.isDown();
        if (down && ++switchTicks == 7) selector = true;
        if (!down && wasSwitchDown) {
            if (selector) {
                if (!active()) open(book.find(book.selected));
                selector = false;
            } else if (active()) leave();
            else open(book.find(book.selected));
            switchTicks = 0;
        }
        wasSwitchDown = down;
        boolean lensClick = switchLens.consumeClick();
        boolean shutterClick = shutter.consumeClick();
        boolean compareClick = comparisonKey.consumeClick();
        if (!active()) return;
        if (lensClick) changeLens();
        if (shutterClick) capture();
        if (compareClick) compare(comparison == Comparison.LIVE ? Comparison.PLATE : Comparison.LIVE);
        if (WandsModClient.wand_menu_km.consumeClick()) client.setScreen(new CameraScreen());
    }

    private static void closeObservation(Minecraft client) {
        leave();
        if (client.screen instanceof CameraScreen) client.setScreen(null);
    }

    public static void receiveWorld(String id, boolean collision) {
        try {
            permittedWorld = UUID.fromString(id);
            permittedConnection = game().getConnection();
            serverBlockCollision = collision;
        } catch (IllegalArgumentException e) {
            permittedWorld = null;
            permittedConnection = null;
            serverBlockCollision = true;
        }
    }

    private static void loadBook(Minecraft client) {
        Path path = null;
        if (client.level != null && client.player != null) {
            if (client.getSingleplayerServer() != null) {
                path = client.getSingleplayerServer().getWorldPath(LevelResource.ROOT).resolve("wands-architects-camera");
            } else if (permittedWorld != null && client.getConnection() == permittedConnection) {
                path = client.gameDirectory.toPath().resolve("config").resolve("wands-camera")
                        .resolve(permittedWorld.toString()).resolve(client.player.getUUID().toString());
            }
        }
        if (java.util.Objects.equals(path, attemptedLocation)) return;
        attemptedLocation = path;
        book = null;
        if (path == null) return;
        CameraBook loaded = new CameraBook(path);
        try {
            loaded.load();
            book = loaded;
        } catch (IOException | RuntimeException e) {
            WandsMod.LOGGER.warn("Could not open Architect's Camera index", e);
            message("Camera library could not be opened.");
        }
    }

    public static void input(Minecraft client) {
        boolean use = client.options.keyUse.consumeClick();
        if (!client.options.keyUse.isDown()) waitingForUseRelease = false;
        if (use && allowed(client) && !waitingForUseRelease && flying && !selector && comparison == Comparison.LIVE) deploy();
        discardGameClicks(client);
    }

    private static void discardGameClicks(Minecraft client) {
        for (KeyMapping mapping : client.options.keyMappings) {
            if (mapping != switchView && mapping != switchLens && mapping != shutter && mapping != comparisonKey
                    && mapping != WandsModClient.wand_menu_km) {
                while (mapping.consumeClick()) { }
            }
        }
    }

    public static boolean scroll(double delta) {
        if (selector) {
            List<View> views = dimensionViews().stream().filter(v -> available(v.pose().position())).toList();
            if (!views.isEmpty()) {
                int index = views.indexOf(book.find(book.selected));
                open(views.get(Math.floorMod(index + (delta > 0 ? -1 : 1), views.size())));
            }
            return true;
        }
        if (!active()) return false;
        if (CameraPlates.capturing()) return true;
        if (comparison == Comparison.SPLIT) divider = Mth.clamp(divider + (delta > 0 ? 0.025f : -0.025f), 0.05f, 0.95f);
        else if (comparison == Comparison.LIVE && flying && !Compat.hasControlDown())
            speed = Mth.clamp(speed * (delta > 0 ? 1.25 : 0.8), 0.10, 3.0);
        else if (comparison == Comparison.LIVE) {
            pose = new Pose(pose.position(), pose.yaw(), pose.pitch(), pose.fov() + (delta > 0 ? -4 : 4));
            transitionOrigin = null;
        }
        return true;
    }

    public static void rotate(double dx, double dy) {
        if (comparison != Comparison.LIVE || selector || CameraPlates.capturing()) return;
        pose = new Pose(pose.position(), pose.yaw() + (float) dx * 0.15f, pose.pitch() + (float) dy * 0.15f, pose.fov());
        transitionOrigin = null;
    }

    public static void screenOpened(net.minecraft.client.gui.screens.Screen screen) {
        if (active() && screen != null && !(screen instanceof CameraScreen)) leave();
    }

    public static void advanceFlight() {
        long frame = System.nanoTime();
        double dt = lastFlightFrame == 0 ? 0 : Math.min(0.05, (frame - lastFlightFrame) * 1e-9);
        lastFlightFrame = frame;
        var client = game();
        if (dt <= 0 || !allowed(client) || level != client.level || !flying || comparison != Comparison.LIVE
                || selector || client.screen != null || client.getOverlay() != null) return;
        var keys = client.options;
        double forward = direction(keys.keyUp, keys.keyDown);
        double sideways = direction(keys.keyRight, keys.keyLeft);
        double vertical = direction(keys.keyJump, keys.keyShift);
        if (forward == 0 && sideways == 0 && vertical == 0) return;
        double yaw = Math.toRadians(pose.yaw());
        Vec3 delta = new Vec3(-Math.sin(yaw) * forward - Math.cos(yaw) * sideways, vertical,
                Math.cos(yaw) * forward - Math.sin(yaw) * sideways)
                .normalize().scale(dt * speed * 10);
        // Sweep in small steps so a long render frame cannot jump a thin collision shape.
        int steps = Math.max(1, Mth.ceil(delta.length() / 0.12));
        delta = delta.scale(1.0 / steps);
        Vec3 p = pose.position();
        for (int step = 0; step < steps; step++) {
            p = tryMove(p, delta.x, 0, 0);
            p = tryMove(p, 0, delta.y, 0);
            p = tryMove(p, 0, 0, delta.z);
        }
        pose = new Pose(p, pose.yaw(), pose.pitch(), pose.fov());
        transitionOrigin = null;
    }

    private static int direction(KeyMapping positive, KeyMapping negative) {
        return (positive.isDown() ? 1 : 0) - (negative.isDown() ? 1 : 0);
    }

    private static Vec3 tryMove(Vec3 start, double x, double y, double z) {
        if (x == 0 && y == 0 && z == 0) return start;
        Vec3 next = start.add(x, y, z);
        return available(next) ? next : start;
    }

    static boolean available(Vec3 at) {
        if (level == null || level != game().level || level.isOutsideBuildHeight(BlockPos.containing(at))) return false;
        AABB box = new AABB(at.x - 0.17, at.y - 0.17, at.z - 0.17, at.x + 0.17, at.y + 0.17, at.z + 0.17);
        ChunkPos min = ChunkPos.containing(BlockPos.containing(box.minX, box.minY, box.minZ));
        ChunkPos max = ChunkPos.containing(BlockPos.containing(box.maxX, box.maxY, box.maxZ));
        for (int x = min.x(); x <= max.x(); x++) {
            for (int z = min.z(); z <= max.z(); z++) {
                if (!level.hasChunk(x, z)) return false;
            }
        }
        return level.getWorldBorder().isWithinBounds(box) && (!blockCollision() || level.noCollision(box));
    }

    public static Pose currentPose() {
        if (comparison != Comparison.LIVE && selected != null && selected.plate() != null) return selected.plate().pose();
        if (transitionOrigin == null || book.transitionMillis == 0) return pose;
        float t = Mth.clamp((now() - transitionAt) / (float) book.transitionMillis, 0, 1);
        Vec3 p = transitionOrigin.position().lerp(pose.position(), t);
        if (t == 1 || !available(p)) {
            transitionOrigin = null;
            return pose;
        }
        return new Pose(p, Mth.rotLerp(t, transitionOrigin.yaw(), pose.yaw()),
                Mth.lerp(t, transitionOrigin.pitch(), pose.pitch()), Mth.lerp(t, transitionOrigin.fov(), pose.fov()));
    }

    public static boolean showPlayerAt(Vec3 position) {
        return !CameraPlates.capturing() && comparison == Comparison.LIVE
                && !game().player.getBoundingBox().inflate(0.45).contains(position);
    }

    public static Vec3 position() { return currentPose().position(); }
    public static float yaw() { return currentPose().yaw(); }
    public static float pitch() { return currentPose().pitch(); }
    public static float fov() { return currentPose().fov(); }
    public static float aspect(float fallback) {
        return comparison == Comparison.LIVE ? fallback : selected.plate().aspect();
    }

    static double groundY(Pose viewpoint) {
        Vec3 p = viewpoint.position();
        var hit = level.clip(new net.minecraft.world.level.ClipContext(p, p.add(0, -2.4, 0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE,
                game().player));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? hit.getLocation().y : Double.NaN;
    }

    static Mount mount(Pose viewpoint) {
        return Double.isFinite(groundY(viewpoint)) ? Mount.TRIPOD : Mount.BALLOON;
    }

    static List<View> dimensionViews() {
        if (book == null || level == null) return List.of();
        return book.views.stream().filter(v -> v.dimension().equals(dimension())).toList();
    }

    private static String dimension() {
        return level.dimension().identifier().toString();
    }

    private static void deploy() {
        if (book.views.size() >= LIMIT) {
            message("Camera library is full.");
            return;
        }
        int number = 1;
        var names = book.views.stream().map(View::name).toList();
        while (names.contains("Camera " + number)) number++;
        boolean[] used = new boolean[COLORS.length];
        book.views.forEach(view -> used[view.color()] = true);
        int color = 0;
        while (used[color]) color++;
        View next = new View(UUID.randomUUID(), dimension(), "Camera " + number, color, mount(pose), pose, lens, null);
        book.views.add(next);
        UUID previous = book.selected;
        book.selected = next.id();
        if (!save()) {
            book.views.remove(next);
            book.selected = previous;
            return;
        }
        selected = next;
        deployed = next.id();
        deployedAt = now();
        click(0.83f);
        message(next.name() + " • " + (next.mount() == Mount.TRIPOD ? "Tripod" : "Balloon"));
    }

    static void open(View view) {
        if (!allowed(game()) || view == null || !view.dimension().equals(dimension()) || !available(view.pose().position())) {
            message("No available camera in this dimension.");
            return;
        }
        Pose previous = active() ? currentPose() : null;
        CameraPlates.cancelCapture();
        comparison = Comparison.LIVE;
        selected = view;
        book.selected = view.id();
        save();
        lens = canUseLens(view.lens()) ? view.lens() : Lens.CLEAR;
        flying = false;
        begin(view.pose());
        transitionOrigin = previous != null && previous.position().distanceTo(pose.position()) < 2 ? previous : null;
        transitionAt = now();
        if (previous != null && transitionOrigin == null) viewCutAt = transitionAt;
        handheldRaise = false;
    }

    public static float raising() {
        if (!handheldRaise || !active() || CameraPlates.capturing()) return 0;
        float time = (now() - raisedAt) / 210f;
        return time < 1 ? Math.max(0.001f, time) : 0;
    }

    static boolean replace(View next) {
        View previous = book.find(next.id());
        int index = book.views.indexOf(previous);
        if (index < 0) return false;
        book.views.set(index, next);
        if (!save()) {
            book.views.set(index, previous);
            return false;
        }
        if (selected != null && selected.id().equals(next.id())) selected = next;
        return true;
    }

    static void remove(View view) {
        int index = book.views.indexOf(view);
        UUID previous = book.selected;
        book.views.remove(view);
        if (view.id().equals(previous)) book.selected = null;
        if (!save()) {
            book.views.add(index, view);
            book.selected = previous;
            return;
        }
        if (selected != null && selected.id().equals(view.id())) {
            comparison = Comparison.LIVE;
            selected = null;
            flying = true;
        }
        CameraPlates.delete(view.plate());
    }

    static void resume() {
        comparison = Comparison.LIVE;
        flying = true;
        transitionOrigin = null;
    }

    static void updateView() {
        if (selected == null || comparison != Comparison.LIVE) return;
        replace(new View(selected.id(), selected.dimension(), selected.name(), selected.color(), mount(pose), pose, lens, selected.plate()));
        click(0.9f);
    }

    static void changeLens() {
        Lens next = Lens.values()[(lens.ordinal() + 1) % Lens.values().length];
        if (!canUseLens(next)) {
            message("Carry a grayscale lens to use these optics.");
            return;
        }
        lens = next;
        lensAt = now();
        click(1.2f);
        if (selected != null) replace(new View(selected.id(), selected.dimension(), selected.name(), selected.color(),
                selected.mount(), selected.pose(), lens, selected.plate()));
    }

    static void capture() {
        if (selected == null || flying || comparison != Comparison.LIVE || !available(selected.pose().position())) {
            message("Open a saved camera to expose a plate.");
            return;
        }
        pose = currentPose();
        transitionOrigin = null;
        CameraPlates.request(book, selected, pose);
    }

    static void compare(Comparison mode) {
        if (mode != Comparison.LIVE && (selected == null || selected.plate() == null
                || !available(selected.plate().pose().position()) || !CameraPlates.canRead(book, selected.plate()))) {
            message("The saved plate or its viewpoint is unavailable.");
            return;
        }
        comparison = mode;
        transitionOrigin = null;
    }

    static void removePlate() {
        if (selected == null || selected.plate() == null) return;
        Plate old = selected.plate();
        if (replace(new View(selected.id(), selected.dimension(), selected.name(), selected.color(), selected.mount(),
                selected.pose(), selected.lens(), null))) {
            comparison = Comparison.LIVE;
            CameraPlates.delete(old);
        }
    }

    static boolean save() {
        try {
            book.save();
            return true;
        } catch (IOException | RuntimeException e) {
            WandsMod.LOGGER.warn("Could not save Architect's Camera index", e);
            message("Camera changes could not be saved.");
            return false;
        }
    }

    static Component viewKey() { return switchView.getTranslatedKeyMessage(); }
    static Component lensKey() { return switchLens.getTranslatedKeyMessage(); }

    static void message(String value) {
        if (game().player != null) Compat.displayClientMessage(game().player, Component.literal(value), true);
        CameraOverlay.setStatus(value);
    }

    static void click(float pitch) {
        playMechanism(SoundEvents.LEVER_CLICK, pitch, 0.65f);
    }

    static void playMechanism(net.minecraft.sounds.SoundEvent sound, float pitch, float volume) {
        game().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    static long now() {
        return System.nanoTime() / 1_000_000;
    }
}
//?}
