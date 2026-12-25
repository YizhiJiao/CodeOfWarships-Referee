package cow.sim.geo;

import cow.sim.Rng;
import cow.sim.Ship;
import cow.sim.Zone;

import java.util.ArrayList;
import java.util.List;

/**
 * Island generation, seeded by {@link Rng}, run once when the game is created. The
 * players receive the result (integer vertices and heights), never the procedure, so generation may use
 * trigonometry (StrictMath, fdlibm, the same on every JVM) and square roots freely.
 *
 * <p>Layout: land sits where the
 * fighting is. On those maps 15-25 % of a capture circle is land and 10-20 % of the ring around it, while the map
 * edges are nearly empty. The zones lie on the mirror axis, between the two spawn corners, so:
 * <ol>
 * <li><b>in the zones</b>: per zone, with probability 80 % one island centered on the axis (its own mirror image)
 *     within 0.8 zone radii of the zone center, and with probability 60 % a mirrored pair centered 0.5 to 1.3 zone
 *     radii from it;
 * <li><b>around the zones</b>: 3 to 5 mirrored pairs centered 1.2 to 2.6 radii from a zone center;
 * <li><b>the battle band</b>: 2 to 4 mirrored pairs centered within 30 % of the side from the axis;
 * <li><b>elsewhere</b>: with probability 40 % one more pair anywhere;
 * <li>then band pairs until there are at least {@link #MIN_ISLANDS} islands (a few tries).
 * </ol>
 * Every placement has {@link #TRIES} tries; the radius bound shrinks over the tries so a crowded map still fits
 * small islands; a placement that never fits is skipped.
 *
 * <p>Shape: <b>convex</b> polygons, 5 to 9 integer vertices, circumradius {@link #RADIUS_MIN} to {@link #RADIUS_MAX},
 * elongation 0.5 to 1, height {@link #HEIGHT_MIN} to {@link #HEIGHT_MAX} m. A convex island meets a straight path in
 * one interval (one entry and one exit), and the hull test is a disk against a convex polygon. An island on the
 * axis is symmetric about it: vertex 0 lies on the axis and vertex n - i is the mirror of vertex i, so
 * the two halves agree exactly after reflection. Any other island is immediately followed by its mirror image.
 *
 * <p>Rules every island keeps: at least {@link #WALL_GAP} from the walls, at least {@link #ISLAND_GAP} from every
 * other island (also its own mirror), at least {@link #SPAWN_CLEARANCE} from the bounding circle (radius = hull
 * semi-axis a) of every starting ship, and every zone keeps at least {@link #ZONE_WATER_MIN} of its area as water
 * ({@link #zoneWater}). Islands may lie inside zones. The 1 km gaps (twice the longest hull, BB 524 m) mean no hull
 * can touch two obstacles at once, so islands cannot lock a ship, and the water stays connected.
 */
public final class IslandGen {
    private IslandGen() {
    }

    public static final int RADIUS_MIN = 500, RADIUS_MAX = 2500;
    public static final int HEIGHT_MIN = 30, HEIGHT_MAX = 3600;
    public static final int MIN_VERTICES = 5, MAX_VERTICES = 9;
    /** At least this many islands when the extra band tries allow it; at most MAX_ISLANDS (bound of the procedure). */
    public static final int MIN_ISLANDS = 6, MAX_ISLANDS = 25;
    /** Minimum distance from a starting ship's bounding circle (center, radius = hull semi-axis a), meters. */
    public static final double SPAWN_CLEARANCE = 2000;
    /** Minimum distance between two islands (also an island and its mirror), meters. */
    public static final double ISLAND_GAP = 1000;
    /** Minimum distance from the map edges, meters. */
    public static final int WALL_GAP = 1000;
    /** Share of every zone's area that stays water ({@link #zoneWater}). */
    public static final double ZONE_WATER_MIN = 0.6;
    /** Battle band: island centers within this share of the side from the axis. */
    public static final double BAND = 0.30;
    public static final int TRIES = 400, EXTRA_BAND_TRIES = 6;

