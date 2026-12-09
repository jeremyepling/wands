package net.nicguzzo.wands.chalk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The ordered drawings of one player, in one dimension. */
public final class ChalkLayout {
    public static final int MAX_DRAWINGS = 64;
    public static final int MAX_POINTS = 512;
    public static final int MAX_SPAN = 128;
    private static final int MAX_HISTORY = 24;
    private static final int SAVE_VERSION = 4;

    public static final class Drawing {
        private final List<BlockPos> points;
        private final List<ChalkColor> colors;
        private final boolean closed;
        private final boolean extrudeTogether;
        private final boolean fillable;
        private final Direction face;
        public final int minX, maxX, minY, maxY, minZ, maxZ;

        private Drawing(List<BlockPos> points, List<ChalkColor> colors, boolean closed, Direction face) {
            this(points, colors, closed, face, false);
        }

        private Drawing(List<BlockPos> points, List<ChalkColor> colors, boolean closed, Direction face,
                        boolean extrudeTogether) {
            this.points = List.copyOf(points);
            this.colors = List.copyOf(colors);
            this.closed = closed;
            this.extrudeTogether = closed && extrudeTogether;
            this.face = face;
            this.fillable = closed && ChalkGeometry.simple(points, face);
            minX = points.stream().mapToInt(BlockPos::getX).min().orElseThrow();
            maxX = points.stream().mapToInt(BlockPos::getX).max().orElseThrow();
            minY = points.stream().mapToInt(BlockPos::getY).min().orElseThrow();
            maxY = points.stream().mapToInt(BlockPos::getY).max().orElseThrow();
            minZ = points.stream().mapToInt(BlockPos::getZ).min().orElseThrow();
            maxZ = points.stream().mapToInt(BlockPos::getZ).max().orElseThrow();
        }

        public List<BlockPos> points() { return points; }
        public boolean closed() { return closed; }
        public boolean extrudeTogether() { return extrudeTogether; }
        public boolean fillable() { return fillable; }
        public Direction face() { return face; }

        public int minU() { return face.getAxis() == Direction.Axis.X ? minZ : minX; }
        public int maxU() { return face.getAxis() == Direction.Axis.X ? maxZ : maxX; }
        public int minV() { return face.getAxis() == Direction.Axis.Y ? minZ : minY; }
        public int maxV() { return face.getAxis() == Direction.Axis.Y ? maxZ : maxY; }

        @Override
        public boolean equals(Object other) {
            return other instanceof Drawing drawing && closed == drawing.closed
                    && extrudeTogether == drawing.extrudeTogether && face == drawing.face
                    && points.equals(drawing.points) && colors.equals(drawing.colors);
        }

        @Override
        public int hashCode() {
            int result = points.hashCode();
            result = 31 * result + colors.hashCode();
            result = 31 * result + Boolean.hashCode(closed);
            result = 31 * result + Boolean.hashCode(extrudeTogether);
            result = 31 * result + face.hashCode();
            return result;
        }

        public boolean nearby(double x, double z, double margin) {
            return x >= minX - margin && x <= maxX + 1 + margin
                    && z >= minZ - margin && z <= maxZ + 1 + margin;
        }

        public boolean nearby(double x, double y, double z, double margin) {
            return x >= minX - margin && x <= maxX + 1 + margin
                    && y >= minY - margin && y <= maxY + 1 + margin
                    && z >= minZ - margin && z <= maxZ + 1 + margin;
        }

        public boolean nearbyInPlane(double u, double v, double margin) {
            return u >= minU() - margin && u <= maxU() + 1 + margin
                    && v >= minV() - margin && v <= maxV() + 1 + margin;
        }

        public BlockPos first() {
            return points.get(0);
        }

        public BlockPos last() {
            return points.get(points.size() - 1);
        }

        public int edgeCount() {
            return points.size() - (closed ? 0 : 1);
        }

        public BlockPos edgeEnd(int edge) {
            return points.get((edge + 1) % points.size());
        }

        public ChalkColor edgeColor(int edge) {
            return colors.get(edge);
        }
    }

    private final List<Drawing> drawings = new ArrayList<>();
    private final List<Drawing> drawingView = Collections.unmodifiableList(drawings);
    private final ArrayDeque<State> history = new ArrayDeque<>();
    private int active = -1;

    private record State(List<Drawing> drawings, int active) {}

    public List<Drawing> drawings() {
        return drawingView;
    }

    public Drawing active() {
        return active >= 0 ? drawings.get(active) : null;
    }

    public int activeIndex() {
        return active;
    }

    public boolean canApply(BlockPos point) {
        Drawing drawing = active();
        return canApply(point, drawing != null ? drawing.face() : Direction.UP);
    }

