package net.nicguzzo.wands.chalk;

import net.minecraft.core.BlockPos;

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
    private static final int SAVE_VERSION = 2;

    public static final class Drawing {
        private final List<BlockPos> points;
        private final List<ChalkColor> colors;
        private final boolean closed;
        private final boolean fillable;
        public final int minX, maxX, minZ, maxZ;

        private Drawing(List<BlockPos> points, List<ChalkColor> colors, boolean closed) {
            this.points = List.copyOf(points);
            this.colors = List.copyOf(colors);
            this.closed = closed;
            this.fillable = closed && ChalkGeometry.simple(points);
            minX = points.stream().mapToInt(BlockPos::getX).min().orElseThrow();
            maxX = points.stream().mapToInt(BlockPos::getX).max().orElseThrow();
            minZ = points.stream().mapToInt(BlockPos::getZ).min().orElseThrow();
            maxZ = points.stream().mapToInt(BlockPos::getZ).max().orElseThrow();
        }

        public List<BlockPos> points() { return points; }
        public boolean closed() { return closed; }
        public boolean fillable() { return fillable; }

        @Override
        public boolean equals(Object other) {
            return other instanceof Drawing drawing && closed == drawing.closed
                    && points.equals(drawing.points) && colors.equals(drawing.colors);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * points.hashCode() + colors.hashCode()) + Boolean.hashCode(closed);
        }

        public boolean nearby(double x, double z, double margin) {
            return x >= minX - margin && x <= maxX + 1 + margin
                    && z >= minZ - margin && z <= maxZ + 1 + margin;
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
        if (drawing == null) {
            return drawings.size() < MAX_DRAWINGS && pointCount() < MAX_POINTS;
        }
        if (point.equals(drawing.last()) || (point.equals(drawing.first()) && drawing.points().size() < 3)) {
            return false;
        }
        if (point.equals(drawing.first())) return true;
        return pointCount() < MAX_POINTS && withinPlane(drawing.points(), point);
    }

    public boolean applyPoint(BlockPos point) {
        return applyPoint(point, ChalkColor.WHITE);
    }

    public boolean applyPoint(BlockPos point, ChalkColor color) {
        if (point == null || !canApply(point)) return false;
        Drawing drawing = active();
        remember();
        if (drawing == null) {
            active = drawings.size();
            drawings.add(new Drawing(List.of(point.immutable()), List.of(), false));
        } else {
            List<ChalkColor> colors = new ArrayList<>(drawing.colors);
            colors.add(color);
            if (point.equals(drawing.first())) {
                drawings.set(active, new Drawing(drawing.points(), colors, true));
                active = -1;
            } else {
                List<BlockPos> points = new ArrayList<>(drawing.points());
                points.add(point.immutable());
                drawings.set(active, new Drawing(points, colors, false));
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
            drawings.set(index, new Drawing(points, colors, false));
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
        if (drawing.closed()) {
            remember();
            List<BlockPos> open = new ArrayList<>(points.size());
            List<ChalkColor> remainingColors = new ArrayList<>(colors.size() - 1);
            for (int i = 1; i <= points.size(); i++) {
                int next = (edge + i) % points.size();
                open.add(points.get(next));
                if (i < points.size()) remainingColors.add(colors.get(next));
            }
            drawings.set(index, new Drawing(open, remainingColors, false));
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
        if (keepAfter) drawings.add(index, new Drawing(after, colors.subList(edge + 1, colors.size()), false));
        if (keepBefore) drawings.add(index, new Drawing(before, colors.subList(0, edge), false));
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

    private static boolean withinPlane(List<BlockPos> points, BlockPos added) {
        int minX = added.getX(), maxX = minX, minZ = added.getZ(), maxZ = minZ;
        for (BlockPos point : points) {
            if (point.getY() != added.getY()) return false;
            minX = Math.min(minX, point.getX());
            maxX = Math.max(maxX, point.getX());
            minZ = Math.min(minZ, point.getZ());
            maxZ = Math.max(maxZ, point.getZ());
        }
        return (long) maxX - minX <= MAX_SPAN && (long) maxZ - minZ <= MAX_SPAN;
    }

    public int[] save() {
        int edgeCount = drawings.stream().mapToInt(Drawing::edgeCount).sum();
        int[] data = new int[3 + drawings.size() * 2 + pointCount() * 3 + edgeCount];
        data[0] = SAVE_VERSION;
        data[1] = active;
        data[2] = drawings.size();
        int i = 3;
        for (Drawing drawing : drawings) {
            data[i++] = drawing.closed() ? 1 : 0;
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
        if (data.length < 3 || (data[0] != 1 && data[0] != SAVE_VERSION)
                || data[2] < 0 || data[2] > MAX_DRAWINGS
                || data[1] < -1 || data[1] >= data[2]) return result;
        boolean hasColors = data[0] == SAVE_VERSION;
        int offset = 3;
        int total = 0;
        for (int i = 0; i < data[2]; i++) {
            if (offset + 2 > data.length) return new ChalkLayout();
            int flag = data[offset++];
            int size = data[offset++];
            int edgeCount = size - (flag == 1 ? 0 : 1);
            if (flag < 0 || flag > 1 || size < (flag == 1 ? 3 : 1)
                    || size > MAX_POINTS - total || size * 3 + (hasColors ? edgeCount : 0) > data.length - offset
                    || (flag == 1 && data[1] == i)) return new ChalkLayout();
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
            if (!withinPlane(points, points.get(0))) return new ChalkLayout();
            List<ChalkColor> colors = new ArrayList<>(edgeCount);
            for (int edge = 0; edge < edgeCount; edge++) {
                colors.add(hasColors ? ChalkColor.fromId(data[offset++]) : ChalkColor.WHITE);
            }
            result.drawings.add(new Drawing(points, colors, flag == 1));
            total += size;
        }
        if (offset != data.length) return new ChalkLayout();
        result.active = data[1];
        return result;
    }
}
