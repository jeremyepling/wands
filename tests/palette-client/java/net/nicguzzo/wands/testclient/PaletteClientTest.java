package net.nicguzzo.wands.testclient;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.client.screens.PaletteScreen;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.menues.PaletteMenu;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PigmentAtlas;
import net.nicguzzo.wands.paint.PigmentPalette;
import net.nicguzzo.wands.paint.Pigments;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** A client-side fixture for the real keyboard, renderer, inventory menu and integrated server. */
public final class PaletteClientTest implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("WandsPaletteClientTest");
    private static final BlockPos SAMPLE = new BlockPos(7, 102, 0);
    private static final Vec3 CAMERA = new Vec3(7.5, 101, -3.5);
    private static final int PANEL_WIDTH = 250;
    private static final int GOLD = 0xffca74, HOVER = 0xf2ead9;
    private static final int SECOND_SWATCH = 1;
    private static final int LEFT_SHIFT = 1;
    private static boolean shift;

    private final String world = "PaletteClientTest-" + UUID.randomUUID();
    private final List<Step> steps = new ArrayList<>();
    private final List<SavedPalette> saved = new ArrayList<>();
    private CompletableFuture<Void> serverWork;
    private CompletableFuture<AssertionError> frameWork;
    private Capture capture;
    private Predicate<Minecraft> waiting;
    private String waitingFor;
    private int phase, tick, deadline;
    private boolean opening, finished, movingOffSecond;
    private Panel panel;
    private int alternative, atlasTile;
    private double cursorX, cursorY;
    private PigmentAtlas.Hue hue;
    private List<Pigments.Face> expected;

    private record Step(String name, Consumer<Minecraft> action) {}
    private record Capture(String name, Consumer<NativeImage> check, int deadline) {}
    private record SavedPalette(String id, List<Pigments.Face> tones, Block source) {}
    private record Panel(int x, int y, int width, int frameWidth, int frameHeight) {
        double scale() { return width / (double) PANEL_WIDTH; }
    }

    public static boolean holdingShift() { return shift; }

    @Override
    public void onInitializeClient() {
        waitFor("the disposable flat world", client -> client.player != null && client.getSingleplayerServer() != null && ClientInput.screen(client) == null);
        exerciseScale(2);
        exerciseScale(3);
        step("inspect the edited oak wall again", client -> {
            shift = true;
            ClientInput.keyJ(client, InputConstants.PRESS, LEFT_SHIFT);
            ClientInput.keyJ(client, InputConstants.RELEASE, LEFT_SHIFT);
        });
        waitFor("Shift+J to reopen the oak palette", client -> ClientInput.screen(client) instanceof PaletteScreen);
        step("inspect the same saved tones used to paint oak", client -> {
            var oak = saved.get(1);
            require(PaletteItem.getId(menu(client).palette).equals(oak.id())
                            && menu(client).pigments.swatches().equals(oak.tones()),
                    "Shift+J opened a different palette from the one saved for oak");
            shift = false;
            client.player.closeContainer();
        });
        step("close and save the disposable world", client -> client.disconnectWithSavingScreen());
        waitFor("the world to close", client -> client.player == null && client.getSingleplayerServer() == null);
        step("reopen the saved world", client -> client.createWorldOpenFlows().openWorld(world, () -> ClientInput.setScreen(client, new TitleScreen())));
        waitFor("the saved player to return", client -> client.player != null && client.getSingleplayerServer() != null && ClientInput.screen(client) == null);
        server("verify both edited palettes in the reloaded player inventory", player -> {
            for (SavedPalette palette : saved) {
                boolean found = false;
                for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                    ItemStack stack = player.getInventory().getItem(slot);
                    if (palette.id().equals(PaletteItem.getId(stack)) && PigmentPalette.tones(stack).equals(palette.tones())) {
                        found = true;
                        break;
                    }
                }
                require(found, "Saved palette was lost or changed after rejoining: " + palette.id());
                require(PaletteItem.getId(PaintMaterials.palette(player, player.getMainHandItem(), palette.source().defaultBlockState()))
                        .equals(palette.id()), "Rejoining lost the palette associated with " + palette.source());
            }
            unchangedInventory(player.getOffhandItem(), player.inventoryMenu.getCarried());
        });
        step("pass", client -> complete(client, "PASS"));
        ClientTickEvents.END_CLIENT_TICK.register(this::advance);
    }

    private void exerciseScale(int scale) {
        var source = scale == 2 ? Blocks.STONE : Blocks.OAK_PLANKS;
        server("stage the sample and a fresh brush for GUI scale " + scale, player -> {
            for (int x = 5; x <= 9; x++) {
                for (int z = -5; z <= 1; z++) {
                    player.level().setBlockAndUpdate(new BlockPos(x, 100, z), Blocks.SMOOTH_STONE.defaultBlockState());
                }
            }
            player.level().setBlockAndUpdate(SAMPLE, source.defaultBlockState());
            player.teleportTo(CAMERA.x, CAMERA.y, CAMERA.z);
            var brush = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("wands", "paintbrush"));
            player.getInventory().setItem(0, new ItemStack(brush));
            player.getInventory().setSelectedSlot(0);
            player.connection.send(new ClientboundSetHeldSlotPacket(0));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK, 3));
            player.inventoryMenu.broadcastChanges();
        });
        waitFor("the grounded client and the sample block", client -> client.player.onGround()
                && client.player.position().distanceToSqr(CAMERA) < .04 && client.level.getBlockState(SAMPLE).is(source)
                && client.player.getOffhandItem().is(Items.STICK));
        step("set GUI scale " + scale + " and aim at the stone", client -> {
            client.options.guiScale().set(scale);
            client.resizeGui();
            ClientInput.clearToasts(client);
            require(client.getWindow().getGuiScale() == scale, "The selected GUI scale was clamped");
            Vec3 aim = Vec3.atCenterOf(SAMPLE).add(0, 0, -.498).subtract(client.player.getEyePosition());
            client.player.setYRot((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            client.player.setXRot((float) -Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance())));
            client.player.yRotO = client.player.getYRot();
            client.player.xRotO = client.player.getXRot();
        });
        step("tap J through the keyboard handler while Shift is held", client -> {
            shift = true;
            ClientInput.keyJ(client, InputConstants.PRESS, LEFT_SHIFT);
            ClientInput.keyJ(client, InputConstants.RELEASE, LEFT_SHIFT);
        });
        waitFor("the actual palette inspector", client -> ClientInput.screen(client) instanceof PaletteScreen screen && screen.getMenu().pigments != null);
        step("verify Shift+J opened the sample inspector and find a different visible swatch", client -> {
            // Cover clicking both while the shortcut's modifier is held and after releasing it.
            shift = scale == 2;
            var menu = menu(client);
            require(menu.pigments.source().face() == Direction.NORTH && Pigments.state(menu.pigments.source()).is(source)
                    && PaletteItem.getId(menu.palette).isEmpty(), "Shift+J did not inspect the new surface");
            require(menu.pigments.swatches().size() >= 2, "Expected at least two visible swatches");
            unchangedInventory(client.player.getOffhandItem(), menu.getCarried());
        });
        frame("scale-" + scale + "-opened", image -> panel = locatePanel(image));
        step("move the selection off the second swatch if it started there", client -> {
            movingOffSecond = menu(client).pigments.selected() == SECOND_SWATCH;
            if (movingOffSecond) {
                moveCursor(client, 20, 65);
                mouseButton(client, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
            }
        });
        step("release the initial swatch if used", client -> {
            if (movingOffSecond) mouseButton(client, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE);
        });
        step("hover the unselected second swatch without clicking", client -> {
            require(menu(client).pigments.selected() != SECOND_SWATCH, "Could not move the selection off the second swatch");
            moveCursor(client, 43, 65);
        });
        frame("scale-" + scale + "-hover", image -> require(tileBorder(image, 33, 55) == HOVER,
                "The unselected tile did not show its visible hover border"));
        step("hover has not changed the selected swatch", client -> require(menu(client).pigments.selected() != SECOND_SWATCH,
                "Moving the cursor selected a swatch before the click"));
        pressAndRelease("the hovered swatch", InputConstants.MOUSE_BUTTON_RIGHT);
        step("right click leaves the pigment editor unchanged", client -> {
            var menu = menu(client);
            require(menu.pigments.selected() != SECOND_SWATCH && !menu.pigments.atlasOpen(),
                    "Right click acted on the hovered pigment swatch");
            unchangedInventory(client.player.getOffhandItem(), menu.getCarried());
        });
        pressAndRelease("the hovered swatch");
        step("click selected the exact swatch and exposed ranked alternatives", client -> {
            shift = false;
            var draft = menu(client).pigments;
            require(draft.selected() == SECOND_SWATCH, "Left press and release did not select the hovered swatch");
            alternative = differentFace(draft.alternatives(), draft.swatches().get(SECOND_SWATCH));
            expected = replacing(draft.swatches(), SECOND_SWATCH, draft.alternatives().get(alternative));
        });
        frame("scale-" + scale + "-selected", image -> require(tileBorder(image, 33, 55) == GOLD,
                "The visible selected border did not move to the clicked swatch"));
        server("check the swatch click reached the server menu", player -> {
            require(player.containerMenu instanceof PaletteMenu menu && menu.pigments.selected() == SECOND_SWATCH,
                    "The clicked swatch did not reach the server");
            unchangedInventory(player.getOffhandItem(), player.containerMenu.getCarried());
        });
        step("point to the ranked alternative", client -> moveCursor(client, 20 + alternative * 23, 104));
        pressAndRelease("the ranked alternative");
        step("verify the chosen alternative and point to Replace", client -> {
            require(menu(client).pigments.candidate() == alternative, "The ranked alternative did not accept the click");
            moveCursor(client, 35, 128);
        });
        pressAndRelease("Replace");
        step("verify Replace changed only the chosen swatch and point to Browse", client -> {
            require(menu(client).pigments.swatches().equals(expected), "Replace did not edit the chosen swatch");
            moveCursor(client, 200, 13);
        });
        pressAndRelease("Browse");
        step("verify the atlas opened and point to another hue", client -> {
            var draft = menu(client).pigments;
            require(draft.atlasOpen(), "Browse did not open the atlas");
            hue = Arrays.stream(PigmentAtlas.Hue.values()).filter(choice -> choice != draft.atlasHue()
                    && PigmentAtlas.faces(Direction.NORTH, choice).size() >= 2).findFirst().orElseThrow();
            moveCursor(client, 32 + (hue.ordinal() % 5) * 46, 30 + (hue.ordinal() / 5) * 19);
        });
        pressAndRelease("the atlas hue button");
        step("point to a visibly available atlas tile", client -> {
            var draft = menu(client).pigments;
            require(draft.atlasOpen() && draft.atlasHue() == hue, "The atlas hue button did not change the page");
            atlasTile = differentFace(draft.atlasFaces(), expected.get(SECOND_SWATCH));
            expected = replacing(expected, SECOND_SWATCH, draft.atlasFaces().get(atlasTile));
            moveCursor(client, 20 + (atlasTile % 10) * 23, 71 + (atlasTile / 10) * 21);
        });
        frame("scale-" + scale + "-atlas-hover", image -> require(
                tileBorder(image, 10 + (atlasTile % 10) * 23, 61 + (atlasTile / 10) * 21) == HOVER,
                "The intended atlas tile was not visibly hovered"));
        pressAndRelease("the hovered atlas tile");
        step("verify the atlas click returned with the sampled tile selected", client -> {
            var menu = menu(client);
            require(!menu.pigments.atlasOpen() && menu.pigments.selected() == SECOND_SWATCH && menu.pigments.swatches().equals(expected),
                    "The atlas click did not place the precise face in the selected palette slot");
            unchangedInventory(client.player.getOffhandItem(), menu.getCarried());
            moveCursor(client, 188, 155);
        });
        pressAndRelease("Save personal copy");
        waitFor("the closed editor and synchronized personal palette", client -> ClientInput.screen(client) == null
                && PigmentPalette.isPersonal(PaintMaterials.palette(client.player, client.player.getMainHandItem(), source.defaultBlockState())));
        server("verify the exact atlas face was saved by the real editor", player -> {
            var palette = PaintMaterials.palette(player, player.getMainHandItem(), source.defaultBlockState());
            require(PigmentPalette.isPersonal(palette) && PigmentPalette.tones(palette).equals(expected),
                    "The server saved different swatches from the mouse-edited palette");
            unchangedInventory(player.getOffhandItem(), player.inventoryMenu.getCarried());
            saved.add(new SavedPalette(PaletteItem.getId(palette), expected, source));
        });
    }

    private static int differentFace(List<Pigments.Face> faces, Pigments.Face selected) {
        for (int i = 1; i < faces.size(); i++) if (!faces.get(i).equals(selected)) return i;
        throw new AssertionError("No distinct second tile available");
    }

    private static List<Pigments.Face> replacing(List<Pigments.Face> faces, int index, Pigments.Face replacement) {
        var edited = new ArrayList<>(faces);
        edited.set(index, replacement);
        return List.copyOf(edited);
    }

    private static PaletteMenu menu(Minecraft client) {
        require(ClientInput.screen(client) instanceof PaletteScreen && !client.mouseHandler.isMouseGrabbed(),
                "Expected the visible PaletteScreen with a released mouse");
        return ((PaletteScreen) ClientInput.screen(client)).getMenu();
    }

    private static void unchangedInventory(ItemStack offhand, ItemStack carried) {
        require(offhand.is(Items.STICK) && offhand.getCount() == 3 && carried.isEmpty(),
                "The pigment editor did not preserve offhand and cursor contents");
    }

    private void moveCursor(Minecraft client, int localX, int localY) {
        menu(client);
        var window = client.getWindow();
        cursorX = (panel.x + localX * panel.scale()) * window.getScreenWidth() / panel.frameWidth;
        cursorY = (panel.y + localY * panel.scale()) * window.getScreenHeight() / panel.frameHeight;
        LOG.info("Mouse move to ({}, {}), grabbed={}", cursorX, cursorY, client.mouseHandler.isMouseGrabbed());
        ClientInput.move(client, cursorX, cursorY);
    }

    private void pressAndRelease(String target) {
        pressAndRelease(target, InputConstants.MOUSE_BUTTON_LEFT);
    }

    private void pressAndRelease(String target, int button) {
        String side = button == InputConstants.MOUSE_BUTTON_LEFT ? "left" : "right";
        step(side + " press " + target, client -> {
            menu(client);
            mouseButton(client, button, InputConstants.PRESS);
        });
        step(side + " release " + target, client -> mouseButton(client, button, InputConstants.RELEASE));
    }

    private void mouseButton(Minecraft client, int button, int action) {
        int modifiers = shift ? LEFT_SHIFT : 0;
        LOG.info("Mouse button {} action {} at ({}, {}), modifiers={}, grabbed={}",
                button, action, cursorX, cursorY, modifiers, client.mouseHandler.isMouseGrabbed());
        ClientInput.button(client, new MouseButtonInfo(button, modifiers), action);
    }

    private int tileBorder(NativeImage image, int left, int top) {
        int x = panel.x + (int) Math.floor((left + .5) * panel.scale());
        int y = panel.y + (int) Math.floor((top + .5) * panel.scale());
        return image.getPixel(x, y) & 0xffffff;
    }

    private static Panel locatePanel(NativeImage image) {
        Panel best = new Panel(0, 0, 0, image.getWidth(), image.getHeight());
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth();) {
                if ((image.getPixel(x, y) & 0xffffff) != GOLD) {
                    x++;
                    continue;
                }
                int start = x++;
                while (x < image.getWidth() && (image.getPixel(x, y) & 0xffffff) == GOLD) x++;
                if (x - start > best.width) best = new Panel(start, y, x - start, image.getWidth(), image.getHeight());
            }
        }
        require(best.width >= PANEL_WIDTH, "Did not see the editor's gold top border in the framebuffer");
        return best;
    }

    private void frame(String name, Consumer<NativeImage> check) {
        step("capture " + name, client -> {
            capture = new Capture(name, check, tick + 80);
            requestFrame(client);
        });
    }

    private void requestFrame(Minecraft client) {
        var requested = capture;
        var future = new CompletableFuture<AssertionError>();
        frameWork = future;
        Screenshot.takeScreenshot(ClientInput.renderTarget(client), image -> {
            try (image) {
                var captures = client.gameDirectory.toPath().resolve("screenshots");
                Files.createDirectories(captures);
                image.writeToFile(captures.resolve(requested.name + ".png"));
                requested.check.accept(image);
                future.complete(null);
            } catch (AssertionError notRenderedYet) {
                future.complete(notRenderedYet);
            } catch (Throwable failure) {
                future.completeExceptionally(failure);
            }
        });
    }

    private void step(String name, Consumer<Minecraft> action) { steps.add(new Step(name, action)); }

    private void waitFor(String name, Predicate<Minecraft> condition) {
        step(name, client -> {
            waiting = condition;
            waitingFor = name;
            deadline = tick + 400;
        });
    }

    private void server(String name, Consumer<ServerPlayer> action) {
        step(name, client -> {
            var future = new CompletableFuture<Void>();
            serverWork = future;
            var server = client.getSingleplayerServer();
            UUID player = client.player.getUUID();
            server.execute(() -> {
                try {
                    action.accept(server.getPlayerList().getPlayer(player));
                    future.complete(null);
                } catch (Throwable failure) {
                    future.completeExceptionally(failure);
                }
            });
        });
    }

    private void advance(Minecraft client) {
        if (finished) return;
        try {
            require(++tick < 3000, "Client fixture timed out after step " + phase + " at " + ClientInput.screen(client));
            if (!opening) {
                if (!(ClientInput.screen(client) instanceof TitleScreen title)) return;
                opening = true;
                var settings = new LevelSettings(world, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT,
                        true, WorldDataConfiguration.DEFAULT);
                client.createWorldOpenFlows().createFreshLevel(world, settings, new WorldOptions(81, false, false),
                        registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), title);
                return;
            }
            if (serverWork != null) {
                if (!serverWork.isDone()) return;
                serverWork.join();
                serverWork = null;
            }
            if (frameWork != null) {
                if (!frameWork.isDone()) return;
                var mismatch = frameWork.join();
                if (mismatch != null) {
                    if (tick >= capture.deadline) throw mismatch;
                    requestFrame(client);
                    return;
                }
                frameWork = null;
                capture = null;
            }
            if (waiting != null) {
                if (!waiting.test(client)) {
                    require(tick < deadline, "Timed out waiting for " + waitingFor + " at " + ClientInput.screen(client));
                    return;
                }
                waiting = null;
            }
            var step = steps.get(phase++);
            LOG.info("{}", step.name);
            step.action.accept(client);
        } catch (Throwable failure) {
            LOG.error("Palette client regression failed at step {}", phase, failure);
            complete(client, "FAIL");
        }
    }

    private void complete(Minecraft client, String result) {
        shift = false;
        finished = true;
        try {
            Files.writeString(client.gameDirectory.toPath().resolve("result.txt"), result + "\n");
        } catch (IOException failure) {
            LOG.error("Cannot write Palette client result", failure);
        }
        LOG.info("Palette client regression {}", result);
        client.stop();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
