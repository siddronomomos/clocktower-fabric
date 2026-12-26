package dev.clocktower.core;

/**
 * How much of the end of the game the town has seen, from nothing to all of it. The Storyteller knows how the game
 * ended at once; the town learns each part of it as it is shown to them ({@link Game#townHasSeen}).
 */
public enum EndingSeen {
	/** The game goes on, as far as the town knows. */
	NOTHING,
	/** The game is over. */
	BEGUN,
	/** And who won it. */
	WINNER
}
