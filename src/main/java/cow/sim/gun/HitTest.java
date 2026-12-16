package cow.sim.gun;

/**
 * Ray against a ship made of two vertical elliptic cylinders. Only + - * / and sqrt.
 *
 * <p>The shell is a straight ray arriving along its trajectory direction: horizontal unit direction (fx, fy)
 * (from the gun to the landing point), descending with slope tanFall. It is given by its water point W (wx, wy),
 * where it reaches z = 0. Points of the ray are W - s (fx, fy) at height z = s * tanFall for s &gt;= 0; the shell
 * travels towards decreasing s and stops at the water (s = 0).
 *
 * <p>Evaluation, in this order (binary operators left to right):
 * <pre>
 *   rx = wx - cx;  ry = wy - cy
 *   px = rx * hx + ry * hy;   py = ry * hx - rx * hy          W in the ship frame (x forward, y starboard)
 *   lfx = fx * hx + fy * hy;  lfy = fy * hx - fx * hy         direction of flight in the ship frame
 *   for each body (A, B, top) = superstructure (a * 0.5, b * 0.5, finderHeight), hull (a, b, deckHeight):
 *     X = px / A;  Y = py / B;  DX = lfx / A;  DY = lfy / B    (ellipse scaled to the unit circle)
 *     qa = DX * DX + DY * DY;  qb = X * DX + Y * DY;  qc = X * X + Y * Y - 1
 *     disc = qb * qb - qa * qc;  miss if disc &lt;= 0             (the line passes outside the ellipse)
 *     r = sqrt(disc);  sIn = (qb + r) / qa;  sOut = (qb - r) / qa
 *     if sIn * tanFall &lt;= top:  side hit at s = sIn, unless sIn &lt; 0 (the shell lands before the ship: miss)
 *     else: sTop = top / tanFall; top hit at s = sTop if sTop &gt;= sOut, else miss (passes over)
 *   the body with the larger s is hit (first along the flight); equal s: the superstructure
 *   hit point: x = px - s * lfx;  y = py - s * lfy;  z = s * tanFall (side) or z = top (top)
 *   world:     worldX = wx - s * fx;  worldY = wy - s * fy
 *   incidence, d = (lfx, lfy, -tanFall), dd = lfx * lfx + lfy * lfy + tanFall * tanFall:
 *     side: nx = x / (A * A); ny = y / (B * B); dot = lfx * nx + lfy * ny;
 *           cos2 = dot * dot / (dd * (nx * nx + ny * ny))      (normal (x/A^2, y/B^2))
 *     top:  cos2 = tanFall * tanFall / dd
 * </pre>
 *
 * <p>Mirror symmetry (map mirror y = x, (x, y) -&gt; (y, x) for points and headings): px, lfx and s are unchanged
 * bit for bit, py and lfy change sign exactly, every product of two y terms is unchanged; so the same body,
 * side/top, s, x, z and cos2 come out and y changes sign.
 */
public final class HitTest {
    private double bodyS;
    private boolean bodyTop;

    /**
     * First body of the ship touched by the ray (class comment).
     *
     * @param wx       water point of the ray
     * @param wy       water point of the ray
     * @param fx       unit horizontal direction of flight
     * @param fy       unit horizontal direction of flight
     * @param tanFall  slope of the descent, &gt; 0
     * @param cx       hull centre
     * @param cy       hull centre
     * @param hx       unit heading
     * @param hy       unit heading
     * @param t        target geometry
     * @param out      result (out.hit false on a miss; the other fields are then unspecified)
     * @return out.hit
     */
    public boolean intersect(double wx, double wy, double fx, double fy, double tanFall,
                             double cx, double cy, double hx, double hy, TargetSpec t, Hit out) {
        double rx = wx - cx, ry = wy - cy;
        double px = rx * hx + ry * hy, py = ry * hx - rx * hy;
        double lfx = fx * hx + fy * hy, lfy = fy * hx - fx * hy;

        double aS = t.superA(), bS = t.superB();
        boolean hitS = body(px, py, lfx, lfy, tanFall, aS, bS, t.finderHeight());
        double sS = bodyS;
        boolean topS = bodyTop;
        boolean hitH = body(px, py, lfx, lfy, tanFall, t.a(), t.b(), t.deckHeight());
        double sH = bodyS;
        boolean topH = bodyTop;

        double s, A, B, top;
        boolean isTop;
        if (hitS && (!hitH || sS >= sH)) {
            out.body = Hit.SUPERSTRUCTURE;
            s = sS;
            isTop = topS;
            A = aS;
            B = bS;
            top = t.finderHeight();
        } else if (hitH) {
            out.body = Hit.HULL;
            s = sH;
            isTop = topH;
            A = t.a();
            B = t.b();
            top = t.deckHeight();
        } else {
            out.hit = false;
            return false;
        }
        out.hit = true;
        out.top = isTop;
        out.s = s;
        double x = px - s * lfx, y = py - s * lfy;
        out.x = x;
        out.y = y;
        out.z = isTop ? top : s * tanFall;
        out.worldX = wx - s * fx;
        out.worldY = wy - s * fy;
        double dd = lfx * lfx + lfy * lfy + tanFall * tanFall;
        if (isTop) {
            out.cos2 = tanFall * tanFall / dd;
        } else {
            double nx = x / (A * A), ny = y / (B * B);
            double dot = lfx * nx + lfy * ny;
            out.cos2 = dot * dot / (dd * (nx * nx + ny * ny));
        }
        return true;
    }

    /** One elliptic cylinder; sets bodyS and bodyTop on a hit. */
    private boolean body(double px, double py, double lfx, double lfy, double tanFall, double a, double b,
                         double top) {
        double X = px / a, Y = py / b, DX = lfx / a, DY = lfy / b;
        double qa = DX * DX + DY * DY;
        double qb = X * DX + Y * DY;
        double qc = X * X + Y * Y - 1.0;
        double disc = qb * qb - qa * qc;
        if (!(disc > 0.0)) return false;
        double r = Math.sqrt(disc);
        double sIn = (qb + r) / qa, sOut = (qb - r) / qa;
        if (sIn * tanFall <= top) {
            if (sIn < 0.0) return false;
            bodyS = sIn;
            bodyTop = false;
            return true;
        }
        double sTop = top / tanFall;
        if (sTop < sOut) return false;
        bodyS = sTop;
        bodyTop = true;
        return true;
    }
}
