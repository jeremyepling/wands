package net.nicguzzo.wands.extrude;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.nicguzzo.wands.chalk.ChalkColor;
import net.nicguzzo.wands.chalk.ChalkGeometry;
import net.nicguzzo.wands.chalk.ChalkLayout;
import net.nicguzzo.wands.chalk.ChalkTargeting;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A reference to either a single chalk edge or a connected same-color group of chalk edges
 * on the same signed face and plane, plus its locked placement anchor.
 */
public final class ExtrudeSelection {
    private static final int GROUP_MARKER = -2;

    public record EdgeRef(int drawing, int edge, BlockPos from, BlockPos to) {}

    private final int drawing;
    private final int edge;
    private final BlockPos from;
    private final BlockPos to;
    private final BlockPos anchor;
    private final Direction face;
    private final boolean connected;
    private final List<EdgeRef> edges;
    private final int minX, maxX, minY, maxY, minZ, maxZ;
    private final Set<Long> edgeKeys;
    private List<BlockPos> cachedFootprint;

    public ExtrudeSelection(int drawing, int edge, BlockPos from, BlockPos to, BlockPos anchor) {
        this(drawing, edge, from, to, anchor, Direction.UP);
    }

    public ExtrudeSelection(int drawing, int edge, BlockPos from, BlockPos to, BlockPos anchor, Direction face) {
        this(drawing, edge, from, to, anchor, face, false, List.of(new EdgeRef(drawing, edge, from, to)));
    }

    public ExtrudeSelection(int drawing, int edge, BlockPos from, BlockPos to, BlockPos anchor, Direction face,
                            boolean connected, List<EdgeRef> edges) {
        this.drawing = drawing;
        this.edge = edge;
        this.from = from;
        this.to = to;
        this.anchor = anchor;
        this.face = face;
        this.connected = connected;
        List<EdgeRef> normalized = (edges == null || edges.isEmpty())
                ? List.of(new EdgeRef(drawing, edge, from, to))
                : List.copyOf(edges);
        this.edges = normalized;

        int mnX = Integer.MAX_VALUE, mxX = Integer.MIN_VALUE;
        int mnY = Integer.MAX_VALUE, mxY = Integer.MIN_VALUE;
        int mnZ = Integer.MAX_VALUE, mxZ = Integer.MIN_VALUE;
        for (EdgeRef ref : normalized) {
            BlockPos a = ref.from();
            BlockPos b = ref.to();
            mnX = Math.min(mnX, Math.min(a.getX(), b.getX()));
            mxX = Math.max(mxX, Math.max(a.getX(), b.getX()));
            mnY = Math.min(mnY, Math.min(a.getY(), b.getY()));
            mxY = Math.max(mxY, Math.max(a.getY(), b.getY()));
            mnZ = Math.min(mnZ, Math.min(a.getZ(), b.getZ()));
            mxZ = Math.max(mxZ, Math.max(a.getZ(), b.getZ()));
        }
        this.minX = mnX;
        this.maxX = mxX;
        this.minY = mnY;
        this.maxY = mxY;
        this.minZ = mnZ;
        this.maxZ = mxZ;

        if (normalized.size() > 1) {
            Set<Long> keys = new HashSet<>(normalized.size() * 2);
            for (EdgeRef ref : normalized) {
                keys.add(edgeKey(ref.drawing(), ref.edge()));
            }
            this.edgeKeys = keys;
        } else {
            this.edgeKeys = null;
        }
    }

    public int drawing() { return drawing; }
    public int edge() { return edge; }
    public BlockPos from() { return from; }
    public BlockPos to() { return to; }
    public BlockPos anchor() { return anchor; }
    public Direction face() { return face; }
    public boolean connected() { return connected; }
    public List<EdgeRef> edges() { return edges; }
    public int edgeCount() { return edges.size(); }

    public boolean containsEdge(int drawingIndex, int edgeIndex) {
        if (edgeKeys == null) {
            return drawing == drawingIndex && edge == edgeIndex;
        }
        return edgeKeys.contains(edgeKey(drawingIndex, edgeIndex));
    }

