# Code of Warships referee

This is the Java referee for the four leagues of [Code of Warships](https://www.codingame.com/contribute/view/1596699f16b9ce08bca97c3f3eee2db6622ebe) on CodinGame.
It includes the rules, game data and replay viewer. Player strategies and league opponents are excluded.

## Updating an existing bot

If your bot parses ship data, use the key `armor` for the three armor thicknesses. The replay uses the same key. Bots that skip the reference block need no change for this spelling update.

The compact input changes how you **read** the game. Your commands and the rules stay the same. If you used the old starter, save your decision code before generating a fresh input loop.

- After `shipsPerPlayer`, read `referenceLineCount` and consume that many lines. A basic bot can skip the entire block.
- Read `turn myScore oppScore shipCount`, then the zone rows and `shipCount` ship rows. Both fleets now use `shipId shipType x y hx hy u v r hp visible`. Your ships come first.
- Read `detailCount` and consume that many lines. Use the first word to select the records you need. Rebuild the lists each turn. An absent `EFFECT` row means all six timers are zero.
- If you use a simulator, the [reference decoder](docs/Simulation-Reference.md#python-3-decoder) restores the original numeric tables without losing precision.

## Guides

- [Your first turn](docs/Tutorial.md) includes a complete Python 3 example.
- [Simulation reference](docs/Simulation-Reference.md) covers the data tables, numerical methods and rounding rules.

## Build

Use JDK 17 and Maven. Run `mvn compile` from the project root.
Once Maven has cached the dependencies, `mvn -o compile` works offline.

## Explore a turn

Start with [Game.java](src/main/java/cow/sim/Game.java).
Construct a game with a seed and the league ID. Wood 4, Wood 3, Wood 2 and Wood 1 use IDs 1, 2, 3 and 4 respectively.
For each player, `initLines` gives the initial input and `turnLines` gives the current observation.
Use [Command.java](src/main/java/cow/sim/Command.java) to interpret the orders.
Call `setCommands` for both players before calling `step` once.
Check `isOver` before advancing again.

[Referee.java](src/main/java/com/codingame/game/Referee.java) connects this simulation to the CodinGame engine.
[Player.java](src/main/java/com/codingame/game/Player.java) tells the engine how many lines to read.
The [game data](src/main/resources/data) and [viewer](src/main/resources/view) are packaged as Maven resources.

The game was inspired by *World of Warships* by Wargaming.
