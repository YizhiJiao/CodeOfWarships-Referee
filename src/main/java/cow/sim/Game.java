package cow.sim;

import cow.sim.geo.Geo;
import cow.sim.geo.Island;
import cow.sim.geo.IslandGen;
import cow.sim.gun.Ammo;
import cow.sim.gun.GunData;
import cow.sim.gun.Salvo;
import cow.sim.gun.SalvoResult;
import cow.sim.gun.TargetPose;
import cow.sim.gun.Turret;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

/**
 * Game state and turn resolution, independent of the CodinGame SDK.
 *
 * <p>Map: a square of side 36, 42 or 48 km. Three zones lie along one diagonal or the
 * horizontal centre line. The fleets and islands are reflected across that line.
 *
 * <p>Scoring: start at 200; +2 per owned zone per turn; +60 per enemy ship sunk, -100 per own
 * ship lost. A player wins at 1000 points, when the opponent drops to 0 or below, or when the whole enemy
 * fleet is sunk; both at once is a draw. After turn 300 the higher score wins.
 *
 * <p>Turn ({@link #step}): t = 0 fire orders and ammunition, torpedo launches and consumables; 30 sub-steps
 * of motion, ship-ship contact, mount traverse, zone leaving, torpedoes, salvo landings, fires, floods and repairs;
 * end of turn: hit points rounded and sinking, capture, score and end, rounding. The protocol lines are
 * {@link #initLines} and {@link #turnLines}.
 *
 * <p>League 2: torpedo fans ({@link #launchTorpedoes}, {@link #moveTorpedoes}),
 * the deterministic fire and flood accumulators ({@link #addFire}, {@link #addFlood}), fire and flood damage over
 * time, the damage control party and the repair party with its pool of recoverable hit points ({@link #consumable},
 * {@link #statusTicks}).
 *
 * <p>League 3: vision at the end of every turn on the printed state
 * ({@link #updateVision}: concealment, firing exposure, team vision, hydroacoustic search), hidden enemies printed at
 * their last known state ({@link Sighting}), torpedo spotting after every torpedo move ({@link #spotTorpedo}).
 *
 * <p>League 4: islands stop hulls ({@link Ship#substep(double, Island[])}, push-outs
 * in {@link #separateHulls}), torpedoes ({@link #moveTorpedoes}), shells ({@link IslandBlocker}) and sight
 * ({@link Geo#lineOfSight} in the vision).
 */
public final class Game {
    public static final int PLAYERS = 2;
    public static final int SHIPS_PER_PLAYER = ShipType.FLEET.length;
    public static final int MAX_TURNS = 300;
    /** One turn is 3 s of game time, simulated as 30 sub-steps of 0.1 s. */
    public static final int SUBSTEPS = ShipData.SUBSTEPS;
    public static final double DT = ShipData.DT;
    public static final int TURN_SECONDS = 3;

    // Map generation.
    public static final int[] MAP_SIDES = {36_000, 42_000, 48_000};
    /**
     * Distance between the middle zone and each outer zone along the mirror axis, drawn per map in thousandths of the
     * side (25% to 45%, subject to the horizontal map boundary). The outer zones are the same distance
     * from the middle one, so the map stays a mirror image.
     */
    public static final int ZONE_SPACING_MIN_PERMILLE = 250, ZONE_SPACING_MAX_PERMILLE = 450;
    public static final int ZONE_RADIUS_MIN = 2_000, ZONE_RADIUS_MAX = 4_500;
    /** Zone radius is also capped at this fraction of the spacing so the zones never overlap. */
    public static final double ZONE_RADIUS_SPACING_CAP = 0.45;
    /** Fraction of the side from the corner to the midpoint of the rear rank on each axis. */
    public static final double SPAWN_MARGIN = 0.25;
    /** Separation of BB and CA, and the lead of DD over their midpoint (metres). */
    public static final double SPAWN_GAP = 1_000;

    // Scoring.
    public static final int START_SCORE = 200, WIN_SCORE = 1000;
    public static final int ZONE_INCOME = 2, SINK_BONUS = 60, LOSS_PENALTY = 100;
    /**
     * 210 points take a zone. Each ship in the zone adds
     * CAPTURE_STEP[n] per turn, n = own ships in the zone: one ship needs 10 turns, two or more need 7.
     */
    public static final int CAPTURE_POINTS = 210;
    public static final int[] CAPTURE_STEP = {0, 21, 15, 10};

    /** League 3: after firing the main guns the detection range is the gun range for 20 s. */
    public static final int BLOOM_TICKS = 200;

    public static final int DRAW = -1;

    /**
     * Why an order was ignored, one bit each (the viewer's IGNORED event):
     * FIRE of a turret not loaded; FIRE that cannot bear (arc, more than one traverse step); a feature locked in the
     * league (AP, torpedoes, consumables); a consumable not fitted, out of charges or not ready; TORP not loaded, aimed
     * at the launcher or unable to bear; anything else (a fire point at the gun, no such launcher, duplicate orders).
     */
    public static final int IGN_NOT_LOADED = 1, IGN_NOT_ON_TARGET = 2, IGN_LOCKED = 4, IGN_CONSUMABLE = 8, IGN_TORPEDO = 16,
        IGN_OTHER = 32;

    /**
     * Starting positions and scoring. The referee uses {@link #DEFAULT}.
     *
     * @param spawnMargin the rear rank's midpoint starts this fraction of the side from its corner on each axis
     * @param zoneIncome  points per owned zone per turn
     * @param winScore    points that win the game
     */
    public record Rules(double spawnMargin, int zoneIncome, int winScore) {
        public static final Rules DEFAULT = new Rules(SPAWN_MARGIN, ZONE_INCOME, WIN_SCORE);
    }

    public enum EventKind {CAPTURE, SINK, RAM, TORPEDO}

    /**
     * Something worth a line in the game summary. subject is a zone id or a ship id; other is a ship id or -1.
     * TORPEDO: player and subject are the ship hit, other the launching ship, amount the damage.
     */
    public record Event(EventKind kind, int player, int subject, int other, double amount) {
        public Event(EventKind kind, int player, int subject) {
            this(kind, player, subject, -1, 0);
        }
    }

    /** A salvo that landed this turn, in sub-step 1..30, with the enemy ship ids it was resolved against. */
    public record Landing(Shell shell, int substep, SalvoResult result, int[] targets) {
    }

    /** A new contact between enemy ships fast enough to ram, in sub-step 1..30. */
    public record Ram(int substep, int a, int b, double damageToA, double damageToB) {
    }

    /** How a torpedo left the water: it hit a ship (a dud inside the arming time: damage 0), ran its range, or hit an island. */
    public enum TorpedoCause {HIT, RANGE, ISLAND}

    /**
     * A torpedo that left the water in sub-step 1..30 of the last turn: cause, the ship hit (-1 if none), damage, and
     * where it ended (the hit point x0 + (x1 - x0) * t on its last segment, or the end of its run).
     */
    public record TorpedoEnd(Torpedo torpedo, int substep, TorpedoCause cause, int target, double damage, double x,
                             double y) {
    }

    /** League 3+: a torpedo that its owner's opponent saw for the first time, in sub-step 1..30 (viewer event 5). */
    public record TorpedoSpot(Torpedo torpedo, int substep) {
    }

    /** Fire, flood and consumable changes, for the viewer. */
    public enum EffectKind {FIRE, FIRE_OUT, FLOOD, FLOOD_OUT, CONSUMABLE}

    /**
     * One change of the last turn: substep 0 is t = 0 (consumables, and the fires and floods a damage control party
     * puts out), 1..30 a sub-step. value: the node started (FIRE, FLOOD), the number of nodes that ended (FIRE_OUT,
     * FLOOD_OUT), or the consumable (CONSUMABLE: Ship.DCP, HEAL or HYDRO).
     */
    public record Effect(EffectKind kind, int substep, int ship, int value) {
    }

    /** Why a game ended. */
    public enum End {NONE, SCORE, SCORE_EXHAUSTED, FLEET_DESTROYED, TURN_LIMIT, FORFEIT}

    public final long seed;
    public final League league;
    public final Rules rules;
    public final int side;
    /** Slope of the zone line: +1 southwest, 0 south, -1 southeast for player 0. */
    public final int slope;
    /** Distance from the middle zone to each outer zone along the mirror axis, metres (drawn per map, v1.1). */
    public final double zoneSpacing;
    public final Zone[] zones;
    /** Islands (league 4; empty before). Island 2k + 1 is the mirror image of island 2k. */
    public final Island[] islands;
    /** Ships by id: ids 0..2 belong to player 0, 3..5 to player 1, in ShipType.FLEET order. */
    public final Ship[] ships;
    public final int[] score = {START_SCORE, START_SCORE};
    /** Number of turns already played. */
    public int turn;
    /** Salvos in flight, in fire order. */
    public final List<Shell> shells = new ArrayList<>();
    /** Torpedoes in the water, in launch order (league 2+). */
    public final List<Torpedo> torpedoes = new ArrayList<>();
    private boolean over;
    private int winner = DRAW;
    private End end = End.NONE;
    private final boolean[] forfeited = new boolean[PLAYERS];
    private final List<Event> events = new ArrayList<>();
    private final List<Shell> fired = new ArrayList<>();
    private final List<Landing> landings = new ArrayList<>();
    private final List<Ram> rams = new ArrayList<>();
    private final List<Torpedo> launched = new ArrayList<>();
    private final List<TorpedoEnd> torpedoEnds = new ArrayList<>();
    private final List<Effect> effects = new ArrayList<>();
    private final List<TorpedoSpot> torpedoSpots = new ArrayList<>();
    private final List<List<String>> notes = List.of(new ArrayList<>(), new ArrayList<>());
    /** Per ship id: reasons why its orders of the turn were ignored, bits IGN_*. */
    private final int[] ignored = new int[PLAYERS * SHIPS_PER_PLAYER];
    /**
     * Everything the hooks recorded during the last turn, in the order it happened (Effect, Ram, TorpedoEnd, TorpedoSpot
     * and Landing records): the viewer writes the events of one instant in this order.
     */
    private final List<Object> timeline = new ArrayList<>();
    /** League 4: the islands stop shells; null without islands. */
    private final IslandBlocker islandBlocker;
    /** Ship pairs whose hulls overlapped after the last sub-step (damage only when a contact starts). */
    private final boolean[][] contact;
    private final boolean[][] overlap;
    private int nextShell, nextTorpedo;

