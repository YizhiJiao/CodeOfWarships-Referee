package cow.sim.gun;

/**
 * Geometry and protection of a ship as a target, from gun_ships.txt.
 *
 * <p>Two vertical elliptic cylinders with the same centre: the hull (semi-axes a, b, from the waterline up to
 * deckHeight) and the superstructure (semi-axes a/2, b/2, up to finderHeight). The mid-section is |x| &lt; a/2
 * (x along the keel from the centre), the bow and stern |x| &gt;= a/2.
 *
 * @param ship          ship name
 * @param shipClass     "BB", "CA" or "DD"; AP into a DD is always an overpenetration
 * @param a             hull semi-axis along the keel, m
 * @param b             hull semi-axis across, m
 * @param deckHeight    hull top above the waterline, m
 * @param finderHeight  superstructure top, m
 * @param armourSuper   superstructure armour, mm
 * @param armourBow     bow and stern armour (side and deck), mm
 * @param armourMid     mid-section armour (side and deck), mm
 * @param hasCitadel    false for the destroyer
 * @param citadelTop    citadel top above the waterline, m
 * @param citadelBelt   effective vertical belt thickness, mm
 * @param fireCoef      fire chance coefficient of the target (burnNodes)
 */
public record TargetSpec(String ship, String shipClass, double a, double b, double deckHeight, double finderHeight,
                         double armourSuper, double armourBow, double armourMid, boolean hasCitadel,
                         double citadelTop, double citadelBelt, double fireCoef) {

    public boolean isDestroyer() {
        return "DD".equals(shipClass);
    }

    /** Superstructure semi-axes a/2 and b/2 (exact: halving a double). */
    public double superA() {
        return a * 0.5;
    }

    public double superB() {
        return b * 0.5;
    }
}
