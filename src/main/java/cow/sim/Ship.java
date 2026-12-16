package cow.sim;

import cow.sim.geo.Geo;
import cow.sim.geo.Island;
import cow.sim.gun.Ammo;
import cow.sim.gun.GunShip;
import cow.sim.gun.Turret;

/**
 * Mutable ship state, updated in place.
 *
 * <p>Conventions: x east, y south (screen coordinates), display metres. The heading (hx, hy) is a unit
 * vector; starboard (the ship's right) is (-hy, hx). Positive rudder, drift v and yaw rate r point to
 * starboard, which is clockwise on screen.
 *
 * <p>Motion: preserve the order of operations for reproducible simulation. Only + - * /, sqrt, abs, min, max and comparisons.
 * A turn is {@link #beginTurn}, {@link Game#SUBSTEPS} x {@link #substep}, then {@link #roundState}.
 *
 * <p>Weapons: three main turrets and, on the destroyer, two torpedo launchers, each a
 * {@link Turret} (direction in the ship frame) with a reload counter in turns. The game ({@link Game}) fires
 * them at the start of a turn and makes them traverse in every sub-step.
 */
public final class Ship {
    public static final int MIN_GEAR = -1, MAX_GEAR = 4;
    public static final int MIN_RUDDER_GEAR = -2, MAX_RUDDER_GEAR = 2;
    /** Main turrets per ship, torpedo launchers per destroyer. */
    public static final int TURRETS = Command.TURRETS, LAUNCHERS = Command.LAUNCHERS;
    /** Fire and flood nodes of every ship; the protocol prints one timer per node. */
    public static final int FIRE_NODES = 4, FLOOD_NODES = 2;
    /** Consumable indices: damage control party, repair party (heal), hydroacoustic search. */
    public static final int DCP = 0, HEAL = 1, HYDRO = 2, CONSUMABLES = 3;
    /** Rudder target of each rudder gear -2..2, as a fraction of full rudder (30 degrees). */
    private static final double[] RUDDER_TARGET = {-1.0, -0.5, 0.0, 0.5, 1.0};
    private static final double DT = ShipData.DT, HALF_DT = ShipData.HALF_DT;

    public final int id;
    public final int owner;
    public final ShipType type;
    /** Constants of the type from the player texts (ship_constants.txt, gun_ships.txt). */
    public final StaticData.ShipSpec spec;
    /** Gun data of the type (shells, dispersion, mounts). */
    public final GunShip gun;

    /** Position of the hull-ellipse centre, metres. */
    public double x, y;
    /** Heading, a unit vector (1e-6 precision after rounding; renormalised at the start of every turn). */
    public double hx, hy;
    /** Speed along the heading (negative astern) and drift towards starboard, m/s. */
    public double u, v;
    /** Yaw rate, rad/s, positive = clockwise on screen. */
    public double r;
    /** Rudder, fraction of full rudder, -1 (full port) .. 1 (full starboard). */
    public double rudder;
    /** Engine thrust per unit mass, m/s^2, positive ahead. */
    public double power;
    /**
     * Hit points: damage is subtracted unrounded as it happens during a turn; at the end of the turn
     * hp is rounded to 0.01 and the ship sinks if it is then &lt;= 0 (hp = 0).
     */
    public double hp;
    /** Ordered gear: -1 astern, 0 stop, 1..4 = 1/4, 1/2, 3/4, full. */
    public int gear;
    /** Ordered rudder gear: -2 full port, -1 half port, 0 centre, 1 half starboard, 2 full starboard. */
    public int rudderGear;
    public boolean alive = true;

    /**
     * Afloat and not sinking: alive and hp &gt; 0. A ship whose unrounded hp drops to 0 or below during a turn sinks at
     * the end of the turn (it cannot be repaired back above 0); until then it still moves but no longer takes part
     * in ship contacts or rams, and shells and torpedoes ignore it.
     */
    public boolean afloat() {
        return alive && hp > 0.0;
    }
    /** Damage taken from enemies during the current turn (used by capture: damaged ships lose half their progress). */
    public double damageThisTurn;

