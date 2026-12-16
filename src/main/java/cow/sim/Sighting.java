package cow.sim;

/**
 * What the enemy knows of a ship: the ship's printed state at the end of the last turn at which
 * the enemy saw it. It starts as the starting state (turn 0: the spawns are public, the mirror image of one's own)
 * and is overwritten at the end of every turn at which the enemy sees the ship ({@link Game}). While the ship is
 * hidden its enemy line repeats these values with visible = 0: position, heading, speeds,
 * rudder, power, hit points, capture progress and the fire and flood timers, all as they were printed then.
 */
public final class Sighting {
    public double x, y, hx, hy, u, v, r, rudder, power, hp;
    public int capture;
    public final int[] fireTicks = new int[Ship.FIRE_NODES], floodTicks = new int[Ship.FLOOD_NODES];
    /** Turns played when the values were recorded (0: the starting state). */
    public int turn;

    /** Copy the ship's current (end-of-turn, rounded) state. */
    void record(Ship s, int capture, int turn) {
        x = s.x;
        y = s.y;
        hx = s.hx;
        hy = s.hy;
        u = s.u;
        v = s.v;
        r = s.r;
        rudder = s.rudder;
        power = s.power;
        hp = s.hp;
        this.capture = capture;
        System.arraycopy(s.fireTicks, 0, fireTicks, 0, fireTicks.length);
        System.arraycopy(s.floodTicks, 0, floodTicks, 0, floodTicks.length);
        this.turn = turn;
    }
}
