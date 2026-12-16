package com.codingame.game.view;

import cow.sim.Game;
import cow.sim.Ship;
import cow.sim.ShipType;
import cow.sim.Shell;
import cow.sim.StaticData;
import cow.sim.Torpedo;
import cow.sim.Zone;
import cow.sim.geo.Geo;
import cow.sim.geo.Island;
import cow.sim.gun.Ammo;
import cow.sim.gun.BallisticTable;
import cow.sim.gun.Dispersion;
import cow.sim.gun.GunShip;
import cow.sim.gun.Kind;
import cow.sim.gun.MountSpec;
import cow.sim.gun.Salvo;
import cow.sim.gun.SalvoResult;
import cow.sim.gun.TargetSpec;
import cow.sim.gun.Turret;

import java.util.ArrayList;
import java.util.List;

/**
 * Translates the simulation ({@link Game}) into the replay format: the global data once,
 * the events of every resolved turn (through {@link ViewEvents}) and the end-of-turn state ({@link ViewFrame}).
 * No SDK dependency: the Referee feeds {@link CowViewModule} with it, the tests feed a {@link CowViewSerializer}.
 *
 * <pre>
 * ViewRecorder rec = new ViewRecorder(game);
 * view.init(rec.global(), rec.frame());          // Referee.init(): frame 0, the starting state
 * game.step(); rec.turn(view); view.frame(rec.frame());   // every turn
 * view.end(winner, ViewRecorder.endReason(game.end()));  // Referee.onEnd()
 * </pre>
 *
 * <p>What it reads (all of it is the state the referee plays with, after the end-of-turn rounding):
 * <ul>
 * <li>Global: map, zones, islands, fleets; per ship type the constants the players get in the first turn
 *     ({@link StaticData}: hit points, gears, reloads, concealment, fire, flood, consumables; the gun data: hull, armour,
 *     shells, mounts, dispersion base points) plus the display-only {@link ViewShipData} (names, mount heights, arcs and
 *     dead zones in degrees, dispersion formula). Only what the league unlocks is listed: torpedo launchers and the
 *     torpedo from league 2, the damage control and repair parties from league 2, the hydro from league 3.
 * <li>Events: the salvos fired and the torpedo fans launched at t = 0 ({@link Game#fired}, {@link Game#launched}), the
 *     turn's records in the order they happened ({@link Game#timeline}: consumables, fires, floods, rams, torpedo ends
 *     and spots, salvo landings; sub-step k is t = k / 10 s), sinks and captures at t = 3 s ({@link Game#events}) and the
 *     ignored orders ({@link Game#ignoredMask}).
 * <li>Frame: positions, headings, speed, hit points, fires, floods, consumables, visibility, firing exposure, the
 *     blocked and damaged flags, orders, mounts (angles relative to the rest direction), reloads and messages.
 * </ul>
 */
public final class ViewRecorder {
    private final Game game;
    private final ViewGlobal global;
    /** Per type ordinal: the consumable indices (Ship.DCP, HEAL, HYDRO) listed in the global data and the frames. */
    private final int[][] consumables;
    /** Launchers are listed (the league has torpedoes). */
    private final boolean launchers;

    public ViewRecorder(Game game) {
        checkViewShipData();
        if (Game.IGN_NOT_LOADED != ViewCodes.IGN_NOT_LOADED || Game.IGN_NOT_ON_TARGET != ViewCodes.IGN_NOT_ON_TARGET
            || Game.IGN_LOCKED != ViewCodes.IGN_LOCKED || Game.IGN_CONSUMABLE != ViewCodes.IGN_CONSUMABLE
            || Game.IGN_TORPEDO != ViewCodes.IGN_TORPEDO || Game.IGN_OTHER != ViewCodes.IGN_OTHER)
            throw new IllegalStateException("Game.IGN_* and ViewCodes.IGN_* differ");
        if (Ship.DCP != ViewCodes.CONS_DCP || Ship.HEAL != ViewCodes.CONS_HEAL || Ship.HYDRO != ViewCodes.CONS_HYDRO)
            throw new IllegalStateException("Ship consumable indices and ViewCodes.CONS_* differ");
        this.game = game;
        this.launchers = game.league.torpedoes;
        ShipType[] types = ShipType.values();
        consumables = new int[types.length][];
        for (ShipType t : types) {
            StaticData.ShipSpec sp = StaticData.get().ship(t);
            List<Integer> ks = new ArrayList<>();
            for (int k = 0; k < Ship.CONSUMABLES; k++) {
                boolean unlocked = k == Ship.HYDRO ? game.league.hydro : game.league.consumables;
                if (unlocked && sp.charges[k] != 0) ks.add(k);
            }
            consumables[t.ordinal()] = ks.stream().mapToInt(Integer::intValue).toArray();
        }
        this.global = buildGlobal();
    }

