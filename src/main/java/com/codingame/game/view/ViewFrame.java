package com.codingame.game.view;

/**
 * End-of-turn state for one frame. The referee fills it after Game.step()
 * (frame 0: the initial state) from the rounded state the players are given. Events of the turn are not here:
 * they go through {@link ViewEvents} while translating the turn.
 */
public final class ViewFrame {
    /** Turns already played: 0 for the initial frame, k after the k-th Game.step(). */
    public int turn;
    public int[] score = new int[2];
    /** By zone id: owner -1 (neutral), 0 or 1. */
    public int[] zoneOwner = new int[0];
    /** By zone id and player: capture progress (sum of the player's ships' contributions, 0..captureTarget). */
    public int[][] zoneProgress = new int[0][];
    /** By ship id. */
    public Ship[] ships = new Ship[0];

    public ViewFrame() {
    }

    /** A frame with zone and ship arrays sized for the global data; every ship gets its type's array sizes. */
    public ViewFrame(ViewGlobal g) {
        zoneOwner = new int[g.zones.length];
        zoneProgress = new int[g.zones.length][2];
        java.util.Arrays.fill(zoneOwner, -1);
        ships = new Ship[g.shipType.length];
        for (int i = 0; i < ships.length; i++) ships[i] = new Ship(g.types[g.shipType[i]]);
    }

    /** One ship at the end of the turn. A sunk ship has hp = 0 (and keeps its last pose). */
    public static final class Ship {
        /** Hull-ellipse centre, metres. */
        public double x, y;
        /** Heading unit vector (screen frame: x east, y south). */
        public double hx = 1, hy;
        /** Speed along the heading, m/s (negative astern). */
        public double u;
        /** Hit points after the end-of-turn rounding (0.01); 0 = sunk. */
        public double hp;
        public int fires, floods;
        /** Recoverable HP (hundredths), four fire timers and two flood timers (0.1 s ticks). */
        public final int[] condition = new int[7];
        public boolean dcpActive, healActive, hydroActive;
        /** Visible to the opposing player at the end of the turn (always true in leagues 1-2). */
        public boolean visibleToEnemy = true;
        /** Main guns fired within the last 20 s (detection range = gun range). */
        public boolean bloom;
        /** Movement blocked during the turn (wall rule beyond step 1, island, ram). */
        public boolean blocked;
        /** Took enemy damage during the turn. */
        public boolean damaged;
        /** The orders of the turn: gear -1..4, rudder gear -2..2. */
        public int gear, rudderGear;
        /** Per turret: angle relative to its rest direction, degrees clockwise. */
        public double[] turretDeg;
        /** Per turret: whole turns until loaded (0 = loaded). */
        public int[] turretReload;
        /** Per turret: the shell loaded or being loaded is AP. */
        public boolean[] turretAp;
        /** Per launcher: angle relative to its rest direction, degrees clockwise; turns until loaded. */
        public double[] launcherDeg;
        public int[] launcherReload;
        /** Per consumable of the class (ShipClass.consumables order): charges left (-1 unlimited), turns of cooldown left. */
        public int[] consumableCharges;
        public int[] consumableCooldown;
        /** The MSG of this turn's orders (null or "" = none; cut to 40 characters by the parser). */
        public String message;

        public Ship() {
            this(0, 0, 0);
        }

        public Ship(ViewGlobal.ShipClass c) {
            this(c.turrets.length, c.launchers.length, c.consumables.length);
            hp = c.hp;
            for (int i = 0; i < turretReload.length; i++) turretReload[i] = c.gunReloadTurns;
            for (int i = 0; i < launcherReload.length; i++) launcherReload[i] = c.torpedoReloadTurns;
            for (int i = 0; i < consumableCharges.length; i++) consumableCharges[i] = c.consumables[i].charges;
        }

        public Ship(int turrets, int launchers, int consumables) {
            turretDeg = new double[turrets];
            turretReload = new int[turrets];
            turretAp = new boolean[turrets];
            launcherDeg = new double[launchers];
            launcherReload = new int[launchers];
            consumableCharges = new int[consumables];
            consumableCooldown = new int[consumables];
        }
    }
}
