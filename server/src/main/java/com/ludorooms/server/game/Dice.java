package com.ludorooms.server.game;

import com.ludorooms.shared.ConfigLoader;

import java.security.SecureRandom;
import java.util.Random;

/**
 * A d6. Can be forced to one value with setFixedRoll (tests) or game.dice.fixed.value in config.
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

    // for tests, null goes back to random
    public void setFixedRoll(Integer fixedRoll) {
        this.fixedRoll = fixedRoll;
    }

    public Integer getFixedRoll() {
        return fixedRoll;
    }
}
