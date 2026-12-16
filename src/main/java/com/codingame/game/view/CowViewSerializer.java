package com.codingame.game.view;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Writes the replay format as compact JSON text. Pure Java (no SDK): the SDK module
 * {@link CowViewModule} wraps it, and the headless dump and the tests use it directly.
 *
 * <p>Use: {@link #global} once, then per frame the {@link ViewEvents} calls of the turn followed by one
 * {@link #frame} call (frame 0: the initial state, no events). {@link #endFrame} re-writes the last frame with
 * the result of the game.
 *
 * <p>Optional keys are left out rather than written as null: the SDK copies the data through its Gson, whose
 * default drops null-valued object members, so a null would not reach the viewer anyway.
 *
 * <p>Ids: salvo and torpedo ids are not written in the launch events; they are the running count of launches
 * (salvos) and of torpedoes in stream order. Launches happen at t = 0, and events are written sorted by
 * time with ties in call order, so stream order is call order. A launch whose time is earlier than a launch
 * already recorded in the same turn would break that, and is rejected.
 */
public final class CowViewSerializer implements ViewEvents {
    /** Bump when the contract changes (and the JS decoder with it). 2: messages, dud torpedoes, landing times. */
    public static final int CONTRACT_VERSION = 2;
    /** Module name: the key of the module's data in every frame and in the global data. */
    public static final String MODULE = "cow";
    /** SDK 4.7.8 GameManager: total characters of all view frames; past SOFT a warning, past HARD the game fails. */
    public static final int SDK_SOFT_QUOTA = 524_288, SDK_HARD_QUOTA = 1_048_576;

    private ViewGlobal g;
    private int maxCs = 300;
    private final List<int[]> events = new ArrayList<>();
    private int salvoCount, torpedoCount, lastLaunchCs;
    private int[] salvoBarrels = new int[256];
    private String[] lastShip;
    /** Message of each ship in the last frame ("" = none). */
    private String[] lastMessage;
    private String lastFrame;
    private int lastTurn = -1;

    // statistics (characters of the JSON written by this class)
    private int globalChars, frames, frameChars, maxFrameChars, maxFrameTurn;
    private final int[] eventCounts = new int[16];

    // ------------------------------------------------------------------ global data

    /** The global data (sent once); also sizes the per-ship arrays checked by {@link #frame}. */
    public String global(ViewGlobal global) {
        this.g = global;
        this.maxCs = (int) Math.round(global.turnSeconds * 100);
        int n = global.shipType.length;
        if (global.shipOwner.length != n) throw new IllegalArgumentException("shipOwner and shipType differ in length");
        for (int i = 0; i < n; i++) {
            if (global.shipType[i] < 0 || global.shipType[i] >= global.types.length)
                throw new IllegalArgumentException("ship " + i + " has unknown type " + global.shipType[i]);
        }
        lastShip = new String[n];
        lastMessage = new String[n];
        java.util.Arrays.fill(lastMessage, "");

        Json j = new Json(16_384);
        j.beginObject();
        j.key("version").value(CONTRACT_VERSION);
        j.key("league").value(global.league);
        j.key("side").value(global.side);
        j.key("mirror").value(global.mirror);
        j.key("maxTurns").value(global.maxTurns);
        j.key("turnSeconds").value(global.turnSeconds, 3);
        j.key("substeps").value(global.substeps);
        j.key("startScore").value(global.startScore);
        j.key("winScore").value(global.winScore);
        j.key("captureTarget").value(global.captureTarget);
        j.key("zones").beginArray();
        for (int[] z : global.zones) j.ints(z);
        j.endArray();
        j.key("islands").beginArray();
        for (ViewGlobal.Island is : global.islands) {
            j.beginObject().key("h").value(is.height, 1).key("p").doubles(is.xy, 1).endObject();
        }
        j.endArray();
        j.key("ships").beginArray();
        for (int i = 0; i < n; i++) j.beginArray().value(global.shipOwner[i]).value(global.shipType[i]).endArray();
        j.endArray();
        j.key("types").beginArray();
        for (ViewGlobal.ShipClass c : global.types) shipClass(j, c);
        j.endArray();
        if (global.torpedo != null) { // optional keys are left out, never null: the SDK's Gson drops null members
            ViewGlobal.Torpedo t = global.torpedo;
            j.key("torpedo").beginObject().key("speed").value(t.speed, 6).key("range").value(t.range, 3).key("damage").value(t.damage, 2)
                .key("arming").value(t.armingSeconds, 3).key("detection").value(t.detection, 1).endObject();
        }
        j.endObject();
        String s = j.toString();
        globalChars = s.length();
        return s;
    }

    private static void shipClass(Json j, ViewGlobal.ShipClass c) {
        j.beginObject();
        j.key("name").value(c.name).key("species").value(c.species).key("hp").value(c.hp, 2);
        j.key("length").value(c.length, 3).key("beam").value(c.beam, 3);
        j.key("hullA").value(c.hullA, 4).key("hullB").value(c.hullB, 4);
        j.key("superA").value(c.superA, 4).key("superB").value(c.superB, 4);
        j.key("deckHeight").value(c.deckHeight, 3).key("finderHeight").value(c.finderHeight, 3);
        if (c.citadel != null) j.key("citadel").doubles(c.citadel, 3);
        j.key("armour").ints(c.armour);
        j.key("concealment").value(c.concealment, 1).key("gunRange").value(c.gunRange, 1);
        j.key("gunReloadTurns").value(c.gunReloadTurns);
        j.key("gearSpeeds").doubles(c.gearSpeeds, 3);
        j.key("turrets").beginArray();
        for (ViewGlobal.Mount m : c.turrets) mount(j, m);
        j.endArray();
        j.key("launchers").beginArray();
        for (ViewGlobal.Mount m : c.launchers) mount(j, m);
        j.endArray();
        j.key("torpedoReloadTurns").value(c.torpedoReloadTurns);
        j.key("consumables").beginArray();
        for (ViewGlobal.Consumable k : c.consumables) {
            j.beginObject().key("kind").value(k.kind).key("charges").value(k.charges)
                .key("work").value(k.workSeconds, 3).key("reload").value(k.reloadSeconds, 3);
            if (k.kind == ViewCodes.CONS_HEAL) j.key("heal").value(k.healPerSecond, 6);
            if (k.kind == ViewCodes.CONS_HYDRO) j.key("shipRange").value(k.shipRange, 1).key("torpedoRange").value(k.torpedoRange, 1);
            j.endObject();
        }
        j.endArray();
        j.key("fire").beginArray().value(c.fireNodes).value(c.fireSeconds, 3).value(c.fireDps, 6).endArray();
        j.key("flood").beginArray().value(c.floodNodes).value(c.floodSeconds, 3).value(c.floodDps, 6).endArray();
        j.key("he").beginObject().key("alpha").value(c.he.alphaDamage, 2).key("pen").value(c.he.penetration, 2)
            .key("fire").value(c.he.fireChance, 4).endObject();
        j.key("ap").beginObject().key("alpha").value(c.ap.alphaDamage, 2)
            .key("ricochet").beginArray().value(c.ap.ricochetStart, 2).value(c.ap.ricochetAlways, 2).endArray().endObject();
        j.key("dispersion").beginObject().key("slope").value(c.dispSlope, 4).key("base").value(c.dispBase, 4)
            .key("taper").value(c.dispTaper, 2).key("ratio").doubles(c.dispRatio, 4).key("delim").value(c.dispDelim, 4)
            .key("sigma").value(c.dispSigma, 4).endObject();
        j.key("dispersionBase").beginArray();
        for (double[] p : c.dispersionBase) j.doubles(p, 6);
        j.endArray();
        j.endObject();
    }

    private static void mount(Json j, ViewGlobal.Mount m) {
        j.beginObject();
        j.key("fwd").value(m.forward, 4).key("lat").value(m.lateral, 4).key("height").value(m.height, 3);
        j.key("yaw").value(m.yawDeg, 3);
        if (m.arc != null) j.key("arc").doubles(m.arc, 3);
        j.key("dead").beginArray();
        for (double[] d : m.deadZones) j.doubles(d, 3);
        j.endArray();
        j.key("barrels").value(m.barrels).key("rate").value(m.rate, 3);
        if (m.spread != null) j.key("spread").doubles(m.spread, 3);
        j.endObject();
    }

    // ------------------------------------------------------------------ frames

    /** One frame: the end-of-turn state plus the events recorded since the previous frame (then cleared). */
    public String frame(ViewFrame f) {
        if (g == null) throw new IllegalStateException("global() must come first");
        if (f.ships.length != g.shipType.length) throw new IllegalArgumentException("frame has " + f.ships.length + " ships");
        if (f.zoneOwner.length != g.zones.length || f.zoneProgress.length != g.zones.length)
            throw new IllegalArgumentException("frame zone arrays do not match the global zones");
        Json j = new Json(2048);
        j.beginObject();
        j.key("t").value(f.turn);
        j.key("s").ints(f.score);
        j.key("z").beginArray();
        for (int i = 0; i < f.zoneOwner.length; i++) {
            j.value(f.zoneOwner[i]).value(f.zoneProgress[i][0]).value(f.zoneProgress[i][1]);
        }
        j.endArray();
        j.key("sh").beginArray();
        for (int i = 0; i < f.ships.length; i++) {
            String a = shipArray(i, f.ships[i]);
            if (a.equals(lastShip[i])) j.value(0);
            else j.raw(a);
            lastShip[i] = a;
        }
        j.endArray();
        // Sparse absolute pairs, independent of the ship delta cache. An empty h in frame 0
        // distinguishes an undamaged fleet from old recordings with no condition channel.
        boolean hasHealth = f.turn == 0;
        if (hasHealth) j.key("h").beginArray();
        for (int id = 0; id < f.ships.length; id++) {
            int[] health = f.ships[id].condition;
            for (int k = 0; k < health.length; k++) {
                if (health[k] == 0) continue;
                if (!hasHealth) j.key("h").beginArray();
                hasHealth = true;
                j.value(id * 7 + k).value(health[k]);
            }
        }
        if (hasHealth) j.endArray();
        // Messages (MSG): only the ships whose message differs from the previous frame; "" clears it.
        boolean anyMessage = false;
        for (int i = 0; i < f.ships.length; i++) {
            String m = f.ships[i].message == null ? "" : f.ships[i].message;
            if (m.equals(lastMessage[i])) continue;
            if (!anyMessage) j.key("m").beginArray();
            anyMessage = true;
            j.beginArray().value(i).value(m).endArray();
            lastMessage[i] = m;
        }
        if (anyMessage) j.endArray();
        if (!events.isEmpty()) {
            events.sort(Comparator.comparingInt(e -> e[1]));
            j.key("ev").beginArray();
            for (int[] e : events) {
                j.raw(Json.intArray(e, 0, e.length));
                eventCounts[e[0]]++;
            }
            j.endArray();
            events.clear();
        }
        j.endObject();
        String s = j.toString();
        lastFrame = s;
        lastTurn = f.turn;
        lastLaunchCs = 0;
        frames++;
        frameChars += s.length();
        if (s.length() > maxFrameChars) {
            maxFrameChars = s.length();
            maxFrameTurn = f.turn;
        }
        return s;
    }

    /** The last frame again, with the result: "end":[winner, reason]. Winner -1 = draw; reasons ViewCodes.END_*. */
    public String endFrame(int winner, int reason) {
        if (lastFrame == null) throw new IllegalStateException("no frame written yet");
        String s = lastFrame.substring(0, lastFrame.length() - 1) + ",\"end\":[" + winner + "," + reason + "]}";
        frameChars += s.length() - lastFrame.length();
        lastFrame = s;
        return s;
    }

    /** [xDm, yDm, headingDdeg, uDms, hpCenti, status, cmd, (angleDdeg, reload*2+ap) per turret, (angleDdeg, reload) per launcher, (charges, cooldown) per consumable] */
    private String shipArray(int id, ViewFrame.Ship s) {
        ViewGlobal.ShipClass c = g.types[g.shipType[id]];
        int nt = c.turrets.length, nl = c.launchers.length, nc = c.consumables.length;
        if (s.turretDeg.length != nt || s.turretReload.length != nt || s.turretAp.length != nt)
            throw new IllegalArgumentException("ship " + id + ": turret arrays must have " + nt + " entries");
        if (s.launcherDeg.length != nl || s.launcherReload.length != nl)
            throw new IllegalArgumentException("ship " + id + ": launcher arrays must have " + nl + " entries");
        if (s.consumableCharges.length != nc || s.consumableCooldown.length != nc)
            throw new IllegalArgumentException("ship " + id + ": consumable arrays must have " + nc + " entries");
        if (s.gear < -1 || s.gear > 4 || s.rudderGear < -2 || s.rudderGear > 2)
            throw new IllegalArgumentException("ship " + id + ": gear " + s.gear + " rudder " + s.rudderGear);
        int[] a = new int[7 + 2 * (nt + nl + nc)];
        int k = 0;
        a[k++] = dm(s.x);
        a[k++] = dm(s.y);
        a[k++] = heading10(s.hx, s.hy);
        a[k++] = dm(s.u);
        a[k++] = centi(s.hp);
        a[k++] = status(s);
        a[k++] = (s.gear + 1) * 5 + (s.rudderGear + 2);
        for (int i = 0; i < nt; i++) {
            a[k++] = rel10(s.turretDeg[i]);
            a[k++] = Math.max(0, s.turretReload[i]) * 2 + (s.turretAp[i] ? 1 : 0);
        }
        for (int i = 0; i < nl; i++) {
            a[k++] = rel10(s.launcherDeg[i]);
            a[k++] = Math.max(0, s.launcherReload[i]);
        }
        for (int i = 0; i < nc; i++) {
            a[k++] = s.consumableCharges[i];
            a[k++] = Math.max(0, s.consumableCooldown[i]);
        }
        return Json.intArray(a, 0, k);
    }

    private static int status(ViewFrame.Ship s) {
        if (s.fires < 0 || s.fires > 7 || s.floods < 0 || s.floods > 3)
            throw new IllegalArgumentException("fires " + s.fires + " floods " + s.floods);
        int st = s.fires | (s.floods << ViewCodes.ST_FLOODS_SHIFT);
        if (s.dcpActive) st |= ViewCodes.ST_DCP;
        if (s.healActive) st |= ViewCodes.ST_HEAL;
        if (s.hydroActive) st |= ViewCodes.ST_HYDRO;
        if (s.visibleToEnemy) st |= ViewCodes.ST_VISIBLE;
        if (s.bloom) st |= ViewCodes.ST_BLOOM;
        if (s.blocked) st |= ViewCodes.ST_BLOCKED;
        if (s.damaged) st |= ViewCodes.ST_DAMAGED;
        return st;
    }

    // ------------------------------------------------------------------ events

    @Override
    public int salvo(double t, int ship, int turret, boolean ap, double landX, double landY, double flightTime,
                     double hRadius, double lRadius, double arcA, double arcB, double arcC) {
        int cs = launchCs(t);
        ViewGlobal.ShipClass c = shipClass(ship);
        if (turret < 0 || turret >= c.turrets.length) throw new IllegalArgumentException("ship " + ship + " has no turret " + turret);
        if (!(flightTime >= 0)) throw new IllegalArgumentException("flight time " + flightTime);
        add(ViewCodes.EV_SALVO, cs, ship, turret, ap ? 1 : 0, m(landX), m(landY), (int) Math.round(flightTime * 100),
            m(hRadius), m(lRadius), m(arcA), m(arcB), m(arcC));
        if (salvoCount == salvoBarrels.length) salvoBarrels = Arrays.copyOf(salvoBarrels, 2 * salvoCount);
        salvoBarrels[salvoCount] = c.turrets[turret].barrels;
        return salvoCount++;
    }

    @Override
    public void salvoLanded(double t, int salvoId, int blocked, int[] displayCodes, double islandX, double islandY, Hit... hits) {
        if (salvoId < 0 || salvoId >= salvoCount) throw new IllegalArgumentException("unknown salvo " + salvoId);
        int n = salvoBarrels[salvoId];
        if (displayCodes.length != n) throw new IllegalArgumentException("salvo " + salvoId + " needs " + n + " display codes");
        if (blocked < 0 || blocked > ViewCodes.SAMPLES) throw new IllegalArgumentException("blocked " + blocked);
        int[] e = new int[3 + 1 + n + (blocked > 0 ? 2 : 0) + 7 * hits.length];
        int k = 0;
        e[k++] = ViewCodes.EV_HIT;
        e[k++] = cs(t);
        e[k++] = salvoId;
        e[k++] = blocked;
        for (int code : displayCodes) {
            if (code < ViewCodes.CODE_ISLAND || (code >= 0 && (code / 8 >= g.shipType.length || code % 8 >= ViewCodes.HIT_KINDS)))
                throw new IllegalArgumentException("display code " + code);
            e[k++] = code;
        }
        if (blocked > 0) {
            e[k++] = m(islandX);
            e[k++] = m(islandY);
        }
        int samples = blocked;
        for (Hit h : hits) {
            checkShip(h.target);
            e[k++] = h.target;
            e[k++] = centi(h.damage);
            e[k++] = h.citadel;
            e[k++] = h.pen;
            e[k++] = h.overpen;
            e[k++] = h.ricochet;
            e[k++] = h.shatter;
            samples += h.citadel + h.pen + h.overpen + h.ricochet + h.shatter;
        }
        if (samples > ViewCodes.SAMPLES) throw new IllegalArgumentException("salvo " + salvoId + " accounts for " + samples + " sample points");
        events.add(e);
    }

    @Override
    public int torpedoes(double t, int ship, int launcher, double x, double y, double[] headingDeg) {
        int cs = launchCs(t);
        ViewGlobal.ShipClass c = shipClass(ship);
        if (launcher < 0 || launcher >= c.launchers.length) throw new IllegalArgumentException("ship " + ship + " has no launcher " + launcher);
        if (headingDeg.length != c.launchers[launcher].barrels)
            throw new IllegalArgumentException("launcher fires " + c.launchers[launcher].barrels + " torpedoes, got " + headingDeg.length);
        int[] e = new int[6 + headingDeg.length];
        e[0] = ViewCodes.EV_TORP;
        e[1] = cs;
        e[2] = ship;
        e[3] = launcher;
        e[4] = dm(x);
        e[5] = dm(y);
        for (int i = 0; i < headingDeg.length; i++) e[6 + i] = abs100(headingDeg[i]);
        events.add(e);
        int first = torpedoCount;
        torpedoCount += headingDeg.length;
        return first;
    }

    @Override
    public void torpedoEnd(double t, int torpedoId, int cause, int target, double damage) {
        checkTorpedo(torpedoId);
        if (cause < ViewCodes.TORP_HIT || cause > ViewCodes.TORP_DUD) throw new IllegalArgumentException("cause " + cause);
        boolean onShip = cause == ViewCodes.TORP_HIT || cause == ViewCodes.TORP_DUD;
        if (onShip) checkShip(target);
        else target = -1;
        add(ViewCodes.EV_TORP_END, cs(t), torpedoId, cause, target, cause == ViewCodes.TORP_HIT ? centi(damage) : 0);
    }

    @Override
    public void torpedoSpotted(double t, int torpedoId) {
        checkTorpedo(torpedoId);
        add(ViewCodes.EV_TORP_SPOT, cs(t), torpedoId);
    }

    @Override
    public void ram(double t, int shipA, int shipB, double damageToA, double damageToB) {
        checkShip(shipA);
        checkShip(shipB);
        add(ViewCodes.EV_RAM, cs(t), shipA, shipB, centi(damageToA), centi(damageToB));
    }

    @Override
    public void fire(double t, int ship, int node) {
        checkShip(ship);
        add(ViewCodes.EV_FIRE, cs(t), ship, node);
    }

    @Override
    public void fireOut(double t, int ship, int count) {
        checkShip(ship);
        add(ViewCodes.EV_FIRE_OUT, cs(t), ship, count);
    }

    @Override
    public void flood(double t, int ship, int node) {
        checkShip(ship);
        add(ViewCodes.EV_FLOOD, cs(t), ship, node);
    }

    @Override
    public void floodOut(double t, int ship, int count) {
        checkShip(ship);
        add(ViewCodes.EV_FLOOD_OUT, cs(t), ship, count);
    }

    @Override
    public void consumable(double t, int ship, int kind) {
        checkShip(ship);
        if (kind < ViewCodes.CONS_DCP || kind > ViewCodes.CONS_HYDRO) throw new IllegalArgumentException("consumable kind " + kind);
        add(ViewCodes.EV_CONS, cs(t), ship, kind);
    }

    @Override
    public void capture(int zone, int player) {
        if (zone < 0 || zone >= g.zones.length) throw new IllegalArgumentException("zone " + zone);
        add(ViewCodes.EV_CAPTURE, maxCs, zone, player);
    }

    @Override
    public void sink(int ship) {
        checkShip(ship);
        add(ViewCodes.EV_SINK, maxCs, ship);
    }

    @Override
    public void ignored(int ship, int reasonMask) {
        checkShip(ship);
        if (reasonMask == 0) return;
        for (int[] e : events) {
            if (e[0] == ViewCodes.EV_IGNORED && e[2] == ship) {
                e[3] |= reasonMask;
                return;
            }
        }
        add(ViewCodes.EV_IGNORED, 0, ship, reasonMask);
    }

    private void add(int... e) {
        if (g == null) throw new IllegalStateException("global() must come first");
        events.add(e);
    }

    private int launchCs(double t) {
        int cs = cs(t);
        if (cs < lastLaunchCs) throw new IllegalStateException("launches of a turn must be recorded in time order (ids are implicit)");
        lastLaunchCs = cs;
        return cs;
    }

    private ViewGlobal.ShipClass shipClass(int ship) {
        checkShip(ship);
        return g.types[g.shipType[ship]];
    }

    private void checkShip(int ship) {
        if (g == null) throw new IllegalStateException("global() must come first");
        if (ship < 0 || ship >= g.shipType.length) throw new IllegalArgumentException("ship " + ship);
    }

    private void checkTorpedo(int id) {
        if (id < 0 || id >= torpedoCount) throw new IllegalArgumentException("unknown torpedo " + id);
    }

    // ------------------------------------------------------------------ number encodings

    /** Seconds from the start of the turn to centiseconds 0..turnSeconds*100. */
    private int cs(double t) {
        long c = Math.round(t * 100);
        if (c < 0 || c > maxCs) throw new IllegalArgumentException("time " + t + " s is outside the turn");
        return (int) c;
    }

    /** Metres (or m/s) to tenths. */
    static int dm(double v) {
        return (int) Math.round(v * 10);
    }

    /** Whole metres. */
    static int m(double v) {
        return (int) Math.round(v);
    }

    /** Hundredths (HP). */
    static int centi(double v) {
        return (int) Math.round(v * 100);
    }

    /** Heading of the vector (hx, hy) in tenths of a degree, clockwise from east (screen), 0..3599. */
    public static int heading10(double hx, double hy) {
        if (hx == 0 && hy == 0) return 0;
        int a = (int) Math.round(StrictMath.toDegrees(StrictMath.atan2(hy, hx)) * 10);
        a %= 3600;
        if (a < 0) a += 3600;
        return a;
    }

    /** A relative angle in tenths of a degree, normalised to -1799..1800. */
    static int rel10(double deg) {
        int a = (int) Math.round(deg * 10) % 3600;
        if (a > 1800) a -= 3600;
        if (a <= -1800) a += 3600;
        return a;
    }

    /** An absolute heading in hundredths of a degree, 0..35999. */
    static int abs100(double deg) {
        int a = (int) (Math.round(deg * 100) % 36000);
        if (a < 0) a += 36000;
        return a;
    }

    /**
     * Angle in degrees of the direction (dx, dy) relative to a mount at rest direction yawDeg on a ship with heading
     * (hx, hy), clockwise, -180..180. Helper for turning turret direction vectors into ViewFrame angles.
     */
    public static double relativeDeg(double hx, double hy, double yawDeg, double dx, double dy) {
        double world = StrictMath.toDegrees(StrictMath.atan2(dy, dx));
        double ship = StrictMath.toDegrees(StrictMath.atan2(hy, hx));
        double d = world - ship - yawDeg;
        d -= 360 * Math.floor((d + 180) / 360);
        return d;
    }

    /**
     * Index (0..255) of the sample point shown as display shell k of a salvo of n barrels fired by player 0. Sample
     * index = 8 * group + symmetry, group = (32 * (2k + 1)) / (2n), symmetry = (3k + n) % 8 (integer division): spread
     * over the radii and over the quadrants. The JS decoder uses the same formula.
     */
    public static int displaySample(int k, int n) {
        int group = (32 * (2 * k + 1)) / (2 * n);
        int sym = (3 * k + n) % 8;
        return 8 * group + sym;
    }

    /**
     * Display sample of shell k for a salvo of player {@code owner}: player 1 uses the u-mirror of player 0's point
     * ({@code displaySample(k, n) ^ 1}; samples 2p and 2p + 1 are each other's u-mirror). The mirror y = x turns
     * the right of the line of fire into its left, so the point (u, v) of a salvo is drawn where (-u, v) of its mirror
     * image is: with this rule a mirror game is also drawn as an exact mirror image.
     */
    public static int displaySample(int k, int n, int owner) {
        return displaySample(k, n) ^ (owner == 1 ? 1 : 0);
    }

    // ------------------------------------------------------------------ statistics

    public int salvoCount() {
        return salvoCount;
    }

    public int torpedoCount() {
        return torpedoCount;
    }

    public int lastTurn() {
        return lastTurn;
    }

    public String lastFrame() {
        return lastFrame;
    }

    /**
     * Characters the SDK would count for this module alone: global + frames + per-frame framing
     * ("[[VIEW] n]", "KEY_FRAME n", the {"cow":...} wrapper; with two players one INTERMEDIATE_FRAME per turn).
     */
    public int sdkCharsEstimate(int playersPerTurn) {
        int perKey = 10 + 1 + 10 + 4 + 1 + 8; // [[VIEW] 2] \n KEY_FRAME nnnn \n {"cow": }
        int perIntermediate = 10 + 1 + 19 + 4; // [[VIEW] 1] \n INTERMEDIATE_FRAME nnnn
        int first = 30; // {"global":{"cow":...},"frame":{"cow":...}} instead of {"cow":...}
        return globalChars + frameChars + first + frames * perKey + Math.max(0, frames - 1) * (playersPerTurn - 1) * perIntermediate;
    }

    public String stats() {
        StringBuilder b = new StringBuilder();
        b.append("global ").append(globalChars).append(" chars; ").append(frames).append(" frames, ").append(frameChars)
            .append(" chars (mean ").append(frames == 0 ? 0 : frameChars / frames).append(", max ").append(maxFrameChars)
            .append(" at turn ").append(maxFrameTurn).append("); ");
        int est = sdkCharsEstimate(2);
        b.append("SDK count about ").append(est).append(" = ").append(String.format("%.1f", 100.0 * est / SDK_SOFT_QUOTA))
            .append("% of the soft quota; salvos ").append(salvoCount).append(", torpedoes ").append(torpedoCount)
            .append("; events by type");
        for (int i = 1; i < eventCounts.length; i++) if (eventCounts[i] > 0) b.append(' ').append(i).append(':').append(eventCounts[i]);
        return b.toString();
    }

    public int globalChars() {
        return globalChars;
    }

    public int frameChars() {
        return frameChars;
    }

    public int frames() {
        return frames;
    }

    public int[] eventCounts() {
        return eventCounts.clone();
    }
}
