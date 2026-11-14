package dev.clocktower.core;

/**
 * Hook for character abilities that react to game events (milestone 4 builds on
 * this). Listeners run before the engine checks for a winner, so an ability
 * that, for example, passes on the Demon role can act before the game ends.
 *
 * <p>If a listener throws, the engine reports the error to the Storyteller and
 * carries on; one broken ability can't crash the server or stop the game.
 */
public interface GameListener {
	default void onDeath(Game game, Seat seat, DeathCause cause) {
	}

	default void onExecution(Game game, Seat seat) {
	}

	default void onNomination(Game game, Nomination nomination) {
	}

	default void onPhaseChange(Game game, Phase newPhase) {
	}

	/**
	 * Lets setup-changing characters adjust the expected character counts that
	 * {@link Game#start()} checks against (e.g. a character that adds Outsiders).
	 */
	default Distribution adjustDistribution(Game game, Distribution expected) {
		return expected;
	}
}
