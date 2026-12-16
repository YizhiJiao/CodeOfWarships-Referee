package cow.sim;

/**
 * What each league unlocks. The input and output formats are the same in every league:
 * a locked feature sends neutral values (0, empty lists) and its commands are well-formed but ignored.
 */
public final class League {
    public final int level;
    /** League 1 has high-explosive shells only; league 2 adds armour-piercing shells. */
    public final boolean armourPiercing;
    /** League 2: torpedoes, fire and flooding, damage control party and repair party. */
    public final boolean torpedoes, fireAndFlooding, consumables;
    /** League 3: concealment, team vision and hydroacoustic search (still open sea). */
    public final boolean concealment, hydro;
    /** League 4: islands. */
    public final boolean islands;

    private League(int level) {
        this.level = level;
        armourPiercing = torpedoes = fireAndFlooding = consumables = level >= 2;
        concealment = hydro = level >= 3;
        islands = level >= 4;
    }

    public static League of(int level) {
        if (level < 1) level = 1;
        if (level > 4) level = 4;
        return new League(level);
    }
}
