package cow.sim.gun;

/**
 * One salvo: the shells of one turret fired at t = 0 of a turn at one fire point.
 * Created at the fire instant ({@link #Salvo}); resolved at the landing instant ({@link #resolve}) against the
 * target ships' poses at that instant. Only + - * / and sqrt.
 *
 * <p><b>Fire</b> (constructor), from the gun position O (the mount's world position at t = 0, rounded to 0.01 m
 * by {@link GunShip#fire}) and the fire point P:
 * <pre>
 *   ex = Px - Ox;  ey = Py - Oy;  dist = sqrt(ex * ex + ey * ey)       (dist &gt; 0 required)
 *   fx = ex / dist;  fy = ey / dist                                     direction of flight
 *   dist &lt;= maxRange: range = dist, centre C = P
 *   dist &gt;  maxRange: range = maxRange, Cx = Ox + fx * maxRange, Cy = Oy + fy * maxRange
 *   row = table.lookup(range)                       flight time, tan(launch), tan(fall) T, c, AP penetration
 *   H = dispersion.horizontal(range);  V = dispersion.vertical(range)
 *   vWater = V * (sqrt(1 + T * T) / T)              V / sin(fall): the vertical axis seen on the water
 * </pre>
 * The shells land at t = row.time (seconds after the start of the turn; may fall inside a later turn).
 *
 * <p><b>Samples</b>: sample i (u, v) is the ray through
 * C + u H e_u + v V e_v, with e_u = (-fy, fx, 0) the horizontal axis to the right of the line of fire and e_v the
 * upward axis of the plane perpendicular to the trajectory, travelling along (fx, fy, -T). It reaches the water at
 * <pre>
 *   du = u * H;  dv = v * vWater
 *   Wx = Cx - du * fy + dv * fx;   Wy = Cy + du * fx + dv * fy      (left to right)
 * </pre>
 * and is tested with {@link HitTest} from W along (fx, fy) with slope T.
 *
 * <p><b>Resolve</b>, per sample i = 0..255: every target is tested; the one with the largest s is hit (equal s:
 * the lower target index). The end point is the hit point (worldX, worldY, z) or W with z = 0. If a
 * {@link Blocker} says the trajectory to that end point is stopped, the sample is {@link Kind#BLOCKED}. Otherwise
 * a hit is evaluated with {@link Damage#evaluate} (penetration {@link ShellSpec#penetration}, slope T).
 *
 * <p><b>Sums</b> (mirror-exact order): for each target j, acc = 0; for p = 0..127: acc = acc + (k(2p) + k(2p+1)),
 * with k(i) the coefficient of sample i if it hit target j, else 0. Samples 2p and 2p+1 are each other's
 * u-mirror, and a + b = b + a exactly, so a mirrored salvo gives the same sums bit for bit.
 * <pre>
 *   damage_j  = (alphaDamage * barrels) * (acc / 256)
 *   citadel_j = (alphaDamage * barrels) * (accCit / 256)  (accCit: the same pair sum over the CITADEL samples only)
 *   fire_j    = fireChance * fireCoef_j * (barrels * n_j) / 256   (left to right; n_j = HE samples on j with damage)
 * </pre>
 * citadel_j is the part of damage_j the repair party restores at the citadel rate.
 * Both are added to the ship unrounded; fire_j goes to the fire accumulator.
 */
public final class Salvo {
    public static final int SAMPLES = Dispersion.SAMPLES;

    public final ShellSpec shell;
    public final Dispersion dispersion;
    public final int barrels;
    /** Gun position (mount world position at the fire instant) and the ordered fire point. */
    public final double originX, originY, aimX, aimY;
    /** Unit horizontal direction of flight. */
    public final double fx, fy;
    /** Horizontal distance from the gun to the landing centre (capped at the max range). */
    public final double range;
    /** Landing centre: the fire point, or the max range on its bearing. */
    public final double centreX, centreY;
    /** Interpolated ballistic row at {@link #range}. */
    public final BallisticTable.Lookup lookup;
    /** Dispersion semi-axes H, V and V / sin(fall), m. */
    public final double h, v, vWater;

    /**
     * Fire a salvo (class comment).
     *
     * @throws IllegalArgumentException if the fire point is exactly the gun position (no direction)
     */
    public Salvo(ShellSpec shell, Dispersion dispersion, int barrels, double originX, double originY,
                 double aimX, double aimY) {
        this.shell = shell;
        this.dispersion = dispersion;
        this.barrels = barrels;
        this.originX = originX;
        this.originY = originY;
        this.aimX = aimX;
        this.aimY = aimY;
        double ex = aimX - originX, ey = aimY - originY;
        double dist = Math.sqrt(ex * ex + ey * ey);
        if (!(dist > 0.0)) throw new IllegalArgumentException("fire point at the gun");
        fx = ex / dist;
        fy = ey / dist;
        double max = shell.table().maxRange();
        if (dist <= max) {
            range = dist;
            centreX = aimX;
            centreY = aimY;
        } else {
            range = max;
            centreX = originX + fx * max;
            centreY = originY + fy * max;
        }
        lookup = shell.table().lookup(range);
        h = dispersion.horizontal(range);
        v = dispersion.vertical(range);
        double t = lookup.tanFall();
        vWater = v * (Math.sqrt(1.0 + t * t) / t);
    }

    /** Flight time, game seconds after the fire instant. */
    public double flightTime() {
        return lookup.time();
    }

    /** Penetration used by the damage rules, mm. */
    public double penetration() {
        return shell.penetration(lookup);
    }

    /** Water point of sample i, x. */
    public double waterX(int i) {
        double du = dispersion.u(i) * h, dv = dispersion.v(i) * vWater;
        return centreX - du * fy + dv * fx;
    }

