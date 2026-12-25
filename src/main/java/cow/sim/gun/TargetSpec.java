package cow.sim.gun;

/**
 * Geometry and protection of a ship as a target, from gun_ships.txt.
 *
 * <p>Two vertical elliptic cylinders with the same center: the hull (semi-axes a, b, from the waterline up to
 * deckHeight) and the superstructure (semi-axes a/2, b/2, up to finderHeight). The mid-section is |x| &lt; a/2
 * (x along the keel from the center), the bow and stern |x| &gt;= a/2.
 *
 * @param ship          ship name
 * @param shipClass     "BB", "CA" or "DD"; AP into a DD is always an overpenetration
 * @param a             hull semi-axis along the keel, m
 * @param b             hull semi-axis across, m
 * @param deckHeight    hull top above the waterline, m
 * @param finderHeight  superstructure top, m
 * @param armorSuper   superstructure armor, mm
 * @param armorBow     bow and stern armor (side and deck), mm
 * @param armorMid     mid-section armor (side and deck), mm
 * @param hasCitadel    false for the destroyer
 * @param citadelTop    citadel top above the waterline, m
 * @param citadelBelt   effective vertical belt thickness, mm
 * @param fireCoef      fire chance coefficient of the target (burnNodes)
 */
public record TargetSpec(String ship, String shipClass, double a, double b, double deckHeight, double finderHeight,
                         double armorSuper, double armorBow, double armorMid, boolean hasCitadel,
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