    public boolean canApply(BlockPos point, Direction face) {
        if (point == null || face == null) return false;
        Drawing drawing = active();
        if (drawing == null) {
            return drawings.size() < MAX_DRAWINGS && pointCount() < MAX_POINTS;
        }
        if (drawing.face() != face) return false;
        if (point.equals(drawing.last()) || (point.equals(drawing.first()) && drawing.points().size() < 3)) {
            return false;
        }
        if (point.equals(drawing.first())) return true;
        return pointCount() < MAX_POINTS && withinPlane(drawing.points(), drawing.face(), point);
    }

    public boolean applyPoint(BlockPos point) {
        return applyPoint(point, ChalkColor.WHITE);
    }

    public boolean applyPoint(BlockPos point, Direction face) {
        return applyPoint(point, ChalkColor.WHITE, face);
    }

    public boolean applyPoint(BlockPos point, ChalkColor color) {
        Drawing drawing = active();
        return applyPoint(point, color, drawing != null ? drawing.face() : Direction.UP);
    }

    public boolean applyPoint(BlockPos point, ChalkColor color, Direction face) {
        return applyPoint(point, color, face, false);
    }

    public boolean applyPoint(BlockPos point, ChalkColor color, Direction face, boolean extrudeTogether) {
        if (point == null || color == null || !canApply(point, face)) return false;
        Drawing drawing = active();
        remember();
        if (drawing == null) {
            active = drawings.size();
            drawings.add(new Drawing(List.of(point.immutable()), List.of(), false, face));
        } else {
            List<ChalkColor> colors = new ArrayList<>(drawing.colors);
            colors.add(color);
            if (point.equals(drawing.first())) {
                drawings.set(active, new Drawing(drawing.points(), colors, true, drawing.face(), extrudeTogether));
                active = -1;
            } else {
                List<BlockPos> points = new ArrayList<>(drawing.points());
                points.add(point.immutable());
                drawings.set(active, new Drawing(points, colors, false, drawing.face()));
            }
        }
        return true;
    }

    public boolean resume(int index, BlockPos endpoint) {
        if (active != -1 || index < 0 || index >= drawings.size()) return false;
        Drawing drawing = drawings.get(index);
        if (drawing.closed() || (!drawing.first().equals(endpoint) && !drawing.last().equals(endpoint))) {
            return false;
        }
        remember();
        if (!drawing.last().equals(endpoint)) {
            List<BlockPos> points = new ArrayList<>(drawing.points());
            List<ChalkColor> colors = new ArrayList<>(drawing.colors);
            Collections.reverse(points);
            Collections.reverse(colors);
            drawings.set(index, new Drawing(points, colors, false, drawing.face()));
        }
        active = index;
        return true;
    }

    public boolean finish() {
        if (active < 0) return false;
        remember();
        if (active().edgeCount() == 0) drawings.remove(active);
        active = -1;
        return true;
    }

    public boolean erase(int index, int edge) {
        if (index < 0 || index >= drawings.size()) return false;
        Drawing drawing = drawings.get(index);
        if (edge < 0 || edge >= drawing.edgeCount()) return false;
        List<BlockPos> points = drawing.points();
        List<ChalkColor> colors = drawing.colors;
        Direction face = drawing.face();
        if (drawing.closed()) {
            remember();
            List<BlockPos> open = new ArrayList<>(points.size());
            List<ChalkColor> remainingColors = new ArrayList<>(colors.size() - 1);
            for (int i = 1; i <= points.size(); i++) {
                int next = (edge + i) % points.size();
                open.add(points.get(next));
                if (i < points.size()) remainingColors.add(colors.get(next));
            }
            drawings.set(index, new Drawing(open, remainingColors, false, face));
            return true;
        }

        List<BlockPos> before = points.subList(0, edge + 1);
        List<BlockPos> after = points.subList(edge + 1, points.size());
        boolean keepBefore = before.size() > 1;
        boolean keepAfter = after.size() > 1;
        if (keepBefore && keepAfter && drawings.size() >= MAX_DRAWINGS) return false;
        remember();
        boolean wasActive = active == index;
        int shift = (keepBefore ? 1 : 0) + (keepAfter ? 1 : 0) - 1;
        drawings.remove(index);
        if (keepAfter) drawings.add(index, new Drawing(after, colors.subList(edge + 1, colors.size()), false, face));
        if (keepBefore) drawings.add(index, new Drawing(before, colors.subList(0, edge), false, face));
        if (wasActive) {
            active = keepAfter ? index + (keepBefore ? 1 : 0) : -1;
        } else if (active > index) {
            active += shift;
        }
        return true;
    }

