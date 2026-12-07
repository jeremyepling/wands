//?if = 26.1.2 {
package net.nicguzzo.wands.client.camera;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.nicguzzo.wands.WandsMod;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.UUID;

import static net.nicguzzo.wands.client.camera.ArchitectsCamera.*;
import static net.nicguzzo.wands.client.camera.CameraBook.*;

public final class CameraPlates {
    private static final int MAX_EDGE = 1280;
    private static final long MAX_BYTES = 8L * 1024 * 1024;
    private static final int TEXTURE_CACHE = 6;
    private static final LinkedHashMap<Identifier, DynamicTexture> textures = new LinkedHashMap<>(8, 0.75f, true);

    private record Request(CameraBook book, View view, Pose pose) {}
    private static Request pending;
    private static boolean readingFrame;
    private static boolean grayscaleUnavailable;

    private CameraPlates() {}

    static void request(CameraBook library, View view, Pose viewpoint) {
        if (pending == null && !readingFrame) pending = new Request(library, view, viewpoint);
    }

    static void cancelCapture() {
        pending = null;
    }

    public static boolean capturing() {
        return pending != null;
    }

    public static void afterWorld(GraphicsResourceAllocator resources) {
        if (!active()) return;
        Minecraft client = game();
        if (pending != null) {
            Request request = pending;
            pending = null;
            if (request.book != book || selected == null || !request.view.id().equals(selected.id())) return;
            var target = client.getMainRenderTarget();
            float aspect = (float) target.width / target.height;
            Plate plate = new Plate(UUID.randomUUID(), request.pose, aspect);
            try {
                readingFrame = true;
                Screenshot.takeScreenshot(target, image -> {
                    try (image) {
                        store(request, plate, image);
                    } finally {
                        readingFrame = false;
                    }
                });
                shutterAt = now();
                playMechanism(SoundEvents.IRON_TRAPDOOR_CLOSE, 1.65f, 0.45f);
            } catch (RuntimeException e) {
                readingFrame = false;
                WandsMod.LOGGER.warn("Architect's Camera could not read its frame", e);
                message("The renderer could not expose this plate.");
            }
            return;
        }
        if (!wantsGrayscale() || comparison == Comparison.PLATE) return;
        try {
            PostChain chain = client.getShaderManager().getPostChain(id(lens.effect), Set.of(PostChain.MAIN_TARGET_ID));
            if (chain == null) throw new IllegalStateException("Optical post chain unavailable");
            chain.process(client.getMainRenderTarget(), resources);
        } catch (RuntimeException e) {
            grayscaleUnavailable = true;
            WandsMod.LOGGER.warn("Architect's Camera grayscale effect unavailable", e);
            message("Grayscale unavailable with the current renderer. Using clear optics.");
        }
    }

    private static void store(Request request, Plate plate, NativeImage image) {
        Path file = request.book.photograph(plate);
        float ratio = Math.min(1, (float) MAX_EDGE / Math.max(image.getWidth(), image.getHeight()));
        int w = Math.max(1, Math.round(image.getWidth() * ratio));
        int h = Math.max(1, Math.round(image.getHeight() * ratio));
        try (NativeImage small = new NativeImage(w, h, false)) {
            image.resizeSubRectTo(0, 0, image.getWidth(), image.getHeight(), small);
            Files.createDirectories(file.getParent());
            small.writeToFile(file);
            View view = request.book.find(request.view.id());
            if (book != request.book || view == null || !replace(new View(view.id(), view.dimension(), view.name(),
                    view.color(), view.mount(), view.pose(), view.lens(), plate))) {
                Files.deleteIfExists(file);
                return;
            }
            delete(view.plate());
            message("Photographic plate exposed.");
        } catch (IOException | RuntimeException e) {
            WandsMod.LOGGER.warn("Could not save Architect's Camera plate", e);
            message("The photographic plate could not be saved.");
            deleteFile(file);
        }
    }

    static boolean wantsGrayscale() {
        return lens.effect != null && !grayscaleUnavailable && !IrisState.shadersEnabled();
    }

