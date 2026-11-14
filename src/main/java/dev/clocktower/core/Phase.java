package dev.clocktower.core;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * The phases of a game. The first night is separate from later nights because
 * different abilities wake on it (and some, like demon kills, normally don't).
 *
 * <p>Pure Java on purpose: nothing in {@code dev.clocktower.core} may import
 * Minecraft classes, so the engine can be tested without starting the game.
 */
public enum Phase {
	SETUP,
	FIRST_NIGHT,
	DAY,
	NIGHT,
	ENDED;

	/** The phase that normally follows this one. A finished game stays finished. */
	public Phase next() {
		return switch (this) {
			case SETUP -> FIRST_NIGHT;
			case FIRST_NIGHT, NIGHT -> DAY;
			case DAY -> NIGHT;
			case ENDED -> ENDED;
		};
	}

	public boolean isNight() {
		return this == FIRST_NIGHT || this == NIGHT;
	}

	public static String describeCycle() {
		return Arrays.stream(values()).map(Enum::name).collect(Collectors.joining(" > "));
	}
}
