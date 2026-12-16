package cow.sim.gun;

/**
 * A ship that a salvo can hit, at the landing instant: hull centre (x, y) and unit heading (hx, hy).
 * Own ships are not passed (shells pass through them); sunk ships neither.
 */
public record TargetPose(TargetSpec spec, double x, double y, double hx, double hy) {
}
