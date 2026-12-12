package net.nicguzzo.wands.testclient;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CloudStatus;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.WandsMod.WandKeys;
import net.nicguzzo.wands.client.PaintClient;
import net.nicguzzo.wands.client.screens.PaintbrushScreen;
import net.nicguzzo.wands.client.screens.PaletteScreen;
import net.nicguzzo.wands.items.PaletteItem;
import net.nicguzzo.wands.items.MagicBagItem;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.menues.PaletteMenu;
import net.nicguzzo.wands.menues.PhysicalPaletteEditor;
import net.nicguzzo.wands.paint.BrushDepth;
import net.nicguzzo.wands.paint.BrushMix;
import net.nicguzzo.wands.paint.PaintService;
import net.nicguzzo.wands.paint.PaintStyle;
import net.nicguzzo.wands.wand.PlayerWand;
import net.nicguzzo.wands.paint.PigmentPalette;
import net.nicguzzo.wands.paint.Pigments;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;

/** A client-side fixture for the real keyboard, renderer, inventory menu and integrated server. */
public final class PaletteClientTest implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("WandsPaletteClientTest");
    private static final BlockPos SAMPLE = new BlockPos(7, 102, 0);
    private static final Vec3 CAMERA = new Vec3(7.5, 101, -3.5);
    private static final int LEFT_SHIFT = 1;
    private static final int SWATCH_LEFT = 8, SWATCH_TOP = 33, SWATCH_STEP = 19;
    private static final int FOOTER_Y = 180, PATTERN_LEFT = 55, PATTERN_X = PATTERN_LEFT + 16, PATTERN_Y = 16, PATTERN_FIRST_Y = 38, OPTION_HEIGHT = 20;
    private static final int GRID_X = 28, GRID_Y = 93, CATALOG_COLUMNS = 12;
    private static final int CATALOG_PAGE_SIZE = CATALOG_COLUMNS * 4;
    private static final int PAGER_X = 249, PAGE_UP_Y = 100, PAGE_DOWN_Y = 122;
    private static final int SEARCH_X = 12, SEARCH_Y = 62, SEARCH_WIDTH = 180, INVENTORY_X = 218;
    private static boolean shift;

    private final String world = "PaletteClientTest-" + UUID.randomUUID();
    private final List<Step> steps = new ArrayList<>();
    private final List<SavedPalette> saved = new ArrayList<>();
    private CompletableFuture<Void> serverWork;
    private CompletableFuture<Integer> serverSwatchCount;
    private CompletableFuture<AssertionError> frameWork;
    private Capture capture;
    private Predicate<Minecraft> waiting;
    private String waitingFor;
    private int phase, tick, deadline;
    private boolean opening, finished;
    private Panel panel;
    private double cursorX, cursorY;
    private float savedPitch;
    private List<BlockPos> lockedCells;
    private Map<BlockPos, BlockState> expectedPlan, oakPlan;
    private Map<BlockPos, BlockState> sidebarStartPlan, sidebarScrolledPlan;
    private Map<BlockPos, BlockState> rememberedSidebarPlan, freshSidebarPlan, wornSidebarPlan;
    private BrushMix mixBeforeShuffle, acceptedMix;
    private BrushMix freshSidebarMix;
    private BrushMix sidebarMix;
    private Pigments.Face secondPageSimilarFace, filteredSimilarFace;
    private Item stockedTone, appendedTone;
    private List<Item> sampledBlocks;
    private List<Pigments.Face> expectedFaces;

    private record Step(String name, Consumer<Minecraft> action) {}
    private record Capture(String name, Consumer<NativeImage> check, int deadline) {}
    private record SavedPalette(String id, List<Pigments.Face> tones) {}
    private record FaceColor(double red, double green, double blue) {
        double distance(FaceColor other) {
            return (Math.abs(red - other.red) + Math.abs(green - other.green) + Math.abs(blue - other.blue)) / 3;
        }
    }
    private record Panel(int x, int y, int width, int frameWidth, int frameHeight, int logicalWidth) {
        double scale() { return width / (double) logicalWidth; }
    }

    public static boolean holdingShift() { return shift; }

    @Override
    public void onInitializeClient() {
        waitFor("the disposable flat world", client -> client.player != null && client.getSingleplayerServer() != null && ClientInput.screen(client) == null);
        if ("paint-terrain".equals(System.getenv("WANDS_PALETTE_CLIENT_CASE"))) {
            exerciseTerrainCapture();
        } else {
            if (!"paintbrush-sidebar".equals(System.getenv("WANDS_PALETTE_CLIENT_CASE"))) {
                exercisePaletteEditor();
                step("close the inventory after checking the saved Palette tooltip", client -> client.player.closeContainer());
                waitFor("the inventory to close before the Paintbrush sidebar case", client -> ClientInput.screen(client) == null);
            }
            exercisePaintbrushSidebar();
        }
        step("pass", client -> complete(client, "PASS"));
        ClientTickEvents.END_CLIENT_TICK.register(this::advance);
    }

    private void exercisePaletteEditor() {
        exerciseScale(2);
        exerciseScale(3);
        exerciseHudAndUndo();
        exerciseWallHistory();
        saveAndRejoinWorld();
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
    }

    private void exerciseTerrainCapture() {
        var wall = BlockPos.betweenClosedStream(new BlockPos(4, 101, 0), new BlockPos(10, 104, 0))
                .map(BlockPos::immutable).toList();
        var oak = Blocks.OAK_PLANKS.defaultBlockState();
        var original = wall.stream().collect(java.util.stream.Collectors.toMap(pos -> pos, pos -> oak));
        var camera = new Vec3(12.5, 104, -6.5);
        List<List<FaceColor>> samples = new ArrayList<>();
        int noon = 6000;

        server("stage the north-facing oak wall and a two-material BrushMix in fixed clear daylight", player -> {
            var level = player.level();
            var server = level.getServer();
            level.getGameRules().set(GameRules.ADVANCE_TIME, false, server);
            level.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
            level.getWeatherData().setRaining(false);
            level.getWeatherData().setThundering(false);
            level.setRainLevel(0);
            level.setThunderLevel(0);
            level.clockManager().setTotalTicks(level.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK)
                    .getOrThrow(WorldClocks.OVERWORLD), noon);
            for (var cell : wall) level.setBlockAndUpdate(cell, oak);
            for (var cell : BlockPos.betweenClosed(-4, 100, -12, 17, 100, 7)) {
                level.setBlockAndUpdate(cell, Blocks.SMOOTH_STONE.defaultBlockState());
            }
            level.setBlockAndUpdate(BlockPos.containing(camera.add(0, -1, 0)), Blocks.SMOOTH_STONE.defaultBlockState());
            player.teleportTo(camera.x, camera.y, camera.z);

            var brush = new ItemStack(Compat.getItemById("wands:paintbrush"));
            player.getInventory().setItem(0, brush);
            player.getInventory().setSelectedSlot(1);
            player.connection.send(new ClientboundSetHeldSlotPacket(1));
            player.inventoryMenu.broadcastChanges();
        });
        waitFor("the observer, synchronized noon and the unpainted wall", client -> client.player.onGround()
                && client.player.position().distanceToSqr(camera) < .0001 && client.player.getMainHandItem().isEmpty()
                && client.level.getOverworldClockTime() == noon && !client.level.isRaining()
                && original.entrySet().stream().allMatch(entry -> client.level.getBlockState(entry.getKey()) == entry.getValue()));
        step("frame the front, top, and east end of the wall without the HUD", client -> {
            client.options.fov().set(65);
            client.options.bobView().set(false);
            client.options.cloudStatus().set(CloudStatus.OFF);
            ClientInput.key(client, InputConstants.KEY_F1, '\0', InputConstants.PRESS, 0);
            ClientInput.key(client, InputConstants.KEY_F1, '\0', InputConstants.RELEASE, 0);
            Vec3 aim = new Vec3(7.5, 103, 0).subtract(client.player.getEyePosition());
            client.player.setYRot((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            client.player.setXRot((float) -Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance())));
            client.player.yRotO = client.player.getYRot();
            client.player.xRotO = client.player.getXRot();
        });
        captureTerrain("paint-terrain-01-before", samples, colors -> true);

        terrainHotbar(InputConstants.KEY_1, '1');
        waitFor("the Paintbrush to target the entire north face", client -> PaintClient.selection() != null
                && PaintClient.selection().face() == Direction.NORTH
                && PaintClient.selection().cells().size() == wall.size()
                && PaintClient.selection().cells().containsAll(wall));
        rightClick("lock the terrain preview");
        waitFor("the full wall to be locked", client -> PaintClient.locked() && PaintClient.selection().cells().containsAll(wall));
        server("save the white concrete and dark oak mix on the locked wall", player -> {
            var lock = PlayerWand.get(player).paintLock;
            require(lock != null && lock.cells().containsAll(wall), "Expected the full wall to be locked before saving the mix");
            var mix = new BrushMix(Blocks.WHITE_CONCRETE, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_PLANKS,
                    0, 1, 0, BrushMix.Pattern.RANDOM);
            PaintService.saveMix(player, mix, 100);
            expectedPlan = PaintService.plan(player, lock);
            require(expectedPlan.keySet().equals(original.keySet())
                            && expectedPlan.containsValue(Blocks.WHITE_CONCRETE.defaultBlockState())
                            && expectedPlan.containsValue(Blocks.DARK_OAK_PLANKS.defaultBlockState()),
                    "The BrushMix plan must cover the full wall with white concrete and dark oak");
            require(wall.stream().allMatch(cell -> player.level().getBlockState(cell) == oak),
                    "The locked preview changed the server wall");
        });
        waitFor("the same preview plan on the client", client -> PaintClient.changes().equals(expectedPlan));
        captureTerrain("paint-terrain-02-locked-preview", samples,
                colors -> colors.getFirst().distance(samples.getFirst().getFirst()) >= 24);

        terrainHotbar(InputConstants.KEY_2, '2');
        waitFor("switching away to release the lock and clear the preview", client -> client.player.getMainHandItem().isEmpty()
                && !PaintClient.locked() && PaintClient.changes().isEmpty());
        captureTerrain("paint-terrain-02b-deselected", samples, colors -> originalColors(colors, samples.getFirst()));
        terrainHotbar(InputConstants.KEY_1, '1');
        waitFor("the Paintbrush to target the wall again", client -> PaintClient.selection() != null
                && PaintClient.selection().face() == Direction.NORTH
                && PaintClient.selection().cells().size() == wall.size()
                && PaintClient.selection().cells().containsAll(wall));
        rightClick("re-lock the terrain preview");
        waitFor("the re-locked full-wall preview", client -> PaintClient.locked() && PaintClient.changes().equals(expectedPlan));

        rightClick("apply the locked terrain preview");
        waitFor("the painted wall to match the preview", client -> !PaintClient.locked()
                && expectedPlan.entrySet().stream().allMatch(entry -> client.level.getBlockState(entry.getKey()) == entry.getValue()));
        server("verify the painted server wall matches the preview", player -> require(expectedPlan.entrySet().stream()
                .allMatch(entry -> player.level().getBlockState(entry.getKey()) == entry.getValue()),
                "The painted server wall diverged from the preview"));
        terrainHotbar(InputConstants.KEY_2, '2');
        waitFor("the idle view of the painted wall", client -> client.player.getMainHandItem().isEmpty());
        captureTerrain("paint-terrain-03-painted", samples, colors -> IntStream.range(0, colors.size())
                .allMatch(i -> colors.get(i).distance(samples.getFirst().get(i)) >= 24));

        terrainHotbar(InputConstants.KEY_1, '1');
        waitFor("the Paintbrush to be ready for undo", PaintClient::equipped);
        step("press Undo", client -> ClientInput.key(client, InputConstants.KEY_U, 'u', InputConstants.PRESS, 0));
        step("release Undo", client -> ClientInput.key(client, InputConstants.KEY_U, 'u', InputConstants.RELEASE, 0));
        waitFor("the restored oak wall", client -> !PaintClient.locked()
                && wall.stream().allMatch(cell -> client.level.getBlockState(cell) == oak));
        server("verify one undo restored the whole server wall", player -> require(wall.stream()
                .allMatch(cell -> player.level().getBlockState(cell) == oak), "Undo did not restore the whole wall"));
        terrainHotbar(InputConstants.KEY_2, '2');
        waitFor("the idle view of the restored wall", client -> client.player.getMainHandItem().isEmpty());
        captureTerrain("paint-terrain-04-undo", samples, colors -> originalColors(colors, samples.getFirst()));
        step("compare the three visible faces in the captured frames", client -> {
            List<String> faces = List.of("front", "top", "east end");
            List<String> mismatches = new ArrayList<>();
            for (int i = 0; i < faces.size(); i++) {
                FaceColor before = samples.get(0).get(i);
                FaceColor preview = samples.get(1).get(i);
                FaceColor deselected = samples.get(2).get(i);
                FaceColor painted = samples.get(3).get(i);
                FaceColor undo = samples.get(4).get(i);
                double change = before.distance(painted);
                double previewError = preview.distance(painted);
                double deselectedError = deselected.distance(before);
                double undoError = undo.distance(before);
                LOG.info("Paint terrain {} mean RGB differences: paint={}, preview-to-painted={}, deselected-to-before={}, undo-to-before={}",
                        faces.get(i), change, previewError, deselectedError, undoError);
                if (change < 24 || previewError > Math.max(15, change * .35) || deselectedError > 15 || undoError > 15) {
                    mismatches.add(faces.get(i));
                }
            }
            require(mismatches.isEmpty(), "The captured paint and undo colors diverged on " + mismatches);
        });
    }

    private void terrainHotbar(int key, char symbol) {
        step("select hotbar slot " + symbol, client -> {
            ClientInput.key(client, key, symbol, InputConstants.PRESS, 0);
            ClientInput.key(client, key, symbol, InputConstants.RELEASE, 0);
        });
    }

    private static boolean originalColors(List<FaceColor> colors, List<FaceColor> original) {
        return IntStream.range(0, colors.size()).allMatch(i -> colors.get(i).distance(original.get(i)) <= 15);
    }

    private void captureTerrain(String name, List<List<FaceColor>> samples, Predicate<List<FaceColor>> rendered) {
        waitFor("the terrain mesh before " + name, client -> client.levelRenderer.hasRenderedAllSections());
        frame(name, image -> {
            var colors = List.of(faceColor(image, 480, 470, 16, 12),
                    faceColor(image, 535, 288, 25, 2), faceColor(image, 400, 455, 6, 12));
            require(rendered.test(colors), "Framebuffer did not reach " + name + " (face colors " + colors + ")");
            samples.add(colors);
        });
    }

    private static FaceColor faceColor(NativeImage image, int centerX, int centerY, int halfWidth, int halfHeight) {
        // Scale interior patches from the runner's reference framebuffer to the actual image size.
        double scaleX = image.getWidth() / 1440.0;
        double scaleY = image.getHeight() / 900.0;
        int left = (int) Math.round((centerX - halfWidth) * scaleX);
        int right = (int) Math.round((centerX + halfWidth) * scaleX);
        int top = (int) Math.round((centerY - halfHeight) * scaleY);
        int bottom = (int) Math.round((centerY + halfHeight) * scaleY);
        double red = 0, green = 0, blue = 0;
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) {
                int pixel = image.getPixel(x, y);
                red += pixel >>> 16 & 255;
                green += pixel >>> 8 & 255;
                blue += pixel & 255;
            }
        }
        int count = (right - left + 1) * (bottom - top + 1);
        return new FaceColor(red / count, green / count, blue / count);
    }

    private void exercisePaintbrushSidebar() {
        // Keep the sidebar wall apart from the Palette editor's three surfaces.
        int offset = 128;
        BlockPos sample = SAMPLE.east(offset);
        BlockPos picked = sample.offset(2, -1, -1);
        Vec3 camera = CAMERA.add(offset, 0, 0);
        var original = Blocks.STONE_BRICKS.defaultBlockState();
        List<int[]> frames = new ArrayList<>();
        server("prepare a stone brick wall and a fresh Paintbrush without a Palette", player -> {
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().clearContent();
            player.getInventory().setSelectedSlot(0);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Compat.getItemById("wands:paintbrush")));
            player.connection.send(new ClientboundSetHeldSlotPacket(0));
            player.level().setBlockAndUpdate(BlockPos.containing(camera.add(0, -1, 0)), Blocks.SMOOTH_STONE.defaultBlockState());
            for (int x = -12; x < 20; x++) for (int y = -1; y < 11; y++) {
                player.level().setBlockAndUpdate(sample.offset(x, y, 0), original);
            }
            player.level().setBlockAndUpdate(picked, Blocks.RED_WOOL.defaultBlockState());
            player.inventoryMenu.broadcastChanges();
        });
        moveToWall("the Paintbrush sidebar wall", offset);
        waitFor("the grounded brush holder to target the north face of the stone brick wall", client ->
                client.player.onGround() && PaintClient.equipped(client) && client.player.getAbilities().instabuild
                        && PaintClient.selection() != null && PaintClient.selection().anchor().equals(sample)
                        && PaintClient.selection().face() == Direction.NORTH && client.level.getBlockState(sample) == original);
        step("set a fixed viewport with plenty of room beside the sidebar", client -> {
            client.options.guiScale().set(2);
            client.options.bobView().set(false);
            client.resizeGui();
            require(client.getWindow().getGuiScaledHeight() >= 290, "The five-row sidebar fixture needs a GUI height of at least 290");
        });
        step("right press on the stone bricks to lock the surface", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release use", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("the server-confirmed stone brick lock", client -> PaintClient.locked()
                && PaintClient.selection().anchor().equals(sample));
        raiseLockedPaintAmount(100);
        step("record the frozen stone brick selection and preview", client -> {
            lockedCells = List.copyOf(PaintClient.selection().cells());
            require(lockedCells.size() >= 144 && lockedCells.size() <= 384 && lockedCells.contains(sample)
                            && !lockedCells.contains(picked)
                            && lockedCells.stream().allMatch(cell -> client.level.getBlockState(cell) == original),
                    "Expected at least 144 visible stone bricks and a separate red wool sample, got " + lockedCells.size() + " cells");
            expectedPlan = Map.copyOf(PaintClient.changes());
        });
        server("hold yellow concrete in the offhand while the wall stays locked", player -> {
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.YELLOW_CONCRETE));
            player.inventoryMenu.broadcastChanges();
        });
        waitFor("the client to receive the offhand block", client -> client.player.getOffhandItem().is(Items.YELLOW_CONCRETE));
        step("verify an offhand block leaves the brush preview unchanged", client ->
                require(sameLock() && PaintClient.changes().equals(expectedPlan), "An offhand block changed the automatic brush preview"));
        openBrushSidebar();
        waitFor("the sidebar to keep Original and its preview while holding an offhand block", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.mix() != null
                        && !screen.darker() && sameLock() && PaintClient.changes().equals(expectedPlan));
        step("press Escape to close the offhand block preview", client ->
                ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.PRESS, 0));
        step("release Escape", client -> ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.RELEASE, 0));
        waitFor("the sidebar to close before equipping a Palette", client -> ClientInput.screen(client) == null && sameLock());
        server("verify the server plan ignores an offhand block, then equip a filled Palette", player -> {
            var wand = PlayerWand.get(player);
            require(wand.paintLock != null && PaintService.plan(player, wand.paintLock).equals(expectedPlan),
                    "An offhand block changed the server brush plan");
            var palette = PigmentPalette.automatic(original, Direction.NORTH);
            var swatches = new SimpleContainer(54);
            swatches.setItem(0, new ItemStack(Items.YELLOW_CONCRETE));
            swatches.setItem(1, new ItemStack(Items.RED_CONCRETE));
            PaletteItem.setInventory(palette, swatches, player.level());
            player.setItemInHand(InteractionHand.OFF_HAND, palette);
            player.getInventory().setItem(9, palette.copy());
            player.inventoryMenu.broadcastChanges();
        });
        waitFor("the client to receive both filled Palette items", client ->
                client.player.getOffhandItem().getItem() instanceof PaletteItem
                        && client.player.getInventory().getItem(9).getItem() instanceof PaletteItem);
        step("press Shift+J while the Paintbrush is held", client -> {
            shift = true;
            ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.PRESS, LEFT_SHIFT);
        });
        step("release Shift+J", client -> {
            ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.RELEASE, LEFT_SHIFT);
            shift = false;
        });
        server("verify Shift+J left the inventory menu and brush plan alone", player -> {
            var wand = PlayerWand.get(player);
            require(player.containerMenu == player.inventoryMenu && wand.paintLock != null
                            && PaintService.plan(player, wand.paintLock).equals(expectedPlan),
                    "Shift+J or a filled physical Palette changed the locked brush");
        });
        step("verify Shift+J leaves the brush in the world with its original preview", client ->
                require(ClientInput.screen(client) == null && sameLock() && PaintClient.changes().equals(expectedPlan),
                        "Shift+J opened a screen or changed the preview with a filled Palette equipped"));

        openBrushSidebar();
        waitFor("the automatic stone brick mix to have five distinct blocks and use Patches", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && hasFiveDistinctBlocks(screen.mix())
                        && screen.mix().pattern() == BrushMix.Pattern.PATCHES);
        step("verify the fresh sidebar opens on Original and preserves the preview", client -> {
            var screen = (PaintbrushScreen) ClientInput.screen(client);
            require(!screen.darker(), "The fresh sidebar must open on Original");
            require(!expectedPlan.isEmpty() && PaintClient.changes().equals(expectedPlan),
                    "Opening the sidebar must preserve the nonempty stone brick preview");
            sidebarStartPlan = expectedPlan;
        });
        verifySidebarScrollMatchesWorld("Original");
        server("put away the two Palette items", player -> {
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.getInventory().setItem(9, ItemStack.EMPTY);
            player.inventoryMenu.broadcastChanges();
        });
        waitFor("the Palette items to leave the inventory", client -> client.player.getOffhandItem().isEmpty()
                && client.player.getInventory().getItem(9).isEmpty() && sameLock() && PaintClient.changes().equals(expectedPlan));
        openBrushSidebar();
        server("verify J opened no inventory menu and used no Palette", player ->
                require(player.containerMenu == player.inventoryMenu
                                && player.getInventory().countItem(Compat.getItemById("wands:palette")) == 0
                                && BrushMix.read(player.getMainHandItem()) == null
                                && lockedCells.stream().allMatch(cell -> player.level().getBlockState(cell) == original),
                        "Opening the sidebar altered paintbrush settings, the wall, or the active inventory menu"));

        clickBrushSidebar("Darker", 110, 40);
        waitFor("Darker to shade the same cells at 100%", this::hasDarkerPreviewAtFullIntensity);
        step("verify Darker reduces average north-face lightness", client -> {
            double originalLightness = meanNorthFaceLightness(expectedPlan);
            double darkerLightness = meanNorthFaceLightness(PaintClient.changes());
            require(darkerLightness < originalLightness, "Darker must lower the preview's mean lightness from "
                    + originalLightness + ", got " + darkerLightness);
        });
        clickBrushSidebar("Original", 42, 40);
        waitFor("Original to restore the exact 100% preview", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && !screen.darker()
                        && screen.intensity() == 100 && sameLock() && PaintClient.changes().equals(expectedPlan));
        clickBrushSidebar("Darker", 110, 40);
        waitFor("Darker to shade the same cells again", this::hasDarkerPreviewAtFullIntensity);
        frame("paintbrush-sidebar-01-live-look", image -> frames.add(sidebarWallPixels(image)));

        step("hold Space to compare with the actual wall", client ->
                ClientInput.key(client, InputConstants.KEY_SPACE, ' ', InputConstants.PRESS, 0));
        frame("paintbrush-sidebar-02-original", image -> {
            int[] pixels = sidebarWallPixels(image);
            double difference = meanPixelDifference(pixels, frames.getFirst());
            require(difference > 0.8, "Space should visibly reveal the original wall, average RGB change=" + difference);
            frames.add(pixels);
        });
        step("release Space to restore the live brush preview", client ->
                ClientInput.key(client, InputConstants.KEY_SPACE, ' ', InputConstants.RELEASE, 0));
        frame("paintbrush-sidebar-03-preview-restored", image -> {
            int[] pixels = sidebarWallPixels(image);
            require(meanPixelDifference(pixels, frames.getFirst()) < meanPixelDifference(pixels, frames.get(1)) / 2,
                    "Releasing Space should show the same preview that was visible before comparing");
        });

        chooseBrushPattern(BrushMix.Pattern.VERTICAL, 2);
        chooseBrushPattern(BrushMix.Pattern.HORIZONTAL, 3);
        chooseBrushPattern(BrushMix.Pattern.GROUND, 4);
        // The floating test wall may have no terrain to weather. Check coverage on the original pattern.
        chooseBrushPattern(BrushMix.Pattern.PATCHES, 0);
        step("record the preview before scrolling over the world", client -> expectedPlan = Map.copyOf(PaintClient.changes()));
        step("scroll down over the world with the sidebar open", client -> {
            pointAtBrushGui(client, client.getWindow().getGuiScaledWidth() / 2, client.getWindow().getGuiScaledHeight() / 2);
            ClientInput.scroll(client, -1);
        });
        waitFor("the sidebar scroll to preview 95% intensity without saving it", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.darker() && screen.intensity() == 95
                        && sameLock() && !PaintClient.changes().equals(expectedPlan));
        step("press Esc to discard the proposed brush mix", client ->
                ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.PRESS, 0));
        step("release Esc", client -> ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.RELEASE, 0));
        waitFor("Esc to close the sidebar and restore the Original preview", client ->
                ClientInput.screen(client) == null && sameLock() && PaintClient.changes().equals(sidebarStartPlan));
        server("verify Esc preserved the lock and discarded the unsaved mix", player ->
                require(PlayerWand.get(player).paintLock != null && BrushMix.read(player.getMainHandItem()) == null
                                && PaintStyle.TEXTURE.amount(player.getMainHandItem(), PlayerWand.get(player).paintLock) == 100
                                && lockedCells.stream().allMatch(cell -> player.level().getBlockState(cell) == original),
                        "Closing the sidebar changed the brush settings, the selection, or the wall"));

        aimAtWall("the separate red wool surface", picked);
        waitFor("the red wool under the crosshair while the stone bricks are locked", client -> sameLock()
                && client.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getBlockPos().equals(picked) && hit.getDirection() == Direction.NORTH);
        step("middle press to add the red wool surface", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.PRESS));
        step("release middle mouse", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.RELEASE));
        waitFor("the red wool to join the original wall without opening a screen", client -> ClientInput.screen(client) == null
                && PaintClient.locked() && PaintClient.selection().cells().size() == lockedCells.size() + 1
                && PaintClient.selection().cells().containsAll(lockedCells) && PaintClient.selection().cells().contains(picked));
        step("record both locked surfaces", client -> lockedCells = List.copyOf(PaintClient.selection().cells()));
        openBrushSidebar();
        waitFor("the new draft to default to Original and Patches after Escape", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.mix() != null
                        && !screen.darker() && screen.mix().pattern() == BrushMix.Pattern.PATCHES);
        clickBrushSidebar("Darker across both surfaces", 110, 40);
        waitFor("Darker to preview both surfaces before Use mix", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.darker() && sameLock()
                        && PaintClient.changes().containsKey(picked)
                        && PaintClient.changes().keySet().stream().anyMatch(cell -> !cell.equals(picked)));
        exerciseBrushMixEdits();
        step("record the Patches preview before switching to Random", client -> expectedPlan = Map.copyOf(PaintClient.changes()));
        chooseBrushPattern(BrushMix.Pattern.RANDOM, 1);
        waitFor("Random to distribute replacements differently from Patches", client ->
                sameLock() && !PaintClient.changes().equals(expectedPlan));
        step("record the mix and preview before shuffling", client -> {
            mixBeforeShuffle = ((PaintbrushScreen) ClientInput.screen(client)).mix();
            expectedPlan = Map.copyOf(PaintClient.changes());
        });
        clickBrushSidebar("Shuffle", 105, 68);
        waitFor("Shuffle to change the layout while retaining Darker, the pattern and intensity", client -> {
            if (!(ClientInput.screen(client) instanceof PaintbrushScreen screen) || screen.mix() == null) return false;
            var shuffled = screen.mix();
            return shuffled.seed() != mixBeforeShuffle.seed() && shuffled.pattern() == mixBeforeShuffle.pattern()
                    && shuffled.blocks().equals(mixBeforeShuffle.blocks()) && shuffled.detail() == mixBeforeShuffle.detail()
                    && screen.darker() && screen.intensity() == 100
                    && sameLock() && !PaintClient.changes().equals(expectedPlan);
        });
        step("save the shuffled Random mix and exact preview before accepting", client -> {
            acceptedMix = ((PaintbrushScreen) ClientInput.screen(client)).mix();
            expectedPlan = Map.copyOf(PaintClient.changes());
        });
        clickBrushSidebar("Use mix", 75, -16);
        waitFor("Use mix to return control with the five saved blocks and the exact preview", client ->
                ClientInput.screen(client) == null && sameLock() && acceptedMix.equals(BrushMix.read(client.player.getMainHandItem()))
                        && PaintClient.changes().equals(expectedPlan));
        server("verify Use mix saved only the brush settings and the same plan", player -> {
            var wand = PlayerWand.get(player);
            var mix = BrushMix.read(player.getMainHandItem());
            require(hasFiveDistinctBlocks(mix) && acceptedMix.equals(mix) && wand.paintLock != null
                            && PaintService.plan(player, wand.paintLock).equals(expectedPlan)
                            && lockedCells.stream().allMatch(cell -> player.level().getBlockState(cell)
                                    == (cell.equals(picked) ? Blocks.RED_WOOL.defaultBlockState() : original)),
                    "Use mix failed to preserve both surfaces or save the shuffled Darker preview");
        });
        openBrushSidebar();
        waitFor("reopening to preserve the five edited blocks and the accepted Darker preview", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.darker()
                        && hasFiveDistinctBlocks(screen.mix()) && acceptedMix.equals(screen.mix())
                        && PaintClient.changes().equals(expectedPlan));
        chooseBrushPattern(BrushMix.Pattern.VERTICAL, 2);
        clickBrushSidebar("Original", 42, 40);
        waitFor("the unsaved Original gradient to replace the darker preview", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && !screen.darker() && sameLock()
                        && !PaintClient.changes().equals(expectedPlan));
        step("press Escape to discard the proposed Original gradient", client ->
                ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.PRESS, 0));
        step("release Escape", client -> ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.RELEASE, 0));
        waitFor("Escape to restore the saved Darker mix and preview", client ->
                ClientInput.screen(client) == null && sameLock() && acceptedMix.equals(BrushMix.read(client.player.getMainHandItem()))
                        && PaintClient.changes().equals(expectedPlan));
        exerciseBrushDepth();
        aimAtWall("the original locked stone brick wall", sample);
        step("scroll down with the saved mix on the locked wall", client -> ClientInput.scroll(client, -1));
        waitFor("locked-world scrolling to preview the saved mix at 95% intensity", client ->
                sameLock() && PaintStyle.TEXTURE.amount(client.player.getMainHandItem(), PaintClient.selection()) == 95
                        && !PaintClient.changes().equals(expectedPlan));
        step("record the 95% Darker preview for this combined selection", client ->
                rememberedSidebarPlan = Map.copyOf(PaintClient.changes()));
        exerciseSidebarSurfaceHistory(offset);
        step("scroll up to restore the confirmed mix's intensity", client -> ClientInput.scroll(client, 1));
        waitFor("100% intensity to restore the exact accepted preview", client ->
                sameLock() && PaintStyle.TEXTURE.amount(client.player.getMainHandItem(), PaintClient.selection()) == 100
                        && PaintClient.changes().equals(expectedPlan));
        rightClick("confirm painting with the Paintbrush");
        waitFor("normal paint confirmation to apply the exact proposed blocks", client -> !PaintClient.locked()
                && expectedPlan.entrySet().stream().allMatch(entry -> client.level.getBlockState(entry.getKey()) == entry.getValue()));
        server("verify the paint confirmation matches the proposed mix on the whole wall", player ->
                require(lockedCells.stream().allMatch(cell ->
                                player.level().getBlockState(cell) == expectedPlan.getOrDefault(cell, original)),
                        "The right-click confirmation applied a different mix from the sidebar preview"));

        var freshSample = sample.offset(2, 2, -2);
        server("place a fresh Andesite sample outside the confirmed combined selection", player ->
                player.level().setBlockAndUpdate(freshSample, Blocks.ANDESITE.defaultBlockState()));
        aimAtWall("the fresh Andesite sample", freshSample);
        waitFor("the Andesite under the crosshair with no lock", client -> !PaintClient.locked()
                && client.level.getBlockState(freshSample).is(Blocks.ANDESITE)
                && client.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit && hit.getBlockPos().equals(freshSample));
        step("middle press to sample Andesite without a lock", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.PRESS));
        step("release the sample gesture", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.RELEASE));
        waitFor("the sampled Andesite to become the main block of a new Original preview", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.mix() != null
                        && !screen.darker() && screen.mix().main() == Blocks.ANDESITE && screen.intensity() == 20
                        && screen.depth().amount() == 0
                        && screen.mix().pattern() == BrushMix.Pattern.PATCHES
                        && BrushMix.read(client.player.getMainHandItem()) == null);
        step("close the new sample's automatic sidebar", client ->
                ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.PRESS, 0));
        step("release Escape", client -> ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.RELEASE, 0));
        waitFor("the sampled sidebar to close", client -> ClientInput.screen(client) == null);
        server("verify the new sample reset the held brush without painting", player ->
                require(BrushMix.read(player.getMainHandItem()) == null && !PaintService.darker(player.getMainHandItem())
                                && player.level().getBlockState(freshSample).is(Blocks.ANDESITE),
                        "Sampling a fresh surface should clear the held mix and tone and leave the sample unchanged"));
        clearPaintLock("the fresh sample");
        aimAtWall("the painted wall's saved mix", sample);
        waitFor("the painted wall to be available in history", client -> PaintClient.showingRemembered()
                && PaintClient.selection() != null && PaintClient.selection().cells().equals(lockedCells));
        rightClick("restore the prior surface after sampling Andesite");
        waitFor("the previous surface to restore its saved Darker and Worn settings", client ->
                sameLock() && acceptedMix.equals(BrushMix.read(client.player.getMainHandItem()))
                        && hasWornDepth(client.player.getMainHandItem())
                        && PaintService.darker(client.player.getMainHandItem())
                        && PaintStyle.TEXTURE.amount(client.player.getMainHandItem(), PaintClient.selection()) == 100);

        server("switch from the Paintbrush to a blank physical Palette", player -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Compat.getItemById("wands:palette")));
            player.inventoryMenu.broadcastChanges();
        });
        waitFor("the Palette item to reach the client", client -> client.player.getMainHandItem().getItem() instanceof PaletteItem);
        pressPaletteKey();
        waitFor("J with the Palette item to open the distinct blank Palette editor", client ->
                ClientInput.screen(client) instanceof PaletteScreen && menu(client).physical != null
                        && menu(client).physical.swatches().isEmpty());
        closePhysicalEditor();
    }

    private static boolean hasWornDepth(ItemStack brush) {
        var depth = BrushDepth.read(brush);
        return depth.amount() == 12 && depth.mask() == 3;
    }

    private void openWornDepth() {
        openBrushSidebar();
        waitFor("the accepted mix to reopen without depth", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && acceptedMix.equals(screen.mix())
                        && screen.darker() && screen.intensity() == 100 && screen.depth().amount() == 0);
        clickBrushSidebar("Depth", 75, 230);
        clickBrushSidebar("Worn", 42, 88);
        waitFor("Worn to introduce stairs but no walls on the thin facade", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && sameLock()
                        && screen.depth().amount() == 12 && screen.depth().mask() == 3
                        && PaintClient.changes().values().stream().anyMatch(state -> state.getBlock() instanceof StairBlock)
                        && PaintClient.changes().values().stream().noneMatch(state -> state.getBlock() instanceof WallBlock));
    }

    private void exerciseBrushDepth() {
        openWornDepth();
        step("record the Worn preview and move off the controls", client -> {
            wornSidebarPlan = Map.copyOf(PaintClient.changes());
            pointAtBrushGui(client, 165, 100);
        });
        frame("paintbrush-sidebar-depth-worn", image -> {});
        clickBrushSidebar("disable Stairs", 18, 139);
        waitFor("the walls-only mask to restore the flat preview on this thin wall", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && sameLock()
                        && screen.depth().amount() == 12 && screen.depth().mask() == 2
                        && PaintClient.changes().equals(expectedPlan));
        clickBrushSidebar("enable Stairs again", 18, 139);
        waitFor("re-enabling Stairs to restore the exact Worn preview", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.depth().mask() == 3
                        && PaintClient.changes().equals(wornSidebarPlan));
        clickBrushSidebar("Back to mix", 70, 35);
        step("press Escape to discard Worn", client ->
                ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.PRESS, 0));
        step("release Escape", client -> ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.RELEASE, 0));
        waitFor("Escape to discard the depth draft without changing the saved mix", client ->
                ClientInput.screen(client) == null && sameLock() && BrushDepth.read(client.player.getMainHandItem()).amount() == 0
                        && acceptedMix.equals(BrushMix.read(client.player.getMainHandItem())) && PaintClient.changes().equals(expectedPlan));
        server("verify the discarded depth draft never reached the server", player ->
                require(BrushDepth.read(player.getMainHandItem()).amount() == 0
                                && PaintService.plan(player, PlayerWand.get(player).paintLock).equals(expectedPlan),
                        "Escape changed the server's flat preview"));

        openWornDepth();
        clickBrushSidebar("Back to mix with Worn selected", 70, 35);
        clickBrushSidebar("Use mix with Worn depth", 75, -16);
        waitFor("the accepted Worn preview to return to the locked world", client ->
                ClientInput.screen(client) == null && sameLock() && hasWornDepth(client.player.getMainHandItem())
                        && acceptedMix.equals(BrushMix.read(client.player.getMainHandItem()))
                        && PaintClient.changes().equals(wornSidebarPlan));
        server("compare the saved depth preview with the server", player ->
                require(hasWornDepth(player.getMainHandItem())
                                && PaintService.plan(player, PlayerWand.get(player).paintLock).equals(wornSidebarPlan),
                        "Use mix must preserve the exact Worn preview on the server"));
        for (int direction : new int[]{1, -1}) {
            step("Shift-scroll depth by " + direction, client -> {
                shift = true;
                ClientInput.scroll(client, direction);
                shift = false;
            });
            int amount = direction > 0 ? 13 : 12;
            waitFor("depth " + amount + " with unchanged intensity and mix", client -> {
                var brush = client.player.getMainHandItem();
                return sameLock() && BrushDepth.read(brush).amount() == amount && acceptedMix.equals(BrushMix.read(brush))
                        && PaintStyle.TEXTURE.amount(brush, PaintClient.selection()) == 100
                        && (amount != 12 || PaintClient.changes().equals(wornSidebarPlan));
            });
        }
        step("retain the accepted Worn preview for recall and painting", client -> expectedPlan = wornSidebarPlan);
    }

    private void exerciseSidebarSurfaceHistory(int savedOffset) {
        int freshOffset = savedOffset + 40;
        var freshWall = SAMPLE.east(freshOffset);
        var freshCamera = CAMERA.add(freshOffset, 0, 0);
        clearPaintLock("the combined saved surface");
        server("stage a new wall while the held brush still has the saved Darker mix", player -> {
            var brush = player.getMainHandItem();
            require(acceptedMix.equals(BrushMix.read(brush)) && PaintService.darker(brush)
                            && hasWornDepth(brush) && PaintStyle.TEXTURE.amount(brush) == 95,
                    "The new-surface check must start with the previous surface's settings still on the held brush");
            player.level().setBlockAndUpdate(BlockPos.containing(freshCamera.add(0, -1, 0)), Blocks.SMOOTH_STONE.defaultBlockState());
            for (int x = -3; x <= 4; x++) for (int y = -1; y <= 6; y++) {
                player.level().setBlockAndUpdate(freshWall.offset(x, y, 0), Blocks.BRICKS.defaultBlockState());
            }
        });
        moveToWall("the new brick wall", freshOffset);
        waitFor("the new wall to be targetable without a remembered match", client ->
                PaintClient.selection() != null && PaintClient.selection().anchor().equals(freshWall)
                        && !PaintClient.showingRemembered());
        rightClick("lock the new wall with the same brush");
        waitFor("the new wall to use its own automatic settings", client -> hasDefaultSidebarSurface(client, freshWall));
        step("record the new wall's first automatic preview", client -> freshSidebarPlan = Map.copyOf(PaintClient.changes()));
        pressPaletteKey();
        waitFor("the new wall to open on Original and Patches at the area default", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && !screen.darker() && screen.intensity() == 20
                        && screen.mix() != null && screen.mix().pattern() == BrushMix.Pattern.PATCHES
                        && PaintClient.changes().equals(freshSidebarPlan));
        step("record the new wall's automatic mix", client ->
                freshSidebarMix = ((PaintbrushScreen) ClientInput.screen(client)).mix());
        step("press Escape to leave the automatic mix unchanged", client ->
                ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.PRESS, 0));
        step("release Escape", client -> ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.RELEASE, 0));
        waitFor("Escape to restore the world view of the new wall", client ->
                ClientInput.screen(client) == null && hasDefaultSidebarSurface(client, freshWall));
        clearPaintLock("the new wall");
        recallSavedSidebarSurface(savedOffset);

        saveAndRejoinWorld();
        waitFor("the same Paintbrush to be ready without a lock after rejoining", client ->
                PaintClient.equipped(client) && !PaintClient.locked());
        moveToWall("the new brick wall after rejoining", freshOffset);
        waitFor("the brick wall to be available in the saved history", client ->
                PaintClient.showingRemembered() && PaintClient.selection() != null && PaintClient.selection().anchor().equals(freshWall));
        rightClick("recall the automatic brick surface after rejoining");
        waitFor("the rejoined automatic preview to match the first preview", client ->
                hasDefaultSidebarSurface(client, freshWall) && PaintClient.changes().equals(freshSidebarPlan));
        pressPaletteKey();
        waitFor("the rejoined sidebar to show the same automatic Original mix", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && !screen.darker() && screen.intensity() == 20
                        && freshSidebarMix.equals(screen.mix()) && PaintClient.changes().equals(freshSidebarPlan));
        step("press Escape to leave the recalled automatic mix unchanged", client ->
                ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.PRESS, 0));
        step("release Escape", client -> ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.RELEASE, 0));
        waitFor("the recalled sidebar to close", client -> ClientInput.screen(client) == null);
        clearPaintLock("the automatic wall after rejoining");
        recallSavedSidebarSurface(savedOffset);
    }

    private boolean hasDefaultSidebarSurface(Minecraft client, BlockPos anchor) {
        return PaintClient.locked() && PaintClient.selection().anchor().equals(anchor)
                && PaintClient.selection().cells().size() == 64
                && BrushDepth.read(client.player.getMainHandItem()).amount() == 0
                && BrushMix.read(client.player.getMainHandItem()) == null && !PaintService.darker(client.player.getMainHandItem())
                && PaintStyle.TEXTURE.amount(client.player.getMainHandItem(), PaintClient.selection()) == 20;
    }

    private void recallSavedSidebarSurface(int offset) {
        var anchor = SAMPLE.east(offset);
        moveToWall("the saved combined surface", offset);
        waitFor("the combined selection to be available in history", client ->
                PaintClient.showingRemembered() && PaintClient.selection() != null && PaintClient.selection().anchor().equals(anchor)
                        && PaintClient.selection().cells().equals(lockedCells));
        rightClick("recall the combined surface with its saved settings");
        waitFor("the saved mix, Worn depth, Darker tone and 95% preview to return", client ->
                sameLock() && acceptedMix.equals(BrushMix.read(client.player.getMainHandItem()))
                        && hasWornDepth(client.player.getMainHandItem())
                        && PaintService.darker(client.player.getMainHandItem())
                        && PaintStyle.TEXTURE.amount(client.player.getMainHandItem(), PaintClient.selection()) == 95
                        && PaintClient.changes().equals(rememberedSidebarPlan));
        server("verify the recalled server brush and preview match the saved surface", player -> {
            var lock = PlayerWand.get(player).paintLock;
            var brush = player.getMainHandItem();
            require(lock != null && lock.cells().equals(lockedCells) && acceptedMix.equals(BrushMix.read(brush))
                            && hasWornDepth(brush) && PaintService.darker(brush) && PaintStyle.TEXTURE.amount(brush, lock) == 95
                            && PaintService.plan(player, lock).equals(rememberedSidebarPlan),
                    "Recalling the saved surface must restore its exact mix, depth, tone, amount and preview");
        });
    }

    private void clearPaintLock(String surface) {
        step("press Clear on " + surface, client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.PRESS, 0));
        step("release Clear", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.RELEASE, 0));
        waitFor("the lock to clear on " + surface, client -> !PaintClient.locked());
    }

    private void saveAndRejoinWorld() {
        step("close and save the disposable world", client -> client.disconnectWithSavingScreen());
        waitFor("the world to close", client -> client.player == null && client.getSingleplayerServer() == null);
        step("reopen the saved world", client -> client.createWorldOpenFlows().openWorld(world, () -> ClientInput.setScreen(client, new TitleScreen())));
        waitFor("the saved player to return", client ->
                client.player != null && client.getSingleplayerServer() != null && ClientInput.screen(client) == null);
    }

    private void raiseLockedPaintAmount(int amount) {
        server("raise locked paint intensity to " + amount + "%", player -> {
            var lock = PlayerWand.get(player).paintLock;
            require(lock != null, "Expected a server lock before raising paint intensity");
            for (int current = PaintStyle.TEXTURE.amount(player.getMainHandItem(), lock); current < amount; current += 5) {
                PaintService.handle(player, WandKeys.PAINT_INTENSITY_UP);
            }
        });
        waitFor("the client preview to reflect " + amount + "% intensity", client -> PaintClient.locked()
                && PaintStyle.TEXTURE.amount(client.player.getMainHandItem(), PaintClient.selection()) == amount
                && !PaintClient.changes().isEmpty());
    }

    private void verifySidebarScrollMatchesWorld(String source) {
        step("scroll down over the world in the sidebar for " + source, client -> {
            pointAtBrushGui(client, client.getWindow().getGuiScaledWidth() / 2, client.getWindow().getGuiScaledHeight() / 2);
            ClientInput.scroll(client, -1);
        });
        waitFor("the sidebar preview at 95% for " + source, client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.intensity() == 95
                        && sameLock() && !PaintClient.changes().isEmpty());
        step("record the 95% sidebar preview for " + source, client ->
                sidebarScrolledPlan = Map.copyOf(PaintClient.changes()));
        step("press Escape to discard the intensity adjustment for " + source, client ->
                ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.PRESS, 0));
        step("release Escape", client -> ClientInput.key(client, InputConstants.KEY_ESCAPE, '\0', InputConstants.RELEASE, 0));
        waitFor("Escape to restore the original preview for " + source, client ->
                ClientInput.screen(client) == null && sameLock() && PaintClient.changes().equals(sidebarStartPlan)
                        && PaintStyle.TEXTURE.amount(client.player.getMainHandItem(), PaintClient.selection()) == 100);
        step("scroll down in the locked world for " + source, client -> ClientInput.scroll(client, -1));
        waitFor("the in-world 95% preview to match the sidebar for " + source, client ->
                sameLock() && PaintStyle.TEXTURE.amount(client.player.getMainHandItem(), PaintClient.selection()) == 95
                        && PaintClient.changes().equals(sidebarScrolledPlan));
        step("scroll back to 100% for " + source, client -> ClientInput.scroll(client, 1));
        waitFor("the in-world 100% preview to be restored for " + source, client ->
                sameLock() && PaintStyle.TEXTURE.amount(client.player.getMainHandItem(), PaintClient.selection()) == 100
                        && PaintClient.changes().equals(sidebarStartPlan));
    }

    private void openBrushSidebar() {
        pressPaletteKey();
        waitFor("J to open the Paintbrush sidebar without dropping the lock", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen && !client.mouseHandler.isMouseGrabbed() && sameLock());
    }

    private boolean hasDarkerPreviewAtFullIntensity(Minecraft client) {
        return ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.darker()
                && screen.intensity() == 100 && sameLock() && PaintClient.changes().keySet().equals(expectedPlan.keySet())
                && !PaintClient.changes().equals(expectedPlan);
    }

    private static double meanNorthFaceLightness(Map<BlockPos, BlockState> plan) {
        return plan.values().stream().mapToDouble(state -> Pigments.appearance(state, Direction.NORTH).l()).average().orElseThrow();
    }

    private static boolean hasFiveDistinctBlocks(BrushMix mix) {
        return mix != null && mix.blocks().size() == 5 && mix.blocks().stream().distinct().count() == 5;
    }

    private void exerciseBrushMixEdits() {
        step("record the five automatic blocks before editing", client -> {
            var mix = ((PaintbrushScreen) ClientInput.screen(client)).mix();
            require(hasFiveDistinctBlocks(mix), "Expected five distinct blocks before editing the Darker mix");
            sidebarMix = mix;
        });
        clickBrushSidebar("remove the fifth block", 134, 89 + 20 * 4);
        waitFor("removing the fifth block to retain the first four in order", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.darker() && sameLock()
                        && screen.mix().blocks().equals(sidebarMix.blocks().subList(0, 4)));
        clickBrushSidebar("add a fifth block", 60, 68);
        searchBrushPicker("minecraft:birch_planks");
        clickBrushSidebar("Birch Planks for the fifth block", 20, 100);
        waitFor("adding a distinct fifth block while retaining the first four", client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.darker() && sameLock()
                        && hasFiveDistinctBlocks(screen.mix()) && screen.mix().blocks().getLast() == Blocks.BIRCH_PLANKS
                        && screen.mix().blocks().subList(0, 4).equals(sidebarMix.blocks().subList(0, 4)));
        step("record the five blocks and preview before swapping", client -> {
            sidebarMix = ((PaintbrushScreen) ClientInput.screen(client)).mix();
            require(sidebarMix.main() == Blocks.STONE_BRICKS && !sidebarMix.blocks().contains(Blocks.OAK_PLANKS),
                    "The swap fixture needs Stone Bricks in the first row and Oak Planks available");
            expectedPlan = Map.copyOf(PaintClient.changes());
        });
        clickBrushSidebar("swap the second block", 45, 89 + 20);
        frame("paintbrush-sidebar-swap", image -> {});
        searchBrushPicker("minecraft:stone_bricks");
        step("hover the checked Stone Bricks result", client -> pointAtBrushGui(client, 20, 100));
        frame("paintbrush-sidebar-swap-checked", PaletteClientTest::checkBrushPickerMark);
        clickBrushSidebar("the already-used Stone Bricks result", 20, 100);
        step("verify the checked result leaves the picker, mix and preview intact", client -> {
            require(ClientInput.screen(client) instanceof PaintbrushScreen screen && sameLock()
                            && screen.darker() && screen.intensity() == 100 && sidebarMix.equals(screen.mix())
                            && brushPickerSearch(screen).getValue().equals("minecraft:stone_bricks")
                            && PaintClient.changes().equals(expectedPlan),
                    "A checked result must keep the search open without replacing or previewing a duplicate block");
        });
        searchBrushPicker("minecraft:oak_planks");
        clickBrushSidebar("Oak Planks for the second block", 20, 100);
        waitFor("swapping only the second block and preserving the five-block preview", client -> {
            if (!(ClientInput.screen(client) instanceof PaintbrushScreen screen) || !hasFiveDistinctBlocks(screen.mix())) return false;
            var blocks = screen.mix().blocks();
            return screen.darker() && screen.mix().pattern() == BrushMix.Pattern.PATCHES && screen.intensity() == 100
                    && sameLock() && !PaintClient.changes().isEmpty()
                    && blocks.getFirst() == sidebarMix.main() && blocks.get(1) == Blocks.OAK_PLANKS
                    && blocks.subList(2, 5).equals(sidebarMix.blocks().subList(2, 5));
        });
    }

    private static EditBox brushPickerSearch(PaintbrushScreen screen) {
        return screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .filter(EditBox::isVisible).findFirst()
                .orElseThrow(() -> new AssertionError("Expected the brush picker search to remain visible"));
    }

    private void searchBrushPicker(String query) {
        clickBrushSidebar("the brush picker search", 30, 62);
        step("search the brush picker for " + query, client -> {
            ClientInput.key(client, InputConstants.KEY_A, 'a', InputConstants.PRESS, InputConstants.MOD_CONTROL);
            ClientInput.key(client, InputConstants.KEY_A, 'a', InputConstants.RELEASE, InputConstants.MOD_CONTROL);
            ClientInput.type(client, query);
        });
        waitFor("the brush picker to show results for " + query, client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && brushPickerSearch(screen).getValue().equals(query));
    }

    private static void checkBrushPickerMark(NativeImage image) {
        var window = Minecraft.getInstance().getWindow();
        double scale = image.getWidth() / (double) window.getGuiScaledWidth();
        // The first result starts at (11, 90). Sample the dark badge and both strokes of its white check.
        require((image.getPixel((int) (23.5 * scale), (int) (91.5 * scale)) & 0xffffff) == 0x171717,
                "The already-used Stone Bricks result needs a dark checkmark badge");
        int[] rows = {94, 95, 96, 95, 94, 93, 92};
        for (int i = 0; i < rows.length; i++) {
            int pixel = image.getPixel((int) ((23.5 + i) * scale), (int) ((rows[i] + .5) * scale));
            require((pixel & 0xffffff) == 0xffffff, "Missing checkmark stroke on Stone Bricks at column " + i);
        }
    }

    private void chooseBrushPattern(BrushMix.Pattern pattern, int row) {
        clickBrushSidebar("the Pattern dropdown", 70, client ->
                87 + 20 * ((PaintbrushScreen) ClientInput.screen(client)).mix().blocks().size());
        clickBrushSidebar("the " + pattern + " pattern row", 70, 75 + 18 * row);
        waitFor("the live brush mix to remain Darker and use " + pattern, client ->
                ClientInput.screen(client) instanceof PaintbrushScreen screen && screen.darker() && screen.mix() != null
                        && screen.mix().pattern() == pattern);
    }

    private void pressPaletteKey() {
        step("press J", client -> ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.PRESS, 0));
        step("release J", client -> ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.RELEASE, 0));
    }

    private void clickBrushSidebar(String name, int guiX, int guiY) {
        clickBrushSidebar(name, guiX, client -> guiY);
    }

    private void clickBrushSidebar(String name, int guiX, ToIntFunction<Minecraft> guiY) {
        step("point at " + name, client -> {
            require(ClientInput.screen(client) instanceof PaintbrushScreen, "Expected the Paintbrush sidebar");
            pointAtBrushGui(client, guiX, guiY.applyAsInt(client));
        });
        step("click " + name, client -> mouseButton(client, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS));
        step("release " + name, client -> mouseButton(client, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE));
    }

    private void pointAtBrushGui(Minecraft client, int guiX, int guiY) {
        var window = client.getWindow();
        int height = window.getGuiScaledHeight();
        cursorX = guiX * (double) window.getScreenWidth() / window.getGuiScaledWidth();
        cursorY = (guiY < 0 ? height + guiY : guiY) * (double) window.getScreenHeight() / height;
        ClientInput.move(client, cursorX, cursorY);
    }

    private static int[] sidebarWallPixels(NativeImage image) {
        // Crop to the build near the center, outside the sidebar, controls and crosshair.
        int left = image.getWidth() * 30 / 100, top = image.getHeight() * 24 / 100;
        int right = image.getWidth() * 72 / 100, bottom = image.getHeight() * 66 / 100;
        int[] pixels = new int[((right - left + 3) / 4) * ((bottom - top + 3) / 4)];
        int index = 0;
        for (int y = top; y < bottom; y += 4) for (int x = left; x < right; x += 4) {
            pixels[index++] = image.getPixel(x, y);
        }
        return pixels;
    }

    private static double meanPixelDifference(int[] a, int[] b) {
        long sum = 0;
        for (int i = 0; i < a.length; i++) for (int channel = 0; channel < 24; channel += 8) {
            sum += Math.abs((a[i] >> channel & 255) - (b[i] >> channel & 255));
        }
        return sum / (3.0 * a.length);
    }

    private void exerciseScale(int scale) {
        // Both sample walls are reused for the separate brush history checks.
        int offset = scale == 2 ? 0 : 40;
        var sample = SAMPLE.east(offset);
        var camera = CAMERA.add(offset, 0, 0);
        var sampleSource = scale == 2 ? Blocks.STONE : Blocks.OAK_PLANKS;
        server("stage the wall and equip a blank Palette for GUI scale " + scale, player -> {
            for (int x = 5; x <= 9; x++) {
                for (int z = -5; z <= 1; z++) {
                    player.level().setBlockAndUpdate(new BlockPos(x + offset, 100, z), Blocks.SMOOTH_STONE.defaultBlockState());
                }
            }
            for (int x = 0; x < 32; x++) for (int y = 0; y < 12; y++) {
                player.level().setBlockAndUpdate(sample.offset(x - 12, y - 1, 0), sampleSource.defaultBlockState());
            }
            player.teleportTo(camera.x, camera.y, camera.z);
            player.getInventory().setItem(0, new ItemStack(Compat.getItemById("wands:palette")));
            player.getInventory().setSelectedSlot(0);
            player.connection.send(new ClientboundSetHeldSlotPacket(0));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK, 3));
            player.inventoryMenu.broadcastChanges();
        });
        waitFor("the grounded client and the sample block", client -> client.player.onGround()
                && client.player.position().distanceToSqr(camera) < .04 && client.level.getBlockState(sample).is(sampleSource)
                && client.player.getOffhandItem().is(Items.STICK) && client.player.getMainHandItem().getItem() instanceof PaletteItem);
        step("set GUI scale " + scale + " and aim at the wall", client -> {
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
        int paletteSlot = 10 + scale;
        Item first = scale == 2 ? Items.ANDESITE : Items.BIRCH_PLANKS;
        Item second = scale == 2 ? Items.POLISHED_ANDESITE : Items.STRIPPED_BIRCH_LOG;
        pressPaletteKey();
        waitFor("J to open the held physical Palette", client -> ClientInput.screen(client) instanceof PaletteScreen);
        step("verify J opened the blank physical Palette without sampling the wall", client -> {
            var menu = menu(client);
            require(menu.slots.isEmpty() && menu.physical != null && menu.physical.source == null
                            && menu.physical.swatches().isEmpty(),
                    "Opening the blank Palette with J must leave its sample and swatches empty");
        });
        frame("held-palette-scale-" + scale, this::locatePhysicalPanel);
        for (Item block : List.of(first, second)) {
            searchCatalog(BuiltInRegistries.ITEM.getKey(block).toString());
            captureGrid("palette-search-" + BuiltInRegistries.ITEM.getKey(block).getPath(), false);
            clickControl("add " + block, GRID_X, GRID_Y);
            var wanted = block == first ? List.of(first) : List.of(first, second);
            waitFor("the held Palette to contain " + wanted, client -> {
                var actual = menu(client).physical.swatches().stream().map(ItemStack::getItem).toList();
                waitingFor = "the held Palette to contain " + wanted + ", currently " + actual;
                if (actual.size() < wanted.size()) return false;
                require(actual.equals(wanted), "Expected these swatches " + wanted + ", found " + actual);
                return true;
            });
        }
        clickControl("save edits to the held Palette", 203, FOOTER_Y);
        waitFor("the held Palette editor to close", client -> ClientInput.screen(client) == null);
        server("verify the saved Palette and equip a fresh brush for the wall", player -> {
            var palette = player.getMainHandItem();
            var id = PaletteItem.getId(palette);
            var tones = PigmentPalette.tones(palette);
            require(!id.isBlank()
                            && tones.stream().map(face -> Pigments.state(face).getBlock().asItem()).toList().equals(List.of(first, second))
                            && player.getInventory().countItem(palette.getItem()) == scale - 1,
                    "Saving must update the held Palette with both swatches");
            unchangedInventory(player.getOffhandItem(), player.inventoryMenu.getCarried());
            saved.add(new SavedPalette(id, tones));
            player.getInventory().setItem(paletteSlot, palette);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Compat.getItemById("wands:paintbrush")));
            player.inventoryMenu.broadcastChanges();
        });
        lockWall(sampleSource);
        // Partial coverage leaves original and replacement blocks for the fresh-scan history check.
        raiseLockedPaintAmount(50);
        server("check that the automatic brush plan paints part of the wall", player -> {
            var plan = PaintService.plan(player, PlayerWand.get(player).paintLock);
            require(!plan.isEmpty() && plan.size() < lockedCells.size(),
                    "The automatic brush plan must leave original and replacement blocks for the history checks");
            if (scale == 3) oakPlan = plan;
        });
        if (scale == 2) {
            step("press Clear", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.PRESS, 0));
            step("release Clear", client -> ClientInput.key(client, InputConstants.KEY_C, 'c', InputConstants.RELEASE, 0));
            waitFor("the stone lock to clear", client -> !PaintClient.locked());
        }
    }

    private void clickControl(String label, int x, int y) {
        step("point to " + label, client -> moveCursor(client, x, y));
        pressAndRelease(label);
    }

    private void lockWall(Block source) {
        waitFor("the entire sample wall to be targetable", client -> PaintClient.selection() != null
                && PaintClient.selection().anchorState().is(source) && PaintClient.selection().cells().size() == 384);
        step("right press to lock the wall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release use", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("the server-confirmed lock", client -> PaintClient.locked());
        step("record the frozen selection and preview", client -> {
            lockedCells = List.copyOf(PaintClient.selection().cells());
        });
    }

    private void exerciseHudAndUndo() {
        waitFor("the oak wall preview before HUD and undo checks", client -> sameLock() && PaintClient.changes().equals(oakPlan));
        step("verify the locked automatic preview exposes the brush paint controls", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().isEmpty() && hud.controls().equals(List.of("Amount 50%", "Paint", "Brush looks", "Add surface", "Clear")),
                    "Unexpected controls for the automatic Paintbrush preview: " + hud);
        });
        step("right press to confirm painting the oak wall", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release confirm", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("confirmed paint to release the lock", client -> !PaintClient.locked());
        server("verify the oak wall was painted", player -> {
            for (BlockPos cell : lockedCells) {
                require(player.level().getBlockState(cell) == oakPlan.getOrDefault(cell, Blocks.OAK_PLANKS.defaultBlockState()),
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
            require(hud.controls().equals(List.of("Brush looks", "Sample block")),
                    "Aiming at the sky should offer editing without a paint action: " + hud.controls());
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
        waitFor("re-locked oak wall after undo to show the full preview", client -> sameLock() && PaintClient.changes().equals(oakPlan));
        step("right press to confirm repaint after undo", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release repaint confirm", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
        waitFor("repainted oak wall to release lock", client -> !PaintClient.locked());
        server("verify repainting after undo applied the full oak plan", player -> {
            for (BlockPos cell : lockedCells) {
                require(player.level().getBlockState(cell) == oakPlan.getOrDefault(cell, Blocks.OAK_PLANKS.defaultBlockState()),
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
        var camera = CAMERA.add(offset, 0, 0);
        server("move player in front of " + label, player -> player.teleportTo(camera.x, camera.y, camera.z));
        waitFor("the client to arrive at " + label, client -> client.player.position().distanceToSqr(camera) < .04);
        aimAtWall(label, SAMPLE.east(offset));
    }

    private void aimAtWall(String label, BlockPos sample) {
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
            var pick = new ItemStack(Items.DIAMOND_PICKAXE);
            pick.enchant(player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
            player.getInventory().setItem(2, pick);
            PlayerWand.get(player).player_data.putIntArray("Tools", new int[]{2});
            player.giveExperiencePoints(300);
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
        waitFor("the server-confirmed Survival lock", client -> PaintClient.locked());
        raiseLockedPaintAmount(100);
        step("verify locked Texture HUD shows live amount percentage only in the bottom-right HUD", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().stream().noneMatch(line -> line.contains("Amount") || line.equals("Aim at a surface")),
                    "Locked Texture HUD must not show centered Amount or Aim text: " + hud.center());
            require(hud.controls().equals(List.of("Amount 100%", "Paint", "Brush looks", "Add surface", "Clear")),
                    "Unexpected locked Texture bottom-right HUD controls: " + hud.controls());
        });
        step("scroll down to decrease Texture amount in place", client -> ClientInput.scroll(client, -1));
        step("verify scrolling down updated the bottom-right HUD percentage in place", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.center().stream().noneMatch(line -> line.contains("Amount") || line.equals("Aim at a surface")),
                    "Scrolling Texture must keep Amount in the controls: " + hud.center());
            require(hud.controls().equals(List.of("Amount 95%", "Paint", "Brush looks", "Add surface", "Clear")),
                    "Scrolling down did not update bottom-right Amount in place: " + hud.controls());
        });
        step("scroll back up to restore Texture amount in place", client -> ClientInput.scroll(client, 1));
        step("verify scrolling up restored the bottom-right HUD percentage in place", client -> {
            var hud = PaintClient.hudSnapshot(client);
            require(hud.controls().equals(List.of("Amount 100%", "Paint", "Brush looks", "Add surface", "Clear")),
                    "Scrolling up did not restore bottom-right Amount in place: " + hud.controls());
        });
        step("record the palette-free brush preview", client -> lockedCells = List.copyOf(PaintClient.selection().cells()));
        server("stock a planned automatic tone across three material holders", player -> {
            expectedPlan = PaintService.plan(player, PlayerWand.get(player).paintLock);
            stockedTone = expectedPlan.values().stream().map(state -> state.getBlock().asItem())
                    .filter(item -> item != Items.STONE) // Silk Touch returns the source stone, keeping it separate from paint stock.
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
        server("preview and stock readouts preserve every holder", player -> {
            var inventory = player.getInventory();
            require(inventory.getItem(3).getCount() == 1 && Compat.get_shulker_contents(player.getOffhandItem()).get(6).getCount() == 1
                    && MagicBagItem.getTotal(inventory.getItem(5)) == 1 && player.getOffhandItem().is(Items.SHULKER_BOX)
                    && PaintService.automatic(player, player.getMainHandItem(), PlayerWand.get(player).paintLock)
                    && lockedCells.stream().allMatch(pos -> player.level().getBlockState(pos) == wall),
                    "Automatic preview spent material or painted a block");
        });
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
        var brickFace = Pigments.appearance(Blocks.BRICKS.defaultBlockState(), Direction.NORTH);
        server("equip a standalone Palette opposite the cut end of an oak log", player -> {
            player.getInventory().clearContent();
            player.getInventory().setSelectedSlot(0);
            var stock = new ItemStack(Items.EMERALD_BLOCK, 19);
            stock.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Studio reserve"));
            player.getInventory().setItem(9, stock);
            player.getInventory().setItem(10, new ItemStack(Items.EMERALD_BLOCK, 12));
            var shulker = new ItemStack(Items.SHULKER_BOX);
            var contents = Compat.get_shulker_contents(shulker);
            var catalogStock = PhysicalPaletteEditor.catalog().stream()
                    .filter(item -> item != Items.DIAMOND_BLOCK && item != Items.EMERALD_BLOCK).toList();
            for (int i = 0; i < contents.size(); i++) contents.set(i, new ItemStack(catalogStock.get(i)));
            // Stock enough distinct blocks to fill the four-row catalog and reach its second page.
            for (int slot = 12; slot < 36; slot++) {
                player.getInventory().setItem(slot, new ItemStack(catalogStock.get(contents.size() + slot - 12)));
            }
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
            checkPaletteTitle(image);
            require(tileBorder(image, SWATCH_LEFT + 3, SWATCH_TOP) == 0x373737,
                    "The empty add swatch should align with the Palette title");
            require(containsColor(image, SWATCH_LEFT + 4, SWATCH_TOP + 4, SWATCH_LEFT + 14, SWATCH_TOP + 14, 0x404040),
                    "The first empty swatch should show a plus");
        });
        server("verify the open physical Palette remains bound to the held item", player ->
                require(player.containerMenu instanceof PaletteMenu palette && palette.physical != null && palette.stillValid(player),
                        "The server closed or invalidated the physical Palette; menu=" + player.containerMenu
                                + ", held=" + player.getMainHandItem() + ", alive=" + player.isAlive()));
        exerciseCatalogSearch();
        clickControl("use Inventory for the first Survival sample", INVENTORY_X, SEARCH_Y + 8);
        waitFor("the Inventory source on the actual Palette stack", client -> menu(client).physical.inventorySource()
                && Compat.getBoolean(Compat.getTags(client.player.getMainHandItem()), "PaletteInventoryOnly").orElse(false));
        server("verify the Inventory source is committed before closing", player -> {
            var menu = (PaletteMenu) player.containerMenu;
            require(menu.physical.inventorySource()
                            && Compat.getBoolean(Compat.getTags(player.getMainHandItem()), "PaletteInventoryOnly").orElse(false),
                    "The held Palette should have the Inventory source");
        });
        closePhysicalEditor();
        server("put away the catalog stock before sampling in Survival", player -> {
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            for (int slot = 12; slot < 36; slot++) player.getInventory().setItem(slot, ItemStack.EMPTY);
            player.inventoryMenu.broadcastChanges();
        });
        moveToWall("the cut end after the editor releases its cursor", offset);
        waitFor("the north-facing log end under the crosshair with only emerald stock", client ->
                client.player.getOffhandItem().isEmpty() && client.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                        && hit.getBlockPos().equals(sample) && hit.getDirection() == Direction.NORTH
                        && client.level.getBlockState(sample).equals(log));
        rightClick("sample the log end");
        waitFor("the visible standalone editor opened by sampling", client -> ClientInput.screen(client) instanceof PaletteScreen);
        step("verify a single right-click sampled oak and generated the stocked gradient", client -> {
            var editor = menu(client).physical;
            var swatches = editor.swatches();
            require(endGrain.equals(editor.source) && PaletteItem.getMode(editor.draft) == PaletteItem.PaletteMode.VERTICAL_GRADIENT
                            && swatches.size() == 1 && swatches.getFirst().is(Items.EMERALD_BLOCK),
                    "Sampling the log must show " + endGrain + ", got source=" + editor.source
                            + ", mode=" + PaletteItem.getMode(editor.draft) + ", swatches=" + swatches
                            + ", inventorySource=" + editor.inventorySource());
        });
        frame("physical-palette-inventory-source", this::checkPaletteTitle);
        clickControl("uncheck Inventory to refit the sample to the full atlas", INVENTORY_X, SEARCH_Y + 8);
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
            checkPaletteTitle(image);
            require(containsColor(image, 12, FOOTER_Y - 5, 180, FOOTER_Y + 6, 0x843a34),
                    "The full-atlas gradient should still show its missing-block warning");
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
            require(tileBorder(image, SWATCH_LEFT + SWATCH_STEP * sampledBlocks.size() + 3, SWATCH_TOP) == 0x373737,
                    "The outlined add slot should follow the generated swatches");
        });
        step("hover the missing final swatch", client ->
                moveCursor(client, SWATCH_LEFT + SWATCH_STEP * (sampledBlocks.size() - 1) + 8, SWATCH_TOP));
        frame("physical-palette-missing-swatch-tooltip", image ->
                checkSwatchNameTooltip(image, sampledBlocks.size() - 1, sampledBlocks.getLast()));
        closePhysicalEditor();
        // Keep a different block under the crosshair while J opens the current Palette.
        server("replace the pointed log with bricks", player -> player.level().setBlockAndUpdate(sample, Blocks.BRICKS.defaultBlockState()));
        waitFor("the brick block under the crosshair", client -> client.level.getBlockState(sample).is(Blocks.BRICKS));
        step("press J on the brick wall", client -> ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.PRESS, 0));
        step("release J", client -> ClientInput.key(client, InputConstants.KEY_J, 'j', InputConstants.RELEASE, 0));
        checkPhysicalReopen(endGrain);
        frame("physical-palette-j-retains-log-sample", this::checkPaletteTitle);
        closePhysicalEditor();
        step("look up into open sky", client -> {
            client.player.setXRot(-90);
            client.player.xRotO = -90;
        });
        waitFor("the crosshair to miss all blocks", client -> client.hitResult != null
                && client.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.MISS);
        rightClick("open the current Palette in air");
        checkPhysicalReopen(endGrain);
        closePhysicalEditor();
        aimAtWall("the bricks", sample);
        waitFor("the bricks to be targeted again", client -> client.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getBlockPos().equals(sample) && hit.getDirection() == Direction.NORTH
                && client.level.getBlockState(sample).is(Blocks.BRICKS));
        rightClick("sample the brick face");
        waitFor("the Palette to sample the bricks with its full-atlas preference", client ->
                ClientInput.screen(client) instanceof PaletteScreen && brickFace.equals(menu(client).physical.source)
                        && menu(client).physical.swatches().stream().anyMatch(stack -> !stack.is(Items.EMERALD_BLOCK)));
        frame("physical-palette-brick-sample", this::checkPaletteTitle);
        closePhysicalEditor();
        server("restore the original oak log for a new sample", player -> player.level().setBlockAndUpdate(sample, log));
        aimAtWall("the restored oak log", sample);
        waitFor("the crosshair to target the restored log end", client -> client.level.getBlockState(sample).equals(log)
                && client.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getBlockPos().equals(sample) && hit.getDirection() == Direction.NORTH);
        rightClick("sample the restored oak log");
        checkPhysicalReopen(endGrain);
        step("choose a Similar block outside the sampled log ramp", client ->
                appendedTone = menu(client).physical.similar().stream()
                        .map(face -> Pigments.state(face).getBlock().asItem())
                        .filter(item -> item instanceof net.minecraft.world.item.BlockItem && !sampledBlocks.contains(item))
                        .findFirst().orElseThrow());
        server("stock both named and ordinary stacks of the Similar block", player -> {
            var named = new ItemStack(appendedTone, 19);
            named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                    net.minecraft.network.chat.Component.literal("Studio reserve"));
            player.getInventory().setItem(9, named);
            player.getInventory().setItem(10, new ItemStack(appendedTone, 12));
            player.getInventory().setItem(11, ItemStack.EMPTY);
            player.inventoryMenu.broadcastChanges();
        });
        searchCatalog(() -> BuiltInRegistries.ITEM.getKey(appendedTone).toString(), "the stocked Similar block");
        captureGrid("similar-stocked-drag", false);
        step("press the stocked Similar block in the catalog", client -> {
            moveCursor(client, GRID_X, GRID_Y);
            mouseButton(client, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
        });
        step("drag the catalog reference onto the outlined slot", client ->
                moveCursor(client, SWATCH_LEFT + SWATCH_STEP * sampledBlocks.size() + 8, SWATCH_TOP + 8));
        step("release the Similar block into the outline", client ->
                mouseButton(client, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE));
        waitFor("one new swatch with twelve usable blocks", client -> {
            var menu = menu(client);
            var swatches = menu.physical.swatches();
            waitingFor = "one new " + appendedTone + " swatch after " + sampledBlocks + ", currently " + swatches
                    + " with stock " + menu.availableCount(swatches.size() - 1);
            return swatches.size() == sampledBlocks.size() + 1 && swatches.getLast().is(appendedTone)
                    && swatches.getLast().getCount() == 1 && menu.availableCount(swatches.size() - 1) == 12;
        });
        server("verify the appended reference and both real stacks", player -> {
            var menu = (PaletteMenu) player.containerMenu;
            var named = player.getInventory().getItem(9);
            var reference = menu.physical.swatches().getLast();
            var ordinary = player.getInventory().getItem(10);
            require(menu.slots.isEmpty() && menu.getCarried().isEmpty()
                            && ItemStack.isSameItemSameComponents(reference, appendedTone.getDefaultInstance())
                            && reference.getCount() == 1 && named.is(appendedTone) && named.getCount() == 19
                            && named.getHoverName().getString().equals("Studio reserve")
                            && ordinary.is(appendedTone) && ordinary.getCount() == 12,
                    "A Similar catalog drop must add one block reference and preserve the player's named and ordinary stock");
        });
        step("move away from the appended swatch", client -> moveCursor(client, -5, 5));
        frame("physical-palette-inventory-drop", this::locatePhysicalPanel);
        clickControl("increase the selected block's weight beside Remove", 266, SWATCH_TOP + 8);
        waitFor("the selected weight to increase to two", client -> menu(client).physical.swatches().getLast().getCount() == 2);
        step("clear the weight tooltip for the control layout", client -> moveCursor(client, -5, 5));
        frame("physical-palette-weight-controls", image -> {
            locatePhysicalPanel(image);
            require(showsButton(image, 223, SWATCH_TOP, true) && tileBorder(image, 235, SWATCH_TOP) == 0xc6c6c6
                            && showsButton(image, 237, SWATCH_TOP, true) && showsButton(image, 260, SWATCH_TOP, true),
                    "The enabled weight controls should follow Remove with a gap");
            requirePanelBackground(image, SWATCH_LEFT, 55, 272, SEARCH_Y, "Only a narrow gap should separate the swatches and search");
        });
        step("record the expected reversed blocks and sampled faces", client -> {
            var editor = menu(client).physical;
            sampledBlocks = editor.swatches().stream().map(ItemStack::getItem).toList().reversed();
            expectedFaces = IntStream.range(0, sampledBlocks.size()).mapToObj(editor::face).toList().reversed();
        });
        clickControl("open the Pattern dropdown", PATTERN_X, PATTERN_Y);
        step("verify opening the pattern list leaves Gradient selected", client -> require(
                PaletteItem.getMode(menu(client).physical.draft) == PaletteItem.PaletteMode.VERTICAL_GRADIENT,
                "Opening the Pattern dropdown changed the draft before an option was selected"));
        frame("physical-palette-pattern-dropdown", image -> {});
        clickControl("dismiss Pattern over Save as New Palette", 229, FOOTER_Y);
        step("check the dropdown dismissal left the draft open", client ->
                require(ClientInput.screen(client) instanceof PaletteScreen
                                && menu(client).physical.swatches().size() == sampledBlocks.size()
                                && client.player.getInventory().getItem(1).isEmpty(),
                        "The outside click also activated Save as New Palette"));
        clickControl("open Pattern after dismissing it", PATTERN_X, PATTERN_Y);
        clickControl("select Random", PATTERN_X, PATTERN_FIRST_Y);
        waitFor("the Random pattern", client -> PaletteItem.getMode(menu(client).physical.draft) == PaletteItem.PaletteMode.RANDOM);
        clickControl("reverse all swatches in Random", 190, SWATCH_TOP + 8);
        waitFor("the weighted block to move to the start of the reversed swatches", client -> {
            var editor = menu(client).physical;
            return editor.selected == 0 && editor.swatches().getFirst().getCount() == 2
                    && editor.swatches().stream().map(ItemStack::getItem).toList().equals(sampledBlocks)
                    && IntStream.range(0, sampledBlocks.size()).mapToObj(editor::face).toList().equals(expectedFaces);
        });
        frame("physical-palette-reverse-tooltip", image -> {});
        clickControl("decrease the selected block's weight beside Remove", 242, SWATCH_TOP + 8);
        waitFor("the first swatch's weight to return to one", client -> menu(client).physical.swatches().getFirst().getCount() == 1);
        clickControl("reopen the Pattern dropdown", PATTERN_X, PATTERN_Y);
        clickControl("select Vertical gradient", PATTERN_X, PATTERN_FIRST_Y + 2 * OPTION_HEIGHT);
        waitFor("the vertical gradient", client -> PaletteItem.getMode(menu(client).physical.draft) == PaletteItem.PaletteMode.VERTICAL_GRADIENT
                && !PaletteItem.horizontal(menu(client).physical.draft));
        clickControl("open Pattern to choose the other gradient direction", PATTERN_X, PATTERN_Y);
        clickControl("select Horizontal gradient", PATTERN_X, PATTERN_FIRST_Y + 3 * OPTION_HEIGHT);
        waitFor("the horizontal gradient", client -> PaletteItem.getMode(menu(client).physical.draft) == PaletteItem.PaletteMode.VERTICAL_GRADIENT
                && PaletteItem.horizontal(menu(client).physical.draft));
        step("move the pointer outside the editor for a clear layout capture", client -> {
            ClientInput.clearToasts(client);
            moveCursor(client, -5, 5);
        });
        frame("physical-palette-editor", this::locatePhysicalPanel);
        waitFor("the swatch to show twelve usable blocks", client ->
                menu(client).availableCount(0) == 12);
        step("hover the appended swatch", client ->
                moveCursor(client, SWATCH_LEFT + 8, SWATCH_TOP));
        frame("physical-palette-swatch-tooltip", image -> checkSwatchNameTooltip(image, 0, appendedTone));
        clickControl("save a separate physical Palette", 229, FOOTER_Y);
        waitFor("the separate Saved Palette in the adjacent hotbar slot", client -> ClientInput.screen(client) == null
                && client.player.getInventory().getItem(1).getItem() instanceof PaletteItem);
        step("check the hotbar icons and the Saved hover blocks", client -> {
            var automatic = client.player.getMainHandItem();
            var copy = client.player.getInventory().getItem(1);
            require(PaletteItem.isAutomatic(automatic) && automatic.hasFoil() && !PaletteItem.isAutomatic(copy) && !copy.hasFoil(),
                    "Sampled Automatic and Saved should have different item states and glint");
            require(PaletteItem.getMode(copy) == PaletteItem.PaletteMode.VERTICAL_GRADIENT
                            && PaletteItem.horizontal(copy) && PigmentPalette.tones(copy).equals(expectedFaces),
                    "Save must keep the selected horizontal gradient and actual reversed faces");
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
        clickControl("use the empty plus swatch to find a block", SWATCH_LEFT + 8, SWATCH_TOP + 8);
        step("verify the plus focuses search and the blank Palette starts unfiltered", client -> {
            require(searchField(client).isFocused(), "Clicking the plus swatch should focus search");
            require(!menu(client).physical.inventorySource(), "A blank Palette should start with Inventory unchecked");
        });
        step("hover the Inventory checkbox", client -> moveCursor(client, INVENTORY_X, SEARCH_Y + 8));
        frame("physical-palette-inventory-tooltip", this::locatePhysicalPanel);
        clickControl("check Inventory for the blank Palette", INVENTORY_X, SEARCH_Y + 8);
        waitFor("the Inventory filter to turn on", client -> menu(client).physical.inventorySource());
        captureGrid("inventory-grid", false);
        clickControl("show the second page of connected inventory blocks", PAGER_X + 8, PAGE_DOWN_Y + 8);
        captureGrid("inventory-grid-page-two", true);
        searchCatalog("minecraft:diamond_block");
        captureEmptyCatalog("inventory-unowned-diamond");
        clickControl("uncheck Inventory with the same diamond search", INVENTORY_X, SEARCH_Y + 8);
        waitForQuery(() -> "minecraft:diamond_block");
        captureGrid("unfiltered-diamond", false);
        clickControl("add the unowned diamond as the first swatch", GRID_X, GRID_Y);
        waitFor("one diamond catalog reference", client -> {
            var swatches = menu(client).physical.swatches();
            return swatches.size() == 1 && swatches.getFirst().is(Items.DIAMOND_BLOCK);
        });
        waitForQuery(() -> "");
        step("verify diamond has a short list and clear the pointer", client -> {
            require(menu(client).physical.similar().size() < 32, "Diamond Similar should stop at the close matches");
            moveCursor(client, 275, 5);
        });
        frame("physical-palette-similar-diamond", image -> {
            locatePhysicalPanel(image);
            require(showsButton(image, PAGER_X, PAGE_DOWN_Y, false), "Diamond Similar should have no second page");
        });
        clickControl("remove the diamond seed", 229, SWATCH_TOP + 8);
        waitFor("the Palette to become blank again", client -> menu(client).physical.swatches().isEmpty());
        searchCatalog("minecraft:clay");
        clickControl("add clay from the blank catalog", GRID_X, GRID_Y);
        waitFor("clay to become the selected swatch", client -> {
            var editor = menu(client).physical;
            return editor.swatches().size() == 1 && editor.swatches().getFirst().is(Items.CLAY);
        });
        waitForQuery(() -> "");
        captureGrid("similar-grid", false);
        clickControl("show the second page of clay's Similar colors", PAGER_X + 8, PAGE_DOWN_Y + 8);
        captureGrid("similar-grid-page-two", true);
        step("record the Similar faces to pick for clay", client -> {
            var editor = menu(client).physical;
            var similar = editor.similar();
            require(similar.size() > CATALOG_PAGE_SIZE, "Clay Similar should fill a second page");
            secondPageSimilarFace = similar.get(CATALOG_PAGE_SIZE);
            filteredSimilarFace = similar.stream().skip(CATALOG_PAGE_SIZE)
                    .filter(face -> similar.stream().filter(other -> other.id().contains(face.id())).findFirst().orElseThrow().equals(face))
                    .filter(face -> PhysicalPaletteEditor.catalog().contains(Pigments.state(face).getBlock().asItem()))
                    .filter(face -> editor.catalogCount(Pigments.state(face).getBlock().asItem()) == 0)
                    .findFirst().orElseThrow(() -> new AssertionError("Clay Similar needs an unstocked, searchable face on a later page"));
        });
        clickControl("add the first Similar block on page two", GRID_X, GRID_Y);
        waitFor("the second-page Similar face in the second swatch", client -> {
            var editor = menu(client).physical;
            return editor.swatches().size() == 2 && secondPageSimilarFace.equals(editor.face(1));
        });
        step("verify Similar excludes the newly selected face", client -> {
            var editor = menu(client).physical;
            require(editor.selected == 1 && !editor.similar().contains(secondPageSimilarFace),
                    "The catalog should immediately match the newly added swatch");
        });
        waitForServerSwatches(2);
        server("verify the exact Similar face and unchanged inventory on the server", player -> {
            var menu = (PaletteMenu) player.containerMenu;
            require(menu.physical.swatches().size() == 2 && secondPageSimilarFace.equals(menu.physical.face(1))
                            && menu.getCarried().isEmpty() && player.getInventory().getItem(9).getCount() == 19
                            && player.getInventory().getItem(10).getCount() == 12
                            && player.getInventory().countItem(Items.DIAMOND_BLOCK) == 0,
                    "The Similar choice must preserve its displayed face and leave the real inventory intact");
        });
        clickControl("move the selected reference left", 203, SWATCH_TOP + 8);
        waitFor("the Similar face to move to the first swatch", client -> {
            var editor = menu(client).physical;
            return editor.selected == 0 && secondPageSimilarFace.equals(editor.face(0));
        });
        step("clear the reorder tooltip", client -> moveCursor(client, -5, 5));
        frame("physical-palette-first-swatch-controls", image -> {
            locatePhysicalPanel(image);
            require(showsButton(image, 184, SWATCH_TOP, true) && showsButton(image, 197, SWATCH_TOP, false)
                            && showsButton(image, 210, SWATCH_TOP, true),
                    "Reverse should sit beside the disabled Move Left and enabled Move Right controls");
        });
        clickControl("move the selected reference right", 216, SWATCH_TOP + 8);
        waitFor("clay followed by the Similar face", client -> {
            var editor = menu(client).physical;
            return editor.selected == 1 && secondPageSimilarFace.equals(editor.face(1));
        });
        clickControl("select clay to change the matching swatch", SWATCH_LEFT + 8, SWATCH_TOP + 8);
        waitFor("clay to drive Similar again", client -> {
            var editor = menu(client).physical;
            return editor.selected == 0 && editor.similar().contains(secondPageSimilarFace);
        });
        searchCatalog(() -> filteredSimilarFace.id(), "an unstocked Similar block");
        captureGrid("similar-search", false);
        clickControl("check Inventory with the same search", INVENTORY_X, SEARCH_Y + 8);
        waitFor("the Similar Inventory filter to turn on", client -> menu(client).physical.inventorySource());
        waitForQuery(() -> filteredSimilarFace.id());
        captureEmptyCatalog("similar-inventory-same-query");
        clickControl("uncheck Inventory with the same search", INVENTORY_X, SEARCH_Y + 8);
        waitForQuery(() -> filteredSimilarFace.id());
        captureGrid("similar-same-query", false);
        clickControl("add the filtered face from the first visible tile", GRID_X, GRID_Y);
        waitFor("the filtered Similar choice to be appended", client -> menu(client).physical.swatches().size() == 3);
        waitForServerSwatches(3);
        server("check that the displayed filtered face reached the server", player -> {
            var editor = ((PaletteMenu) player.containerMenu).physical;
            require(editor.swatches().size() == 3 && filteredSimilarFace.equals(editor.face(2)),
                    "Filtered Similar used the visible tile index instead of the selected face: expected "
                            + filteredSimilarFace + ", found " + editor.face(2));
        });
    }

    private void captureEmptyCatalog(String name) {
        step("clear the pointer for " + name, client -> moveCursor(client, 275, 5));
        frame("physical-palette-" + name, image -> {
            locatePhysicalPanel(image);
            require(tileBorder(image, GRID_X - 8, GRID_Y - 8) == 0xc6c6c6, "Expected no visible catalog result in " + name);
        });
    }

    private void captureGrid(String name, boolean secondPage) {
        step("check the shared search field and clear the pointer for " + name, client -> {
            require(menu(client).slots.isEmpty(), "The physical Palette exposed player inventory slots on " + name);
            var search = searchField(client);
            int left = (client.getWindow().getGuiScaledWidth() - 284) / 2;
            int top = (client.getWindow().getGuiScaledHeight() - 195) / 2;
            require(search.getX() >= left + SEARCH_X && search.getY() >= top + SEARCH_Y
                            && search.getX() + search.getWidth() <= left + SEARCH_X + SEARCH_WIDTH
                            && search.getY() + search.getHeight() <= top + SEARCH_Y + 16
                            && search.getWidth() >= SEARCH_WIDTH - 8,
                    "Search should fill the catalog row up to the Inventory checkbox in " + name);
            moveCursor(client, 275, 5);
        });
        frame("physical-palette-" + name, image -> {
            locatePhysicalPanel(image);
            require(tileBorder(image, GRID_X - 8, GRID_Y - 8) == 0x373737, "Expected a block at the grid origin in " + name);
            require(showsButton(image, PAGER_X, PAGE_UP_Y, secondPage),
                    "The Previous button must reflect the current page in " + name);
        });
    }

    private boolean showsButton(NativeImage image, int x, int y, boolean enabled) {
        // Both vanilla button sprites have a black border; the upper-left bevel distinguishes their states.
        return tileBorder(image, x, y) == 0x000000 && tileBorder(image, x + 1, y + 1) == (enabled ? 0xaaaaaa : 0x2b2b2b);
    }


    private static EditBox searchField(Minecraft client) {
        return ((PaletteScreen) ClientInput.screen(client)).children().stream().filter(EditBox.class::isInstance)
                .map(EditBox.class::cast).filter(EditBox::isVisible).findFirst()
                .orElseThrow(() -> new AssertionError("The active Palette catalog must have a visible search field"));
    }

    private void searchCatalog(String query) {
        searchCatalog(() -> query, query);
    }

    private void searchCatalog(Supplier<String> value, String label) {
        clickControl("focus the catalog search from its left padding", SEARCH_X + 1, SEARCH_Y + 8);
        step("type the catalog query " + label, client -> {
            String query = value.get();
            ClientInput.key(client, InputConstants.KEY_A, 'a', InputConstants.PRESS, InputConstants.MOD_CONTROL);
            ClientInput.key(client, InputConstants.KEY_A, 'a', InputConstants.RELEASE, InputConstants.MOD_CONTROL);
            if (query.isEmpty()) {
                ClientInput.key(client, InputConstants.KEY_BACKSPACE, '\b', InputConstants.PRESS, 0);
                ClientInput.key(client, InputConstants.KEY_BACKSPACE, '\b', InputConstants.RELEASE, 0);
            } else ClientInput.type(client, query);
        });
        waitForQuery(value);
    }

    private void waitForQuery(Supplier<String> query) {
        waitFor("the active catalog to retain the search text", client -> {
            var search = searchField(client);
            waitingFor = "search text '" + query.get() + "', currently '" + search.getValue() + "'";
            return search.getValue().equals(query.get());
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
        var window = Minecraft.getInstance().getWindow();
        int guiWidth = window.getGuiScaledWidth();
        int guiHeight = window.getGuiScaledHeight();
        int width = 284, height = 195;
        double scale = image.getWidth() / (double) guiWidth;
        int x = (int) Math.round((guiWidth - width) / 2 * scale);
        int y = (int) Math.round((guiHeight - height) / 2 * scale);
        panel = new Panel(x, y, (int) Math.round(width * scale), image.getWidth(), image.getHeight(), width);
        require(x >= 0 && y >= 0 && x + panel.width <= image.getWidth() && y + height * scale <= image.getHeight(),
                "Part of the standalone Palette editor is outside the framebuffer");
        require(tileBorder(image, 8, 0) == 0x000000 && tileBorder(image, 8, 1) == 0xffffff
                        && tileBorder(image, 1, 8) == 0xffffff && tileBorder(image, 8, 4) == 0xc6c6c6
                        && tileBorder(image, width - 2, 8) == 0x555555 && tileBorder(image, 8, height - 2) == 0x555555
                        && tileBorder(image, 8, height - 1) == 0x000000,
                "The Palette should have the inventory frame with a light upper-left edge and a dark lower-right edge");
    }

    private void checkPaletteTitle(NativeImage image) {
        locatePhysicalPanel(image);
        require(containsColor(image, 8, 12, PATTERN_LEFT - 3, 22, 0x404040), "The Palette title should be visible");
        require(tileBorder(image, PATTERN_LEFT, 7) == 0x000000, "The Pattern dropdown should be beside the Palette title");
        requirePanelBackground(image, 170, 7, 272, 25, "The sampled header should be clear to the right of Pattern");
    }

    private void requirePanelBackground(NativeImage image, int left, int top, int right, int bottom, String message) {
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                require(tileBorder(image, x, y) == 0xc6c6c6, message);
            }
        }
    }

    private void checkSwatchNameTooltip(NativeImage image, int index, Item block) {
        int nameLeft = SWATCH_LEFT + SWATCH_STEP * index + 8 + 12;
        int nameRight = nameLeft + Minecraft.getInstance().font.width(block.getDefaultInstance().getHoverName());
        require(containsColor(image, nameLeft, SWATCH_TOP - 12, nameLeft + 6, SWATCH_TOP - 3, 0xffffff)
                        && containsColor(image, nameRight - 6, SWATCH_TOP - 12, nameRight, SWATCH_TOP - 3, 0xffffff),
                "The swatch tooltip should show the name of " + block);
        // A second tooltip line would cover the gap between these tiles.
        int gap = SWATCH_LEFT + SWATCH_STEP * (index + 2) - 1;
        require(tileBorder(image, gap, SWATCH_TOP + 5) == 0xc6c6c6, "The swatch tooltip should end after its name");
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

    private void rightClick(String action) {
        step("right press to " + action, client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS));
        step("release use", client -> mouseButton(client, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.RELEASE));
    }

    private boolean sameLock() {
        return PaintClient.locked() && PaintClient.selection().cells().equals(lockedCells);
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
                "The Palette editor did not preserve offhand and cursor contents");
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

    private boolean containsColor(NativeImage image, int left, int top, int right, int bottom, int color) {
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                if (tileBorder(image, x, y) == color) return true;
            }
        }
        return false;
    }

    private int tileBorder(NativeImage image, int left, int top) {
        int x = panel.x + (int) Math.floor((left + .5) * panel.scale());
        int y = panel.y + (int) Math.floor((top + .5) * panel.scale());
        return image.getPixel(x, y) & 0xffffff;
    }

    private void frame(String name, Consumer<NativeImage> check) {
        step("capture " + name, client -> {
            capture = new Capture(name, check, tick + 80);
            requestFrame(client);
        });
    }

    private void requestFrame(Minecraft client) {
        ClientInput.clearToasts(client);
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

    private void waitForServerSwatches(int expected) {
        waitFor("the server draft to contain " + expected + " swatches", client -> {
            if (serverSwatchCount != null) {
                if (!serverSwatchCount.isDone()) return false;
                int actual = serverSwatchCount.join();
                serverSwatchCount = null;
                if (actual == expected) return true;
                waitingFor = expected + " server swatches, currently " + actual;
            }
            var server = client.getSingleplayerServer();
            UUID id = client.player.getUUID();
            serverSwatchCount = CompletableFuture.supplyAsync(() -> {
                var player = server.getPlayerList().getPlayer(id);
                return ((PaletteMenu) player.containerMenu).physical.swatches().size();
            }, server);
            return false;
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
