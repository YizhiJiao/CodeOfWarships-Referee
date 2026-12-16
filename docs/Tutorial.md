# Your first turn in Code of Warships

Start in **Wood 4**. Your first goal is to steer one ship into each of the three circles. You can do this with just the zone centres and radii, plus a few fields from your own ships.

## 1. Try the starter

Open the game in the CodinGame IDE, pick a language and run the starter. It reads the input and prints `4 0` three times. All three ships move straight ahead at full throttle.

Keep the starter's input loops. For a quick steering test, change **only** the three orders at the end of each turn to the following lines.

```text
4 0
4 -2
4 2
```

Watch the first few turns in the replay. The battleship goes straight, the cruiser turns left and the destroyer turns right. Hold these orders for long enough and the two turning ships will circle. To steer toward a zone, recalculate the rudder each turn.

## 2. Keep the fields you need

At the start, save each zone's `zoneX`, `zoneY` and `zoneRadius` under its `zoneId`. Zones A, B and C have IDs `0`, `1` and `2`. B is in the middle.

**Read every line, even when you discard its contents.** There are two shortcuts for this bot.

- **Once, after the map.** Read `shipsPerPlayer`, then read `referenceLineCount` and skip exactly that many lines of simulation data.
- **Every turn.** Read `turn myScore oppScore shipCount` and one progress line for each zone. Read `shipCount` ship lines. Then read `detailCount` and skip that many lines. You can now send your orders.

The first `shipsPerPlayer` ship lines are yours. The rest belong to the opponent. Every ship uses the same 11 fields in every league.

```text
shipId shipType x y hx hy u v r hp visible
```

Here are the zero-based indices this bot uses.

| Index | Field | Use |
| --- | --- | --- |
| 2, 3 | `x`, `y` | Ship centre in metres |
| 4, 5 | `hx`, `hy` | Unit vector pointing forward |
| 8 | `r` | Clockwise rotation in radians per second |
| 9 | `hp` | A sunk ship still needs an output line |

If you later track the opponent, check field 10 (`visible`). A zero means the enemy data comes from the last sighting or the starting position.

## 3. Give each ship a destination

Send the destroyer to B. Give the battleship the closer of A and C, and the cruiser the other one. Decide this once, on turn 0, so the ships keep their assignments. This works from either side and for all three map orientations.

The map's y-axis points down. For a ship facing north, its heading is `(0, -1)`. If its destination is east, the ship needs to turn right. The expression `hx * dy - hy * dx` is positive in that example. Combine it with the forward component in `atan2` to get the signed angle to the destination.

## 4. Run the complete Python 3 example

Replace the entire starter with this example. It reads the same protocol in every league. It steers on open water and leaves combat and island avoidance for later.

```python
import math
import sys

read = sys.stdin.readline


def skip_block():
    for _ in range(int(read())):
        read()


def steer(row, zone):
    if float(row[9]) <= 0:
        return "0 0"

    x, y, hx, hy = map(float, row[2:6])
    yaw = float(row[8])
    zx, zy, radius = zone
    dx, dy = zx - x, zy - y
    distance = math.hypot(dx, dy)
    if distance < 0.8 * radius:
        return "0 0"

    angle = math.atan2(hx * dy - hy * dx, hx * dx + hy * dy)
    # Allow for the rotation already under way.
    error = angle - 6 * yaw
    rudder = max(-2, min(2, round(5 * error)))
    gear = 2 if distance < 1.5 * radius else 4
    return f"{gear} {rudder}"


my_id, league, map_size = int(read()), int(read()), int(read())
zone_count = int(read())
zones = {}
for _ in range(zone_count):
    zone_id, x, y, radius = map(int, read().split())
    zones[zone_id] = (x, y, radius)

skip_block()  # Islands
ships_per_player = int(read())
skip_block()  # Reference data, once per game

while True:
    header = read()
    if not header:
        break
    turn, my_score, their_score, ship_count = map(int, header.split())
    for _ in range(zone_count):
        read()  # Zone ownership and capture progress
    ships = [read().split() for _ in range(ship_count)]
    fleet = ships[:ships_per_player]
    skip_block()  # Details, once per turn

    if turn == 0:
        bx, by = map(float, fleet[0][2:4])
        near = min((0, 2), key=lambda z: math.dist((bx, by), zones[z][:2]))
        targets = [near, 2 - near, 1]  # BB, CA, DD

    orders = [steer(ship, zones[z]) for ship, z in zip(fleet, targets)]
    print(*orders, sep="\n", flush=True)
```

## 5. Check the replay

- **The program times out before moving.** Check that you read the map only once. Each turn has exactly three zone rows, with no new count before them. After the last ship, read the detail count itself before skipping the details. Waiting for the next turn before printing your orders will stall the game.
- **A ship sails through its zone.** The example orders a stop when the ship reaches 80% of the radius. Try slowing down sooner. A stop order takes time to take effect.
- **A ship keeps turning past its destination.** The example allows for six seconds of rotation. Try a different value for each ship type. The steering and braking numbers in this bot are tuning choices.

For debugging, write to `sys.stderr`. Standard output must contain exactly three orders per turn, always in battleship, cruiser, destroyer order.

## What to try next

| League | Input value of `league` | Next experiment |
| --- | --- | --- |
| Wood 4 | 1 | Read zone ownership and redirect a ship after capture. |
| Wood 3 | 2 | Read the `STATUS` lines in the detail block to track your cooldowns. |
| Wood 2 | 3 | Record the last turn on which each enemy was visible. |
| Wood 1 | 4 | Use the island polygons to plan a route around blocked paths. |

See the [simulation reference](Simulation-Reference.md) for exact calculations and the [referee repository](../README.md) for the Java implementation.