    public static ExtrudeSelection from(ChalkLayout layout, ChalkTargeting.BuildTarget target) {
        return from(layout, target, false);
    }

    public static ExtrudeSelection from(ChalkLayout layout, ChalkTargeting.BuildTarget target, boolean connected) {
        if (target == null || target.fill()) return null;
        // Drawings can overlap exactly. Resolve by object identity rather than geometric equality.
        for (int i = 0; i < layout.drawings().size(); i++) {
            ChalkLayout.Drawing source = layout.drawings().get(i);
            if (source == target.drawing()) {
                int edgeIndex = target.edge();
                if (edgeIndex < 0 || edgeIndex >= source.edgeCount()) return null;
                BlockPos start = source.points().get(edgeIndex);
                BlockPos end = source.edgeEnd(edgeIndex);
                BlockPos anchor = target.hit().getBlockPos();
                if (!connected) {
                    return new ExtrudeSelection(i, edgeIndex, start, end, anchor, source.face());
                }
                List<EdgeRef> group = connectedEdges(layout, i, edgeIndex);
                if (group.isEmpty()) return null;
                return new ExtrudeSelection(i, edgeIndex, start, end, anchor, source.face(), true, group);
            }
        }
        return null;
    }

    /**
     * Traverses touching same-color edges on the same signed face and plane starting from (seedDrawing, seedEdge),
     * including across separate drawings and open outlines. Shared endpoints and endpoint-to-segment T-joins connect;
     * plain crossings without endpoints, color changes, gaps, parallel planes, and opposite faces do not connect.
     */
    public static List<EdgeRef> connectedEdges(ChalkLayout layout, int seedDrawingIndex, int seedEdgeIndex) {
        if (seedDrawingIndex < 0 || seedDrawingIndex >= layout.drawings().size()) return List.of();
        ChalkLayout.Drawing seedDrawing = layout.drawings().get(seedDrawingIndex);
        if (seedEdgeIndex < 0 || seedEdgeIndex >= seedDrawing.edgeCount()) return List.of();

        Direction face = seedDrawing.face();
        int planeW = ChalkGeometry.w(seedDrawing.first(), face);
        ChalkColor color = seedDrawing.edgeColor(seedEdgeIndex);

        List<EdgeRef> candidates = new ArrayList<>();
        int seedCandidate = -1;
        for (int di = 0; di < layout.drawings().size(); di++) {
            ChalkLayout.Drawing d = layout.drawings().get(di);
            if (d.face() != face || d.edgeCount() == 0) continue;
            if (ChalkGeometry.w(d.first(), face) != planeW) continue;
            for (int ei = 0; ei < d.edgeCount(); ei++) {
                if (d.edgeColor(ei) != color) continue;
                if (di == seedDrawingIndex && ei == seedEdgeIndex) {
                    seedCandidate = candidates.size();
                }
                candidates.add(new EdgeRef(di, ei, d.points().get(ei), d.edgeEnd(ei)));
            }
        }
        if (seedCandidate < 0) return List.of();

        int count = candidates.size();
        boolean[] visited = new boolean[count];
        int[] queue = new int[count];
        int head = 0, tail = 0;
        visited[seedCandidate] = true;
        queue[tail++] = seedCandidate;

        List<EdgeRef> result = new ArrayList<>();
        while (head < tail) {
            EdgeRef current = candidates.get(queue[head++]);
            result.add(current);
            for (int next = 0; next < count; next++) {
                if (visited[next]) continue;
                if (edgesTouch(current, candidates.get(next), face)) {
                    visited[next] = true;
                    queue[tail++] = next;
                }
            }
        }
        return result;
    }

    static boolean edgesTouch(EdgeRef first, EdgeRef second, Direction face) {
        BlockPos a = first.from(), b = first.to();
        BlockPos c = second.from(), d = second.to();
        if (a.equals(c) || a.equals(d) || b.equals(c) || b.equals(d)) return true;
        return pointOnSegment(c, a, b, face)
                || pointOnSegment(d, a, b, face)
                || pointOnSegment(a, c, d, face)
                || pointOnSegment(b, c, d, face);
    }