    /** The global data (built once). */
    public ViewGlobal global() {
        return global;
    }

    /** The current state as frame number {@code game.turn} (frame 0 before the first turn). */
    public ViewFrame frame() {
        return frame(game.turn, false);
    }

    /**
     * The current state as frame {@code turn}. {@code idle}: no turn was played (a player was eliminated before
     * Game.step()): the state is unchanged, without the blocked and damaged flags and the messages of the last turn.
     */
    public ViewFrame frame(int turn, boolean idle) {
        ViewFrame f = new ViewFrame(global);
        f.turn = turn;
        f.score[0] = game.score[0];
        f.score[1] = game.score[1];
        for (Zone z : game.zones) {
            f.zoneOwner[z.id] = z.owner == Zone.NEUTRAL ? -1 : z.owner;
            for (int p = 0; p < Game.PLAYERS; p++) f.zoneProgress[z.id][p] = z.progress(game.ships, p);
        }
        for (Ship s : game.ships) {
            ViewFrame.Ship v = f.ships[s.id];
            v.x = s.x;
            v.y = s.y;
            v.hx = s.hx;
            v.hy = s.hy;
            v.u = s.u;
            v.hp = s.alive ? s.hp : 0.0;
            v.fires = s.active(s.fireTicks);
            v.floods = s.active(s.floodTicks);
            // Include the remaining capacity of any active repair.
            if (s.alive && game.league.consumables) {
                int ticks = s.consumableActive[Ship.HEAL]
                    + Math.max(0, s.consumableCharges[Ship.HEAL]) * s.spec.workTicks[Ship.HEAL];
                double capacity = ticks * Game.DT * s.spec.healPerS * s.maxHp();
                double repair = Math.min(s.healPool, Math.min(capacity, s.maxHp() - s.hp));
                v.condition[0] = (int) Math.round(100 * Math.max(0.0, repair));
            }
            System.arraycopy(s.fireTicks, 0, v.condition, 1, Ship.FIRE_NODES);
            System.arraycopy(s.floodTicks, 0, v.condition, 1 + Ship.FIRE_NODES, Ship.FLOOD_NODES);
            v.dcpActive = s.consumableActive[Ship.DCP] > 0;
            v.healActive = s.consumableActive[Ship.HEAL] > 0;
            v.hydroActive = s.consumableActive[Ship.HYDRO] > 0;
            v.visibleToEnemy = s.detected;
            v.bloom = s.bloomTicks > 0;
            v.blocked = !idle && s.blocked;
            v.damaged = !idle && s.damageThisTurn > 0;
            v.gear = s.gear;
            v.rudderGear = s.rudderGear;
            for (int t = 0; t < v.turretDeg.length; t++) {
                v.turretDeg[t] = relativeDeg(s.turrets[t]);
                v.turretReload[t] = s.reload[t];
                v.turretAp[t] = s.ammo[t] == Ammo.AP;
            }
            for (int l = 0; l < v.launcherDeg.length; l++) {
                v.launcherDeg[l] = relativeDeg(s.launchers[l]);
                v.launcherReload[l] = s.launcherReload[l];
            }
            int[] ks = consumables[s.type.ordinal()];
            for (int c = 0; c < ks.length; c++) {
                v.consumableCharges[c] = s.consumableCharges[ks[c]];
                v.consumableCooldown[c] = s.consumableCooldown[ks[c]];
            }
            v.message = idle || !s.alive ? null : viewText(s.message);
        }
        return f;
    }

