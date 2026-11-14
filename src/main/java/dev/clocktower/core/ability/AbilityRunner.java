package dev.clocktower.core.ability;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameListener;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.TokenEffect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Runs the built-in ability behaviours for one game.
 *
 * <ul>
 *   <li>The Storyteller asks for a player's {@link #nightPrompt}/{@link #dayPrompt},
 *       has them choose, then calls {@link #resolveNight}/{@link #useDayAbility}.
 *       Effects (poison, protection, kills) are applied by the runner; information is
 *       only <em>suggested</em>, and the Storyteller decides what the player is shown.</li>
 *   <li>Reactions (to deaths, executions, nominations and setup) run on their own,
 *       because the runner is a {@link GameListener} of the game.</li>
 * </ul>
 *
 * <p>An ability doesn't work when its player is poisoned or drunk, or (for actions)
 * when the player only believes they have that character.
 */
public final class AbilityRunner implements GameListener {
	private final Game game;
	private final Random random;
	private final Map<RoleDefinition, Optional<Ability>> abilities = new HashMap<>();
	private final Set<String> used = new HashSet<>();
	private final Set<Integer> actedTonight = new HashSet<>();
	private final Map<Integer, AbilityContext.Expiry> tokenExpiry = new LinkedHashMap<>();
	private final Map<Integer, Integer> tokenOwner = new HashMap<>();
	private Integer executedSeatId;
	private int executedOnDay = -1;

	/** Creates a runner and attaches it to the game. Call before {@link Game#start()}. */
	public AbilityRunner(Game game, Random random) {
		this.game = Objects.requireNonNull(game, "game");
		this.random = Objects.requireNonNull(random, "random");
		game.addListener(this);
	}

	/** The behaviour of a character, if it has one the runner can run. */
	public Optional<Ability> abilityOf(RoleDefinition role) {
		return abilities.computeIfAbsent(role, r -> r.behaviour() == null ? Optional.empty() : Optional.of(Abilities.create(r.behaviour())));
	}

	// ----------------------------------------------------------- actions

	/** What this player's ability asks for tonight, if anything. */
	public Optional<AbilityPrompt> nightPrompt(int seatId) {
		if (!game.phase().isNight()) {
			throw new GameRuleException("It is not night.");
		}
		Seat seat = game.seat(seatId);
		if (actedTonight.contains(seatId)) {
			return Optional.empty();
		}
		return actingAbility(seat).flatMap(a -> a.nightPrompt(actingContext(seat), game.phase() == Phase.FIRST_NIGHT));
	}

	/** Resolves a player's night action with the players they chose. Each player acts at most once a night. */
	public AbilityResult resolveNight(int seatId, List<Integer> targetSeatIds) {
		Seat seat = game.seat(seatId);
		if (game.phase().isNight() && actedTonight.contains(seatId)) {
			throw new GameRuleException(seat.name() + " has already acted tonight.");
		}
		AbilityPrompt prompt = nightPrompt(seatId).orElseThrow(() -> new GameRuleException(
			seat.name() + " has nothing to do tonight."));
		List<Seat> targets = checkTargets(seat, prompt, targetSeatIds);
		AbilityResult result = actingAbility(seat).orElseThrow().night(actingContext(seat), targets);
		actedTonight.add(seatId);
		game.tellStoryteller(result.storytellerNote());
		return result;
	}

	/** What this player's ability lets them do during the day, if anything. */
	public Optional<AbilityPrompt> dayPrompt(int seatId) {
		if (game.phase() != Phase.DAY) {
			throw new GameRuleException("That can only be done during the day.");
		}
		Seat seat = game.seat(seatId);
		return actingAbility(seat).flatMap(a -> a.dayPrompt(actingContext(seat)));
	}

	/** A player uses their day ability on the players they chose. */
	public AbilityResult useDayAbility(int seatId, List<Integer> targetSeatIds) {
		Seat seat = game.seat(seatId);
		AbilityPrompt prompt = dayPrompt(seatId).orElseThrow(() -> new GameRuleException(
			seat.name() + " has no day ability to use now."));
		List<Seat> targets = checkTargets(seat, prompt, targetSeatIds);
		AbilityResult result = actingAbility(seat).orElseThrow().day(actingContext(seat), targets);
		game.tellStoryteller(result.storytellerNote());
		return result;
	}

	private Optional<Ability> actingAbility(Seat seat) {
		if (!seat.hasRole()) {
			return Optional.empty();
		}
		return abilityOf(seat.shownRole()).filter(a -> seat.isAlive() || a.worksWhileDead());
	}

	private AbilityContext actingContext(Seat seat) {
		boolean misled = !seat.shownRole().id().equals(seat.trueRole().id());
		return new AbilityContext(game, seat, seat.shownRole(), misled || game.abilityIsBroken(seat.id()), this);
	}

	private List<Seat> checkTargets(Seat actor, AbilityPrompt prompt, List<Integer> targetSeatIds) {
		List<Integer> ids = targetSeatIds == null ? List.of() : targetSeatIds;
		if (ids.size() < prompt.minTargets() || ids.size() > prompt.maxTargets()) {
			String wanted = prompt.minTargets() == prompt.maxTargets()
				? String.valueOf(prompt.minTargets())
				: prompt.minTargets() + " to " + prompt.maxTargets();
			throw new GameRuleException(prompt.label() + " must choose " + wanted + " player"
				+ (prompt.maxTargets() == 1 ? "" : "s") + ", not " + ids.size() + ".");
		}
		if (new HashSet<>(ids).size() != ids.size()) {
			throw new GameRuleException("The same player can't be chosen twice.");
		}
		List<Seat> targets = new ArrayList<>(ids.size());
		for (int id : ids) {
			Seat target = game.seat(id);
			if (!prompt.allowSelf() && target.id() == actor.id()) {
				throw new GameRuleException(prompt.label() + " can't choose themselves.");
			}
			if (prompt.livingOnly() && !target.isAlive()) {
				throw new GameRuleException(prompt.label() + " must choose a living player; " + target.name() + " is dead.");
			}
			targets.add(target);
		}
		return targets;
	}

	// --------------------------------------------------------- reactions

	@Override
	public void onPhaseChange(Game g, Phase newPhase) {
		actedTonight.clear();
		switch (newPhase) {
			case FIRST_NIGHT -> forEachTrueAbility((ability, ctx) -> ability.onGameStart(ctx));
			case DAY -> expireTokens(AbilityContext.Expiry.DAWN);
			case NIGHT -> expireTokens(AbilityContext.Expiry.DUSK);
			default -> {
			}
		}
	}

	@Override
	public void onDeath(Game g, Seat dead, DeathCause cause) {
		forEachTrueAbility((ability, ctx) -> ability.onDeath(ctx, dead, cause));
	}

	@Override
	public void onExecution(Game g, Seat executed) {
		executedSeatId = executed.id();
		executedOnDay = game.day();
		forEachTrueAbility((ability, ctx) -> ability.onExecution(ctx, executed));
	}

	@Override
	public void onNomination(Game g, Nomination nomination) {
		forEachTrueAbility((ability, ctx) -> ability.onNomination(ctx, nomination));
	}

	@Override
	public Distribution adjustDistribution(Game g, Distribution expected) {
		Distribution result = expected;
		for (Seat seat : game.seats()) {
			if (seat.hasRole()) {
				Optional<Ability> ability = abilityOf(seat.trueRole());
				if (ability.isPresent()) {
					result = ability.get().adjustDistribution(result);
				}
			}
		}
		return result;
	}

	private void forEachTrueAbility(BiConsumer<Ability, AbilityContext> call) {
		for (Seat seat : List.copyOf(game.seats())) {
			if (!seat.hasRole() || game.phase() == Phase.ENDED) {
				continue;
			}
			RoleDefinition role = seat.trueRole();
			abilityOf(role).ifPresent(ability -> call.accept(ability,
				new AbilityContext(game, seat, role, game.abilityIsBroken(seat.id()), this)));
		}
	}

	// ------------------------------------------------------------- state

	Random random() {
		return random;
	}

	boolean isUsed(Seat seat, RoleDefinition role) {
		return used.contains(seat.id() + ":" + role.id());
	}

	void markUsed(Seat seat, RoleDefinition role) {
		used.add(seat.id() + ":" + role.id());
	}

	ReminderToken placeToken(AbilityContext ctx, String label, Seat target, TokenEffect effect, AbilityContext.Expiry expiry) {
		ReminderToken token = game.placeReminder(ctx.role().id(), label, target.id(), effect);
		if (expiry != AbilityContext.Expiry.NEVER) {
			tokenExpiry.put(token.id(), expiry);
		}
		tokenOwner.put(token.id(), ctx.owner().id());
		return token;
	}

	/** Removes every token an ability of this seat placed (e.g. when a poisoner dies). */
	void removeTokensPlacedBy(Seat owner) {
		List<Integer> ids = tokenOwner.entrySet().stream()
			.filter(e -> e.getValue() == owner.id()).map(Map.Entry::getKey).toList();
		ids.forEach(this::removeToken);
	}

	Optional<Seat> executedToday() {
		if (executedSeatId == null || executedOnDay != game.day()) {
			return Optional.empty();
		}
		return game.findSeat(executedSeatId);
	}

	private void expireTokens(AbilityContext.Expiry expiry) {
		List<Integer> ids = tokenExpiry.entrySet().stream()
			.filter(e -> e.getValue() == expiry).map(Map.Entry::getKey).toList();
		ids.forEach(this::removeToken);
	}

	private void removeToken(int tokenId) {
		tokenExpiry.remove(tokenId);
		tokenOwner.remove(tokenId);
		// The Storyteller may already have removed it by hand.
		if (game.reminders().stream().anyMatch(t -> t.id() == tokenId)) {
			game.removeReminder(tokenId);
		}
	}
}