    /** Main turrets, in hardpoint order (HP_AGM_1..3). */
    public final Turret[] turrets = new Turret[TURRETS];
    /** Turns until each turret can fire again (0 = loaded: it can fire this turn). Starts at the reload time. */
    public final int[] reload = new int[TURRETS];
    /** Shell type each turret has loaded or is loading. */
    public final Ammo[] ammo = new Ammo[TURRETS];
    /** Torpedo launchers (destroyer: 2, others: none). */
    public final Turret[] launchers;
    /** Turns until each launcher can fire again. */
    public final int[] launcherReload;

    // League 2 and later: neutral values while locked.
    /** Remaining burn / flood time of each node, in sub-steps of 0.1 s (0 = not burning / not flooding). */
    public final int[] fireTicks = new int[FIRE_NODES], floodTicks = new int[FLOOD_NODES];
    /** Deterministic fire and flood accumulators, rounded to 1e-6 at the end of every turn. */
    public double fireAcc, floodAcc;
    /**
     * Per consumable (DCP, HEAL, HYDRO): charges left (-1 unlimited), active time left (sub-steps), cooldown (turns
     * until it can be used again, counted from activation; 0 = ready).
     */
    public final int[] consumableCharges = new int[CONSUMABLES], consumableActive = new int[CONSUMABLES],
        consumableCooldown = new int[CONSUMABLES];
    /**
     * Repair party: hit points the repair party can still restore. Every damage adds its
     * recoverable part (fires and floods 100 %, citadels 10 % / 33 %, everything else 50 %); healing takes from it.
     * Unrounded within a turn, rounded to 0.01 at the end of the turn like hp. Stays 0 while consumables are locked.
     */
    public double healPool;
    /**
     * League 3+: the enemy sees this ship at the end of the current turn ({@link Game} vision). Always true
     * before league 3, and for a sunk ship (its wreck is public).
     */
    public boolean detected = true;
    /** League 3: firing exposure left, sub-steps (20 s after firing the main guns). */
    public int bloomTicks;
    /** What the enemy last saw of this ship (league 3+): printed for it while the ship is hidden. */
    public final Sighting seen = new Sighting();
    /**
     * The motion was blocked at least once during the current turn: a sub-step that did not take the full candidate
     * (hard wall step 2 or later, an island), or a contact with another ship. For the viewer (interpolation).
     */
    public boolean blocked;

    /** Orders of the current turn (null: none), set by {@link Game#setCommands}. */
    Command orders;
    /** Message of the last order line (shown in the viewer), or null. */
    public String message;

    public Ship(int id, int owner, ShipType type, double x, double y, double hx, double hy) {
        this.id = id;
        this.owner = owner;
        this.type = type;
        this.x = x;
        this.y = y;
        this.hx = hx;
        this.hy = hy;
        this.hp = type.hp;
        this.spec = StaticData.get().ship(type);
        this.gun = spec.gun;
        var t = gun.turrets();
        for (int k = 0; k < TURRETS; k++) {
            turrets[k] = new Turret(t[k]);
            reload[k] = spec.gunReloadTurns; // Empty at the start, a full reload before the first salvo
            ammo[k] = Ammo.HE;
        }
        var l = gun.launchers();
        launchers = new Turret[l.length];
        launcherReload = new int[l.length];
        for (int k = 0; k < l.length; k++) {
            launchers[k] = new Turret(l[k]);
            launcherReload[k] = spec.torpedoReloadTurns;
        }
    }

    public Vec2 pos() {
        return new Vec2(x, y);
    }

    public Vec2 heading() {
        return new Vec2(hx, hy);
    }

    /** Maximum hit points. */
    public int maxHp() {
        return type.hp;
    }

    /**
     * Start of a turn: n = sqrt(hx hx + hy hy); hx = hx / n; hy = hy / n (the rounded heading is not unit); the
     * same for every mount direction ({@link Turret#beginTurn}).
     */
    public void beginTurn() {
        if (!alive) return;
        double n = Math.sqrt(hx * hx + hy * hy);
        hx = hx / n;
        hy = hy / n;
        for (Turret t : turrets) t.beginTurn();
        for (Turret t : launchers) t.beginTurn();
    }

