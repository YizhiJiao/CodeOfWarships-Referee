package cow.sim.gun;

/**
 * Damage coefficient of one shell hit. Only + - * / and sqrt.
 *
 * <p>Armour at the hit point: superstructure body: armourSuper; hull with |x| &gt;= a * 0.5: armourBow
 * (bow and stern, side and deck); hull with |x| &lt; a * 0.5: armourMid. Overmatch: calibre &gt; 14.3 * armour.
 *
 * <p><b>HE:</b> penetration &gt;= armour: {@link Kind#PEN}, coefficient 0.33, can start a fire; otherwise
 * {@link Kind#SHATTER}, 0. Never citadel, overpenetration or ricochet.
 *
 * <p><b>AP</b>, in this order:
 * <ol>
 * <li>superstructure: {@link Kind#OVERPEN} 0.1;
 * <li>destroyer target: {@link Kind#OVERPEN} 0.1 everywhere;
 * <li>bow/stern: overmatch: {@link Kind#PEN} 0.33, else {@link Kind#RICOCHET} 0;
 * <li>mid-section deck (top hit): {@link Kind#PEN} 0.33;
 * <li>mid-section side: cosI = sqrt(cos2). Non-ricochet fraction f = 1 on overmatch; otherwise f = 1 if
 *     cosI &gt;= cosRicochetStart, f = 0 if cosI &lt;= cosRicochetAlways, else
 *     f = (cosI - cosRicochetAlways) / (cosRicochetStart - cosRicochetAlways). This interpolates linearly in
 *     cos(incidence) between the two official angles instead of linearly in the angle, so that no inverse
 *     trigonometry is needed (the two agree at both ends; in between the difference is at most 0.026 of f for
 *     45/60 degrees and 0.009 for 60/67.5).
 *     The non-ricochet part is a {@link Kind#CITADEL} (1.0) if the target has a citadel,
 *     z &lt;= citadelTop + b * tanFall and pen * cosI &gt;= citadelBelt; otherwise {@link Kind#PEN} (0.33).
 *     Coefficient = f * (1.0 or 0.33); kind = the non-ricochet kind if f &gt; 0, else {@link Kind#RICOCHET}.
 * </ol>
 * AP never starts fires.
 */
public final class Damage {
    public static final double K_OVERPEN = 0.1, K_PEN = 0.33, K_CITADEL = 1.0;
    /** Overmatch: calibre &gt; OVERMATCH * armour (mm). */
    public static final double OVERMATCH = 14.3;

    private Damage() {
    }

    /** Result of one hit. Mutable to avoid allocation. */
    public static final class Outcome {
        public Kind kind;
        /** Fraction of the nominal damage. */
        public double coef;
        /** AP mid-section side hits: non-ricochet fraction f; 1 for every other hit. */
        public double nonRicochet;
        /** HE hit that deals damage (it may start a fire). */
        public boolean fire;
    }

    /** Armour at the hit point, mm. */
    public static double armourAt(TargetSpec t, Hit hit) {
        if (hit.body == Hit.SUPERSTRUCTURE) return t.armourSuper();
        return Math.abs(hit.x) >= t.a() * 0.5 ? t.armourBow() : t.armourMid();
    }

    public static boolean overmatch(double calibre, double armour) {
        return calibre > OVERMATCH * armour;
    }

    /**
     * @param shell   the shell
     * @param pen     penetration (mm): {@link ShellSpec#penetration} of the salvo's lookup
     * @param tanFall tan of the fall angle of the salvo
     * @param t       target
     * @param hit     a hit from {@link HitTest} (hit.hit true)
     * @param out     result
     */
    public static void evaluate(ShellSpec shell, double pen, double tanFall, TargetSpec t, Hit hit, Outcome out) {
        out.nonRicochet = 1.0;
        out.fire = false;
        if (shell.ammo() == Ammo.HE) {
            if (pen >= armourAt(t, hit)) {
                out.kind = Kind.PEN;
                out.coef = K_PEN;
                out.fire = true;
            } else {
                out.kind = Kind.SHATTER;
                out.coef = 0.0;
            }
            return;
        }
        if (hit.body == Hit.SUPERSTRUCTURE || t.isDestroyer()) {
            out.kind = Kind.OVERPEN;
            out.coef = K_OVERPEN;
            return;
        }
        if (Math.abs(hit.x) >= t.a() * 0.5) {
            if (overmatch(shell.calibre(), t.armourBow())) {
                out.kind = Kind.PEN;
                out.coef = K_PEN;
            } else {
                out.kind = Kind.RICOCHET;
                out.coef = 0.0;
                out.nonRicochet = 0.0;
            }
            return;
        }
        if (hit.top) {
            out.kind = Kind.PEN;
            out.coef = K_PEN;
            return;
        }
        double cosI = Math.sqrt(hit.cos2);
        double f;
        if (overmatch(shell.calibre(), t.armourMid())) f = 1.0;
        else if (cosI >= shell.cosRicochetStart()) f = 1.0;
        else if (cosI <= shell.cosRicochetAlways()) f = 0.0;
        else f = (cosI - shell.cosRicochetAlways()) / (shell.cosRicochetStart() - shell.cosRicochetAlways());
        boolean citadel = t.hasCitadel() && hit.z <= t.citadelTop() + t.b() * tanFall && pen * cosI >= t.citadelBelt();
        double k = citadel ? K_CITADEL : K_PEN;
        out.nonRicochet = f;
        out.coef = f * k;
        out.kind = f > 0.0 ? (citadel ? Kind.CITADEL : Kind.PEN) : Kind.RICOCHET;
    }
}
