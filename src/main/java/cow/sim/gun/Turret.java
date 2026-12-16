package cow.sim.gun;

import cow.sim.Num;

/**
 * Traverse state of one mount (main turret or torpedo launcher). Only + - * / and sqrt.
 *
 * <p>The direction (dx, dy) is a unit vector in the ship frame (x forward along the keel, y to starboard), so the
 * mount turns with the ship. It starts at the rest direction (rest, 0).
 *
 * <p>Integrator calls, per turn:
 * <ol>
 * <li>{@link #beginTurn()} with the other start-of-turn normalisations (n = sqrt(dx dx + dy dy); dx = dx / n;
 *     dy = dy / n), before any fire order;
 * <li>at t = 0, for a fire order: {@link #fire} with the ship pose at the start of the turn (it tests
 *     {@link #canFire} and snaps the mount to the bearing of the fire point);
 * <li>in every one of the 30 sub-steps, after the ship's motion of that sub-step: {@link #track} with the
 *     aim point of this turn and the ship pose after the motion;
 * <li>{@link #endTurn()} with the end-of-turn rounding: dx, dy rounded to 1e-6 with
 *     {@link Num#round} (like the heading). The rounded values are what the players read.
 * </ol>
 *
 * <p>Bearing of an aim point (ax, ay) from a ship at (x, y) with heading (hx, hy): mount position
 * mx = x + forward * hx, my = y + forward * hy; ex = ax - mx, ey = ay - my; lx = ex * hx + ey * hy,
 * ly = ey * hx - ex * hy; n = sqrt(lx * lx + ly * ly); bearing (lx / n, ly / n). No bearing if n = 0.
 *
 * <p>One tracking step towards the bearing (tx, ty):
 * <ol>
 * <li>Limited arc and the bearing outside it (tx * rest &lt; arcCos): with s = ty * rest, the target becomes the
 *     limit vector on that side: s &gt; 0 gives (rest * arcCos, rest * arcSin), s &lt; 0 gives
 *     (rest * arcCos, -(rest * arcSin)); s = 0 (exactly opposite the rest direction): no move this step (a
 *     mirror-symmetric tie).
 * <li>Snap: if dx * tx + dy * ty &gt;= stepCos, the mount takes (tx, ty) exactly.
 * <li>Otherwise rotate one step: sense +1 (clockwise) or -1. Full circle: sense = sign(dx * ty - dy * tx), no
 *     move if it is 0 (target exactly opposite). Limited arc: the way round that stays inside the arc, i.e. the
 *     sign of P(t) - P(d) with the pseudo-angle P(x, y) = (s &gt; 0 ? 1 - p : s &lt; 0 ? p - 1 : 0), p = x * rest,
 *     s = y * rest (monotonic in the angle from the rest direction on (-180, 180) degrees); no move if equal.
 *     Then k = sense * stepSin; dx' = stepCos * dx - k * dy; dy' = stepCos * dy + k * dx.
 * </ol>
 * The arc gap is at least 58 degrees and a step at most 2.5 degrees, so a snap never jumps across the gap.
 *
 * <p>Fire test at t = 0 ({@link #canFire}): a bearing exists, it is inside the arc, not in a dead zone, and
 * dx * tx + dy * ty &gt;= stepCos (within one 0.1 s traverse step of the current direction). Loading, ammo and
 * league locks are the integrator's checks.
 *
 * <p>Mirror symmetry: under the map mirror y = x every ship-frame y (ly, ty, dy, s, the cross product) changes
 * sign exactly and every x is unchanged, so a mirrored mount follows the mirrored path bit for bit (the
 * tie cases above do not move, which is mirror-symmetric).
 */
public final class Turret {
    public final MountSpec spec;
    /** Direction in the ship frame (unit after {@link #beginTurn}). */
    public double dx, dy;
    /** Scratch: last bearing computed by {@link #bearing}. */
    private double bx, by;

    public Turret(MountSpec spec) {
        this.spec = spec;
        this.dx = spec.rest;
        this.dy = 0.0;
    }

    /** Start of turn: n = sqrt(dx dx + dy dy); dx = dx / n; dy = dy / n. */
    public void beginTurn() {
        double n = Math.sqrt(dx * dx + dy * dy);
        dx = dx / n;
        dy = dy / n;
    }