    /**
     * One sub-step of {@link ShipData#DT} seconds: the motion model, then the hard wall.
     *
     * <p>The model gives the candidate state: rudder, engine power, then
     * u1, v1, r1, the heading turned by the Cayley rotation of r1, and the position moved with the new velocity
     * in the new frame. The wall then tries, each time with the whole hull ellipse:
     * <ol>
     * <li>the candidate: heading turned and position moved. Accepted if the hull is inside the map.
     * <li>no turn (the drift is kept): heading unchanged, r = 0, world velocity
     *     wx = u1 hx - v1 hy, wy = u1 hy + v1 hx, px = x + wx dt, py = y + wy dt. Accepted if the hull is inside,
     *     with u = u1, v = v1. (If step 1 was refused by an island rather than the map, the drift is dropped as
     *     before: v1 is replaced by 0 here and v = 0; see Islands below.)
     * <li>slide (step 2b): with the old heading's extents ex, ey, outX = (px - ex &lt; 0 or
     *     px + ex &gt; side) (the hull would cross the west or east wall), outY = (py - ey &lt; 0 or py + ey &gt; side)
     *     (north or south wall). Both tests use the step-2 position, so neither axis goes first. If exactly one is
     *     true, the velocity component across that wall is dropped and the rest goes back into the ship frame:
     *     outX gives px = x, u = wy hy, v = wy hx; outY gives py = y, u = wx hx, v = -wx hy. Accepted if the hull is
     *     inside, with r = 0. Both true (a corner): step 3.
     * <li>stop (step 3): position and heading unchanged, u = v = r = 0 and power = 0; the rudder keeps its new value.
     * </ol>
     * Rudder and engine power always take their new values, except that step 3 sets the power to 0. Step 1
     * tests the turn and the move together because a ship touching the wall that turns away while moving
     * along it swings one end of the hull towards the wall, and only the move in the same sub-step makes up
     * for it. Step 2 lets a ship go ahead or astern along its heading while the turn is blocked; step 2b lets it
     * slide along the wall it is pressed against, which is what gets a ship out of a corner (bow against one
     * wall, stern against the other: astern slides it along the second wall, away from the first).
     *
     * <p>With the push back in {@link #roundState} every sub-step starts with the hull inside, and step 2b keeps
     * each coordinate either inside its limits or at its current value, so step 2b always succeeds against one wall;
     * step 3 is reached only in a corner (both coordinates dropped) or as a safety net. Step 2b removes only the
     * velocity normal to the wall: a hull pressed straight into a wall (hy = 0 against the west wall, no drift) or
     * into a corner has u = v = 0 after every sub-step, so going astern takes it off at once; an oblique hull keeps
     * its speed along the wall and slides on.
     *
     * <p><b>Islands</b> (league 4): every pose a step tries must also keep the hull off every island
     * ({@link Geo#hullOverlapsAnyIsland}, strict overlap, in the step's order: map first, then islands). An island
     * gets no slide: if the step-2 pose is inside the map but overlaps an island, the ship stops (step 3). So a ship
     * whose turn would swing its hull into an island goes on straight (step 2), and one that would move into an
     * island stops dead (u = v = r = power = 0). Islands keep 1 km from the walls and from each other, more than the
     * longest hull, so a hull never touches a wall and an island, or two islands, at once. Going astern from a stop
     * always gets free: a convex hull that touches a convex island moving one way cannot overlap it moving straight
     * back the other way.
     *
     * @param side map side in metres
     */
    public void substep(double side) {
        substep(side, NO_ISLANDS);
    }

    private static final Island[] NO_ISLANDS = new Island[0];

