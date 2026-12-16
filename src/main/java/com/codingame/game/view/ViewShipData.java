// Generated ship data. Keep these constants in sync with the referee resources.
package com.codingame.game.view;

/**
 * Display-only ship data for the viewer: names, hardpoint positions and heights,
 * traverse arcs, dead zones and rates in degrees, launcher spreads and the dispersion formula parameters.
 * The referee uses its own constants. {@link ViewRecorder} checks at start-up that the
 * values it shares with the gun data (forward positions, rest directions, barrels, arc and dead-zone cosines, traverse
 * steps, dispersion) agree, and takes everything else from the data the referee plays with.
 */
public final class ViewShipData {
    private ViewShipData() {
    }

    /** A hardpoint: forward and lateral position (m), height above the waterline (m), rest yaw (degrees clockwise
     * from the bow), traverse rate (deg/s), arc {min, max} relative to the yaw or null (free), dead zones
     * {{from, to}, ...} relative to the yaw, launcher spreads (degrees) or null. */
    public record Mount(String hardpoint, double forward, double lateral, double height, double yawDeg, double rate,
                        double[] arc, double[][] dead, double[] spread) {
    }

    /** One ship type: names, dispersion (slope m per km, base m, taper m, delim, vertical ratios at 0, delim, max;
     * sigma) and the hardpoints in gun_ships.txt order (main turrets, then torpedo launchers). */
    public record Type(String name, String species, double slope, double base, double taper, double delim,
                       double[] ratio, double sigma, Mount[] mounts) {
    }

    /** By ShipType ordinal (BB, CA, DD). */
    public static final Type[] TYPES = {
        new Type("BB", "Battleship", 10.0, 60.0, 5000.0, 0.5, new double[] {0.2, 0.5, 0.6}, 1.9, new Mount[] {
            new Mount("HP_AGM_1", 121.365, 0.0, 13.641, 0.0, 4.0, new double[] {-150.0, 150.0}, new double[][] {}, null),
            new Mount("HP_AGM_2", 76.455, 0.0, 19.098, 0.0, 4.0, new double[] {-142.5, 142.5}, new double[][] {}, null),
            new Mount("HP_AGM_3", -132.567, 0.0, 14.403, 180.0, 4.0, new double[] {-148.0, 148.0}, new double[][] {}, null)
        }),
        new Type("CA", "Cruiser", 6.9, 33.0, 4000.0, 0.5, new double[] {0.2, 0.5, 0.6}, 2.05, new Mount[] {
            new Mount("HP_AGM_1", 118.2975, 0.0, 15.012, 0.0, 6.0, new double[] {-149.0, 149.0}, new double[][] {}, null),
            new Mount("HP_AGM_2", 88.9095, 0.0, 20.394, 0.0, 6.0, new double[] {-149.0, 149.0}, new double[][] {}, null),
            new Mount("HP_AGM_3", -113.4855, 0.0, 15.321, 180.0, 6.0, new double[] {-150.0, 150.0}, new double[][] {}, null)
        }),
        new Type("DD", "Destroyer", 7.5, 15.0, 4000.0, 0.5, new double[] {0.2, 0.5, 0.6}, 2.0, new Mount[] {
            new Mount("HP_AGM_1", 82.527, 0.0, 9.879, 0.0, 25.0, new double[] {-146.0, 146.0}, new double[][] {}, null),
            new Mount("HP_AGM_2", 63.597, 0.0, 13.224, 0.0, 25.0, new double[] {-144.0, 144.0}, new double[][] {}, null),
            new Mount("HP_AGM_3", -84.606, 0.0, 5.682, 180.0, 25.0, new double[] {-151.0, 151.0}, new double[][] {}, null),
            new Mount("HP_AGT_1", 5.292, 0.0, 11.034, 0.0, 25.0, new double[] {-128.0, 128.0}, new double[][] {new double[] {-50.0, 50.0}}, new double[] {6.0, 20.0}),
            new Mount("HP_AGT_2", -65.811, 0.0, 10.29, 0.0, 25.0, null, new double[][] {new double[] {-51.0, 51.0}, new double[] {145.0, -145.0}}, new double[] {6.0, 20.0})
        })
    };
}
