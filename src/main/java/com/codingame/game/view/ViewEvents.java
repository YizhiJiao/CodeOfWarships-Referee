package com.codingame.game.view;

/**
 * Events of the current turn, in any order (they are sorted by time when the frame is written). Times are
 * seconds from the start of the turn, 0..turnSeconds; damages are HP (written in hundredths). Ship ids, zone ids,
 * turret and launcher indices are those of {@link ViewGlobal}.
 */
public interface ViewEvents {

    /**
     * A turret fires (at t = 0). Returns the salvo id (running count from 0) for {@link #salvoLanded}.
     *
     * @param landX      landing center (the aim point, moved to max range or to table row 0 if needed), meters
     * @param flightTime seconds from launch to landing (may exceed the turn)
     * @param hRadius    dispersion half-width across the line of fire on the water, meters (H)
     * @param lRadius    dispersion half-length along the line of fire on the water, meters (L = V / sin(fall angle))
     * @param arcA       distance x tan(elevation), meters
     * @param arcB       distance x tan(fall angle), meters
     * @param arcC       the quartic coefficient c, meters; h(s) = s(1-s)((1-s)A + sB) + C s^2 (1-s)^2
     */
    int salvo(double t, int ship, int turret, boolean ap, double landX, double landY, double flightTime,
              double hRadius, double lRadius, double arcA, double arcB, double arcC);

    /**
     * A salvo lands.
     *
     * @param blocked      sample points (of 256) stopped by an island
     * @param displayCodes one code per barrel for the display sample points ({@link CowViewSerializer#displaySample}):
     *                     ViewCodes.CODE_WATER, CODE_ISLAND or target * 8 + hit kind
     * @param islandX      where the salvo met the island (only read when blocked &gt; 0), meters
     * @param hits         one entry per ship hit by at least one sample point
     */
    void salvoLanded(double t, int salvoId, int blocked, int[] displayCodes, double islandX, double islandY, Hit... hits);

    /**
     * A launcher fires its fan. Returns the id of the first torpedo; the others follow in the order of headings.
     *
     * @param x          launch point (the launcher at t), meters
     * @param headingDeg world heading of each torpedo, degrees clockwise from east (screen x axis); one per tube
     */
    int torpedoes(double t, int ship, int launcher, double x, double y, double[] headingDeg);

    /**
     * A torpedo hits a ship (cause TORP_HIT, target, damage), touches one within its arming time (TORP_DUD, target,
     * no damage), runs out of range or hits an island (target -1).
     */
    void torpedoEnd(double t, int torpedoId, int cause, int target, double damage);

    /** A torpedo becomes visible to the enemy of its owner (league 3 and up). */
    void torpedoSpotted(double t, int torpedoId);

    void ram(double t, int shipA, int shipB, double damageToA, double damageToB);

    void fire(double t, int ship, int node);

    void fireOut(double t, int ship, int count);

    void flood(double t, int ship, int node);

    void floodOut(double t, int ship, int count);

    /** kind: ViewCodes.CONS_DCP, CONS_HEAL, CONS_HYDRO. */
    void consumable(double t, int ship, int kind);

    /** A zone is captured (end of turn). */
    void capture(int zone, int player);

    /** A ship sinks (end of turn). */
    void sink(int ship);

    /** Orders of a ship were ignored this turn; reasons: ViewCodes.IGN_* bits. At most one per ship per turn. */
    void ignored(int ship, int reasonMask);

    /** Ship hit by a salvo: expected damage and how many of the 256 sample points gave each outcome. */
    final class Hit {
        public final int target;
        public final double damage;
        public final int citadel, pen, overpen, ricochet, shatter;

        public Hit(int target, double damage, int citadel, int pen, int overpen, int ricochet, int shatter) {
            this.target = target;
            this.damage = damage;
            this.citadel = citadel;
            this.pen = pen;
            this.overpen = overpen;
            this.ricochet = ricochet;
            this.shatter = shatter;
        }
    }
}
