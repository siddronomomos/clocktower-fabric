package dev.clocktower.core.ability;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Seat;
import java.util.List;
import java.util.Optional;

/**
 * One built-in ability behaviour. Every method has a do-nothing default, so a
 * behaviour only implements the parts it uses.
 *
 * <p>Actions (night and day) run for the character the player <em>believes</em>
 * they have; reactions (deaths, nominations, setup) run for their <em>true</em>
 * character. Either way {@link AbilityContext#broken()} says whether the
 * ability must have no effect.
 */
public interface Ability {
	/** The night prompt, if this ability acts tonight and can still be used. */
	default Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
		return Optional.empty();
	}

	/** Resolves the night action with the chosen players (already checked against the prompt). */
	default AbilityResult night(AbilityContext ctx, List<Seat> targets) {
		throw new GameRuleException(ctx.label() + " has no night action.");
	}

	/** The day prompt, if this ability can be used now. */
	default Optional<AbilityPrompt> dayPrompt(AbilityContext ctx) {
		return Optional.empty();
	}

	default AbilityResult day(AbilityContext ctx, List<Seat> targets) {
		throw new GameRuleException(ctx.label() + " has no day action.");
	}

	/** Whether a dead player can still use this ability's actions. */
	default boolean worksWhileDead() {
		return false;
	}

	/** When the first night begins. */
	default void onGameStart(AbilityContext ctx) {
	}

	default void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
	}

	default void onExecution(AbilityContext ctx, Seat executed) {
	}

	default void onNomination(AbilityContext ctx, Nomination nomination) {
	}

	/** Changes the expected character counts when this character is in play. */
	default Distribution adjustDistribution(Distribution expected) {
		return expected;
	}

	/** Builds a prompt for this ability. */
	static AbilityPrompt prompt(AbilityContext ctx, String instruction, int min, int max, boolean allowSelf, boolean livingOnly) {
		return new AbilityPrompt(ctx.role().id(), ctx.label(), instruction, min, max, allowSelf, livingOnly);
	}
}
