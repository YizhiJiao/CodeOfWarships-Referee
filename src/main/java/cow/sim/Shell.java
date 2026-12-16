package cow.sim;

import cow.sim.gun.Ammo;
import cow.sim.gun.Salvo;

/**
 * A salvo in flight: the shells one turret fired at the start of a turn. It lands after the motion
 * of sub-step k = ceil(flightTime * 10) counted from the fire instant, possibly in a later turn, and is then
 * resolved against the enemy ships afloat at that instant ({@link Game}). Every salvo in flight is listed to both
 * players each turn.
 */
public final class Shell {
    /** Fire order in the game (0, 1, 2, ...): salvos landing in the same sub-step are resolved in this order. */
    public final int order;
    /** The firing ship's id and owner, the turret index, and the shell type. */
    public final int shipId, owner, turret;
    public final Ammo ammo;
    /** Turn (turns already played when it was fired) and the salvo itself (origin, fire point, table row, radii). */
    public final int firedTurn;
    public final Salvo salvo;
    /** Sub-steps of 0.1 s until it lands, counted from the start of the current turn (1 = after the first one). */
    public int substepsLeft;

    Shell(int order, Ship shooter, int turret, Ammo ammo, int firedTurn, Salvo salvo) {
        this.order = order;
        this.shipId = shooter.id;
        this.owner = shooter.owner;
        this.turret = turret;
        this.ammo = ammo;
        this.firedTurn = firedTurn;
        this.salvo = salvo;
        this.substepsLeft = landingSubstep(salvo.flightTime());
    }

    /** k = ceil(flightTime * 10): the sub-step after whose motion a salvo with this flight time lands. */
    public static int landingSubstep(double flightTime) {
        return (int) Math.ceil(flightTime * SUBSTEPS_PER_SECOND);
    }

    /** 1 / dt. */
    public static final double SUBSTEPS_PER_SECOND = 10.0;
}