    /** Water point of sample i, y. */
    public double waterY(int i) {
        double du = dispersion.u(i) * h, dv = dispersion.v(i) * vWater;
        return centreY + du * fx + dv * fy;
    }

    /**
     * Resolve the salvo at its landing instant (class comment).
     *
     * @param targets ships that can be hit, with their poses at the landing instant (enemies only)
     * @param blocker obstacle test, or null
     */
    public SalvoResult resolve(TargetPose[] targets, Blocker blocker) {
        int nt = targets.length;
        SalvoResult res = new SalvoResult(nt);
        HitTest ht = new HitTest();
        Hit tmp = new Hit(), best = new Hit();
        Damage.Outcome o = new Damage.Outcome();
        double tanFall = lookup.tanFall(), pen = penetration();
        // Per-sample weight for the expected counts: weight of the main kind, and of RICOCHET (partial ricochet).
        double[] wMain = new double[SAMPLES], wRic = new double[SAMPLES];
        for (int i = 0; i < SAMPLES; i++) {
            double wx = waterX(i), wy = waterY(i);
            int bestJ = -1;
            for (int j = 0; j < nt; j++) {
                TargetPose tp = targets[j];
                if (ht.intersect(wx, wy, fx, fy, tanFall, tp.x(), tp.y(), tp.hx(), tp.hy(), tp.spec(), tmp)
                    && (bestJ < 0 || tmp.s > best.s)) {
                    best.copyFrom(tmp);
                    bestJ = j;
                }
            }
            double ex, ey, ez;
            if (bestJ >= 0) {
                ex = best.worldX;
                ey = best.worldY;
                ez = best.z;
            } else {
                ex = wx;
                ey = wy;
                ez = 0.0;
            }
            res.endX[i] = ex;
            res.endY[i] = ey;
            res.endZ[i] = ez;
            if (blocker != null && blocker.blocked(this, i, ex, ey, ez)) {
                res.sampleTarget[i] = -1;
                res.sampleKind[i] = Kind.BLOCKED;
                res.sampleNonRicochet[i] = 1.0;
                wMain[i] = 1.0;
                continue;
            }
            if (bestJ < 0) {
                res.sampleTarget[i] = -1;
                res.sampleKind[i] = Kind.SPLASH;
                res.sampleNonRicochet[i] = 1.0;
                wMain[i] = 1.0;
                continue;
            }
            Damage.evaluate(shell, pen, tanFall, targets[bestJ].spec(), best, o);
            res.sampleTarget[i] = bestJ;
            res.sampleKind[i] = o.kind;
            res.sampleCoef[i] = o.coef;
            res.sampleNonRicochet[i] = o.nonRicochet;
            res.sampleFire[i] = o.fire;
            if (o.kind == Kind.RICOCHET) {
                wMain[i] = 1.0;
            } else {
                wMain[i] = o.nonRicochet;
                wRic[i] = 1.0 - o.nonRicochet;
            }
            res.hitSamples[bestJ]++;
            if (o.fire) res.fireSamples[bestJ]++;
        }

        // Sums in mirror-exact pair order (class comment).
        int nk = Kind.values().length, ric = Kind.RICOCHET.ordinal();
        double[] acc = new double[nt], accCit = new double[nt];
        double[][] cnt = new double[nt][nk];
        double splash = 0.0, blocked = 0.0;
        for (int p = 0; p < SAMPLES / 2; p++) {
            int i0 = 2 * p, i1 = i0 + 1;
            int t0 = res.sampleTarget[i0], t1 = res.sampleTarget[i1];
            for (int j = 0; j < nt; j++) {
                double k0 = t0 == j ? res.sampleCoef[i0] : 0.0, k1 = t1 == j ? res.sampleCoef[i1] : 0.0;
                acc[j] = acc[j] + (k0 + k1);
                double c0 = t0 == j && res.sampleKind[i0] == Kind.CITADEL ? res.sampleCoef[i0] : 0.0;
                double c1 = t1 == j && res.sampleKind[i1] == Kind.CITADEL ? res.sampleCoef[i1] : 0.0;
                accCit[j] = accCit[j] + (c0 + c1);
                for (int k = 0; k < nk; k++) {
                    double a = 0.0, b = 0.0;
                    if (t0 == j) a = weight(res.sampleKind[i0], k, ric, wMain[i0], wRic[i0]);
                    if (t1 == j) b = weight(res.sampleKind[i1], k, ric, wMain[i1], wRic[i1]);
                    cnt[j][k] = cnt[j][k] + (a + b);
                }
            }
            splash = splash + ((res.sampleKind[i0] == Kind.SPLASH ? 1.0 : 0.0) + (res.sampleKind[i1] == Kind.SPLASH ? 1.0 : 0.0));
            blocked = blocked + ((res.sampleKind[i0] == Kind.BLOCKED ? 1.0 : 0.0) + (res.sampleKind[i1] == Kind.BLOCKED ? 1.0 : 0.0));
        }
        double nominal = shell.alphaDamage() * barrels;
        for (int j = 0; j < nt; j++) {
            res.damage[j] = nominal * (acc[j] / SAMPLES);
            res.citadel[j] = nominal * (accCit[j] / SAMPLES);
            res.fire[j] = shell.fireChance() * targets[j].spec().fireCoef() * (double) (barrels * res.fireSamples[j]) / SAMPLES;
            for (int k = 0; k < nk; k++) res.expected[j][k] = barrels * cnt[j][k] / SAMPLES;
        }
        res.splash = barrels * splash / SAMPLES;
        res.blocked = barrels * blocked / SAMPLES;
        return res;
    }

    private static double weight(Kind kind, int k, int ric, double wMain, double wRic) {
        if (kind.ordinal() == k) return wMain;
        if (k == ric) return wRic;
        return 0.0;
    }
}
