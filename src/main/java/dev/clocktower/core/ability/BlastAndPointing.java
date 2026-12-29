package dev.clocktower.core.ability;

import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Pointing;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.RuleWarning;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * An explosion, and players pointing at players: what is still to come of a day's execution (a Boomdandy's), and what a
 * pointing comes to (who dies, who wins, who babysits). As with everything an ability would do it is suggested to the
 * Storyteller, through the {@link AbilityRunner} this is a part of, and nothing of it happens until they apply it.
 */
public final class BlastAndPointing {
	/** What a pointing has come to, once it is frozen. */
	public sealed interface Result {
		/** Nobody points at anyone. */
		record Nobody() implements Result {
		}

		/** As many point at one as at another; or, of who babysits, they don't all point at the same player. */
		record Undecided() implements Result {
		}

		/**
		 * It is this player.
		 *
		 * @param dead   whether they are dead already
		 * @param spared what they wouldn't normally die for, by day of an explosion ("Sailor"); "" when nothing stands in the way
		 */
		record One(Seat seat, boolean dead, String spared) implements Result {
		}
	}

	private final Game game;
	private final AbilityRunner runner;
	/** Who has exploded, by seat, and on which day (the last time). */
	private final Map<Integer, Integer> explodedOnDay = new HashMap<>();
	/** The last day on which it stood whom everyone points at; -1: none, or not since the last explosion. */
	private int pointedOnDay = -1;
	/** Who babysits, chosen in the night that was on then; null: nobody has been. */
	private Babysitter babysitter;

	private record Babysitter(int seatId, int night) {
	}

	/** What is suggested of the pointing that is frozen now: what comes of it, and then what to do instead. */
	private final List<Suggestion> pointed = new ArrayList<>();

	BlastAndPointing(Game game, AbilityRunner runner) {
		this.game = game;
		this.runner = runner;
	}

	// ======================================================= an explosion

	/** Suggests that this player explodes, all but so many dying with it. The Demon is picked to live, where it is clear who that is. */
	void suggestExplosion(Seat seat, int alive) {
		// (Executed once more, to put the first time right: they explode once.)
		if (explodedOnDay.getOrDefault(seat.id(), -1) == game.day()) {
			return;
		}
		waiting().filter(s -> s.effect() instanceof Suggestion.Explode before && before.seatId() == seat.id()).forEach(runner::drop);
		runner.suggest(seat.name() + " explodes", new Suggestion.Explode(seat.id(), alive, game.theOneDemon().map(Seat::id).map(List::of).orElse(List.of())));
	}

	/** It goes off: everyone dies but whom the Storyteller picked. Then everyone is to point at who else does. */
	void explode(Suggestion.Explode explosion, List<Integer> picked, boolean override) {
		Set<Integer> living = whoLives(explosion, picked);
		RuleWarning.check(warnings(explosion, living), override);
		game.blast(living);
		explodedOnDay.put(explosion.seatId(), game.day());
		pointedOnDay = -1;
		suggestThatEveryonePoints();
	}

	private void suggestThatEveryonePoints() {
		runner.suggest("Everyone points at who dies", new Suggestion.StartPointing(CharacterIds.BOOMDANDY));
	}

	/** Who lives through it: whom the Storyteller picked, as far as they are still here; or everyone, when no more are left than may live. */
	private Set<Integer> whoLives(Suggestion.Explode explosion, List<Integer> picked) {
		Set<Integer> living = game.seats().stream().map(Seat::id).collect(Collectors.toSet());
		if (asksWhoLives(explosion)) {
			living.retainAll(picked);
		}
		return living;
	}

	/** Everyone who is really alive, but for the Travellers: those whose number decides the game. */
	private List<Seat> playersLeft() {
		return game.seats().stream().filter(seat -> game.reallyAlive(seat) && !seat.isTraveller()).toList();
	}

	/** Whether the Storyteller has to pick who lives through this explosion: there are more left than may live. */
	public boolean asksWhoLives(Suggestion.Explode explosion) {
		return playersLeft().size() > explosion.alive();
	}

	/** Why an explosion that leaves these alive would be unusual. */
	private List<String> warnings(Suggestion.Explode explosion, Set<Integer> living) {
		List<String> warnings = new ArrayList<>();
		long live = playersLeft().stream().filter(seat -> living.contains(seat.id())).count();
		if (asksWhoLives(explosion) && live != explosion.alive()) {
			warnings.add(live + " would live, not " + explosion.alive() + ".");
		}
		Map<Integer, String> spared = sparedFromABlast();
		for (Seat seat : game.seats()) {
			if (game.reallyAlive(seat) && !living.contains(seat.id())) {
				if (game.isTheDemon(seat)) {
					warnings.add(seat.name() + " is the Demon, and would die.");
				}
				if (spared.containsKey(seat.id())) {
					warnings.add(seat.name() + " wouldn't normally die: " + spared.get(seat.id()) + ".");
				}
			}
		}
		return warnings;
	}

