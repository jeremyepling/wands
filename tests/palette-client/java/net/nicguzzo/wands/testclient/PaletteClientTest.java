package net.nicguzzo.wands.testclient;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.WandsMod.WandKeys;
import net.nicguzzo.wands.client.PaintClient;
import net.nicguzzo.wands.client.screens.PaletteScreen;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.items.MagicBagItem;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.menues.PaletteMenu;
import net.nicguzzo.wands.menues.PhysicalPaletteEditor;
import net.nicguzzo.wands.paint.PaintMaterials;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.paint.PaintStyle;
import net.nicguzzo.wands.wand.PlayerWand;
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
import java.util.Map;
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
    private static final int SWATCH_LEFT = 12, SWATCH_TOP = 55, SWATCH_STEP = 19;
    private static final int GRID_X = 20, GRID_Y = 128, PAGE_SIZE = 16;
    private static final int PAGER_X = 181, PAGER_Y = 141;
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
    private int alternative, atlasTile, offhandSlot, movedSwatch;
    private double cursorX, cursorY;
    private float savedPitch;
    private PigmentAtlas.Hue hue;
    private List<BlockPos> lockedCells;
    private Map<BlockPos, BlockState> expectedPlan, previousPlan, automaticPlan;
    private List<Pigments.Face> expected;
    private Pigments.Face nearbySecondPageFace;
    private Item stockedTone;
    private List<Item> sampledBlocks;

    private record Step(String name, Consumer<Minecraft> action) {}
    private record Capture(String name, Consumer<NativeImage> check, int deadline) {}
    private record SavedPalette(String id, List<Pigments.Face> tones, Block source) {}
    private record Panel(int x, int y, int width, int frameWidth, int frameHeight, int logicalWidth) {
        double scale() { return width / (double) logicalWidth; }
    }

    public static boolean holdingShift() { return shift; }

    @Override
    public void onInitializeClient() {
        waitFor("the disposable flat world", client -> client.player != null && client.getSingleplayerServer() != null && ClientInput.screen(client) == null);
        exerciseScale(2);
        exerciseScale(3);
        exerciseLockedPalette();
        exerciseHudAndUndo();
        exerciseWallHistory();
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
            }
            require(PaintMaterials.palette(player, player.getMainHandItem(), Blocks.OAK_PLANKS.defaultBlockState()).isEmpty(),
                    "Explicit Automatic was lost on rejoin despite a matching saved oak palette");
            unchangedInventory(player.getOffhandItem(), player.inventoryMenu.getCarried());
        });
        step("verify previously saved Palettes still show their ordered hover blocks", client -> {
            for (var original : saved) {
                ItemStack reopened = ItemStack.EMPTY;
                var inventory = client.player.getInventory();
                for (int i = 0; i < inventory.getContainerSize(); i++) {
                    var stack = inventory.getItem(i);
                    if (original.id().equals(PaletteItem.getId(stack))) { reopened = stack; break; }
                }
                require(!reopened.isEmpty(), "Expected the reloaded Palette for its hover tooltip");
                checkTooltip(reopened, original.tones().stream().map(face -> Pigments.state(face).getBlock().asItem()).toList());
            }
        });
        exerciseWallHistoryAfterReload();
        exerciseSurvivalAutomatic();
        exerciseStandalonePalette();
        step("pass", client -> complete(client, "PASS"));
        ClientTickEvents.END_CLIENT_TICK.register(this::advance);
    }

    private void exerciseScale(int scale) {
        // A second wall outside the remembered selection exercises fresh targeting after the tool swap.
        int offset = scale == 2 ? 0 : 40;
        var sample = SAMPLE.east(offset);
        var camera = CAMERA.add(offset, 0, 0);
        var sampleSource = scale == 2 ? Blocks.STONE : Blocks.OAK_PLANKS;
        server("stage the sample and a fresh brush for GUI scale " + scale, player -> {
            for (int x = 5; x <= 9; x++) {
                for (int z = -5; z <= 1; z++) {
                    player.level().setBlockAndUpdate(new BlockPos(x + offset, 100, z), Blocks.SMOOTH_STONE.defaultBlockState());
                }
            }
            for (int x = 0; x < 32; x++) for (int y = 0; y < 12; y++) {
                player.level().setBlockAndUpdate(sample.offset(x - 12, y - 1, 0), sampleSource.defaultBlockState());
            }
            player.teleportTo(camera.x, camera.y, camera.z);
            var brush = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("wands", "paintbrush"));
            player.getInventory().setItem(0, new ItemStack(brush));
            player.getInventory().setSelectedSlot(0);
            for (int i = 0; i < 20; i++) PaintService.adjust(player, player.getMainHandItem(), WandKeys.PAINT_INTENSITY_UP);
            player.connection.send(new ClientboundSetHeldSlotPacket(0));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK, 3));
            player.inventoryMenu.broadcastChanges();
        });
        waitFor("the grounded client and the sample block", client -> client.player.onGround()
                && client.player.position().distanceToSqr(camera) < .04 && client.level.getBlockState(sample).is(sampleSource)
                && client.player.getOffhandItem().is(Items.STICK));
        step("set GUI scale " + scale + " and aim at the stone", client -> {
            client.options.guiScale().set(scale);
            client.resizeGui();
            ClientInput.clearToasts(client);
            require(client.getWindow().getGuiScale() == scale, "The selected GUI scale was clamped");
            Vec3 aim = Vec3.atCenterOf(sample).add(0, 0, -.498).subtract(client.player.getEyePosition());
            client.player.setYRot((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            client.player.setXRot((float) -Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance())));
            client.player.yRotO = client.player.getYRot();
            client.player.xRotO = client.player.getXRot();
        });
        if (scale == 2) lockWall(Blocks.STONE);
        step("tap J through the keyboard handler while Shift is held", client -> {
            shift = true;
            ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.PRESS, LEFT_SHIFT);
            ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.RELEASE, LEFT_SHIFT);
        });
        waitFor("the actual palette inspector", client -> ClientInput.screen(client) instanceof PaletteScreen screen && screen.getMenu().pigments != null);
        step("verify Shift+J opened the sample inspector and find a different visible swatch", client -> {
            // Cover clicking both while the shortcut's modifier is held and after releasing it.
            shift = scale == 2;
            var menu = menu(client);
            require(menu.pigments.source().face() == Direction.NORTH && Pigments.state(menu.pigments.source()).is(sampleSource)
                    && PaletteItem.getId(menu.palette).isEmpty(), "Shift+J did not inspect the new surface");
            require(menu.pigments.swatches().size() >= 2, "Expected at least two visible swatches");
            unchangedInventory(client.player.getOffhandItem(), menu.getCarried());
        });
        frame("scale-" + scale + "-opened", image -> panel = locatePanel(image));
        if (scale == 2) exerciseTextureWindow();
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
        });
        if (scale == 2) previewOutsideEditor(Blocks.STONE);
        clickControl("Save personal copy", 188, 150);
        waitFor("the closed editor and synchronized personal palette", client -> ClientInput.screen(client) == null
                && PigmentPalette.isPersonal(PaintMaterials.palette(client.player, client.player.getMainHandItem(), sampleSource.defaultBlockState())));
        server("verify the exact atlas face was saved by the real editor", player -> {
            var palette = PaintMaterials.palette(player, player.getMainHandItem(), sampleSource.defaultBlockState());
            require(PigmentPalette.isPersonal(palette) && PigmentPalette.tones(palette).equals(expected),
                    "The server saved different swatches from the mouse-edited palette");
            unchangedInventory(player.getOffhandItem(), player.inventoryMenu.getCarried());
            saved.add(new SavedPalette(PaletteItem.getId(palette), expected, sampleSource));
        });
        if (scale == 2) {
            step("press the displayed Clear key", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.PRESS, 0));
            step("release Clear", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.RELEASE, 0));
            waitFor("the stone lock to clear", client -> !PaintClient.locked());
        }
    }

    private void clickControl(String label, int x, int y) {
        step("point to " + label, client -> moveCursor(client, x, y));
        pressAndRelease(label);
    }

    private void exerciseTextureWindow() {
        step("read the default Automatic Texture window", client -> {
            require(PaintMaterials.textureWindow(client.player.getMainHandItem()) == 3, "Expected a three-swatch default");
            expected = List.copyOf(menu(client).textureSwatches());
            require(expected.size() == 3, "Automatic stone should display three active swatches, got " + expected.size());
        });
        server("compute the initial built-in stone plan", player -> automaticPlan = PaintService.plan(player, PlayerWand.get(player).paintLock));
        waitFor("the three-tone preview", client -> sameLock() && PaintClient.changes().equals(automaticPlan));
        clickControl("expand the working ramp", 169, 44);
        waitFor("four active stone swatches", client -> ClientInput.screen(client) instanceof PaletteScreen
                && menu(client).textureSwatches().size() == 4 && PaintMaterials.textureWindow(client.player.getMainHandItem()) == 4);
        server("compute the expanded stone plan", player -> expectedPlan = PaintService.plan(player, PlayerWand.get(player).paintLock));
        awaitChangedPlan("expanded stone");
        clickControl("shrink the working ramp", 143, 44);
        waitFor("the original three stone swatches", client -> ClientInput.screen(client) instanceof PaletteScreen
                && menu(client).textureSwatches().equals(expected) && PaintMaterials.textureWindow(client.player.getMainHandItem()) == 3);
        waitFor("the restored three-tone preview", client -> sameLock() && PaintClient.changes().equals(automaticPlan));
    }

    private void openInspector() {
        step("press Shift+J on the locked wall", client -> {
            shift = true;
            ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.PRESS, LEFT_SHIFT);
            ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.RELEASE, LEFT_SHIFT);
        });
        waitFor("the locked wall inspector", client -> ClientInput.screen(client) instanceof PaletteScreen);
        step("release Shift", client -> shift = false);
    }

    private void middleClickInspector() {
        step("middle press on the locked wall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.PRESS));
        step("release middle mouse", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.RELEASE));
        waitFor("middle click to open the palette editor on the original wall", client ->
                ClientInput.screen(client) instanceof PaletteScreen && sameLock());
    }

    private void chooseRow(String label, int y) {
        clickControl("palette picker", 60, 13);
        waitFor("the palette picker to show both personal palettes and Automatic", client -> ClientInput.screen(client) instanceof PaletteScreen
                && menu(client).picking() && menu(client).visibleChoices().stream().map(choice -> choice.id()).toList()
                    .equals(List.of("", saved.get(0).id(), saved.get(1).id())));
        clickControl(label, 100, y);
    }

    private void lockWall(Block source) {
        waitFor("the entire sample wall to be targetable", client -> PaintClient.selection() != null
                && PaintClient.selection().anchorState().is(source) && PaintClient.selection().cells().size() == 384);
        step("right press to lock the wall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release use", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("the server-confirmed lock", client -> PaintClient.locked() && !PaintClient.changes().isEmpty());
        step("record the frozen selection and preview", client -> {
            lockedCells = List.copyOf(PaintClient.selection().cells());
            previousPlan = Map.copyOf(PaintClient.changes());
        });
    }

    private void exerciseLockedPalette() {
        lockWall(Blocks.OAK_PLANKS);
        frame("locked-wall-controls", image -> {});
        middleClickInspector();
        step("verify the inspector reopened the saved oak tones", client -> require(PaletteItem.getId(menu(client).palette).equals(saved.get(1).id())
                        && menu(client).pigments.swatches().equals(saved.get(1).tones()), "Expected the saved oak palette on the locked oak wall"));
        chooseRow("Automatic", 35);
        waitFor("Automatic editor despite a matching personal palette", client -> ClientInput.screen(client) instanceof PaletteScreen
                && PaletteItem.getId(menu(client).palette).isEmpty() && menu(client).pigments.source().id().equals("minecraft:oak_planks"));
        server("compute the built-in oak plan", player -> {
            var lock = PlayerWand.get(player).paintLock;
            require(PaintService.automatic(player, player.getMainHandItem(), lock), "Picker did not select built-in oak tones");
            automaticPlan = PaintService.plan(player, lock);
            expectedPlan = automaticPlan;
        });
        awaitChangedPlan("built-in oak");
        chooseRow("the first personal palette", 55);
        waitFor("the chosen stone editor on the oak wall", client -> ClientInput.screen(client) instanceof PaletteScreen
                && PaletteItem.getId(menu(client).palette).equals(saved.get(0).id()) && menu(client).pigments.swatches().equals(saved.get(0).tones()));
        server("compute the saved stone plan", player -> expectedPlan = PaintService.plan(player, PlayerWand.get(player).paintLock));
        awaitChangedPlan("saved stone");
        reorderMiddleSwatch();
        step("close the editor without saving", client -> client.player.closeContainer());
        server("read the unedited personal palette plan", player -> expectedPlan = PaintService.plan(player, PlayerWand.get(player).paintLock));
        awaitChangedPlan("discarded edit");
        step("verify ordinary editor close keeps live Texture Amount and Paint controls", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().isEmpty(), "Ordinary editor close must not add centered HUD text: " + hud.center());
            require(hud.controls().equals(List.of("Amount 100%", "Paint", "Edit palette", "Clear")),
                    "Unexpected Texture HUD after ordinary editor close: " + hud.controls());
        });
        openInspector();
        step("verify the discarded order was not saved", client -> require(menu(client).pigments.swatches().equals(saved.get(0).tones()),
                "Reopening the personal palette retained an unsaved move"));
        reorderMiddleSwatch();
        clickControl("remove the moved swatch", 130, 128);
        step("verify the shortened draft", client -> {
            var faces = new ArrayList<>(expected);
            faces.remove(movedSwatch + 1);
            expected = List.copyOf(faces);
            require(menu(client).pigments.swatches().equals(expected), "Remove did not delete the moved swatch");
        });
        checkDraftPlan("shortened");
        previewOutsideEditor(Blocks.OAK_PLANKS);
        clickControl("save the edited personal palette", 188, 150);
        waitFor("Save to close the editor", client -> ClientInput.screen(client) == null);
        server("verify Save updated the same physical palette and kept the draft preview", player -> {
            var lock = PlayerWand.get(player).paintLock;
            var active = PaintMaterials.palette(player, player.getMainHandItem(), lock.anchorState());
            require(PaletteItem.getId(active).equals(saved.get(0).id()) && PigmentPalette.tones(active).equals(expected)
                    && PaintService.plan(player, lock).equals(expectedPlan), "Saved palette or server plan differs from the draft");
            saved.set(0, new SavedPalette(PaletteItem.getId(active), expected, saved.get(0).source()));
        });
        waitFor("the same preview after closing the editor", client -> sameLock() && PaintClient.changes().equals(expectedPlan));
        step("verify saving restores normal locked Texture HUD controls including Paint", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().isEmpty(), "Saving the palette must not add centered HUD text: " + hud.center());
            require(hud.controls().equals(List.of("Amount 100%", "Paint", "Edit palette", "Clear")),
                    "Unexpected Texture HUD after saving palette: " + hud.controls());
        });
        server("equip the saved oak palette temporarily", player -> {
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                if (!saved.get(1).id().equals(PaletteItem.getId(player.getInventory().getItem(slot)))) continue;
                offhandSlot = slot;
                var oak = player.getInventory().getItem(slot);
                player.getInventory().setItem(slot, player.getOffhandItem());
                player.setItemInHand(InteractionHand.OFF_HAND, oak);
                player.inventoryMenu.broadcastChanges();
                expectedPlan = PaintService.plan(player, PlayerWand.get(player).paintLock);
                return;
            }
            throw new AssertionError("Could not equip the physical oak palette");
        });
        awaitChangedPlan("offhand oak");
        server("return the offhand palette to its slot", player -> {
            var oak = player.getOffhandItem();
            player.setItemInHand(InteractionHand.OFF_HAND, player.getInventory().getItem(offhandSlot));
            player.getInventory().setItem(offhandSlot, oak);
            player.inventoryMenu.broadcastChanges();
            var lock = PlayerWand.get(player).paintLock;
            require(PaletteItem.getId(PaintMaterials.palette(player, player.getMainHandItem(), lock.anchorState())).equals(saved.get(0).id()),
                    "Removing the offhand palette lost the picked stone palette");
            expectedPlan = PaintService.plan(player, lock);
        });
        awaitChangedPlan("restored stone");
        openInspector();
        chooseRow("Automatic again", 35);
        waitFor("the built-in wall preview to return", client -> sameLock() && PaintClient.changes().equals(automaticPlan));
        step("close the inspector", client -> client.player.closeContainer());
    }

    private void exerciseHudAndUndo() {
        waitFor("the inspector to close before HUD and undo checks", client -> ClientInput.screen(client) == null && sameLock());
        step("verify locked Texture HUD shows live amount percentage only in the bottom-right HUD", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().isEmpty(), "Locked Texture HUD must not show centered Amount or Aim text: " + hud.center());
            require(hud.controls().equals(List.of("Amount 100%", "Paint", "Edit palette", "Clear")),
                    "Unexpected locked Texture bottom-right HUD controls: " + hud.controls());
        });
        step("scroll down to decrease Texture amount in place", client -> ClientInput.scroll(client, -1));
        step("verify scrolling down updated the bottom-right HUD percentage in place", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().isEmpty(), "Scrolling Texture amount must not add centered HUD text: " + hud.center());
            require(hud.controls().equals(List.of("Amount 95%", "Paint", "Edit palette", "Clear")),
                    "Scrolling down did not update bottom-right Amount in place: " + hud.controls());
        });
        step("scroll back up to restore Texture amount in place", client -> ClientInput.scroll(client, 1));
        step("verify scrolling up restored the bottom-right HUD percentage in place", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.controls().equals(List.of("Amount 100%", "Paint", "Edit palette", "Clear")),
                    "Scrolling up did not restore bottom-right Amount in place: " + hud.controls());
        });
        step("right press to confirm painting the oak wall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release confirm", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("confirmed paint to release the lock", client -> !PaintClient.locked());
        server("verify the oak wall was painted", player -> {
            for (BlockPos cell : lockedCells) {
                require(player.level().getBlockState(cell) == automaticPlan.getOrDefault(cell, Blocks.OAK_PLANKS.defaultBlockState()),
                        "Confirmed oak paint diverged at " + cell);
            }
        });
        step("aim at the sky to verify no Aim at a surface HUD text", client -> {
            savedPitch = client.player.getXRot();
            client.player.setXRot(-85);
            client.player.xRotO = -85;
        });
        waitFor("aiming at the sky to clear hover selection", client -> PaintClient.selection() == null);
        step("verify sky-aiming HUD omits Aim at a surface and preserves contextual controls", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().isEmpty(), "Sky-aiming Texture HUD must not show Aim at a surface: " + hud.center());
            require(hud.controls().equals(List.of("Edit palette")),
                    "Sky-aiming Texture HUD should preserve Edit palette control: " + hud.controls());
            client.player.setXRot(savedPitch);
            client.player.xRotO = savedPitch;
        });
        waitFor("aiming back at the remembered oak wall", client -> PaintClient.showingRemembered() && PaintClient.selection() != null);
        step("right press to recall lock for preview-only changes", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release recall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("preview-only recall lock", client -> PaintClient.locked());
        step("make preview-only scroll adjustments", client -> {
            ClientInput.scroll(client, -1);
            ClientInput.scroll(client, 1);
        });
        step("press Clear to cancel preview-only lock", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.PRESS, 0));
        step("release Clear", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.RELEASE, 0));
        waitFor("Clear to release preview-only lock", client -> !PaintClient.locked());
        step("right press to lock again before undo", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release lock before undo", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("re-lock before undo", client -> PaintClient.locked());
        step("press Undo while locked", client -> ClientInput.key(client, InputConstants.KEY_U, 'u', InputConstants.PRESS, 0));
        step("release Undo", client -> ClientInput.key(client, InputConstants.KEY_U, 'u', InputConstants.RELEASE, 0));
        waitFor("undo while locked to clear stale lock and preview", client -> !PaintClient.locked() && PaintClient.changes().isEmpty());
        server("verify one undo restored the entire painted oak wall", player -> {
            require(PlayerWand.get(player).paintLock == null, "Server lock must be cleared after undo");
            for (BlockPos cell : lockedCells) {
                require(player.level().getBlockState(cell).is(Blocks.OAK_PLANKS), "One undo did not restore " + cell);
            }
        });
        waitFor("remembered hover on the restored oak wall", client -> PaintClient.showingRemembered() && PaintClient.selection() != null);
        step("right press to recall and lock the restored oak wall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release recall after undo", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("re-locked oak wall after undo to show the full preview", client -> sameLock() && PaintClient.changes().equals(automaticPlan));
        step("right press to confirm repaint after undo", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release repaint confirm", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("repainted oak wall to release lock", client -> !PaintClient.locked());
        server("verify repainting after undo applied the full oak plan", player -> {
            for (BlockPos cell : lockedCells) {
                require(player.level().getBlockState(cell) == automaticPlan.getOrDefault(cell, Blocks.OAK_PLANKS.defaultBlockState()),
                        "Repaint after undo diverged at " + cell);
            }
        });
        step("press Undo to restore the repainted oak wall", client -> ClientInput.key(client, InputConstants.KEY_U, 'u', InputConstants.PRESS, 0));
        step("release second Undo", client -> ClientInput.key(client, InputConstants.KEY_U, 'u', InputConstants.RELEASE, 0));
        waitFor("client to receive restored oak blocks after second undo", client ->
                lockedCells.stream().allMatch(cell -> client.level.getBlockState(cell).is(Blocks.OAK_PLANKS)));
        server("verify second undo restored the entire oak wall", player -> {
            for (BlockPos cell : lockedCells) {
                require(player.level().getBlockState(cell).is(Blocks.OAK_PLANKS), "Second undo did not restore " + cell);
            }
        });
    }

    private void moveToWall(String label, int offset) {
        var sample = SAMPLE.east(offset);
        var camera = CAMERA.add(offset, 0, 0);
        server("move player in front of " + label, player -> player.teleportTo(camera.x, camera.y, camera.z));
        waitFor("the client to arrive at " + label, client -> client.player.position().distanceToSqr(camera) < .04);
        step("aim at " + label, client -> {
            Vec3 aim = Vec3.atCenterOf(sample).add(0, 0, -.498).subtract(client.player.getEyePosition());
            client.player.setYRot((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            client.player.setXRot((float) -Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance())));
            client.player.yRotO = client.player.getYRot();
            client.player.xRotO = client.player.getXRot();
        });
    }

    private void exerciseWallHistory() {
        // Paint Wall 2 (oak) into mixed blocks.
        waitFor("remembered oak hover before painting Wall 2", client -> PaintClient.showingRemembered()
                && PaintClient.selection() != null && PaintClient.selection().cells().size() == 384);
        step("right press to recall Wall 2", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release Wall 2 recall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("Wall 2 lock", client -> PaintClient.locked() && PaintClient.selection().cells().size() == 384);
        step("right press to paint Wall 2", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release Wall 2 paint", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("Wall 2 paint to finish", client -> !PaintClient.locked());

        // Move back to Wall 1 (stone), verify on-demand hover recall, and paint Wall 1 into mixed blocks.
        moveToWall("Wall 1 (stone)", 0);
        waitFor("on-demand remembered hover on Wall 1", client -> PaintClient.showingRemembered()
                && PaintClient.selection() != null && PaintClient.selection().cells().size() == 384);
        step("right press to recall Wall 1", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release Wall 1 recall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("Wall 1 recall lock", client -> PaintClient.locked() && PaintClient.selection().cells().size() == 384);
        step("right press to paint Wall 1", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release Wall 1 paint", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("Wall 1 paint to finish", client -> !PaintClient.locked());

        // Return to mixed Wall 2 and verify A/B/A recall recovers all 384 cells.
        moveToWall("Wall 2 (oak)", 40);
        waitFor("on-demand remembered hover on mixed Wall 2", client -> PaintClient.showingRemembered()
                && PaintClient.selection() != null && PaintClient.selection().cells().size() == 384);
        step("right press to recall mixed Wall 2", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release mixed Wall 2 recall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("mixed Wall 2 recall lock", client -> PaintClient.locked() && PaintClient.selection().cells().size() == 384);
        step("press Clear after mixed Wall 2 recall", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.PRESS, 0));
        step("release Clear after mixed Wall 2 recall", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.RELEASE, 0));
        waitFor("mixed Wall 2 lock to clear", client -> !PaintClient.locked());

        // Return to Wall 1 so the player saves standing in front of Wall 1.
        moveToWall("Wall 1 (stone)", 0);
        waitFor("remembered hover on mixed Wall 1 before world save", client -> PaintClient.showingRemembered()
                && PaintClient.selection() != null && PaintClient.selection().cells().size() == 384);
    }

    private void exerciseWallHistoryAfterReload() {
        step("aim at mixed Wall 1 after reload", client -> {
            Vec3 aim = Vec3.atCenterOf(SAMPLE).add(0, 0, -.498).subtract(client.player.getEyePosition());
            client.player.setYRot((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            client.player.setXRot((float) -Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance())));
            client.player.yRotO = client.player.getYRot();
            client.player.xRotO = client.player.getXRot();
        });
        waitFor("persisted remembered hover on mixed Wall 1 after reload", client -> PaintClient.showingRemembered()
                && PaintClient.selection() != null && PaintClient.selection().cells().size() == 384);
        step("right press to recall persisted Wall 1", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release persisted Wall 1 recall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("persisted Wall 1 lock", client -> PaintClient.locked() && PaintClient.selection().cells().size() == 384);
        step("press Clear on persisted Wall 1", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.PRESS, 0));
        step("release Clear on persisted Wall 1", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.RELEASE, 0));
        waitFor("persisted Wall 1 lock to clear", client -> !PaintClient.locked());

        // Shift+right-click on mixed Wall 1 must perform a fresh scan (fewer than 384 cells due to mixed painted blocks).
        // Aim at a neighboring block on Wall 1 to clear Clear's hover suppression before sampling Shift hover.
        step("hold Shift and shift aim on mixed Wall 1", client -> {
            shift = true;
            client.options.keyShift.setDown(true);
            client.player.setShiftKeyDown(true);
            Vec3 aim = Vec3.atCenterOf(SAMPLE.east()).add(0, 0, -.498).subtract(client.player.getEyePosition());
            client.player.setYRot((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            client.player.setXRot((float) -Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance())));
            client.player.yRotO = client.player.getYRot();
            client.player.xRotO = client.player.getXRot();
        });
        waitFor("Shift hover to switch to fresh scan", client -> !PaintClient.showingRemembered()
                && PaintClient.selection() != null && PaintClient.selection().cells().size() < 384);
        step("Shift+right press for fresh scan", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release Shift+right press", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("Shift fresh scan lock with fewer than 384 cells", client -> PaintClient.locked()
                && PaintClient.selection() != null && PaintClient.selection().cells().size() < 384);
        step("release Shift and Clear fresh lock", client -> {
            shift = false;
            client.options.keyShift.setDown(false);
            client.player.setShiftKeyDown(false);
            ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.PRESS, 0);
        });
        step("release Clear after fresh lock", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.RELEASE, 0));
        waitFor("fresh lock to clear", client -> !PaintClient.locked());

        // Also verify Wall 2 persisted across the world reload.
        moveToWall("Wall 2 (oak) after reload", 40);
        waitFor("persisted remembered hover on mixed Wall 2 after reload", client -> PaintClient.showingRemembered()
                && PaintClient.selection() != null && PaintClient.selection().cells().size() == 384);
        step("right press to recall persisted Wall 2", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release persisted Wall 2 recall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("persisted Wall 2 lock", client -> PaintClient.locked() && PaintClient.selection().cells().size() == 384);
        step("press Clear on persisted Wall 2", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.PRESS, 0));
        step("release Clear on persisted Wall 2", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.RELEASE, 0));
        waitFor("persisted Wall 2 lock to clear", client -> !PaintClient.locked());
    }

    private void exerciseSurvivalAutomatic() {
        int offset = 80;
        var sample = SAMPLE.east(offset);
        var wall = Blocks.STONE.defaultBlockState();
        server("stage a Survival wall with a fresh brush and empty offhand", player -> {
            player.getInventory().clearContent();
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Compat.getItemById("wands:paintbrush")));
            player.getInventory().setItem(2, new ItemStack(Items.DIAMOND_PICKAXE));
            PlayerWand.get(player).player_data.putIntArray("Tools", new int[]{2});
            player.giveExperiencePoints(300);
            for (int i = 0; i < 20; i++) PaintService.adjust(player, player.getMainHandItem(), WandKeys.PAINT_INTENSITY_UP);
            player.level().setBlockAndUpdate(BlockPos.containing(CAMERA.add(offset, -1, 0)), Blocks.SMOOTH_STONE.defaultBlockState());
            for (int x = -12; x < 20; x++) for (int y = -1; y < 11; y++)
                player.level().setBlockAndUpdate(sample.offset(x, y, 0), wall);
            player.inventoryMenu.broadcastChanges();
        });
        moveToWall("unpainted Survival stone", offset);
        waitFor("the empty-handed Survival brush to target the north stone face", client -> !client.player.getAbilities().instabuild
                && client.player.getOffhandItem().isEmpty() && PaintClient.selection() != null
                && PaintClient.selection().anchor().equals(sample) && PaintClient.selection().face() == Direction.NORTH);
        step("lock the Survival preview", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release the lock gesture", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("the server-confirmed Survival lock", client -> PaintClient.locked() && !PaintClient.changes().isEmpty());
        step("record Survival preview before changing the Texture window", client -> {
            lockedCells = List.copyOf(PaintClient.selection().cells());
            previousPlan = Map.copyOf(PaintClient.changes());
            expected = Pigments.ramp(wall, Direction.NORTH, PaintStyle.TEXTURE);
        });
        openInspector();
        waitFor("the entire unfiltered, unavailable stone face ramp", client -> {
            var menu = menu(client);
            if (!menu.pigments.swatches().equals(expected)) return false;
            for (int i = 0; i < expected.size(); i++) if (menu.availableCount(i) != 0) return false;
            return true;
        });
        frame("survival-automatic-empty", image -> checkStockMarkers(image, null));
        clickControl("expand the Survival working ramp", 169, 44);
        waitFor("four working tones with the same locked Survival wall", client -> menu(client).textureSwatches().size() == 4
                && sameLock() && !PaintClient.changes().equals(previousPlan));
        server("stock a planned automatic tone across three material holders", player -> {
            expectedPlan = PaintService.plan(player, PlayerWand.get(player).paintLock);
            stockedTone = expectedPlan.values().stream().map(state -> state.getBlock().asItem())
                    .filter(item -> item != Items.COBBLESTONE) // A plain pickaxe returns cobblestone from the original wall.
                    .collect(java.util.stream.Collectors.groupingBy(item -> item, java.util.stream.Collectors.counting()))
                    .entrySet().stream().max(Map.Entry.comparingByValue()).filter(entry -> entry.getValue() > 3)
                    .orElseThrow(() -> new AssertionError("Need a planned swatch with a shortage")).getKey();
            player.getInventory().setItem(3, new ItemStack(stockedTone));
            var shulker = new ItemStack(Items.SHULKER_BOX);
            var contents = Compat.get_shulker_contents(shulker);
            contents.set(6, new ItemStack(stockedTone));
            Compat.set_shulker_contents(shulker, contents);
            player.setItemInHand(InteractionHand.OFF_HAND, shulker);
            var bag = new ItemStack(Compat.getItemById("wands:magic_bag_1"));
            MagicBagItem.setItem(bag, new ItemStack(stockedTone), player.level());
            require(MagicBagItem.inc(bag, 1), "Could not stock the magic bag");
            player.getInventory().setItem(5, bag);
        });
        waitFor("live stock with every missing tone still in order", client -> {
            var menu = menu(client);
            if (!sameLock() || !PaintClient.changes().equals(expectedPlan) || !menu.pigments.swatches().equals(expected)) return false;
            int stocked = 0;
            for (int i = 0; i < expected.size(); i++) {
                boolean available = Pigments.state(expected.get(i)).getBlock().asItem() == stockedTone;
                if (menu.availableCount(i) != (available ? 3 : 0)) return false;
                if (available) stocked++;
            }
            return stocked > 0 && stocked < expected.size();
        });
        frame("survival-automatic-stock", image -> checkStockMarkers(image, stockedTone));
        server("preview and stock readouts preserve every holder", player -> {
            var inventory = player.getInventory();
            require(inventory.getItem(3).getCount() == 1 && Compat.get_shulker_contents(player.getOffhandItem()).get(6).getCount() == 1
                    && MagicBagItem.getTotal(inventory.getItem(5)) == 1 && player.getOffhandItem().is(Items.SHULKER_BOX)
                    && PaintService.automatic(player, player.getMainHandItem(), PlayerWand.get(player).paintLock)
                    && lockedCells.stream().allMatch(pos -> player.level().getBlockState(pos) == wall),
                    "Automatic preview spent material or painted a block");
        });
        step("close Survival inspector", client -> client.player.closeContainer());
        waitFor("the stocked wall preview", client -> ClientInput.screen(client) == null && sameLock()
                && PaintClient.changes().equals(expectedPlan));
        step("confirm the Survival wall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release Survival confirmation", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("Survival confirmation to release the lock", client -> !PaintClient.locked());
        server("only the three paid-for blocks were applied", player -> {
            int painted = 0;
            for (var cell : lockedCells) {
                var actual = player.level().getBlockState(cell);
                if (actual == wall) continue;
                require(actual == expectedPlan.get(cell) && actual.getBlock().asItem() == stockedTone,
                        "Paint supplied an unavailable or unplanned block at " + cell);
                painted++;
            }
            var inventory = player.getInventory();
            int loose = inventory.countItem(stockedTone);
            int boxed = Compat.get_shulker_contents(player.getOffhandItem()).stream().filter(stack -> stack.is(stockedTone))
                    .mapToInt(ItemStack::getCount).sum();
            int bagged = MagicBagItem.getTotal(inventory.getItem(5));
            require(painted == 3 && loose == 0
                    && player.getOffhandItem().is(Items.SHULKER_BOX)
                    && boxed == 0 && inventory.getItem(5).getItem() instanceof MagicBagItem && bagged == 0,
                    "Survival should paint three blocks and spend one " + stockedTone + " per holder: painted=" + painted
                            + ", loose=" + loose + ", shulker=" + boxed + ", bag=" + bagged);
        });
    }

    private void exerciseStandalonePalette() {
        int offset = 80;
        var sample = SAMPLE.east(offset);
        var log = Blocks.OAK_LOG.defaultBlockState().setValue(
                net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z);
        var endGrain = Pigments.appearance(log, Direction.NORTH);
        server("equip a standalone Palette opposite the cut end of an oak log", player -> {
            player.getInventory().clearContent();
            player.getInventory().setSelectedSlot(0);
            var stock = new ItemStack(Items.EMERALD_BLOCK, 19);
            stock.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Studio reserve"));
            player.getInventory().setItem(9, stock);
            player.getInventory().setItem(10, new ItemStack(Items.EMERALD_BLOCK, 12));
            var shulker = new ItemStack(Items.SHULKER_BOX);
            var contents = Compat.get_shulker_contents(shulker);
            for (int i = 0; i < contents.size(); i++) contents.set(i, new ItemStack(PhysicalPaletteEditor.catalog().get(i)));
            Compat.set_shulker_contents(shulker, contents);
            player.setItemInHand(InteractionHand.OFF_HAND, shulker);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Compat.getItemById("wands:palette")));
            player.connection.send(new ClientboundSetHeldSlotPacket(0));
            player.level().setBlockAndUpdate(sample, log);
            player.inventoryMenu.broadcastChanges();
        });
        moveToWall("the north-facing log end", offset);
        waitFor("the Palette and log face under the crosshair", client -> client.player.getMainHandItem().getItem() instanceof PaletteItem
                && client.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getBlockPos().equals(sample) && hit.getDirection() == Direction.NORTH
                && client.level.getBlockState(sample).equals(log));
        step("press J to open the blank Palette", client -> ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.PRESS, 0));
        step("release J", client -> ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.RELEASE, 0));
        waitFor("the empty editor before the first sample", client -> ClientInput.screen(client) instanceof PaletteScreen
                && menu(client).physical != null && menu(client).physical.swatches().isEmpty());
        frame("physical-palette-empty", image -> {
            locatePhysicalPanel(image);
            require(tileBorder(image, SWATCH_LEFT + 3, SWATCH_TOP) == 0x33322f,
                    "The empty add slot must start at the left edge of the Pattern dropdown");
        });
        server("verify the open physical Palette remains bound to the held item", player ->
                require(player.containerMenu instanceof PaletteMenu palette && palette.physical != null && palette.stillValid(player),
                        "The server closed or invalidated the physical Palette; menu=" + player.containerMenu
                                + ", held=" + player.getMainHandItem() + ", alive=" + player.isAlive()));
        exerciseCatalogSearch();
        closePhysicalEditor();
        server("put away the stocked catalog test shulker before sampling in Survival", player -> {
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.inventoryMenu.broadcastChanges();
        });
        usePhysicalPalette("sample the log end");
        waitFor("the visible standalone editor opened by sampling", client -> ClientInput.screen(client) instanceof PaletteScreen);
        step("verify a single right-click sampled oak and generated the stocked gradient", client -> {
            var editor = menu(client).physical;
            var swatches = editor.swatches();
            require(endGrain.equals(editor.source) && editor.history().equals(List.of(endGrain))
                            && PaletteItem.getMode(editor.draft) == PaletteItem.PaletteMode.VERTICAL_GRADIENT
                            && swatches.size() == 1 && swatches.getFirst().is(Items.EMERALD_BLOCK),
                    "Sampling the log must immediately show its end grain and a gradient of available materials");
        });
        frame("physical-palette-inventory-only", image -> checkSampleHeader(image, endGrain));
        clickControl("uncheck Inventory only to refit the log sample to the full atlas", 226, 42);
        waitFor("the full log ramp to reach both draft and held Palette", client ->
                menu(client).physical.swatches().size() > 1 && PigmentPalette.tones(client.player.getMainHandItem()).size()
                    == menu(client).physical.swatches().size());
        step("verify the cut-end suggestion and ordered hover items", client -> {
            var state = client.player.getMainHandItem();
            var editor = menu(client).physical;
            require(editor != null && endGrain.equals(editor.source), "Palette did not sample the exact log orientation and face");
            sampledBlocks = editor.swatches().stream().map(ItemStack::getItem).toList();
            require(sampledBlocks.size() >= 2 && sampledBlocks.size() <= 7, "Expected a short ordered log-end suggestion");
            checkTooltip(state, sampledBlocks);
        });
        server("supply eight of the first log-gradient block", player ->
                player.getInventory().setItem(11, new ItemStack(sampledBlocks.getFirst(), 8)));
        waitFor("the log gradient to show owned and missing blocks", client -> {
            var menu = menu(client);
            return menu.availableCount(0) >= 8 && menu.availableCount(sampledBlocks.size() - 1) == 0;
        });
        step("clear the pointer for the sampled gradient capture", client -> moveCursor(client, -5, 5));
        frame("physical-palette-auto-log-end", image -> {
            checkSampleHeader(image, endGrain);
            for (int i = 0; i < sampledBlocks.size(); i++) {
                int x = SWATCH_LEFT + SWATCH_STEP * i;
                Item item = sampledBlocks.get(i);
                boolean owned = item == sampledBlocks.getFirst() || item == Items.EMERALD_BLOCK;
                require(tileBorder(image, x + 4, SWATCH_TOP + 19) == (owned ? 0x417040 : 0xa2413e),
                        "Incorrect stock indicator beneath swatch " + item);
                if (!owned) {
                    require(tileBorder(image, x + 12, SWATCH_TOP + 2) == 0xa2413e
                                    && tileBorder(image, x + 14, SWATCH_TOP + 2) == 0xffffff
                                    && tileBorder(image, x + 14, SWATCH_TOP + 6) == 0xffffff,
                            "Missing block should have a visible exclamation mark on its swatch: " + item);
                }
            }
            require(tileBorder(image, SWATCH_LEFT + SWATCH_STEP * sampledBlocks.size() + 3, SWATCH_TOP) == 0x33322f,
                    "The outlined add slot should follow the generated swatches");
        });
        closePhysicalEditor();
        // Keep a different block under the crosshair while J opens the current Palette.
        server("replace the pointed log with bricks", player -> player.level().setBlockAndUpdate(sample, Blocks.BRICKS.defaultBlockState()));
        waitFor("the brick block under the crosshair", client -> client.level.getBlockState(sample).is(Blocks.BRICKS));
        step("press J on the brick wall", client -> ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.PRESS, 0));
        step("release J", client -> ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.RELEASE, 0));
        checkPhysicalReopen(endGrain);
        frame("physical-palette-j-retains-log-sample", image -> checkSampleHeader(image, endGrain));
        closePhysicalEditor();
        step("look up into open sky", client -> {
            client.player.setXRot(-90);
            client.player.xRotO = -90;
        });
        waitFor("the crosshair to miss all blocks", client -> client.hitResult != null
                && client.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.MISS);
        usePhysicalPalette("open the current Palette in air");
        checkPhysicalReopen(endGrain);
        closePhysicalEditor();
        moveToWall("the bricks", offset);
        waitFor("the bricks to be targeted again", client -> client.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getBlockPos().equals(sample) && hit.getDirection() == Direction.NORTH);
        usePhysicalPalette("sample the brick face");
        waitFor("the physical Palette to remember both samples", client -> ClientInput.screen(client) instanceof PaletteScreen
                && menu(client).physical != null && menu(client).physical.history().size() == 2);
        step("check the next sample remembered the full-atlas preference", client -> require(
                menu(client).physical.swatches().stream().anyMatch(stack -> !stack.is(Items.EMERALD_BLOCK)),
                "Full-atlas sampling preference was lost after reopening the Palette"));
        clickControl("recent samples", 242, 16);
        waitFor("the log end in the second history entry", client ->
                menu(client).physical.view == net.nicguzzo.wands.menues.PhysicalPaletteEditor.Page.HISTORY
                        && menu(client).physical.choices().get(1).equals(endGrain));
        frame("physical-palette-sample-history", this::locatePhysicalPanel);
        clickControl("recall the oak log end", 151, 47);
        waitFor("the recalled log suggestion", client -> ClientInput.screen(client) instanceof PaletteScreen
                && menu(client).physical.view == net.nicguzzo.wands.menues.PhysicalPaletteEditor.Page.EDIT
                && endGrain.equals(menu(client).physical.source));
        searchCatalog("emerald");
        step("press the stocked emerald block in the Inventory catalog", client -> {
            moveCursor(client, GRID_X, GRID_Y);
            mouseButton(client, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
        });
        step("drag the catalog reference onto the outlined slot", client ->
                moveCursor(client, SWATCH_LEFT + SWATCH_STEP * sampledBlocks.size() + 8, SWATCH_TOP + 8));
        step("release the inventory catalog block into the outline", client ->
                mouseButton(client, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE));
        waitFor("one new emerald swatch with twelve usable blocks", client -> {
            var menu = menu(client);
            var swatches = menu.physical.swatches();
            return swatches.size() == sampledBlocks.size() + 1 && swatches.getLast().is(Items.EMERALD_BLOCK)
                    && swatches.getLast().getCount() == 1 && menu.availableCount(swatches.size() - 1) == 12;
        });
        server("verify the appended reference and both real emerald stacks", player -> {
            var menu = (PaletteMenu) player.containerMenu;
            var named = player.getInventory().getItem(9);
            var reference = menu.physical.swatches().getLast();
            var ordinary = player.getInventory().getItem(10);
            require(menu.slots.isEmpty() && menu.getCarried().isEmpty()
                            && ItemStack.isSameItemSameComponents(reference, Items.EMERALD_BLOCK.getDefaultInstance())
                            && reference.getCount() == 1 && named.is(Items.EMERALD_BLOCK) && named.getCount() == 19
                            && named.getHoverName().getString().equals("Studio reserve")
                            && ordinary.is(Items.EMERALD_BLOCK) && ordinary.getCount() == 12,
                    "An Inventory catalog drop must add one block reference and preserve the player's named and ordinary stock");
        });
        step("move away from the appended swatch", client -> moveCursor(client, -5, 5));
        frame("physical-palette-inventory-drop", this::locatePhysicalPanel);
        step("include the new emerald swatch in the Saved tooltip check", client ->
                sampledBlocks = menu(client).physical.swatches().stream().map(ItemStack::getItem).toList());
        clickControl("open the Pattern dropdown", 60, 42);
        step("verify opening the pattern list leaves Gradient selected", client -> require(
                PaletteItem.getMode(menu(client).physical.draft) == PaletteItem.PaletteMode.VERTICAL_GRADIENT,
                "Opening the Pattern dropdown changed the draft before an option was selected"));
        frame("physical-palette-pattern-dropdown", image -> {});
        clickControl("dismiss Pattern over Save as New Palette", 210, 180);
        step("check the dropdown dismissal left the draft open", client ->
                require(ClientInput.screen(client) instanceof PaletteScreen
                                && menu(client).physical.swatches().size() == sampledBlocks.size()
                                && client.player.getInventory().getItem(1).isEmpty(),
                        "The outside click also activated Save as New Palette"));
        clickControl("open Pattern after dismissing it", 60, 42);
        clickControl("select Random", 60, 60);
        waitFor("the Random pattern", client -> PaletteItem.getMode(menu(client).physical.draft) == PaletteItem.PaletteMode.RANDOM);
        clickControl("reopen the Pattern dropdown", 60, 42);
        clickControl("select Vertical gradient", 60, 92);
        waitFor("the vertical gradient", client -> PaletteItem.getMode(menu(client).physical.draft) == PaletteItem.PaletteMode.VERTICAL_GRADIENT
                && !PaletteItem.horizontal(menu(client).physical.draft));
        clickControl("open Pattern to choose the other gradient direction", 60, 42);
        clickControl("select Horizontal gradient", 60, 108);
        waitFor("the horizontal gradient", client -> PaletteItem.getMode(menu(client).physical.draft) == PaletteItem.PaletteMode.VERTICAL_GRADIENT
                && PaletteItem.horizontal(menu(client).physical.draft));
        clickControl("reverse the gradient using its icon", 163, 42);
        waitFor("a single click to reverse the order", client -> PaletteItem.reversed(menu(client).physical.draft));
        frame("physical-palette-reverse-tooltip", image -> {});
        step("move the pointer outside the editor for a clear layout capture", client -> {
            ClientInput.clearToasts(client);
            moveCursor(client, -5, 5);
        });
        frame("physical-palette-editor", this::locatePhysicalPanel);
        waitFor("the swatch to show twelve usable emerald blocks", client ->
                menu(client).availableCount(sampledBlocks.size() - 1) == 12);
        step("hover the emerald swatch", client ->
                moveCursor(client, SWATCH_LEFT + (sampledBlocks.size() - 1) * SWATCH_STEP + 8, SWATCH_TOP + 8));
        frame("physical-palette-swatch-tooltip", image -> {});
        clickControl("save a separate physical Palette", 210, 180);
        waitFor("the separate Saved Palette in the adjacent hotbar slot", client -> ClientInput.screen(client) == null
                && client.player.getInventory().getItem(1).getItem() instanceof PaletteItem);
        step("check the hotbar icons and the Saved hover blocks", client -> {
            var automatic = client.player.getMainHandItem();
            var copy = client.player.getInventory().getItem(1);
            require(PaletteItem.isAutomatic(automatic) && automatic.hasFoil() && !PaletteItem.isAutomatic(copy) && !copy.hasFoil(),
                    "Sampled Automatic and Saved should have different item states and glint");
            require(PaletteItem.getMode(copy) == PaletteItem.PaletteMode.VERTICAL_GRADIENT
                            && PaletteItem.horizontal(copy) && PaletteItem.reversed(copy),
                    "Save must keep the selected Gradient pattern, horizontal direction and reverse order");
            checkTooltip(copy, sampledBlocks);
            var colors = copy.get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
            var faces = PigmentPalette.tones(copy);
            require(colors != null && colors.colors().size() == Math.min(3, faces.size()), "Saved icon has no swatch-color strip");
            for (int i = 0; i < colors.colors().size(); i++) {
                int j = faces.size() <= 3 ? i : i * (faces.size() - 1) / 2;
                require((colors.colors().get(i) & 0xffffff) == (Pigments.rgb(faces.get(j)) & 0xffffff),
                        "Saved strip color does not match its stored face " + faces.get(j));
            }
        });
        frame("physical-palette-automatic-and-saved-hotbar", image -> {});
        step("press the inventory key", client -> ClientInput.key(client, InputConstants.KEY_E, 'e', InputConstants.PRESS, 0));
        step("release the inventory key", client -> ClientInput.key(client, InputConstants.KEY_E, 'e', InputConstants.RELEASE, 0));
        waitFor("the Survival inventory screen", client -> ClientInput.screen(client) instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen);
        step("hover the Saved Palette in the second hotbar slot", client -> {
            var window = client.getWindow();
            var savedSlot = client.player.inventoryMenu.slots.stream()
                    .filter(slot -> slot.getItem() == client.player.getInventory().getItem(1)).findFirst().orElseThrow();
            int x = (window.getGuiScaledWidth() - 176) / 2 + savedSlot.x + 8;
            int y = (window.getGuiScaledHeight() - 166) / 2 + savedSlot.y + 8;
            ClientInput.move(client, x * (double) window.getScreenWidth() / window.getGuiScaledWidth(),
                    y * (double) window.getScreenHeight() / window.getGuiScaledHeight());
        });
        frame("physical-palette-saved-inventory-tooltip", image -> {});
    }

    private void exerciseCatalogSearch() {
        exerciseGridPages("Inventory", "inventory-grid", true);
        searchCatalog("emerald");
        captureGrid("inventory-search", true, false);
        clickControl("add the filtered emerald block from Inventory", GRID_X, GRID_Y);
        waitFor("one emerald catalog reference", client -> {
            var swatches = menu(client).physical.swatches();
            return swatches.size() == 1 && swatches.getFirst().is(Items.EMERALD_BLOCK);
        });
        searchCatalog("minecraft:diamond_block");
        clickControl("click the empty filtered Inventory results", GRID_X, GRID_Y);
        step("verify unavailable diamonds could not be selected in Inventory", client ->
                require(menu(client).physical.swatches().size() == 1, "Inventory search offered an unowned diamond block"));
        clickControl("open All Blocks with the same diamond search", 116, 107);
        captureGrid("catalog-search", true, false);
        step("press the catalog-only diamond block", client -> {
            moveCursor(client, GRID_X, GRID_Y);
            mouseButton(client, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
        });
        step("drag the catalog block into the outline after emerald", client -> {
            require(menu(client).physical.swatches().size() == 1, "Starting a catalog drag added the swatch before release");
            moveCursor(client, SWATCH_LEFT + SWATCH_STEP + 8, SWATCH_TOP + 8);
        });
        step("release the catalog block into the outline", client ->
                mouseButton(client, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE));
        waitFor("the atlas-only diamond block to join the draft", client -> {
            var swatches = menu(client).physical.swatches();
            return swatches.size() == 2 && swatches.getLast().is(Items.DIAMOND_BLOCK);
        });
        server("verify both catalog picks and the unchanged real inventory", player -> {
            var menu = (PaletteMenu) player.containerMenu;
            var swatches = menu.physical.swatches();
            var inv = player.getInventory();
            require(swatches.size() == 2 && swatches.getFirst().is(Items.EMERALD_BLOCK)
                            && swatches.getLast().is(Items.DIAMOND_BLOCK) && menu.getCarried().isEmpty()
                            && inv.getItem(9).getCount() == 19 && inv.getItem(10).getCount() == 12
                            && inv.countItem(Items.DIAMOND_BLOCK) == 0, "Catalog picks must create only draft references");
        });
        searchCatalog("");
        exerciseGridPages("All Blocks", "all-blocks-grid", true);
        clickControl("show colors near the selected diamond swatch", 179, 107);
        exerciseGridPages("Nearby", "nearby-grid", false);
        step("record the nearby face at the start of the second page", client -> {
            var editor = menu(client).physical;
            var nearby = Pigments.nearest(editor.face(editor.selected), editor.side(), PAGE_SIZE * 2);
            require(nearby.size() > PAGE_SIZE, "The diamond swatch needs a second page of nearby colors");
            nearbySecondPageFace = nearby.get(PAGE_SIZE);
        });
        clickControl("open the second page of Nearby again", 263, PAGER_Y + 8);
        clickControl("add the first nearby block on the second page", GRID_X, GRID_Y);
        waitFor("the selected nearby face in the third swatch", client -> {
            var editor = menu(client).physical;
            return editor.swatches().size() == 3 && nearbySecondPageFace.equals(editor.face(2));
        });
        server("verify the server saved the exact nearby face as a draft reference", player -> {
            var menu = (PaletteMenu) player.containerMenu;
            require(menu.physical.swatches().size() == 3 && nearbySecondPageFace.equals(menu.physical.face(2))
                            && menu.getCarried().isEmpty() && player.getInventory().getItem(9).getCount() == 19,
                    "The Nearby choice must preserve its displayed face and leave the real inventory intact");
        });
    }

    private void exerciseGridPages(String tab, String captureName, boolean searchable) {
        captureGrid(captureName, searchable, false);
        clickControl("show the next " + tab + " page", 263, PAGER_Y + 8);
        captureGrid(captureName + "-page-two", searchable, true);
        clickControl("return to the first " + tab + " page", PAGER_X + 8, PAGER_Y + 8);
    }

    private void captureGrid(String name, boolean searchable, boolean secondPage) {
        step("check the search field and clear the pointer for " + name, client -> {
            var screen = (PaletteScreen) ClientInput.screen(client);
            require(menu(client).slots.isEmpty(), "The physical Palette exposed player inventory slots on " + name);
            var search = screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                    .filter(EditBox::isVisible).findFirst();
            require(search.isPresent() == searchable, "Unexpected search field visibility in " + name);
            if (searchable) {
                int left = (client.getWindow().getGuiScaledWidth() - 284) / 2;
                require(search.get().getX() == left + PAGER_X, "Search must align above the page controls in " + name);
            }
            moveCursor(client, -5, 5);
        });
        frame("physical-palette-" + name, image -> {
            locatePhysicalPanel(image);
            require(tileBorder(image, GRID_X - 8, GRID_Y - 8) == 0x9a9a9a, "Expected a block at the grid origin in " + name);
            require(tileBorder(image, PAGER_X, PAGER_Y) == (secondPage ? 0x33322f : 0x888888),
                    "The Previous button must reflect the current page in " + name);
        });
    }

    private void searchCatalog(String query) {
        clickControl("focus the catalog search field to the right of the grid", 226, 128);
        step("type the catalog query " + query, client -> {
            ClientInput.key(client, InputConstants.KEY_A, 'a', InputConstants.PRESS, InputConstants.MOD_CONTROL);
            ClientInput.key(client, InputConstants.KEY_A, 'a', InputConstants.RELEASE, InputConstants.MOD_CONTROL);
            if (query.isEmpty()) {
                ClientInput.key(client, InputConstants.KEY_BACKSPACE, '\b', InputConstants.PRESS, 0);
                ClientInput.key(client, InputConstants.KEY_BACKSPACE, '\b', InputConstants.RELEASE, 0);
            } else ClientInput.type(client, query);
        });
    }

    private void checkPhysicalReopen(Pigments.Face sampledFace) {
        waitFor("the standalone editor to reopen", client -> ClientInput.screen(client) instanceof PaletteScreen);
        step("verify reopening kept the prior sample and ordered swatches", client -> {
            var current = menu(client).physical;
            require(current != null && sampledFace.equals(current.source)
                            && current.swatches().stream().map(ItemStack::getItem).toList().equals(sampledBlocks),
                    "Opening the current Palette sampled a new face");
        });
    }

    private void locatePhysicalPanel(NativeImage image) {
        panel = locatePanel(image, 0x33322f, 284);
        require(panel.x + panel.width <= image.getWidth() && panel.y + 195 * panel.scale() <= image.getHeight(),
                "Part of the standalone Palette editor is outside the framebuffer");
    }

    private void checkSampleHeader(NativeImage image, Pigments.Face face) {
        locatePhysicalPanel(image);
        var sprite = Identifier.parse(face.texture());
        var texture = Identifier.fromNamespaceAndPath(sprite.getNamespace(), "textures/" + sprite.getPath() + ".png");
        try (var stream = Minecraft.getInstance().getResourceManager().open(texture);
             var reference = NativeImage.read(stream)) {
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    require(tileBorder(image, 107 + x, 8 + y) == (reference.getPixel(x, y) & 0xffffff),
                            "Sample header must display the clicked face " + face.texture());
                }
            }
        } catch (IOException failure) {
            throw new AssertionError("Unable to read sampled face " + texture, failure);
        }
    }

    private static void checkTooltip(ItemStack palette, List<Item> blocks) {
        var payload = palette.getItem().getTooltipImage(palette).orElse(null);
        require(payload instanceof net.nicguzzo.wands.items.PaletteTooltip tooltip
                        && tooltip.items().stream().map(ItemStack::getItem).toList().equals(blocks),
                "Hover tooltip must list all blocks in Palette order");
    }

    private void closePhysicalEditor() {
        step("close the standalone editor", client -> client.player.closeContainer());
        waitFor("the standalone editor to close", client -> ClientInput.screen(client) == null);
    }

    private void usePhysicalPalette(String action) {
        step("right press to " + action, client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release use", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
    }

    private void checkStockMarkers(NativeImage image, Item inStock) {
        panel = locatePanel(image);
        int source = expected.indexOf(Pigments.appearance(Blocks.STONE.defaultBlockState(), Direction.NORTH));
        int start = source / 10 * 10;
        boolean foundStock = false;
        for (int i = start; i < Math.min(start + 10, expected.size()); i++) {
            boolean available = Pigments.state(expected.get(i)).getBlock().asItem() == inStock;
            foundStock |= available;
            require(tileBorder(image, 22 + 23 * (i - start), 67) == (available ? 0x265b38 : 0x802d29),
                    "Wrong visible stock marker for " + expected.get(i).id());
        }
        require(inStock == null || foundStock, "The supplied swatch must be visible on the captured page");
    }

    private void reorderMiddleSwatch() {
        step("point to a middle swatch used across the wall", client -> {
            movedSwatch = (menu(client).pigments.swatches().size() - 1) / 2;
            moveCursor(client, 20 + movedSwatch * 23, 65);
        });
        pressAndRelease("middle swatch");
        clickControl("move the middle swatch right", 218, 128);
        step("verify the reordered draft", client -> {
            var faces = new ArrayList<>(saved.get(0).tones());
            java.util.Collections.swap(faces, movedSwatch, movedSwatch + 1);
            expected = List.copyOf(faces);
            require(menu(client).pigments.swatches().equals(expected), "Move right did not swap the chosen neighbors");
        });
        checkDraftPlan("reordered");
    }

    private boolean sameLock() {
        return PaintClient.locked() && PaintClient.selection().cells().equals(lockedCells);
    }

    private void previewOutsideEditor(Block surface) {
        step("read the wall plan for the edited swatches", client -> {
            var draft = menu(client).previewDraft();
            require(PigmentPalette.tones(draft).equals(expected), "Preview on Wall needs an edited draft");
            expectedPlan = PaintService.plan(client.player, PaintClient.selection(), null, draft);
            require(!expectedPlan.isEmpty(), "The edited wall must have visible changes");
        });
        clickControl("Preview on Wall", 190, 166);
        waitFor("the editor to close with the edited wall still visible", client -> ClientInput.screen(client) == null
                && sameLock() && PaintClient.changes().equals(expectedPlan));
        frame("preview-on-wall-" + surface.getDescriptionId(), image -> {});
        step("verify Preview on Wall keeps live Texture Amount without Paint", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().isEmpty(), "Unsaved preview HUD must not show centered Amount or Aim text: " + hud.center());
            require(hud.controls().equals(List.of("Amount 100%", "Edit palette", "Clear")),
                    "Unexpected unsaved preview Texture HUD controls: " + hud.controls());
        });
        step("scroll down to adjust Texture amount on the unsaved wall preview", client -> ClientInput.scroll(client, -1));
        step("verify scrolling down updates the unsaved preview HUD in place without Paint", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().isEmpty(), "Scrolling on unsaved preview must not add centered HUD text: " + hud.center());
            require(hud.controls().equals(List.of("Amount 95%", "Edit palette", "Clear")),
                    "Scrolling down did not update unsaved preview Amount in place: " + hud.controls());
        });
        step("scroll back up to restore Texture amount on the unsaved wall preview", client -> ClientInput.scroll(client, 1));
        step("verify scrolling up restores the unsaved preview HUD in place", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().isEmpty(), "Restoring scroll on unsaved preview must not add centered HUD text: " + hud.center());
            require(hud.controls().equals(List.of("Amount 100%", "Edit palette", "Clear")),
                    "Scrolling up did not restore unsaved preview Amount in place: " + hud.controls());
        });
        server("confirm cannot paint the preview-only wall", player -> {
            PaintService.handle(player, WandKeys.PAINT_CONFIRM);
            require(PlayerWand.get(player).paintLock != null, "Confirm released the preview-only lock");
            for (BlockPos cell : lockedCells) {
                require(player.level().getBlockState(cell).is(surface), "Confirm painted an unsaved wall at " + cell);
            }
            var palettes = PaintMaterials.personalPalettes(player);
            require(palettes.size() == saved.size(), "Preview on Wall created or removed a personal Palette");
            for (var original : saved) {
                require(palettes.stream().anyMatch(stack -> PaletteItem.getId(stack).equals(original.id())
                        && PigmentPalette.tones(stack).equals(original.tones())), "Preview on Wall overwrote a saved Palette");
            }
            unchangedInventory(player.getOffhandItem(), player.inventoryMenu.getCarried());
        });
        middleClickInspector();
        step("verify middle click resumes the previewed wall draft", client -> require(
                menu(client).pigments.swatches().equals(expected), "Reopened editor did not retain the previewed swatches"));
        clickControl("temporarily remove another swatch", 130, 128);
        step("verify a further edit before discarding it", client -> require(menu(client).pigments.swatches().size() == expected.size() - 1,
                "The resumed draft could not be edited"));
        step("close without accepting the further edit", client -> client.player.closeContainer());
        waitFor("the previous preview to return outside the editor", client -> ClientInput.screen(client) == null
                && sameLock() && PaintClient.changes().equals(expectedPlan));
        step("verify closing a later edit still shows live Texture Amount without Paint", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().isEmpty(), "Closing editor onto retained draft must not show centered HUD text: " + hud.center());
            require(hud.controls().equals(List.of("Amount 100%", "Edit palette", "Clear")),
                    "Unexpected Texture HUD after closing editor onto retained draft: " + hud.controls());
        });
        openInspector();
        step("verify the previewed draft survived closing the later edit", client -> require(
                menu(client).pigments.swatches().equals(expected), "Closing the editor changed the retained draft"));
    }

    private void checkDraftPlan(String edit) {
        step("compute the " + edit + " preview from the editor draft", client -> {
            require(sameLock(), "Lost the frozen wall while editing");
            var draft = menu(client).previewDraft();
            require(draft != null && PigmentPalette.tones(draft).equals(expected), "Draft snapshot did not contain the edited faces");
            expectedPlan = PaintService.plan(client.player, PaintClient.selection(), null, draft);
        });
        awaitChangedPlan(edit);
        server("verify the physical palette still contains its saved faces", player -> {
            var active = PaintMaterials.palette(player, player.getMainHandItem(), Blocks.OAK_PLANKS.defaultBlockState());
            require(PigmentPalette.tones(active).equals(saved.get(0).tones()), "Unsaved draft changed the physical palette");
        });
    }

    private void awaitChangedPlan(String label) {
        step("check that " + label + " changes the wall", client -> require(!previousPlan.equals(expectedPlan),
                "Fixture did not produce a distinct " + label + " preview"));
        waitFor("the exact " + label + " preview on the original lock", client -> sameLock() && PaintClient.changes().equals(expectedPlan));
        step("record the " + label + " preview", client -> previousPlan = expectedPlan);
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
        var screen = ClientInput.screen(client);
        require(screen instanceof PaletteScreen && !client.mouseHandler.isMouseGrabbed(),
                "Expected the visible PaletteScreen with a released mouse; screen=" + screen
                        + ", menu=" + client.player.containerMenu + ", grabbed=" + client.mouseHandler.isMouseGrabbed()
                        + ", held=" + client.player.getMainHandItem() + ", alive=" + client.player.isAlive());
        return ((PaletteScreen) screen).getMenu();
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
        return locatePanel(image, GOLD, PANEL_WIDTH);
    }

    private static Panel locatePanel(NativeImage image, int border, int logicalWidth) {
        Panel best = new Panel(0, 0, 0, image.getWidth(), image.getHeight(), logicalWidth);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth();) {
                if ((image.getPixel(x, y) & 0xffffff) != border) {
                    x++;
                    continue;
                }
                int start = x++;
                while (x < image.getWidth() && (image.getPixel(x, y) & 0xffffff) == border) x++;
                if (x - start > best.width) best = new Panel(start, y, x - start, image.getWidth(), image.getHeight(), logicalWidth);
            }
        }
        require(best.width >= logicalWidth, "Did not see the editor top border in the framebuffer");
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