    /**
     * The events of the last {@link Game#step()}, in this order: salvos fired and torpedo fans launched at t = 0 (in fire
     * and launch order, so the implicit ids of the contract are the game's Shell.order and Torpedo.id), the timeline of the
     * turn (a fire or flood start right after the ram, torpedo or salvo that caused it), sinks and captures (t = 3 s),
     * ignored orders (t = 0). The serializer sorts them by time, keeping this order within an instant.
     */
    public void turn(ViewEvents out) {
        for (Shell sh : game.fired()) {
            Salvo sv = sh.salvo;
            BallisticTable.Lookup lk = sv.lookup;
            // The salvo lands after the motion of sub-step ceil(flightTime * 10), counted from the fire instant.
            double landing = Shell.landingSubstep(sv.flightTime()) / 10.0;
            int id = out.salvo(0.0, sh.shipId, sh.turret, sh.ammo == Ammo.AP, sv.centreX, sv.centreY, landing, sv.h,
                sv.vWater, lk.distance() * lk.tanLaunch(), lk.distance() * lk.tanFall(), lk.c());
            if (id != sh.order) throw new IllegalStateException("view salvo id " + id + " differs from shell " + sh.order);
        }
        List<Torpedo> fans = game.launched();
        for (int i = 0; i < fans.size(); ) {
            Torpedo first = fans.get(i);
            int j = i;
            while (j < fans.size() && fans.get(j).shipId == first.shipId && fans.get(j).launcher == first.launcher) j++;
            double[] heading = new double[j - i];
            for (int k = i; k < j; k++) heading[k - i] = StrictMath.toDegrees(StrictMath.atan2(fans.get(k).dy, fans.get(k).dx));
            int id = out.torpedoes(0.0, first.shipId, first.launcher, first.x0, first.y0, heading);
            if (id != first.id) throw new IllegalStateException("view torpedo id " + id + " differs from torpedo " + first.id);
            i = j;
        }
        // The game logs a fire or flood start before the record of the hit that caused it (a ram, a torpedo, a salvo):
        // hold the starts and write them right after that record.
        List<Game.Effect> starts = new ArrayList<>();
        for (Object o : game.timeline()) {
            if (o instanceof Game.Effect e && (e.kind() == Game.EffectKind.FIRE || e.kind() == Game.EffectKind.FLOOD)) {
                starts.add(e);
                continue;
            }
            boolean causes = o instanceof Game.Ram || o instanceof Game.TorpedoEnd || o instanceof Game.Landing;
            if (!causes) flush(out, starts);
            if (o instanceof Game.Effect e) {
                double t = e.substep() / 10.0;
                switch (e.kind()) {
                    case FIRE_OUT -> out.fireOut(t, e.ship(), e.value());
                    case FLOOD_OUT -> out.floodOut(t, e.ship(), e.value());
                    case CONSUMABLE -> out.consumable(t, e.ship(), e.value());
                    default -> throw new IllegalStateException(e.toString());
                }
            } else if (o instanceof Game.Ram r) {
                out.ram(r.substep() / 10.0, r.a(), r.b(), r.damageToA(), r.damageToB());
            } else if (o instanceof Game.TorpedoEnd te) {
                int cause = switch (te.cause()) {
                    case HIT -> te.damage() > 0.0 ? ViewCodes.TORP_HIT : ViewCodes.TORP_DUD;
                    case RANGE -> ViewCodes.TORP_RANGE;
                    case ISLAND -> ViewCodes.TORP_ISLAND;
                };
                out.torpedoEnd(te.substep() / 10.0, te.torpedo().id, cause, te.target(), te.damage());
            } else if (o instanceof Game.TorpedoSpot sp) {
                out.torpedoSpotted(sp.substep() / 10.0, sp.torpedo().id);
            } else if (o instanceof Game.Landing l) {
                landed(out, l);
            } else {
                throw new IllegalStateException("unknown timeline record " + o);
            }
            if (causes) flush(out, starts);
        }
        flush(out, starts);
        for (Game.Event e : game.events()) {
            if (e.kind() == Game.EventKind.SINK) out.sink(e.subject());
            else if (e.kind() == Game.EventKind.CAPTURE) out.capture(e.subject(), e.player());
        }
        for (Ship s : game.ships) {
            int mask = game.ignoredMask(s.id);
            if (mask != 0) out.ignored(s.id, mask);
        }
    }

