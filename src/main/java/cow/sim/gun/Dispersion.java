package cow.sim.gun;

/**
 * Dispersion of one ship's main battery: the official radius formulas and the fixed
 * 256-point sample table built from 32 base points.
 *
 * <p>Radii at horizontal distance d (display meters), evaluated exactly in this order:
 * <pre>
 *   H(d) = d * (idealRadius - minRadius) / idealDistance + 30 * minRadius          (d &gt;= taperDist)
 *   H(d) = H(taperDist) * d / taperDist                                            (d &lt;  taperDist)
 *   delimDist = delim * maxRange
 *   ratio(d) = radiusOnZero + (radiusOnDelim - radiusOnZero) * d / delimDist                         (d &lt;= delimDist)
 *   ratio(d) = radiusOnDelim + (radiusOnMax - radiusOnDelim) * (d - delimDist) / (maxRange - delimDist)  (delimDist &lt; d &lt; maxRange)
 *   ratio(d) = radiusOnMax                                                                           (d &gt;= maxRange)
 *   V(d) = H(d) * ratio(d)
 * </pre>
 * (binary operators left to right, parentheses as written). H is the horizontal semi-axis (across the line of
 * fire, in the water plane); V the vertical semi-axis, in the plane perpendicular to the trajectory.
 *
 * <p>Samples: for base point k = 0..31 with coordinates (c, d), samples 8k..8k+7 are
 * (c,d) (-c,d) (c,-d) (-c,-d) (d,c) (-d,c) (d,-c) (-d,-c), first coordinate u (horizontal, in units of H, positive
 * to the right of the line of fire), second v (vertical, in units of V, positive up). The set is closed under
 * u -&gt; -u, v -&gt; -v and u &lt;-&gt; v; samples 2j and 2j+1 are each other's u-mirror, which {@link Salvo} uses to
 * make the sums of a salvo mirror-exact.
 */
public final class Dispersion {
    public static final int BASE_POINTS = 32, SAMPLES = 256;

    public final String ship;
    public final double idealRadius, minRadius, idealDistance, taperDist;
    public final double radiusOnZero, radiusOnDelim, radiusOnMax, delim, maxRange;
    private final double[] baseC, baseD;
    private final double[] u = new double[SAMPLES], v = new double[SAMPLES];

    public Dispersion(String ship, double idealRadius, double minRadius, double idealDistance, double taperDist,
                      double radiusOnZero, double radiusOnDelim, double radiusOnMax, double delim, double maxRange,
                      double[] baseC, double[] baseD) {
        if (baseC.length != BASE_POINTS || baseD.length != BASE_POINTS)
            throw new IllegalArgumentException("dispersion " + ship + ": need " + BASE_POINTS + " base points");
        this.ship = ship;
        this.idealRadius = idealRadius;
        this.minRadius = minRadius;
        this.idealDistance = idealDistance;
        this.taperDist = taperDist;
        this.radiusOnZero = radiusOnZero;
        this.radiusOnDelim = radiusOnDelim;
        this.radiusOnMax = radiusOnMax;
        this.delim = delim;
        this.maxRange = maxRange;
        this.baseC = baseC.clone();
        this.baseD = baseD.clone();
        expand(this.baseC, this.baseD, u, v);
    }

    /** The 8-fold expansion of the class comment, into u[256] and v[256]. */
    public static void expand(double[] c, double[] d, double[] u, double[] v) {
        for (int k = 0; k < BASE_POINTS; k++) {
            double ck = c[k], dk = d[k];
            int i = 8 * k;
            u[i] = ck;      v[i] = dk;
            u[i + 1] = -ck; v[i + 1] = dk;
            u[i + 2] = ck;  v[i + 2] = -dk;
            u[i + 3] = -ck; v[i + 3] = -dk;
            u[i + 4] = dk;  v[i + 4] = ck;
            u[i + 5] = -dk; v[i + 5] = ck;
            u[i + 6] = dk;  v[i + 6] = -ck;
            u[i + 7] = -dk; v[i + 7] = -ck;
        }
    }

    /** Horizontal sample coordinate of sample i (units of H). */
    public double u(int i) {
        return u[i];
    }

    /** Vertical sample coordinate of sample i (units of V). */
    public double v(int i) {
        return v[i];
    }

    public double baseC(int k) {
        return baseC[k];
    }

    public double baseD(int k) {
        return baseD[k];
    }

    /** Horizontal semi-axis H(d), m. */
    public double horizontal(double d) {
        if (d >= taperDist) return d * (idealRadius - minRadius) / idealDistance + 30.0 * minRadius;
        double ht = taperDist * (idealRadius - minRadius) / idealDistance + 30.0 * minRadius;
        return ht * d / taperDist;
    }

    /** Vertical-to-horizontal ratio at distance d. */
    public double ratio(double d) {
        double delimDist = delim * maxRange;
        if (d <= delimDist) return radiusOnZero + (radiusOnDelim - radiusOnZero) * d / delimDist;
        if (d < maxRange) return radiusOnDelim + (radiusOnMax - radiusOnDelim) * (d - delimDist) / (maxRange - delimDist);
        return radiusOnMax;
    }

    /** Vertical semi-axis V(d) = H(d) * ratio(d), m. */
    public double vertical(double d) {
        return horizontal(d) * ratio(d);
    }
}