    private static final double SQRT2 = StrictMath.sqrt(2.0);
    private static final int IN_ZONE = 0, AROUND_ZONE = 1, IN_BAND = 2, ANYWHERE = 3;

    /** Generate with the starting ships of the game (their current positions and hull semi-axes a). */
    public static Island[] generate(Rng rng, int side, Zone[] zones, Ship[] ships) {
        return generate(rng, side, zones, spawnX(ships), spawnY(ships), spawnR(ships));
    }

    /**
     * Generate the islands (ids = indices). Island i on the axis is its own mirror; any other island is followed by
     * its mirror.
     *
     * @param spawnX spawnY spawnR the starting ships of both players: centers and bounding radii (hull a)
     */
    public static Island[] generate(Rng rng, int side, Zone[] zones, double[] spawnX, double[] spawnY, double[] spawnR) {
        Placer p = new Placer(rng, side, zones, spawnX, spawnY, spawnR);
        for (Zone z : zones) {
            if (rng.nextInt(0, 99) < 80) p.axis(z);
            if (rng.nextInt(0, 99) < 60) p.pair(IN_ZONE, z);
        }
        int around = rng.nextInt(3, 5);
        for (int k = 0; k < around; k++) p.pair(AROUND_ZONE, zones[rng.nextInt(0, zones.length - 1)]);
        int band = rng.nextInt(2, 4);
        for (int k = 0; k < band; k++) p.pair(IN_BAND, null);
        if (rng.nextInt(0, 99) < 40) p.pair(ANYWHERE, null);
        for (int k = 0; k < EXTRA_BAND_TRIES && p.out.size() < MIN_ISLANDS; k++) p.pair(IN_BAND, null);
        // Keep the original random stream and every shoreline. Equal radii include mirror partners.
        double largest = 0, second = 0;
        for (Island a : p.out) {
            if (a.radius > largest) { second = largest; largest = a.radius; }
            else if (a.radius < largest) second = Math.max(second, a.radius);
        }
        for (int i = 0; i < p.out.size(); i++) {
            Island a = p.out.get(i);
            int v = a.height;
            int h = a.radius == largest ? 3000 + 5*(v-30)
                  : a.radius == second ? 95 + (v-30)/3
                  : v <= 115 ? v : 115 + 20*(v-115);
            if (h != v) p.out.set(i, new Island(i, h, a.xs, a.ys));
        }
        return p.out.toArray(new Island[0]);
    }

    /** The generation state: the islands placed so far and the placement procedures. */
    private static final class Placer {
        final Rng rng;
        final int side, slope;
        final Zone[] zones;
        final double[] spawnX, spawnY, spawnR;
        final List<Island> out = new ArrayList<>();

        Placer(Rng rng, int side, Zone[] zones, double[] spawnX, double[] spawnY, double[] spawnR) {
            this.rng = rng;
            this.side = side;
            this.slope = Integer.compare(side / 2, zones[0].y);
            this.zones = zones;
            this.spawnX = spawnX;
            this.spawnY = spawnY;
            this.spawnR = spawnR;
        }

        /** One island centered on the axis within 0.8 radii of the zone center (the zone center is on the axis). */
        void axis(Zone z) {
            int rCap = Math.min(RADIUS_MAX, Math.max(RADIUS_MIN, (int) (0.7 * z.radius)));
            int reach = (int) (0.8 * z.radius);
            for (int t = 0; t < TRIES && out.size() < MAX_ISLANDS; t++) {
                int r = rng.nextInt(RADIUS_MIN, RADIUS_MIN + (rCap - RADIUS_MIN) * (TRIES - t) / TRIES);
                int along = rng.nextInt(-reach, reach);
                int c = (int) StrictMath.floor(z.x + along / (slope == 0 ? 1.0 : SQRT2) + 0.5);
                Island isl = drawAxis(rng, out.size(), c, r, side, slope);
                if (isl == null || !fits(isl, side, zones, spawnX, spawnY, spawnR, out)) continue;
                out.add(isl);
                if (zonesOk(zones, out, isl, isl)) return;
                out.remove(out.size() - 1);
            }
        }

