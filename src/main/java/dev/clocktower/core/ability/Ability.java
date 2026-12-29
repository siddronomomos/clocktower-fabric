package dev.clocktower.core.ability;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.RoleDefinition;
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

	/** As {@link #night(AbilityContext, List)}, for an ability whose prompt asks for a character too. */
	default AbilityResult night(AbilityContext ctx, List<Seat> targets, List<RoleDefinition> characters) {
		return night(ctx, targets);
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

	/** An execution is taking place. {@code dies}: whether the player is to die of it. */
	default void onExecution(AbilityContext ctx, Seat executed, boolean dies) {
	}

	default void onNomination(AbilityContext ctx, Nomination nomination) {
	}

	/** When night falls: the day is over, and the game still knows whether it had an execution. */
	default void onNightfall(AbilityContext ctx) {
	}

	/** When day breaks. */
	default void onDawn(AbilityContext ctx) {
	}

	/**
	 * True while good can't win though no Demon is alive, because of this ability (an Evil Twin, with both twins
	 * alive): the win isn't proposed.
	 */
	default boolean holdsGoodsWin(AbilityContext ctx) {
		return false;
	}

	/**
	 * A word or two for the Storyteller if, with this ability in play, {@code victim} wouldn't simply die of a kill
	 * the mod is about to suggest ("Soldier"); empty if it changes nothing. Asked of the working ability of every
	 * living player. The kill is suggested all the same, with the word beside it: who dies is the Storyteller's call.
	 *
	 * @param byDemon true if the Demon's ability does the killing
	 */
	default Optional<String> spares(AbilityContext ctx, Seat victim, DeathCause cause, boolean byDemon) {
		return Optional.empty();
	}

	/** Whether it {@linkplain #spares spares} even while it doesn't work (the Vizier's, by their jinxes with whoever took it). */
	default boolean sparesThoughBroken(AbilityContext ctx) {
		return false;
	}

	/** True if the mod only flags things by this ability: its steps of the night are the Storyteller's, as for one the mod doesn't know. */
	default boolean onlyFlags() {
		return false;
	}

	/**
	 * What the Storyteller might do instead of a kill this ability {@linkplain #spares spares} the player from (the
	 * Fool's "No Ability" token): offered beside the kill, and applying one drops the other.
	 */
	default Optional<Suggestion> instead(AbilityContext ctx, Seat victim) {
		return Optional.empty();
	}

	/** Whether this ability's protecting tokens keep a player from every death in the night, not only the Demon's. */
	default boolean protectsFromEveryone() {
		return false;
	}

	/**
	 * True if this ability makes its player the Demon now that {@code deadDemon} has died (a Scarlet Woman with enough
	 * players alive): then no other Minion is offered the Demon's place.
	 */
	default boolean takesOverFrom(AbilityContext ctx, Seat deadDemon) {
		return false;
	}

	/** True if the death this ability's player has just died is one they live on after (a Zombuul's first). */
	default boolean cheatsDeath(AbilityContext ctx) {
		return false;
	}

	/** Whether this ability keeps {@code sleeper} from waking tonight (an Exorcist who chose the Demon). */
	default boolean keepsAsleep(AbilityContext ctx, Seat sleeper) {
		return false;
	}

	/** The Outsiders this character adds to the setup in place of as many Townsfolk; below 0, it takes them away. */
	default int outsidersAdded() {
		return 0;
	}

	/** Builds a prompt for this ability. */
	static AbilityPrompt prompt(AbilityContext ctx, String instruction, int min, int max, boolean allowSelf, boolean livingOnly) {
		return new AbilityPrompt(ctx.role().id(), ctx.label(), instruction, min, max, allowSelf, livingOnly);
	}
}
