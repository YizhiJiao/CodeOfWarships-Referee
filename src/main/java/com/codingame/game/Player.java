package com.codingame.game;

import com.codingame.gameengine.core.AbstractMultiplayerPlayer;
import cow.sim.Game;

public final class Player extends AbstractMultiplayerPlayer {
    @Override
    public int getExpectedOutputLines() {
        return Game.SHIPS_PER_PLAYER;
    }
}