    public Game(long seed, int leagueLevel) {
        this(seed, leagueLevel, Rules.DEFAULT, 0, 0);
    }

    /**
     * Balance studies: other rules, and optionally a forced map side and zone radius (0 = drawn from the seed
     * as usual). A forced radius must lie in the range the side allows.
     */
    public Game(long seed, int leagueLevel, Rules rules, int forceSide, int forceRadius) {
        this.seed = seed;
        this.league = League.of(leagueLevel);
        this.rules = rules;
        Rng rng = new Rng(seed);

        int drawnSide = MAP_SIDES[rng.nextInt(MAP_SIDES.length)];
        side = forceSide > 0 ? forceSide : drawnSide;
        // A separate stream keeps the map size independent of the orientation.
        slope = 1 - new Rng(seed ^ 0x4c41594f5554L).nextInt(3);
        int c = side / 2;
        int maxSpacing = ZONE_SPACING_MAX_PERMILLE;
        if (slope == 0) maxSpacing = Math.min(maxSpacing, (c - ZONE_RADIUS_MIN) * 1000 / side);
        double spacing = rng.nextInt(ZONE_SPACING_MIN_PERMILLE, maxSpacing) * (double) side / 1000;
        int rMax = maxZoneRadius(side, spacing);
        if (slope == 0) rMax = Math.min(rMax, c - (int) spacing);
        int radius = rng.nextInt(ZONE_RADIUS_MIN, rMax);
        if (forceRadius > 0) {
            if (forceRadius < ZONE_RADIUS_MIN || forceRadius > ZONE_RADIUS_MAX)
                throw new IllegalArgumentException("zone radius " + forceRadius);
            radius = forceRadius;
            spacing = Math.max(spacing, Math.ceil(radius / ZONE_RADIUS_SPACING_CAP));
            if (slope == 0) spacing = Math.min(spacing, (double) (c - radius));
        }
        zoneSpacing = spacing;
        double unit = slope == 0 ? 1.0 : Math.sqrt(0.5);
        int off = (int) Math.round(spacing * unit);
        // Keep the actual centre distance inside the interval after metre rounding.
        if (slope != 0) {
            off = Math.max(off, (int) Math.ceil(side * unit * ZONE_SPACING_MIN_PERMILLE / 1000));
            off = Math.min(off, (int) Math.floor(side * unit * ZONE_SPACING_MAX_PERMILLE / 1000));
        }
        ships = new Ship[PLAYERS * SHIPS_PER_PLAYER];
        zones = new Zone[] {
            new Zone(0, c - off, c - slope * off, radius, ships.length),
            new Zone(1, c, c, radius, ships.length),
            new Zone(2, c + off, c + slope * off, radius, ships.length),
        };

        // Columns follow the zone line from A to C. DD leads perpendicular to it.
        double m = slope == 0 ? 0.15 * side : rules.spawnMargin() * side;
        double h = Num.round(unit, Num.HEADING);
        double step = SPAWN_GAP * unit;
        for (int i = 0; i < SHIPS_PER_PLAYER; i++) {
            double across = i == 0 ? step / 2 : i == 1 ? -step / 2 : 0;
            double ahead = i == 2 ? step : 0;
            double x = Num.round(c - slope * (c - m) + across + slope * ahead, Num.POS);
            double y = Num.round(side - m + slope * across - ahead, Num.POS);
            ships[i] = new Ship(i, 0, ShipType.FLEET[i], x, y, slope * h, -h);
            ships[SHIPS_PER_PLAYER + i] = new Ship(SHIPS_PER_PLAYER + i, 1, ShipType.FLEET[i],
                    mirrorX(x,y), mirrorY(x,y), -slope * h, h);
        }
        islands = league.islands ? IslandGen.generate(rng, side, zones, ships) : new Island[0];
        islandBlocker = islands.length > 0 ? new IslandBlocker(islands) : null;

        // Consumables start ready with their charges once unlocked (0 while locked).
        for (Ship s : ships) {
            if (league.consumables) {
                s.consumableCharges[Ship.DCP] = s.spec.charges[Ship.DCP];
                s.consumableCharges[Ship.HEAL] = s.spec.charges[Ship.HEAL];
            }
            if (league.hydro) s.consumableCharges[Ship.HYDRO] = s.spec.charges[Ship.HYDRO];
        }
        contact = new boolean[ships.length][ships.length];
        overlap = new boolean[ships.length][ships.length];
        // League 3+: what the enemy knows starts as the starting state; then the vision of the starting state.
        for (Ship s : ships) s.seen.record(s, captureOf(s), 0);
        updateVision();
    }

    public double mirrorX(double x, double y) {
        return slope == 1 ? y : slope == 0 ? x : Num.round(side - y, Num.POS);
    }

    public double mirrorY(double x, double y) {
        return slope == 1 ? x : Num.round(side - (slope == 0 ? y : x), Num.POS);
    }

    private boolean mirroredPoint(double x, double y, double u, double v) {
        if (slope == 1) return x == v && y == u;
        return Math.abs((slope == 0 ? x : side - y) - u) < 1e-7
            && Math.abs(side - (slope == 0 ? y : x) - v) < 1e-7;
    }

    private boolean mirroredVector(double x, double y, double u, double v) {
        return slope == 0 ? x == u && y == -v : slope * x == v && slope * y == u;
    }

    /** Largest zone radius for this spacing: min(4500, floor(0.45 x spacing)). */
    public static int maxZoneRadius(int side, double spacing) {
        return (int) Math.min(ZONE_RADIUS_MAX, Math.floor(ZONE_RADIUS_SPACING_CAP * spacing));
    }

    /** Largest zone radius any map of this side can draw (at the widest spacing). */
    public static int maxZoneRadius(int side) {
        return maxZoneRadius(side, ZONE_SPACING_MAX_PERMILLE * (double) side / 1000);
    }

    // ------------------------------------------------------------------ protocol

    /**
     * Lines sent once, before the first turn's input: player id, league, map, zones, islands, fleet
     * size, then four counted blocks of static data: constants (a "game" line and ship_constants.txt),
     * gun_ships.txt, gun_dispersion.txt and gun_ballistics.txt, verbatim. The same in every league.
     */
    public List<String> initLines(int player) {
        List<String> out = new ArrayList<>();
        out.add(Integer.toString(player));
        out.add(Integer.toString(league.level));
        out.add(Integer.toString(side));
        out.add(Integer.toString(zones.length));
        for (Zone z : zones) out.add(z.id + " " + z.x + " " + z.y + " " + z.radius);
        out.add(Integer.toString(islands.length));
        for (Island isl : islands) out.add(isl.toLine());
        out.add(Integer.toString(SHIPS_PER_PLAYER));
        List<String> consts = new ArrayList<>();
        consts.add(gameLine());
        consts.addAll(StaticData.lines(StaticData.get().constantsText));
        addBlock(out, consts);
        GunData g = StaticData.get().guns;
        addBlock(out, StaticData.lines(g.shipsText));
        addBlock(out, StaticData.lines(g.dispersionText));
        addBlock(out, StaticData.lines(g.ballisticsText));
        return out;
    }

    private static void addBlock(List<String> out, List<String> lines) {
        out.add(Integer.toString(lines.size()));
        out.addAll(lines);
    }

    /**
     * game maxTurns turnSeconds substeps dt startScore winScore zoneIncome sinkBonus lossPenalty capturePoints
     * captureStep1 captureStep2 captureStep3
     */
    public String gameLine() {
        return "game " + MAX_TURNS + " " + TURN_SECONDS + " " + SUBSTEPS + " " + Num.fmt(DT, 1) + " " + START_SCORE + " "
            + rules.winScore() + " " + rules.zoneIncome() + " " + SINK_BONUS + " " + LOSS_PENALTY + " " + CAPTURE_POINTS
            + " " + CAPTURE_STEP[1] + " " + CAPTURE_STEP[2] + " " + CAPTURE_STEP[3];
    }

