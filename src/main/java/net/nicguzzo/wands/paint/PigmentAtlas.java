package net.nicguzzo.wands.paint;

import net.minecraft.core.Direction;
import net.nicguzzo.wands.paint.Pigments.Face;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Browsing order for the same oriented faces offered by the pigment picker. */
public final class PigmentAtlas {
    public enum Hue { NEUTRAL, RED, ORANGE, YELLOW, GREEN, CYAN, BLUE, PURPLE, PINK }

    private static final Map<Direction, Map<Hue, List<Face>>> GROUPS = new ConcurrentHashMap<>();
    private static final Comparator<Face> DARK_TO_LIGHT = Comparator.comparingDouble(Face::l)
            .thenComparing(Face::id).thenComparing(Face::texture);

    private PigmentAtlas() {}

    public static Hue hue(Face face) {
        // Near the gray axis, tiny color differences produce arbitrary hue angles.
        if (Math.hypot(face.a(), face.b()) < 0.025) return Hue.NEUTRAL;
        double degrees = (Math.toDegrees(Math.atan2(face.b(), face.a())) + 360) % 360;
        if (degrees < 12 || degrees >= 335) return Hue.PINK;
        if (degrees < 45) return Hue.RED;
        if (degrees < 80) return Hue.ORANGE;
        if (degrees < 115) return Hue.YELLOW;
        if (degrees < 169) return Hue.GREEN;
        if (degrees < 229) return Hue.CYAN;
        if (degrees < 285) return Hue.BLUE;
        return Hue.PURPLE;
    }

    public static List<Face> faces(Direction side, Hue hue) {
        return GROUPS.computeIfAbsent(side, PigmentAtlas::index).get(hue);
    }

    private static Map<Hue, List<Face>> index(Direction side) {
        var groups = new EnumMap<Hue, List<Face>>(Hue.class);
        for (Hue hue : Hue.values()) groups.put(hue, new ArrayList<>());
        for (Face face : Pigments.pickerFaces(side)) groups.get(hue(face)).add(face);
        groups.replaceAll((hue, faces) -> {
            faces.sort(DARK_TO_LIGHT);
            return List.copyOf(faces);
        });
        return groups;
    }
}
