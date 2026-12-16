package cow.sim;

import cow.sim.geo.Geo;
import cow.sim.geo.Island;
import cow.sim.gun.Blocker;
import cow.sim.gun.Salvo;

/**
 * Islands stop shells, one dispersion sample at a time, as the salvo's {@link Blocker}.
 *
 * <p>Sample i of a salvo flies over the horizontal path from the salvo origin O = (originX, originY) (the gun position
 * rounded to 0.01 m at the fire instant) to the sample's water point W = ({@link Salvo#waterX}, {@link Salvo#waterY}).
 * At the path fraction s its height is the salvo's table entry h(s) ({@code salvo.lookup.height(s)}:
 * u = 1 - s; w = s * u; h = D * w * (u * tanLaunch + s * tanFall) + c * w * w with D the salvo's range). The path
 * counts only up to the end point E the gun library found for the sample (the hit point on the first ship, else W):
 * <pre>
 *   ex = Wx - Ox;  ey = Wy - Oy;  ll = ex * ex + ey * ey               (ll = 0: not blocked)
 *   sMax = ((Ex - Ox) * ex + (Ey - Oy) * ey) / ll                     (E projected on the path; exactly 1 when E = W)
 *   blocked = Geo.shellBlocked(Ox, Oy, Wx, Wy, sMax, h, islands)
 * </pre>
 * {@link Geo#shellBlocked}: for an island the path crosses ({@link Geo#clip}: entry &lt; exit), with e = entry and
 * x = min(exit, sMax), e &lt; x, compare height at both ends and all crossed ridges. The lowest clearance
 * on each linear face occurs at an end. A stopped sample is {@code Kind.BLOCKED}. The two products of sMax swap and the
 * u-mirror partner of a sample has the mirrored water point.
 */
public final class IslandBlocker implements Blocker {
    private final Island[] islands;

    public IslandBlocker(Island[] islands) {
        this.islands = islands;
    }

    @Override
    public boolean blocked(Salvo salvo, int sample, double endX, double endY, double endZ) {
        double ox = salvo.originX, oy = salvo.originY, wx = salvo.waterX(sample), wy = salvo.waterY(sample);
        double ex = wx - ox, ey = wy - oy, ll = ex * ex + ey * ey;
        if (!(ll > 0.0)) return false;
        double sMax = ((endX - ox) * ex + (endY - oy) * ey) / ll;
        return Geo.shellBlocked(ox, oy, wx, wy, sMax, salvo.lookup::height, islands);
    }

    /**
     * Where an island stops sample i (null if it does not), for the replay only ({@link Geo#shellBlock}: the first contact with a slope).
     */
    public Geo.ShellBlock stop(Salvo salvo, int sample, double endX, double endY) {
        double ox = salvo.originX, oy = salvo.originY, wx = salvo.waterX(sample), wy = salvo.waterY(sample);
        double ex = wx - ox, ey = wy - oy, ll = ex * ex + ey * ey;
        if (!(ll > 0.0)) return null;
        double sMax = ((endX - ox) * ex + (endY - oy) * ey) / ll;
        return Geo.shellBlock(ox, oy, wx, wy, sMax, salvo.lookup::height, islands);
    }
}
