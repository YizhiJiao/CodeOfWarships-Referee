# Simulation reference

This guide is for writing a predictor or checking a replay of [Code of Warships](https://www.codingame.com/contribute/view/1596699f16b9ce08bca97c3f3eee2db6622ebe). The statement describes the rules and wire format. For a first bot, start with the [tutorial](Tutorial.md). The links below point to the actual Java implementation.

## A reproducible first step

Build the [referee](../README.md) with JDK 17 and Maven. Save this as `Trace.java` at the repository root and run `java -cp target/classes Trace.java` after `mvn compile`.

```java
import cow.sim.Command;
import cow.sim.Game;
import java.util.List;

class Trace {
    static void printFirstShip(Game game) {
        var lines = game.turnLines(0);
        System.out.println(lines.get(4));
        for (String line : lines) {
            if (line.startsWith("OWN 0 ")) System.out.println(line);
        }
    }

    public static void main(String[] args) {
        Game game = new Game(7L, 1);
        printFirstShip(game);
        for (int side = 0; side < 2; side++) {
            var orders = List.of("4 0", "4 0", "4 0");
            game.setCommands(side, Command.parseAll(orders, 3));
        }
        game.step();
        printFirstShip(game);
    }
}
```

This prints the first friendly ship and its `OWN` detail before and after a turn. The header and three zone rows put the first ship at index 4. In the comparison below, `power` comes from the `OWN` line. The other ship values come from the basic row. The input may omit trailing decimal zeros.

| Completed turns | x | y | hx | hy | u | power |
|---|---:|---:|---:|---:|---:|---:|
| 0 | 9353.55 | 27353.55 | 0.707107 | -0.707107 | 0.000 | 0.000000 |
| 1 | 9367.38 | 27339.72 | 0.707107 | -0.707107 | 7.634 | 0.594084 |

The second constructor argument is the numeric `league` from the protocol. [League.java](../src/main/java/cow/sim/League.java) maps **1 → Wood 4**, **2 → Wood 3**, **3 → Wood 2**, **4 → Wood 1**. For a longer run, stop when `game.isOver()` is true. To parse later turns, pass a boolean array of sunk ships as the third argument to [Command.parseAll](../src/main/java/cow/sim/Command.java). Each fleet has its own array in fleet order.

A full replay needs the original setup and both command streams. In Wood 2 and Wood 1 a single player's observation can contain stale enemy records. It also omits the previous contact matrix and unobserved objects. Retain this state across simulated turns.

## Initialization data

Read `referenceLineCount` immediately after `shipsPerPlayer`. The next `referenceLineCount` physical lines contain four blocks. Each block starts with its own line count. The outer count includes all four count lines. Each inner count excludes its own count line and includes every header in the block. The first turn follows immediately.

The first two blocks are plain text. The last two carry losslessly encoded integers. The linked data files give the original decimal values for checking a decoder.

1. **Constants**. [Game.gameLine](../src/main/java/cow/sim/Game.java) prefixes [ship_constants.txt](../src/main/resources/data/ship_constants.txt) with a `game` row. Its fields are turn limit, seconds per turn, substeps per turn, seconds per substep, starting score, winning score, zone income, sink bonus, loss penalty, capture threshold and three per-ship progress increments. Then read `ram` (closing threshold and reference speed), `torpedo` (speed, range, nominal damage, arming time, detection distance, flood factor) and `fan` (spread, count, cosine/sine pairs). Each `ship` record supplies a gear array indexed by `gear + 1`, the motion vector below, reloads, concealment and status parameters. See [StaticData](../src/main/java/cow/sim/StaticData.java) for the keyed fields and timer conversions.
2. **Ship geometry**. [gun_ships.txt](../src/main/resources/data/gun_ships.txt) starts with a type count. For each type, `hull` supplies both ellipse semi-axes, deck height and finder height. The `armor` row lists the thickness in millimeters for the superstructure, the bow and stern, and the middle of the hull, in that order. The `he` row gives nominal damage per shell, fixed penetration in millimeters, and fire chance. Only AP uses the penetration column in the ballistic tables. After `mounts n`, read `n` rows of `kind forward rest barrels arcCos arcSin q count` followed on the same line by `count` pairs of sector type and cosine. Number the `G` and `T` records separately from zero.
3. **Samples**. [gun_dispersion.txt](../src/main/resources/data/gun_dispersion.txt) starts with a type count. A `type n` header introduces `n` pairs. Divide each transmitted integer by 1,000,000. Expand each pair `(a,b)` in this order to obtain 256 samples per type.

   ```text
   (a,b) (-a,b) (a,-b) (-a,-b) (b,a) (-b,a) (b,-a) (-b,-a)
   ```

4. **Lookup tables**. [gun_ballistics.txt](../src/main/resources/data/gun_ballistics.txt) starts with a table count. Each `type ammo n` header precedes `n` logical records of distance, time, launch tangent, fall tangent, height coefficient and an extra penetration column for AP. [BallisticTable](../src/main/java/cow/sim/gun/BallisticTable.java) interpolates linearly in distance and clamps values at the endpoints.

### Decoding the two integer blocks

A physical line can hold several records. Read each block into a separate list of lines **before** splitting it into tokens. Then use the header counts to iterate through records. For example, a sample header of `BB 32` consumes the next 64 integers, regardless of wrapping.

For each lookup table, the encoder scales the original columns by `100`, `1000000`, `100000000`, `100000000`, `1000` and, for AP only, `100`. It takes four successive differences down each column, retaining the first value on each pass. Undo this with four cumulative sums per column. Reset all sums at each `type ammo n` header. Use signed integers throughout and divide only after the fourth sum.

For a small check, the scaled sequence `[5, 7, 10]` transmits as `[5, -13, 12]`. Four prefix sums restore `[5, 7, 10]`. Treating every physical line as a fresh table would reset the sums too often.

### Python 3 decoder

Call `read_reference(read)` once with `read = sys.stdin.readline` just after reading `shipsPerPlayer`. This replaces the tutorial's single `skip_block()` for the reference data. It returns two lists of text lines, the unexpanded sample pairs by ship type and the decoded tables by `(ship_type, ammo)`.

```python
def read_reference(read):
    lines = iter([read().strip() for _ in range(int(read()))])

    def block():
        count = int(next(lines))
        return [next(lines) for _ in range(count)]

    constants = block()
    geometry = block()

    data = iter(" ".join(block()).split())
    samples = {}
    for _ in range(int(next(data))):
        kind, n = next(data), int(next(data))
        samples[kind] = [(int(next(data)) / 10**6, int(next(data)) / 10**6)
                         for _ in range(n)]

    data = iter(" ".join(block()).split())
    tables = {}
    for _ in range(int(next(data))):
        kind, ammo, n = next(data), next(data), int(next(data))
        scales = [100, 10**6, 10**8, 10**8, 1000]
        if ammo == "AP":
            scales.append(100)
        sums = [[0] * 4 for _ in scales]
        rows = []
        for _ in range(n):
            row = []
            for scale, column in zip(scales, sums):
                value = int(next(data))
                for i in range(4):
                    column[i] += value
                    value = column[i]
                row.append(value / scale)
            rows.append(row)
        tables[kind, ammo] = rows
    return constants, geometry, samples, tables
```

With the supplied tables, `samples["BB"][0]` is `(0.075469, 0.039810)`. The first two values of `tables["BB", "AP"][1]` are `300.00` and `0.143630`.

### Reassembling a turn

The turn header is `turn myScore oppScore shipCount`. Read `zoneCount` zone rows, then `shipCount` basic rows with fields `shipId shipType x y hx hy u v r hp visible`. The friendly fleet comes first, followed by the enemy fleet. Read the next line as `detailCount`, then read that many tagged records. Join ship details to the basic rows by ship ID. For an exact predictor, read decimal tokens directly as 64-bit doubles, even if the generated starter uses single precision. Ship IDs are global, so player 1's first ship has ID 3 even though its row comes first.

| Tag | Fields after the tag | How to apply it |
|---|---|---|
| `OWN` | `id rudder power capture gear rudderGear detected bloom` | Friendly controls and exposure. Read `detected` here to learn whether the opponent sees this ship. |
| `ENEMY` | `id rudder power capture` | Use the same observation time as the corresponding basic row. |
| `EFFECT` | `id fire0 fire1 fire2 fire3 flood0 flood1` | Remaining seconds for each slot on either fleet. Missing means all six are zero. |
| `STATUS` | `id fireAcc floodAcc dcpCharges dcpActive dcpCooldown healCharges healActive healCooldown healPool hydroCharges hydroActive hydroCooldown` | Friendly accumulators, consumables and repair pool. Missing in Wood 4. |
| `TURRET` | `id (dx dy reload ammo) × 3` | One row for each friendly ship. The three groups correspond to indices 0, 1, 2. |
| `LAUNCHER` | `id (dx dy reload) × 2` | One row for the friendly destroyer from Wood 3 onward. The two groups correspond to indices 0, 1. |
| `SALVO` | `owner shipId turret ammo originX originY aimX aimY substepsLeft` | Preserve the order of these rows. |
| `TORPEDO` | `id owner x y dx dy age` | The ID is an object ID. Age is in ticks. |

Rebuild the detail lists each turn. Clear all effect slots and status fields before applying new rows. Otherwise an omitted `EFFECT` row can leave a fire burning in your model after it has expired. Use seconds for active times and bloom, turns for cooldowns and reloads, and a charge count of `-1` for unlimited uses. In object records, `owner` is relative to you (`1` friendly, `-1` opposing).

### Reproducing a map from a seed

For offline comparisons, [Rng](../src/main/java/cow/sim/Rng.java) uses SplitMix64 and unsigned remainder. The main stream draws the side length `L`, spacing, radius and then the terrain. A separate stream seeded with `seed XOR 0x4c41594f5554` gives `s = 1 - nextInt(3)`. The possible slopes are +1, 0 and −1.

Set `c = L/2` and `h = 1` for a horizontal zone line or `sqrt(0.5)` otherwise. Draw integer `p` from 250 through 450 inclusive. For a horizontal line cap the upper bound at `floor((c-2000)*1000/L)`. Use the **nominal** spacing `D = p*L/1000` to draw the common integer radius from 2000 through `min(4500, floor(0.45*D))`. For a horizontal line also cap the radius at `c-D`.

The outer centers are `(c,c) ± (o,s*o)`, where `o = floor(D*h+0.5)`. On diagonals clamp `o` to the integer interval from `ceil(0.25*L*h)` to `floor(0.45*L*h)`. Use the resulting coordinates for all distance tests. [IslandGen](../src/main/java/cow/sim/geo/IslandGen.java) consumes the remaining stream only in Wood 1. In a live match, reading the supplied vertices avoids reproducing the generator.

### Initial poses

Use the unrounded factor `h` above for position offsets. Let `m = 0.15*L` when `s = 0` and `0.25*L` otherwise. For the battleship, cruiser and destroyer respectively, choose `(a,b)` from `(500,0)`, `(-500,0)`, `(0,1000)`. Set `across = a*h` and `ahead = b*h`.

```text
x = c - s*(c-m) + across + s*ahead
y = L - m + s*across - ahead
```

Round both coordinates to centimeters for player 0. Reflect those rounded positions for player 1. The images of `(x,y)` are `(y,x)` for slope +1, `(x,L-y)` for 0 and `(L-y,L-x)` for −1. For the heading only, round `h` to six decimal places before constructing `(s*h,-h)` for player 0. Negate the vector for player 1.

## Arithmetic and time

Use binary64. Evaluate expressions in the order shown in the source if comparing exact traces. A turn has 30 ticks of `dt = 0.1` game seconds. Keep counters in integer ticks or whole turns as appropriate.

[Num.round](../src/main/java/cow/sim/Num.java) computes `floor(value * S + 0.5) / S`, including for negative values. The usual ties-to-even rounding in some languages disagrees at half units.

| S | State rounded at turn boundaries |
|---:|---|
| 100 | Positions, HP, repair pool, torpedo positions |
| 1,000 | Forward and lateral speeds |
| 1,000,000 | Heading and mount components, yaw rate, rudder, power, fire and flood accumulators |

Round command coordinates on input with `S = 100`. For a launch origin, round each signed offset from the ship center to centimeters **with ties away from zero**, add it to the center, then round the sum with the normal rule. A negative offset of −0.125 therefore becomes −0.13. A regular coordinate of −0.125 becomes −0.12.

### State dependencies

Follow [Game.step](../src/main/java/cow/sim/Game.java). Save the initial poses before normalizing the live ships' headings and mount vectors. Resolve each ship's orders in ID order. For each turret, resolve release before changing ammunition. Process launchers next, then consumables in DCP, HEAL, HYDRO order.

```text
repeat 30 times:
    save pre-move poses
    advance all ships
    collect contacts and resolve them
    track mounts at corrected poses
    remember which ships are outside each zone
    advance torpedoes in ID order
    resolve due salvos in insertion order
    apply fire, flooding, healing and timer decrements
    decrement bloom
```

The initial pre-normalization snapshot occupies the first history slot. Skip overwriting it on tick 1. The following sections explain which operations use old state, updated state or a snapshot.

## Integrating one ship

[Ship.substep](../src/main/java/cow/sim/Ship.java) takes the following 18 values from the `motion` row, in order.

```text
df db F B pf pb vf vb af ab sv cv M sr cr dr fv fr
```

Let `trim(x,t)` move a signed value toward zero by at most `t`, without crossing zero. Let `g` be the selected gear speed and `G` the full forward speed. Lowercase `u, v, r` are the old forward speed, lateral speed and yaw rate. Update rudder and power first.

```text
d = clamp(rudderGear * 0.5, rudder - dr, rudder + dr)
K = df if u >= 0 else db
cap = F
if g > 0:
    ratio = g / G
    P = F * ratio * ratio
    cap = P + (F - P) * (1 - abs(d))

hold = false
if u < g:
    power = min(max(power, 0) + pf, cap)
elif u > g:
    power = max(min(power, 0) - pb, -B)
else:
    need = K*u*abs(u) - v*r
    power = clamp(need, -B, cap)
    hold = (-B <= need <= cap)

thrust = power
if power > 0 and 0 <= u < vf: thrust = af
if power < 0 and -vb < u <= 0: thrust = -ab
U = u if hold else u + dt*(thrust - K*u*abs(u) + v*r)
if (u < g and U > g) or (u > g and U < g): U = g
V = trim(v + dt*(-(sv*abs(u)+cv)*v - u*r), fv)
R = trim(r + dt*(M*d*u*abs(u) - (sr*abs(u)+cr)*r), fr)
```

Rotate the heading before moving. Positive angles are clockwise on the screen. Use the rational rotation below without normalizing again during the tick.

```text
q = R * 0.05
cs = (1 - q*q) / (1 + q*q)
sn = (q + q) / (1 + q*q)
nx = cs*hx - sn*hy
ny = cs*hy + sn*hx
px = x + (U*nx - V*ny)*dt
py = y + (U*ny + V*nx)*dt
```

### Walls, islands and hull contacts

For semi-axes `a,b`, the horizontal extent is `sqrt(a² nx² + b² ny²)`. Swap `nx,ny` for the vertical extent. Test the whole ellipse at the candidate pose. At a wall, retry with the **old** heading and zero yaw, keeping drift. For an island-only obstruction drop drift on the retry. If this retry crosses exactly one wall, zero the world velocity component through it and transform back into the ship frame. If no retry fits, retain the previous pose and zero both speeds, yaw and power. Keep the updated rudder.

[Geo](../src/main/java/cow/sim/geo/Geo.java) tests hull pairs by sampling both ellipse boundaries at 64 equally spaced angles from zero. Round sine and cosine to six decimals before scaling. A point strictly inside the other ellipse counts. For island tests, transform the polygon into the hull's unit-circle frame.

- Build the contact matrix before any damage or separation. Compare it with the previous tick's **pre-separation** matrix, including across turn boundaries. For a new opposing contact, let `d` point from the other ship to this one and `v` be the other ship's world velocity minus this one's. Require `dot(v,d) > 0` and `dot(v,d)² > threshold² * dot(d,d)`. The loss is the other ship's maximum HP times `min(1, dot(v,v)/referenceSpeed²)`, capped per pair by this ship's pre-contact HP.
- For each ship, project out the positive component of its own velocity toward each contact. Visit allies then opponents in ascending ID order. Even a fatal contact remains in this tick's projection pass.
- For separation, grow each semi-axis by 0.02 m. Sum outward unit vectors from overlapping neighbors using the same poses. Divide by the larger of 1 and the sum's length, then accumulate offsets in 0.01 m steps. Round the original position plus the accumulated offset each iteration. Stop at clearance or 1,000 iterations.
- Push inside the map, correct island overlaps and recheck all constraints. After the initial pass and four retries, [Game.separateHulls](../src/main/java/cow/sim/Game.java) searches backward through saved poses for the conflicting ships. Only positions and headings roll back. Damage and other state persist.

### Terrain interpolation in Wood 1

Let `C` be the arithmetic mean of an island's vertices and `H` its supplied height. At an interior point `P`, the terrain height is

```text
H * min over directed edges AB of cross(A-P, B-P) / cross(A-C, B-C)
```

Clip a segment to the polygon interior. Ignore a mere touch. Check both clipped ends and every intersection with a ridge from `C` to a vertex `V`. On that ridge, `C + k*(V-C)` has height `H*(1-k)`. A segment at or below the ground is blocked. Normal vision interpolates linearly between finder heights. For the game's sample curves use the height function below. Clearance is concave on each face, so checking the interval ends suffices.

## Per-tick game objects

### Mount state and scheduling

[Turret](../src/main/java/cow/sim/gun/Turret.java) measures the bearing from the unrounded mount position `center + forward*heading`. Express the unit vector in local coordinates `(x,y)`, with positive y to starboard. For a limited arc require `x*rest >= arcCos`. A dead sector excludes `x*rest > cosine` for F or `x*rest < cosine` for B.

The table value `q` defines the same rational rotation as above. A release requires a nonzero bearing, a distinct point from the rounded origin, zero reload and a bearing dot current direction of at least `cs`. A successful release snaps to the bearing. Changing ammunition restarts a loaded turret's reload only if it did not just fire. An existing reload keeps its countdown.

After movement, track the assigned point even if the release failed. Clamp limited arcs to their boundary and measure rotation relative to the rest direction. An out-of-arc target exactly opposite rest leaves the direction unchanged. Full circles take the shortest turn and stay still on a 180° tie. Snap when within one step. Dead sectors only affect release.

### Sample evaluation

[Salvo](../src/main/java/cow/sim/gun/Salvo.java) stores the original point and a unit vector `F` from the rounded origin to it. Cap distance `D` at the table range. Inside range, use the requested point directly as the center. Otherwise use `origin + D*F`. Initialize the countdown to `ceil(10 * lookupTime)` and decrement it **before** testing for zero, including on the first tick.

The eight `dispersion` parameters are `I M A T r0 r1 r2 f`. For a sample `(u,v)`, evaluate

```text
base(d) = d*(I-M)/A + 30*M
H = base(D) if D >= T else base(T)*D/T
r = piecewise linear interpolation at D through
    (0,r0), (f*maxRange,r1), (maxRange,r2)
t = table fall tangent
W = center + u*H*(-Fy,Fx) + v*(H*r)*(sqrt(1+t*t)/t)*F
```

[HitTest](../src/main/java/cow/sim/gun/HitTest.java) traces back from `W` along `-F` with height increasing by `t` per meter. Use the first opposing body encountered in forward order. The two vertical elliptical cylinders have semi-axes `(a,b)` up to deck height and `(a/2,b/2)` up to finder height. In Wood 1, [IslandBlocker](../src/main/java/cow/sim/IslandBlocker.java) tests the segment from the origin toward `W`, stopping at the projected endpoint. For fraction `s`, set `w = s*(1-s)`. The game's height function is `D*w*((1-s)*tanLaunch + s*tanFall) + c*w*w`, with `c` from the lookup row.

[Damage](../src/main/java/cow/sim/gun/Damage.java) assigns a coefficient per sample. Misses and failed HE checks contribute zero. HE contributes 0.33 when its fixed penetration is at least the armor thickness at the point of impact. For AP evaluate these branches in order.

1. Upper body or DD gives 0.10.
2. An end (`abs(localX) >= a/2`) gives 0.33 if caliber exceeds 14.3 times end armor, otherwise zero.
3. A middle deck gives 0.33.
4. For a middle side, take absolute incidence cosine `c`. Use multiplier 1 if caliber exceeds 14.3 times middle armor. Otherwise interpolate from 0 to 1 between the smaller and larger ricochet cosines, clamping outside the interval. Multiply by 1.00 for a citadel, otherwise 0.33. A citadel requires the flag, height at most `citadelTop + b*t` and `penetration*c >= belt`.

For each target, sum consecutive pairs of coefficients **before** adding them to the running total. Damage is `(alpha * barrels) * (sum / 256)`. Keep the citadel subtotal separately. Each salvo resolves against one snapshot of still-afloat targets, then subtracts damage before the next salvo selects its targets.

### Torpedo queue

Use the supplied fan pairs in ascending order for player 0 and descending order for player 1. Round the resulting direction components to six decimals once. For each ID in order, increment age, advance by `speed * dt` and intersect the segment with currently afloat opposing ellipses. Choose the smallest entry parameter. An island wins a tie. On a ship hit remove the object regardless of age. Apply the target's `torpedoDamage` only if age exceeds the arming tick count. Check expiry at `ceil(range / (speed*dt))` **after** intersections. Only surviving objects get a spotting check.

## Status, observations and turn boundaries

- Active timer lengths use ticks. Cooldown starts at `ceil((activeTicks + rechargeTicks)/30)` turns. Both counters start decreasing during the activation turn. DCP clears slot timers and preserves the two accumulators.
- For each target and salvo, add `fireChance * targetFireCoefficient * (barrels * damagingHESamples) / 256`. An armed torpedo hit adds `floodFactor * targetFloodCoefficient`. An individual ram loss of at least 10% of maximum HP adds 1 to flooding. Ignore additions while DCP is active or the corresponding slots are full. After a positive addition, repeatedly spend 1 on the first free slot while possible. Rounding to 1 at turn end alone never triggers a slot.
- Process fires then floods by slot. Each active slot subtracts `maxHP * damagePerSecond * dt` before decrementing its timer, including on the triggering tick. For eligible ships, the repair pool gains this damage in full. For direct damage add `citadel * healCitadel + (damage - citadel) * healOther`. If healing is active and HP remains positive, transfer the minimum of the per-tick allowance, the pool and missing HP. Decrement active timers and bloom.
- At turn end round HP, then record sinkings and their points. Resolve zones using **unrounded** positions. Reset a ship's contribution if outside now or outside on any tick. Halve remaining contributions with integer division for ships damaged this turn. A ship that re-entered still counts toward new progress. Resolve ownership and income, increment the turn and check both victory predicates together.
- Round motion and status fields, correct wall clearance using both printed and normalized headings, round torpedo positions and run separation again. Decrement positive reload and cooldown counters of survivors. A reload of 10 started this turn therefore reads 9 next turn.
- Finally refresh detection. Wood 2 and Wood 1 use the last stored [Sighting](../src/main/java/cow/sim/Sighting.java) when an enemy disappears. Do not overwrite its private fields with inferences from public zone totals. Ship detection uses the **remaining** active timers here. In contrast, spotting a moving torpedo happens before timer decrements within each tick and persists for the object's lifetime.

For a mismatch, compare the first differing tick. Check the pose just before contact, the contact matrix, the object queues and the rounded observation in that order. This separates integration errors from differences introduced by the turn boundary.
