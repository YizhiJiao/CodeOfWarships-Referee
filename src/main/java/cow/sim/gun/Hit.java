package cow.sim.gun;

/** Result of {@link HitTest#intersect}: the first body a shell ray touches. Mutable to avoid allocation. */
public final class Hit {
    public static final int HULL = 0, SUPERSTRUCTURE = 1;

    /** False when the ray reaches the water without touching the ship. */
    public boolean hit;
    /** {@link #HULL} or {@link #SUPERSTRUCTURE}. */
    public int body;
    /** True for a hit on the top (deck or superstructure roof), false for a side hit. */
    public boolean top;
    /**
     * Horizontal distance back along the trajectory from the water point W to the hit point (m, &gt;= 0). Larger
     * means earlier: between ships the largest s is hit first.
     */
    public double s;
    /** Hit point in the ship frame: x along the keel from the center (positive to the bow), y to starboard. */
    public double x, y;
    /** Hit height above the waterline, m. */
    public double z;
    /** Hit point in the world: wx - s * fx, wy - s * fy. */
    public double worldX, worldY;
    /** Square of the cosine of the incidence angle (between the shell direction and the surface normal). */
    public double cos2;

    public void copyFrom(Hit o) {
        hit = o.hit;
        body = o.body;
        top = o.top;
        s = o.s;
        x = o.x;
        y = o.y;
        z = o.z;
        worldX = o.worldX;
        worldY = o.worldY;
        cos2 = o.cos2;
    }
}
