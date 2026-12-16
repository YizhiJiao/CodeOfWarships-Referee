package cow.sim.gun;

import cow.sim.Num;

/** Everything the gun library knows about one ship type (one block of gun_ships.txt plus its tables). */
public final class GunShip {
    public final String name;
    public final TargetSpec target;
    /** Calibre (mm) and max range (m) of the main battery. */
    public final double calibre, maxRange;
    public final Dispersion dispersion;
    public final ShellSpec ap, he;
    /** Mounts in file order: main turrets (kind 'G') first, then torpedo launchers ('T'). */
    public final MountSpec[] mounts;

    public GunShip(String name, TargetSpec target, double calibre, double maxRange, Dispersion dispersion,
                   ShellSpec ap, ShellSpec he, MountSpec[] mounts) {
        this.name = name;
        this.target = target;
        this.calibre = calibre;
        this.maxRange = maxRange;
        this.dispersion = dispersion;
        this.ap = ap;
        this.he = he;
        this.mounts = mounts.clone();
    }

    public ShellSpec shell(Ammo ammo) {
        return ammo == Ammo.AP ? ap : he;
    }

    /** Main turrets ('G'), in file order. */
    public MountSpec[] turrets() {
        return select('G');
    }

    /** Torpedo launchers ('T'), in file order (empty except for the destroyer). */
    public MountSpec[] launchers() {
        return select('T');
    }

    private MountSpec[] select(char kind) {
        int n = 0;
        for (MountSpec m : mounts) if (m.kind == kind) n++;
        MountSpec[] r = new MountSpec[n];
        n = 0;
        for (MountSpec m : mounts) if (m.kind == kind) r[n++] = m;
        return r;
    }

    /**
     * Fire one main turret: the salvo leaves from the mount's world position for the ship pose at t = 0,
     * rounded to 0.01 m using the signed offset from the ship centre with
     * {@link Num#offset} (the origin printed in the in-flight shell list, at the position precision, is
     * exactly the one the referee uses; the rounding moves it by at most 5 mm).
     * The caller has already checked {@link Turret#fire} (arc, traverse, loading).
     */
    public Salvo fire(MountSpec turret, Ammo ammo, double shipX, double shipY, double hx, double hy,
                      double aimX, double aimY) {
        double ox = Num.offset(shipX, turret.forward * hx), oy = Num.offset(shipY, turret.forward * hy);
        return new Salvo(shell(ammo), dispersion, turret.barrels, ox, oy, aimX, aimY);
    }
}
