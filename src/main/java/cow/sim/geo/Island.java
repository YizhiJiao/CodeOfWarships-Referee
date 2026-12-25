package cow.sim.geo;

import java.util.Arrays;

/**
 * One island: a convex polygon with integer vertices (meters) and an integer height (meters), a
 * fan of planar slopes from the coast to the mean of the vertices.
 *
 * <p>Vertex order: every island is listed in the same rotational sense, the one where the shoelace sum
 * sum(x_i y_(i+1) - x_(i+1) y_i) is positive. With x east and y south (screen coordinates) that is clockwise on
 * screen, the sense of a positive rudder. The polygon is strictly convex: every corner turns that way
 * (cross product of consecutive edges > 0), no three consecutive vertices are collinear, no vertex repeats.
 *
 * <p>Each island on the zone line is symmetric. Other islands occur in consecutive pairs.
 * Vertex i of the mirror reflects vertex (n - i) mod n, preserving clockwise order.
 *
 * <p>Text format (one line per island, all integers): {@code id height n x1 y1 x2 y2 ... xn yn}.
 *
 * <p>The bounding circle ({@link #cx}, {@link #cy}, {@link #radius}) is only a prefilter: the center is the middle
 * of the vertex bounding box and the radius the largest vertex distance from it. Geo only uses it with a 1 m
 * margin to skip far islands, which never changes a result, so players need not reproduce it.
 */
public final class Island {
    public final int id;
    /** Peak height above the waterline, meters. */
    public final int height;
    /** Vertices, whole meters. */
    public final int[] xs, ys;
    /** The same vertices as doubles (what the arithmetic uses). */
    public final double[] x, y;
    /** Bounding circle (prefilter only). */
    public final double cx, cy, radius;
    public final double peakX, peakY;

    /** Minimum of the face planes. The two determinants are invariant under reflection + edge reversal. */
    public double elevation(double px, double py) {
        double f = 1;
        for (int j = 0, i = size()-1; j < size(); i = j++) {
            double a = (x[i]-px)*(y[j]-py) - (y[i]-py)*(x[j]-px);
            double b = (x[i]-peakX)*(y[j]-peakY) - (y[i]-peakY)*(x[j]-peakX);
            f = Math.min(f, a/b);
        }
        return height * Math.max(0, f);
    }

    public Island(int id, int height, int[] xs, int[] ys) {
        if (xs.length != ys.length || xs.length < 3) throw new IllegalArgumentException("island needs >= 3 vertices");
        this.id = id;
        this.height = height;
        this.xs = xs.clone();
        this.ys = ys.clone();
        int n = xs.length;
        x = new double[n];
        y = new double[n];
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            x[i] = xs[i];
            y[i] = ys[i];
            minX = Math.min(minX, xs[i]);
            maxX = Math.max(maxX, xs[i]);
            minY = Math.min(minY, ys[i]);
            maxY = Math.max(maxY, ys[i]);
        }
        peakX = Arrays.stream(xs).sum() / (double)n;
        peakY = Arrays.stream(ys).sum() / (double)n;
        cx = (minX + (double) maxX) / 2;
        cy = (minY + (double) maxY) / 2;
        double r2 = 0;
        for (int i = 0; i < n; i++) {
            double dx = x[i] - cx, dy = y[i] - cy;
            r2 = Math.max(r2, dx * dx + dy * dy);
        }
        radius = Math.sqrt(r2);
    }

    public int size() {
        return xs.length;
    }

    /** The mirror image about y = x with a new id: vertex i = original vertex (n - i) mod n with x and y swapped. */
    public Island mirror(int newId) {
        return mirror(newId, 0, 1);
    }

    public Island mirror(int newId, int side, int slope) {
        int n = xs.length;
        int[] mx = new int[n], my = new int[n];
        for (int i = 0; i < n; i++) {
            int j = (n - i) % n;
            mx[i] = slope == 1 ? ys[j] : slope == 0 ? xs[j] : side - ys[j];
            my[i] = slope == 1 ? xs[j] : side - (slope == 0 ? ys[j] : xs[j]);
        }
        return new Island(newId, height, mx, my);
    }

    /** {@code id height n x1 y1 ... xn yn} */
    public String toLine() {
        StringBuilder sb = new StringBuilder();
        sb.append(id).append(' ').append(height).append(' ').append(xs.length);
        for (int i = 0; i < xs.length; i++) sb.append(' ').append(xs[i]).append(' ').append(ys[i]);
        return sb.toString();
    }

    /** Parse a line written by {@link #toLine}. */
    public static Island parse(String line) {
        String[] t = line.trim().split("\\s+");
        int id = Integer.parseInt(t[0]), height = Integer.parseInt(t[1]), n = Integer.parseInt(t[2]);
        if (t.length != 3 + 2 * n) throw new IllegalArgumentException("bad island line: " + line);
        int[] xs = new int[n], ys = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = Integer.parseInt(t[3 + 2 * i]);
            ys[i] = Integer.parseInt(t[4 + 2 * i]);
        }
        return new Island(id, height, xs, ys);
    }

    /** Twice the signed area (shoelace sum, exact in long arithmetic); positive for the standard vertex order. */
    public long doubleArea() {
        long s = 0;
        int n = xs.length;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            s += (long) xs[i] * ys[j] - (long) xs[j] * ys[i];
        }
        return s;
    }

    /** True if every corner turns the positive way (exact): strictly convex in the standard vertex order. */
    public boolean isStrictlyConvexPositive() {
        int n = xs.length;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n, k = (i + 2) % n;
            long ex = xs[j] - xs[i], ey = ys[j] - ys[i], fx = xs[k] - xs[j], fy = ys[k] - ys[j];
            if (ex * fy - ey * fx <= 0) return false;
        }
        // A strictly convex corner sequence can still wind twice; the area check rules that out with the turn sum.
        return doubleArea() > 0 && windsOnce();
    }

    private boolean windsOnce() {
        // Sum of exterior angles of a simple convex polygon is one full turn: count the half-plane changes of the
        // edge directions (each edge direction passes the +x axis direction exactly once per turn).
        int n = xs.length, crossings = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n, k = (i + 2) % n;
            long ey = ys[j] - ys[i], fy = ys[k] - ys[j];
            long ex = xs[j] - xs[i], fx = xs[k] - xs[j];
            // The direction angle increases; count passes from (ey < 0) or (ey == 0, ex < 0) into (ey >= 0 side).
            boolean upE = ey > 0 || (ey == 0 && ex > 0);
            boolean upF = fy > 0 || (fy == 0 && fx > 0);
            if (!upE && upF) crossings++;
        }
        return crossings == 1;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Island other)) return false;
        return id == other.id && height == other.height && Arrays.equals(xs, other.xs) && Arrays.equals(ys, other.ys);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * id + height) + Arrays.hashCode(xs) * 7 + Arrays.hashCode(ys);
    }

    @Override
    public String toString() {
        return "Island(" + toLine() + ")";
    }
}