	/** What stands in the way of a living player's death by day of an explosion, for each it isn't nothing for. */
	public Map<Integer, String> sparedFromABlast() {
		Map<Integer, String> spared = new LinkedHashMap<>();
		game.seats().stream().filter(game::reallyAlive).filter(seat -> !spares(seat).isEmpty()).forEach(seat -> spared.put(seat.id(), spares(seat)));
		return spared;
	}

	private String spares(Seat seat) {
		return String.join(", ", runner.spares(seat, DeathCause.EXPLOSION, false));
	}

	/** Whether there has been an explosion today: only then would everyone point at who dies. */
	public boolean hasExploded() {
		return explodedOnDay.containsValue(game.day());
	}

	/** Whether something is still to come of the day's execution before night falls: an explosion, or the pointing after it. */
	boolean isStillToCome() {
		return stillToCome().findFirst().isPresent();
	}

	private Stream<Suggestion> stillToCome() {
		return waiting().filter(s -> s.effect() instanceof Suggestion.Explode || s.effect() instanceof Suggestion.StartPointing);
	}

	/** Why it would be unusual for night to fall now: something is still to come of the day's execution. */
	public List<String> duskWarnings() {
		return stillToCome()
			.map(s -> s.effect() instanceof Suggestion.Explode e ? game.seat(e.seatId()).name() + " hasn't exploded." : "Nobody has pointed yet.").toList();
	}

	/** The day is over: what was still to come of it isn't any more. */
	void nightFalls() {
		stillToCome().forEach(runner::drop);
	}

	private Stream<Suggestion> waiting() {
		return runner.pendingSuggestions().stream();
	}

	// ======================================================= a pointing

	/** What this pointing has come to. */
	public Result result(Pointing pointing) {
		List<Integer> most = pointing.most();
		if (most.isEmpty()) {
			return new Result.Nobody();
		}
		boolean decided = pointing.decides() == Pointing.Decides.WHO_BABYSITS ? pointing.isAgreed() : most.size() == 1;
		if (!decided) {
			return new Result.Undecided();
		}
		Seat one = game.seat(most.getFirst());
		boolean dead = !game.reallyAlive(one);
		return new Result.One(one, dead, dead ? "" : spares(one));
	}

	void onPointed(Pointing pointing, Pointing.Moment moment) {
		List<Suggestion> before = List.copyOf(pointed);
		pointed.clear();
		before.forEach(runner::drop);
		switch (moment) {
			// (However it was begun, from its character's menu say: this is the one that was suggested.)
			case BEGUN -> waiting().filter(s -> s.effect() instanceof Suggestion.StartPointing start && start.roleId().equals(pointing.characterId()))
				.forEach(runner::drop);
			case FROZEN -> pointed.addAll(suggestWhatComesOf(pointing));
			case AGAIN -> {
			}
			case OVER -> {
				if (pointing.decides() == Pointing.Decides.WHO_DIES && game.phase() == Phase.DAY && hasExploded()) {
					if (pointing.isFrozen()) {
						pointedOnDay = game.day();
					} else if (pointedOnDay != game.day()) {
						// (Called off, before whom they point at stood: who dies is still to come.)
						suggestThatEveryonePoints();
					}
				}
			}
		}
	}

	private List<Suggestion> suggestWhatComesOf(Pointing pointing) {
		List<Integer> before = waiting().map(Suggestion::id).toList();
		Result result = result(pointing);
		switch (pointing.decides()) {
			case WHO_DIES -> {
				if (result instanceof Result.One(var seat, var dead, _) && !dead) {
					runner.suggestKillUnlessSpared(seat, DeathCause.EXPLOSION, false, null);
				}
			}
			case WHO_WINS -> {
				// (A tie, or nobody pointing at either, is evil's.)
				Team winner = result instanceof Result.One one ? one.seat().team() : Team.EVIL;
				String reason = result instanceof Result.One one ? one.seat().name() + " won the contest." : "The contest was a tie.";
				runner.suggest(winner.displayName() + " wins: " + reason, new Suggestion.DeclareWin(winner, reason));
			}
			case WHO_BABYSITS -> {
				if (result instanceof Result.One(var seat, _, _)) {
					RoleDefinition demon = runner.roleById(pointing.characterId()).orElseThrow();
					String token = demon.demonToken().orElseThrow();
					// (It is nobody's: not the babysitter's, whose own ability's tokens go when they die.)
					runner.suggest("Place \"" + token + "\" on " + seat.name(),
						new Suggestion.PlaceToken(demon.id(), token, seat.id(), TokenEffect.NONE, AbilityContext.Expiry.NEVER, -1, 0));
				}
			}
			case ANYTHING -> {
			}
		}
		return waiting().filter(s -> !before.contains(s.id())).toList();
	}