        /** A mirrored pair (the first island off the axis, then its mirror). */
        void pair(int where, Zone z) {
            int rCap = where == IN_ZONE ? Math.min(RADIUS_MAX, Math.max(RADIUS_MIN, (int) (0.6 * z.radius))) : RADIUS_MAX;
            for (int t = 0; t < TRIES && out.size() + 2 <= MAX_ISLANDS; t++) {
                int r = rng.nextInt(RADIUS_MIN, RADIUS_MIN + (rCap - RADIUS_MIN) * (TRIES - t) / TRIES);
                int cx, cy;
                if (where == IN_ZONE || where == AROUND_ZONE) {
                    double lo = where == IN_ZONE ? 0.5 : 1.2, hi = where == IN_ZONE ? 1.3 : 2.6;
                    int d = rng.nextInt((int) (lo * z.radius), (int) (hi * z.radius));
                    double a = rng.nextInt(0, 359) * (StrictMath.PI / 180);
                    cx = (int) StrictMath.floor(z.x + d * StrictMath.cos(a) + 0.5);
                    cy = (int) StrictMath.floor(z.y + d * StrictMath.sin(a) + 0.5);
                } else {
                    int lo = WALL_GAP + r, hi = side - WALL_GAP - r;
                    cx = rng.nextInt(lo, hi);
                    cy = rng.nextInt(lo, hi);
                    if (where == IN_BAND && Math.abs(cy - side/2 - slope * (cx - side/2))
                            > BAND * side * (slope == 0 ? 1.0 : SQRT2)) continue;
                }
                Island c = drawAt(rng, out.size(), cx, cy, r);
                if (c == null || !fits(c, side, zones, spawnX, spawnY, spawnR, out)) continue;
                Island m = c.mirror(out.size() + 1, side, slope);
                if (polygonDistance(c, m) < ISLAND_GAP) continue;
                out.add(c);
                if (fits(m, side, zones, spawnX, spawnY, spawnR, out)) {
                    out.add(m);
                    if (zonesOk(zones, out, c, m)) return;
                    out.remove(out.size() - 1);
                }
                out.remove(out.size() - 1);
            }
        }
    }

    /** One convex island around (cx, cy), or null if rounding broke its convexity. */
    static Island drawAt(Rng rng, int id, int cx, int cy, int r) {
        int n = rng.nextInt(MIN_VERTICES, MAX_VERTICES);
        double k = rng.nextInt(50, 100) / 100.0;
        double axis = rng.nextInt(0, 359) * (StrictMath.PI / 180);
        double phase = rng.nextInt(0, 359) * (StrictMath.PI / 180);
        double[] lx = new double[n], ly = new double[n];
        double far = 0;
        for (int j = 0; j < n; j++) {
            double th = phase + 2 * StrictMath.PI * (j + rng.nextInt(-30, 30) / 100.0) / n;
            lx[j] = StrictMath.cos(th);
            ly[j] = k * StrictMath.sin(th);
            far = Math.max(far, StrictMath.sqrt(lx[j] * lx[j] + ly[j] * ly[j]));
        }
        int height = rng.nextInt(30, 150);
        double scale = r / far, ca = StrictMath.cos(axis), sa = StrictMath.sin(axis);
        int[] xs = new int[n], ys = new int[n];
        for (int j = 0; j < n; j++) {
            double px = lx[j] * scale, py = ly[j] * scale;
            xs[j] = (int) StrictMath.floor(cx + (px * ca - py * sa) + 0.5);
            ys[j] = (int) StrictMath.floor(cy + (px * sa + py * ca) + 0.5);
        }
        Island isl = new Island(id, height, xs, ys);
        return isl.isStrictlyConvexPositive() ? isl : null;
    }

