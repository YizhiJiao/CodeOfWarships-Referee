package cow.sim.gun;

/**
 * One shell of one ship, as given to the players in gun_ships.txt and gun_ballistics.txt.
 *
 * @param ship              ship name (BB, CA, DD)
 * @param ammo              AP or HE
 * @param alphaDamage       nominal damage per shell, HP
 * @param calibre           mm (overmatch: calibre &gt; 14.3 x armour)
 * @param hePenetration     HE penetration, mm (0 for AP: AP penetration comes from the table)
 * @param fireChance        HE fire chance per damaging hit (0 for AP)
 * @param cosRicochetStart  AP: cos of the angle where ricochets start (0 for HE)
 * @param cosRicochetAlways AP: cos of the angle of certain ricochet (0 for HE)
 * @param table             ballistic table of this shell
 */
public record ShellSpec(String ship, Ammo ammo, double alphaDamage, double calibre, double hePenetration,
                        double fireChance, double cosRicochetStart, double cosRicochetAlways, BallisticTable table) {

    /** Penetration used by {@link Damage}: the table value for AP, the constant for HE. */
    public double penetration(BallisticTable.Lookup lookup) {
        return ammo == Ammo.HE ? hePenetration : lookup.pen();
    }
}