	/** What comes of the pointing that is frozen now, if anything does. */
	public Optional<Suggestion> outcome() {
		return pointed.stream().findFirst().filter(first -> waiting().anyMatch(s -> s.id() == first.id()));
	}

	/** Somebody has died, and not of this. If it is whoever they point at, nothing is to come of that any more. */
	void diedOtherwise(Seat dead) {
		if (pointed.stream().anyMatch(s -> s.effect() instanceof Suggestion.Kill kill && kill.seatId() == dead.id())) {
			List<Suggestion> moot = List.copyOf(pointed);
			pointed.clear();
			moot.forEach(runner::drop);
		}
	}

	/** The Storyteller has dealt with a suggestion. Was it what came of the pointing, everyone's hand comes down. */
	void dealtWith() {
		if (!pointed.isEmpty() && outcome().isEmpty()) {
			game.closePointing();
		}
	}

	// ======================================================= who babysits

	/** Who has been chosen tonight to babysit: beside whom the token of a Demon that is nobody's (Lil' Monsta's) has been put down. */
	public Optional<Seat> tonightsBabysitter() {
		return Optional.ofNullable(babysitter).filter(chosen -> game.phase().isNight() && chosen.night() == game.night())
			.flatMap(chosen -> game.findSeat(chosen.seatId()));
	}

	/** The Storyteller says who babysits, whatever the Minions point at. */
	public void babysits(int seatId, boolean override) {
		RoleDefinition demon = game.nobodys().stream().filter(role -> role.demonToken().isPresent()).findFirst()
			.or(() -> game.currentPointing().filter(pointing -> pointing.decides() == Pointing.Decides.WHO_BABYSITS)
				.flatMap(pointing -> runner.roleById(pointing.characterId())))
			.orElseThrow(() -> new GameRuleException("Nobody has to babysit."));
		Seat seat = game.seat(seatId);
		warnOfADeadDemon(seat, override);
		game.placeReminder(demon.id(), demon.demonToken().orElseThrow(), seat.id(), TokenEffect.NONE);
	}

	/** A token would make this player the Demon: a warning, if they are dead. */
	void warnOfADeadDemon(Seat seat, boolean override) {
		RuleWarning.check(game.reallyAlive(seat) ? List.of() : List.of(seat.name() + " is dead: good wins."), override);
	}

	/** Whoever this token lies beside is the Demon now. In the night they are shown it; and the Minions have no more to point at. */
	void onDemonMarked(ReminderToken token) {
		if (game.phase().isNight()) {
			babysitter = new Babysitter(token.seatId(), game.night());
		}
		if (game.currentPointing().filter(pointing -> pointing.decides() == Pointing.Decides.WHO_BABYSITS).isPresent()) {
			game.closePointing();
		}
		// (Whoever had it before isn't to be told any more.)
		nobodyIsToldThatTheyAre(token.sourceRoleId());
		if (game.phase().isNight()) {
			RoleDefinition demon = runner.roleById(token.sourceRoleId()).orElseThrow();
			runner.suggest("Show " + game.seat(token.seatId()).name() + ": " + InfoCard.YOU_ARE.title() + ": " + demon.name(),
				new Suggestion.ShowCard(token.seatId(), InfoCard.YOU_ARE, onTheCard(demon)));
		}
	}

	/** The token has been taken off again: nobody babysits, or is to be told that they do. */
	void onDemonUnmarked(ReminderToken token) {
		babysitter = null;
		nobodyIsToldThatTheyAre(token.sourceRoleId());
	}

	private void nobodyIsToldThatTheyAre(String demonId) {
		List<AbilityResult.Part> onTheCard = onTheCard(runner.roleById(demonId).orElseThrow());
		waiting().filter(s -> s.effect() instanceof Suggestion.ShowCard card && card.card() == InfoCard.YOU_ARE && card.parts().equals(onTheCard))
			.forEach(runner::drop);
	}

	private static List<AbilityResult.Part> onTheCard(RoleDefinition demon) {
		return List.of(AbilityResult.Part.character(demon));
	}
}
