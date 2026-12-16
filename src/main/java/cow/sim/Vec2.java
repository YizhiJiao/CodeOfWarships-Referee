package cow.sim;

/**
 * Immutable 2D vector in map coordinates: metres, x to the east (screen right), y to the south (screen down).
 * Only + - * / and sqrt are used, so results are bit-exact across languages.
 */
public record Vec2(double x, double y) {
    public static final Vec2 ZERO = new Vec2(0, 0);

    public Vec2 add(Vec2 o) {
        return new Vec2(x + o.x, y + o.y);
    }

    public Vec2 sub(Vec2 o) {
        return new Vec2(x - o.x, y - o.y);
    }

    public Vec2 scale(double k) {
        return new Vec2(x * k, y * k);
    }

    public double dot(Vec2 o) {
        return x * o.x + y * o.y;
    }

    /** z component of the 3D cross product; positive when o is clockwise (to starboard) of this on screen. */
    public double cross(Vec2 o) {
        return x * o.y - y * o.x;
    }

    public double len2() {
        return x * x + y * y;
    }

    public double len() {
        return Math.sqrt(x * x + y * y);
    }

    public double dist2(Vec2 o) {
        double dx = x - o.x, dy = y - o.y;
        return dx * dx + dy * dy;
    }

    public Vec2 normalize() {
        double l = len();
        return l == 0 ? this : new Vec2(x / l, y / l);
    }

    /** This vector turned 90 degrees clockwise on screen (towards starboard for a heading). */
    public Vec2 right() {
        return new Vec2(-y, x);
    }

    /** Mirror image about the map diagonal y = x. */
    public Vec2 mirror() {
        return new Vec2(y, x);
    }

    @Override
    public String toString() {
        return "(" + x + ", " + y + ")";
    }
}