    private static void flush(ViewEvents out, List<Game.Effect> starts) {
        for (Game.Effect e : starts) {
            if (e.kind() == Game.EffectKind.FIRE) out.fire(e.substep() / 10.0, e.ship(), e.value());
            else out.flood(e.substep() / 10.0, e.ship(), e.value());
        }
        starts.clear();
    }

    /**
     * Event 2 for a landing: the display code of each barrel's sample point ({@link CowViewSerializer#displaySample(int,
     * int, int)}), the number of samples stopped by islands and where (the first blocked display sample, else the first
     * blocked sample in index order, u-mirrored for player 1 like the display samples), and per target ship hit by at
     * least one sample: the expected damage and the number of samples of each outcome (a mid-section AP sample that
     * partly ricochets counts as its non-ricochet outcome).
     */
    private void landed(ViewEvents out, Game.Landing l) {
        Shell sh = l.shell();
        Salvo sv = sh.salvo;
        SalvoResult r = l.result();
        int[] ids = l.targets();
        int n = sv.barrels, flip = sh.owner == 1 ? 1 : 0;
        int[] codes = new int[n];
        int pick = -1;
        for (int k = 0; k < n; k++) {
            int i = CowViewSerializer.displaySample(k, n, sh.owner);
            Kind kind = r.sampleKind[i];
            codes[k] = kind == Kind.SPLASH ? ViewCodes.CODE_WATER
                : kind == Kind.BLOCKED ? ViewCodes.CODE_ISLAND : ids[r.sampleTarget[i]] * 8 + hitKind(kind);
            if (kind == Kind.BLOCKED && pick < 0) pick = i;
        }
        int blocked = 0;
        for (int i = 0; i < Salvo.SAMPLES; i++) if (r.sampleKind[i] == Kind.BLOCKED) blocked++;
        double ix = 0, iy = 0;
        if (blocked > 0) {
            for (int j = 0; pick < 0 && j < Salvo.SAMPLES; j++) if (r.sampleKind[j ^ flip] == Kind.BLOCKED) pick = j ^ flip;
            Geo.ShellBlock b = game.islandBlocker() == null ? null : game.islandBlocker().stop(sv, pick, r.endX[pick], r.endY[pick]);
            ix = b != null ? b.x() : sv.waterX(pick);
            iy = b != null ? b.y() : sv.waterY(pick);
        }
        List<ViewEvents.Hit> hits = new ArrayList<>();
        for (int j = 0; j < ids.length; j++) {
            if (r.hitSamples[j] == 0) continue;
            int[] c = new int[ViewCodes.HIT_KINDS];
            for (int i = 0; i < Salvo.SAMPLES; i++) if (r.sampleTarget[i] == j && r.sampleKind[i].hitsShip()) c[hitKind(r.sampleKind[i])]++;
            hits.add(new ViewEvents.Hit(ids[j], r.damage[j], c[0], c[1], c[2], c[3], c[4]));
        }
        out.salvoLanded(l.substep() / 10.0, sh.order, blocked, codes, ix, iy, hits.toArray(new ViewEvents.Hit[0]));
    }

    private static int hitKind(Kind k) {
        return switch (k) {
            case CITADEL -> ViewCodes.HIT_CITADEL;
            case PEN -> ViewCodes.HIT_PEN;
            case OVERPEN -> ViewCodes.HIT_OVERPEN;
            case RICOCHET -> ViewCodes.HIT_RICOCHET;
            case SHATTER -> ViewCodes.HIT_SHATTER;
            default -> throw new IllegalArgumentException("not a hit: " + k);
        };
    }

    /** Most characters of view data (JSON string content) one message may cost. */
    static final int VIEW_MESSAGE_COST = 40;