    static boolean pointOnSegment(BlockPos p, BlockPos a, BlockPos b, Direction face) {
        if (p.equals(a) || p.equals(b)) return true;
        int pu = ChalkGeometry.u(p, face), pv = ChalkGeometry.v(p, face);
        int au = ChalkGeometry.u(a, face), av = ChalkGeometry.v(a, face);
        int bu = ChalkGeometry.u(b, face), bv = ChalkGeometry.v(b, face);
        int minU = Math.min(au, bu), maxU = Math.max(au, bu);
        int minV = Math.min(av, bv), maxV = Math.max(av, bv);
        if (pu < minU || pu > maxU || pv < minV || pv > maxV) return false;
        if (au == bu || av == bv) return true;
        // Canonicalize endpoint order identically to ChalkGeometry.line(a, b, face).
        int fu = au, fv = av, tu = bu, tv = bv;
        if (fu > tu || (fu == tu && fv > tv)) {
            fu = bu;
            fv = bv;
            tu = au;
            tv = av;
        }
        int du = tu - fu;
        int dv = tv - fv;
        int absDu = Math.abs(du);
        int absDv = Math.abs(dv);
        if (absDu >= absDv) {
            int step = pu - fu;
            int expectedV = fv + (int) Math.round((double) dv * step / absDu);
            return pv == expectedV;
        } else {
            int step = Math.abs(pv - fv);
            int expectedU = fu + (int) Math.round((double) du * step / absDv);
            return pu == expectedU;
        }
    }

    public ChalkLayout.Drawing resolve(ChalkLayout layout) {
        if (face == null || drawing < 0 || drawing >= layout.drawings().size() || edges.isEmpty()) return null;
        ChalkLayout.Drawing seedDrawing = layout.drawings().get(drawing);
        if (seedDrawing.face() != face || edge < 0 || edge >= seedDrawing.edgeCount()) return null;
        if (!seedDrawing.points().get(edge).equals(from) || !seedDrawing.edgeEnd(edge).equals(to)) return null;
        if (!connected && edges.size() == 1) {
            return seedDrawing;
        }
        ChalkColor seedColor = seedDrawing.edgeColor(edge);
        int planeW = ChalkGeometry.w(seedDrawing.first(), face);
        for (EdgeRef ref : edges) {
            if (ref.drawing() < 0 || ref.drawing() >= layout.drawings().size()) return null;
            ChalkLayout.Drawing source = layout.drawings().get(ref.drawing());
            if (source.face() != face || ChalkGeometry.w(source.first(), face) != planeW) return null;
            if (ref.edge() < 0 || ref.edge() >= source.edgeCount()) return null;
            if (!source.points().get(ref.edge()).equals(ref.from())
                    || !source.edgeEnd(ref.edge()).equals(ref.to())) return null;
            if (source.edgeColor(ref.edge()) != seedColor) return null;
        }
        return seedDrawing;
    }

    public boolean sameEdge(ExtrudeSelection other) {
        return other != null && drawing == other.drawing && edge == other.edge && face == other.face
                && from.equals(other.from) && to.equals(other.to);
    }

    public List<BlockPos> footprint() {
        List<BlockPos> fp = cachedFootprint;
        if (fp == null) {
            fp = ExtrudeGeometry.footprint(edges, face);
            cachedFootprint = fp;
        }
        return fp;
    }

    public int length() {
        if (!connected && edges.size() == 1) {
            return from.distManhattan(to) + 1;
        }
        return footprint().size();
    }

    public long seed() {
        if (!connected && edges.size() == 1) return 31 * from.asLong() + to.asLong();
        long hash = 1;
        for (EdgeRef ref : edges) {
            hash = 31 * hash + ref.from().asLong();
            hash = 31 * hash + ref.to().asLong();
        }
        return hash;
    }

