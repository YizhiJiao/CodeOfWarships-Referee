package com.codingame.game.view;

import java.util.ArrayList;
import java.util.List;

/**
 * Static data sent once. Plain public fields; the referee fills them from the map
 * and the generated ship constants. Units: display metres, seconds, degrees, HP.
 */
public final class ViewGlobal {
    /** League level 1..4. */
    public int league;
    /** Map side, metres. The map is [0, side] x [0, side]; x east, y south. */
    public int side;
    public String mirror = "y=x";
    public int maxTurns = 300;
    /** Game seconds per turn. */
    public double turnSeconds = 3;
    public int substeps = 30;
    public int startScore = 200, winScore = 1000;
    /** Capture points needed to take a zone. */
    public int captureTarget = 210;
    /** Zones by id: {x, y, radius}, whole metres. */
    public int[][] zones = new int[0][];
    /** League 4 only; empty otherwise. */
    public List<Island> islands = new ArrayList<>();
    /** Ship classes by type code (0 BB, 1 CA, 2 DD: the ShipType ordinal). */
    public ShipClass[] types = new ShipClass[0];
    /** By ship id: owner (0 or 1). Ship ids 0..2 belong to player 0, 3..5 to player 1. */
    public int[] shipOwner = new int[0];
    /** By ship id: type code. */
    public int[] shipType = new int[0];
    /** The only torpedo (Mk17), or null when no ship carries torpedoes. */
    public Torpedo torpedo;

    /** An island: a closed polygon (no repeated first point) and its height above the water. */
    public static final class Island {
        public double height;
        /** x0, y0, x1, y1, ... metres, in drawing order. */
        public double[] xy;

        public Island(double height, double[] xy) {
            this.height = height;
            this.xy = xy;
        }
    }

    /** One ship class. */
    public static final class ShipClass {
        public String name;
        /** "Battleship", "Cruiser" or "Destroyer". */
        public String species;
        public double hp;
        public double length, beam;
        /** Hull ellipse semi-axes (length/2, beam/2) and superstructure ellipse semi-axes (a/2, b/2), metres. */
        public double hullA, hullB, superA, superB;
        /** Hull top and superstructure top above the waterline, metres. */
        public double deckHeight, finderHeight;
        /** Citadel half-length along the keel (|x| &lt; halfLength) and top, or null (DD). */
        public double[] citadel;
        /** Armour, mm: superstructure, bow and stern, midship. */
        public int[] armour = new int[3];
        /** Detection range (concealment), metres. */
        public double concealment;
        /** Main battery maximum range, metres; also the detection range during the 20 s after firing. */
        public double gunRange;
        public int gunReloadTurns;
        /** Speed of each gear -1..4 (astern, stop, 1/4, 1/2, 3/4, full), m/s. */
        public double[] gearSpeeds = new double[0];
        /** Main turrets in hardpoint order (HP_AGM_1..3). */
        public Mount[] turrets = new Mount[0];
        /** Torpedo launchers in hardpoint order (HP_AGT_1..2); empty if none. */
        public Mount[] launchers = new Mount[0];
        public int torpedoReloadTurns;
        /** Consumables carried, in kind order (ViewCodes.CONS_*); ship arrays carry one (charges, cooldown) pair each. */
        public Consumable[] consumables = new Consumable[0];
        /** Fire: nodes, duration s, damage per s as a fraction of max HP. Flood: same. */
        public int fireNodes, floodNodes;
        public double fireSeconds, fireDps, floodSeconds, floodDps;
        public Shell he = new Shell(), ap = new Shell();
        /** Dispersion: H = slope x distance / 1000 + base (linear to 0 below taperDist), V = H x ratio(distance). */
        public double dispSlope, dispBase, dispTaper, dispDelim, dispSigma;
        /** Vertical ratio at 0, delim x maxRange and maxRange. */
        public double[] dispRatio = new double[3];
        /** The 32 base sample points (u, v), unit-ellipse coordinates. */
        public double[][] dispersionBase = new double[0][];
    }

    /** A turret or launcher hardpoint. Positions from the hull-ellipse centre (forward = towards the bow). */
    public static final class Mount {
        public double forward, lateral, height;
        /** Rest direction, degrees clockwise from the bow; angles in the frames are relative to it. */
        public double yawDeg;
        /** Traverse limits relative to the rest direction {min, max} degrees, or null for free 360-degree traverse. */
        public double[] arc;
        /**
         * Angles relative to the rest direction where it can turn but not fire: {from, to}
         * pairs, clockwise from "from" to "to" ({145, -145} is the sector through 180).
         */
        public double[][] deadZones = new double[0][];
        /** Barrels (guns) or tubes (launchers). */
        public int barrels;
        /** Traverse rate, degrees per second. */
        public double rate;
        /** Launchers: fan spreads in degrees (narrow, wide). */
        public double[] spread;
    }

    public static final class Consumable {
        /** ViewCodes.CONS_DCP, CONS_HEAL or CONS_HYDRO. */
        public int kind;
        /** Charges at the start, -1 = unlimited. */
        public int charges;
        public double workSeconds, reloadSeconds;
        /** Heal: max HP fraction per second. Hydro: ship and torpedo detection ranges, metres. */
        public double healPerSecond, shipRange, torpedoRange;

        public Consumable(int kind, int charges, double workSeconds, double reloadSeconds) {
            this.kind = kind;
            this.charges = charges;
            this.workSeconds = workSeconds;
            this.reloadSeconds = reloadSeconds;
        }
    }

    public static final class Shell {
        public double alphaDamage;
        /** HE penetration mm and fire chance; AP ricochet start and always angles (degrees). */
        public double penetration, fireChance, ricochetStart, ricochetAlways;
    }

    public static final class Torpedo {
        /** m/s, metres, HP, s, metres. */
        public double speed, range, damage, armingSeconds, detection;
    }
}
