package dev.clocktower.server;

import dev.clocktower.core.Caveats;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameListener;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Pointing;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.VoteClock;
import dev.clocktower.core.ability.BlastAndPointing;
import dev.clocktower.core.ability.Suggestion;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Players pointing at players, as the Storyteller runs it: who is asked, the countdown, who may see any of it, and the
 * words for it. Whom each points at is the game's ({@link Game#currentPointing}), and what comes of it the abilities' to
 * suggest ({@link BlastAndPointing}).
 *
 * <p>By day the whole town sees it, in their grimoires and in the square. In the night (Lil' Monsta's) only those who
 * point do, on their own screens: nobody else is to know that they are awake.
 */
final class PointingHelper implements GameListener {
	/** The seconds counted down before it is frozen. */
	static final int COUNTDOWN = 10;
	/** How long whoever pointed in the night is told to close their eyes, once it is over, in ticks. */
	static final int EYES_CLOSE = 80;

	/** Something that happened in a tick. */
	enum Event {
		/** Another second of the countdown has passed. */
		SECOND,
		/** What some of them see has changed: it is frozen, as the countdown is over; or their eyes have been closed for long enough. */
		CHANGED
	}

	/** What has become of a pointing, for those who point to be told; and whether that was in the night. */
	record Became(Pointing pointing, Pointing.Moment moment, boolean atNight) {
	}

	private final Game game;
	private final BlastAndPointing comesOfIt;
	private final List<Became> toTell = new ArrayList<>();
	/** Ticks left of the countdown; 0 while none runs. */
	private int countdown;
	/** Whoever pointed in the night, for as long as their screen tells them to close their eyes; at what, and for how long still. */
	private final Set<Integer> closeTheirEyes = new HashSet<>();
	private Pointing over;
	private int closing;
	/** Whoever pointed tonight at who babysits, once that was over, and what they have been told of it. */
	private List<Integer> told = List.of();
	private String toldThem = "";

	PointingHelper(Game game, BlastAndPointing comesOfIt) {
		this.game = game;
		this.comesOfIt = comesOfIt;
		game.addListener(this);
	}

	/** A countdown is over with whatever becomes of it. And once it is over itself, whoever pointed in the night is to close their eyes. */
	@Override
	public void onPointed(Game g, Pointing pointing, Pointing.Moment moment) {
		countdown = 0;
		closing = 0;
		closeTheirEyes.clear();
		if (moment == Pointing.Moment.OVER && game.phase().isNight()) {
			closeTheirEyes.addAll(pointing.pointers());
			over = pointing;
			closing = EYES_CLOSE;
		}
		toTell.add(new Became(pointing, moment, game.phase().isNight()));
	}

	/** What has become of a pointing since this was last asked. */
	List<Became> toTell() {
		List<Became> due = List.copyOf(toTell);
		toTell.clear();
		return due;
	}

	/**
	 * A pointing in the night is over: what whoever pointed is told of it now. (Who babysits, if that is what they decided,
	 * and somebody has been chosen; "" for nothing.)
	 */
	String tells(Pointing pointing) {
		if (pointing.decides() == Pointing.Decides.WHO_BABYSITS) {
			told = pointing.pointers();
			toldThem = whoBabysits(pointing);
		}
		return whoBabysits(pointing);
	}

	/** Whoever is to be told once more who babysits, as it is somebody else by now than when they were told. Asked once. */
	List<Integer> toTellAnew() {
		String now = whoBabysits();
		if (told.isEmpty() || now.isEmpty() || now.equals(toldThem)) {
			return List.of();
		}
		toldThem = now;
		return told;
	}

	// ======================================================= running it

	/** Why it would be unusual for this character's players to point now. */
	List<String> warnings(RoleDefinition by, Set<Integer> between) {
		List<String> warnings = new ArrayList<>();
		switch (Pointing.Decides.of(by.id())) {
			case WHO_DIES -> {
				if (!comesOfIt.hasExploded()) {
					warnings.add("The " + by.name() + " hasn't exploded.");
				}
			}
			case WHO_WINS -> {
				List<Seat> two = between.stream().map(game::seat).toList();
				if (two.size() == 2 && two.getFirst().team() == two.getLast().team()) {
					warnings.add(two.getFirst().name() + " and " + two.getLast().name() + " are both " + two.getFirst().team().displayName() + ".");
				}
			}
			case WHO_BABYSITS -> warnings.addAll(Caveats.warningsOfTheMinionsTogether(game));
			case ANYTHING -> {
			}
		}
		return warnings;
	}

