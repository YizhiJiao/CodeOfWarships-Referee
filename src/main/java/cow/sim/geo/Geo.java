package cow.sim.geo;

import cow.sim.Num;
import cow.sim.Ship;

import java.util.Arrays;
import java.util.function.DoubleUnaryOperator;

/**
 * In-game geometry: hull against island, hull against hull, torpedo against hull and
 * island, shell path against island, line of sight. Only + - * / and sqrt, comparisons, min and max, evaluated
 * left to right exactly as written in each method's comment, so players can reproduce every result bit for bit.
 *
 * <p>Conventions (as in {@link Ship}): x east, y south, display metres. A hull is the vertical elliptic cylinder
 * with centre (cx, cy), unit heading (hx, hy), semi-axes a (along the heading) and b (beam). Starboard is
 * (-hy, hx).
 *
 * <p><b>Hull frame.</b> A point (px, py) seen from a hull: dx = px - cx, dy = py - cy,
 * X = (dx * hx + dy * hy) / a, Y = (dy * hx - dx * hy) / b. The hull is the unit disk X * X + Y * Y &lt; 1
 * (strictly: touching is not overlapping, as for the walls).
 *
 * <p><b>Mirror fairness.</b> Mirroring about y = x swaps x and y of every point and heading. Because IEEE
 * a + b = b + a, a * b = b * a and a - b = -(b - a) exactly, the formulas below give X unchanged and Y exactly
 * negated, and every crossing parameter, distance and comparison comes out identical. Island tests do not
 * depend on the first vertex or on the rotational sense (each per-edge quantity is exactly antisymmetric or
 * symmetric in the two endpoints), and every "any" or "min over" result does not depend on the order.
 *
 * <p><b>Prefilters.</b> Some methods first skip far objects with bounding circles grown by
 * {@link #PREFILTER_MARGIN}. The margin is far larger than any rounding error, so a prefilter never changes a
 * result; players may leave them out.
 */
public final class Geo {
    private Geo() {
    }

    /** Returned by the hit tests when there is no hit. */
    public static final double NO_HIT = Double.POSITIVE_INFINITY;
    /** Bounding-circle prefilters keep everything within the sum of the radii plus this margin (metres). */
    public static final double PREFILTER_MARGIN = 1.0;

    // ------------------------------------------------------------------ hull sample points (ship against ship)

    /** Number of boundary points per hull used by {@link #hullsOverlap}. */
    public static final int HULL_SAMPLES = 64;
    /**
     * Unit-circle sample points k = 0..63, angle 2 pi k / 64. Base values for j = 0..16:
     * c_j = round6(cos(2 pi j / 64)), s_j = round6(sin(2 pi j / 64)), round6(v) = floor(v * 1e6 + 0.5) / 1e6
     * (none of them is within 1e-6 of a rounding tie, so any libm gives the same table). The
     * other points follow by exact sign changes: k = j: (c_j, s_j); k = 32 - j: (-c_j, s_j); k = 32 + j:
     * (-c_j, -s_j); k = 64 - j: (c_j, -s_j). So point 64 - k is point k with the sine negated, exactly.
     */
    static final double[] SAMPLE_COS = new double[HULL_SAMPLES], SAMPLE_SIN = new double[HULL_SAMPLES];

    static {
        fillSampleTable(SAMPLE_COS, SAMPLE_SIN);
    }

    /** Fill a table of n points (n a multiple of 4) as described at {@link #SAMPLE_COS}. */
    static void fillSampleTable(double[] cos, double[] sin) {
        int n = cos.length, q = n / 4, h = n / 2;
        if (n % 4 != 0 || sin.length != n) throw new IllegalArgumentException("table size " + n);
        for (int j = 0; j <= q; j++) {
            double c = Num.round(StrictMath.cos(2 * StrictMath.PI * j / n), 6);
            double s = Num.round(StrictMath.sin(2 * StrictMath.PI * j / n), 6);
            if (j == q) c = 0.0;
            if (j == 0) s = 0.0;
            set(cos, sin, j, c, s);
            set(cos, sin, h - j, 0.0 - c, s);
            set(cos, sin, (h + j) % n, 0.0 - c, 0.0 - s);
            set(cos, sin, (n - j) % n, c, 0.0 - s);
        }
    }

    private static void set(double[] cos, double[] sin, int k, double c, double s) {
        cos[k] = c;
        sin[k] = s;
    }

    /** The sample table (copies), for the statement and tests. */
    public static double[] sampleCos() {
        return SAMPLE_COS.clone();
    }

    public static double[] sampleSin() {
        return SAMPLE_SIN.clone();
    }

    // ------------------------------------------------------------------ points and hulls

