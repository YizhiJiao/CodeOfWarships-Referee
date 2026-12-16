package cow.sim;

import cow.sim.gun.Ammo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * One ship's order for a turn: one output line.
 *
 * <pre>
 *   &lt;gear&gt; &lt;rudder&gt; [action]...
 *   gear -1..4 (astern, stop, 1/4, 1/2, 3/4, full), rudder -2..2 (full port .. full starboard)
 *   AIM t x y        turret t (0..2) traverses towards (x, y) during the turn
 *   FIRE t x y       turret t fires at (x, y) at the start of the turn if it can, then traverses towards it
 *   AMMO t AP|HE     shell type of turret t's next salvo (league 2+)
 *   TAIM l x y       torpedo launcher l (0..1) traverses towards (x, y)
 *   TORP l x y s     launcher l fires its tubes towards (x, y) with spread s (6 or 20 degrees), then traverses
 *   DCP | HEAL | HYDRO  start a consumable
 *   MSG text         the rest of the line: a message shown in the viewer (cut to {@value #MESSAGE_MAX} characters)
 * </pre>
 * Keywords are upper case, tokens separated by spaces or tabs. Coordinates are decimal numbers (an exponent is
 * allowed), finite, |v| &lt;= {@value #COORD_MAX}; they are rounded to 0.01 m with {@link Num#round}.
 * Anything else is malformed: {@link #parse} throws IllegalArgumentException and the referee eliminates the
 * player. A second order for the same mount or setting is ignored (the first one counts) and noted in
 * {@link #notes()}. Whether an order is possible (loaded, in arc, unlocked in the league, ...) is decided by the
 * game, which ignores impossible orders and notes them in the game summary.
 */
public final class Command {
    public static final int TURRETS = 3, LAUNCHERS = 2;
    /** Turret and launcher order kinds. */
    public static final int NONE = 0, AIM = 1, FIRE = 2;
    public static final int MESSAGE_MAX = 40;
    public static final int ANSWER_BYTES = 10_000;
    public static final double COORD_MAX = 1e7;
    /** Torpedo spreads, degrees. */
    public static final int[] SPREADS = {6, 20};

    public static final Command STOP = new Command(0, 0);

    /** Same language as [+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?, but possessive: linear time (the plain form took 0.4 s on a 9900-digit token). */
    private static final Pattern NUMBER = Pattern.compile("[+-]?+(?:\\d++(?:\\.\\d*+)?+|\\.\\d++)(?:[eE][+-]?+\\d++)?+");
    private static final Pattern INTEGER = Pattern.compile("[+-]?\\d{1,9}");

    private final int gear, rudderGear;
    private final int[] turretOrder = new int[TURRETS];
    private final double[] turretX = new double[TURRETS], turretY = new double[TURRETS];
    private final Ammo[] ammo = new Ammo[TURRETS];
    private final int[] launcherOrder = new int[LAUNCHERS];
    private final double[] launcherX = new double[LAUNCHERS], launcherY = new double[LAUNCHERS];
    private final int[] spread = new int[LAUNCHERS];
    private boolean dcp, heal, hydro;
    private String message;
    private final List<String> notes = new ArrayList<>();

    public Command(int gear, int rudderGear) {
        if (gear < Ship.MIN_GEAR || gear > Ship.MAX_GEAR)
            throw new IllegalArgumentException("gear " + gear + " is not in " + Ship.MIN_GEAR + ".." + Ship.MAX_GEAR);
        if (rudderGear < Ship.MIN_RUDDER_GEAR || rudderGear > Ship.MAX_RUDDER_GEAR)
            throw new IllegalArgumentException("rudder " + rudderGear + " is not in " + Ship.MIN_RUDDER_GEAR + ".." + Ship.MAX_RUDDER_GEAR);
        this.gear = gear;
        this.rudderGear = rudderGear;
    }

    private Command copy() {
        Command c = new Command(gear, rudderGear);
        System.arraycopy(turretOrder, 0, c.turretOrder, 0, TURRETS);
        System.arraycopy(turretX, 0, c.turretX, 0, TURRETS);
        System.arraycopy(turretY, 0, c.turretY, 0, TURRETS);
        System.arraycopy(ammo, 0, c.ammo, 0, TURRETS);
        System.arraycopy(launcherOrder, 0, c.launcherOrder, 0, LAUNCHERS);
        System.arraycopy(launcherX, 0, c.launcherX, 0, LAUNCHERS);
        System.arraycopy(launcherY, 0, c.launcherY, 0, LAUNCHERS);
        System.arraycopy(spread, 0, c.spread, 0, LAUNCHERS);
        c.dcp = dcp;
        c.heal = heal;
        c.hydro = hydro;
        c.message = message;
        c.notes.addAll(notes);
        return c;
    }

    // ------------------------------------------------------------------ builders (tests and Java bots); each returns a copy

    /** Turret t traverses towards (x, y) (rounded to 0.01 m). */
    public Command aim(int t, double x, double y) {
        return turret(t, AIM, x, y);
    }

    /** Turret t fires at (x, y) (rounded to 0.01 m) at the start of the turn if it can, and traverses towards it. */
    public Command fire(int t, double x, double y) {
        return turret(t, FIRE, x, y);
    }

    private Command turret(int t, int kind, double x, double y) {
        checkIndex(t, TURRETS);
        Command c = copy();
        c.turretOrder[t] = kind;
        c.turretX[t] = coord(x);
        c.turretY[t] = coord(y);
        return c;
    }

    public Command ammo(int t, Ammo a) {
        checkIndex(t, TURRETS);
        Command c = copy();
        c.ammo[t] = Objects.requireNonNull(a);
        return c;
    }

    public Command torpedoAim(int l, double x, double y) {
        checkIndex(l, LAUNCHERS);
        Command c = copy();
        c.launcherOrder[l] = AIM;
        c.launcherX[l] = coord(x);
        c.launcherY[l] = coord(y);
        return c;
    }

    public Command torpedo(int l, double x, double y, int spreadDeg) {
        checkIndex(l, LAUNCHERS);
        if (spreadDeg != SPREADS[0] && spreadDeg != SPREADS[1]) throw new IllegalArgumentException("spread " + spreadDeg);
        Command c = copy();
        c.launcherOrder[l] = FIRE;
        c.launcherX[l] = coord(x);
        c.launcherY[l] = coord(y);
        c.spread[l] = spreadDeg;
        return c;
    }

    public Command useDcp() {
        Command c = copy();
        c.dcp = true;
        return c;
    }

    public Command useHeal() {
        Command c = copy();
        c.heal = true;
        return c;
    }

    public Command useHydro() {
        Command c = copy();
        c.hydro = true;
        return c;
    }

    public Command message(String text) {
        Command c = copy();
        c.message = cleanMessage(text);
        return c;
    }

    private static void checkIndex(int k, int n) {
        if (k < 0 || k >= n) throw new IllegalArgumentException("index " + k + " is not in 0.." + (n - 1));
    }

    private static double coord(double v) {
        if (!Double.isFinite(v) || Math.abs(v) > COORD_MAX) throw new IllegalArgumentException("coordinate " + v);
        return Num.round(v, Num.POS);
    }

    /** Trimmed and cut to MESSAGE_MAX code points (a cut never splits a surrogate pair, e.g. an emoji). */
    private static String cleanMessage(String text) {
        String m = text.trim();
        return m.codePointCount(0, m.length()) <= MESSAGE_MAX ? m : m.substring(0, m.offsetByCodePoints(0, MESSAGE_MAX));
    }

    // ------------------------------------------------------------------ accessors

    public int gear() {
        return gear;
    }

    public int rudderGear() {
        return rudderGear;
    }

    /** NONE, AIM or FIRE for turret t. */
    public int turretOrder(int t) {
        return turretOrder[t];
    }

    public double turretX(int t) {
        return turretX[t];
    }

    public double turretY(int t) {
        return turretY[t];
    }

    /** Shell type ordered for turret t, or null. */
    public Ammo ammo(int t) {
        return ammo[t];
    }

    /** NONE, AIM or FIRE for launcher l. */
    public int launcherOrder(int l) {
        return launcherOrder[l];
    }

    public double launcherX(int l) {
        return launcherX[l];
    }

    public double launcherY(int l) {
        return launcherY[l];
    }

    /** Spread in degrees of a TORP order (0 otherwise). */
    public int spread(int l) {
        return spread[l];
    }

    public boolean dcp() {
        return dcp;
    }

    public boolean heal() {
        return heal;
    }

    public boolean hydro() {
        return hydro;
    }

    /** The message, or null. */
    public String message() {
        return message;
    }

    /** Parsing notes (ignored duplicate orders), for the game summary. */
    public List<String> notes() {
        return Collections.unmodifiableList(notes);
    }

    // ------------------------------------------------------------------ parsing

    /** Parse one line; throws IllegalArgumentException with a message fit for the game summary. */
    public static Command parse(String line) {
        if (line == null) throw new IllegalArgumentException("missing line");
        if (line.startsWith("\uFEFF")) line = line.substring(1); // a byte order mark (some UTF-8 writers start with one) is ignored
        String body = line, msg = null;
        int m = indexOfWord(line, "MSG");
        if (m >= 0) {
            body = line.substring(0, m);
            msg = line.substring(m + 3);
        }
        String[] t = body.trim().split("[ \\t]+");
        if (t.length < 2 || t[0].isEmpty())
            throw new IllegalArgumentException("expected '<gear> <rudder> [actions]' but got '" + clip(line) + "'");
        Command c = new Command(integer(t[0], "gear"), integer(t[1], "rudder"));
        boolean[] seenTurret = new boolean[TURRETS], seenAmmo = new boolean[TURRETS], seenLauncher = new boolean[LAUNCHERS];
        int i = 2;
        while (i < t.length) {
            String k = t[i];
            switch (k) {
                case "AIM", "FIRE" -> {
                    need(t, i, 3, k);
                    int tu = index(t[i + 1], TURRETS, k);
                    double x = number(t[i + 2]), y = number(t[i + 3]);
                    if (seenTurret[tu]) c.notes.add("duplicate order for turret " + tu + " ignored: " + k);
                    else {
                        seenTurret[tu] = true;
                        c.turretOrder[tu] = k.equals("AIM") ? AIM : FIRE;
                        c.turretX[tu] = x;
                        c.turretY[tu] = y;
                    }
                    i += 4;
                }
                case "AMMO" -> {
                    need(t, i, 2, k);
                    int tu = index(t[i + 1], TURRETS, k);
                    Ammo a;
                    if (t[i + 2].equals("AP")) a = Ammo.AP;
                    else if (t[i + 2].equals("HE")) a = Ammo.HE;
                    else throw new IllegalArgumentException("AMMO expects AP or HE but got '" + clip(t[i + 2]) + "'");
                    if (seenAmmo[tu]) c.notes.add("duplicate AMMO for turret " + tu + " ignored");
                    else {
                        seenAmmo[tu] = true;
                        c.ammo[tu] = a;
                    }
                    i += 3;
                }
                case "TAIM", "TORP" -> {
                    boolean fire = k.equals("TORP");
                    need(t, i, fire ? 4 : 3, k);
                    int l = index(t[i + 1], LAUNCHERS, k);
                    double x = number(t[i + 2]), y = number(t[i + 3]);
                    int s = 0;
                    if (fire) {
                        s = integer(t[i + 4], "spread");
                        if (s != SPREADS[0] && s != SPREADS[1])
                            throw new IllegalArgumentException("TORP spread must be " + SPREADS[0] + " or " + SPREADS[1] + " but got " + s);
                    }
                    if (seenLauncher[l]) c.notes.add("duplicate order for launcher " + l + " ignored: " + k);
                    else {
                        seenLauncher[l] = true;
                        c.launcherOrder[l] = fire ? FIRE : AIM;
                        c.launcherX[l] = x;
                        c.launcherY[l] = y;
                        c.spread[l] = s;
                    }
                    i += fire ? 5 : 4;
                }
                case "DCP" -> {
                    if (c.dcp) c.notes.add("duplicate DCP ignored");
                    c.dcp = true;
                    i++;
                }
                case "HEAL" -> {
                    if (c.heal) c.notes.add("duplicate HEAL ignored");
                    c.heal = true;
                    i++;
                }
                case "HYDRO" -> {
                    if (c.hydro) c.notes.add("duplicate HYDRO ignored");
                    c.hydro = true;
                    i++;
                }
                default -> throw new IllegalArgumentException("unknown action '" + clip(k) + "'");
            }
        }
        if (msg != null) c.message = cleanMessage(msg);
        return c;
    }

    /** Position of the word w in the line (a token on its own: start of line or after white space, then white space or end). */
    private static int indexOfWord(String line, String w) {
        int from = 0;
        while (true) {
            int p = line.indexOf(w, from);
            if (p < 0) return -1;
            boolean startOk = p == 0 || line.charAt(p - 1) == ' ' || line.charAt(p - 1) == '\t';
            int e = p + w.length();
            boolean endOk = e == line.length() || line.charAt(e) == ' ' || line.charAt(e) == '\t';
            if (startOk && endOk) return p;
            from = p + 1;
        }
    }

    private static void need(String[] t, int i, int args, String k) {
        if (i + args >= t.length) throw new IllegalArgumentException(k + " needs " + args + " arguments");
    }

    private static int integer(String s, String what) {
        if (!INTEGER.matcher(s).matches()) throw new IllegalArgumentException(what + " must be an integer but got '" + clip(s) + "'");
        return Integer.parseInt(s);
    }

    private static int index(String s, int n, String k) {
        int v = integer(s, k + " index");
        if (v < 0 || v >= n) throw new IllegalArgumentException(k + " index must be 0.." + (n - 1) + " but got " + v);
        return v;
    }

    /** A coordinate: decimal number, finite, |v| &lt;= COORD_MAX, rounded to 0.01 m. */
    private static double number(String s) {
        if (!NUMBER.matcher(s).matches()) throw new IllegalArgumentException("expected a number but got '" + clip(s) + "'");
        double v = Double.parseDouble(s);
        if (!Double.isFinite(v) || Math.abs(v) > COORD_MAX) throw new IllegalArgumentException("coordinate out of range: " + clip(s));
        return Num.round(v, Num.POS);
    }

    /**
     * Parse the lines of one player, one per ship of the fleet, in fleet order. Lines of sunk ships (skip[i]) are
     * not validated: their content is ignored.
     */
    public static Command[] parseAll(List<String> lines, int ships, boolean[] skip) {
        if (lines.size() != ships)
            throw new IllegalArgumentException("expected " + ships + " lines but got " + lines.size());
        // parseAll also serves direct simulation and replay, with no runner buffer.
        // Count all three line endings and even the skipped rows of sunk ships.
        int remaining = ANSWER_BYTES;
        for (String line : lines) {
            if (line == null || line.indexOf('\n') >= 0) throw new IllegalArgumentException("expected one line per ship");
            if (line.length() >= remaining || (remaining -= 1 + line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length) < 0)
                throw new IllegalArgumentException("answer exceeds " + ANSWER_BYTES + " bytes");
        }
        Command[] out = new Command[ships];
        for (int i = 0; i < ships; i++) {
            if (skip != null && skip[i]) {
                out[i] = STOP;
                continue;
            }
            try {
                out[i] = parse(lines.get(i));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("line " + (i + 1) + ": " + e.getMessage());
            }
        }
        return out;
    }

    /** {@link #parseAll(List, int, boolean[])} validating every line. */
    public static Command[] parseAll(List<String> lines, int ships) {
        return parseAll(lines, ships, null);
    }

    private static String clip(String s) {
        return s.length() <= 40 ? s : s.substring(0, 40) + "...";
    }

    // ------------------------------------------------------------------ printing and equality

    /** The order as an output line (coordinates with 2 decimals); parse(toString()) equals this command. */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(gear).append(' ').append(rudderGear);
        for (int t = 0; t < TURRETS; t++) {
            if (turretOrder[t] != NONE)
                sb.append(turretOrder[t] == AIM ? " AIM " : " FIRE ").append(t).append(' ')
                    .append(Num.fmt(turretX[t], Num.POS)).append(' ').append(Num.fmt(turretY[t], Num.POS));
        }
        for (int t = 0; t < TURRETS; t++) if (ammo[t] != null) sb.append(" AMMO ").append(t).append(' ').append(ammo[t]);
        for (int l = 0; l < LAUNCHERS; l++) {
            if (launcherOrder[l] == NONE) continue;
            sb.append(launcherOrder[l] == AIM ? " TAIM " : " TORP ").append(l).append(' ')
                .append(Num.fmt(launcherX[l], Num.POS)).append(' ').append(Num.fmt(launcherY[l], Num.POS));
            if (launcherOrder[l] == FIRE) sb.append(' ').append(spread[l]);
        }
        if (dcp) sb.append(" DCP");
        if (heal) sb.append(" HEAL");
        if (hydro) sb.append(" HYDRO");
        if (message != null) sb.append(" MSG ").append(message);
        return sb.toString();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Command c)) return false;
        return gear == c.gear && rudderGear == c.rudderGear && Arrays.equals(turretOrder, c.turretOrder)
            && Arrays.equals(turretX, c.turretX) && Arrays.equals(turretY, c.turretY) && Arrays.equals(ammo, c.ammo)
            && Arrays.equals(launcherOrder, c.launcherOrder) && Arrays.equals(launcherX, c.launcherX)
            && Arrays.equals(launcherY, c.launcherY) && Arrays.equals(spread, c.spread) && dcp == c.dcp
            && heal == c.heal && hydro == c.hydro && Objects.equals(message, c.message);
    }

    @Override
    public int hashCode() {
        return Objects.hash(gear, rudderGear, Arrays.hashCode(turretOrder), Arrays.hashCode(turretX),
            Arrays.hashCode(turretY), Arrays.hashCode(ammo), Arrays.hashCode(launcherOrder), Arrays.hashCode(launcherX),
            Arrays.hashCode(launcherY), Arrays.hashCode(spread), dcp, heal, hydro, message);
    }
}