	/** Counts down to the freeze. */
	void countDown() {
		if (current().isFrozen()) {
			throw new GameRuleException("It is frozen already.");
		}
		if (countdown > 0) {
			throw new GameRuleException("The countdown is running.");
		}
		countdown = COUNTDOWN * VoteClock.TICKS_PER_SECOND;
	}

	private Pointing current() {
		return game.currentPointing().orElseThrow(() -> new GameRuleException("Nobody is asked to point now."));
	}

	/** Called once per server tick: runs the countdown. */
	List<Event> tick() {
		if (closing > 0 && --closing == 0) {
			closeTheirEyes.clear();
			return List.of(Event.CHANGED);
		}
		if (countdown == 0) {
			return List.of();
		}
		countdown--;
		if (countdown == 0) {
			game.freezePointing();
			return List.of(Event.CHANGED);
		}
		return countdown % VoteClock.TICKS_PER_SECOND == 0 ? List.of(Event.SECOND) : List.of();
	}

	/** Dawn or dusk. */
	void newPhase() {
		countdown = 0;
		closing = 0;
		closeTheirEyes.clear();
		told = List.of();
		toldThem = "";
	}

	// ======================================================= who sees what

	/** Whether a player sees it, and whom the others point at: everyone by day; in the night only whoever points. */
	boolean sees(Seat seat) {
		return game.currentPointing().filter(pointing -> !game.phase().isNight() || pointing.pointers().contains(seat.id())).isPresent();
	}

	/** Whom each points at in the square, by seat: null while nobody is asked to there. */
	Map<Integer, Integer> inTheSquare() {
		return game.phase().isNight() ? null : game.currentPointing().map(Pointing::fingers).orElse(null);
	}

	/** The seconds left of the countdown; 0 while none runs. */
	int secondsLeft() {
		return (countdown + VoteClock.TICKS_PER_SECOND - 1) / VoteClock.TICKS_PER_SECOND;
	}

	/** Who babysits, once it has been chosen tonight, for whoever pointed at them: "Dan babysits"; "" before. */
	String whoBabysits() {
		return comesOfIt.tonightsBabysitter().map(chosen -> chosen.name() + " babysits").orElse("");
	}

	/** The same after this pointing; "" too when it was about something else. */
	private String whoBabysits(Pointing pointing) {
		return pointing.decides() == Pointing.Decides.WHO_BABYSITS ? whoBabysits() : "";
	}

	/** What a player's grimoire has of it, or null. */
	Snapshot.Pointing seenBy(Seat seat) {
		if (closeTheirEyes.contains(seat.id()) && game.phase().isNight()) {
			return new Snapshot.Pointing("Close your eyes", whoBabysits(over), 0, true, false, List.of(), Map.of(), null);
		}
		if (!sees(seat)) {
			return null;
		}
		Pointing pointing = current();
		boolean mine = pointing.pointers().contains(seat.id());
		return new Snapshot.Pointing(title(pointing), pointing.isFrozen() ? count(pointing) : "Click a player", secondsLeft(), pointing.isFrozen(),
			mine, pointing.among(), pointing.fingers(), null);
	}

	/** What the Storyteller's has, or null. */
	Snapshot.Pointing storytellers() {
		if (game.currentPointing().isEmpty()) {
			return null;
		}
		Pointing pointing = current();
		if (!pointing.isFrozen()) {
			List<Integer> here = pointing.pointers().stream().filter(id -> game.seat(id).isConnected()).toList();
			return new Snapshot.Pointing(title(pointing), here.stream().filter(pointing.fingers()::containsKey).count() + " of " + here.size() + " point",
				secondsLeft(), false, false, pointing.among(), pointing.fingers(), null);
		}
		return new Snapshot.Pointing(result(pointing), count(pointing), 0, true, false, pointing.among(), pointing.fingers(), outcome());
	}

	// ======================================================= its words