    /**
     * True if (px, py) is strictly inside the hull: dx = px - cx, dy = py - cy, X = (dx * hx + dy * hy) / a,
     * Y = (dy * hx - dx * hy) / b, inside iff X * X + Y * Y &lt; 1.
     */
    public static boolean insideHull(double px, double py, double cx, double cy, double hx, double hy, double a, double b) {
        double dx = px - cx, dy = py - cy;
        double X = (dx * hx + dy * hy) / a;
        double Y = (dy * hx - dx * hy) / b;
        return X * X + Y * Y < 1.0;
    }

    /**
     * Ship against ship: true if a boundary sample of either hull is strictly inside the other.
     * Sample k of hull A: p = a * SAMPLE_COS[k], q = b * SAMPLE_SIN[k], x = cx + p * hx - q * hy,
     * y = cy + p * hy + q * hx (left to right), tested with {@link #insideHull} against B; then the same with
     * A and B exchanged. Symmetric in A and B and mirror-exact by construction.
     *
     * <p>Accuracy (test class GeoAccuracy: one hull approaching the other along the line of centres, 3000 random
     * headings and directions per pair plus hill climbing on the worst): the overlap is seen at the latest after
     * the hulls have moved this far into each other past first contact (worst found / mean): BB-BB
     * 0.57 / 0.07 m, BB-CA 0.52 / 0.07, CA-CA 0.41 / 0.06, BB-DD 0.40 / 0.04,
     * CA-DD 0.34 / 0.04, DD-DD 0.28 / 0.03 m. A ship moves up to 9.7 m per sub-step, so
     * this is far below the sub-step resolution. (32 samples would miss up to 2.0 m, 128 up to 0.12 m.) It never
     * fires 1 mm or more before contact (the samples lie on the ellipse to 0.3 mm).
     *
     * <p>Prefilter: centres farther apart than a_A + a_B + 1 m never overlap.
     */
    public static boolean hullsOverlap(double ax, double ay, double ahx, double ahy, double aa, double ab,
                                       double bx, double by, double bhx, double bhy, double ba, double bb) {
        double dx = bx - ax, dy = by - ay, rr = aa + ba + PREFILTER_MARGIN;
        if (dx * dx + dy * dy > rr * rr) return false;
        return samplesInside(SAMPLE_COS, SAMPLE_SIN, ax, ay, ahx, ahy, aa, ab, bx, by, bhx, bhy, ba, bb)
            || samplesInside(SAMPLE_COS, SAMPLE_SIN, bx, by, bhx, bhy, ba, bb, ax, ay, ahx, ahy, aa, ab);
    }

    /** {@link #hullsOverlap} for two ships at their current poses. */
    public static boolean hullsOverlap(Ship s, Ship t) {
        return hullsOverlap(s.x, s.y, s.hx, s.hy, s.type.hullA, s.type.hullB, t.x, t.y, t.hx, t.hy, t.type.hullA, t.type.hullB);
    }

