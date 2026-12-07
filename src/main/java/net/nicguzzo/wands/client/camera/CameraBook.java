//?if = 26.1.2 {
package net.nicguzzo.wands.client.camera;

import com.google.gson.Gson;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

final class CameraBook {
    static final int LIMIT = 32;
    static final int[] COLORS = {
            0xdb8469, 0x8dbab0, 0xddb762, 0x9da5d5, 0xc388a8, 0xa3b97e, 0x6475b7, 0xbc754b,
            0xb9506b, 0x65b796, 0xf1d67c, 0x8a72ae, 0xb1777c, 0x82944a, 0x568ab2, 0xab8c77,
            0xd26b55, 0x6ca9aa, 0xb9a44e, 0xc1b9da, 0xc96e99, 0xc2cf93, 0x7183a4, 0xe5a378,
            0x996461, 0x759887, 0xf3c69d, 0xa584c0, 0xd0888a, 0x8fb045, 0x79afcb, 0xcbac91
    };
    private static final Gson GSON = new Gson();

    enum Mount { TRIPOD, BALLOON }
    enum Visibility { TOOLS, ALWAYS, HIDDEN }
    enum Lens {
        CLEAR("Clear", null),
        GRAYSCALE("Grayscale", "camera_grayscale");

        final String label;
        final String effect;

        Lens(String label, String effect) {
            this.label = label;
            this.effect = effect;
        }
    }

    record Pose(double x, double y, double z, float yaw, float pitch, float fov) {
        Pose(Vec3 p, float yaw, float pitch, float fov) {
            this(p.x, p.y, p.z, Mth.wrapDegrees(yaw), Mth.clamp(pitch, -90, 90), Mth.clamp(fov, 15, 105));
        }

        Vec3 position() {
            return new Vec3(x, y, z);
        }

        boolean valid() {
            return Math.abs(x) <= 30_000_000 && Math.abs(z) <= 30_000_000 && Math.abs(y) <= 2048
                    && Math.abs(yaw) <= 180 && Math.abs(pitch) <= 90 && fov >= 15 && fov <= 105;
        }
    }

    record Plate(UUID id, Pose pose, float aspect) {
        boolean valid() {
            return id != null && pose != null && pose.valid() && aspect >= 0.1f && aspect <= 10;
        }
    }

    record View(UUID id, String dimension, String name, int color, Mount mount, Pose pose, Lens lens, Plate plate) {
        boolean valid() {
            return id != null && dimension != null && dimension.length() <= 256 && name != null && !name.isBlank()
                    && name.length() <= 32 && mount != null && pose != null && pose.valid()
                    && color >= 0 && color < COLORS.length && lens != null && (plate == null || plate.valid());
        }
    }

    private record Metadata(Visibility visibility, UUID selected, int transitionMillis, List<View> views) {}

    final Path directory;
    final List<View> views = new ArrayList<>();
    Visibility visibility = Visibility.TOOLS;
    UUID selected;
    int transitionMillis = 140;

    CameraBook(Path directory) {
        this.directory = directory;
    }

    void load() throws IOException {
        Path index = directory.resolve("cameras.json");
        if (!Files.isRegularFile(index)) return;
        if (Files.size(index) > 128 * 1024) throw new IOException("Camera index exceeds size limit");
        Metadata data = GSON.fromJson(Files.readString(index), Metadata.class);
        if (data == null || data.views == null) throw new IOException("Invalid camera index");
        HashSet<UUID> ids = new HashSet<>();
        data.views.stream().filter(v -> v != null && v.valid() && ids.add(v.id()))
                .limit(LIMIT).forEach(views::add);
        visibility = data.visibility == null ? Visibility.TOOLS : data.visibility;
        selected = data.selected;
        transitionMillis = Mth.clamp(data.transitionMillis, 0, 240);
    }

    void save() throws IOException {
        Files.createDirectories(directory);
        Path temp = directory.resolve("cameras.json.tmp");
        Files.writeString(temp, GSON.toJson(new Metadata(visibility, selected, transitionMillis, views)));
        Files.move(temp, directory.resolve("cameras.json"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    Path photograph(Plate plate) {
        return directory.resolve(plate.id() + ".png");
    }

    View find(UUID id) {
        if (id == null) return null;
        return views.stream().filter(view -> id.equals(view.id())).findFirst().orElse(null);
    }
}
//?}
