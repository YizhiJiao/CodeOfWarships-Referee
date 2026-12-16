package cow.sim.gun;

/**
 * Ballistic table of one shell, parsed from gun_ballistics.txt: rows sorted by horizontal distance,
 * columns distance (m), flight time (game seconds, already divided by 2.75), tan(launch), tan(fall), the quartic
 * height coefficient c (m) and, for AP, the impact penetration (mm).
 *
 * <p>Lookup by horizontal distance d, only + - * /:
 * <ul>
 * <li>d &lt;= row 0 distance: row 0 values (the shortest shot, elevation 0); the trajectory length stays d.
 * <li>d &gt;= last row distance (the max range): last row values, trajectory length = max range.
 * <li>otherwise i = the last row with dist[i] &lt;= d, w = (d - dist[i]) / (dist[i+1] - dist[i]) and every column
 *     value = col[i] + (col[i+1] - col[i]) * w, evaluated in that order.
 * </ul>
 */
public final class BallisticTable {
    public final String ship;
    public final Ammo ammo;
    private final double[] dist, time, tanLaunch, tanFall, c, pen;

    /** pen may be null (HE: penetration is a per-shell constant). Arrays are used as given (not copied). */
    public BallisticTable(String ship, Ammo ammo, double[] dist, double[] time, double[] tanLaunch, double[] tanFall,
                          double[] c, double[] pen) {
        int n = dist.length;
        if (n < 2 || time.length != n || tanLaunch.length != n || tanFall.length != n || c.length != n
            || (pen != null && pen.length != n))
            throw new IllegalArgumentException("ballistic table " + ship + " " + ammo + ": bad column lengths");
        for (int i = 1; i < n; i++)
            if (!(dist[i] > dist[i - 1]))
                throw new IllegalArgumentException("ballistic table " + ship + " " + ammo + ": distances not increasing");
        for (int i = 0; i < n; i++)
            if (!(tanFall[i] > 0.0))
                throw new IllegalArgumentException("ballistic table " + ship + " " + ammo + ": tan(fall) must be > 0");
        this.ship = ship;
        this.ammo = ammo;
        this.dist = dist;
        this.time = time;
        this.tanLaunch = tanLaunch;
        this.tanFall = tanFall;
        this.c = c;
        this.pen = pen;
    }

    public int rows() {
        return dist.length;
    }

    /** Max range = distance of the last row, m. */
    public double maxRange() {
        return dist[dist.length - 1];
    }

    public double distance(int row) {
        return dist[row];
    }

    public double time(int row) {
        return time[row];
    }

    public double tanLaunch(int row) {
        return tanLaunch[row];
    }

    public double tanFall(int row) {
        return tanFall[row];
    }

    public double c(int row) {
        return c[row];
    }

    /** AP penetration of a row, mm (0 for HE tables). */
    public double pen(int row) {
        return pen == null ? 0.0 : pen[row];
    }

    /**
     * Interpolated row at horizontal distance d (class comment).
     *
     * @param d horizontal distance from the gun to the landing point, m (not negative)
     */
    public Lookup lookup(double d) {
        int n = dist.length;
        if (d <= dist[0]) return new Lookup(d, time[0], tanLaunch[0], tanFall[0], c[0], pen(0));
        if (d >= dist[n - 1]) {
            int k = n - 1;
            return new Lookup(dist[k], time[k], tanLaunch[k], tanFall[k], c[k], pen(k));
        }
        // Last row with dist[i] <= d: dist[lo] <= d < dist[hi].
        int lo = 0, hi = n - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (dist[mid] <= d) lo = mid;
            else hi = mid;
        }
        double w = (d - dist[lo]) / (dist[hi] - dist[lo]);
        return new Lookup(d,
            time[lo] + (time[hi] - time[lo]) * w,
            tanLaunch[lo] + (tanLaunch[hi] - tanLaunch[lo]) * w,
            tanFall[lo] + (tanFall[hi] - tanFall[lo]) * w,
            c[lo] + (c[hi] - c[lo]) * w,
            pen == null ? 0.0 : pen[lo] + (pen[hi] - pen[lo]) * w);
    }

    /**
     * One interpolated row.
     *
     * @param distance  horizontal length of the trajectory, m (the looked-up distance, capped at the max range)
     * @param time      flight time, game seconds
     * @param tanLaunch tan of the launch (elevation) angle
     * @param tanFall   tan of the fall angle (below the horizontal at the landing point), &gt; 0
     * @param c         quartic coefficient of the height, m
     * @param pen       AP impact penetration at normal incidence, mm (0 for HE)
     */
    public record Lookup(double distance, double time, double tanLaunch, double tanFall, double c, double pen) {

        /**
         * Height of the shell above the water after the fraction s (0..1) of the horizontal distance:
         * h(s) = D s (1-s) [(1-s) tan a + s tan b] + c s^2 (1-s)^2, evaluated as
         * u = 1 - s; w = s * u; h = D * w * (u * tanLaunch + s * tanFall) + c * w * w (left to right).
         */
        public double height(double s) {
            double u = 1.0 - s;
            double w = s * u;
            return distance * w * (u * tanLaunch + s * tanFall) + c * w * w;
        }
    }
}
