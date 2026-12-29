package dev.clocktower.core;

/**
 * Hook for character abilities that react to game events. Listeners run before
 * the engine checks for a winner, and the check asks them one thing: whether the
 * game plays on without a Demon. The mod's abilities never change the game from
 * a hook: they suggest, and the Storyteller applies.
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
	 * True while the game goes on though no Demon is alive (an ability's extra day, or an ability that holds good's
	 * win): good's win isn't proposed.
	 */
	default boolean playsOnWithoutDemon(Game game) {
		return false;
	}

	/**
	 * True while the day goes on though its execution has just taken place: something is still to come of it before night
	 * falls (a Boomdandy's explosion).
	 */
	default boolean dayGoesOn(Game game) {
		return false;
	}

	/** Players point at players, and this has just become of it. */
	default void onPointed(Game game, Pointing pointing, Pointing.Moment moment) {
	}

	/** Whoever this token lies beside is the Demon now (Lil' Monsta's babysitter). */
	default void onDemonMarked(Game game, ReminderToken token) {
	}

	/** That token has been taken off again, and lies beside nobody. */
	default void onDemonUnmarked(Game game, ReminderToken token) {
	}

	/** True on a day the game is played on for though the Demon is dead (the Mastermind's): two left alive don't end it. */
	default boolean isAnExtraDay(Game game) {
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
