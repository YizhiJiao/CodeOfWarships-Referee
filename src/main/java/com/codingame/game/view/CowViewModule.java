package com.codingame.game.view;

import com.codingame.gameengine.core.AbstractPlayer;
import com.codingame.gameengine.core.GameManager;
import com.codingame.gameengine.core.Module;
import com.google.gson.JsonParser;
import com.google.inject.Inject;
import com.google.inject.Singleton;

/**
 * SDK module "cow": sends the frame data to the JavaScript module of the same name.
 *
 * <p>Referee use (Guice creates it; inject it like the EndScreenModule; {@link ViewRecorder} translates the game):
 * <pre>
 * &#64;Inject private CowViewModule cowView;
 *
 * init():      cowView.init(recorder.global(), recorder.frame());  // before the first turn
 * gameTurn():  game.step(); recorder.turn(cowView);                // the turn's events (ViewEvents)
 *              cowView.frame(recorder.frame());                    // once per turn, after the events
 * onEnd():     cowView.end(winner, reason);                        // the last frame is re-sent with the result
 * </pre>
 *
 * <p>SDK timing: data set during init() and onGameInit becomes the first key frame (with the global data);
 * data set during gameTurn(k) and onAfterGameTurn becomes the key frame written at the start of turn k + 1 (or
 * after onEnd for the last turn), so each Game.step() gives exactly one key frame. The end result set in onEnd is
 * merged into that last frame in {@link #onAfterOnEnd}, before the SDK writes it.
 *
 * <p>The JSON text is built by {@link CowViewSerializer} and handed to the SDK as a parsed JsonElement, so Gson
 * writes the same characters (the SDK counts them against its 512 KB soft / 1 MB hard view quota).
 */
@Singleton
public final class CowViewModule implements Module, ViewEvents {
    public static final String NAME = CowViewSerializer.MODULE;

    private final GameManager<AbstractPlayer> gameManager;
    private final CowViewSerializer serializer = new CowViewSerializer();
    private String pendingGlobal, pendingFrame;
    private boolean endSet;
    private int winner = ViewCodes.DRAW, reason = ViewCodes.END_TURN_LIMIT;

    @Inject
    public CowViewModule(GameManager<AbstractPlayer> gameManager) {
        this.gameManager = gameManager;
        gameManager.registerModule(this);
    }

    /** Global data and the initial state (frame 0). Call from Referee.init(). */
    public void init(ViewGlobal global, ViewFrame initial) {
        pendingGlobal = serializer.global(global);
        pendingFrame = serializer.frame(initial);
    }

    /** The end-of-turn state; the events recorded since the previous frame go with it. Call once per turn. */
    public void frame(ViewFrame state) {
        pendingFrame = serializer.frame(state);
        gameManager.setViewData(NAME, JsonParser.parseString(pendingFrame));
    }

    /** Result of the game (winner -1 = draw; reason ViewCodes.END_*). Call from Referee.onEnd(). */
    public void end(int winner, int reason) {
        this.winner = winner;
        this.reason = reason;
        endSet = true;
    }

    /** Direct access, for statistics and tests. */
    public CowViewSerializer serializer() {
        return serializer;
    }

    @Override
    public void onGameInit() {
        if (pendingGlobal == null) throw new IllegalStateException("CowViewModule.init(global, initialFrame) was not called in Referee.init()");
        gameManager.setViewGlobalData(NAME, JsonParser.parseString(pendingGlobal));
        gameManager.setViewData(NAME, JsonParser.parseString(pendingFrame));
    }

    @Override
    public void onAfterGameTurn() {
        // frame() already set the data. A turn without frame() sends nothing: the JS module keeps the previous state.
    }

    @Override
    public void onAfterOnEnd() {
        if (endSet && serializer.lastFrame() != null) {
            gameManager.setViewData(NAME, JsonParser.parseString(serializer.endFrame(winner, reason)));
        }
    }

    // ------------------------------------------------------------------ ViewEvents, delegated

    @Override
    public int salvo(double t, int ship, int turret, boolean ap, double landX, double landY, double flightTime,
                     double hRadius, double lRadius, double arcA, double arcB, double arcC) {
        return serializer.salvo(t, ship, turret, ap, landX, landY, flightTime, hRadius, lRadius, arcA, arcB, arcC);
    }

    @Override
    public void salvoLanded(double t, int salvoId, int blocked, int[] displayCodes, double islandX, double islandY, Hit... hits) {
        serializer.salvoLanded(t, salvoId, blocked, displayCodes, islandX, islandY, hits);
    }

    @Override
    public int torpedoes(double t, int ship, int launcher, double x, double y, double[] headingDeg) {
        return serializer.torpedoes(t, ship, launcher, x, y, headingDeg);
    }

    @Override
    public void torpedoEnd(double t, int torpedoId, int cause, int target, double damage) {
        serializer.torpedoEnd(t, torpedoId, cause, target, damage);
    }

    @Override
    public void torpedoSpotted(double t, int torpedoId) {
        serializer.torpedoSpotted(t, torpedoId);
    }

    @Override
    public void ram(double t, int shipA, int shipB, double damageToA, double damageToB) {
        serializer.ram(t, shipA, shipB, damageToA, damageToB);
    }

    @Override
    public void fire(double t, int ship, int node) {
        serializer.fire(t, ship, node);
    }

    @Override
    public void fireOut(double t, int ship, int count) {
        serializer.fireOut(t, ship, count);
    }

    @Override
    public void flood(double t, int ship, int node) {
        serializer.flood(t, ship, node);
    }

    @Override
    public void floodOut(double t, int ship, int count) {
        serializer.floodOut(t, ship, count);
    }

    @Override
    public void consumable(double t, int ship, int kind) {
        serializer.consumable(t, ship, kind);
    }

    @Override
    public void capture(int zone, int player) {
        serializer.capture(zone, player);
    }

    @Override
    public void sink(int ship) {
        serializer.sink(ship);
    }

    @Override
    public void ignored(int ship, int reasonMask) {
        serializer.ignored(ship, reasonMask);
    }
}