	/** The same in as few words as say it, over the table: between which two a contest is can be seen there. */
	private String title(Pointing pointing) {
		return pointing.decides() == Pointing.Decides.WHO_WINS ? "Who wins?" : question(pointing);
	}

	/** What they are asked: "Who dies?". */
	String question(Pointing pointing) {
		return switch (pointing.decides()) {
			case WHO_DIES -> "Who dies?";
			case WHO_WINS -> "Who wins: " + pointing.among().stream().map(this::name).collect(Collectors.joining(" or ")) + "?";
			case WHO_BABYSITS -> "Who babysits?";
			case ANYTHING -> "Everyone points";
		};
	}

	/** How many point at each, the most first: "3 point at Ann, 2 at Bob"; or "Ann and Bob, 3 each". */
	String count(Pointing pointing) {
		// (In the circle's order among those with as many.)
		List<Map.Entry<Integer, Integer>> counts = new ArrayList<>(pointing.count().entrySet());
		if (counts.isEmpty()) {
			return "Nobody points";
		}
		counts.sort(Map.Entry.<Integer, Integer>comparingByValue().reversed());
		int most = counts.getFirst().getValue();
		if (counts.size() == 2 && counts.getLast().getValue() == most) {
			return name(counts.getFirst().getKey()) + " and " + name(counts.getLast().getKey()) + ", " + most + " each";
		}
		List<String> words = new ArrayList<>();
		for (Map.Entry<Integer, Integer> one : counts) {
			words.add(one.getValue() + (words.isEmpty() ? one.getValue() == 1 ? " points" : " point" : "") + " at " + name(one.getKey()));
		}
		return String.join(", ", words);
	}

	/** What the Storyteller reads once it is frozen: whatever is out of the ordinary in it, or else what was asked. */
	private String result(Pointing pointing) {
		return switch (comesOfIt.result(pointing)) {
			case BlastAndPointing.Result.Nobody() -> "Nobody points";
			case BlastAndPointing.Result.Undecided() -> switch (pointing.decides()) {
				case WHO_DIES -> "A tie";
				case WHO_WINS -> "A tie: evil wins";
				case WHO_BABYSITS -> "They don't agree";
				case ANYTHING -> question(pointing);
			};
			case BlastAndPointing.Result.One(var seat, var dead, var spared) -> switch (pointing.decides()) {
				case WHO_DIES -> dead ? seat.name() + " is dead already" : !spared.isEmpty() ? seat.name() + " (" + spared + "!)" : question(pointing);
				case WHO_WINS -> seat.name() + " won";
				case WHO_BABYSITS -> dead ? seat.name() + " is dead: good wins" : question(pointing);
				case ANYTHING -> question(pointing);
			};
		};
	}

	/** What comes of it, as the one button that does it; null when nothing does. */
	private Snapshot.Outcome outcome() {
		return comesOfIt.outcome().map(suggestion -> new Snapshot.Outcome(suggestion.id(), switch (suggestion.effect()) {
			case Suggestion.DeclareWin win -> win.team() == Team.GOOD ? "Good won" : "Evil won";
			case Suggestion.PlaceToken token -> name(token.seatId()) + " babysits";
			case Suggestion.Kill kill -> name(kill.seatId()) + " dies";
			default -> suggestion.text();
		}, suggestion.effect() instanceof Suggestion.DeclareWin)).orElse(null);
	}

	/** What everyone who is asked reads in the chat as it begins. */
	String asking(Pointing pointing) {
		String how = "click a player in your grimoire";
		return question(pointing) + (game.phase().isNight() ? " Point at somebody: " + how + ". You see whom the others point at."
			: (pointing.decides() == Pointing.Decides.ANYTHING ? ":" : " Everyone points,") + " the dead too: " + how
				+ ", or look at one and use your hand item. It costs no vote.");
	}

	/** The boss bar while they do, by day: how it is done, and then what it has come to. */
	Controller.Bar bar() {
		if (inTheSquare() == null) {
			return null;
		}
		String words = current().isFrozen() ? count(current()) : question(current()) + " Look at a player and use your hand item";
		return new Controller.Bar(words, countdown > 0 ? countdown / (float) (COUNTDOWN * VoteClock.TICKS_PER_SECOND) : 1f, "vote");
	}

	private String name(int seatId) {
		return game.seat(seatId).name();
	}
}
