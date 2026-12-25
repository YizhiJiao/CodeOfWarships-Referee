package cow.sim;

/**
 * The three ship classes of every fleet. All numbers come from the generated {@link ShipData}
 * (distances in display meters).
 */
public enum ShipType {
    BB(ShipData.BB_HP, ShipData.BB_LENGTH, ShipData.BB_BEAM, ShipData.BB_HULL_A, ShipData.BB_HULL_B,
        ShipData.BB_DECK_HEIGHT, ShipData.BB_FINDER_HEIGHT, ShipData.BB_GUN_RANGE,
        ShipData.BB_GUN_RELOAD_TURNS, ShipData.BB_MOTION),
    CA(ShipData.CA_HP, ShipData.CA_LENGTH, ShipData.CA_BEAM, ShipData.CA_HULL_A,
        ShipData.CA_HULL_B, ShipData.CA_DECK_HEIGHT, ShipData.CA_FINDER_HEIGHT,
        ShipData.CA_GUN_RANGE, ShipData.CA_GUN_RELOAD_TURNS, ShipData.CA_MOTION),
    DD(ShipData.DD_HP, ShipData.DD_LENGTH, ShipData.DD_BEAM, ShipData.DD_HULL_A,
        ShipData.DD_HULL_B, ShipData.DD_DECK_HEIGHT, ShipData.DD_FINDER_HEIGHT,
        ShipData.DD_GUN_RANGE, ShipData.DD_GUN_RELOAD_TURNS, ShipData.DD_MOTION);

    /** Hit points. */
    public final int hp;
    /** Hull length and beam, meters. */
    public final double length, beam;
    /** Semi-axes of the hull ellipse (length / 2, beam / 2), meters. */
    public final double hullA, hullB;
    /** Hull top (deckHeight) and superstructure top (finderHeight) above the waterline, meters. */
    public final double deckHeight, finderHeight;
    /** Main battery maximum range, meters. */
    public final double gunRange;
    /** Main battery reload in turns. */
    public final int gunReloadTurns;
    /** Motion-model constants. */
    public final MotionParams motion;
    /** hullA^2 and hullB^2, used by the hull extents (same double as hullA * hullA). */
    final double hullA2, hullB2;

    ShipType(int hp, double length, double beam, double hullA, double hullB, double deckHeight, double finderHeight,
             double gunRange, int gunReloadTurns, MotionParams motion) {
        this.hp = hp;
        this.length = length;
        this.beam = beam;
        this.hullA = hullA;
        this.hullB = hullB;
        this.deckHeight = deckHeight;
        this.finderHeight = finderHeight;
        this.gunRange = gunRange;
        this.gunReloadTurns = gunReloadTurns;
        this.motion = motion;
        this.hullA2 = hullA * hullA;
        this.hullB2 = hullB * hullB;
    }

    /** Full-speed gear speed, m/s. */
    public double topSpeed() {
        return motion.gearSpeed(Ship.MAX_GEAR);
    }

    /** Fleet order: index i of a player's fleet is always this type. */
    public static final ShipType[] FLEET = {BB, CA, DD};
}
