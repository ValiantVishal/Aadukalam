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

        int configFixed = configuredFixedValue();
        if (configFixed > 0) {
            return configFixed;
        }

        return random.nextInt(6) + 1;
    }

    // debug: game.dice.fixed.value from config.properties or -D; 0 = normal random dice
    public static int configuredFixedValue() {
        int value = ConfigLoader.getInt("game.dice.fixed.value", 0);
        return value >= 1 && value <= 6 ? value : 0;
    }

    // for tests, null goes back to random
    public void setFixedRoll(Integer fixedRoll) {
        this.fixedRoll = fixedRoll;
    }

    public Integer getFixedRoll() {
        return fixedRoll;
    }
}
