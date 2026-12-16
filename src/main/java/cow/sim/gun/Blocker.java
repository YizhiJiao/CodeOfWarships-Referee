package cow.sim.gun;

/**
 * Optional per-sample obstacle test of a salvo (islands; implemented outside this package).
 *
 * <p>Called once per sample, in sample order, with the point where that shell would end without obstacles:
 * the hit point on the first target ship, or its water point. Return true if the trajectory from
 * (salvo.originX, salvo.originY) to that point is stopped before (for example with
 * {@code salvo.lookup.height(s)} along the way); the sample then becomes {@link Kind#BLOCKED} and hits nothing.
 * Must be mirror-symmetric for the game to stay fair (mirror the inputs, get the same answer).
 */
@FunctionalInterface
public interface Blocker {
    boolean blocked(Salvo salvo, int sample, double endX, double endY, double endZ);
}