    /** {@link #substep(double)} on a map with islands (league 4; an empty array before). */
    public void substep(double side, Island[] islands) {
        if (!alive) return;
        final MotionParams c = type.motion;

        // 1. Rudder moves towards its gear position at a constant rate.
        double target = RUDDER_TARGET[rudderGear - MIN_RUDDER_GEAR];
        if (rudder < target) rudder = Math.min(rudder + c.rudderStep, target);
        else if (rudder > target) rudder = Math.max(rudder - c.rudderStep, target);

        // 2. Engine governor. Forward thrust is capped (v1.1): full thrust with the rudder amidships, the gear's own
        //    power at full rudder (WoWs-ShipBuilder: full power x (gear speed / full speed)^2), linear in the rudder
        //    in between; full thrust for the stop and reverse gears. So a partial gear loses speed in a hard turn as
        //    in the game, while straight acceleration and the full gear are unchanged. At the gear speed it gives
        //    the thrust that holds it (straight drag + turning loss) if the cap allows.
        double vg = c.gearSpeed[gear - MIN_GEAR], u0 = u, v0 = v, r0 = r, d = rudder;
        double kd = u0 >= 0.0 ? c.dragFwd : c.dragBack;
        double cap = c.thrustFwd;
        if (vg > 0.0) {
            double q = vg / c.gearSpeed[MAX_GEAR - MIN_GEAR];
            double pg = c.thrustFwd * q * q;
            cap = pg + (c.thrustFwd - pg) * (1.0 - Math.abs(d));
        }
        boolean hold = false;
        if (u0 < vg) power = Math.min(Math.max(power, 0.0) + c.powerStepFwd, cap);
        else if (u0 > vg) power = Math.max(Math.min(power, 0.0) - c.powerStepBack, -c.thrustBack);
        else {
            double need = kd * u0 * Math.abs(u0) - v0 * r0;
            if (need > cap) power = cap;
            else if (need < -c.thrustBack) power = -c.thrustBack;
            else {
                power = need;
                hold = true;
            }
        }

        // 3. Speed: low-speed boost, drag, turning term v r; stops exactly at the gear speed when it crosses it.
        double u1;
        if (hold) u1 = u0;
        else {
            double p = power, t;
            if (p > 0.0 && u0 >= 0.0 && u0 < c.boostSpeedFwd) t = c.boostThrustFwd;
            else if (p < 0.0 && u0 <= 0.0 && u0 > -c.boostSpeedBack) t = -c.boostThrustBack;
            else t = p;
            double au = t - kd * u0 * Math.abs(u0) + v0 * r0;
            u1 = u0 + au * DT;
            if ((u0 < vg && u1 > vg) || (u0 > vg && u1 < vg)) u1 = vg;
        }

        // 4. Sway and yaw from the values at the start of the sub-step (rudder after step 1), then rest friction.
        double av = -(c.swayDampSpeed * Math.abs(u0) + c.swayDampConst) * v0 - u0 * r0;
        double ar = c.rudderMoment * d * u0 * Math.abs(u0) - (c.yawDampSpeed * Math.abs(u0) + c.yawDampConst) * r0;
        double v1 = towardZero(v0 + av * DT, c.swayStopStep);
        double r1 = towardZero(r0 + ar * DT, c.yawStopStep);

        // 5. Cayley rotation of the heading by the new yaw rate (no trigonometry).
        double q = r1 * HALF_DT, qq = q * q, den = 1.0 + qq;
        double cs = (1.0 - qq) / den, sn = (q + q) / den;
        double nx = cs * hx - sn * hy;
        double ny = cs * hy + sn * hx;

        // 6. Move with the new velocity in the new frame.
        double px = x + (u1 * nx - v1 * ny) * DT;
        double py = y + (u1 * ny + v1 * nx) * DT;

        // Hard wall, step 1: the full candidate (inside the map, then off every island).
        boolean candInside = hullInside(px, py, nx, ny, side);
        if (candInside && !onIsland(px, py, nx, ny, islands)) {
            x = px;
            y = py;
            hx = nx;
            hy = ny;
            u = u1;
            v = v1;
            r = r1;
            return;
        }
        blocked = true;
        // Step 2: no turn (old heading, r = 0), move with the new velocity in the old frame: world velocity
        // wx = u1 hx - dv hy, wy = u1 hy + dv hx. Step 1 refused by the map (a wall): dv = v1, the drift is kept.
        // Refused by an island (league 4, the candidate is inside the map): dv = 0, no
        // drift, straight along the old heading (unchanged; islands get no slide).
        double dv = candInside ? 0.0 : v1;
        double wx = u1 * hx - dv * hy, wy = u1 * hy + dv * hx;
        px = x + wx * DT;
        py = y + wy * DT;
        double ex = extentX(hx, hy), ey = extentY(hx, hy);
        boolean outX = px - ex < 0 || px + ex > side, outY = py - ey < 0 || py + ey > side;
        if (!outX && !outY) {
            // Inside the map: accepted unless it overlaps an island; an island gets no slide (step 3).
            if (!onIsland(px, py, hx, hy, islands)) {
                x = px;
                y = py;
                u = u1;
                v = dv;
                r = 0.0;
                return;
            }
        } else if (!(outX && outY)) {
            // Step 2b, slide: drop the world velocity component across the wall the hull
            // would cross (wx for the west and east walls, wy for the north and south walls), keep the component
            // along the wall and retry once, still without turn. The kept world velocity goes back into the ship
            // frame: x dropped: u = wy hy, v = wy hx; y dropped: u = wx hx, v = -wx hy. So a straight hit
            // (heading along the wall's normal, no drift) ends with u = v = 0, and an oblique hit keeps its whole
            // speed along the wall (in u and the drift v). Both dropped (a corner): step 3. The two tests use the
            // step-2 position and are independent (mirror-symmetric).
            double us, vs;
            if (outX) {
                px = x;
                us = wy * hy;
                vs = wy * hx;
            } else {
                py = y;
                us = wx * hx;
                vs = -wx * hy;
            }
            if (hullInside(px, py, hx, hy, side) && !onIsland(px, py, hx, hy, islands)) {
                x = px;
                y = py;
                u = us;
                v = vs;
                r = 0.0;
                return;
            }
        }
        // Step 3: stop where it is. The rudder keeps its new value; the engine has to build up power again.
        // Reached in a corner (both coordinates dropped) or against an island; otherwise only a safety net, because
        // every sub-step starts with the hull inside (roundState pushes it in) and step 2b keeps the other coordinate
        // inside its limits.
        u = 0.0;
        v = 0.0;
        r = 0.0;
        power = 0.0;
    }

