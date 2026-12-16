package cow.sim;

/**
 * One torpedo in the water. A launcher fires a fan of five at the start of a turn (t = 0); each
 * runs straight at constant speed and is resolved on its own ({@link Game}).
 *
 * <p>State, exactly as printed to the players: position (x, y), rounded to 0.01 m at the end
 * of every turn; direction (dx, dy), the world direction of its tube rounded to 1e-6 once at launch (not renormalised);
 * age, the sub-steps run since launch. Motion in every sub-step: x = x + dx * step, y = y + dy * step, age = age + 1,
 * with step = speed * dt ({@link StaticData#torpedoStep}).
 */
public final class Torpedo {
    /** Launch order in the game (0, 1, 2, ...): torpedoes are moved and resolved in this order. */
    public final int id;
    /** Owner, launching ship, launcher index and tube 0..4 (tube 2 is the middle one). */
    public final int owner, shipId, launcher, tube;
    /** Turns already played when it was launched. */
    public final int launchTurn;
    /** Launch point (the launcher position rounded to 0.01 m) and the fixed direction (1e-6). */
    public final double x0, y0, dx, dy;
    public double x, y;
    public int age;
    /**
     * League 3+: the opponent has seen it: after a move it came within the torpedo's detection range
     * (1.4 km) of an opposing ship afloat, or within the hydroacoustic torpedo range (3.5 km) of one whose hydroacoustic
     * search was active. Once spotted it stays visible to the opponent until it leaves the water ({@link Game}).
     */
    public boolean spotted;

    Torpedo(int id, Ship shooter, int launcher, int tube, int launchTurn, double x0, double y0, double dx, double dy) {
        this.id = id;
        this.owner = shooter.owner;
        this.shipId = shooter.id;
        this.launcher = launcher;
        this.tube = tube;
        this.launchTurn = launchTurn;
        this.x0 = x0;
        this.y0 = y0;
        this.dx = dx;
        this.dy = dy;
        this.x = x0;
        this.y = y0;
    }

    @Override
    public String toString() {
        return "torpedo#" + id + "(p" + owner + " ship " + shipId + " L" + launcher + " tube " + tube + " " + x + "," + y
            + " age " + age + ")";
    }
}