    /**
     * A message as the viewer gets it: control characters (below U+0020, U+007F..U+009F, U+2028, U+2029) become spaces,
     * then the message is cut at a code point so that its JSON string content costs at most {@value #VIEW_MESSAGE_COST}
     * characters of view data: a quote or backslash costs 2 (escaped), a character outside the BMP 2 (a surrogate
     * pair), any other 1. So a message is never more than 40 view characters, whatever it holds (robust:R3: 40 quotes
     * cost 80 and pushed a game over the SDK's soft quota). Only the viewer's copy is cut; the game's is unchanged.
     */
    public static String viewText(String m) {
        if (m == null) return null;
        StringBuilder b = new StringBuilder(m.length());
        int cost = 0;
        for (int i = 0; i < m.length(); ) {
            int c = m.codePointAt(i);
            i += Character.charCount(c);
            if (c < 0x20 || (c >= 0x7f && c <= 0x9f) || c == 0x2028 || c == 0x2029) c = ' ';
            int w = c == '"' || c == '\\' ? 2 : Character.charCount(c);
            if (cost + w > VIEW_MESSAGE_COST) break;
            cost += w;
            b.appendCodePoint(c);
        }
        return b.toString();
    }

    /** The contract's end reason for the game's. */
    public static int endReason(Game.End end) {
        return switch (end) {
            case SCORE -> ViewCodes.END_SCORE;
            case SCORE_EXHAUSTED -> ViewCodes.END_SCORE_EXHAUSTED;
            case FLEET_DESTROYED -> ViewCodes.END_FLEET_DESTROYED;
            case FORFEIT -> ViewCodes.END_FORFEIT;
            case TURN_LIMIT, NONE -> ViewCodes.END_TURN_LIMIT;
        };
    }

    /** Angle of a mount relative to its rest direction, degrees clockwise (ship frame: x forward, y starboard). */
    static double relativeDeg(Turret t) {
        double rest = t.spec.rest;
        return StrictMath.toDegrees(StrictMath.atan2(t.dy * rest, t.dx * rest));
    }

    // ------------------------------------------------------------------ global data

    private ViewGlobal buildGlobal() {
        ViewGlobal g = new ViewGlobal();
        g.league = game.league.level;
        g.side = game.side;
        g.mirror = game.slope == 1 ? "y=x" : game.slope == 0 ? "y=side/2" : "y=side-x";
        g.maxTurns = Game.MAX_TURNS;
        g.turnSeconds = Game.TURN_SECONDS;
        g.substeps = Game.SUBSTEPS;
        g.startScore = Game.START_SCORE;
        g.winScore = game.rules.winScore();
        g.captureTarget = Game.CAPTURE_POINTS;
        g.zones = new int[game.zones.length][];
        for (Zone z : game.zones) g.zones[z.id] = new int[] {z.x, z.y, z.radius};
        for (Island is : game.islands) {
            double[] xy = new double[2 * is.size()];
            for (int k = 0; k < is.size(); k++) {
                xy[2 * k] = is.xs[k];
                xy[2 * k + 1] = is.ys[k];
            }
            g.islands.add(new ViewGlobal.Island(is.height, xy));
        }
        ShipType[] types = ShipType.values();
        g.types = new ViewGlobal.ShipClass[types.length];
        for (ShipType t : types) g.types[t.ordinal()] = shipClass(t);
        g.shipOwner = new int[game.ships.length];
        g.shipType = new int[game.ships.length];
        for (Ship s : game.ships) {
            g.shipOwner[s.id] = s.owner;
            g.shipType[s.id] = s.type.ordinal();
        }
        if (launchers) {
            StaticData.TorpedoSpec tp = StaticData.get().torpedo;
            g.torpedo = new ViewGlobal.Torpedo();
            g.torpedo.speed = tp.speed();
            g.torpedo.range = tp.range();
            g.torpedo.damage = tp.damage();
            g.torpedo.armingSeconds = tp.armingTime();
            g.torpedo.detection = tp.detection();
        }
        return g;
    }

