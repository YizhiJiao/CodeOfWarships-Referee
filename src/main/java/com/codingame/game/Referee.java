package com.codingame.game;

import com.codingame.gameengine.core.AbstractPlayer.TimeoutException;
import com.codingame.gameengine.core.AbstractReferee;
import com.codingame.gameengine.core.GameManager;
import com.codingame.gameengine.core.MultiplayerGameManager;
import com.codingame.gameengine.module.endscreen.EndScreenModule;
import com.codingame.game.view.CowViewModule;
import com.codingame.game.view.ViewRecorder;
import com.google.inject.Inject;
import cow.sim.Command;
import cow.sim.Game;
import cow.sim.Ship;

import java.util.List;

public class Referee extends AbstractReferee {
    /** 50 ms per turn, 1000 ms for the first. 2 players x 300 turns x 50 ms = the SDK's 30 s cap. */
    static final int TURN_TIME_MS = 50, FIRST_TURN_TIME_MS = 1000;
    /**
     * GameManager.addTurnTime adds turnMaxTime (also on the 1000 ms first turn) for every execute() and throws
     * "Total game duration too long" once the sum passes this. There is no headroom: one more execute per
     * player (a setup turn, a 301st turn) or a longer turn time must come with fewer turns.
     */
    static final int SDK_TOTAL_TIME_MS = 30_000;
    static final int FRAME_DURATION_MS = 200;
    /** A game summary line about ignored actions is cut to this many characters (see SUMMARY_TURN_BUDGET). */
    static final int NOTE_LINE_MAX = 200;

    @Inject private MultiplayerGameManager<Player> gameManager;
    @Inject private EndScreenModule endScreen;
    /**
     * The cow module sends the game state to CowModule.js. The SDK handles the end screen.
     */
    @Inject private CowViewModule cowView;

    private Game game;
    private ViewRecorder recorder;

    @Override
    public void init() {
        if (Game.PLAYERS * Game.MAX_TURNS * TURN_TIME_MS > SDK_TOTAL_TIME_MS)
            throw new IllegalStateException("players x turns x turn time exceeds the SDK's " + SDK_TOTAL_TIME_MS + " ms total");
        game = new Game(gameManager.getSeed(), gameManager.getLeagueLevel());
        gameManager.setTurnMaxTime(TURN_TIME_MS);
        gameManager.setFirstTurnMaxTime(FIRST_TURN_TIME_MS);
        gameManager.setMaxTurns(Game.MAX_TURNS);
        gameManager.setFrameDuration(FRAME_DURATION_MS);
        recorder = new ViewRecorder(game);
        cowView.init(recorder.global(), recorder.frame());
    }

    @Override
    public void gameTurn(int turn) {
        summaryTurn = 0; // the SDK starts a new frame's summary at each execute(); this turn's lines all come after them
        summaryDropped = 0;
        for (Player p : gameManager.getActivePlayers()) {
            if (turn == 1) for (String line : game.initLines(p.getIndex())) p.sendInputLine(line);
            for (String line : game.turnLines(p.getIndex())) p.sendInputLine(line);
            p.execute();
        }

        Command[][] orders = new Command[Game.PLAYERS][];
        for (Player p : gameManager.getActivePlayers()) {
            int i = p.getIndex();
            boolean[] sunk = new boolean[Game.SHIPS_PER_PLAYER];
            for (int k = 0; k < Game.SHIPS_PER_PLAYER; k++) sunk[k] = !game.ship(i, k).alive;
            try {
                orders[i] = Command.parseAll(p.getOutputs(), Game.SHIPS_PER_PLAYER, sunk);
            } catch (TimeoutException e) {
                eliminate(p, "timeout!");
            } catch (IllegalArgumentException e) {
                eliminate(p, "invalid output: " + e.getMessage());
            }
        }
        if (orders[0] == null || orders[1] == null) {
            game.forfeit(orders[0] == null, orders[1] == null);
            cowView.frame(recorder.frame(game.turn + 1, true)); // the turn not played: same state, next frame number
            gameManager.endGame();
            return;
        }

        for (int i = 0; i < Game.PLAYERS; i++) game.setCommands(i, orders[i]);
        game.step();
        for (Game.Event e : game.events()) summary(describe(e)); // events first: they matter more than ignored orders
        for (Player p : gameManager.getPlayers()) {
            List<String> notes = game.notes(p.getIndex());
            if (notes.isEmpty()) continue;
            String line = p.getNicknameToken() + " ignored: " + String.join("; ", notes);
            if (line.length() > NOTE_LINE_MAX) line = line.substring(0, NOTE_LINE_MAX - 3) + "...";
            summary(line);
        }
        if (summaryDropped > 0) sdkSummary("(" + summaryDropped + " more summary lines not shown)");
        recorder.turn(cowView);
        cowView.frame(recorder.frame());
        if (game.isOver()) gameManager.endGame();
    }

