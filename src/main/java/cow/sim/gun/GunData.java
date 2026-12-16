package cow.sim.gun;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The referee loads the original decimal resources. ReferenceTables encodes the numeric tables losslessly.
 * The referee computes with exactly the doubles the players parse.
 *
 * <ul>
 * <li>{@value #BALLISTICS}: the six ballistic tables;
 * <li>{@value #DISPERSION}: the 32 base dispersion points of each ship;
 * <li>{@value #SHIPS}: target geometry, armour, citadel, fire coefficient, calibre, max range, dispersion
 *     formula parameters, shell constants and mounts of each ship.
 * </ul>
 * For the data formats, see
 * {@link BallisticTable}, {@link Dispersion}, {@link MountSpec}. Tokens are separated by white space; the
 * parser reads tokens, so the line structure is only for the reader.
 */
public final class GunData {
    public static final String BALLISTICS = "gun_ballistics.txt", DISPERSION = "gun_dispersion.txt",
        SHIPS = "gun_ships.txt";

    /** The original texts, before the reference block is encoded. */
    public final String ballisticsText, dispersionText, shipsText;
    private final GunShip[] ships;
    private final Map<String, GunShip> byName = new HashMap<>();

    private GunData(String ballisticsText, String dispersionText, String shipsText, GunShip[] ships) {
        this.ballisticsText = ballisticsText;
        this.dispersionText = dispersionText;
        this.shipsText = shipsText;
        this.ships = ships;
        for (GunShip s : ships) byName.put(s.name, s);
    }

    public int shipCount() {
        return ships.length;
    }

    /** Ship by file order (BB, CA, DD = cow.sim.ShipType order). */
    public GunShip ship(int index) {
        return ships[index];
    }

    /** Ship by name (BB, CA, DD = cow.sim.ShipType names). */
    public GunShip ship(String name) {
        GunShip s = byName.get(name);
        if (s == null) throw new IllegalArgumentException("no gun data for " + name);
        return s;
    }

    /** Folder of the generated resources on the class path (referee/src/main/resources/data). */
    public static final String RESOURCE_DIR = "/data/";

    /** Load the three resources from the class path (/data/gun_ballistics.txt, ...). */
    public static GunData load() {
        return parse(resource(BALLISTICS), resource(DISPERSION), resource(SHIPS));
    }

    /** Read a generated class path resource (in {@link #RESOURCE_DIR}) as text. */
    public static String resource(String name) {
        try (InputStream in = GunData.class.getResourceAsStream(RESOURCE_DIR + name)) {
            if (in == null) throw new IllegalStateException("missing resource " + RESOURCE_DIR + name);
            return new String(in.readAllBytes(), StandardCharsets.US_ASCII);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read resource " + RESOURCE_DIR + name, e);
        }
    }

    public static GunData parse(String ballisticsText, String dispersionText, String shipsText) {
        // Ballistic tables.
        Tokens tb = new Tokens(ballisticsText);
        Map<String, BallisticTable> tables = new HashMap<>();
        int nTables = tb.nextInt();
        for (int k = 0; k < nTables; k++) {
            String ship = tb.next();
            Ammo ammo = Ammo.valueOf(tb.next());
            int rows = tb.nextInt();
            double[] d = new double[rows], t = new double[rows], ta = new double[rows], tf = new double[rows],
                c = new double[rows], pen = ammo == Ammo.AP ? new double[rows] : null;
            for (int i = 0; i < rows; i++) {
                d[i] = tb.nextDouble();
                t[i] = tb.nextDouble();
                ta[i] = tb.nextDouble();
                tf[i] = tb.nextDouble();
                c[i] = tb.nextDouble();
                if (pen != null) pen[i] = tb.nextDouble();
            }
            if (tables.put(ship + " " + ammo, new BallisticTable(ship, ammo, d, t, ta, tf, c, pen)) != null)
                throw new IllegalArgumentException("duplicate table " + ship + " " + ammo);
        }
        tb.end();

        // Base dispersion points.
        Tokens td = new Tokens(dispersionText);
        Map<String, double[][]> bases = new HashMap<>();
        int nDisp = td.nextInt();
        for (int k = 0; k < nDisp; k++) {
            String ship = td.next();
            int n = td.nextInt();
            if (n != Dispersion.BASE_POINTS) throw new IllegalArgumentException("need 32 base points for " + ship);
            double[] bc = new double[n], bd = new double[n];
            for (int i = 0; i < n; i++) {
                bc[i] = td.nextDouble();
                bd[i] = td.nextDouble();
            }
            bases.put(ship, new double[][] {bc, bd});
        }
        td.end();

        // Ship constants.
        Tokens ts = new Tokens(shipsText);
        int nShips = ts.nextInt();
        List<GunShip> list = new ArrayList<>();
        for (int k = 0; k < nShips; k++) {
            String name = ts.next();
            String cls = name; // the ship is named by its class (BB, CA, DD)
            ts.expect("hull");
            double a = ts.nextDouble(), b = ts.nextDouble(), deck = ts.nextDouble(), finder = ts.nextDouble();
            ts.expect("armour");
            double arS = ts.nextDouble(), arB = ts.nextDouble(), arM = ts.nextDouble();
            ts.expect("citadel");
            boolean hasCit = ts.nextInt() != 0;
            double citTop = ts.nextDouble(), citBelt = ts.nextDouble();
            ts.expect("fire");
            double fireCoef = ts.nextDouble();
            ts.expect("artillery");
            double calibre = ts.nextDouble(), maxRange = ts.nextDouble();
            ts.expect("dispersion");
            double iR = ts.nextDouble(), mR = ts.nextDouble(), iD = ts.nextDouble(), taper = ts.nextDouble(),
                r0 = ts.nextDouble(), rD = ts.nextDouble(), rM = ts.nextDouble(), delim = ts.nextDouble();
            ts.expect("ap");
            double apAlpha = ts.nextDouble(), cosS = ts.nextDouble(), cosA = ts.nextDouble();
            ts.expect("he");
            double heAlpha = ts.nextDouble(), hePen = ts.nextDouble(), fireChance = ts.nextDouble();
            ts.expect("mounts");
            int nm = ts.nextInt();
            MountSpec[] mounts = new MountSpec[nm];
            for (int m = 0; m < nm; m++) {
                String kind = ts.next();
                if (kind.length() != 1) throw new IllegalArgumentException("mount kind " + kind);
                double fwd = ts.nextDouble(), rest = ts.nextDouble();
                int barrels = ts.nextInt();
                double arcCos = ts.nextDouble(), arcSin = ts.nextDouble(), q = ts.nextDouble();
                int nd = ts.nextInt();
                boolean[] back = new boolean[nd];
                double[] cos = new double[nd];
                for (int z = 0; z < nd; z++) {
                    String type = ts.next();
                    if (!type.equals("F") && !type.equals("B"))
                        throw new IllegalArgumentException("dead zone type " + type);
                    back[z] = type.equals("B");
                    cos[z] = ts.nextDouble();
                }
                mounts[m] = new MountSpec(kind.charAt(0), fwd, rest, barrels, arcCos, arcSin, q, back, cos);
            }

            BallisticTable apT = tables.get(name + " AP"), heT = tables.get(name + " HE");
            double[][] base = bases.get(name);
            if (apT == null || heT == null || base == null)
                throw new IllegalArgumentException("missing tables or dispersion points for " + name);
            if (apT.maxRange() != maxRange || heT.maxRange() != maxRange)
                throw new IllegalArgumentException(name + ": table max range differs from the artillery max range");
            TargetSpec target = new TargetSpec(name, cls, a, b, deck, finder, arS, arB, arM, hasCit, citTop, citBelt,
                fireCoef);
            Dispersion disp = new Dispersion(name, iR, mR, iD, taper, r0, rD, rM, delim, maxRange, base[0], base[1]);
            ShellSpec ap = new ShellSpec(name, Ammo.AP, apAlpha, calibre, 0.0, 0.0, cosS, cosA, apT);
            ShellSpec he = new ShellSpec(name, Ammo.HE, heAlpha, calibre, hePen, fireChance, 0.0, 0.0, heT);
            list.add(new GunShip(name, target, calibre, maxRange, disp, ap, he, mounts));
        }
        ts.end();
        return new GunData(ballisticsText, dispersionText, shipsText, list.toArray(new GunShip[0]));
    }

    /** Minimal white-space tokenizer. */
    private static final class Tokens {
        private final String s;
        private int pos;

        Tokens(String s) {
            this.s = s;
        }

        String next() {
            int n = s.length();
            while (pos < n && Character.isWhitespace(s.charAt(pos))) pos++;
            if (pos >= n) throw new IllegalArgumentException("unexpected end of gun data");
            int start = pos;
            while (pos < n && !Character.isWhitespace(s.charAt(pos))) pos++;
            return s.substring(start, pos);
        }

        int nextInt() {
            return Integer.parseInt(next());
        }

        double nextDouble() {
            return Double.parseDouble(next());
        }

        void expect(String word) {
            String w = next();
            if (!w.equals(word)) throw new IllegalArgumentException("expected '" + word + "' in gun data, got '" + w + "'");
        }

        void end() {
            int n = s.length();
            while (pos < n && Character.isWhitespace(s.charAt(pos))) pos++;
            if (pos != n) throw new IllegalArgumentException("trailing data in gun data");
        }
    }
}
