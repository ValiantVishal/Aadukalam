package com.ludorooms.client.ui;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

// the die's roll state on a fake clock; everything runs on the EDT like in the app
class DiceViewTest {

    private final AtomicLong now = new AtomicLong(0);
    private final AtomicInteger landed = new AtomicInteger();
    private final List<String> sent = new ArrayList<>();
    private boolean reduceMotion = false;
    private DiceView dice;

    private void onEdt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    private void create() throws Exception {
        onEdt(() -> {
            dice = new DiceView(sent::add, () -> "Me", now::get, () -> reduceMotion);
            dice.setOnLanded(landed::incrementAndGet);
            dice.onMatchStarted(false);
        });
    }

    private void at(long ms) throws Exception {
        onEdt(() -> {
            now.set(ms);
            dice.rollStep();
        });
    }

    @Test
    void otherPlayersRollAnimatesOnDiceResult() throws Exception {
        create();
        onEdt(() -> {
            dice.onTurnChanged("Ann", false);
            dice.onDiceResult("Ann", 3, true);
        });
        assertTrue(dice.isRolling(), "a non-roller's die rolls too");
        at(UiTheme.DICE_ROLL_MS - 1);
        assertTrue(dice.isRolling());
        assertEquals(0, landed.get(), "nothing else shows before it lands");
        at(UiTheme.DICE_ROLL_MS);
        assertFalse(dice.isRolling());
        assertEquals(3, dice.face());
        assertEquals(1, landed.get());
    }

    @Test
    void sameValueTwiceStillAnimates() throws Exception {
        create();
        onEdt(() -> {
            dice.onTurnChanged("Ann", false);
            dice.onDiceResult("Ann", 6, true);
        });
        at(UiTheme.DICE_ROLL_MS);
        assertEquals(6, dice.face());

        // extra turn after the 6, and another 6
        onEdt(() -> {
            now.set(5000);
            dice.onTurnChanged("Ann", false);
            dice.onDiceResult("Ann", 6, true);
        });
        assertTrue(dice.isRolling(), "a repeated 6 rolls again");
        at(5000 + UiTheme.DICE_ROLL_MS - 1);
        assertTrue(dice.isRolling());
        at(5000 + UiTheme.DICE_ROLL_MS);
        assertEquals(6, dice.face());
        assertEquals(2, landed.get());
    }

    @Test
    void rollerTumblesOnClickAndLandsOnTheResultInTheSameTime() throws Exception {
        create();
        onEdt(() -> {
            dice.onTurnChanged("Me", true);
            dice.requestRoll();
        });
        assertEquals(List.of(Protocol.CMD_ROLL_DICE), sent);
        assertTrue(dice.isTumbling(), "tumbles straight away on the click");
        assertFalse(dice.isRolling(), "DICE_RESULT must not wait behind our own tumble");
        assertFalse(dice.canRoll());

        at(150); // DICE_RESULT is on its way
        assertTrue(dice.isTumbling());
        assertEquals(0, landed.get());

        onEdt(() -> {
            now.set(200);
            dice.onDiceResult("Me", 4, true);
        });
        assertTrue(dice.isRolling());
        at(UiTheme.DICE_ROLL_MS - 1);
        assertTrue(dice.isRolling(), "same length as everyone else's roll");
        at(UiTheme.DICE_ROLL_MS);
        assertFalse(dice.isTumbling());
        assertEquals(4, dice.face());
        assertEquals(1, landed.get());
    }

    @Test
    void lateResultKeepsTumblingThenBounces() throws Exception {
        create();
        onEdt(() -> {
            dice.onTurnChanged("Me", true);
            dice.requestRoll();
        });
        at(3000);
        assertTrue(dice.isTumbling(), "never lands without DICE_RESULT");
        assertEquals(0, landed.get());

        onEdt(() -> {
            now.set(3000);
            dice.onDiceResult("Me", 2, true);
        });
        at(3000 + DiceView.BOUNCE_MS - 1);
        assertTrue(dice.isRolling(), "the landing bounce still plays");
        assertEquals(2, dice.face());
        at(3000 + DiceView.BOUNCE_MS);
        assertFalse(dice.isRolling());
        assertEquals(1, landed.get());
    }

    @Test
    void rejectedRollStopsTheTumbleAndLetsYouTryAgain() throws Exception {
        create();
        onEdt(() -> {
            dice.onTurnChanged("Me", true);
            dice.requestRoll();
            dice.onRequestFailed();
        });
        assertFalse(dice.isTumbling());
        assertTrue(dice.canRoll());
        assertEquals(0, dice.face());
    }

    @Test
    void newTurnStopsATumbleThatGotNoResult() throws Exception {
        create();
        onEdt(() -> {
            dice.onTurnChanged("Me", true);
            dice.requestRoll();
            dice.onTurnChanged("Ann", false);
        });
        assertFalse(dice.isTumbling());
        assertEquals(0, dice.face());
    }

    @Test
    void reduceMotionShowsTheResultAtOnce() throws Exception {
        reduceMotion = true;
        create();
        onEdt(() -> {
            dice.onTurnChanged("Me", true);
            dice.requestRoll();
        });
        assertFalse(dice.isTumbling(), "no tumble on the click");
        onEdt(() -> dice.onDiceResult("Me", 5, true));
        assertFalse(dice.isRolling());
        assertEquals(5, dice.face());
        assertEquals(1, landed.get());
    }
}
