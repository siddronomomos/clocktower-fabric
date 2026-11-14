package dev.clocktower.core.ability;

import dev.clocktower.core.Game;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.TokenEffect;
import java.util.Optional;
import java.util.Random;

/**
 * Everything an ability needs while it runs.
 *
 * @param game   the game
 * @param owner  the seat whose ability this is
 * @param role   the character providing the ability
 * @param broken true if the ability must have no effect (poisoned, drunk, or the player only believes
 *               they have this character)
 * @param runner the runner, for per-game ability state
 */
public record AbilityContext(Game game, Seat owner, RoleDefinition role, boolean broken, AbilityRunner runner) {
	public String label() {
		return role.name() + " (" + owner.name() + ")";
	}

	public Random random() {
		return runner.random();
	}

	public boolean used() {
		return runner.isUsed(owner, role);
	}

	public void markUsed() {
		runner.markUsed(owner, role);
	}

	/** Places a token from this ability that the runner removes automatically. */
	public ReminderToken placeToken(String label, Seat target, TokenEffect effect, Expiry expiry) {
		return runner.placeToken(this, label, target, effect, expiry);
	}

	public Optional<Seat> executedToday() {
		return runner.executedToday();
	}

	/** An information result: the true answer, flagged if the ability isn't working. */
	public AbilityResult info(String trueAnswer) {
		String note = label() + (broken
			? ": ability not working (poisoned, drunk or misled). True answer: " + trueAnswer + " You may show something else."
			: ": " + trueAnswer);
		return new AbilityResult(!broken, note, trueAnswer);
	}

	/** An effect result. When broken, nothing happened. */
	public AbilityResult effect(String whatHappened) {
		String note = label() + (broken
			? ": ability not working (poisoned, drunk or misled), so nothing happens."
			: ": " + whatHappened);
		return new AbilityResult(!broken, note, null);
	}

	/** When a token placed by an ability is removed automatically. */
	public enum Expiry {
		/** At the next dawn (e.g. protection for one night). */
		DAWN,
		/** At the next dusk (e.g. poison for tonight and tomorrow). */
		DUSK,
		/** Never; the Storyteller removes it. */
		NEVER
	}
}