    /**
     * Lines sent every turn: turn and scores; zones; own ships (full state); enemy ships;
     * own turrets; own torpedo launchers (league 2+); every salvo in flight; visible torpedoes (league 2+).
     * Every number is printed at the precision the referee keeps, so a player can simulate exactly.
     */
    public List<String> turnLines(int player) {
        int opp = 1 - player;
        List<String> out = new ArrayList<>();
        out.add(turn + " " + score[player] + " " + score[opp]);
        for (Zone z : zones) {
            int owner = z.owner == Zone.NEUTRAL ? 0 : z.owner == player ? 1 : -1;
            out.add(z.id + " " + owner + " " + z.progress(ships, player) + " " + z.progress(ships, opp));
        }
        for (Ship s : ships) if (s.owner == player) out.add(ownShipLine(s));
        // League 3+: a hidden enemy is printed with visible = 0 and its last known state.
        for (Ship s : ships) if (s.owner == opp) out.add(enemyShipLine(s));
        List<String> mounts = new ArrayList<>();
        for (Ship s : ships) {
            if (s.owner != player) continue;
            for (int t = 0; t < Ship.TURRETS; t++)
                mounts.add(s.id + " " + t + " " + mountState(s.turrets[t]) + " " + s.reload[t] + " " + s.ammo[t]);
        }
        addBlock(out, mounts);
        mounts.clear();
        if (league.torpedoes) {
            for (Ship s : ships) {
                if (s.owner != player) continue;
                for (int l = 0; l < s.launchers.length; l++)
                    mounts.add(s.id + " " + l + " " + mountState(s.launchers[l]) + " " + s.launcherReload[l]);
            }
        }
        addBlock(out, mounts);
        List<String> shellLines = new ArrayList<>();
        for (Shell sh : shells) shellLines.add(shellLine(sh, player));
        addBlock(out, shellLines);
        // League 2: every torpedo is visible to both players. League 3+: the reader's own torpedoes and the opponent's
        // spotted ones.
        List<String> torpedoLines = new ArrayList<>();
        for (Torpedo t : torpedoes) if (visibleTo(t, player)) torpedoLines.add(torpedoLine(t, player));
        addBlock(out, torpedoLines);
        return out;
    }

    /** True if the player sees the torpedo: always before league 3; from league 3 its own, or a spotted one. */
    public boolean visibleTo(Torpedo t, int player) {
        return !league.concealment || t.owner == player || t.spotted;
    }

    /** torpedoId owner x y dx dy age (owner 1 = the reader's, -1 = the opponent's) */
    private static String torpedoLine(Torpedo t, int player) {
        return t.id + " " + (t.owner == player ? 1 : -1) + " " + Num.fmt(t.x, Num.POS) + " " + Num.fmt(t.y, Num.POS) + " "
            + Num.fmt(t.dx, Num.HEADING) + " " + Num.fmt(t.dy, Num.HEADING) + " " + t.age;
    }

    /**
     * id type x y hx hy u v r rudder power hp capture gear rudderGear fire0..3 flood0..1 fireAcc floodAcc
     * dcpCharges dcpActive dcpCooldown healCharges healActive healCooldown healPool hydroCharges hydroActive
     * hydroCooldown detected bloom
     */
    private String ownShipLine(Ship s) {
        StringBuilder sb = new StringBuilder();
        sb.append(s.id).append(' ').append(s.type).append(' ').append(motionState(s)).append(' ')
            .append(Num.fmt(s.hp, Num.HP)).append(' ').append(captureOf(s)).append(' ').append(s.gear).append(' ')
            .append(s.rudderGear);
        for (int t : s.fireTicks) sb.append(' ').append(seconds(t));
        for (int t : s.floodTicks) sb.append(' ').append(seconds(t));
        sb.append(' ').append(Num.fmt(s.fireAcc, Num.ACCUMULATOR)).append(' ').append(Num.fmt(s.floodAcc, Num.ACCUMULATOR));
        for (int k = 0; k < Ship.CONSUMABLES; k++) {
            sb.append(' ').append(s.consumableCharges[k]).append(' ').append(seconds(s.consumableActive[k])).append(' ')
                .append(s.consumableCooldown[k]);
            if (k == Ship.HEAL) sb.append(' ').append(Num.fmt(s.healPool, Num.HP));
        }
        sb.append(' ').append(s.detected ? 1 : 0).append(' ').append(seconds(s.bloomTicks));
        return sb.toString();
    }

    /**
     * id type visible x y hx hy u v r rudder power hp capture fire0..3 flood0..1. Visible (always before league 3, and
     * for a sunk ship): the current state. Hidden (league 3+): visible = 0 and the {@link Sighting} values, the state
     * printed at the end of the last turn at which the enemy saw the ship (the starting state if never).
     */
    private String enemyShipLine(Ship s) {
        StringBuilder sb = new StringBuilder();
        sb.append(s.id).append(' ').append(s.type).append(' ');
        if (s.detected) {
            sb.append(1).append(' ').append(motionState(s)).append(' ').append(Num.fmt(s.hp, Num.HP)).append(' ')
                .append(captureOf(s));
            for (int t : s.fireTicks) sb.append(' ').append(seconds(t));
            for (int t : s.floodTicks) sb.append(' ').append(seconds(t));
        } else {
            Sighting k = s.seen;
            sb.append(0).append(' ').append(motionState(k.x, k.y, k.hx, k.hy, k.u, k.v, k.r, k.rudder, k.power)).append(' ')
                .append(Num.fmt(k.hp, Num.HP)).append(' ').append(k.capture);
            for (int t : k.fireTicks) sb.append(' ').append(seconds(t));
            for (int t : k.floodTicks) sb.append(' ').append(seconds(t));
        }
        return sb.toString();
    }

    /** owner shipId turret ammo originX originY aimX aimY substepsLeft (owner 1 = the reader's, -1 = the opponent's) */
    private static String shellLine(Shell sh, int player) {
        Salvo s = sh.salvo;
        return (sh.owner == player ? 1 : -1) + " " + sh.shipId + " " + sh.turret + " " + sh.ammo + " "
            + Num.fmt(s.originX, Num.POS) + " " + Num.fmt(s.originY, Num.POS) + " " + Num.fmt(s.aimX, Num.POS) + " "
            + Num.fmt(s.aimY, Num.POS) + " " + sh.substepsLeft;
    }

    /** Mount direction in the ship frame, dx dy (1e-6). */
    private static String mountState(Turret t) {
        return Num.fmt(t.dx, Num.HEADING) + " " + Num.fmt(t.dy, Num.HEADING);
    }

    /** Sub-steps of 0.1 s printed as seconds with one decimal (exact). */
    private static String seconds(int ticks) {
        return Num.fmt(ticks / 10.0, Num.SECONDS);
    }

    /**
     * The ship's own capture progress (its contribution, {@link Zone#contribution}). After a turn a ship holds
     * progress in at most one zone, the one its centre was in at the end of the turn ({@link #resolveZone}
     * clears it everywhere else, and zones never overlap), so this is the sum over the zones.
     */
    public int captureOf(Ship s) {
        int sum = 0;
        for (Zone z : zones) sum += z.contribution[s.id];
        return sum;
    }

    /** x y hx hy u v r rudder power, each printed at its rounding precision. */
    public static String motionState(Ship s) {
        return motionState(s.x, s.y, s.hx, s.hy, s.u, s.v, s.r, s.rudder, s.power);
    }

    private static String motionState(double x, double y, double hx, double hy, double u, double v, double r,
                                      double rudder, double power) {
        return Num.fmt(x, Num.POS) + " " + Num.fmt(y, Num.POS) + " "
            + Num.fmt(hx, Num.HEADING) + " " + Num.fmt(hy, Num.HEADING) + " "
            + Num.fmt(u, Num.SPEED) + " " + Num.fmt(v, Num.SPEED) + " " + Num.fmt(r, Num.YAW_RATE) + " "
            + Num.fmt(rudder, Num.RUDDER) + " " + Num.fmt(power, Num.POWER);
    }

    /**
     * Apply one player's orders (fleet order) for the next {@link #step}. Orders for sunk ships are ignored. Clears
     * the player's notes (ignored actions) and adds the parsing notes of the orders.
     */
    public void setCommands(int player, Command[] commands) {
        if (over) throw new IllegalStateException("game is over");
        if (player < 0 || player >= PLAYERS || commands == null || commands.length != SHIPS_PER_PLAYER)
            throw new IllegalArgumentException("expected a valid seat and three commands");
        for (int i = 0; i < SHIPS_PER_PLAYER; i++)
            if (ships[player * SHIPS_PER_PLAYER + i].alive && commands[i] == null)
                throw new IllegalArgumentException("missing command for ship " + i);
        notes.get(player).clear();
        for (int i = 0; i < SHIPS_PER_PLAYER; i++) {
            Ship s = ships[player * SHIPS_PER_PLAYER + i];
            ignored[s.id] = 0;
            if (!s.alive) {
                s.orders = null;
                continue;
            }
            Command c = commands[i];
            s.apply(c);
            s.orders = c;
            s.message = c.message();
            for (String n : c.notes()) notes.get(player).add(s.type + " " + n);
            if (!c.notes().isEmpty()) ignored[s.id] |= IGN_OTHER; // duplicate orders
        }
    }

    /** Ignored actions of the player's last orders, for the game summary. */
    public List<String> notes(int player) {
        return notes.get(player);
    }

    /** An ignored order: a line of the game summary, and the reason bit for the viewer ({@link #ignoredMask}). */
    private void note(Ship s, String action, String why, int reason) {
        notes.get(s.owner).add(s.type + " " + action + ": " + why);
        ignored[s.id] |= reason;
    }

