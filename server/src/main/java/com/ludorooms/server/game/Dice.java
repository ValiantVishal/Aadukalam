package com.ludorooms.server.game;

import com.ludorooms.shared.ConfigLoader;

import java.security.SecureRandom;
import java.util.Random;

/**
 * Standard 6-sided dice with testing/debug hook support.
 * Can be fixed to a static value via setFixedRoll(int) or config property game.dice.fixed.value.
 */
public class Dice {

    private final Random random;
    private volatile Integer fixedRoll = null;

    public Dice() {
        this.random = new SecureRandom();
    }

    public Dice(Random random) {
        this.random = random;
    }

    /**
     * Rolls the dice, generating a number between 1 and 6.
     * If a fixed roll is set via test hook or config, that value is returned instead.
     */
    public int roll() {
        if (fixedRoll != null && fixedRoll >= 1 && fixedRoll <= 6) {
            return fixedRoll;
        }

        int configFixed = ConfigLoader.getInt("game.dice.fixed.value", 0);
        if (configFixed >= 1 && configFixed <= 6) {
            return configFixed;
        }

        return random.nextInt(6) + 1;
    }

    /**
     * Test/Debug hook to force a specific roll (1..6). Pass null to return to random rolls.
     */
    public void setFixedRoll(Integer fixedRoll) {
        this.fixedRoll = fixedRoll;
    }

    public Integer getFixedRoll() {
        return fixedRoll;
    }
}