    /** End of turn: round the direction to 1e-6 (the precision the players read). */
    public void endTurn() {
        dx = Num.round(dx, Num.HEADING);
        dy = Num.round(dy, Num.HEADING);
    }

    /** Mount position in the world for a ship at (x, y) with heading (hx, hy): x + forward * hx. */
    public double worldX(double x, double hx) {
        return x + spec.forward * hx;
    }

    /** Mount position in the world: y + forward * hy. */
    public double worldY(double y, double hy) {
        return y + spec.forward * hy;
    }

    /** World direction of the mount: dx * hx - dy * hy. */
    public double worldDirX(double hx, double hy) {
        return dx * hx - dy * hy;
    }

    /** World direction of the mount: dx * hy + dy * hx. */
    public double worldDirY(double hx, double hy) {
        return dx * hy + dy * hx;
    }

    /**
     * Unit bearing of the aim point in the ship frame (class comment). Returns false if the aim point is exactly
     * at the mount. The result is readable with {@link #bearingX()} and {@link #bearingY()}.
     */
    public boolean bearing(double aimX, double aimY, double x, double y, double hx, double hy) {
        double mx = x + spec.forward * hx, my = y + spec.forward * hy;
        double ex = aimX - mx, ey = aimY - my;
        double lx = ex * hx + ey * hy, ly = ey * hx - ex * hy;
        double n = Math.sqrt(lx * lx + ly * ly);
        if (n == 0.0) return false;
        bx = lx / n;
        by = ly / n;
        return true;
    }

    public double bearingX() {
        return bx;
    }

    public double bearingY() {
        return by;
    }

    /** One 0.1 s sub-step of traverse towards the aim point (class comment). */
    public void track(double aimX, double aimY, double x, double y, double hx, double hy) {
        if (!bearing(aimX, aimY, x, y, hx, hy)) return;
        stepTowards(bx, by);
    }

    /** One traverse step towards the unit ship-frame direction (tx, ty) (class comment, steps 1-3). */
    public void stepTowards(double tx, double ty) {
        final double rest = spec.rest;
        boolean full = spec.fullCircle();
        if (!full && tx * rest < spec.arcCos) {
            double s = ty * rest;
            if (s > 0.0) {
                tx = rest * spec.arcCos;
                ty = rest * spec.arcSin;
            } else if (s < 0.0) {
                tx = rest * spec.arcCos;
                ty = -(rest * spec.arcSin);
            } else return;
        }
        if (dx * tx + dy * ty >= spec.stepCos) {
            dx = tx;
            dy = ty;
            return;
        }
        double sense;
        if (full) {
            double cr = dx * ty - dy * tx;
            if (cr > 0.0) sense = 1.0;
            else if (cr < 0.0) sense = -1.0;
            else return;
        } else {
            double pc = pseudoAngle(dx, dy, rest), pt = pseudoAngle(tx, ty, rest);
            if (pt > pc) sense = 1.0;
            else if (pt < pc) sense = -1.0;
            else return;
        }
        double k = sense * spec.stepSin;
        double nx = spec.stepCos * dx - k * dy;
        double ny = spec.stepCos * dy + k * dx;
        dx = nx;
        dy = ny;
    }

    /** P(x, y) of the class comment: monotonic in the angle from the rest direction, on (-180, 180) degrees. */
    static double pseudoAngle(double x, double y, double rest) {
        double p = x * rest, s = y * rest;
        if (s > 0.0) return 1.0 - p;
        if (s < 0.0) return p - 1.0;
        return 0.0;
    }

    /**
     * Fire test at t = 0: bearing exists, inside the arc, outside every dead zone, and within one traverse
     * step of the current direction. Does not change the state.
     */
    public boolean canFire(double aimX, double aimY, double x, double y, double hx, double hy) {
        if (!bearing(aimX, aimY, x, y, hx, hy)) return false;
        if (!spec.inArc(bx, by) || spec.inDeadZone(bx, by)) return false;
        return dx * bx + dy * by >= spec.stepCos;
    }

    /** {@link #canFire}; if true the mount snaps to the bearing of the fire point. */
    public boolean fire(double aimX, double aimY, double x, double y, double hx, double hy) {
        if (!canFire(aimX, aimY, x, y, hx, hy)) return false;
        dx = bx;
        dy = by;
        return true;
    }
}