    /** True if the hull at the pose (px, py, ux, uy) overlaps an island ({@link Geo#hullOverlapsAnyIsland}). */
    private boolean onIsland(double px, double py, double ux, double uy, Island[] islands) {
        return islands.length > 0 && Geo.hullOverlapsAnyIsland(px, py, ux, uy, type.hullA, type.hullB, islands);
    }

    /** Move a towards zero by step, stopping at zero (rest friction). */
    static double towardZero(double a, double step) {
        if (a > step) return a - step;
        if (a < -step) return a + step;
        return 0.0;
    }

    /**
     * Half extent of the hull ellipse along x for heading (ux, uy): the hull spans [x - ex, x + ex].
     * ex = sqrt(a a ux ux + b b uy uy), computed as sqrt(((a a) ux) ux + ((b b) uy) uy).
     */
    public double extentX(double ux, double uy) {
        return Math.sqrt(type.hullA2 * ux * ux + type.hullB2 * uy * uy);
    }

    /** Half extent of the hull ellipse along y for heading (ux, uy): sqrt(a a uy uy + b b ux ux). */
    public double extentY(double ux, double uy) {
        return Math.sqrt(type.hullA2 * uy * uy + type.hullB2 * ux * ux);
    }

    /** True if the hull ellipse centred at (px, py) with heading (ux, uy) lies inside the square map. */
    public boolean hullInside(double px, double py, double ux, double uy, double side) {
        double ex = extentX(ux, uy), ey = extentY(ux, uy);
        return px - ex >= 0 && px + ex <= side && py - ey >= 0 && py + ey <= side;
    }