    /**
     * Reasons why orders of the ship were ignored in the last turn, a bit mask of {@link #IGN_NOT_LOADED}
     * ..{@link #IGN_OTHER}; 0 if none. The viewer's IGNORED event uses the same bits.
     */
    public int ignoredMask(int shipId) {
        return ignored[shipId];
    }

    // ------------------------------------------------------------------ turn resolution

    /** Resolve one turn with the orders already set. */
    public void step() {
        if (over) throw new IllegalStateException("game is over");
        events.clear();
        fired.clear();
        landings.clear();
        rams.clear();
        launched.clear();
        torpedoEnds.clear();
        effects.clear();
        torpedoSpots.clear();
        timeline.clear();
        for (Ship s : ships) {
            s.damageThisTurn = 0;
            s.blocked = false;
        }
        for (Zone z : zones) Arrays.fill(z.leftThisTurn, false);

        // 2. t = 0: normalise, then fire orders and ammunition in ship id order.
        savePoses(0);
        for (Ship s : ships) s.beginTurn();
        for (Ship s : ships) if (s.alive && s.orders != null) startOfTurn(s);

        // 3. Sub-steps.
        for (int k = 1; k <= SUBSTEPS; k++) {
            if (k > 1) savePoses(k - 1);
            for (Ship s : ships) s.substep(side, islands);
            collide(k);
            for (Ship s : ships) traverse(s);
            markZoneLeavers();
            if (league.torpedoes) moveTorpedoes(k);
            landShells(k);
            statusTicks(k);
            for (Ship s : ships) if (s.bloomTicks > 0) s.bloomTicks--;
        }
        endOfTurn();
        for (Ship s : ships) s.orders = null;
    }

    /** t = 0 orders of one ship: turrets (fire, then ammunition), launchers 0..1, consumables DCP, HEAL, HYDRO. */
    private void startOfTurn(Ship s) {
        Command c = s.orders;
        for (int t = 0; t < Ship.TURRETS; t++) {
            boolean firedNow = c.turretOrder(t) == Command.FIRE && fireTurret(s, t, c.turretX(t), c.turretY(t));
            if (c.ammo(t) != null) switchAmmo(s, t, c.ammo(t), firedNow);
        }
        for (int l = 0; l < Command.LAUNCHERS; l++) {
            int o = c.launcherOrder(l);
            if (o == Command.NONE) continue;
            String what = (o == Command.FIRE ? "TORP " : "TAIM ") + l;
            if (!league.torpedoes) note(s, what, "torpedoes are locked in league " + league.level, IGN_LOCKED);
            else if (l >= s.launchers.length) note(s, what, "no torpedo launcher " + l, IGN_OTHER);
            else if (o == Command.FIRE) launchTorpedoes(s, l, c.launcherX(l), c.launcherY(l), c.spread(l));
        }
        consumable(s, Ship.DCP, c.dcp(), "DCP", league.consumables);
        consumable(s, Ship.HEAL, c.heal(), "HEAL", league.consumables);
        consumable(s, Ship.HYDRO, c.hydro(), "HYDRO", league.hydro);
    }

    /**
     * Start consumable k at t = 0, checked in this order: unlocked in the league, fitted on the ship
     * (spec charges != 0), charges left (!= 0; -1 is unlimited), ready (cooldown 0). Then: charges - 1 (unless
     * unlimited), active = round(work * 10) sub-steps, cooldown = ceil((work + reload) / 3 s) turns (the official
     * reload starts when the active time ends, rounded up to whole turns). The damage control party
     * (DCP) puts out every fire and stops every flood at once; while it is active no fire or flood can start
     * ({@link #addFire}). The repair party (HEAL) acts in {@link #statusTicks}. The hydroacoustic search (HYDRO, league
     * 3+) acts while its active time is &gt; 0: on torpedoes in {@link #spotTorpedo}, on ships in {@link #updateVision}.
     */
    private void consumable(Ship s, int k, boolean ordered, String name, boolean unlocked) {
        if (!ordered) return;
        if (!unlocked) {
            note(s, name, "locked in league " + league.level, IGN_LOCKED);
            return;
        }
        if (s.spec.charges[k] == 0) {
            note(s, name, "not fitted on " + s.type, IGN_CONSUMABLE);
            return;
        }
        if (s.consumableCharges[k] == 0) {
            note(s, name, "no charges left", IGN_CONSUMABLE);
            return;
        }
        if (s.consumableCooldown[k] > 0) {
            note(s, name, "not ready (" + s.consumableCooldown[k] + (s.consumableCooldown[k] == 1 ? " turn)" : " turns)"), IGN_CONSUMABLE);
            return;
        }
        if (s.consumableCharges[k] > 0) s.consumableCharges[k]--;
        s.consumableActive[k] = s.spec.workTicks[k];
        s.consumableCooldown[k] = s.spec.cooldownTurns[k];
        log(effects, new Effect(EffectKind.CONSUMABLE, 0, s.id, k));
        if (k == Ship.DCP) {
            int fires = s.active(s.fireTicks), floods = s.active(s.floodTicks);
            Arrays.fill(s.fireTicks, 0);
            Arrays.fill(s.floodTicks, 0);
            if (fires > 0) log(effects, new Effect(EffectKind.FIRE_OUT, 0, s.id, fires));
            if (floods > 0) log(effects, new Effect(EffectKind.FLOOD_OUT, 0, s.id, floods));
        }
    }

    /**
     * TORP order of launcher l at (ax, ay) with spread 6 or 20 degrees, checked like a gun: loaded
     * (reload 0); the fire point differs from the launcher position (mount position rounded to 0.01 m);
     * {@link Turret#fire}: inside the arc, outside every dead zone, within one 0.1 s traverse step (the launcher then
     * snaps to the bearing). Then one torpedo per tube i = 0..4 of the fan ({@link StaticData#fan}): with the
     * launcher's world direction wx = dx * hx - dy * hy, wy = dx * hy + dy * hx and the fan's (c_i, s_i),
     * direction (round6(c_i * wx - s_i * wy), round6(c_i * wy + s_i * wx)) (s_i &gt; 0 turns clockwise on screen); all
     * start at the launcher position, age 0. The reload restarts (39 turns).
     */
    private void launchTorpedoes(Ship s, int l, double ax, double ay, int spread) {
        String what = "TORP " + l;
        if (s.launcherReload[l] > 0) {
            note(s, what, "not loaded (" + s.launcherReload[l] + (s.launcherReload[l] == 1 ? " turn)" : " turns)"), IGN_TORPEDO);
            return;
        }
        Turret lu = s.launchers[l];
        double ox = Num.offset(s.x, lu.spec.forward * s.hx), oy = Num.offset(s.y, lu.spec.forward * s.hy);
        if (ax == ox && ay == oy) {
            note(s, what, "the fire point is the launcher position", IGN_TORPEDO);
            return;
        }
        if (!lu.fire(ax, ay, s.x, s.y, s.hx, s.hy)) {
            note(s, what, "cannot bear (outside the arc, in a dead zone or more than one traverse step away)", IGN_TORPEDO);
            return;
        }
        StaticData.Fan fan = StaticData.get().fan(spread);
        double wx = lu.worldDirX(s.hx, s.hy), wy = lu.worldDirY(s.hx, s.hy);
        // A reflection maps physical slot i to n-1-i. Give corresponding slots
        // the same queue position, including when an earlier event removes a target.
        int n = fan.cos().length;
        for (int order = 0; order < n; order++) {
            int i = s.owner == 0 ? order : n - 1 - order;
            double c = fan.cos()[i], sn = fan.sin()[i];
            double tx = Num.round(c * wx - sn * wy, Num.HEADING), ty = Num.round(c * wy + sn * wx, Num.HEADING);
            Torpedo t = new Torpedo(nextTorpedo++, s, l, i, turn, ox, oy, tx, ty);
            torpedoes.add(t);
            launched.add(t);
        }
        s.launcherReload[l] = s.spec.torpedoReloadTurns;
    }

    /**
     * Fire order of turret t at (ax, ay), checked in this order: loaded (reload 0); the fire point
     * differs from the salvo origin (the mount position rounded to 0.01 m); {@link Turret#fire}: bearing inside
     * the arc, outside every dead zone and within one 0.1 s traverse step of the turret direction (the turret
     * then snaps to the bearing). Then the salvo leaves with the turret's shell type and the reload restarts.
     */
    private boolean fireTurret(Ship s, int t, double ax, double ay) {
        String what = "FIRE " + t;
        if (s.reload[t] > 0) {
            note(s, what, "not loaded (" + s.reload[t] + (s.reload[t] == 1 ? " turn)" : " turns)"), IGN_NOT_LOADED);
            return false;
        }
        Turret tu = s.turrets[t];
        double ox = Num.offset(s.x, tu.spec.forward * s.hx), oy = Num.offset(s.y, tu.spec.forward * s.hy);
        if (ax == ox && ay == oy) {
            note(s, what, "the fire point is the gun position", IGN_OTHER);
            return false;
        }
        if (!tu.fire(ax, ay, s.x, s.y, s.hx, s.hy)) {
            note(s, what, "cannot bear (outside the arc, in a dead zone or more than one traverse step away)", IGN_NOT_ON_TARGET);
            return false;
        }
        Salvo salvo = s.gun.fire(tu.spec, s.ammo[t], s.x, s.y, s.hx, s.hy, ax, ay);
        Shell sh = new Shell(nextShell++, s, t, s.ammo[t], turn, salvo);
        shells.add(sh);
        fired.add(sh);
        s.reload[t] = s.spec.gunReloadTurns;
        if (league.concealment) s.bloomTicks = BLOOM_TICKS;
        return true;
    }