    private void eliminate(Player p, String why) {
        String msg = p.getNicknameToken() + " " + why;
        p.deactivate(msg);
        p.setScore(-1);
        summary(GameManager.formatErrorMessage(msg));
    }

    /**
     * The SDK's GameManager.addToGameSummary keeps a line only while the lines already kept for this frame total under
     * 800 characters and that total plus a game counter is under 524288; the counter grows by the frame's total so far
     * at every kept line. Lines dropped there are lost silently (the warning is muted locally), which could drop the
     * result line of onEnd (robust:R6). The referee mirrors both counters and keeps a turn's lines within
     * SUMMARY_TURN_BUDGET and the game's within SUMMARY_GAME_BUDGET; lines over budget are counted in one short line,
     * so the result line always fits.
     */
    static final int SUMMARY_TURN_BUDGET = 600, SUMMARY_GAME_BUDGET = 500_000;
    private int summaryTurn, summaryTotal, summaryDropped;

    private void summary(String line) {
        if (summaryTurn + line.length() > SUMMARY_TURN_BUDGET || summaryTotal + summaryTurn >= SUMMARY_GAME_BUDGET) {
            summaryDropped++;
            return;
        }
        sdkSummary(line);
    }

    /** Adds a line and updates the counters exactly as the SDK does (sum of the frame's lines before this one). */
    private void sdkSummary(String line) {
        gameManager.addToGameSummary(line);
        summaryTotal += summaryTurn;
        summaryTurn += line.length();
    }

    private String describe(Game.Event e) {
        String who = gameManager.getPlayer(e.player()).getNicknameToken();
        switch (e.kind()) {
            case CAPTURE:
                return who + " captured zone " + game.zones[e.subject()].letter();
            case SINK:
                Ship s = game.ships[e.subject()];
                return who + " lost " + s.type;
            case RAM: {
                Ship a = game.ships[e.subject()], b = game.ships[e.other()];
                return gameManager.getPlayer(a.owner).getNicknameToken() + " " + a.type + " and "
                    + gameManager.getPlayer(b.owner).getNicknameToken() + " " + b.type + " rammed each other";
            }
            case TORPEDO: {
                Ship target = game.ships[e.subject()], shooter = game.ships[e.other()];
                return gameManager.getPlayer(shooter.owner).getNicknameToken() + " " + shooter.type + " torpedoed "
                    + who + " " + target.type + " (" + Math.round(e.amount()) + ")";
            }
            default:
                return e.toString();
        }
    }

    @Override
    public void onEnd() {
        int[] scores = new int[Game.PLAYERS];
        String[] texts = new String[Game.PLAYERS];
        for (Player p : gameManager.getPlayers()) {
            int i = p.getIndex();
            if (game.forfeited(i) || !p.isActive()) {
                scores[i] = -1;
                texts[i] = "-";
            } else {
                // Rank by outcome, not by points: sinking the whole fleet wins even when behind on points.
                scores[i] = game.winner() == i ? 1 : 0;
                texts[i] = game.score[i] + " points";
            }
            p.setScore(scores[i]);
        }
        String result = game.winner() == Game.DRAW ? "Draw" : gameManager.getPlayer(game.winner()).getNicknameToken() + " wins";
        sdkSummary(GameManager.formatSuccessMessage( // always fits: the turn's other lines stay within the budgets
            result + " (" + game.endReason() + ") after " + game.turn + " turns: " + game.score[0] + " - " + game.score[1]));
        gameManager.putMetadata("turns", game.turn);
        gameManager.putMetadata("points0", game.score[0]);
        gameManager.putMetadata("points1", game.score[1]);
        gameManager.putMetadata("winner", game.winner());
        gameManager.putMetadata("end", game.end().ordinal()); // Game.End ordinal
        endScreen.setScores(scores, texts);
        cowView.end(game.winner(), ViewRecorder.endReason(game.end()));
    }
}
