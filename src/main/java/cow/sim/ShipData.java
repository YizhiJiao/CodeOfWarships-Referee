// Generated ship data. Keep these constants in sync with the referee resources.
package cow.sim;

/**
 * Ship constants compiled into the referee.
 * Display meters (1 BW = 30 m), seconds, m/s, m/s^2.
 * Each double literal is the shortest decimal that parses to the JSON value, so it is the same double.
 */
public final class ShipData {
    private ShipData() {
    }

    // Motion constants (world "display", version 2)
    public static final double DT = 0.1;
    public static final double HALF_DT = 0.05;
    public static final int SUBSTEPS = 30;
    public static final double RUDDER_MAX_DEG = 30.0;
    // End-of-turn rounding floor(v * s + 0.5) / s.
    public static final double ROUND_POSITION = 100.0;
    public static final double ROUND_HEADING = 1000000.0;
    public static final double ROUND_SPEED = 1000.0;
    public static final double ROUND_YAW_RATE = 1000000.0;
    public static final double ROUND_RUDDER = 1000000.0;
    public static final double ROUND_POWER = 1000000.0;

    // ---- iowa
    public static final int BB_HP = 79000; // game.hp
    public static final double BB_LENGTH = 524.2; // game.length
    public static final double BB_BEAM = 65.94; // game.beam
    public static final double BB_HULL_A = 262.1; // game.hullEllipse.a
    public static final double BB_HULL_B = 32.97; // game.hullEllipse.b
    public static final double BB_DECK_HEIGHT = 12.4; // game.deckHeight
    public static final double BB_FINDER_HEIGHT = 70.8; // game.finderHeight
    public static final double BB_GUN_RANGE = 23349.7; // game.artillery.maxRange
    public static final int BB_GUN_RELOAD_TURNS = 10; // game.artillery.reloadTurns
    public static final MotionParams BB_MOTION = new MotionParams(
        new double[] {-35.313, 0.0, 22.155, 44.309, 66.464, 88.618}, // gearSpeed
        0.000572721, // dragFwd
        0.000898933, // dragBack
        4.55236, // thrustFwd
        1.13809, // thrustBack
        0.0198028, // powerStepFwd
        0.00990139, // powerStepBack
        6.7135, // boostSpeedFwd
        6.7135, // boostSpeedBack
        11.3809, // boostThrustFwd
        2.84523, // boostThrustBack
        0.00147168, // swayDampSpeed
        0.1, // swayDampConst
        5.13871e-06, // rudderMoment
        0.00381534, // yawDampSpeed
        0.0389337, // yawDampConst
        0.0116622, // rudderStep
        0.0002, // swayStopStep
        1e-07); // yawStopStep

    // ---- des_moines
    public static final int CA_HP = 50600; // game.hp
    public static final double CA_LENGTH = 436.8; // game.length
    public static final double CA_BEAM = 46.0; // game.beam
    public static final double CA_HULL_A = 218.4; // game.hullEllipse.a
    public static final double CA_HULL_B = 23.0; // game.hullEllipse.b
    public static final double CA_DECK_HEIGHT = 14.0; // game.deckHeight
    public static final double CA_FINDER_HEIGHT = 48.0; // game.finderHeight
    public static final double CA_GUN_RANGE = 15830.0; // game.artillery.maxRange
    public static final int CA_GUN_RELOAD_TURNS = 2; // game.artillery.reloadTurns
    public static final MotionParams CA_MOTION = new MotionParams(
        new double[] {-35.313, 0.0, 22.155, 44.309, 66.464, 88.618}, // gearSpeed
        0.000714099, // dragFwd
        0.00149445, // dragBack
        5.67613, // thrustFwd
        1.89204, // thrustBack
        0.0370368, // powerStepFwd
        0.0246912, // powerStepBack
        6.7135, // boostSpeedFwd
        6.7135, // boostSpeedBack
        14.1903, // boostThrustFwd
        4.73011, // boostThrustBack
        0.00302964, // swayDampSpeed
        0.1, // swayDampConst
        7.11344e-06, // rudderMoment
        0.00457875, // yawDampSpeed
        0.046724, // yawDampConst
        0.023262, // rudderStep
        0.0002, // swayStopStep
        1e-07); // yawStopStep

    // ---- gearing
    public static final int DD_HP = 19400; // game.hp
    public static final double DD_LENGTH = 238.0; // game.length
    public static final double DD_BEAM = 24.6; // game.beam
    public static final double DD_HULL_A = 119.0; // game.hullEllipse.a
    public static final double DD_HULL_B = 12.3; // game.hullEllipse.b
    public static final double DD_DECK_HEIGHT = 11.2; // game.deckHeight
    public static final double DD_FINDER_HEIGHT = 20.0; // game.finderHeight
    public static final double DD_GUN_RANGE = 11120.0; // game.artillery.maxRange
    public static final int DD_GUN_RELOAD_TURNS = 1; // game.artillery.reloadTurns
    public static final MotionParams DD_MOTION = new MotionParams(
        new double[] {-37.327, 0.0, 24.169, 48.337, 72.506, 96.674}, // gearSpeed
        0.0010006, // dragFwd
        0.00334498, // dragBack
        9.45578, // thrustFwd
        4.72789, // thrustBack
        0.123398, // powerStepFwd
        0.123398, // powerStepBack
        6.7135, // boostSpeedFwd
        6.7135, // boostSpeedBack
        23.6394, // boostThrustFwd
        11.8197, // boostThrustBack
        0.00480635, // swayDampSpeed
        0.1, // swayDampConst
        1.53014e-05, // rudderMoment
        0.00840336, // yawDampSpeed
        0.0857523, // yawDampConst
        0.0614118, // rudderStep
        0.0002, // swayStopStep
        1e-07); // yawStopStep
}
