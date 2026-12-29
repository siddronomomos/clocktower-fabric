package dev.clocktower.server;

import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.Eyes;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.SpecialFeature;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The eyes of a player whose character may open them at night (the Wraith): how far open they are, what they see pass
 * between the Storyteller and the others meanwhile, who notices that they are open, and whom they may whisper to.
 *
 * <p>Half open they see that a player is shown something, or answers; open, they read what. They are shut again at dawn, and
 * whenever they may not be open: nothing has to shut them when the ability goes.
 */
final class OpenEyes {
	/** One in how many of those who are shown something notices, each for themself. */
	static final int ONE_IN = 10;
	/** What lies beside whoever's eyes were noticed to be open, in the grimoire of whoever noticed: its words, and its picture. */
	static final String NOTE = "Eyes open";
	static final String PICTURE = "eyes";

	/** One player and another: who noticed whom, or who whispered to whom. */
	private record Two(int one, int other) {
	}

	/** Something that passed before a pair of open eyes: it is told once the Storyteller has done what they are doing. */
	private record Sight(int watcher, Eyes how, boolean answer, String words, List<String> players) {
		/** "Ann is shown: You are: Good, Empath", "Ann, Bob are shown something", "Ann answers: Yes". */
		String line() {
			String who = String.join(", ", players);
			if (answer) {
				return who + " answers" + (how == Eyes.OPEN ? ": " + words : "");
			}
			return who + (players.size() == 1 ? " is shown" : " are shown") + (how == Eyes.OPEN ? ": " + words : " something");
		}
	}

	private final Game game;
	private final Random random;
	/** Tells a player something nobody else hears of, the Storyteller neither: it is what they sent themself. */
	private final BiConsumer<Seat, String> tellAlone;
	/** Puts a note of a player's own beside whom they noticed, and hands back what takes it away again. */
	private final BiFunction<Seat, Seat, Runnable> noteBeside;
	/** Whether the tokens beside the players are as they should be: no time that is up waits for the Storyteller to take one away. */
	private final BooleanSupplier tokensAreRight;

	private final Map<Integer, Eyes> eyes = new HashMap<>();
	private final List<Sight> sights = new ArrayList<>();
	private final Set<Two> noticed = new HashSet<>();
	private final List<Runnable> notes = new ArrayList<>();
	private final Set<Two> whispered = new HashSet<>();
	/** Whoever has been told tonight that they may open them, and whoever that they may not. */
	private final Set<Integer> offered = new HashSet<>();
	private final Set<Integer> refused = new HashSet<>();
	/** Whoever may not open them for the rest of the night, though nothing keeps them from it any more ({@link #keptShut}). */
	private final Set<Integer> shutUntilDawn = new HashSet<>();

	OpenEyes(Game game, Random random, BiConsumer<Seat, String> tellAlone, BiFunction<Seat, Seat, Runnable> noteBeside, BooleanSupplier tokensAreRight) {
		this.game = game;
		this.random = random;
		this.tellAlone = tellAlone;
		this.noteBeside = noteBeside;
		this.tokensAreRight = tokensAreRight;
	}

	// ======================================================= how far open they are

	/** Whether this player's character, as they know it, is one that opens its eyes, and it is night. */
	boolean opensThem(Seat seat) {
		return game.publicPhase().isNight() && opens(seat.shownRole());
	}

	private static boolean opens(RoleDefinition role) {
		return role != null && role.has(SpecialFeature.Kind.OPEN_EYES);
	}

	/** Whether they may be open now: they are that character, and its ability works, as far as they can tell. */
	boolean may(Seat seat) {
		return opensThem(seat) && opens(seat.trueRole()) && game.worksAsFarAsTheyKnow(seat) && !(isAnAlchemist(seat) && isInPlay(seat.trueRole()))
			&& !shutUntilDawn.contains(seat.id());
	}

	/**
	 * Tokens go because their time is up, or because whoever gave them has died ("The Poisoner died, so their poison ends").
	 * Whoever has been told tonight that they may not open their eyes isn't to learn of that before everyone does.
	 */
	<T> T keptShut(Supplier<T> theyGo) {
		List<Seat> shut = game.seats().stream().filter(seat -> refused.contains(seat.id()) && !may(seat)).toList();
		T done = theyGo.get();
		shut.stream().filter(this::may).forEach(seat -> shutUntilDawn.add(seat.id()));
		return done;
	}

	private boolean isAnAlchemist(Seat seat) {
		return game.characterOf(seat).id().equals(CharacterIds.ALCHEMIST);
	}

