package dev.clocktower.core;

import java.util.List;

/** What moving on a phase did ({@link Game#advancePhase}). */
public sealed interface PhaseChange {
	/**
	 * Dawn. {@code died}: who the town is told died in the night, in the order they died. {@code returned}: who it is
	 * told came back to life, in seating order.
	 */
	record Dawn(List<Seat> died, List<Seat> returned) implements PhaseChange {
	}

	/**
	 * Dusk. {@code executed}: the execution it carried out, null when it executed nobody. {@code nightFell}: false
	 * when it stays day, because a win waits for the Storyteller or the game is over.
	 */
	record Dusk(ExecutionResult executed, boolean nightFell) implements PhaseChange {
	}
}
