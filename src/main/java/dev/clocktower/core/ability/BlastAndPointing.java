package dev.clocktower.core.ability;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.Pointing;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Players pointing at players: what a pointing comes to (who dies, who wins). As with everything an ability would do it is
 * suggested to the Storyteller, through the {@link AbilityRunner} this is a part of, and nothing of it happens until they
 * apply it.
 */
public final class BlastAndPointing {
	/** What a pointing has come to, once it is frozen. */
	public sealed interface Result {
		/** Nobody points at anyone. */
		record Nobody() implements Result {
		}

		/** As many point at one as at another. */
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
	/** What is suggested of the pointing that is frozen now: what comes of it, and then what to do instead. */
	private final List<Suggestion> pointed = new ArrayList<>();

	BlastAndPointing(Game game, AbilityRunner runner) {
		this.game = game;
		this.runner = runner;
	}

	private String spares(Seat seat) {
		return String.join(", ", runner.spares(seat, DeathCause.EXPLOSION, false));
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
		if (most.size() > 1) {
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
			case FROZEN -> pointed.addAll(suggestWhatComesOf(pointing));
			case BEGUN, AGAIN, OVER -> {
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
			// (Whom the Minions have babysit is the Storyteller's to put down.)
			case WHO_BABYSITS, ANYTHING -> {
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
}