	/** Whether somebody is that character themself: by their official jinx an Alchemist with its ability has none then. */
	private boolean isInPlay(RoleDefinition role) {
		return game.seats().stream().anyMatch(seat -> seat.hasRole() && game.characterOf(seat).id().equals(role.id()));
	}

	/** How far open they are now. */
	Eyes of(Seat seat) {
		return may(seat) ? eyes.getOrDefault(seat.id(), Eyes.CLOSED) : Eyes.CLOSED;
	}

	/** What that player's own grimoire has of them; null for whoever has nothing to open. */
	Snapshot.OwnEyes own(Seat seat) {
		return opensThem(seat) ? new Snapshot.OwnEyes(of(seat), may(seat)) : null;
	}

	/** They open them, half or all the way, or shut them. */
	void set(Seat seat, Eyes how) {
		if (!may(seat)) {
			throw new GameRuleException("You may not open your eyes.");
		}
		eyes.put(seat.id(), how);
	}

	/** Dawn or dusk. */
	void newPhase() {
		eyes.clear();
		sights.clear();
		noticed.clear();
		notes.forEach(Runnable::run);
		notes.clear();
		whispered.clear();
		offered.clear();
		refused.clear();
		shutUntilDawn.clear();
	}

	// ======================================================= what they see, and who notices

	/** The Storyteller has just put something before this player. */
	void shown(Seat player, String words) {
		passes(player, words, false);
	}

	/** This player has just answered the Storyteller. */
	void answered(Seat player, String words) {
		passes(player, words, true);
	}

	private void passes(Seat player, String words, boolean answer) {
		for (Seat watcher : game.seats()) {
			Eyes how = of(watcher);
			if (how == Eyes.CLOSED || watcher.id() == player.id()) {
				continue;
			}
			Sight same = sights.stream().filter(sight -> sight.watcher() == watcher.id() && sight.how() == how && sight.answer() == answer && sight.words().equals(words))
				.findFirst().orElse(null);
			if (same == null) {
				sights.add(new Sight(watcher.id(), how, answer, words, new ArrayList<>(List.of(player.name()))));
			} else {
				// (The same put before several, one after another: one line, with all their names.)
				same.players().add(player.name());
			}
			if (!answer && player.isConnected() && random.nextInt(ONE_IN) == 0 && noticed.add(new Two(player.id(), watcher.id()))) {
				game.sendPrivate(player.id(), notices(watcher));
				notes.add(noteBeside.apply(player, watcher));
			}
		}
	}

	private static String notices(Seat watcher) {
		return "You notice that " + watcher.name() + "'s eyes are open.";
	}

	/** What a player has noticed tonight, in the words they were told it in. */
	List<String> noticedBy(Seat player) {
		return noticed.stream().filter(two -> two.one() == player.id()).map(Two::other).flatMap(id -> game.findSeat(id).stream()).map(OpenEyes::notices).toList();
	}

	/**
	 * Tells whoever's eyes are open what has passed before them. And whoever would open theirs and may not, is told so once a
	 * night (as night falls, only once the tokens that lasted until then are gone: it may be one of those).
	 */
	void tell() {
		List<Sight> due = List.copyOf(sights);
		sights.clear();
		due.forEach(sight -> game.findSeat(sight.watcher()).ifPresent(watcher -> tellAlone.accept(watcher, sight.line())));
		for (Seat seat : game.seats()) {
			if (opensThem(seat) && !may(seat) && game.seemsAlive(seat) && tokensAreRight.getAsBoolean() && refused.add(seat.id())) {
				game.sendPrivate(seat.id(), "You may not open your eyes.");
			}
		}
	}

	/**
	 * Whoever may open their eyes now and is to be told so: once a night, as it falls, or once the token is gone that kept
	 * them from it until then.
	 */
	List<Seat> toOffer() {
		return game.seats().stream().filter(seat -> seat.isConnected() && may(seat) && offered.add(seat.id())).toList();
	}

	// ======================================================= whispers

	/** Whether this whisper may go though the two don't sit side by side: with open eyes to anyone, and back to them. */
	boolean mayWhisper(Seat from, Seat to) {
		return of(from) != Eyes.CLOSED || game.publicPhase().isNight() && whispered.contains(new Two(to.id(), from.id()));
	}

	/** A whisper has gone. */
	void whispered(Seat from, Seat to) {
		if (of(from) != Eyes.CLOSED) {
			whispered.add(new Two(from.id(), to.id()));
		}
	}
}