    /** True if the hull at the current pose lies inside the square map. */
    public boolean hullInside(double side) {
        return hullInside(x, y, hx, hy, side);
    }

    /**
     * Round the state to the precision printed to the players, then push a hull
     * that rounding left outside the map back in ({@link #pushInside}). Mount directions are rounded to 1e-6
     * ({@link Turret#endTurn}), the fire and flood accumulators to 1e-6 and the repair pool to 0.01. Hit points are
     * rounded earlier, when the game checks for sinking.
     */
    public void roundState(double side) {
        x = Num.round(x, Num.POS);
        y = Num.round(y, Num.POS);
        hx = Num.round(hx, Num.HEADING);
        hy = Num.round(hy, Num.HEADING);
        u = Num.round(u, Num.SPEED);
        v = Num.round(v, Num.SPEED);
        r = Num.round(r, Num.YAW_RATE);
        rudder = Num.round(rudder, Num.RUDDER);
        power = Num.round(power, Num.POWER);
        for (Turret t : turrets) t.endTurn();
        for (Turret t : launchers) t.endTurn();
        fireAcc = Num.round(fireAcc, Num.ACCUMULATOR);
        floodAcc = Num.round(floodAcc, Num.ACCUMULATOR);
        healPool = Num.round(healPool, Num.HP);
        pushInside(side);
    }

    /**
     * Push a hull that is outside the map back in, in steps of 0.01 m along each axis: with
     * n = sqrt(hx hx + hy hy), ex = max(extentX(hx, hy), extentX(hx / n, hy / n)) and ey the same, while
     * x - ex &lt; 0: x = round(x + 0.01, 2); while x + ex &gt; side: x = round(x - 0.01, 2); then y the same.
     * The larger extent of the heading and of the renormalised heading (what {@link #beginTurn} makes of it) keeps
     * the printed state and the next turn's start inside. Rounding moves a hull touching the border by at most about
     * 0.005 m and the renormalisation by about 0.0003 m. Also used after ships are pushed apart.
     *
     * @return true if the ship moved
     */
    public boolean pushInside(double side) {
        double x0 = x, y0 = y;
        double n = Math.sqrt(hx * hx + hy * hy), nx = hx / n, ny = hy / n;
        double ex = Math.max(extentX(hx, hy), extentX(nx, ny)), ey = Math.max(extentY(hx, hy), extentY(nx, ny));
        while (x - ex < 0) x = Num.round(x + POS_STEP, Num.POS);
        while (x + ex > side) x = Num.round(x - POS_STEP, Num.POS);
        while (y - ey < 0) y = Num.round(y + POS_STEP, Num.POS);
        while (y + ey > side) y = Num.round(y - POS_STEP, Num.POS);
        return x != x0 || y != y0;
    }

    /** One unit of the printed position precision, metres. */
    private static final double POS_STEP = 0.01;

    /**
     * A sunk ship: stop dead (u = v = r = 0, power = 0), and its fires, floods and active consumables end (charges and
     * cooldowns are kept).
     */
    void stopDead() {
        u = 0.0;
        v = 0.0;
        r = 0.0;
        power = 0.0;
        java.util.Arrays.fill(fireTicks, 0);
        java.util.Arrays.fill(floodTicks, 0);
        java.util.Arrays.fill(consumableActive, 0);
    }

    /** Fire (or flood) nodes burning (flooding) now. */
    public int active(int[] nodes) {
        int n = 0;
        for (int t : nodes) if (t > 0) n++;
        return n;
    }

    /** World velocity x component: u hx - v hy (left to right). */
    public double velocityX() {
        return u * hx - v * hy;
    }

    /** World velocity y component: u hy + v hx. */
    public double velocityY() {
        return u * hy + v * hx;
    }

    public void apply(Command c) {
        gear = c.gear();
        rudderGear = c.rudderGear();
    }

    @Override
    public String toString() {
        return type + "#" + id + "(p" + owner + " " + x + "," + y + " hp " + hp + ")";
    }
}
