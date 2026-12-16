package cow.sim;

import cow.sim.gun.GunData;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Immutable per-process tables shared by every seat. The game row can vary with the rules. */
final class ReferenceTables {
    private ReferenceTables() {}

    private static final List<String> CONSTANTS = StaticData.lines(StaticData.get().constantsText);
    private static final List<String> TABLES = makeTables(StaticData.get().guns);

    static void append(List<String> out, String gameLine) {
        // Outer count covers the game and constant rows plus all four inner counts.
        out.add(Integer.toString(2 + CONSTANTS.size() + TABLES.size()));
        out.add(Integer.toString(1 + CONSTANTS.size()));
        out.add(gameLine);
        out.addAll(CONSTANTS);
        out.addAll(TABLES);
    }

    private static List<String> makeTables(GunData data) {
        List<String> out = new ArrayList<>();
        for (List<String> rows : List.of(StaticData.lines(data.shipsText),
                pack(data.dispersionText, 0, 6, 6), pack(data.ballisticsText, 4, 2, 6, 8, 8, 3, 2))) {
            out.add(Integer.toString(rows.size()));
            out.addAll(rows);
        }
        return List.copyOf(out);
    }

    // Keep each header on its own line. A row never straddles the stub's line buffer.
    // Integers are exact, including at the two irregular endpoints of each table.
    private static List<String> pack(String source, int order, int... decimals) {
        Iterator<String> input = StaticData.lines(source).iterator();
        List<String> out = new ArrayList<>();
        int count = Integer.parseInt(input.next());
        out.add(Integer.toString(count));
        for (int t = 0; t < count; t++) {
            String header = input.next();
            out.add(header);
            int rows = Integer.parseInt(header.substring(header.lastIndexOf(' ') + 1));
            long[][] previous = new long[decimals.length][order];
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < rows; i++) {
                String[] fields = input.next().split(" +");
                StringBuilder row = new StringBuilder();
                for (int j = 0; j < fields.length; j++) {
                    long value = new BigDecimal(fields[j]).movePointRight(decimals[j]).longValueExact();
                    // Inverse: four running sums per column, reset to zero at each header.
                    for (int k = 0; k < order; k++) {
                        long old = previous[j][k];
                        previous[j][k] = value;
                        value = Math.subtractExact(value, old);
                    }
                    if (j > 0) row.append(' ');
                    row.append(value);
                }
                if (line.length() + 1 + row.length() > 240) {
                    out.add(line.toString());
                    line.setLength(0);
                }
                if (line.length() > 0) line.append(' ');
                line.append(row);
            }
            out.add(line.toString());
        }
        if (input.hasNext()) throw new IllegalArgumentException("Unexpected extra reference rows");
        return out;
    }
}
