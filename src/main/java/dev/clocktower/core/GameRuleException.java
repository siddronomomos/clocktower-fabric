package dev.clocktower.core;

/**
 * Thrown when an action breaks the rules or doesn't fit the current game state
 * (e.g. a dead player nominating). The message is written for players and the
 * Storyteller, so it can be shown in chat as-is.
 *
 * <p>Every {@link Game} method checks all its rules before changing anything, so
 * when this is thrown the game state is exactly as it was before the call.
 */
public class GameRuleException extends RuntimeException {
	public GameRuleException(String message) {
		super(message);
	}
}
