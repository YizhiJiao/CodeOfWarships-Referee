package com.codingame.game.view;

/**
 * Integer codes of the replay format. The JavaScript side mirrors every constant
 * here (CowModule.js: EV, ST, OUT, TORP_END, CONS, END, IGN); change both together and bump
 * {@link CowViewSerializer#CONTRACT_VERSION}.
 */
public final class ViewCodes {
    private ViewCodes() {
    }

    // ------------------------------------------------------------------ event types (first element of an event)

    /** A turret fires a salvo: [1, t, ship, turret, ap, landX, landY, flightCs, H, L, A, B, C]; id = running count. */
    public static final int EV_SALVO = 1;
    /** A salvo lands: [2, t, salvoId, blocked, code x barrels, (islandX, islandY if blocked &gt; 0), hit groups of 7]. */
    public static final int EV_HIT = 2;
    /** A launcher fires a fan: [3, t, ship, launcher, xDm, yDm, heading x tubes (centidegrees)]; ids = running count. */
    public static final int EV_TORP = 3;
    /** A torpedo ends: [4, t, torpId, cause, target, damage]; target -1 unless cause is TORP_HIT or TORP_DUD. */
    public static final int EV_TORP_END = 4;
    /** A torpedo becomes visible to the enemy of its owner: [5, t, torpId]. League 3 and up only. */
    public static final int EV_TORP_SPOT = 5;
    /** Two ships collide: [6, t, shipA, shipB, damageToA, damageToB]. */
    public static final int EV_RAM = 6;
    /** A fire starts: [7, t, ship]. */
    public static final int EV_FIRE = 7;
    /** Fires go out (burnt out or damage control): [8, t, ship, count]. */
    public static final int EV_FIRE_OUT = 8;
    /** A flood starts: [9, t, ship]. */
    public static final int EV_FLOOD = 9;
    /** Floods end: [10, t, ship, count]. */
    public static final int EV_FLOOD_OUT = 10;
    /** A consumable is used: [11, t, ship, kind]. */
    public static final int EV_CONS = 11;
    /** A zone changes hands: [12, t, zone, player]. */
    public static final int EV_CAPTURE = 12;
    /** A ship sinks: [13, t, ship]. */
    public static final int EV_SINK = 13;
    /** Well-formed but impossible orders of one ship were ignored: [14, t, ship, reasonMask]. */
    public static final int EV_IGNORED = 14;

    // ------------------------------------------------------------------ ship status bits (field "st")

    /** Bits 0-2: number of fires burning (0..4). */
    public static final int ST_FIRES_MASK = 0x7;
    /** Bits 3-4: number of floods (0..2), value = (st &gt;&gt; ST_FLOODS_SHIFT) &amp; 3. */
    public static final int ST_FLOODS_SHIFT = 3;
    public static final int ST_DCP = 1 << 5;
    public static final int ST_HEAL = 1 << 6;
    public static final int ST_HYDRO = 1 << 7;
    /** Visible to the opposing player at the end of the turn (always set in leagues 1 and 2). */
    public static final int ST_VISIBLE = 1 << 8;
    /** Main guns fired within the last 20 s: detection range is the main battery range. */
    public static final int ST_BLOOM = 1 << 9;
    /** Movement was blocked during the turn (wall rule step 2/2b/3, island, ram): interpolate linearly. */
    public static final int ST_BLOCKED = 1 << 10;
    /** Took enemy damage during the turn (its capture progress was halved). */
    public static final int ST_DAMAGED = 1 << 11;

    // ------------------------------------------------------------------ salvo outcomes

    /** Display shell code: landed in the water at its footprint. */
    public static final int CODE_WATER = -1;
    /** Display shell code: stopped by an island (at the salvo's island point). */
    public static final int CODE_ISLAND = -2;
    /** Hit kinds; a display shell that hits has code target * 8 + kind; hit groups list counts in this order. */
    public static final int HIT_CITADEL = 0, HIT_PEN = 1, HIT_OVERPEN = 2, HIT_RICOCHET = 3, HIT_SHATTER = 4;
    public static final int HIT_KINDS = 5;
    /** Sample points per salvo (32 base points x 8 symmetries). */
    public static final int SAMPLES = 256;

    // ------------------------------------------------------------------ torpedo end causes

    /**
     * HIT: an armed torpedo hit target (damage); RANGE: it ran its range; ISLAND: it hit an island; DUD (contract 2):
     * it touched target within the arming time and was lost without damage or flooding.
     */
    public static final int TORP_HIT = 0, TORP_RANGE = 1, TORP_ISLAND = 2, TORP_DUD = 3;

    // ------------------------------------------------------------------ consumable kinds (fixed order)

    public static final int CONS_DCP = 0, CONS_HEAL = 1, CONS_HYDRO = 2;

    // ------------------------------------------------------------------ end of game

    public static final int DRAW = -1;
    public static final int END_SCORE = 0, END_SCORE_EXHAUSTED = 1, END_FLEET_DESTROYED = 2, END_TURN_LIMIT = 3, END_FORFEIT = 4;

    // ------------------------------------------------------------------ ignored-order reasons (bit mask)

    /** A fire order for a turret that is not loaded. */
    public static final int IGN_NOT_LOADED = 1;
    /** A fire point outside the arc or more than one sub-step of traverse away. */
    public static final int IGN_NOT_ON_TARGET = 2;
    /** An order locked in this league (AP, torpedoes, consumables...). */
    public static final int IGN_LOCKED = 4;
    /** A consumable that is active, cooling down or out of charges. */
    public static final int IGN_CONSUMABLE = 8;
    /** A torpedo order for a launcher that is not loaded or not on target. */
    public static final int IGN_TORPEDO = 16;
    /** Anything else. */
    public static final int IGN_OTHER = 32;
}
