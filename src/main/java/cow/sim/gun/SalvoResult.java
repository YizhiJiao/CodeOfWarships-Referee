package cow.sim.gun;

/**
 * Result of {@link Salvo#resolve}: per target ship the expected damage and fire contribution, and per sample
 * what happened (for the summary and the viewer).
 */
public final class SalvoResult {
    /** Expected damage per target (HP, unrounded): alphaDamage * barrels * (sum / 256). */
    public final double[] damage;
    /** Fire accumulator contribution per target: fireChance * fireCoef * (barrels * fireSamples) / 256. */
    public final double[] fire;
    /**
     * The citadel part of {@link #damage} per target (repair party): (alphaDamage * barrels) *
     * (accCit / 256), accCit summed like the damage over the samples of kind {@link Kind#CITADEL} only.
     */
    public final double[] citadel;
    /** Per target: samples that hit it, and HE samples that hit it and deal damage. */
    public final int[] hitSamples, fireSamples;
    /**
     * Expected number of shells (of the barrels of this salvo) per target and per {@link Kind} ordinal:
     * barrels * (sum of weights) / 256. A mid-section AP side hit counts f for its non-ricochet kind and 1 - f
     * for {@link Kind#RICOCHET}; every other hit counts 1 for its kind. Informational (summary, viewer).
     */
    public final double[][] expected;
    /** Expected number of shells landing in the water / stopped by an obstacle. */
    public double splash, blocked;

    /** Per sample: index of the target hit (-1: none). */
    public final int[] sampleTarget = new int[Salvo.SAMPLES];
    public final Kind[] sampleKind = new Kind[Salvo.SAMPLES];
    /** Per sample: damage coefficient, non-ricochet fraction, HE damage flag. */
    public final double[] sampleCoef = new double[Salvo.SAMPLES], sampleNonRicochet = new double[Salvo.SAMPLES];
    public final boolean[] sampleFire = new boolean[Salvo.SAMPLES];
    /** Per sample end point: hit point on the ship, else the water point (z = 0). */
    public final double[] endX = new double[Salvo.SAMPLES], endY = new double[Salvo.SAMPLES],
        endZ = new double[Salvo.SAMPLES];

    SalvoResult(int targets) {
        damage = new double[targets];
        fire = new double[targets];
        citadel = new double[targets];
        hitSamples = new int[targets];
        fireSamples = new int[targets];
        expected = new double[targets][Kind.values().length];
    }

    public int targets() {
        return damage.length;
    }
}