    /** True if a sample point of hull A is strictly inside hull B (one direction of {@link #hullsOverlap}). */
    static boolean samplesInside(double[] cos, double[] sin,
                                 double ax, double ay, double ahx, double ahy, double aa, double ab,
                                 double bx, double by, double bhx, double bhy, double ba, double bb) {
        for (int k = 0; k < cos.length; k++) {
            double p = aa * cos[k], q = ab * sin[k];
            double px = ax + p * ahx - q * ahy;
            double py = ay + p * ahy + q * ahx;
            if (insideHull(px, py, bx, by, bhx, bhy, ba, bb)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ hull against island

    /**
     * Hull against island: true if the hull (strict interior) and the island polygon overlap.
     * Every vertex V goes to the hull frame, X = ((Vx - cx) * hx + (Vy - cy) * hy) / a,
     * Y = ((Vy - cy) * hx - (Vx - cx) * hy) / b; the hull becomes the unit disk. They overlap iff some edge
     * (A, B) of the transformed polygon meets the open unit disk ({@link #edgeMeetsUnitDisk}), or the origin is
     * strictly inside the transformed polygon: the edge values s = Ax * By - Ay * Bx are all &gt; 0 or all &lt; 0.
     *
     * <p>Prefilter: an island whose bounding circle is farther than a + radius + 1 m from the hull centre.
     */
    public static boolean hullOverlapsIsland(double cx, double cy, double hx, double hy, double a, double b, Island isl) {
        double ox = cx - isl.cx, oy = cy - isl.cy, rr = a + isl.radius + PREFILTER_MARGIN;
        if (ox * ox + oy * oy > rr * rr) return false;
        double[] vx = isl.x, vy = isl.y;
        int n = vx.length;
        double dx = vx[n - 1] - cx, dy = vy[n - 1] - cy;
        double px = (dx * hx + dy * hy) / a, py = (dy * hx - dx * hy) / b;
        boolean allPos = true, allNeg = true;
        for (int i = 0; i < n; i++) {
            dx = vx[i] - cx;
            dy = vy[i] - cy;
            double qx = (dx * hx + dy * hy) / a, qy = (dy * hx - dx * hy) / b;
            if (edgeMeetsUnitDisk(px, py, qx, qy)) return true;
            double s = px * qy - py * qx;
            if (!(s > 0.0)) allPos = false;
            if (!(s < 0.0)) allNeg = false;
            px = qx;
            py = qy;
        }
        return allPos || allNeg;
    }

    /** True if the hull overlaps any of the islands. */
    public static boolean hullOverlapsAnyIsland(double cx, double cy, double hx, double hy, double a, double b, Island[] islands) {
        for (Island isl : islands) if (hullOverlapsIsland(cx, cy, hx, hy, a, b, isl)) return true;
        return false;
    }

    /** The hull of ship s at the pose (px, py, ux, uy), e.g. a sub-step candidate, against all islands. */
    public static boolean hullOverlapsAnyIsland(Ship s, double px, double py, double ux, double uy, Island[] islands) {
        return hullOverlapsAnyIsland(px, py, ux, uy, s.type.hullA, s.type.hullB, islands);
    }

    /**
     * True if the segment A-B meets the open unit disk: |A|^2 &lt; 1, or |B|^2 &lt; 1, or, with e = B - A,
     * A.e &lt; 0 and B.e &gt; 0 (the closest point is inside the segment) and (Ax By - Ay Bx)^2 &lt; e.e.
     * Exactly symmetric in A and B.
     */
    static boolean edgeMeetsUnitDisk(double ax, double ay, double bx, double by) {
        if (ax * ax + ay * ay < 1.0 || bx * bx + by * by < 1.0) return true;
        double ex = bx - ax, ey = by - ay;
        if (!(ax * ex + ay * ey < 0.0 && bx * ex + by * ey > 0.0)) return false;
        double c = ax * by - ay * bx;
        return c * c < ex * ex + ey * ey;
    }

    // ------------------------------------------------------------------ torpedo against hull

    /**
     * Torpedo against hull: the torpedo moves from (x0, y0) to (x1, y1) in a sub-step. Both ends go to
     * the hull frame (X0, Y0), (X1, Y1); the hit parameter is the first t in [0, 1) where
     * (X0 + t ex, Y0 + t ey), e = (X1 - X0, Y1 - Y0), is strictly inside the unit disk, or {@link #NO_HIT}.
     * The parameter is the same in the hull frame and on the map (the map to the frame is affine).
     *
     * <pre>
     * qc = X0 * X0 + Y0 * Y0 - 1;            if qc &lt; 0: t = 0 (starts inside)
     * ex = X1 - X0; ey = Y1 - Y0;
     * qb = X0 * ex + Y0 * ey;                if qb &gt;= 0: no hit (not closing in)
     * qa = ex * ex + ey * ey;
     * disc = qb * qb - qa * qc;              if disc &lt;= 0: no hit (misses or grazes)
     * t = qc / (sqrt(disc) - qb);            hit iff t &lt; 1
     * </pre>
     * (t is the smaller root of qa t^2 + 2 qb t + qc, written without cancellation.)
     */
    public static double torpedoHit(double x0, double y0, double x1, double y1,
                                    double cx, double cy, double hx, double hy, double a, double b) {
        double dx = x0 - cx, dy = y0 - cy;
        double X0 = (dx * hx + dy * hy) / a, Y0 = (dy * hx - dx * hy) / b;
        dx = x1 - cx;
        dy = y1 - cy;
        double X1 = (dx * hx + dy * hy) / a, Y1 = (dy * hx - dx * hy) / b;
        return segmentUnitDiskHit(X0, Y0, X1, Y1);
    }

    /** {@link #torpedoHit} against ship s at its current pose (torpedoes hit the hull only). */
    public static double torpedoHit(double x0, double y0, double x1, double y1, Ship s) {
        return torpedoHit(x0, y0, x1, y1, s.x, s.y, s.hx, s.hy, s.type.hullA, s.type.hullB);
    }

    /** First t in [0, 1) with the point strictly inside the unit disk (see {@link #torpedoHit}). */
    static double segmentUnitDiskHit(double X0, double Y0, double X1, double Y1) {
        double qc = X0 * X0 + Y0 * Y0 - 1.0;
        if (qc < 0.0) return 0.0;
        double ex = X1 - X0, ey = Y1 - Y0;
        double qb = X0 * ex + Y0 * ey;
        if (qb >= 0.0) return NO_HIT;
        double qa = ex * ex + ey * ey;
        double disc = qb * qb - qa * qc;
        if (disc <= 0.0) return NO_HIT;
        double t = qc / (Math.sqrt(disc) - qb);
        return t < 1.0 ? t : NO_HIT;
    }

    // ------------------------------------------------------------------ segment against island

    /**
     * Clip the segment P0 = (x0, y0) to P1 = (x1, y1) against a convex island. Writes the entry and exit
     * parameters into out[0], out[1] and returns true iff out[0] &lt; out[1], i.e. the segment passes through the
     * inside of the island (touching a vertex or running along an edge does not count).
     *
     * <pre>
     * dx = x1 - x0; dy = y1 - y0
     * for each vertex V: ax = Vx - x0; ay = Vy - y0; s = dx * ay - dy * ax      (side of V; s is 0 on the line)
     * no vertex with s &gt; 0, or no vertex with s &lt; 0: the line misses or only touches: no crossing
     * for each edge (A, B), both orders give the same result:
     *     if (sA &lt;= 0 and sB &gt;= 0 or sA &gt;= 0 and sB &lt;= 0) and sA != sB:
     *         t = (aAx * aBy - aAy * aBx) / (sB - sA)                    (where the line crosses the edge)
     * lo = min of those t, hi = max of those t
     * entry = max(lo, 0), exit = min(hi, 1); crossing iff entry &lt; exit
     * </pre>
     */
    public static boolean clip(double x0, double y0, double x1, double y1, Island isl, double[] out) {
        double dx = x1 - x0, dy = y1 - y0;
        double[] vx = isl.x, vy = isl.y;
        int n = vx.length;
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        boolean anyPos = false, anyNeg = false;
        double ax = vx[n - 1] - x0, ay = vy[n - 1] - y0, sa = dx * ay - dy * ax;
        for (int i = 0; i < n; i++) {
            double bx = vx[i] - x0, by = vy[i] - y0, sb = dx * by - dy * bx;
            if (sb > 0.0) anyPos = true;
            if (sb < 0.0) anyNeg = true;
            if ((sa <= 0.0 && sb >= 0.0 || sa >= 0.0 && sb <= 0.0) && sa != sb) {
                double t = (ax * by - ay * bx) / (sb - sa);
                if (t < lo) lo = t;
                if (t > hi) hi = t;
            }
            ax = bx;
            ay = by;
            sa = sb;
        }
        if (!anyPos || !anyNeg) {
            out[0] = NO_HIT;
            out[1] = NO_HIT;
            return false;
        }
        double tIn = Math.max(lo, 0.0), tOut = Math.min(hi, 1.0);
        out[0] = tIn;
        out[1] = tOut;
        return tIn < tOut;
    }

    /**
     * Torpedo against island: the entry parameter of the segment into the island (0 if it starts
     * inside), or {@link #NO_HIT}. See {@link #clip}.
     */
    public static double segmentIslandEntry(double x0, double y0, double x1, double y1, Island isl) {
        if (!segmentNearCircle(x0, y0, x1, y1, isl.cx, isl.cy, isl.radius + PREFILTER_MARGIN)) return NO_HIT;
        double[] io = new double[2];
        return clip(x0, y0, x1, y1, isl, io) ? io[0] : NO_HIT;
    }

    /** The smallest {@link #segmentIslandEntry} over the islands, or {@link #NO_HIT}. */
    public static double segmentIslandsEntry(double x0, double y0, double x1, double y1, Island[] islands) {
        double best = NO_HIT;
        for (Island isl : islands) best = Math.min(best, segmentIslandEntry(x0, y0, x1, y1, isl));
        return best;
    }

    /** True if the segment comes within distance r of (cx, cy) (prefilter; uses a division only here). */
    static boolean segmentNearCircle(double x0, double y0, double x1, double y1, double cx, double cy, double r) {
        double dx = x1 - x0, dy = y1 - y0, px = cx - x0, py = cy - y0;
        double dd = dx * dx + dy * dy, t = px * dx + py * dy, d2;
        if (t <= 0.0 || dd == 0.0) d2 = px * px + py * py;
        else if (t >= dd) {
            double qx = cx - x1, qy = cy - y1;
            d2 = qx * qx + qy * qy;
        } else {
            double c = px * dy - py * dx;
            d2 = c * c / dd;
        }
        return d2 <= r * r;
    }

    // ------------------------------------------------------------------ shells

    /** Where a shell is stopped by an island: path fraction s, map point (x, y), island id. */
    public record ShellBlock(double s, double x, double y, int island) {
    }

    /** A concave arc minus a linear face is concave. Check the clipped ends and each crossed ridge.
     * Return the first failing knot, or NO_HIT. Only replay needs the exact contact between knots. */
    private static double blockedKnot(double sx, double sy, double dx, double dy, double in, double out,
                                      DoubleUnaryOperator h, Island a) {
        double left = h.applyAsDouble(in), right = h.applyAsDouble(out);
        if (Math.min(left, right) > a.height) return NO_HIT;
        if (left <= a.elevation(sx+dx*in, sy+dy*in)) return in;
        double best = right <= a.elevation(sx+dx*out, sy+dy*out) ? out : NO_HIT;
        double x = a.peakX-sx, y = a.peakY-sy;
        for (int j = 0; j < a.size(); j++) {
            double u = a.x[j]-a.peakX, v = a.y[j]-a.peakY, den = dx*v-dy*u;
            if (den == 0) continue;
            double t = (x*v-y*u)/den, k = (x*dy-y*dx)/den;
            if (t >= in && t <= out && t < best && k >= 0 && k <= 1 && h.applyAsDouble(t) <= a.height*(1-k))
                best = t;
        }
        return best;
    }

    public static ShellBlock shellBlock(double sx, double sy, double ex, double ey, double sMax, DoubleUnaryOperator h, Island[] islands) {
        double best = NO_HIT, dx = ex-sx, dy = ey-sy;
        Island first = null;
        double[] io = new double[2];
        for (Island a : islands) {
            if (!segmentNearCircle(sx, sy, ex, ey, a.cx, a.cy, a.radius + PREFILTER_MARGIN)) continue;
            if (!clip(sx, sy, ex, ey, a, io)) continue;
            double lo = io[0], out = Math.min(io[1], sMax);
            if (!(lo < out)) continue;
            double hi = blockedKnot(sx, sy, dx, dy, lo, out, h, a);
            if (hi == NO_HIT) continue;
            for (int i = 0; i < 50 && hi > lo; i++) {
                double mid = (lo+hi)*0.5;
                if (h.applyAsDouble(mid) <= a.elevation(sx+dx*mid, sy+dy*mid)) hi = mid;
                else lo = mid;
            }
            if (hi < best) { best = hi; first = a; }
        }
        return first == null ? null : new ShellBlock(best, sx+dx*best, sy+dy*best, first.id);
    }

    public static boolean shellBlocked(double sx, double sy, double ex, double ey, double sMax, DoubleUnaryOperator h, Island[] islands) {
        double[] io = new double[2];
        for (Island a : islands) {
            if (!segmentNearCircle(sx, sy, ex, ey, a.cx, a.cy, a.radius + PREFILTER_MARGIN)) continue;
            if (!clip(sx, sy, ex, ey, a, io)) continue;
            double out = Math.min(io[1], sMax);
            if (io[0] < out && blockedKnot(sx, sy, ex-sx, ey-sy, io[0], out, h, a) != NO_HIT) return true;
        }
        return false;
    }

    /** Ordinary visibility uses the same terrain as the arc test. */
    public static boolean lineOfSight(double ox, double oy, double oz, double tx, double ty, double tz, Island[] islands) {
        return !shellBlocked(ox, oy, tx, ty, 1, t -> oz+(tz-oz)*t, islands);
    }

    /** Line of sight between two ships, finder height to finder height. */
    public static boolean lineOfSight(Ship observer, Ship target, Island[] islands) {
        return lineOfSight(observer.x, observer.y, observer.type.finderHeight, target.x, target.y, target.type.finderHeight, islands);
    }

    // ------------------------------------------------------------------ end-of-turn push-out

    /**
     * The end-of-turn push-outs keep this clearance (metres): the hull grown by it on both semi-axes must be free.
     * Rounding at the end of a turn moves a hull by up to about 7 mm (position 0.005 m per axis, heading 5e-7),
     * so a ship stopped against an island or another hull can start the next turn overlapping it; every move would
     * then be refused and the ship would stay stopped for ever (u = 0, the rudder cannot turn it), the same lock
     * as the wall corner. The push-outs run after the rounding and leave at least about 1 cm of water.
     */
    public static final double PUSH_CLEARANCE = 0.02;
    /** One push step: the printed position precision, metres. */
    public static final double PUSH_STEP = 0.01;
    /** Safety bound on the push iterations, including extended contact in a corner. */
    public static final int PUSH_MAX_STEPS = 1000;
    /**
     * Safety bound of {@link #pushOutOfIslands}: 3 km of steps, more than any island's depth (circumradius at most
     * 2.5 km) plus a half hull, so a hull always ends clear.
     */
    public static final int ISLAND_PUSH_MAX_STEPS = 300_000;

    /**
     * Move a hull off the islands (after a sub-step's contacts and at the end of the turn, after rounding). While the hull grown by {@link #PUSH_CLEARANCE}
     * overlaps an island at its rounded heading (hx, hy) or at that heading renormalised (as the next turn's
     * beginTurn will make it), add one {@link #PUSH_STEP} along the unit push direction w to an unrounded offset
     * (ox = ox + wx * 0.01, oy = oy + wy * 0.01, starting at 0) and set x = Num.round(x0 + ox, 2),
     * y = Num.round(y0 + oy, 2) from the starting position (x0, y0). (Rounding each step separately would drop a
     * component under 5 mm for ever.)
     *
     * <p>Direction: in the frame of the grown hull (rounded heading) the hull is the unit disk; the island
     * polygon's nearest point to the origin (vertex or edge foot, {@link #nearestFeature}) gives the separating
     * direction v = origin - nearest point in that frame. On the map the hull moves along the gradient of that
     * frame distance: gx = vX / ga, gy = vY / gb, w = (gx hx - gy hy, gx hy + gy hx), normalised (ga, gb the grown
     * semi-axes). If the hull centre (x, y) is strictly inside the island ({@link #insideIsland}) the nearest point
     * lies ahead, not behind: gx = 0 - gx, gy = 0 - gy (the hull leaves by the nearest edge). If w is still zero (centre exactly on a vertex) w = (x - cx, y - cy), from the island's
     * bounding-box centre ({@link Island#cx}); if that is zero too, stop. Islands are 1 km apart, so at most one is
     * involved. At most {@link #ISLAND_PUSH_MAX_STEPS} steps (always clear before). Mirror-exact.
     *
     * <p>Called by Game.separateHulls after the contacts of a sub-step and at the end of the turn (after rounding).
     *
     * @return {x, y}, unchanged if the hull is clear
     */
    public static double[] pushOutOfIslands(double x0, double y0, double hx, double hy, double a, double b, Island[] islands) {
        double n = Math.sqrt(hx * hx + hy * hy), nx = hx / n, ny = hy / n;
        double ga = a + PUSH_CLEARANCE, gb = b + PUSH_CLEARANCE;
        double[] v = new double[2];
        double x = x0, y = y0, ox = 0.0, oy = 0.0;
        for (int k = 0; k < ISLAND_PUSH_MAX_STEPS; k++) {
            Island hit = null;
            for (Island isl : islands) {
                if (hullOverlapsIsland(x, y, hx, hy, ga, gb, isl) || hullOverlapsIsland(x, y, nx, ny, ga, gb, isl)) {
                    hit = isl;
                    break;
                }
            }
            if (hit == null) break;
            nearestFeature(x, y, hx, hy, ga, gb, hit, v);
            double gx = v[0] / ga, gy = v[1] / gb;
            if (insideIsland(x, y, hit)) {
                gx = 0.0 - gx;
                gy = 0.0 - gy;
            }
            double wx = gx * hx - gy * hy;
            double wy = gx * hy + gy * hx;
            double wl = Math.sqrt(wx * wx + wy * wy);
            if (!(wl > 0.0)) {
                wx = x - hit.cx;
                wy = y - hit.cy;
                wl = Math.sqrt(wx * wx + wy * wy);
                if (!(wl > 0.0)) break;
            }
            ox = ox + wx / wl * PUSH_STEP;
            oy = oy + wy / wl * PUSH_STEP;
            x = Num.round(x0 + ox, Num.POS);
            y = Num.round(y0 + oy, Num.POS);
        }
        return new double[] {x, y};
    }

    /** {@link #pushOutOfIslands} for ship s at its (rounded) state; updates s.x and s.y. Returns true if it moved. */
    public static boolean pushOutOfIslands(Ship s, Island[] islands) {
        double[] p = pushOutOfIslands(s.x, s.y, s.hx, s.hy, s.type.hullA, s.type.hullB, islands);
        boolean moved = p[0] != s.x || p[1] != s.y;
        s.x = p[0];
        s.y = p[1];
        return moved;
    }

    /**
     * Direction from the island's nearest boundary point to the hull centre, in the hull frame (unit disk), written
     * to out (not normalised). Per transformed edge (A, B), e = B - A: if A.e &gt;= 0 the nearest point is A (direction
     * -A), else if B.e &lt;= 0 it is B (direction -B), else the edge foot at squared distance
     * c^2 / e.e with c = Ax By - Ay Bx, direction (-ey, ex) if c &gt; 0 and (ey, -ex) otherwise. The smallest squared
     * distance wins (first edge on exact ties). Exactly symmetric in A and B.
     */
    static void nearestFeature(double cx, double cy, double hx, double hy, double a, double b, Island isl, double[] out) {
        double[] vx = isl.x, vy = isl.y;
        int n = vx.length;
        double dx = vx[n - 1] - cx, dy = vy[n - 1] - cy;
        double ax = (dx * hx + dy * hy) / a, ay = (dy * hx - dx * hy) / b;
        double best = Double.POSITIVE_INFINITY, ux = 0, uy = 0;
        for (int i = 0; i < n; i++) {
            dx = vx[i] - cx;
            dy = vy[i] - cy;
            double bx = (dx * hx + dy * hy) / a, by = (dy * hx - dx * hy) / b;
            double ex = bx - ax, ey = by - ay, d2, px, py;
            if (ax * ex + ay * ey >= 0.0) {
                d2 = ax * ax + ay * ay;
                px = 0.0 - ax;
                py = 0.0 - ay;
            } else if (bx * ex + by * ey <= 0.0) {
                d2 = bx * bx + by * by;
                px = 0.0 - bx;
                py = 0.0 - by;
            } else {
                double c = ax * by - ay * bx;
                d2 = c * c / (ex * ex + ey * ey);
                if (c > 0.0) {
                    px = 0.0 - ey;
                    py = ex;
                } else {
                    px = ey;
                    py = 0.0 - ex;
                }
            }
            if (d2 < best) {
                best = d2;
                ux = px;
                uy = py;
            }
            ax = bx;
            ay = by;
        }
        out[0] = ux;
        out[1] = uy;
    }

    /**
     * Push overlapping hulls apart: called after each sub-step's ship contacts (unrounded positions) and at the end of
     * the turn after the rounding; the caller (Game.separateHulls) runs pushApart, then the push inside the map, then
     * (league 4) {@link #pushOutOfIslands}, with at most four retries after checking all constraints.
     * The pushed ships' positions are rounded to 0.01 m. Repeats, with all
     * ships updated together from the same snapshot: for each ship i afloat ({@link Ship#afloat}: alive, hp &gt; 0), w_i = sum of unit vectors
     * (c_i - c_j) / |c_i - c_j| over the ships j afloat whose hull, grown by {@link #PUSH_CLEARANCE}, overlaps
     * i's ({@link #hullsOverlap} at both rounded headings, or at both renormalised headings); then every ship with
     * w_i != 0 adds {@link #PUSH_STEP} * w_i / max(1, |w_i|) to its unrounded offset (ox_i, oy_i) (a full step
     * for one neighbour, less for a ship squeezed between neighbours pushing opposite ways) and is placed at
     * Num.round(x0_i + ox_i, 2), Num.round(y0_i + oy_i, 2) from its position (x0_i, y0_i) at the call. Stops
     * when no grown hulls overlap.
     *
     * <p>Mirror-exact summation order: for ship i, first its own fleet in array order, then the other fleet in
     * array order (ships of one player are contiguous and in fleet order, as in Game). Sunk and sinking ships (hp &lt;= 0) are ignored.
     *
     * @return the number of push rounds (0 if nothing overlapped)
     */
    public static int pushApart(Ship[] ships) {
        int n = ships.length;
        double[] wx = new double[n], wy = new double[n], ox = new double[n], oy = new double[n], x0 = new double[n], y0 = new double[n];
        for (int i = 0; i < n; i++) {
            x0[i] = ships[i].x;
            y0[i] = ships[i].y;
        }
        // Evaluate each unordered pair once. Each hull still receives its neighbours
        // in ascending index order, allies before opponents, from the same poses.
        long[] masks = null;
        for (int round = 0; round < PUSH_MAX_STEPS; round++) {
            if (round == 4) masks = new long[2*n*n];
            if (round >= 4 && (round-4) % 32 == 0) Arrays.fill(masks, -1L);
            boolean any = false;
            Arrays.fill(wx, 0);
            Arrays.fill(wy, 0);
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < n; i++) {
                    Ship s = ships[i];
                    if (!s.afloat()) continue;
                    for (int j = i+1; j < n; j++) {
                        Ship t = ships[j];
                        if (!t.afloat() || (t.owner == s.owner) != (pass == 0)) continue;
                        double dx = s.x - t.x, dy = s.y - t.y, d2 = dx*dx + dy*dy;
                        double range = (s.type.hullA + PUSH_CLEARANCE) + (t.type.hullA + PUSH_CLEARANCE) + PREFILTER_MARGIN;
                        if (d2 > range*range || d2 == 0) continue;
                        if (!grownOverlap(s, t, masks, 2*(i*n+j), 2*(j*n+i))) continue;
                        double d = Math.sqrt(d2);
                        wx[i] += dx/d;
                        wy[i] += dy/d;
                        wx[j] -= dx/d;
                        wy[j] -= dy/d;
                        any = true;
                    }
                }
            }
            if (!any) return round;
            for (int i = 0; i < n; i++) {
                double l = Math.sqrt(wx[i] * wx[i] + wy[i] * wy[i]);
                if (l == 0.0) continue;
                if (l < 1.0) l = 1.0;
                Ship s = ships[i];
                ox[i] = ox[i] + wx[i] / l * PUSH_STEP;
                oy[i] = oy[i] + wy[i] / l * PUSH_STEP;
                s.x = Num.round(x0[i] + ox[i], Num.POS);
                s.y = Num.round(y0[i] + oy[i], Num.POS);
            }
        }
        return PUSH_MAX_STEPS;
    }

    // Each bit describes one boundary sample of a directed pair at one of
    // the two headings. Neither heading changes during pushApart. In 32 rounds
    // the relative displacement is <= 2*32*0.01 + 2*sqrt(2)*0.01 < 0.67 m,
    // rounding included. A 1 m envelope is conservative for our unit headings.
    // Only discard points provably outside that envelope. Remaining points use
    // the identical expression and strict inequality as samplesInside.
    private static boolean pushSamples(Ship s, double hx, double hy, Ship t, double tx, double ty,
                                       long[] masks, int index) {
        double a = s.type.hullA + PUSH_CLEARANCE, b = s.type.hullB + PUSH_CLEARANCE;
        double ta = t.type.hullA + PUSH_CLEARANCE, tb = t.type.hullB + PUSH_CLEARANCE;
        if (masks == null)
            return samplesInside(SAMPLE_COS, SAMPLE_SIN, s.x, s.y, hx, hy, a, b, t.x, t.y, tx, ty, ta, tb);
        double limit = 1 + Math.sqrt(tx*tx + ty*ty) / Math.min(ta, tb);
        for (long bits = masks[index]; bits != 0; bits &= bits-1) {
            int k = Long.numberOfTrailingZeros(bits);
            double p = a*SAMPLE_COS[k], q = b*SAMPLE_SIN[k];
            double dx = s.x + p*hx - q*hy - t.x, dy = s.y + p*hy + q*hx - t.y;
            double x = (dx*tx + dy*ty)/ta, y = (dy*tx - dx*ty)/tb;
            double d = x*x + y*y;
            if (d < 1) return true;
            if (d > limit*limit) masks[index] &= ~(1L << k);
        }
        return false;
    }

    private static boolean grownOverlap(Ship s, Ship t, long[] masks, int ij, int ji) {
        if (pushSamples(s, s.hx, s.hy, t, t.hx, t.hy, masks, ij)
                || pushSamples(t, t.hx, t.hy, s, s.hx, s.hy, masks, ji)) return true;
        double ns = Math.sqrt(s.hx * s.hx + s.hy * s.hy), nt = Math.sqrt(t.hx * t.hx + t.hy * t.hy);
        if (ns == 1 && nt == 1) return false;
        return pushSamples(s, s.hx/ns, s.hy/ns, t, t.hx/nt, t.hy/nt, masks, ij+1)
            || pushSamples(t, t.hx/nt, t.hy/nt, s, s.hx/ns, s.hy/ns, masks, ji+1);
    }

    // ------------------------------------------------------------------ points against islands

    /**
     * True if (px, py) is strictly inside the island: for every edge (A, B),
     * s = (Ax - px) * (By - py) - (Ay - py) * (Bx - px) has the same strict sign.
     */
    public static boolean insideIsland(double px, double py, Island isl) {
        double[] vx = isl.x, vy = isl.y;
        int n = vx.length;
        double ax = vx[n - 1] - px, ay = vy[n - 1] - py;
        boolean allPos = true, allNeg = true;
        for (int i = 0; i < n; i++) {
            double bx = vx[i] - px, by = vy[i] - py;
            double s = ax * by - ay * bx;
            if (!(s > 0.0)) allPos = false;
            if (!(s < 0.0)) allNeg = false;
            ax = bx;
            ay = by;
        }
        return allPos || allNeg;
    }

    /** True if the open disk of radius r around (px, py) overlaps the island (r &gt; 0). Uses sqrt-free tests. */
    public static boolean diskOverlapsIsland(double px, double py, double r, Island isl) {
        return hullOverlapsIsland(px, py, 1.0, 0.0, r, r, isl);
    }
}
