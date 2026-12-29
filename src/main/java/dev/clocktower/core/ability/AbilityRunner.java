package dev.clocktower.core.ability;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.ExecutionResult;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameListener;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Pointing;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.RuleWarning;
import dev.clocktower.core.Seat;
import dev.clocktower.core.SpecialFeature;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.stream.Stream;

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
	/** The abilities used tonight, by seat and character, and how it stands with each. */
	private final Map<String, Acted> actedTonight = new HashMap<>();
	private final Map<Integer, Suggestion> pending = new LinkedHashMap<>();
	private final List<Suggestion> fresh = new ArrayList<>();
	private int nextSuggestionId = 1;
	private final Map<Integer, AbilityContext.Expiry> tokenExpiry = new LinkedHashMap<>();
	private final Map<Integer, Integer> tokenOwner = new HashMap<>();
	/** The night each token an ability put down was suggested in, or the last one before that day. */
	private final Map<Integer, Integer> tokenNight = new HashMap<>();
	/** Suggestions that are alternatives to one another: applying one drops the rest. */
	private final Map<Integer, Set<Integer>> alternatives = new HashMap<>();
	/** The seats each player chose with their ability, by night (none: they chose nobody). */
	private final Map<String, NavigableMap<Integer, List<Integer>>> choices = new HashMap<>();
	/** Who died during the day that is on, or has just ended (not in the night), with the type of their character. */
	private final Map<Integer, CharacterType> diedToday = new LinkedHashMap<>();
	/** How often each seat has died. */
	private final Map<Integer, Integer> deaths = new HashMap<>();
	/** Numbers abilities keep for later (the night a dead player's ability acts on). */
	private final Map<String, Integer> numbers = new HashMap<>();
	/** The night each suggestion was made in, or the last one before that day. */
	private final Map<Integer, Integer> madeInNight = new HashMap<>();
	/** The day each suggestion was made on, and for a token that lasts until a day's dusk, that day. */
	private final Map<Integer, Integer> madeOnDay = new HashMap<>();
	private final Map<Integer, Integer> tokenDuskDay = new HashMap<>();
	/** The day the game is played on to though the Demon is dead (the Mastermind's), and whose doing it is; -1: none. */
	private int extraDay = -1;
	private int extraDayOwner = -1;
	/** True while the Demon's own kill is being applied. */
	private boolean demonKilling;
	/** Seats that took over from a Demon who died in the night, and that night's number: they don't act until the next. */
	private final Map<Integer, Integer> becameDemonOn = new HashMap<>();
	/** Seats abilities keep for later (the No Dashii's poisoned neighbours). */
	private final Map<String, List<Integer>> seatLists = new HashMap<>();
	private Integer executedSeatId;
	private int executedOnDay = -1;
	private final BlastAndPointing blastAndPointing;
	/** Whom an execution killed during the day that is on, or has just ended; null: nobody. */
	private Integer diedByExecutionSeatId;

	/**
	 * How it stands with an ability used tonight.
	 *
	 * @param told      whether its player has been told the answer, or something else instead
	 * @param suggested what it suggested when it was last worked out
	 * @param uses      whether it is once per game: used up when its player is told, or the night is over
	 */
	private record Acted(boolean told, List<Suggestion> suggested, boolean uses) {
	}

	/** Creates a runner and attaches it to the game. Call before {@link Game#start()}. */
	public AbilityRunner(Game game, Random random) {
		this.game = Objects.requireNonNull(game, "game");
		this.random = Objects.requireNonNull(random, "random");
		this.blastAndPointing = new BlastAndPointing(game, this);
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
	 * ability doesn't work dead, or their ability has nothing to do tonight (an Undertaker when nobody died by
	 * execution, an ability used up, ...). Characters the mod can't run are assumed to wake if alive. Only a guide:
	 * the Storyteller can still wake anyone.
	 */
	public Wake wakeTonight(int seatId) {
		Seat seat = game.seat(seatId);
		if (!seat.hasRole() || !game.phase().isNight()) {
			return Wake.YES;
		}
		Optional<Ability> ability = actingAbility(seat).filter(does -> !does.onlyFlags());
		if (ability.isEmpty() && seat.isAlive()) {
			// (The Wraith opens its eyes itself, when it likes.)
			return seat.shownRole().has(SpecialFeature.Kind.OPEN_EYES) ? new Wake(false, "on their own") : Wake.YES;
		}
		if (ability.isEmpty()) {
			return new Wake(false, "dead");
		}
		Optional<String> keptAsleep = keptAsleepBy(seat);
		if (keptAsleep.isPresent()) {
			return new Wake(false, keptAsleep.get());
		}
		AbilityContext ctx = actingContext(seat);
		boolean hasPrompt = ability.get().nightPrompt(ctx, game.phase() == Phase.FIRST_NIGHT).isPresent();
		if (!game.reallyAlive(seat) && !(ability.get().worksWhileDead() && hasPrompt)) {
			return new Wake(false, "dead");
		}
		if (!hasPrompt) {
			return new Wake(false, ctx.used() ? "used up" : "not tonight");
		}
		return Wake.YES;
	}

	/**
	 * Whether a step of tonight's order wakes its player (see {@link #wakeTonight(int)}), or for Minion and Demon info
	 * anyone; any other step with no player always does.
	 */
	public Wake wakeTonight(NightStep step) {
		if (step.seatId() >= 0) {
			return wakeTonight(step.seatId());
		}
		boolean isEvilInfo = step.kind() == NightStep.Kind.MINION_INFO || step.kind() == NightStep.Kind.DEMON_INFO;
		return isEvilInfo && game.evilInfo().isEmpty(step.kind()) ? new Wake(false, "nobody to tell") : Wake.YES;
	}

	/** Whether a player wakes tonight, and if not, why. */
	public record Wake(boolean wakes, String why) {
		public static final Wake YES = new Wake(true, "");
	}

	/**
	 * Why waking this player would be unusual (dead, already acted tonight), for the Storyteller. A choice is still
	 * theirs to make until they are told the answer, or something it suggested has been applied or dismissed.
	 */
	public List<String> wakeWarnings(int seatId) {
		Seat seat = game.seat(seatId);
		List<String> warnings = new ArrayList<>();
		if (!game.reallyAlive(seat) && actingAbility(seat).map(a -> !a.worksWhileDead()).orElse(true)) {
			warnings.add(seat.name() + " is dead.");
		}
		Acted acted = seat.hasRole() ? actedTonight.get(key(seat, seat.shownRole())) : null;
		if (acted != null && (acted.told() || !acted.suggested().stream().allMatch(s -> pending.containsKey(s.id())))) {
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
		if (prompt.isEmpty() || prompt.get().needsChoice()) {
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
			Seat seat = game.seat(seatId);
			String ability = key(seat, seat.shownRole());
			Acted acted = actedTonight.getOrDefault(ability, new Acted(false, List.of(), false));
			countUse(ability, acted);
			actedTonight.put(ability, new Acted(true, acted.suggested(), false));
		}
	}

	/** A once-per-game ability whose choice could still be made again is used up now. */
	private void countUse(String ability, Acted acted) {
		if (acted.uses()) {
			used.add(ability);
		}
	}

	/** Works out a player's night action with the players they chose. */
	public AbilityResult resolveNight(int seatId, List<Integer> targetSeatIds, boolean override) {
		return resolveNight(seatId, targetSeatIds, List.of(), override);
	}

	/**
	 * Works out a player's night action with the players, and the character, they chose. Worked out again the same
	 * night, it takes the place of the last time: what that suggested and still waits goes (what was applied stays).
	 */
	public AbilityResult resolveNight(int seatId, List<Integer> targetSeatIds, List<RoleDefinition> characters, boolean override) {
		Seat seat = game.seat(seatId);
		AbilityPrompt prompt = nightPrompt(seatId).orElseThrow(() -> new GameRuleException(
			seat.name() + " has nothing for the mod to work out tonight. Wake them and tell them what you like."));
		List<RoleDefinition> chosen = characters == null ? List.of() : List.copyOf(characters);
		if (chosen.size() > prompt.characters()) {
			throw new GameRuleException(prompt.label() + (prompt.characters() == 0 ? " doesn't choose a character." : " chooses one character."));
		}
		List<Seat> targets = checkTargets(seat, prompt, targetSeatIds, wakeWarnings(seatId), override);
		AbilityResult result = collect(() -> actingAbility(seat).orElseThrow().night(actingContext(seat), targets, chosen));
		String ability = key(seat, seat.shownRole());
		// (A once-per-game ability isn't used up yet: they may choose again.)
		Acted before = actedTonight.put(ability, new Acted(false, result.suggestions(), used.remove(ability)));
		if (before != null) {
			before.suggested().forEach(this::drop);
		}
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
			seat.name() + " has no day ability."));
		List<String> warnings = new ArrayList<>();
		if (!seat.isAlive() && actingAbility(seat).map(a -> !a.worksWhileDead()).orElse(true)) {
			warnings.add(seat.name() + " is dead.");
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
			if (prompt.yesOrNo() && target.id() != actor.id()) {
				throw new GameRuleException(prompt.label() + " says yes or no.");
			}
			if (!prompt.allowSelf() && target.id() == actor.id()) {
				all.add(prompt.label() + " normally can't choose themselves.");
			}
			if (prompt.livingOnly() && !target.isAlive()) {
				all.add(prompt.label() + " normally must choose a living player; " + target.name() + " is dead.");
			}
			if (prompt.deadOnly() && target.isAlive()) {
				all.add(prompt.label() + " normally must choose a dead player; " + target.name() + " is alive.");
			}
			if (prompt.notAgain().contains(target.id())) {
				all.add(prompt.label() + " chose " + target.name() + " last night; normally they must choose someone else.");
			}
			targets.add(target);
		}
		RuleWarning.check(all, override);
		return targets;
	}

	/** Runs an ability and attaches the suggestions it made. */
	private AbilityResult collect(Supplier<AbilityResult> run) {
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
		madeInNight.put(suggestion.id(), game.night());
		madeOnDay.put(suggestion.id(), game.day());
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
		alternatives.remove(suggestionId);
		blastAndPointing.dealtWith();
	}

	/** Takes a suggestion away, if it still waits. */
	void drop(Suggestion suggestion) {
		pending.remove(suggestion.id());
		alternatives.remove(suggestion.id());
	}

	/** Gives a waiting suggestion other words. */
	Suggestion reword(Suggestion suggestion, String text) {
		Suggestion reworded = new Suggestion(suggestion.id(), text, suggestion.effect());
		pending.replace(suggestion.id(), reworded);
		fresh.replaceAll(s -> s.id() == suggestion.id() ? reworded : s);
		return reworded;
	}

	/** These suggestions are alternatives (one of two players is drunk): when one is applied, the others go. */
	void eitherOr(List<Suggestion> group) {
		Set<Integer> ids = new HashSet<>();
		group.forEach(s -> ids.add(s.id()));
		ids.forEach(id -> alternatives.put(id, ids));
	}

	/**
	 * Takes a waiting suggestion away for the caller to carry out itself: one that shows a player something, which
	 * the game alone can only say in words.
	 */
	public Suggestion take(int suggestionId) {
		Suggestion suggestion = pending.remove(suggestionId);
		if (suggestion == null) {
			throw new GameRuleException("There is no waiting suggestion " + suggestionId + ".");
		}
		dropAlternativesOf(suggestionId);
		return suggestion;
	}

	private void dropAlternativesOf(int suggestionId) {
		Set<Integer> group = alternatives.remove(suggestionId);
		if (group != null) {
			for (int other : group) {
				if (other != suggestionId) {
					pending.remove(other);
					alternatives.remove(other);
				}
			}
		}
	}

	/**
	 * The Storyteller applies a suggestion.
	 *
	 * @return the execution it carried out, if the suggestion called for one
	 */
	public Optional<ExecutionResult> apply(int suggestionId) {
		return apply(suggestionId, List.of(), false);
	}

	/**
	 * The Storyteller applies a suggestion.
	 *
	 * @param players  who they picked for it, where it asks for players: who lives, of an explosion
	 * @param override whether they were warned of what is unusual about that, and do it anyway
	 * @return the execution it carried out, if the suggestion called for one
	 */
	public Optional<ExecutionResult> apply(int suggestionId, List<Integer> players, boolean override) {
		Suggestion suggestion = pending.get(suggestionId);
		if (suggestion == null) {
			throw new GameRuleException("There is no waiting suggestion " + suggestionId + ".");
		}
		ExecutionResult executed = null;
		switch (suggestion.effect()) {
			case Suggestion.PlaceToken t -> {
				if (roleById(t.sourceRoleId()).filter(role -> role.marksTheDemon(t.label())).isPresent()) {
					blastAndPointing.warnOfADeadDemon(game.seat(t.seatId()), override);
				}
				ReminderToken token = game.placeReminder(t.sourceRoleId(), t.label(), t.seatId(), t.tokenEffect());
				if (t.expiry() != AbilityContext.Expiry.NEVER) {
					tokenExpiry.put(token.id(), t.expiry());
				}
				if (t.expiry() == AbilityContext.Expiry.DUSK_LATER) {
					// Counted from the day it was suggested on, whenever the Storyteller gets round to applying it.
					tokenDuskDay.put(token.id(), madeOnDay.getOrDefault(suggestionId, game.day()) + t.days());
				}
				tokenOwner.put(token.id(), t.ownerSeatId());
				tokenNight.put(token.id(), madeInNight.getOrDefault(suggestionId, game.night()));
			}
			case Suggestion.RemoveTokens r -> r.tokenIds().forEach(this::removeTokenIfPresent);
			case Suggestion.Kill k -> {
				Seat victim = game.seat(k.seatId());
				if (game.onlyLooksDead(victim)) {
					// A Zombuul that lived on.
					game.killForGood(victim.id(), k.cause());
				} else if (!victim.isAlive()) {
					pending.remove(suggestionId);
					throw new GameRuleException(victim.name() + " is already dead.");
				} else {
					demonKilling = k.byDemon();
					try {
						game.kill(k.seatId(), k.cause());
					} finally {
						demonKilling = false;
					}
				}
			}
			case Suggestion.LivesOn l -> game.livesOn(l.seatId());
			case Suggestion.PlayOn p -> {
				extraDay = madeOnDay.getOrDefault(suggestionId, game.day()) + 1;
				extraDayOwner = p.ownerSeatId();
				game.dismissDemonIsDead();
				game.tellStoryteller("The game goes on for one more day (day " + extraDay + ").");
			}
			case Suggestion.Execute e -> {
				// The vote on the nomination that set it off isn't counted. (Any other vote is the Storyteller's to close first.)
				if (game.currentVote().map(vote -> vote.id() == e.nominationId()).orElse(false)) {
					game.cancelVote();
				}
				executed = game.execute(e.seatId(), true, true);
			}
			case Suggestion.Revive r -> {
				if (game.seat(r.seatId()).isAlive()) {
					pending.remove(suggestionId);
					throw new GameRuleException(game.seat(r.seatId()).name() + " is alive already.");
				}
				game.revive(r.seatId());
			}
			// In words, when nobody shows it as a card (see take).
			case Suggestion.ShowCard c -> game.sendPrivate(c.seatId(), c.card().title() + ": "
				+ String.join(", ", c.parts().stream().map(this::words).flatMap(Optional::stream).toList()));
			case Suggestion.RemoveGhostVote g -> game.removeGhostVote(g.seatId());
			case Suggestion.ChangeCharacter c -> {
				// The grimoire changes; the player isn't told until the Storyteller shows them who they are now.
				List<String> off = game.forgetWhoTheyWere(c.seatId());
				game.changeCharacter(c.seatId(), c.role(), false);
				off.forEach(token -> game.tellStoryteller("The \"" + token + "\" token beside them is gone."));
				if (c.replacesDeadDemon() && game.demonAlive()) {
					game.dismissDemonIsDead();
				}
				if (c.replacesDeadDemon() && game.phase().isNight()) {
					// The new Demon doesn't act on the night they took over.
					becameDemonOn.put(c.seatId(), game.night());
				}
				if (c.thenTell()) {
					suggest("Tell " + game.seat(c.seatId()).name() + " who they are", new Suggestion.TellCharacter(c.seatId()));
				}
			}
			case Suggestion.TellCharacter t -> {
				// In words, when nobody shows it as a card (see take).
				Seat told = game.seat(t.seatId());
				game.tellCharacter(told.id(), told.trueRole());
				Team side = game.sideToTell(told);
				game.tellAlignment(told.id(), side);
				game.sendPrivate(told.id(), "You are: " + (side == Team.GOOD ? "Good" : "Evil") + ", " + told.trueRole().name());
			}
			case Suggestion.DeclareWin w -> game.declareWinner(w.team(), w.reason());
			case Suggestion.Explode e -> blastAndPointing.explode(e, players, override);
			// (Whoever is to point has to be asked: that is the server's to do.)
			case Suggestion.StartPointing _ -> throw new IllegalStateException("Nobody has been asked to point.");
		}
		pending.remove(suggestionId);
		dropAlternativesOf(suggestionId);
		blastAndPointing.dealtWith();
		return Optional.ofNullable(executed);
	}

	/** The part of it that is about an explosion, and about players pointing at players. */
	public BlastAndPointing blastAndPointing() {
		return blastAndPointing;
	}

	@Override
	public void onPointed(Game g, Pointing pointing, Pointing.Moment moment) {
		blastAndPointing.onPointed(pointing, moment);
	}

	@Override
	public void onDemonMarked(Game g, ReminderToken token) {
		blastAndPointing.onDemonMarked(token);
	}

	@Override
	public void onDemonUnmarked(Game g, ReminderToken token) {
		blastAndPointing.onDemonUnmarked(token);
	}

	@Override
	public boolean dayGoesOn(Game g) {
		return blastAndPointing.isStillToCome();
	}

	/**
	 * Suggests a kill, flagged with whatever stands in its way (a token that protects them, a Soldier, a Tea Lady beside
	 * them): suggested all the same, for the Storyteller decides.
	 *
	 * @param byDemon true if it is the Demon's own kill
	 * @param why     a word for whose doing it is ("Grandmother"), which comes first; or null
	 * @return the words it was flagged with; none if they would simply die
	 */
	List<String> suggestKillUnlessSpared(Seat target, DeathCause cause, boolean byDemon, String why) {
		List<String> spared = spares(target, cause, byDemon);
		List<String> words = new ArrayList<>();
		if (why != null && !why.isBlank()) {
			words.add(why);
		}
		if (!spared.isEmpty()) {
			words.add(String.join(", ", spared) + "!");
		}
		// What to do instead, if they are to live (a Fool's "No Ability" token): one or the other.
		List<Suggestion> either = new ArrayList<>(List.of(suggestKill(target, cause, String.join("; ", words), byDemon)));
		either.addAll(insteadOfDying(target, cause, byDemon));
		if (either.size() > 1) {
			eitherOr(either);
		}
		return spared;
	}

	/** Suggests a kill, whatever stands in its way, with a word or two on it. */
	Suggestion suggestKill(Seat target, DeathCause cause, String why, boolean byDemon) {
		return suggest("Kill " + target.name() + (why == null || why.isBlank() ? "" : " (" + why + ")"),
			new Suggestion.Kill(target.id(), cause, byDemon));
	}

	/** A piece of an answer in words: a player's name, a character's name, the word. Nothing for a player who has left the game. */
	private Optional<String> words(AbilityResult.Part part) {
		return switch (part.kind()) {
			case PLAYER -> game.findSeat(Integer.parseInt(part.value())).map(Seat::name);
			case CHARACTER -> Optional.of(roleById(part.value()).map(RoleDefinition::name).orElse(part.value()));
			case WORD, GRIMOIRE -> Optional.of(part.value());
		};
	}

	/** A character by its id: from the script, the circle, those in the game that no player has, or any there is. */
	Optional<RoleDefinition> roleById(String roleId) {
		Optional<RoleDefinition> onScript = game.script().flatMap(script -> script.find(roleId));
		if (onScript.isPresent()) {
			return onScript;
		}
		for (Seat seat : game.seats()) {
			if (seat.hasRole() && seat.trueRole().id().equals(roleId)) {
				return Optional.of(seat.trueRole());
			}
			if (seat.hasRole() && seat.shownRole().id().equals(roleId)) {
				return Optional.of(seat.shownRole());
			}
		}
		return Stream.concat(game.nobodys().stream(), game.fabled().stream()).filter(role -> role.id().equals(roleId)).findFirst().or(() -> game.character(roleId));
	}

	// --------------------------------------------------------- reactions

	@Override
	public void onPhaseChange(Game g, Phase newPhase) {
		actedTonight.forEach(this::countUse);
		actedTonight.clear();
		switch (newPhase) {
			case FIRST_NIGHT -> forEachTrueAbility((ability, ctx) -> ability.onGameStart(ctx));
			case DAY -> {
				diedToday.clear();
				diedByExecutionSeatId = null;
				suggestExpiry(AbilityContext.Expiry.DAWN, "It's dawn: remove the tokens that last one night");
				forEachTrueAbility((ability, ctx) -> ability.onDawn(ctx));
			}
			case NIGHT -> {
				blastAndPointing.nightFalls();
				forEachTrueAbility((ability, ctx) -> ability.onNightfall(ctx));
				suggestExpiry(AbilityContext.Expiry.DUSK, "It's dusk: remove the tokens that last until dusk");
			}
			default -> {
			}
		}
	}

	@Override
	public void onDeath(Game g, Seat dead, DeathCause cause) {
		if (game.phase() == Phase.DAY) {
			diedToday.put(dead.id(), game.characterOf(dead).type());
		}
		if (cause == DeathCause.EXECUTION) {
			diedByExecutionSeatId = dead.id();
		}
		deaths.merge(dead.id(), 1, Integer::sum);
		if (cause == DeathCause.EXPLOSION) {
			// (Whoever goes up in smoke takes along what their ability was still to do.)
			pendingSuggestions().stream()
				.filter(s -> s.effect() instanceof Suggestion.PlaceToken token && token.tokenEffect() != TokenEffect.NONE && token.ownerSeatId() == dead.id())
				.forEach(this::drop);
		} else {
			blastAndPointing.diedOtherwise(dead);
		}
		forEachTrueAbility((ability, ctx) -> ability.onDeath(ctx, dead, cause));
	}

	@Override
	public void onExecution(Game g, Seat executed, boolean dies) {
		executedSeatId = executed.id();
		executedOnDay = game.day();
		forEachTrueAbility((ability, ctx) -> ability.onExecution(ctx, executed, dies));
	}

	@Override
	public boolean isAnExtraDay(Game g) {
		return extraDay >= 0 && game.day() <= extraDay;
	}

	@Override
	public boolean playsOnWithoutDemon(Game g) {
		if (isAnExtraDay(g)) {
			return true;
		}
		// An ability that keeps good from winning (an Evil Twin, both twins alive).
		boolean[] held = {false};
		forEachTrueAbility((ability, ctx) -> held[0] |= ctx.owner().isAlive() && !ctx.broken() && ability.holdsGoodsWin(ctx));
		return held[0];
	}

	/** Whether this is the extra day this player's ability won the game (the Mastermind's). */
	boolean isExtraDayOf(Seat owner) {
		return extraDay == game.day() && extraDayOwner == owner.id();
	}

	/** The extra day is over, however it went. */
	void endExtraDay() {
		extraDay = -1;
		extraDayOwner = -1;
	}

	int deathsOf(Seat seat) {
		return deaths.getOrDefault(seat.id(), 0);
	}

	/** A number this ability's player's ability kept, or -1. */
	int recall(Seat seat, RoleDefinition role, String what) {
		return numbers.getOrDefault(key(seat, role) + ":" + what, -1);
	}

	void remember(Seat seat, RoleDefinition role, String what, int number) {
		numbers.put(key(seat, role) + ":" + what, number);
	}

	/** True while the Demon's own kill is being applied: the death an ability hears of is the Demon's doing. */
	boolean demonKilling() {
		return demonKilling;
	}

	/** True if this player took over from a Demon who died tonight: they don't act until the next night. */
	boolean becameDemonTonight(Seat seat) {
		return game.phase().isNight() && Integer.valueOf(game.night()).equals(becameDemonOn.get(seat.id()));
	}

	/** Whether a living player's working ability makes them the Demon now that this one has died (a Scarlet Woman's). */
	boolean someoneTakesOver(Seat deadDemon) {
		boolean[] found = {false};
		forEachTrueAbility((ability, ctx) -> found[0] |= ctx.owner().isAlive() && !ctx.broken() && ability.takesOverFrom(ctx, deadDemon));
		return found[0];
	}

	/** Seats this player's ability kept for later, or null if it kept none. */
	List<Integer> recallSeats(Seat seat, RoleDefinition role, String what) {
		return seatLists.get(key(seat, role) + ":" + what);
	}

	void rememberSeats(Seat seat, RoleDefinition role, String what, List<Integer> seats) {
		seatLists.put(key(seat, role) + ":" + what, List.copyOf(seats));
	}

	/** True if the player who has just died may live on after it (a Zombuul's first death): no Demon has died yet. */
	boolean mayLiveOn(Seat dead) {
		return dead.hasRole() && abilityOf(dead.trueRole())
			.map(ability -> ability.cheatsDeath(new AbilityContext(game, dead, dead.trueRole(), game.abilityIsBroken(dead.id()), this))).orElse(false);
	}

	/**
	 * What the Storyteller might do instead of a kill, from the abilities that spare the player from it (a Fool's
	 * "No Ability" token), each worded as an alternative.
	 */
	List<Suggestion> insteadOfDying(Seat victim, DeathCause cause, boolean byDemon) {
		List<Suggestion> instead = new ArrayList<>();
		forEachTrueAbility((ability, ctx) -> {
			if (ctx.owner().isAlive() && !ctx.broken() && ability.spares(ctx, victim, cause, byDemon).isPresent()) {
				ability.instead(ctx, victim).ifPresent(s -> instead.add(reword(s, "Or " + Character.toLowerCase(s.text().charAt(0)) + s.text().substring(1))));
			}
		});
		return instead;
	}

	@Override
	public void onNomination(Game g, Nomination nomination) {
		forEachTrueAbility((ability, ctx) -> ability.onNomination(ctx, nomination));
	}

	@Override
	public Distribution adjustDistribution(Game g, Distribution expected) {
		return Abilities.setupWith(expected, game.seats().stream().map(Seat::trueRole).toList());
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
		return used.contains(key(seat, role));
	}

	void markUsed(Seat seat, RoleDefinition role) {
		used.add(key(seat, role));
	}

	/** What is kept for a player's ability goes by their seat and the character whose ability it is. */
	private static String key(Seat seat, RoleDefinition role) {
		return seat.id() + ":" + role.id();
	}

	/** Suggests removing every token an ability of this seat placed (e.g. when a poisoner dies). */
	void suggestRemovingTokensPlacedBy(Seat owner, String why) {
		suggestRemovingTokens(tokenOwner.entrySet().stream()
			.filter(e -> e.getValue() == owner.id() && tokenPresent(e.getKey())).map(Map.Entry::getKey).toList(), why);
	}

	/** Suggests removing these tokens, in one go, saying why. Nothing if there are none. */
	void suggestRemovingTokens(List<Integer> tokenIds, String why) {
		if (!tokenIds.isEmpty()) {
			suggest(why + ": remove " + describe(tokenIds), new Suggestion.RemoveTokens(tokenIds));
		}
	}

	/**
	 * Why a kill the mod is about to suggest wouldn't simply be a death: a word or two each, from a token that protects
	 * the player from the Demon and from the working abilities of the living ("they are protected", "Soldier"). Empty
	 * if nothing stands in the way.
	 */
	List<String> spares(Seat victim, DeathCause cause, boolean byDemon) {
		List<String> why = new ArrayList<>();
		// A token that protects: from the Demon (a Monk's), or from any death in the night (an Innkeeper's).
		boolean shielded = cause == DeathCause.NIGHT_KILL && game.remindersOn(victim.id()).stream()
			.anyMatch(token -> token.effect() == TokenEffect.PROTECTED && (byDemon || roleById(token.sourceRoleId())
				.flatMap(this::abilityOf).map(Ability::protectsFromEveryone).orElse(false)));
		if (shielded) {
			why.add("they are protected");
		}
		forEachTrueAbility((ability, ctx) -> {
			if (ctx.owner().isAlive() && (!ctx.broken() || ability.sparesThoughBroken(ctx))) {
				ability.spares(ctx, victim, cause, byDemon).ifPresent(why::add);
			}
		});
		return why;
	}

	/**
	 * A warning for the Storyteller if executing this living player wouldn't simply kill them (a Devil's Advocate's
	 * token beside them, a Sailor): they may still be executed and die, or be executed and live.
	 */
	public List<String> executionWarnings(int seatId) {
		Seat seat = game.seat(seatId);
		List<String> spared = seat.isAlive() ? spares(seat, DeathCause.EXECUTION, false) : List.of();
		return spared.isEmpty() ? List.of() : List.of(seat.name() + " wouldn't normally die: " + String.join(", ", spared) + ".");
	}

	/**
	 * The character whose working ability keeps this player from waking tonight (an Exorcist who chose the Demon, though
	 * they die later in the night), if any.
	 */
	Optional<String> keptAsleepBy(Seat sleeper) {
		List<String> by = new ArrayList<>();
		forEachTrueAbility((ability, ctx) -> {
			boolean aliveAtDusk = ctx.owner().isAlive() || game.diedTonight().contains(ctx.owner().id());
			if (aliveAtDusk && !ctx.broken() && ability.keepsAsleep(ctx, sleeper)) {
				by.add(ctx.role().name());
			}
		});
		return by.stream().findFirst();
	}

	/** Who died during the day that is on, or has just ended, with the type of their character. */
	Map<Integer, CharacterType> diedToday() {
		return diedToday;
	}

	/** The seats this ability's player chose, by night, to read and to add to: only the nights they made a choice on. */
	NavigableMap<Integer, List<Integer>> choices(Seat seat, RoleDefinition role) {
		return choices.computeIfAbsent(key(seat, role), k -> new TreeMap<>());
	}

	/** True if this player's ability was worked out with the mod tonight (they woke for it). */
	public boolean actedTonight(int seatId) {
		return actedTonight.keySet().stream().anyMatch(ability -> ability.startsWith(seatId + ":"));
	}

	/** Whether an ability put this token down for a choice made tonight: last night's may have been applied late. */
	boolean putDownTonight(ReminderToken token) {
		return game.phase().isNight() && Integer.valueOf(game.night()).equals(tokenNight.get(token.id()));
	}

	Optional<Seat> executedToday() {
		if (executedSeatId == null || executedOnDay != game.day()) {
			return Optional.empty();
		}
		return game.findSeat(executedSeatId);
	}

	Optional<Seat> diedByExecutionToday() {
		return Optional.ofNullable(diedByExecutionSeatId).flatMap(game::findSeat);
	}

	private void suggestExpiry(AbilityContext.Expiry expiry, String why) {
		List<Integer> ids = tokenExpiry.entrySet().stream()
			.filter(e -> isDue(e.getKey(), e.getValue(), expiry) && tokenPresent(e.getKey())).map(Map.Entry::getKey).toList();
		ids.forEach(tokenExpiry::remove);
		if (!ids.isEmpty()) {
			suggest(why + ": " + describe(ids), new Suggestion.RemoveTokens(ids));
		}
	}

	/** Whether a token's time is up now: at this dawn or dusk, or (one that lasts until a day's dusk) at this day's. */
	private boolean isDue(int tokenId, AbilityContext.Expiry lasts, AbilityContext.Expiry now) {
		if (lasts == AbilityContext.Expiry.DUSK_LATER) {
			return now == AbilityContext.Expiry.DUSK && tokenDuskDay.getOrDefault(tokenId, 0) <= game.day();
		}
		return lasts == now;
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
		tokenNight.remove(tokenId);
		if (tokenPresent(tokenId)) {
			game.removeReminder(tokenId);
		}
	}
}
