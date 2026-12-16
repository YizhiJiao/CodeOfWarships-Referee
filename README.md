# Code of Warships referee

This is the Java referee for the four leagues of [Code of Warships](https://www.codingame.com/contribute/view/1596699f16b9ce08bca97c3f3eee2db6622ebe) on CodinGame.
It includes the rules, game data and replay viewer. Player strategies and league opponents are excluded.

## Build

Use JDK 17 and Maven. Run `mvn compile` from the project root.
Once Maven has cached the dependencies, `mvn -o compile` works offline.

## Explore a turn

Start with [Game.java](src/main/java/cow/sim/Game.java).
Construct a game with a seed and league number from 1 to 4.
For each player, `initLines` gives the initial input and `turnLines` gives the current observation.
Use [Command.java](src/main/java/cow/sim/Command.java) to interpret the orders.
Call `setCommands` for both players before calling `step` once.
Check `isOver` before advancing again.

[Referee.java](src/main/java/com/codingame/game/Referee.java) connects this simulation to the CodinGame engine.
[Player.java](src/main/java/com/codingame/game/Player.java) tells the engine how many lines to read.
The [game data](src/main/resources/data) and [viewer](src/main/resources/view) are packaged as Maven resources.

The game was inspired by *World of Warships* by Wargaming.
