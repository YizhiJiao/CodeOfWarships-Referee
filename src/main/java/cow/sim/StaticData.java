package cow.sim;

import cow.sim.gun.GunData;
import cow.sim.gun.GunShip;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The static data of the game, sent to the players in the first turn and used by
 * the referee with exactly the doubles the players parse.
 *
 * <ul>
 * <li>{@link #guns}: the three gun texts of {@link GunData} (gun_ships.txt, gun_dispersion.txt,
 *     gun_ballistics.txt);
 * <li>{@link #constantsText}: data/ship_constants.txt: ram threshold,
 *     torpedo, torpedo fans and per ship hp, gear speeds, motion constants, reloads, concealment, torpedo damage,
 *     fire, flood and consumables.
 * </ul>
 *
 * <p>ShipData.java, gun_ships.txt and ship_constants.txt share the same source. Loading checks that every value they share is the same double
 * ({@link #checkAgainstShipData}); a mismatch stops the referee at start-up.
 */
public final class StaticData {
    /** Name of the generated constants text on the class path (in {@link GunData#RESOURCE_DIR}). */
    public static final String CONSTANTS = "ship_constants.txt";

    private static StaticData instance;

    public final GunData guns;
    /** ship_constants.txt as loaded (sent verbatim). */
    public final String constantsText;
    /** Relative speed above which a new ship-ship contact is a ram, m/s. */
    public final double ramSpeed;
    /**
     * Relative speed at which a ram deals the rammer's full max hp, m/s (damage =
     * max hp * min(1, dv^2 / ramFullSpeed^2), the square of the relative speed as on the WoWS Wiki; 66 kn).
     */
    public final double ramFullSpeed;
    public final TorpedoSpec torpedo;
    /** Torpedo fans, one per spread setting. */
    public final Fan[] fans;
    /**
     * Derived torpedo constants: the distance run per sub-step, step = speed * dt
     * (computed once, dt = 0.1); the number of sub-steps a torpedo runs, maxAge = ceil(range / step) (931 for Mk17:
     * it disappears after the move that takes it past its range, 16500.7 m); hits during the first armingTicks =
     * round(armingTime / dt) sub-steps (the first 1 s) are duds.
     */
    public final double torpedoStep;
    public final int torpedoMaxAge, torpedoArmingTicks;
    /** Per ship type, by {@link ShipType} ordinal. */
    private final ShipSpec[] ships;

    /**
     * The only torpedo (DD's Mk17). Speed m/s, range m, nominal damage HP, arming time s, detection m, flood
     * coefficient (uwCritical: the flood chance of a hit is floodCoef * the target's flood chanceCoef).
     */
    public record TorpedoSpec(double speed, double range, double damage, double armingTime, double detection,
                              double floodCoef) {
    }

    /**
     * A torpedo fan: tube i leaves at the angle (i - (tubes - 1) / 2) * spread / (tubes - 1) from the launcher
     * direction (positive = clockwise on screen), given as cos[i], sin[i] at 9 decimals.
     */
    public record Fan(double spread, double[] cos, double[] sin) {
    }

    /** Constants of one ship type from ship_constants.txt, with its gun data. */
    public static final class ShipSpec {
        public final ShipType type;
        public final String shipClass;
        public int hp;
        public double[] gears;
        /** MotionParams values after the gear speeds, in constructor order (18 values). */
        public double[] motion;
        public int gunReloadTurns, torpedoReloadTurns;
        public double concealment, torpedoDamage;
        public int fireNodes, floodNodes;
        public double fireCoef, fireDamagePerS, fireDuration, floodCoef, floodDamagePerS, floodDuration;
        public int dcpCharges, healCharges, hydroCharges;
        public double dcpWork, dcpReload;
        public double healPerS, healWork, healReload, healCitadel, healOther;
        public double hydroShips, hydroTorpedoes, hydroWork, hydroReload;
        public GunShip gun;
        /**
         * Derived, per consumable k = {@link Ship#DCP}, {@link Ship#HEAL}, {@link Ship#HYDRO}: charges
         * (-1 unlimited, 0 not fitted), active time in sub-steps (round(work * 10)) and cooldown in turns,
         * ceil((round(work * 10) + round(reload * 10)) / 30): the official reload starts when the active time ends, and
         * whether a consumable can be used again is checked only at the start of a turn.
         */
        public final int[] charges = new int[Ship.CONSUMABLES], workTicks = new int[Ship.CONSUMABLES],
            cooldownTurns = new int[Ship.CONSUMABLES];
        /** Duration of one fire and of one flood, sub-steps. */
        public int fireTicks, floodTicks;

        ShipSpec(ShipType type, String shipClass) {
            this.type = type;
            this.shipClass = shipClass;
        }

        void derive() {
            int[] ch = {dcpCharges, healCharges, hydroCharges};
            double[] work = {dcpWork, healWork, hydroWork}, reload = {dcpReload, healReload, hydroReload};
            for (int k = 0; k < Ship.CONSUMABLES; k++) {
                charges[k] = ch[k];
                workTicks[k] = ticks(work[k]);
                int total = workTicks[k] + ticks(reload[k]);
                cooldownTurns[k] = (total + ShipData.SUBSTEPS - 1) / ShipData.SUBSTEPS;
            }
            fireTicks = ticks(fireDuration);
            floodTicks = ticks(floodDuration);
        }
    }

    private StaticData(GunData guns, String constantsText) {
        this.guns = guns;
        this.constantsText = constantsText;
        double ram = Double.NaN, ramFull = Double.NaN;
        TorpedoSpec torp = null;
        List<Fan> fanList = new ArrayList<>();
        ShipSpec[] specs = new ShipSpec[ShipType.values().length];
        ShipSpec cur = null;
        for (String raw : lines(constantsText)) {
            String[] t = raw.trim().split(" ");
            if (t.length == 0 || t[0].isEmpty()) continue;
            switch (t[0]) {
                case "ram" -> {
                    ram = d(t, 1);
                    ramFull = d(t, 2);
                }
                case "torpedo" -> torp = new TorpedoSpec(d(t, 1), d(t, 2), d(t, 3), d(t, 4), d(t, 5), d(t, 6));
                case "fan" -> {
                    int n = i(t, 2);
                    double[] c = new double[n], s = new double[n];
                    for (int k = 0; k < n; k++) {
                        c[k] = d(t, 3 + 2 * k);
                        s[k] = d(t, 4 + 2 * k);
                    }
                    fanList.add(new Fan(d(t, 1), c, s));
                }
                case "ship" -> {
                    ShipType type = ShipType.valueOf(t[1]);
                    cur = new ShipSpec(type, t[1]); // the ship is named by its class (BB, CA, DD)
                    specs[type.ordinal()] = cur;
                }
                default -> {
                    if (cur == null) throw new IllegalStateException(CONSTANTS + ": '" + t[0] + "' before the first ship");
                    readShipLine(cur, t);
                }
            }
        }
        if (Double.isNaN(ram) || !(ramFull > 0) || torp == null || fanList.isEmpty())
            throw new IllegalStateException(CONSTANTS + ": missing ram, torpedo or fan line");
        for (ShipType type : ShipType.values()) {
            if (specs[type.ordinal()] == null) throw new IllegalStateException(CONSTANTS + ": no ship " + type);
            specs[type.ordinal()].gun = guns.ship(type.name());
            specs[type.ordinal()].derive();
        }
        this.ramSpeed = ram;
        this.ramFullSpeed = ramFull;
        this.torpedo = torp;
        this.fans = fanList.toArray(new Fan[0]);
        this.ships = specs;
        this.torpedoStep = torp.speed() * ShipData.DT;
        this.torpedoMaxAge = (int) Math.ceil(torp.range() / torpedoStep);
        this.torpedoArmingTicks = ticks(torp.armingTime());
    }

    /** Sub-steps per second (1 / dt). */
    public static final double TICKS_PER_SECOND = 10.0;

    /** Seconds to sub-steps of 0.1 s: round(seconds * 10); every duration in the data is a multiple of 0.1 s. */
    public static int ticks(double seconds) {
        return (int) Math.round(seconds * TICKS_PER_SECOND);
    }

    /** The fan of this spread in degrees (6 or 20), or null. */
    public Fan fan(int spread) {
        for (Fan f : fans) if (f.spread() == spread) return f;
        return null;
    }

    private static void readShipLine(ShipSpec s, String[] t) {
        switch (t[0]) {
            case "hp" -> s.hp = i(t, 1);
            case "gears" -> s.gears = ds(t, 1, t.length - 1);
            case "motion" -> s.motion = ds(t, 1, t.length - 1);
            case "reload" -> {
                s.gunReloadTurns = i(t, 1);
                s.torpedoReloadTurns = i(t, 2);
            }
            case "concealment" -> s.concealment = d(t, 1);
            case "torpedoDamage" -> s.torpedoDamage = d(t, 1);
            case "fire" -> {
                s.fireNodes = i(t, 1);
                s.fireCoef = d(t, 2);
                s.fireDamagePerS = d(t, 3);
                s.fireDuration = d(t, 4);
            }
            case "flood" -> {
                s.floodNodes = i(t, 1);
                s.floodCoef = d(t, 2);
                s.floodDamagePerS = d(t, 3);
                s.floodDuration = d(t, 4);
            }
            case "dcp" -> {
                s.dcpCharges = i(t, 1);
                s.dcpWork = d(t, 2);
                s.dcpReload = d(t, 3);
            }
            case "heal" -> {
                s.healCharges = i(t, 1);
                s.healPerS = d(t, 2);
                s.healWork = d(t, 3);
                s.healReload = d(t, 4);
                s.healCitadel = d(t, 5);
                s.healOther = d(t, 6);
            }
            case "hydro" -> {
                s.hydroCharges = i(t, 1);
                s.hydroShips = d(t, 2);
                s.hydroTorpedoes = d(t, 3);
                s.hydroWork = d(t, 4);
                s.hydroReload = d(t, 5);
            }
            default -> throw new IllegalStateException(CONSTANTS + ": unknown line '" + t[0] + "'");
        }
    }

    /** The data of the referee (loaded once from the class path, checked against ShipData). */
    public static synchronized StaticData get() {
        if (instance == null) {
            StaticData d = new StaticData(GunData.load(), GunData.resource(CONSTANTS));
            d.checkAgainstShipData();
            instance = d;
        }
        return instance;
    }

    public ShipSpec ship(ShipType type) {
        return ships[type.ordinal()];
    }

    /**
     * Every value that ShipData (compiled constants) and the player texts both carry must be the very
     * same double. Throws IllegalStateException listing the differences.
     */
    void checkAgainstShipData() {
        List<String> bad = new ArrayList<>();
        for (ShipType t : ShipType.values()) {
            ShipSpec s = ship(t);
            GunShip g = s.gun;
            String n = t.name() + ": ";
            if (s.hp != t.hp) bad.add(n + "hp " + s.hp + " != " + t.hp);
            if (!Arrays.equals(s.gears, t.motion.gearSpeed)) bad.add(n + "gear speeds");
            if (!Arrays.equals(s.motion, motionValues(t.motion))) bad.add(n + "motion constants");
            if (s.gunReloadTurns != t.gunReloadTurns) bad.add(n + "gun reload turns");
            if (g.target.a() != t.hullA || g.target.b() != t.hullB) bad.add(n + "hull semi-axes");
            if (g.target.deckHeight() != t.deckHeight || g.target.finderHeight() != t.finderHeight) bad.add(n + "heights");
            if (g.maxRange != t.gunRange) bad.add(n + "gun range");
            if (g.target.fireCoef() != s.fireCoef) bad.add(n + "fire coefficient (gun_ships.txt vs ship_constants.txt)");
            if (g.turrets().length != Ship.TURRETS) bad.add(n + "turret count " + g.turrets().length);
            if (g.launchers().length != 0 && g.launchers().length != Ship.LAUNCHERS) bad.add(n + "launcher count");
            if ((g.launchers().length > 0) != (s.torpedoReloadTurns > 0)) bad.add(n + "torpedo reload without launchers");
            if (s.fireNodes != Ship.FIRE_NODES || s.floodNodes != Ship.FLOOD_NODES) bad.add(n + "fire or flood nodes");
            if (!s.shipClass.equals(g.target.shipClass())) bad.add(n + "ship class");
        }
        for (int spread : Command.SPREADS) {
            Fan f = fan(spread);
            if (f == null || f.cos().length != Game.TUBES) bad.add("fan " + spread + " missing or not " + Game.TUBES + " tubes");
        }
        for (ShipType t : ShipType.values())
            for (var m : ship(t).gun.launchers()) if (m.barrels != Game.TUBES) bad.add(t + ": launcher tubes " + m.barrels);
        if (!bad.isEmpty()) throw new IllegalStateException("static data disagree: " + String.join("; ", bad));
    }

    /** The 18 MotionParams values after the gear speeds, in the order of ship_constants.txt's motion line. */
    static double[] motionValues(MotionParams m) {
        return new double[] {m.dragFwd, m.dragBack, m.thrustFwd, m.thrustBack, m.powerStepFwd, m.powerStepBack,
            m.boostSpeedFwd, m.boostSpeedBack, m.boostThrustFwd, m.boostThrustBack, m.swayDampSpeed, m.swayDampConst,
            m.rudderMoment, m.yawDampSpeed, m.yawDampConst, m.rudderStep, m.swayStopStep, m.yawStopStep};
    }

    /** The lines of a text without the final empty line. */
    public static List<String> lines(String text) {
        List<String> out = new ArrayList<>(Arrays.asList(text.split("\n", -1)));
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) out.remove(out.size() - 1);
        return out;
    }

    private static double d(String[] t, int k) {
        return Double.parseDouble(t[k]);
    }

    private static int i(String[] t, int k) {
        return Integer.parseInt(t[k]);
    }

    private static double[] ds(String[] t, int from, int n) {
        double[] r = new double[n];
        for (int k = 0; k < n; k++) r[k] = Double.parseDouble(t[from + k]);
        return r;
    }
}