    /**
     * AMMO order: AP is locked in league 1. Switching the shell type of a loaded turret that did not
     * fire this turn restarts its reload; a turret that is reloading (or fired this turn) loads the new type.
     */
    private void switchAmmo(Ship s, int t, Ammo a, boolean firedNow) {
        if (a == Ammo.AP && !league.armourPiercing) {
            note(s, "AMMO " + t + " AP", "AP shells are locked in league " + league.level, IGN_LOCKED);
            return;
        }
        if (a == s.ammo[t]) return;
        s.ammo[t] = a;
        if (!firedNow && s.reload[t] == 0) s.reload[t] = s.spec.gunReloadTurns;
    }

    /** Every mount with an aim point this turn makes one traverse step towards it, with the pose after the move. */
    private void traverse(Ship s) {
        if (!s.alive || s.orders == null) return;
        Command c = s.orders;
        for (int t = 0; t < Ship.TURRETS; t++) {
            if (c.turretOrder(t) != Command.NONE) s.turrets[t].track(c.turretX(t), c.turretY(t), s.x, s.y, s.hx, s.hy);
        }
        if (!league.torpedoes) return;
        for (int l = 0; l < s.launchers.length; l++) {
            if (c.launcherOrder(l) != Command.NONE) s.launchers[l].track(c.launcherX(l), c.launcherY(l), s.x, s.y, s.hx, s.hy);
        }
    }