    public boolean delete(int index) {
        if (index < 0 || index >= drawings.size()) return false;
        remember();
        drawings.remove(index);
        if (active == index) active = -1;
        else if (active > index) active--;
        return true;
    }

    public boolean undo() {
        State previous = history.pollLast();
        if (previous == null) return false;
        drawings.clear();
        drawings.addAll(previous.drawings());
        active = previous.active();
        return true;
    }

    private void remember() {
        if (history.size() == MAX_HISTORY) history.removeFirst();
        history.addLast(new State(List.copyOf(drawings), active));
    }

    private int pointCount() {
        int count = 0;
        for (Drawing drawing : drawings) count += drawing.points().size();
        return count;
    }

    private static boolean withinPlane(List<BlockPos> points, Direction face, BlockPos added) {
        int planeCoord = ChalkGeometry.w(added, face);
        int minX = added.getX(), maxX = minX;
        int minY = added.getY(), maxY = minY;
        int minZ = added.getZ(), maxZ = minZ;
        for (BlockPos point : points) {
            if (ChalkGeometry.w(point, face) != planeCoord) return false;
            minX = Math.min(minX, point.getX());
            maxX = Math.max(maxX, point.getX());
            minY = Math.min(minY, point.getY());
            maxY = Math.max(maxY, point.getY());
            minZ = Math.min(minZ, point.getZ());
            maxZ = Math.max(maxZ, point.getZ());
        }
        return (long) maxX - minX <= MAX_SPAN && (long) maxY - minY <= MAX_SPAN && (long) maxZ - minZ <= MAX_SPAN;
    }

    public int[] save() {
        int edgeCount = drawings.stream().mapToInt(Drawing::edgeCount).sum();
        int[] data = new int[3 + drawings.size() * 3 + pointCount() * 3 + edgeCount];
        data[0] = SAVE_VERSION;
        data[1] = active;
        data[2] = drawings.size();
        int i = 3;
        for (Drawing drawing : drawings) {
            data[i++] = !drawing.closed() ? 0 : drawing.extrudeTogether() ? 2 : 1;
            data[i++] = ChalkGeometry.faceId(drawing.face());
            data[i++] = drawing.points().size();
            for (BlockPos point : drawing.points()) {
                data[i++] = point.getX();
                data[i++] = point.getY();
                data[i++] = point.getZ();
            }
            for (ChalkColor color : drawing.colors) data[i++] = color.id();
        }
        return data;
    }

    public static ChalkLayout load(int[] data) {
        ChalkLayout result = new ChalkLayout();
        if (data.length < 3 || data[0] < 1 || data[0] > SAVE_VERSION
                || data[2] < 0 || data[2] > MAX_DRAWINGS
                || data[1] < -1 || data[1] >= data[2]) return result;
        boolean hasColors = data[0] >= 2;
        boolean hasFace = data[0] >= 3;
        int maxFlag = data[0] >= 4 ? 2 : 1;
        int headerSize = hasFace ? 3 : 2;
        int offset = 3;
        int total = 0;
        for (int i = 0; i < data[2]; i++) {
            if (offset + headerSize > data.length) return new ChalkLayout();
            int flag = data[offset++];
            Direction face = hasFace ? ChalkGeometry.faceFromId(data[offset++]) : Direction.UP;
            int size = data[offset++];
            boolean closed = flag >= 1;
            int edgeCount = size - (closed ? 0 : 1);
            if (face == null || flag < 0 || flag > maxFlag || size < (closed ? 3 : 1)
                    || size > MAX_POINTS - total || size * 3 + (hasColors ? edgeCount : 0) > data.length - offset
                    || (closed && data[1] == i)) return new ChalkLayout();
            List<BlockPos> points = new ArrayList<>(size);
            for (int j = 0; j < size; j++) {
                int x = data[offset++];
                int y = data[offset++];
                int z = data[offset++];
                if (Math.abs((long) x) > 30_000_000 || Math.abs((long) z) > 30_000_000
                        || y < -2048 || y > 2047) return new ChalkLayout();
                BlockPos point = new BlockPos(x, y, z);
                if (!points.isEmpty() && point.equals(points.get(points.size() - 1))) return new ChalkLayout();
                points.add(point);
            }
            if (!withinPlane(points, face, points.get(0))) return new ChalkLayout();
            List<ChalkColor> colors = new ArrayList<>(edgeCount);
            for (int edge = 0; edge < edgeCount; edge++) {
                colors.add(hasColors ? ChalkColor.fromId(data[offset++]) : ChalkColor.WHITE);
            }
            result.drawings.add(new Drawing(points, colors, closed, face, flag == 2));
            total += size;
        }
        if (offset != data.length) return new ChalkLayout();
        result.active = data[1];
        return result;
    }
}
