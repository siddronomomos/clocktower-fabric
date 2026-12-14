package dev.clocktower.core;

/**
 * Hook for character abilities that react to game events. Listeners run before
 * the engine checks for a winner, and the check asks them two things: whether a
 * dead player only looks dead, and whether the game plays on without a Demon.
 * The mod's abilities never change the game from a hook: they suggest, and the
 * Storyteller applies.
 *
 * <p>If a listener throws, the engine reports the error to the Storyteller and
 * carries on; one broken ability can't crash the server or stop the game.
 */
public interface GameListener {
	default void onDeath(Game game, Seat seat, DeathCause cause) {
	}

	default void onExecution(Game game, Seat seat) {
	}

	/** An execution is taking place. {@code dies}: whether the player is to die of it (they may be dead already). */
	default void onExecution(Game game, Seat seat, boolean dies) {
		onExecution(game, seat);
	}

	/**
	 * True for a player who is dead to everyone's eyes but alive (a Zombuul after its first death): they count as
	 * alive when the game looks for a living Demon, and for how many players are left.
	 */
	default boolean onlyLooksDead(Game game, Seat seat) {
		return false;
	}

	/** True while the game goes on though no Demon is alive (a Mastermind's extra day): good's win isn't proposed. */
	default boolean playsOnWithoutDemon(Game game) {
		return false;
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
