package cow.sim.gun;

/**
 * Outcome of one dispersion sample (one of the 256 points of a salvo).
 * {@link #SPLASH} and {@link #BLOCKED} hit no ship; the others carry the coefficient of {@link Damage}.
 */
public enum Kind {
    /** Missed every target ship: the shell lands in the water. */
    SPLASH,
    /** Stopped by an island before reaching its end point (the {@link Blocker} said so). */
    BLOCKED,
    /** AP through the superstructure, or AP into a destroyer: 10 %. */
    OVERPEN,
    /** Penetration: 33 % (AP bow/stern overmatch, deck, mid-section outside the citadel; HE with pen >= armour). */
    PEN,
    /** AP citadel: 100 %. */
    CITADEL,
    /** AP ricochet (or no overmatch at bow/stern): 0. */
    RICOCHET,
    /** HE that does not penetrate the armour at the hit point: 0. */
    SHATTER;

    /** True for the kinds that hit a ship (all but SPLASH and BLOCKED). */
    public boolean hitsShip() {
        return this != SPLASH && this != BLOCKED;
    }
}