    static boolean limitedLens() {
        return lens.effect != null && !wantsGrayscale();
    }

    private static final class IrisState {
        private static final java.lang.reflect.Method API;
        private static final java.lang.reflect.Method ENABLED;
        static {
            java.lang.reflect.Method get = null;
            java.lang.reflect.Method enabled = null;
            try {
                Class<?> iris = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                get = iris.getMethod("getInstance");
                enabled = iris.getMethod("isShaderPackInUse");
            } catch (ReflectiveOperationException | LinkageError ignored) {
            }
            API = get;
            ENABLED = enabled;
        }

        static boolean shadersEnabled() {
            if (API == null) return false;
            if (ENABLED == null) return true;
            try {
                return Boolean.TRUE.equals(ENABLED.invoke(API.invoke(null)));
            } catch (ReflectiveOperationException | LinkageError e) {
                return true;
            }
        }
    }

    static boolean canRead(CameraBook library, Plate plate) {
        if (plate == null) return false;
        try {
            Path file = library.photograph(plate);
            if (!Files.isRegularFile(file) || Files.size(file) > MAX_BYTES) return false;
            try (var stream = Files.newInputStream(file)) {
                byte[] header = stream.readNBytes(24);
                if (header.length < 24) return false;
                ByteBuffer buffer = ByteBuffer.wrap(header);
                if (buffer.getLong() != 0x89504e470d0a1a0aL || buffer.getLong() != 0x0000000d49484452L) return false;
                int w = buffer.getInt(), h = buffer.getInt();
                return w > 0 && h > 0 && w <= MAX_EDGE && h <= MAX_EDGE;
            }
        } catch (IOException e) {
            return false;
        }
    }

    static boolean thumbnail(GuiGraphicsExtractor gui, Plate plate, int x, int y, int width, int height) {
        if (plate == null) return false;
        int fitWidth = Math.max(1, Math.min(width, Math.round(height * plate.aspect())));
        int fitHeight = Math.max(1, Math.min(height, Math.round(width / plate.aspect())));
        return draw(gui, plate, x + (width - fitWidth) / 2, y + (height - fitHeight) / 2, fitWidth, fitHeight, false);
    }

    static boolean draw(GuiGraphicsExtractor gui, Plate plate, int x, int y, int width, int height, boolean gray) {
        if (plate == null) return false;
        Identifier textureId = textureId(plate, gray);
        if (textureId == null) return false;
        gui.blit(textureId, x, y, x + width, y + height, 0, 1, 0, 1);
        return true;
    }

    private static Identifier textureId(Plate plate, boolean gray) {
        Identifier id = id("plates/" + plate.id() + (gray ? "_gray" : ""));
        if (textures.get(id) != null) return id;
        if (!canRead(book, plate)) return null;
        try {
            NativeImage image = NativeImage.read(Files.newInputStream(book.photograph(plate)));
            if (gray) {
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        int rgb = image.getPixel(x, y);
                        int luma = Math.round(0.2126f * (rgb >> 16 & 255) + 0.7152f * (rgb >> 8 & 255) + 0.0722f * (rgb & 255));
                        image.setPixel(x, y, 0xff000000 | luma * 0x010101);
                    }
                }
            }
            DynamicTexture texture = new DynamicTexture(id::toString, image);
            game().getTextureManager().register(id, texture);
            textures.put(id, texture);
            if (textures.size() > TEXTURE_CACHE) release(textures.firstEntry().getKey());
            return id;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static void delete(Plate plate) {
        if (plate == null) return;
        release(id("plates/" + plate.id()));
        release(id("plates/" + plate.id() + "_gray"));
        deleteFile(book.photograph(plate));
    }

    private static void deleteFile(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            WandsMod.LOGGER.warn("Could not remove unused Architect's Camera plate {}", path, e);
        }
    }

    static void clearTextures() {
        for (Identifier id : textures.keySet().toArray(Identifier[]::new)) release(id);
        grayscaleUnavailable = false;
    }

    private static void release(Identifier id) {
        if (textures.remove(id) != null) game().getTextureManager().release(id);
    }

    static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("wands", name);
    }
}
//?}