    /** Build one half of an ellipse in the zone-line frame and reflect its rounded vertices. */
    static Island drawAxis(Rng rng, int id, int c, int r, int side, int slope) {
        int n = rng.nextInt(MIN_VERTICES, MAX_VERTICES);
        double k = rng.nextInt(50, 100) / 100.0;
        boolean alongAxis = rng.nextInt(0, 1) == 0;
        double ku = alongAxis ? 1 : k, kw = alongAxis ? k : 1;
        boolean even = n % 2 == 0;
        int m = even ? (n - 2) / 2 : (n - 1) / 2;
        double[] u = new double[m], w = new double[m];
        double far = ku;
        for (int j = 1; j <= m; j++) {
            double th = StrictMath.PI * (j + rng.nextInt(-30, 30) / 100.0) / (even ? m + 1 : m + 0.5);
            u[j - 1] = ku * StrictMath.cos(th);
            w[j - 1] = kw * StrictMath.sin(th);
            far = Math.max(far, StrictMath.sqrt(u[j - 1] * u[j - 1] + w[j - 1] * w[j - 1]));
        }
        int height = rng.nextInt(30, 150);
        double scale = r / far;
        int[] xs = new int[n], ys = new int[n];
        double norm = slope == 0 ? 1.0 : SQRT2;
        int cy = side / 2 + slope * (c - side / 2);
        xs[0] = (int) StrictMath.floor(c + ku * scale / norm + 0.5);
        ys[0] = cy + slope * (xs[0] - c);
        for (int j = 1; j <= m; j++) {
            double pu = u[j - 1] * scale, pw = w[j - 1] * scale;
            xs[j] = (int) StrictMath.floor(c + (pu + slope * pw) / norm + 0.5);
            ys[j] = (int) StrictMath.floor(cy + (slope * pu - pw) / norm + 0.5);
            xs[n - j] = slope == 0 ? xs[j] : c + slope * (ys[j] - cy);
            ys[n - j] = slope == 0 ? side - ys[j] : cy + slope * (xs[j] - c);
        }
        if (even) {
            xs[m + 1] = (int) StrictMath.floor(c - ku * scale / norm + 0.5);
            ys[m + 1] = cy + slope * (xs[m + 1] - c);
        }
        Island isl = new Island(id, height, xs, ys);
        if (isl.doubleArea() < 0) { // reverse the sense, keeping vertex 0 and the pairing i <-> n - i
            int[] rx = new int[n], ry = new int[n];
            for (int i = 0; i < n; i++) {
                rx[i] = xs[(n - i) % n];
                ry[i] = ys[(n - i) % n];
            }
            isl = new Island(id, height, rx, ry);
        }
        return isl.isStrictlyConvexPositive() ? isl : null;
    }

    /** True if the island keeps the walls, spawn and gap rules against the islands placed so far. */
    public static boolean fits(Island c, int side, Zone[] zones, double[] spawnX, double[] spawnY, double[] spawnR, List<Island> placed) {
        return problems(c, side, zones, spawnX, spawnY, spawnR, placed, false).isEmpty();
    }

    /** The rules one island breaks (empty if none). With all = false it stops at the first one. */
    static List<String> problems(Island c, int side, Zone[] zones, double[] spawnX, double[] spawnY, double[] spawnR,
                                 List<Island> others, boolean all) {
        List<String> bad = new ArrayList<>();
        int n = c.size();
        for (int i = 0; i < n; i++) {
            if (c.xs[i] < WALL_GAP || c.xs[i] > side - WALL_GAP || c.ys[i] < WALL_GAP || c.ys[i] > side - WALL_GAP) {
                bad.add("island " + c.id + " closer than " + WALL_GAP + " m to a wall");
                if (!all) return bad;
                break;
            }
        }
        for (int i = 0; i < spawnX.length; i++) {
            double d = pointDistance(spawnX[i], spawnY[i], c);
            if (d < spawnR[i] + SPAWN_CLEARANCE) {
                bad.add("island " + c.id + " " + fmt(d - spawnR[i]) + " m from starting ship " + i);
                if (!all) return bad;
            }
        }
        for (Island o : others) {
            if (o == c || o.id == c.id) continue;
            double d = polygonDistance(c, o);
            if (d < ISLAND_GAP) {
                bad.add("islands " + c.id + " and " + o.id + " only " + fmt(d) + " m apart");
                if (!all) return bad;
            }
        }
        return bad;
    }