    private ViewGlobal.ShipClass shipClass(ShipType type) {
        StaticData.ShipSpec sp = StaticData.get().ship(type);
        GunShip gun = sp.gun;
        TargetSpec ts = gun.target;
        ViewShipData.Type vt = ViewShipData.TYPES[type.ordinal()];
        ViewGlobal.ShipClass c = new ViewGlobal.ShipClass();
        c.name = vt.name();
        c.species = vt.species();
        c.hp = sp.hp;
        c.length = type.length;
        c.beam = type.beam;
        c.hullA = ts.a();
        c.hullB = ts.b();
        c.superA = ts.superA();
        c.superB = ts.superB();
        c.deckHeight = ts.deckHeight();
        c.finderHeight = ts.finderHeight();
        c.citadel = ts.hasCitadel() ? new double[] {ts.a() * 0.5, ts.citadelTop()} : null;
        c.armour = new int[] {(int) ts.armourSuper(), (int) ts.armourBow(), (int) ts.armourMid()};
        c.concealment = sp.concealment;
        c.gunRange = gun.maxRange;
        c.gunReloadTurns = sp.gunReloadTurns;
        c.gearSpeeds = sp.gears.clone();
        MountSpec[] tur = gun.turrets(), lau = gun.launchers();
        c.turrets = new ViewGlobal.Mount[tur.length];
        for (int i = 0; i < tur.length; i++) c.turrets[i] = mount(tur[i], vt.mounts()[i]);
        c.launchers = new ViewGlobal.Mount[launchers ? lau.length : 0];
        for (int i = 0; i < c.launchers.length; i++) c.launchers[i] = mount(lau[i], vt.mounts()[tur.length + i]);
        c.torpedoReloadTurns = sp.torpedoReloadTurns;
        int[] ks = consumables[type.ordinal()];
        c.consumables = new ViewGlobal.Consumable[ks.length];
        for (int i = 0; i < ks.length; i++) {
            int k = ks[i];
            double work = k == Ship.DCP ? sp.dcpWork : k == Ship.HEAL ? sp.healWork : sp.hydroWork;
            double reload = k == Ship.DCP ? sp.dcpReload : k == Ship.HEAL ? sp.healReload : sp.hydroReload;
            ViewGlobal.Consumable v = new ViewGlobal.Consumable(k, sp.charges[k], work, reload);
            if (k == Ship.HEAL) v.healPerSecond = sp.healPerS;
            if (k == Ship.HYDRO) {
                v.shipRange = sp.hydroShips;
                v.torpedoRange = sp.hydroTorpedoes;
            }
            c.consumables[i] = v;
        }
        c.fireNodes = sp.fireNodes;
        c.fireSeconds = sp.fireDuration;
        c.fireDps = sp.fireDamagePerS;
        c.floodNodes = sp.floodNodes;
        c.floodSeconds = sp.floodDuration;
        c.floodDps = sp.floodDamagePerS;
        c.he.alphaDamage = gun.he.alphaDamage();
        c.he.penetration = gun.he.hePenetration();
        c.he.fireChance = gun.he.fireChance();
        c.ap.alphaDamage = gun.ap.alphaDamage();
        c.ap.ricochetStart = StrictMath.toDegrees(StrictMath.acos(gun.ap.cosRicochetStart()));
        c.ap.ricochetAlways = StrictMath.toDegrees(StrictMath.acos(gun.ap.cosRicochetAlways()));
        c.dispSlope = vt.slope();
        c.dispBase = vt.base();
        c.dispTaper = vt.taper();
        c.dispDelim = vt.delim();
        c.dispSigma = vt.sigma();
        c.dispRatio = vt.ratio().clone();
        Dispersion d = gun.dispersion;
        c.dispersionBase = new double[Dispersion.BASE_POINTS][];
        for (int k = 0; k < Dispersion.BASE_POINTS; k++) c.dispersionBase[k] = new double[] {d.baseC(k), d.baseD(k)};
        return c;
    }

    private static ViewGlobal.Mount mount(MountSpec ms, ViewShipData.Mount vm) {
        ViewGlobal.Mount m = new ViewGlobal.Mount();
        m.forward = ms.forward;
        m.lateral = vm.lateral();
        m.height = vm.height();
        m.yawDeg = vm.yawDeg();
        m.arc = vm.arc() == null ? null : vm.arc().clone();
        m.deadZones = new double[vm.dead().length][];
        for (int k = 0; k < m.deadZones.length; k++) m.deadZones[k] = vm.dead()[k].clone();
        m.barrels = ms.barrels;
        m.rate = vm.rate();
        m.spread = vm.spread() == null ? null : vm.spread().clone();
        return m;
    }