    /**
     * Ship against ship after the motion of a sub-step. Every pair of ships afloat and not
     * sinking ({@link Ship#afloat}: hp &gt; 0; a ship at hp &lt;= 0 sinks at the end of the turn and takes no part) is
     * tested with {@link Geo#hullsOverlap}. If any overlap:
     * <ol>
     * <li>Rams: for each target t and each enemy a in id order whose hull overlaps t's, whose contact with t starts
     *     in this sub-step (the previous sub-step's overlap test, made before its push-apart, found no overlap; across
     *     turns too) and whose closing speed along the centre line is above the ram threshold
     *     (a glancing contact can slide without ramming): dvx = vax - vtx, dvy = vay - vty, lx = xt - xa,
     *     ly = yt - ya, cn = dvx lx + dvy ly, ram if cn &gt; 0 and cn cn &gt; ram^2 (lx lx + ly ly) (world velocities
     *     vx = u hx - v hy, vy = u hy + v hx); dv2 = dvx dvx + dvy dvy,
     *     t loses min(a's max hp * f, max(0, t's hp before this sub-step's rams)) with f = min(1, dv2 / full^2),
     *     full = {@link StaticData#ramFullSpeed} (damage grows with the square of the
     *     relative speed, WoWS Wiki; before, any contact above 5 kn dealt the full max hp). Slower contacts and
     *     friendly contacts do no damage.
     * <li>Every ship with an overlap loses the part of its velocity that closes on the ships it overlaps
     *     ({@link #slideContact}); r and the engine power stay.
     * <li>{@link #separateHulls}: {@link Geo#pushApart} separates the hulls; a hull pushed out of the map is pushed back
     *     in ({@link Ship#pushInside}); in league 4 a hull pushed onto an island is pushed off it.
     * </ol>
     */
    private void collide(int k) {
        int n = ships.length;
        boolean any = false;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                boolean o = ships[i].afloat() && ships[j].afloat() && Geo.hullsOverlap(ships[i], ships[j]);
                overlap[i][j] = o;
                overlap[j][i] = o;
                any |= o;
            }
        }
        if (any) {
            double[] hp0 = new double[n];
            for (int i = 0; i < n; i++) hp0[i] = ships[i].hp;
            double ram2 = StaticData.get().ramSpeed * StaticData.get().ramSpeed;
            double full2 = StaticData.get().ramFullSpeed * StaticData.get().ramFullSpeed;
            double[][] dealt = new double[n][n];
            for (int t = 0; t < n; t++) {
                Ship st = ships[t];
                for (int a = 0; a < n; a++) {
                    Ship sa = ships[a];
                    if (!overlap[a][t] || contact[a][t] || sa.owner == st.owner) continue;
                    double dvx = sa.velocityX() - st.velocityX(), dvy = sa.velocityY() - st.velocityY();
                    double dv2 = dvx * dvx + dvy * dvy;
                    // Threshold on the closing speed along the centre line a -> t: contacts
                    // slide now, so a scrape or a re-touch after the push-apart must not count as a new ram.
                    double lx = st.x - sa.x, ly = st.y - sa.y, cn = dvx * lx + dvy * ly;
                    if (!(cn > 0.0 && cn * cn > ram2 * (lx * lx + ly * ly))) continue;
                    double f = Math.min(1.0, dv2 / full2); // damage ~ relative speed^2
                    double d = Math.min(sa.maxHp() * f, Math.max(0.0, hp0[t]));
                    damage(st, d, d * st.spec.healOther);
                    dealt[a][t] = d;
                    if (d >= RAM_FLOOD_FRACTION * st.maxHp()) addFlood(st, RAM_FLOOD, k);
                }
            }
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    if (!overlap[i][j]) continue;
                    if (dealt[i][j] > 0 || dealt[j][i] > 0) {
                        log(rams, new Ram(k, i, j, dealt[j][i], dealt[i][j]));
                        events.add(new Event(EventKind.RAM, ships[i].owner, i, j, 0));
                    }
                }
            }
            for (Ship s : ships) slideContact(s);
            separateHulls(k - 1);
        }
        for (int i = 0; i < n; i++) System.arraycopy(overlap[i], 0, contact[i], 0, n);
    }

    /**
     * Contact response of one ship. Only the part of the ship's world velocity
     * that closes on each ship it overlaps is removed; the rest, the yaw rate r and the engine power stay. With
     * vx = u hx - v hy, vy = u hy + v hx: for every ship t overlapping s, own fleet first then the other fleet, each in
     * array order: dx = t.x - s.x, dy = t.y - s.y, d = sqrt(dx dx + dy dy); if d &gt; 0: nx = dx / d, ny = dy / d,
     * c = vx nx + vy ny, and if c &gt; 0: vx = vx - c nx, vy = vy - c ny. Then u = vx hx + vy hy, v = vy hx - vx hy
     * (only for a ship with at least one overlap). Each ship uses only its own velocity and the centres, so the order
     * of the ships does not matter; mirror-exact.
     */
    private void slideContact(Ship s) {
        double vx = s.velocityX(), vy = s.velocityY();
        boolean touched = false;
        for (int pass = 0; pass < 2; pass++) {
            for (Ship t : ships) {
                if (t == s || !overlap[s.id][t.id] || (t.owner == s.owner) != (pass == 0)) continue;
                touched = true;
                double dx = t.x - s.x, dy = t.y - s.y, d = Math.sqrt(dx * dx + dy * dy);
                if (d == 0.0) continue;
                double nx = dx / d, ny = dy / d, c = vx * nx + vy * ny;
                if (c > 0.0) {
                    vx = vx - c * nx;
                    vy = vy - c * ny;
                }
            }
        }
        if (!touched) return;
        s.u = vx * s.hx + vy * s.hy;
        s.v = vy * s.hx - vx * s.hy;
        s.blocked = true;
    }

    // A projection onto the wall or coast may undo the preceding separation.
    // Keep the last feasible poses, independent of damage, cooldowns and velocity.
    static final int CONTACT_RETRIES = 4;
    private final double[][] poseHistory = new double[SUBSTEPS][4 * PLAYERS * SHIPS_PER_PLAYER];

    private void savePoses(int slot) {
        double[] pose = poseHistory[slot];
        for (Ship s : ships) {
            int i = 4 * s.id;
            pose[i] = s.x;
            pose[i + 1] = s.y;
            pose[i + 2] = s.hx;
            pose[i + 3] = s.hy;
        }
    }

    // Test the actual hulls, not the optional 2 cm separation margin.
    // A printed pose must also be safe after beginTurn normalises its heading.
    private int conflicts(boolean printed) {
        int mask = 0;
        for (Ship s : ships) {
            if (!s.afloat()) continue;
            double n = Math.sqrt(s.hx * s.hx + s.hy * s.hy);
            double hx = s.hx / n, hy = s.hy / n;
            if (!s.hullInside(side) || Geo.hullOverlapsAnyIsland(s, s.x, s.y, s.hx, s.hy, islands)
                    || (printed && (!s.hullInside(s.x, s.y, hx, hy, side)
                    || Geo.hullOverlapsAnyIsland(s, s.x, s.y, hx, hy, islands)))) mask |= 1 << s.id;
            for (Ship t : ships) {
                if (t.id >= s.id || !t.afloat()) continue;
                boolean hit = Geo.hullsOverlap(s, t);
                if (printed && !hit) {
                    double m = Math.sqrt(t.hx * t.hx + t.hy * t.hy);
                    hit = Geo.hullsOverlap(s.x, s.y, hx, hy, s.type.hullA, s.type.hullB,
                        t.x, t.y, t.hx / m, t.hy / m, t.type.hullA, t.type.hullB);
                }
                if (hit) mask |= (1 << s.id) | (1 << t.id);
            }
        }
        return mask;
    }

    // slot >= 0: immediately before this substep. -1: round-end quantisation.
    private void separateHulls(int slot) {
        boolean printed = slot < 0;
        int mask = 0;
        for (int round = 0; round <= CONTACT_RETRIES; round++) {
            Geo.pushApart(ships);
            for (Ship s : ships) if (s.alive) s.pushInside(side);
            if (islands.length > 0) {
                for (Ship s : ships) if (s.alive) Geo.pushOutOfIslands(s, islands);
            }
            mask = conflicts(printed);
            if (mask == 0) return;
        }

        // A trapped cluster can have no room for a further outward push. Restore
        // only affected poses together. A new contact expands the cluster, never
        // choosing a winner by ship id. The initial turn pose is already legal.
        int last = printed ? SUBSTEPS - 1 : slot;
        for (int k = last; k >= 0; k--) {
            double[] pose = poseHistory[k];
            while (true) {
                for (Ship s : ships) {
                    if ((mask & (1 << s.id)) == 0) continue;
                    int i = 4 * s.id;
                    s.x = printed ? Num.round(pose[i], Num.POS) : pose[i];
                    s.y = printed ? Num.round(pose[i+1], Num.POS) : pose[i+1];
                    s.hx = printed ? Num.round(pose[i+2], Num.HEADING) : pose[i+2];
                    s.hy = printed ? Num.round(pose[i+3], Num.HEADING) : pose[i+3];
                    s.blocked = true;
                }
                int bad = conflicts(printed);
                if (bad == 0) return;
                if ((bad & ~mask) == 0) break;
                mask |= bad;
            }
        }
    }

    /** A ram that deals at least this fraction of the rammed ship's max hp (0.1 * maxHp) adds RAM_FLOOD to its flood accumulator. */
    public static final double RAM_FLOOD_FRACTION = 0.1, RAM_FLOOD = 1.0;

    /**
     * Subtract damage from a ship's unrounded hit points and remember that it was hit this turn. Once
     * consumables are unlocked, a ship with a repair party adds the recoverable part to its pool:
     * healPool = healPool + recoverable.
     */
    private void damage(Ship s, double d, double recoverable) {
        s.hp = s.hp - d;
        s.damageThisTurn = s.damageThisTurn + d;
        if (league.consumables && s.spec.charges[Ship.HEAL] != 0) s.healPool = s.healPool + recoverable;
    }

    /**
     * A hit that can start a fire with this chance (a salvo's {@link SalvoResult#fire}). Nothing
     * happens while the damage control party is active or every fire node burns. Otherwise fireAcc = fireAcc +
     * chance; then while fireAcc &gt;= 1 and a node is free: the lowest free node starts burning (fire duration,
     * sub-steps) and fireAcc = fireAcc - 1. A remainder of 1 or more (all nodes busy) waits for the next hit.
     */
    void addFire(Ship s, double chance, int k) {
        if (!league.fireAndFlooding || !(chance > 0.0)) return;
        if (s.consumableActive[Ship.DCP] > 0 || s.active(s.fireTicks) == Ship.FIRE_NODES) return;
        s.fireAcc = s.fireAcc + chance;
        while (s.fireAcc >= 1.0) {
            int node = freeNode(s.fireTicks);
            if (node < 0) break;
            s.fireTicks[node] = s.spec.fireTicks;
            s.fireAcc = s.fireAcc - 1.0;
            log(effects, new Effect(EffectKind.FIRE, k, s.id, node));
        }
    }

    /**
     * Floods follow {@link #addFire}: torpedo hits add uwCritical * the target's flood chanceCoef,
     * rams of at least 10 % of the max hp add 1.
     */
    void addFlood(Ship s, double chance, int k) {
        if (!league.fireAndFlooding || !(chance > 0.0)) return;
        if (s.consumableActive[Ship.DCP] > 0 || s.active(s.floodTicks) == Ship.FLOOD_NODES) return;
        s.floodAcc = s.floodAcc + chance;
        while (s.floodAcc >= 1.0) {
            int node = freeNode(s.floodTicks);
            if (node < 0) break;
            s.floodTicks[node] = s.spec.floodTicks;
            s.floodAcc = s.floodAcc - 1.0;
            log(effects, new Effect(EffectKind.FLOOD, k, s.id, node));
        }
    }

    private static int freeNode(int[] nodes) {
        for (int i = 0; i < nodes.length; i++) if (nodes[i] == 0) return i;
        return -1;
    }

    /**
     * Torpedoes, sub-step k, each on its own in launch order: x1 = x + dx * step,
     * y1 = y + dy * step, age = age + 1. The segment (x, y)-(x1, y1) is tested against every enemy ship afloat
     * ({@link Geo#torpedoHit}, the hull cylinder at its pose after this sub-step's motion; own ships are transparent)
     * and against the islands ({@link Geo#segmentIslandsEntry}, league 4). The smallest parameter wins (equal: the
     * lower ship id; an island at the same parameter as a ship: the island). A ship hit takes the torpedo out of the
     * water; if age &gt; armingTicks (10, i.e. after 1 s) it deals the ship's torpedoDamage (torpedo protection
     * included) and adds floodCoef * the ship's flood chanceCoef to its flood accumulator; a hit in the first
     * 10 sub-steps is a dud. Otherwise the torpedo moves to (x1, y1) and leaves the water after the move with
     * age = maxAge (931). League 3+: a torpedo that moved and stays in the water may be spotted ({@link #spotTorpedo}).
     */
    private void moveTorpedoes(int k) {
        StaticData sd = StaticData.get();
        double step = sd.torpedoStep;
        Iterator<Torpedo> it = torpedoes.iterator();
        while (it.hasNext()) {
            Torpedo t = it.next();
            double x0 = t.x, y0 = t.y;
            double x1 = x0 + t.dx * step, y1 = y0 + t.dy * step;
            t.age = t.age + 1;
            double best = Geo.NO_HIT;
            Ship hit = null;
            for (Ship s : ships) {
                if (!s.afloat() || s.owner == t.owner) continue; // a sinking ship (hp <= 0) is ignored
                double p = Geo.torpedoHit(x0, y0, x1, y1, s);
                if (p < best) {
                    best = p;
                    hit = s;
                }
            }
            double island = islands.length == 0 ? Geo.NO_HIT : Geo.segmentIslandsEntry(x0, y0, x1, y1, islands);
            if (island != Geo.NO_HIT && island <= best) {
                it.remove();
                log(torpedoEnds, new TorpedoEnd(t, k, TorpedoCause.ISLAND, -1, 0.0, x0 + (x1 - x0) * island,
                    y0 + (y1 - y0) * island));
            } else if (hit != null) {
                it.remove();
                double d = 0.0;
                if (t.age > sd.torpedoArmingTicks) {
                    d = hit.spec.torpedoDamage;
                    damage(hit, d, d * hit.spec.healOther);
                    addFlood(hit, sd.torpedo.floodCoef() * hit.spec.floodCoef, k);
                    events.add(new Event(EventKind.TORPEDO, hit.owner, hit.id, t.shipId, d));
                }
                log(torpedoEnds, new TorpedoEnd(t, k, TorpedoCause.HIT, hit.id, d, x0 + (x1 - x0) * best,
                    y0 + (y1 - y0) * best));
            } else if (t.age >= sd.torpedoMaxAge) {
                it.remove();
                log(torpedoEnds, new TorpedoEnd(t, k, TorpedoCause.RANGE, -1, 0.0, x1, y1));
            } else {
                t.x = x1;
                t.y = y1;
                if (league.concealment && !t.spotted) spotTorpedo(t, k);
            }
        }
    }

    /**
     * Torpedo spotting, after the torpedo's move in sub-step k: for every ship afloat of the
     * opponent of its owner, in id order: dx = t.x - s.x, dy = t.y - s.y, d2 = dx * dx + dy * dy; spotted if
     * d2 &lt;= detection * detection (torpedo detection range, 1400 m), or if s's hydroacoustic search is active (its
     * active time &gt; 0; it counts down after the torpedoes in the same sub-step) and d2 &lt;= torpedoRange * torpedoRange
     * (3500 m). Islands do not matter. A spotted torpedo stays visible to the opponent until it leaves the water.
     */
    private void spotTorpedo(Torpedo t, int k) {
        StaticData sd = StaticData.get();
        double det2 = sd.torpedo.detection() * sd.torpedo.detection();
        for (Ship s : ships) {
            if (!s.alive || s.owner == t.owner) continue;
            double dx = t.x - s.x, dy = t.y - s.y, d2 = dx * dx + dy * dy;
            boolean hydro = s.consumableActive[Ship.HYDRO] > 0 && d2 <= s.spec.hydroTorpedoes * s.spec.hydroTorpedoes;
            if (d2 <= det2 || hydro) {
                t.spotted = true;
                log(torpedoSpots, new TorpedoSpot(t, k));
                return;
            }
        }
    }

    /**
     * Fires, floods and the repair party, sub-step k, per ship afloat in id order:
     * <ol>
     * <li>every burning fire node 0..3: damage maxHp * fireDamagePerS * 0.1 (left to right), all of it recoverable,
     *     then its time left - 1;
     * <li>every flooding node 0..1: the same with the flood constants;
     * <li>repair party active and hp &gt; 0: heal = min(min(maxHp * healPerS * 0.1, healPool), maxHp - hp);
     *     hp = hp + heal; healPool = healPool - heal (a ship at 0 hp or below is not repaired);
     * <li>the active time of every consumable - 1.
     * </ol>
     * A node started in this sub-step (by a ram, a torpedo or a salvo) already burns in it, so a fire lasts exactly
     * its duration; a consumable started at t = 0 acts in sub-steps 1 .. its active time.
     */
    private void statusTicks(int k) {
        for (Ship s : ships) {
            if (!s.alive) continue;
            double maxHp = s.maxHp();
            int out = 0;
            for (int n = 0; n < Ship.FIRE_NODES; n++) {
                if (s.fireTicks[n] == 0) continue;
                double d = maxHp * s.spec.fireDamagePerS * DT;
                damage(s, d, d);
                s.fireTicks[n] = s.fireTicks[n] - 1;
                if (s.fireTicks[n] == 0) out++;
            }
            if (out > 0) log(effects, new Effect(EffectKind.FIRE_OUT, k, s.id, out));
            out = 0;
            for (int n = 0; n < Ship.FLOOD_NODES; n++) {
                if (s.floodTicks[n] == 0) continue;
                double d = maxHp * s.spec.floodDamagePerS * DT;
                damage(s, d, d);
                s.floodTicks[n] = s.floodTicks[n] - 1;
                if (s.floodTicks[n] == 0) out++;
            }
            if (out > 0) log(effects, new Effect(EffectKind.FLOOD_OUT, k, s.id, out));
            if (s.consumableActive[Ship.HEAL] > 0 && s.hp > 0.0) {
                double h = Math.min(Math.min(maxHp * s.spec.healPerS * DT, s.healPool), maxHp - s.hp);
                if (h > 0.0) {
                    s.hp = s.hp + h;
                    s.healPool = s.healPool - h;
                }
            }
            for (int c = 0; c < Ship.CONSUMABLES; c++) if (s.consumableActive[c] > 0) s.consumableActive[c]--;
        }
    }

    /**
     * Salvos whose sub-step counter reaches 0 land now, in fire order, each against the enemy ships still
     * afloat (ids in order, poses after this sub-step's motion and contacts). Damage is subtracted at once.
     * League 4: islands stop samples ({@link IslandBlocker}).
     */
    private void landShells(int k) {
        Iterator<Shell> it = shells.iterator();
        while (it.hasNext()) {
            Shell sh = it.next();
            if (--sh.substepsLeft > 0) continue;
            it.remove();
            int count = 0;
            for (Ship s : ships) if (s.afloat() && s.owner != sh.owner) count++; // a sinking ship (hp <= 0) is ignored
            TargetPose[] poses = new TargetPose[count];
            int[] ids = new int[count];
            count = 0;
            for (Ship s : ships) {
                if (!s.afloat() || s.owner == sh.owner) continue;
                poses[count] = new TargetPose(s.gun.target, s.x, s.y, s.hx, s.hy);
                ids[count++] = s.id;
            }
            SalvoResult r = sh.salvo.resolve(poses, islandBlocker);
            for (int j = 0; j < count; j++) {
                Ship target = ships[ids[j]];
                if (r.damage[j] > 0) {
                    // Citadel part at the citadel rate, the rest at the other rate (left to right).
                    double rec = r.citadel[j] * target.spec.healCitadel + (r.damage[j] - r.citadel[j]) * target.spec.healOther;
                    damage(target, r.damage[j], rec);
                }
                if (r.fire[j] > 0) addFire(target, r.fire[j], k);
            }
            log(landings, new Landing(sh, k, r, ids));
        }
    }

    /** A ship whose centre is outside a zone after any sub-step loses its progress there. */
    private void markZoneLeavers() {
        for (Zone z : zones) {
            for (Ship s : ships) if (s.alive && !z.contains(s)) z.leftThisTurn[s.id] = true;
        }
    }

    private void endOfTurn() {
        // 1. Hit points rounded to 0.01; ships at 0 or below sink together.
        for (Ship s : ships) {
            if (!s.alive) continue;
            s.hp = Num.round(s.hp, Num.HP);
            if (s.hp <= 0) {
                s.alive = false;
                s.hp = 0;
                s.stopDead();
                score[s.owner] -= LOSS_PENALTY;
                score[1 - s.owner] += SINK_BONUS;
                events.add(new Event(EventKind.SINK, s.owner, s.id));
                for (int j = 0; j < ships.length; j++) {
                    contact[s.id][j] = false;
                    contact[j][s.id] = false;
                }
            }
        }
        // 2. Capture and zone income.
        for (Zone z : zones) resolveZone(z);
        turn++;
        // 3. Win check.
        checkEnd();
        // 4. Round to printed precision, push hulls that rounding left overlapping apart, inside the map and (league 4)
        //    off the islands (separateHulls), and count the reloads down.
        for (Ship s : ships) s.roundState(side);
        for (Torpedo t : torpedoes) {
            t.x = Num.round(t.x, Num.POS);
            t.y = Num.round(t.y, Num.POS);
        }
        separateHulls(-1);
        for (Ship s : ships) {
            if (!s.alive) continue;
            for (int t = 0; t < Ship.TURRETS; t++) if (s.reload[t] > 0) s.reload[t]--;
            if (league.torpedoes) for (int l = 0; l < s.launchers.length; l++) if (s.launcherReload[l] > 0) s.launcherReload[l]--;
            for (int c = 0; c < Ship.CONSUMABLES; c++) if (s.consumableCooldown[c] > 0) s.consumableCooldown[c]--;
        }
        // 5. League 3+: vision, on the final (printed) state.
        updateVision();
    }

    /**
     * Vision, at the end of every turn on the final state (after rounding and the
     * push-outs: exactly the printed positions) and once for the starting state. Before league 3 every ship is visible.
     *
     * <p>An enemy ship e afloat is visible to the opposing player (team vision) iff some ship o of that player afloat
     * sees it, with dx = e.x - o.x, dy = e.y - o.y, d2 = dx * dx + dy * dy:
     * <ul>
     * <li>by sight: d2 &lt;= range * range, range = e's main battery max range if e fired its main guns less than 20 s
     *     ago (bloom &gt; 0), else e's concealment; and, in league 4, {@link Geo#lineOfSight} from o's finder height
     *     to e's finder height is not blocked by an island; or
     * <li>by hydroacoustic search: o's hydro is active (active time &gt; 0) and d2 &lt;= shipRange * shipRange (5000 m);
     *     islands do not matter.
     * </ul>
     * A sunk ship counts as visible (its wreck is public). Every visible ship's {@link Sighting} is overwritten with its
     * current state; a hidden one keeps the last one.
     */
    private void updateVision() {
        if (!league.concealment) return;
        for (Ship e : ships) {
            e.detected = !e.alive || seenByEnemy(e);
            if (e.detected) e.seen.record(e, captureOf(e), turn);
        }
    }

    private boolean seenByEnemy(Ship e) {
        double range = e.bloomTicks > 0 ? e.gun.maxRange : e.spec.concealment;
        double r2 = range * range;
        for (Ship o : ships) {
            if (!o.alive || o.owner == e.owner) continue;
            double dx = e.x - o.x, dy = e.y - o.y, d2 = dx * dx + dy * dy;
            if (o.consumableActive[Ship.HYDRO] > 0 && d2 <= o.spec.hydroShips * o.spec.hydroShips) return true;
            if (d2 <= r2 && (islands.length == 0 || Geo.lineOfSight(o, e, islands))) return true;
        }
        return false;
    }

    /**
     * Use the ship centre before end-of-turn rounding to determine zone membership.
     * Leaving the zone at any sub-step resets progress, even if the ship returns this turn.
     */
    private void resolveZone(Zone z) {
        z.capturedThisTurn = false;
        int[] inZone = new int[PLAYERS];
        for (Ship s : ships) {
            boolean in = s.alive && z.contains(s);
            if (!in || z.leftThisTurn[s.id]) z.contribution[s.id] = 0;
            if (!in) continue;
            inZone[s.owner]++;
            if (s.damageThisTurn > 0) z.contribution[s.id] /= 2;
        }
        boolean contested = inZone[0] > 0 && inZone[1] > 0;
        if (!contested) {
            for (int p = 0; p < PLAYERS; p++) {
                if (inZone[p] == 0 || z.owner == p) continue;
                int add = CAPTURE_STEP[Math.min(inZone[p], CAPTURE_STEP.length - 1)];
                for (Ship s : ships) if (s.owner == p && s.alive && z.contains(s)) z.contribution[s.id] += add;
                if (z.progress(ships, p) >= CAPTURE_POINTS) {
                    z.owner = p;
                    z.capturedThisTurn = true;
                    Arrays.fill(z.contribution, 0);
                    events.add(new Event(EventKind.CAPTURE, p, z.id));
                }
            }
        }
        if (z.owner != Zone.NEUTRAL && !z.capturedThisTurn && inZone[1 - z.owner] == 0) score[z.owner] += rules.zoneIncome();
    }

    private void checkEnd() {
        boolean[] fleetLeft = new boolean[PLAYERS];
        for (Ship s : ships) if (s.alive) fleetLeft[s.owner] = true;
        int winScore = rules.winScore();
        boolean win0 = score[0] >= winScore || score[1] <= 0 || !fleetLeft[1];
        boolean win1 = score[1] >= winScore || score[0] <= 0 || !fleetLeft[0];
        if (win0 || win1) {
            over = true;
            winner = win0 && win1 ? DRAW : win0 ? 0 : 1;
            if (!fleetLeft[0] || !fleetLeft[1]) end = End.FLEET_DESTROYED;
            else if (score[0] >= winScore || score[1] >= winScore) end = End.SCORE;
            else end = End.SCORE_EXHAUSTED;
        } else if (turn >= MAX_TURNS) {
            over = true;
            winner = score[0] > score[1] ? 0 : score[1] > score[0] ? 1 : DRAW;
            end = End.TURN_LIMIT;
        }
    }

    /** A player sent invalid output or timed out: the opponent wins (both failing is a draw). */
    public void forfeit(int player) {
        if (player < 0 || player >= PLAYERS) throw new IllegalArgumentException("invalid seat");
        forfeit(player == 0, player == 1);
    }

    /** Resolve both seats atomically. Neither a completed turn nor an earlier ruling can be overwritten. */
    public void forfeit(boolean first, boolean second) {
        if (over) throw new IllegalStateException("game is over");
        if (!first && !second) throw new IllegalArgumentException("missing seat");
        forfeited[0] = first;
        forfeited[1] = second;
        over = true;
        winner = first && second ? DRAW : first ? 1 : 0;
        end = End.FORFEIT;
    }

    // ------------------------------------------------------------------ queries

    public boolean isOver() {
        return over;
    }

    /** Winning player, or DRAW. Only meaningful once isOver(). */
    public int winner() {
        return winner;
    }

    public End end() {
        return end;
    }

    public String endReason() {
        return switch (end) {
            case NONE -> "";
            case SCORE -> "score limit reached";
            case SCORE_EXHAUSTED -> "score exhausted";
            case FLEET_DESTROYED -> "fleet destroyed";
            case TURN_LIMIT -> "turn limit";
            case FORFEIT -> "forfeit";
        };
    }

    public boolean forfeited(int player) {
        return forfeited[player];
    }

    /** Events of the last resolved turn. */
    public List<Event> events() {
        return events;
    }

    /** Salvos fired at the start of the last resolved turn. */
    public List<Shell> fired() {
        return fired;
    }

    /** Salvos that landed during the last resolved turn. */
    public List<Landing> landings() {
        return landings;
    }

    /** Rams of the last resolved turn. */
    public List<Ram> rams() {
        return rams;
    }

    /** Objects launched at the start of the last resolved turn, in resolution order (mirrored for player 1). */
    public List<Torpedo> launched() {
        return launched;
    }

    /** Torpedoes that left the water during the last resolved turn. */
    public List<TorpedoEnd> torpedoEnds() {
        return torpedoEnds;
    }

    /** Fires, floods and consumables started or ended during the last resolved turn. */
    public List<Effect> effects() {
        return effects;
    }

    /**
     * The records of {@link #effects}, {@link #rams}, {@link #torpedoEnds}, {@link #torpedoSpots} and {@link #landings} of
     * the last resolved turn merged in the order they happened (each record is in its own list too).
     */
    public List<Object> timeline() {
        return timeline;
    }

    private <T> void log(List<T> list, T record) {
        list.add(record);
        timeline.add(record);
    }

    /** League 3+: torpedoes the opponent of their owner saw for the first time during the last resolved turn. */
    public List<TorpedoSpot> torpedoSpots() {
        return torpedoSpots;
    }

    /** League 4: the salvo blocker of the islands (also gives the stop point for the replay); null without islands. */
    public IslandBlocker islandBlocker() {
        return islandBlocker;
    }

    /** True if ships i and j were in contact after the last sub-step. */
    public boolean inContact(int i, int j) {
        return contact[i][j];
    }

    public Ship ship(int player, int index) {
        return ships[player * SHIPS_PER_PLAYER + index];
    }

    /**
     * True if the whole state is its own mirror image about the zone line with the players swapped (used by tests).
     * Holds at the start and keeps holding, bit for bit, while player 1 gives player 0's orders
     * mirrored: rudder negated and every point reflected across the zone line. The mirror turns starboard into port, so
     * drift v, yaw rate r, rudder and the ship-frame y of every mount change sign while u and power stay; fires,
     * floods, accumulators, consumables and the repair pool are equal; torpedo tubes pair up as i and 4 - i (and are
     * spotted alike); visibility, firing exposure, the blocked flag and the last known states (mirrored) are equal.
     * Zones lie on the axis, so in such a game every zone with ships in it is contested and stays neutral.
     */
    public boolean isMirrorSymmetric() {
        if (score[0] != score[1]) return false;
        for (Zone z : zones) {
            if (z.y - side / 2 != slope * (z.x - side / 2) || z.owner != Zone.NEUTRAL) return false;
            for (int i = 0; i < SHIPS_PER_PLAYER; i++) {
                if (z.contribution[i] != z.contribution[SHIPS_PER_PLAYER + i]) return false;
            }
        }
        for (int i = 0; i < SHIPS_PER_PLAYER; i++) {
            Ship a = ship(0, i), b = ship(1, i);
            if (a.type != b.type || a.alive != b.alive || a.hp != b.hp) return false;
            if (!mirroredPoint(a.x,a.y,b.x,b.y) || !mirroredVector(a.hx,a.hy,b.hx,b.hy)) return false;
            if (a.u != b.u || a.v != -b.v || a.r != -b.r || a.rudder != -b.rudder || a.power != b.power) return false;
            if (a.gear != b.gear || a.rudderGear != -b.rudderGear) return false;
            for (int t = 0; t < Ship.TURRETS; t++) {
                if (a.turrets[t].dx != b.turrets[t].dx || a.turrets[t].dy != -b.turrets[t].dy) return false;
                if (a.reload[t] != b.reload[t] || a.ammo[t] != b.ammo[t]) return false;
            }
            for (int l = 0; l < a.launchers.length; l++) {
                if (a.launchers[l].dx != b.launchers[l].dx || a.launchers[l].dy != -b.launchers[l].dy) return false;
                if (a.launcherReload[l] != b.launcherReload[l]) return false;
            }
            if (!Arrays.equals(a.fireTicks, b.fireTicks) || !Arrays.equals(a.floodTicks, b.floodTicks)) return false;
            if (a.fireAcc != b.fireAcc || a.floodAcc != b.floodAcc || a.healPool != b.healPool) return false;
            if (!Arrays.equals(a.consumableCharges, b.consumableCharges) || !Arrays.equals(a.consumableActive, b.consumableActive)
                || !Arrays.equals(a.consumableCooldown, b.consumableCooldown)) return false;
            // Vision (league 3+): the same visibility and exposure, and mirrored last known states.
            if (a.detected != b.detected || a.bloomTicks != b.bloomTicks || a.blocked != b.blocked) return false;
            Sighting ka = a.seen, kb = b.seen;
            if (!mirroredPoint(ka.x,ka.y,kb.x,kb.y) || !mirroredVector(ka.hx,ka.hy,kb.hx,kb.hy) || ka.u != kb.u || ka.v != -kb.v
                || ka.r != -kb.r || ka.rudder != -kb.rudder || ka.power != kb.power || ka.hp != kb.hp
                || ka.capture != kb.capture || ka.turn != kb.turn || !Arrays.equals(ka.fireTicks, kb.fireTicks)
                || !Arrays.equals(ka.floodTicks, kb.floodTicks)) return false;
            for (int j = 0; j < SHIPS_PER_PLAYER; j++) {
                for (int q = 0; q < PLAYERS; q++) {
                    int ai = i, aj = q * SHIPS_PER_PLAYER + j;
                    int bi = SHIPS_PER_PLAYER + i, bj = (1 - q) * SHIPS_PER_PLAYER + j;
                    if (contact[ai][aj] != contact[bi][bj]) return false;
                }
            }
        }
        List<Shell> s0 = new ArrayList<>(), s1 = new ArrayList<>();
        for (Shell sh : shells) (sh.owner == 0 ? s0 : s1).add(sh);
        if (s0.size() != s1.size()) return false;
        for (int k = 0; k < s0.size(); k++) {
            Shell a = s0.get(k), b = s1.get(k);
            if (a.shipId + SHIPS_PER_PLAYER != b.shipId || a.turret != b.turret || a.ammo != b.ammo
                || a.substepsLeft != b.substepsLeft) return false;
            if (!mirroredPoint(a.salvo.originX,a.salvo.originY,b.salvo.originX,b.salvo.originY)
                || !mirroredPoint(a.salvo.aimX,a.salvo.aimY,b.salvo.aimX,b.salvo.aimY)) return false;
        }
        // Torpedoes: tube i of a fan is the mirror image of tube 4 - i of the mirrored fan (the fan's sines change sign).
        List<Torpedo> t0 = new ArrayList<>(), t1 = new ArrayList<>();
        for (Torpedo t : torpedoes) (t.owner == 0 ? t0 : t1).add(t);
        if (t0.size() != t1.size()) return false;
        for (Torpedo a : t0) {
            Torpedo b = null;
            for (Torpedo c : t1) {
                if (c.launchTurn == a.launchTurn && c.shipId == a.shipId + SHIPS_PER_PLAYER && c.launcher == a.launcher
                    && c.tube == TUBES - 1 - a.tube) {
                    b = c;
                    break;
                }
            }
            if (b == null || !mirroredPoint(a.x,a.y,b.x,b.y) || !mirroredVector(a.dx,a.dy,b.dx,b.dy) || a.age != b.age
                || !mirroredPoint(a.x0,a.y0,b.x0,b.y0) || a.spotted != b.spotted) return false;
        }
        return true;
    }

    /** Torpedo tubes per launcher. */
    public static final int TUBES = 5;
}
