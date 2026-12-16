package cow.sim.gun;

/**
 * Static data of one mount: a main turret ('G') or a torpedo launcher ('T'), one line of gun_ships.txt.
 *
 * <p>Ship frame: x forward along the keel, y to starboard; angles are positive clockwise on screen (from the bow
 * towards starboard), like the heading and the rudder. All mounts are on the centre line at x = forward.
 *
 * <ul>
 * <li>rest: +1 if the mount rests towards the bow (yawDeg 0), -1 towards the stern (yawDeg 180). The rest
 *     direction in the ship frame is (rest, 0); arcs and dead zones are relative to it.
 * <li>arc (horizSector, symmetric +-L): arcCos = cos L, arcSin = sin L. A unit direction (tx, ty) is inside the
 *     arc when tx * rest &gt;= arcCos. The limit vectors are (rest * arcCos, rest * arcSin) at +L and
 *     (rest * arcCos, -rest * arcSin) at -L. arcCos = -1 means the full circle (horizSector [0, 0]): no limit.
 * <li>step: stepQ = tan(rate * 0.1 s / 2), the Cayley parameter of one 0.1 s traverse step;
 *     den = 1 + q * q, stepCos = (1 - q * q) / den, stepSin = (q + q) / den.
 * <li>dead zones (fire forbidden, traverse allowed): with p = tx * rest, a front zone [-D, D] (deadBack false,
 *     deadCos = cos D) forbids p &gt; cos D; a back zone [E, -E] through the stern side of the rest direction
 *     (deadBack true, deadCos = cos E) forbids p &lt; cos E.
 * </ul>
 */
public final class MountSpec {
    public final char kind;
    public final double forward;
    public final double rest;
    public final int barrels;
    public final double arcCos, arcSin;
    public final double stepQ, stepCos, stepSin;
    private final boolean[] deadBack;
    private final double[] deadCos;

    public MountSpec(char kind, double forward, double rest, int barrels, double arcCos, double arcSin, double stepQ,
                     boolean[] deadBack, double[] deadCos) {
        if (kind != 'G' && kind != 'T') throw new IllegalArgumentException("mount kind " + kind);
        if (rest != 1.0 && rest != -1.0) throw new IllegalArgumentException("mount rest must be +1 or -1");
        if (deadBack.length != deadCos.length) throw new IllegalArgumentException("dead zone arrays");
        if (!(stepQ > 0.0)) throw new IllegalArgumentException("step must be > 0");
        this.kind = kind;
        this.forward = forward;
        this.rest = rest;
        this.barrels = barrels;
        this.arcCos = arcCos;
        this.arcSin = arcSin;
        this.stepQ = stepQ;
        double qq = stepQ * stepQ, den = 1.0 + qq;
        this.stepCos = (1.0 - qq) / den;
        this.stepSin = (stepQ + stepQ) / den;
        this.deadBack = deadBack.clone();
        this.deadCos = deadCos.clone();
    }

    /** True when the mount traverses the full circle (no arc limit). */
    public boolean fullCircle() {
        return arcCos == -1.0;
    }

    public int deadZones() {
        return deadBack.length;
    }

    public boolean deadBack(int k) {
        return deadBack[k];
    }

    public double deadCos(int k) {
        return deadCos[k];
    }

    /** Unit direction (tx, ty) in the ship frame inside the traverse arc. */
    public boolean inArc(double tx, double ty) {
        return fullCircle() || tx * rest >= arcCos;
    }

    /** Unit direction (tx, ty) in the ship frame inside a dead zone (firing forbidden). */
    public boolean inDeadZone(double tx, double ty) {
        double p = tx * rest;
        for (int k = 0; k < deadBack.length; k++) {
            if (deadBack[k] ? p < deadCos[k] : p > deadCos[k]) return true;
        }
        return false;
    }
}
