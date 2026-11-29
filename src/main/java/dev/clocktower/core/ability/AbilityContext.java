package dev.clocktower.core.ability;

import java.util.List;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.TokenEffect;
import java.util.Optional;
import java.util.Random;

/**
 * Everything an ability needs while it runs. Abilities never change the game
 * directly: they {@linkplain #suggest suggest} changes, which the Storyteller
 * applies or not.
 *
 * @param game   the game
 * @param owner  the seat whose ability this is
 * @param role   the character providing the ability
 * @param broken true if the ability doesn't work (poisoned, drunk, or the player only believes
 *               they have this character); abilities make no suggestions then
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

	public Optional<Seat> executedToday() {
		return runner.executedToday();
	}

	/** Suggests a change for the Storyteller to apply. */
	public Suggestion suggest(String text, Suggestion.Effect effect) {
		return runner.suggest(text, effect);
	}

	public Suggestion suggestToken(String label, Seat target, TokenEffect effect, Expiry expiry) {
		String until = switch (expiry) {
			case DAWN -> " (until dawn)";
			case DUSK -> " (until dusk)";
			case NEVER -> "";
		};
		return suggest("Place \"" + label + "\" on " + target.name() + until,
			new Suggestion.PlaceToken(role.id(), label, target.id(), effect, expiry, owner.id()));
	}

	public Suggestion suggestKill(Seat target, DeathCause cause, String why) {
		return suggest("Kill " + target.name() + (why == null || why.isBlank() ? "" : " (" + why + ")"),
			new Suggestion.Kill(target.id(), cause));
	}

	/** An information result: the true answer, flagged if the ability isn't working. */
	public AbilityResult info(String trueAnswer) {
		String note = label() + (broken
			? ": ability not working (poisoned, drunk or misled). True answer: " + trueAnswer + " Tell them whatever you choose."
			: ": true answer: " + trueAnswer);
		return new AbilityResult(!broken, note, trueAnswer);
	}

	/** As {@link #info(String)}, with the answer as it goes on a night card: a number, yes or no, players, characters. */
	public AbilityResult info(String trueAnswer, AbilityResult.Part... answer) {
		return info(trueAnswer).withAnswer(List.of(answer));
	}

	/** An effect result. When broken, nothing is suggested. */
	public AbilityResult effect(String whatItWouldDo) {
		String note = label() + (broken
			? ": ability not working (poisoned, drunk or misled), so it has no effect."
			: ": " + whatItWouldDo);
		return new AbilityResult(!broken, note, null);
	}

	/** When a token placed by an ability should come off again (suggested to the Storyteller). */
	public enum Expiry {
		/** At the next dawn (e.g. protection for one night). */
		DAWN,
		/** At the next dusk (e.g. poison for tonight and tomorrow). */
		DUSK,
		/** Never; the Storyteller removes it. */
		NEVER
	}
}