    // ------------------------------------------------------------------ data consistency

    private static boolean checked;

    /**
     * Start-up check that the display-only {@link ViewShipData} agrees
     * with the gun data the referee plays with (gun_ships.txt and gun_dispersion.txt, generated from the same file):
     * per type the names, the number of mounts and per mount the forward position, the rest direction, the arc (cosine
     * within 1e-9 of the 9-decimal text), the traverse step (tan(rate * 0.05 s) within 1e-12) and the dead zones; the
     * launcher spreads against the torpedo fans; the dispersion formula. A mismatch stops the referee.
     */
    static synchronized void checkViewShipData() {
        if (checked) return;
        List<String> bad = new ArrayList<>();
        StaticData sd = StaticData.get();
        for (ShipType type : ShipType.values()) {
            ViewShipData.Type vt = ViewShipData.TYPES[type.ordinal()];
            GunShip gun = sd.ship(type).gun;
            String tag = type + ": ";
            if (!vt.name().toUpperCase().replace(' ', '_').equals(type.name())) bad.add(tag + "name " + vt.name());
            if (vt.mounts().length != gun.mounts.length) {
                bad.add(tag + vt.mounts().length + " view mounts, " + gun.mounts.length + " in the gun data");
                continue;
            }
            for (int i = 0; i < gun.mounts.length; i++) {
                MountSpec ms = gun.mounts[i];
                ViewShipData.Mount vm = vt.mounts()[i];
                String mt = tag + vm.hardpoint() + " ";
                if (vm.forward() != ms.forward) bad.add(mt + "forward " + vm.forward() + " vs " + ms.forward);
                if (!(vm.yawDeg() == 0.0 && ms.rest == 1.0) && !(vm.yawDeg() == 180.0 && ms.rest == -1.0)) bad.add(mt + "yaw");
                if ((vm.arc() == null) != ms.fullCircle()) bad.add(mt + "arc");
                else if (vm.arc() != null && (vm.arc()[0] != -vm.arc()[1]
                    || Math.abs(StrictMath.cos(StrictMath.toRadians(vm.arc()[1])) - ms.arcCos) > 1e-9)) bad.add(mt + "arc");
                if (Math.abs(StrictMath.tan(StrictMath.toRadians(vm.rate() * 0.05)) - ms.stepQ) > 1e-12) bad.add(mt + "rate");
                if (vm.dead().length != ms.deadZones()) bad.add(mt + "dead zones");
                else {
                    for (int k = 0; k < ms.deadZones(); k++) {
                        double from = vm.dead()[k][0], to = vm.dead()[k][1];
                        // A front zone [-D, D] or a back zone [E, -E] (through 180 degrees), E > 0.
                        boolean back = from > 0;
                        double edge = back ? from : to;
                        if (from != -to || back != ms.deadBack(k)
                            || Math.abs(StrictMath.cos(StrictMath.toRadians(edge)) - ms.deadCos(k)) > 1e-9) bad.add(mt + "dead zone " + k);
                    }
                }
                if (ms.kind == 'T') {
                    if (vm.spread() == null || vm.spread().length != sd.fans.length) bad.add(mt + "spreads");
                    else for (int k = 0; k < sd.fans.length; k++) if (vm.spread()[k] != sd.fans[k].spread()) bad.add(mt + "spread " + k);
                }
            }
            Dispersion d = gun.dispersion;
            if (Math.abs(vt.slope() - (d.idealRadius - d.minRadius) / d.idealDistance * 1000.0) > 1e-9
                || Math.abs(vt.base() - 30.0 * d.minRadius) > 1e-9 || vt.taper() != d.taperDist || vt.delim() != d.delim
                || vt.ratio()[0] != d.radiusOnZero || vt.ratio()[1] != d.radiusOnDelim || vt.ratio()[2] != d.radiusOnMax)
                bad.add(tag + "dispersion");
        }
        if (!bad.isEmpty()) throw new IllegalStateException("ViewShipData disagrees with the gun data: " + bad);
        checked = true;
    }
}
