package dev.clocktower.core;

/**
 * How an execution ended for the player executed.
 *
 * @param seat    the player executed
 * @param outcome what it did to them
 */
public record ExecutionResult(Seat seat, Outcome outcome) {
	public enum Outcome {
		/** They were alive, and died of it. */
		DIED,
		/** They were alive, and live on. */
		SPARED,
		/** They were dead before it, as the grimoire has them, and stay so. */
		ALREADY_DEAD
	}

	/** Whether they died of it. */
	public boolean died() {
		return outcome == Outcome.DIED;
	}
}