    public int minX() { return minX; }
    public int maxX() { return maxX; }
    public int minY() { return minY; }
    public int maxY() { return maxY; }
    public int minZ() { return minZ; }
    public int maxZ() { return maxZ; }

    public int[] encode() {
        if (connected) {
            int[] data = new int[8 + edges.size() * 8];
            data[0] = drawing;
            data[1] = GROUP_MARKER;
            data[2] = edge;
            data[3] = anchor.getX();
            data[4] = anchor.getY();
            data[5] = anchor.getZ();
            data[6] = ChalkGeometry.faceId(face);
            data[7] = edges.size();
            int offset = 8;
            for (EdgeRef ref : edges) {
                data[offset++] = ref.drawing();
                data[offset++] = ref.edge();
                data[offset++] = ref.from().getX();
                data[offset++] = ref.from().getY();
                data[offset++] = ref.from().getZ();
                data[offset++] = ref.to().getX();
                data[offset++] = ref.to().getY();
                data[offset++] = ref.to().getZ();
            }
            return data;
        }
        return new int[] {drawing, edge, from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ(),
                anchor.getX(), anchor.getY(), anchor.getZ(), ChalkGeometry.faceId(face)};
    }

    public static ExtrudeSelection decode(int[] data) {
        if (data == null) return null;
        if (data.length == 11 || data.length == 12) {
            Direction face = data.length == 12 ? ChalkGeometry.faceFromId(data[11]) : Direction.UP;
            if (face == null || data[0] < 0 || data[1] < 0) return null;
            return new ExtrudeSelection(data[0], data[1], new BlockPos(data[2], data[3], data[4]),
                    new BlockPos(data[5], data[6], data[7]), new BlockPos(data[8], data[9], data[10]), face);
        }
        if (data.length >= 16 && data[1] == GROUP_MARKER) {
            int seedDrawing = data[0];
            int seedEdge = data[2];
            int ax = data[3], ay = data[4], az = data[5];
            Direction face = ChalkGeometry.faceFromId(data[6]);
            int count = data[7];
            if (face == null || seedDrawing < 0 || seedEdge < 0 || !validCoord(ax, ay, az)
                    || count < 1 || count > ChalkLayout.MAX_POINTS || data.length != 8 + count * 8) {
                return null;
            }
            List<EdgeRef> refs = new ArrayList<>(count);
            EdgeRef seedRef = null;
            int offset = 8;
            for (int i = 0; i < count; i++) {
                int d = data[offset++];
                int e = data[offset++];
                int fx = data[offset++], fy = data[offset++], fz = data[offset++];
                int tx = data[offset++], ty = data[offset++], tz = data[offset++];
                if (d < 0 || e < 0 || !validCoord(fx, fy, fz) || !validCoord(tx, ty, tz)) return null;
                EdgeRef ref = new EdgeRef(d, e, new BlockPos(fx, fy, fz), new BlockPos(tx, ty, tz));
                refs.add(ref);
                if (seedRef == null && d == seedDrawing && e == seedEdge) {
                    seedRef = ref;
                }
            }
            if (seedRef == null) return null;
            return new ExtrudeSelection(seedDrawing, seedEdge, seedRef.from(), seedRef.to(),
                    new BlockPos(ax, ay, az), face, true, refs);
        }
        return null;
    }

    private static boolean validCoord(int x, int y, int z) {
        return Math.abs((long) x) <= 30_000_000 && Math.abs((long) z) <= 30_000_000
                && y >= -2048 && y <= 2047;
    }

    private static long edgeKey(int drawing, int edge) {
        return (((long) drawing) << 32) | (edge & 0xFFFFFFFFL);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        return other instanceof ExtrudeSelection that
                && drawing == that.drawing
                && edge == that.edge
                && connected == that.connected
                && face == that.face
                && Objects.equals(from, that.from)
                && Objects.equals(to, that.to)
                && Objects.equals(anchor, that.anchor)
                && edges.equals(that.edges);
    }

    @Override
    public int hashCode() {
        return Objects.hash(drawing, edge, from, to, anchor, face, connected, edges);
    }
}