    /**
     * True if every zone that one of the new islands a, b reaches still keeps at least ZONE_WATER_MIN of its area
     * as water with all these islands (the other zones are unchanged and were already checked).
     */
    static boolean zonesOk(Zone[] zones, List<Island> islands, Island a, Island b) {
        for (Zone z : zones) {
            if (pointDistance(z.x, z.y, a) > z.radius && pointDistance(z.x, z.y, b) > z.radius) continue;
            if (zoneWater(z, islands) < ZONE_WATER_MIN) return false;
        }
        return true;
    }

    /**
     * Share of a zone that is water: the points (x + r i / 20, y + r j / 20) for integers i, j with
     * i^2 + j^2 <= 400 (1257 points), counted as land when inside or on an island.
     */
    public static double zoneWater(Zone z, List<Island> islands) {
        final int n = 20;
        int total = 0, wet = 0;
        List<Island> near = new ArrayList<>();
        for (Island o : islands) if (pointDistance(z.x, z.y, o) <= z.radius) near.add(o);
        for (int i = -n; i <= n; i++) {
            for (int j = -n; j <= n; j++) {
                if (i * i + j * j > n * n) continue;
                total++;
                double px = z.x + (double) z.radius * i / n, py = z.y + (double) z.radius * j / n;
                boolean land = false;
                for (Island o : near) {
                    if (pointDistance(px, py, o) == 0) {
                        land = true;
                        break;
                    }
                }
                if (!land) wet++;
            }
        }
        return (double) wet / total;
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.ROOT, "%.1f", v);
    }

    // ------------------------------------------------------------------ validation (spawn safety and every rule)

    /** {@link #validate(int, Zone[], double[], double[], double[], Island[])} with the starting ships of the game. */
    public static List<String> validate(int side, Zone[] zones, Ship[] ships, Island[] islands) {
        return validate(side, zones, spawnX(ships), spawnY(ships), spawnR(ships), islands);
    }

    /** Largest distance between two vertices. */
    public static double diameter(Island c) {
        double best = 0;
        for (int i = 0; i < c.size(); i++) {
            for (int j = i + 1; j < c.size(); j++) {
                double dx = c.x[i] - c.x[j], dy = c.y[i] - c.y[j];
                best = Math.max(best, dx * dx + dy * dy);
            }
        }
        return Math.sqrt(best);
    }

    /** True if the island is its own mirror image about y = x (an island on the axis). */
    public static boolean onAxis(Island c) {
        return c.mirror(c.id).equals(c);
    }

    /**
     * Every rule of the generation, for a finished set: at most MAX_ISLANDS, ids equal to indices, the mirror
     * structure (an island on the axis is its own mirror; any other is followed by its exact mirror), strictly convex
     * in the standard vertex order, 5 to 9 vertices, half the diameter between RADIUS_MIN / 2 and RADIUS_MAX + 1 m,
     * height in range, the wall, spawn and gap rules, and the water share of every zone. An empty list means valid.
     */
    public static List<String> validate(int side, Zone[] zones, double[] spawnX, double[] spawnY, double[] spawnR, Island[] islands) {
        List<String> bad = new ArrayList<>();
        if (islands.length > MAX_ISLANDS) bad.add("island count " + islands.length);
        List<Island> all = List.of(islands);
        for (int i = 0; i < islands.length; i++) {
            Island c = islands[i];
            if (c.id != i) bad.add("island at index " + i + " has id " + c.id);
            if (!c.isStrictlyConvexPositive()) bad.add("island " + c.id + " not strictly convex in the standard order");
            if (c.height < HEIGHT_MIN || c.height > HEIGHT_MAX) bad.add("island " + c.id + " height " + c.height);
            if (c.size() < MIN_VERTICES || c.size() > MAX_VERTICES) bad.add("island " + c.id + " has " + c.size() + " vertices");
            double half = diameter(c) / 2;
            if (half > RADIUS_MAX + 1 || half < RADIUS_MIN / 2.0) bad.add("island " + c.id + " half diameter " + fmt(half));
            bad.addAll(problems(c, side, zones, spawnX, spawnY, spawnR, all, true));
        }
        for (int i = 0; i < islands.length; ) {
            int slope = zones[0].y == side / 2 ? 0 : zones[0].y < side / 2 ? 1 : -1;
            if (islands[i].mirror(i, side, slope).equals(islands[i])) {
                i++;
            } else if (i + 1 < islands.length && islands[i].mirror(i + 1, side, slope).equals(islands[i + 1])) {
                i += 2;
            } else {
                bad.add("island " + i + " is neither on the axis nor followed by its mirror");
                i++;
            }
        }
        for (Zone z : zones) {
            double w = zoneWater(z, all);
            if (w < ZONE_WATER_MIN) bad.add("zone " + z.id + " water share " + fmt(100 * w) + " %");
        }
        return bad;
    }

    // ------------------------------------------------------------------ distances (generation only)

    /** Distance from a point to the island (0 inside or on the boundary). */
    public static double pointDistance(double px, double py, Island isl) {
        int n = isl.size();
        boolean inside = true;
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            double ax = isl.x[i], ay = isl.y[i], bx = isl.x[j], by = isl.y[j];
            double ex = bx - ax, ey = by - ay;
            if (ex * (py - ay) - ey * (px - ax) < 0) inside = false; // outside this edge (standard order: inside is positive)
            best = Math.min(best, segmentDistance(px, py, ax, ay, bx, by));
        }
        return inside ? 0.0 : best;
    }

    /** Distance between two convex islands in the standard order (0 if they overlap or touch). */
    public static double polygonDistance(Island a, Island b) {
        if (!separated(a, b) && !separated(b, a)) return 0.0;
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < a.size(); i++) best = Math.min(best, edgeDistance(a.x[i], a.y[i], b));
        for (int i = 0; i < b.size(); i++) best = Math.min(best, edgeDistance(b.x[i], b.y[i], a));
        return best;
    }

    /** True if an edge line of a has every vertex of b on its outer side or on it (exact: integer coordinates). */
    private static boolean separated(Island a, Island b) {
        int n = a.size();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            long ex = a.xs[j] - a.xs[i], ey = a.ys[j] - a.ys[i];
            boolean all = true;
            for (int k = 0; k < b.size() && all; k++) {
                long c = ex * (b.ys[k] - a.ys[i]) - ey * (b.xs[k] - a.xs[i]);
                if (c > 0) all = false;
            }
            if (all) return true;
        }
        return false;
    }

    private static double edgeDistance(double px, double py, Island isl) {
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < isl.size(); i++) {
            int j = (i + 1) % isl.size();
            best = Math.min(best, segmentDistance(px, py, isl.x[i], isl.y[i], isl.x[j], isl.y[j]));
        }
        return best;
    }

    static double segmentDistance(double px, double py, double ax, double ay, double bx, double by) {
        double ex = bx - ax, ey = by - ay, wx = px - ax, wy = py - ay;
        double ee = ex * ex + ey * ey, t = ee == 0 ? 0 : (wx * ex + wy * ey) / ee;
        t = Math.max(0.0, Math.min(1.0, t));
        double dx = wx - t * ex, dy = wy - t * ey;
        return Math.sqrt(dx * dx + dy * dy);
    }

    private static double[] spawnX(Ship[] ships) {
        double[] v = new double[ships.length];
        for (int i = 0; i < ships.length; i++) v[i] = ships[i].x;
        return v;
    }

    private static double[] spawnY(Ship[] ships) {
        double[] v = new double[ships.length];
        for (int i = 0; i < ships.length; i++) v[i] = ships[i].y;
        return v;
    }

    private static double[] spawnR(Ship[] ships) {
        double[] v = new double[ships.length];
        for (int i = 0; i < ships.length; i++) v[i] = ships[i].type.hullA;
        return v;
    }
}
