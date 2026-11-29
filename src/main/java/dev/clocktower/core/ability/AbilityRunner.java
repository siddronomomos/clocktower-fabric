package dev.clocktower.core.ability;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameListener;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.RuleWarning;
import dev.clocktower.core.Seat;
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
 * Helps the Storyteller run the built-in ability behaviours for one game. The
 * Storyteller makes every decision; the runner only works things out:
 *
 * <ul>
 *   <li>The Storyteller wakes a player and enters their choices
 *       ({@link #resolveNight}, or {@link #resolveDay} for day abilities). The runner
 *       returns the true information, which the Storyteller may or may not pass on,
 *       and {@link Suggestion suggestions} for any changes (tokens, deaths, ...).</li>
 *   <li>Reactions to deaths, executions, nominations and setup also only produce
 *       suggestions. Nothing changes until the Storyteller {@linkplain #apply applies} one.</li>
 *   <li>Things the rules normally forbid (a dead player acting, acting twice in a night,
 *       an unusual target) are {@link RuleWarning}s the Storyteller can override.</li>
 * </ul>
 *
 * <p>An ability doesn't work when its player is poisoned or drunk, or (for actions)
 * when the player only believes they have that character; it then suggests nothing.
 */
public final class AbilityRunner implements GameListener {
	private final Game game;
	private final Random random;
	/** While an answer is worked out ahead ({@link #previewNight}): the dice it is rolled with, not the game's own. */
	private Random previewRandom;
	private final long previewSalt = System.nanoTime();
	private final Map<RoleDefinition, Optional<Ability>> abilities = new HashMap<>();
	private final Set<String> used = new HashSet<>();
	private final Set<Integer> actedTonight = new HashSet<>();
	private final Map<Integer, Suggestion> pending = new LinkedHashMap<>();
	private final List<Suggestion> fresh = new ArrayList<>();
	private int nextSuggestionId = 1;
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

	/** What this player's ability asks for tonight, if anything (also for dead players; see the warnings). */
	public Optional<AbilityPrompt> nightPrompt(int seatId) {
		if (!game.phase().isNight()) {
			throw new GameRuleException("It is not night.");
		}
		Seat seat = game.seat(seatId);
		return actingAbility(seat).flatMap(a -> a.nightPrompt(actingContext(seat), game.phase() == Phase.FIRST_NIGHT));
	}

	/**
	 * Whether this player wakes tonight, for the night order: false (with the reason) if they are dead and their
	 * ability doesn't work dead, or their ability has nothing to do tonight (nobody was executed for an Undertaker,
	 * an ability used up, ...). Characters the mod can't run are assumed to wake if alive. Only a guide: the
	 * Storyteller can still wake anyone.
	 */
	public Wake wakeTonight(int seatId) {
		Seat seat = game.seat(seatId);
		if (!seat.hasRole() || !game.phase().isNight()) {
			return Wake.YES;
		}
		Optional<Ability> ability = actingAbility(seat);
		if (ability.isEmpty()) {
			return seat.isAlive() ? Wake.YES : new Wake(false, "dead");
		}
		AbilityContext ctx = actingContext(seat);
		boolean hasPrompt = ability.get().nightPrompt(ctx, game.phase() == Phase.FIRST_NIGHT).isPresent();
		if (!seat.isAlive() && !(ability.get().worksWhileDead() && hasPrompt)) {
			return new Wake(false, "dead");
		}
		if (!hasPrompt) {
			return new Wake(false, ctx.used() ? "used up" : "not tonight");
		}
		return Wake.YES;
	}

	/** Whether a player wakes tonight, and if not, why. */
	public record Wake(boolean wakes, String why) {
		public static final Wake YES = new Wake(true, "");
	}

	/** Why waking this player would be unusual (dead, already acted tonight), for the Storyteller. */
	public List<String> wakeWarnings(int seatId) {
		Seat seat = game.seat(seatId);
		List<String> warnings = new ArrayList<>();
		if (!seat.isAlive() && actingAbility(seat).map(a -> !a.worksWhileDead()).orElse(true)) {
			warnings.add(seat.name() + " is dead; dead players normally don't act.");
		}
		if (game.phase().isNight() && actedTonight.contains(seatId)) {
			warnings.add(seat.name() + " has already acted tonight.");
		}
		return warnings;
	}

	public AbilityResult resolveNight(int seatId, List<Integer> targetSeatIds) {
		return resolveNight(seatId, targetSeatIds, false);
	}

	/**
	 * The true answer of an ability that asks the player for no choice, worked out ahead for the Storyteller, so that
	 * it is there when they come to that player. Nothing is recorded: the player hasn't acted until they are told
	 * ({@link #markActed}). It rolls dice of its own, the same every time for a seat and a night, so asking again
	 * changes nothing (the Storyteller rolls afresh with {@link #resolveNight}). Empty if the ability asks for a
	 * choice, or isn't the mod's to run.
	 */
	public Optional<AbilityResult> previewNight(int seatId) {
		Seat seat = game.seat(seatId);
		Optional<AbilityPrompt> prompt = nightPrompt(seatId);
		if (prompt.isEmpty() || prompt.get().maxTargets() > 0) {
			return Optional.empty();
		}
		previewRandom = new Random(previewSalt + 31L * game.night() + 7919L * seatId);
		try {
			return Optional.of(actingAbility(seat).orElseThrow().night(actingContext(seat), List.of()));
		} finally {
			previewRandom = null;
		}
	}

	/** The Storyteller has dealt with this player tonight: told them their answer, or run their ability by hand. */
	public void markActed(int seatId) {
		if (game.phase().isNight()) {
			actedTonight.add(seatId);
		}
	}

	/** Works out a player's night action with the players they chose. */
	public AbilityResult resolveNight(int seatId, List<Integer> targetSeatIds, boolean override) {
		Seat seat = game.seat(seatId);
		AbilityPrompt prompt = nightPrompt(seatId).orElseThrow(() -> new GameRuleException(
			seat.name() + " has nothing for the mod to work out tonight. Wake them and tell them what you like."));
		List<Seat> targets = checkTargets(seat, prompt, targetSeatIds, wakeWarnings(seatId), override);
		AbilityResult result = collect(() -> actingAbility(seat).orElseThrow().night(actingContext(seat), targets));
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

	public AbilityResult resolveDay(int seatId, List<Integer> targetSeatIds) {
		return resolveDay(seatId, targetSeatIds, false);
	}

	/** Works out a day ability the player has announced, with the players they chose. */
	public AbilityResult resolveDay(int seatId, List<Integer> targetSeatIds, boolean override) {
		Seat seat = game.seat(seatId);
		AbilityPrompt prompt = dayPrompt(seatId).orElseThrow(() -> new GameRuleException(
			seat.name() + " has no day ability for the mod to work out (they may be bluffing)."));
		List<String> warnings = new ArrayList<>();
		if (!seat.isAlive()) {
			warnings.add(seat.name() + " is dead; dead players normally can't use abilities.");
		}
		List<Seat> targets = checkTargets(seat, prompt, targetSeatIds, warnings, override);
		AbilityResult result = collect(() -> actingAbility(seat).orElseThrow().day(actingContext(seat), targets));
		game.tellStoryteller(result.storytellerNote());
		return result;
	}

	private Optional<Ability> actingAbility(Seat seat) {
		return seat.hasRole() ? abilityOf(seat.shownRole()) : Optional.empty();
	}

	private AbilityContext actingContext(Seat seat) {
		boolean misled = !seat.shownRole().id().equals(seat.trueRole().id());
		return new AbilityContext(game, seat, seat.shownRole(), misled || game.abilityIsBroken(seat.id()), this);
	}

	private List<Seat> checkTargets(Seat actor, AbilityPrompt prompt, List<Integer> targetSeatIds,
	                                List<String> warnings, boolean override) {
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
		List<String> all = new ArrayList<>(warnings);
		List<Seat> targets = new ArrayList<>(ids.size());
		for (int id : ids) {
			Seat target = game.seat(id);
			if (!prompt.allowSelf() && target.id() == actor.id()) {
				all.add(prompt.label() + " normally can't choose themselves.");
			}
			if (prompt.livingOnly() && !target.isAlive()) {
				all.add(prompt.label() + " normally must choose a living player; " + target.name() + " is dead.");
			}
			targets.add(target);
		}
		RuleWarning.check(all, override);
		return targets;
	}

	/** Runs an ability and attaches the suggestions it made. */
	private AbilityResult collect(java.util.function.Supplier<AbilityResult> run) {
		int before = nextSuggestionId;
		AbilityResult result = run.get();
		List<Suggestion> made = pending.values().stream().filter(s -> s.id() >= before).toList();
		return result.withSuggestions(made);
	}

	// ------------------------------------------------------- suggestions

	Suggestion suggest(String text, Suggestion.Effect effect) {
		Suggestion suggestion = new Suggestion(nextSuggestionId++, text, effect);
		pending.put(suggestion.id(), suggestion);
		fresh.add(suggestion);
		return suggestion;
	}

	/** Suggestions still waiting for the Storyteller, oldest first. */
	public List<Suggestion> pendingSuggestions() {
		return List.copyOf(pending.values());
	}

	/** Suggestions made since the last call (so the Storyteller can be shown them once). */
	public List<Suggestion> drainNewSuggestions() {
		List<Suggestion> out = fresh.stream().filter(s -> pending.containsKey(s.id())).toList();
		fresh.clear();
		return out;
	}

	public void dismiss(int suggestionId) {
		if (pending.remove(suggestionId) == null) {
			throw new GameRuleException("There is no waiting suggestion " + suggestionId + ".");
		}
	}

	/** The Storyteller applies a suggestion. */
	public void apply(int suggestionId) {
		Suggestion suggestion = pending.get(suggestionId);
		if (suggestion == null) {
			throw new GameRuleException("There is no waiting suggestion " + suggestionId + ".");
		}
		switch (suggestion.effect()) {
			case Suggestion.PlaceToken t -> {
				ReminderToken token = game.placeReminder(t.sourceRoleId(), t.label(), t.seatId(), t.tokenEffect());
				if (t.expiry() != AbilityContext.Expiry.NEVER) {
					tokenExpiry.put(token.id(), t.expiry());
				}
				tokenOwner.put(token.id(), t.ownerSeatId());
			}
			case Suggestion.RemoveTokens r -> r.tokenIds().forEach(this::removeTokenIfPresent);
			case Suggestion.Kill k -> {
				if (!game.seat(k.seatId()).isAlive()) {
					pending.remove(suggestionId);
					throw new GameRuleException(game.seat(k.seatId()).name() + " is already dead.");
				}
				game.kill(k.seatId(), k.cause());
			}
			case Suggestion.RemoveGhostVote g -> game.removeGhostVote(g.seatId());
			case Suggestion.ChangeCharacter c -> {
				// The grimoire changes; the player isn't told until the Storyteller shows them who they are now.
				game.changeCharacter(c.seatId(), c.role(), false);
				boolean demonAlive = game.seats().stream().anyMatch(s -> s.isAlive() && s.trueRole().type() == CharacterType.DEMON);
				if (c.replacesDeadDemon() && demonAlive && game.pendingWin().map(w -> w.reason().equals("The Demon is dead.")).orElse(false)) {
					game.dismissWin();
				}
			}
			case Suggestion.DeclareWin w -> game.declareWinner(w.team(), w.reason());
		}
		pending.remove(suggestionId);
	}

	// --------------------------------------------------------- reactions

	@Override
	public void onPhaseChange(Game g, Phase newPhase) {
		actedTonight.clear();
		switch (newPhase) {
			case FIRST_NIGHT -> forEachTrueAbility((ability, ctx) -> ability.onGameStart(ctx));
			case DAY -> suggestExpiry(AbilityContext.Expiry.DAWN, "It's dawn: remove the tokens that last one night");
			case NIGHT -> suggestExpiry(AbilityContext.Expiry.DUSK, "It's dusk: remove the tokens that last until dusk");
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
		return previewRandom != null ? previewRandom : random;
	}

	boolean isUsed(Seat seat, RoleDefinition role) {
		return used.contains(seat.id() + ":" + role.id());
	}

	void markUsed(Seat seat, RoleDefinition role) {
		used.add(seat.id() + ":" + role.id());
	}

	/** Suggests removing every token an ability of this seat placed (e.g. when a poisoner dies). */
	void suggestRemovingTokensPlacedBy(Seat owner, String why) {
		List<Integer> ids = tokenOwner.entrySet().stream()
			.filter(e -> e.getValue() == owner.id() && tokenPresent(e.getKey())).map(Map.Entry::getKey).toList();
		if (!ids.isEmpty()) {
			suggest(why + ": remove " + describe(ids), new Suggestion.RemoveTokens(ids));
		}
	}

	/** True if this player's ability was worked out with the mod tonight (they woke for it). */
	public boolean actedTonight(int seatId) {
		return actedTonight.contains(seatId);
	}

	Optional<Seat> executedToday() {
		if (executedSeatId == null || executedOnDay != game.day()) {
			return Optional.empty();
		}
		return game.findSeat(executedSeatId);
	}

	private void suggestExpiry(AbilityContext.Expiry expiry, String why) {
		List<Integer> ids = tokenExpiry.entrySet().stream()
			.filter(e -> e.getValue() == expiry && tokenPresent(e.getKey())).map(Map.Entry::getKey).toList();
		ids.forEach(tokenExpiry::remove);
		if (!ids.isEmpty()) {
			suggest(why + ": " + describe(ids), new Suggestion.RemoveTokens(ids));
		}
	}

	private String describe(List<Integer> tokenIds) {
		return String.join(", ", game.reminders().stream().filter(t -> tokenIds.contains(t.id()))
			.map(t -> "\"" + t.label() + "\" on " + game.seat(t.seatId()).name()).toList());
	}

	private boolean tokenPresent(int tokenId) {
		return game.reminders().stream().anyMatch(t -> t.id() == tokenId);
	}

	private void removeTokenIfPresent(int tokenId) {
		tokenExpiry.remove(tokenId);
		tokenOwner.remove(tokenId);
		if (tokenPresent(tokenId)) {
			game.removeReminder(tokenId);
		}
	}
}
