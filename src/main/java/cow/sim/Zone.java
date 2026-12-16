package cow.sim;

/** A circular capture zone. Coordinates and radius are whole metres. */
public final class Zone {
    public static final int NEUTRAL = -1;

    public final int id;
    public final int x, y, radius;
    /** Owning player, or NEUTRAL. */
    public int owner = NEUTRAL;
    /** Capture progress of each ship (by ship id) towards taking this zone. */
    public final int[] contribution;
    /** True on the turn the zone changed hands (no income that turn). */
    public boolean capturedThisTurn;
    /**
     * Per ship id: the ship's centre was outside this zone after at least one sub-step of the current turn.
     * Leaving clears the ship's capture progress even if it is back inside at the end of the turn.
     */
    public final boolean[] leftThisTurn;

    public Zone(int id, int x, int y, int radius, int shipCount) {
        this.id = id;
        this.x = x;
        this.y = y;
        this.radius = radius;
        this.contribution = new int[shipCount];
        this.leftThisTurn = new boolean[shipCount];
    }

    public boolean contains(Ship s) {
        double dx = s.x - x, dy = s.y - y;
        return dx * dx + dy * dy <= (double) radius * radius;
    }

    /** Sum of the contributions of one player's ships. */
    public int progress(Ship[] ships, int player) {
        int sum = 0;
        for (Ship s : ships) if (s.owner == player) sum += contribution[s.id];
        return sum;
    }

    public String letter() {
        return String.valueOf((char) ('A' + id));
    }
}
