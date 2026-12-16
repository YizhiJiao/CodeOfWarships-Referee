package cow.sim;

/**
 * Fixed-precision rounding and printing. Every value sent to the players is first rounded with
 * {@link #round} and then printed with {@link #fmt} using the same number of decimals, so the double a
 * player parses is exactly the double the referee keeps.
 *
 * <p>The rounding rule is written out as floor(v * s + 0.5) / s. Every language computes it identically (one IEEE multiply, one
 * add, floor, one divide), unlike the built-in round functions: Java's Math.round, C++ std::round and
 * Python's round() all differ from each other on ties or on 0.49999999999999994. floor(k) is an integer
 * and k / s is correctly rounded, so the result equals the double parsed from the printed decimal "k/s".
 *
 * <p>Known asymmetry: an exact tie rounds up (towards +infinity) for both signs, so a quantity that changes
 * sign under the y = x mirror (drift v, yaw rate r, rudder) can round differently for the two
 * mirrored players. That needs v * s to land exactly on k + 0.5 in binary, which a 300-turn mirrored
 * random game never hit; if an exact mirror guarantee is ever needed, use sign(v) * floor(|v| * s + 0.5) / s.
 */
public final class Num {
    /**
     * Decimals of the end-of-turn rounding: position 0.01 m, heading
     * components 1e-6, speed u and drift v 0.001 m/s, yaw rate 1e-6 rad/s, rudder 1e-6 of full rudder,
     * engine power 1e-6 m/s^2.
     */
    public static final int POS = 2, HEADING = 6, SPEED = 3, YAW_RATE = 6, RUDDER = 6, POWER = 6;
    /** Hit points, 0.01; fire and flood accumulators, 1e-6; times in seconds, 0.1. */
    public static final int HP = 2, ACCUMULATOR = 6, SECONDS = 1;

    private static final double[] POW10 = {1, 10, 100, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9};

    static {
        // The decimals above must match the rounding scales of ShipData.
        if (POW10[POS] != ShipData.ROUND_POSITION || POW10[HEADING] != ShipData.ROUND_HEADING
            || POW10[SPEED] != ShipData.ROUND_SPEED || POW10[YAW_RATE] != ShipData.ROUND_YAW_RATE
            || POW10[RUDDER] != ShipData.ROUND_RUDDER || POW10[POWER] != ShipData.ROUND_POWER)
            throw new IllegalStateException("Num decimals do not match the rounding in ShipData");
    }

    private Num() {
    }

    // Keep half-centimetre offsets symmetric even on a north/south course.
    public static double offset(double base, double delta) {
        return round(base + Math.copySign(round(Math.abs(delta), POS), delta), POS);
    }

    /** floor(v * s + 0.5) / s with s = 10^decimals (ties round up, towards +infinity). */
    public static double round(double v, int decimals) {
        double s = POW10[decimals];
        return Math.floor(v * s + 0.5) / s;
    }

    /** Print v (already rounded to this many decimals) without exponent, without "-0" and without locale effects. */
    public static String fmt(double v, int decimals) {
        long n = (long) Math.floor(v * POW10[decimals] + 0.5);
        if (decimals == 0) return Long.toString(n);
        StringBuilder sb = new StringBuilder();
        if (n < 0) {
            sb.append('-');
            n = -n;
        }
        String digits = Long.toString(n);
        int pad = decimals + 1 - digits.length();
        for (int i = 0; i < pad; i++) sb.append('0');
        sb.append(digits);
        sb.insert(sb.length() - decimals, '.');
        return sb.toString();
    }
}
