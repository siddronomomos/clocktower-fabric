package dev.clocktower.server;

import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PhaseChange;
import dev.clocktower.core.TownView;
import dev.clocktower.core.VoteClock;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.DayTimer.Part;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The day: discussion (players walk around and talk, privately or publicly), then nominations (everyone stays
 * seated), then dusk. It keeps the part of the day and its timer, the voting clock while it goes round, the numbers the
 * clock counted, and the hands raised to speak.
 *
 * <p>It tells the town what happens through the game's announcements, and shows nothing itself: {@link #tick} returns
 * what happened, as {@link VoteClock#tick} does, for the controller to play the sounds and seat the players.
 */
final class Day {
	/** Something that happened in a tick. */
	sealed interface Event {
		/** Ten seconds are left on the timer. */
		record TenSecondsLeft() implements Event {
		}

		/** The timer ran out, and the town has been told; when it was the discussion's, nominations are open now. */
		record TimeUp(boolean nominationsOpen) implements Event {
		}

		/** Another second of this part of the day: the time left shows anew, and during nominations players stay seated. */
		record Second() implements Event {
		}

		/** Something the voting clock did, for the town to see at once. */
		sealed interface Clock extends Event {
		}

		/** A second of the countdown before the hand sets off. */
		record Countdown(int secondsLeft) implements Clock {
		}

		/** The hand starts moving to a voter, the {@code index}th in the voting order (0: it sets off). */
		record HandMoves(int index, int seatId) implements Clock {
		}

		/** The hand reached a voter and locked their vote in: counted if their hand was up. */
		record Locked(int seatId, boolean counted) implements Clock {
		}

		/** The hand is back at the nominee: the vote is counted and closed. */
		record Counted() implements Clock {
		}

		/** The vote was gone from under the clock, which stopped. */
		record Stopped() implements Clock {
		}

		/** Something it did in a vote that is secret: for the Storyteller alone. */
		record InSecret(Clock what) implements Event {
		}
	}

	/**
	 * What the town sees of a day: its part and timer (on their screens, in the middle of the circle and in the boss bar),
	 * the last count's numbers and the hands up to speak.
	 */
	private record Seen(Snapshot.DayTimer timer, String text, Controller.Bar bar, Map<Integer, Integer> count, Set<Integer> hands) {
	}

	private final Game game;
	private final Supplier<Settings> settings;

	/** The part of the day; null before the first day. In the night it is the last day's: nothing is timed then ({@link #tick}). */
	private Part part;
	/** Ticks left on the timer: -1 for no time limit, 0 once the time is up. */
	private int timerTicks = -1;
	/** How long the timer was set for, in ticks, for the boss bar's progress. */
	private int timerTotal = -1;
	/** The timer's name in the boss bar, set by the Storyteller; null for "Discussion" / "Nominations". */
	private String timerName;
	/** Ticks since this part of the day began. */
	private int partTicks;
	/**
	 * What the town still sees of the day, from dusk, or from an execution that something is still to come of, until it knows
	 * of that ({@link #changeSeen}): at once, or once it has seen how the day's execution ended, and by then even the next
	 * day may have broken. The Storyteller has that at once.
	 */
	private Seen asItWas;
	/** The voting clock, while it runs. */
	private VoteClock clock;
	/**
	 * The numbers the clock showed above each voter, kept after the vote is counted so everyone can see who voted, until
	 * the next vote or the end of the day.
	 */
	private Map<Integer, Integer> lastCount = Map.of();
	/** Whether those are the Storyteller's alone to see: the vote was secret. */
	private boolean countIsSecret;
	/** Players whose hand is up while no vote is open: they want to speak. The Storyteller sees it. Each phase has its own. */
	private Set<Integer> wantsToSpeak = new LinkedHashSet<>();

	Day(Game game, Supplier<Settings> settings) {
		this.game = game;
		this.settings = settings;
	}

	// ======================================================= what it shows

	/**
	 * The part of the day and the seconds left on its timer (-1: no limit), for the Storyteller's screens; null once it
	 * isn't day for the town.
	 */
	Snapshot.DayTimer timer() {
		return isDay() ? timer(standsStill()) : null;
	}

	private Snapshot.DayTimer timer(boolean still) {
		return part == null ? null : new Snapshot.DayTimer(part, secondsLeft(), still);
	}

	/** Whether the day's timer waits: while they watch an execution, or point. */
	private boolean standsStill() {
		return game.townIsWatching() || game.currentPointing().isPresent();
	}

	/** The same for everyone else's. */
	Snapshot.DayTimer townTimer() {
		return asItWas != null ? asItWas.timer() : timer();
	}

	/** Whether it is day for the town, and this day's part and timer with it. */
	private boolean isDay() {
		return part != null && game.publicPhase() == Phase.DAY;
	}

	/** Whether nominations are open: everyone stays seated until dusk. */
	boolean nominationsOpen() {
		return isDay() && part == Part.NOMINATIONS;
	}

	/** Whether the time for nominations is up: a nomination now is a warning the Storyteller can override. */
	boolean nominationTimeIsUp() {
		return nominationsOpen() && timerTicks == 0;
	}

	/** What the middle of the circle says while no vote is open: "Discussion 4:32", "Nominations: time's up" or "Day 2". */
	String text() {
		if (asItWas != null) {
			return asItWas.text();
		}
		if (part == null || part == Part.AFTERWARDS && timerTicks < 0) {
			return "Day " + game.townView().day();
		}
		if (timerTicks < 0) {
			return title(part);
		}
		return timerTicks > 0 ? title(part) + " " + time(secondsLeft()) : part == Part.AFTERWARDS ? "Time's up" : title(part) + ": time's up";
	}

	/**
	 * The boss bar at the top of everyone's screen, or null when nothing is timed: the voting clock while it goes round,
	 * or the day's timer while it counts down (named by the Storyteller).
	 */
	Controller.Bar bar() {
		if (game.publicPhase() != Phase.DAY) {
			return null;
		}
		if (asItWas != null) {
			return asItWas.bar();
		}
		TownView town = game.townView();
		TownView.Vote vote = town.vote();
		if (clock != null && vote != null) {
			String what = (vote.secret() ? "Secret vote on " : "Vote on ") + game.seat(vote.nominee()).name();
			if (clock.countdownLeft() > 0) {
				return new Controller.Bar(what + " in " + clock.countdownLeft(), 1f, "vote");
			}
			int size = Math.max(1, clock.order().size());
			return new Controller.Bar(vote.secret() ? what : what + ": " + vote.count() + " vote" + (vote.count() == 1 ? "" : "s") + ", "
				+ town.votesNeeded() + " needed", 1f - Math.min(size, clock.index()) / (float) size, "vote");
		}
		return timerBar();
	}

	private Controller.Bar timerBar() {
		if (part == null || timerTicks <= 0) {
			return null;
		}
		String name = timerName != null ? timerName : title(part);
		return new Controller.Bar(name + " " + time(secondsLeft()), timerTotal > 0 ? timerTicks / (float) timerTotal : 1f,
			title(part).toLowerCase(Locale.ROOT));
	}

	/** The voting clock while it goes round, for the screens and the circle to draw; null otherwise. */
	VoteClock voteClock() {
		return clock;
	}

	/**
	 * The number above each voter the clock counted: what the vote had come to with them ({@link Game#runningCount}), in
	 * the vote being counted, or the last one counted, until the next vote or the end of the day.
	 */
	Map<Integer, Integer> voteNumbers() {
		return game.currentVote().isPresent() ? game.runningCount() : lastCount.isEmpty() && asItWas != null ? asItWas.count() : lastCount;
	}

	/** The same as the town sees them: none of a secret vote, while it is counted or after. */
	Map<Integer, Integer> townNumbers() {
		if (game.currentVote().isEmpty() && asItWas != null) {
			return asItWas.count();
		}
		return game.currentVote().map(Nomination::isSecret).orElse(countIsSecret) ? Map.of() : voteNumbers();
	}

	/** Whether a player's hand is up to speak. */
	boolean wantsToSpeak(int seatId) {
		return hands().contains(seatId);
	}

	private Set<Integer> hands() {
		return asItWas != null ? asItWas.hands() : wantsToSpeak;
	}

	// ======================================================= the parts of the day

	/**
	 * Dawn or dusk ({@code change}): what the last phase left goes (the voting clock, the counted votes' numbers, the
	 * hands up to speak). A day begins with discussion, with no timer until the Storyteller sets one. A dusk leaves its part
	 * and the timer, which are there for as long as it is that day for the town ({@link #changeSeen}).
	 */
	void newPhase(PhaseChange change) {
		if (change instanceof PhaseChange.Dusk) {
			staysAsItWas();
		}
		wantsToSpeak = new LinkedHashSet<>();
		clock = null;
		lastCount = Map.of();
		if (change instanceof PhaseChange.Dawn) {
			begin(Part.DISCUSSION, 0);
			game.announce("Talk to anyone, privately or publicly.");
		}
	}

	/** The town knows what phase it is by now. */
	void changeSeen() {
		asItWas = null;
	}

	/** The Storyteller ends the discussion early. */
	void startNominations() {
		if (game.phase() != Phase.DAY) {
			throw new GameRuleException("Nominations happen during the day.");
		}
		if (part == Part.NOMINATIONS) {
			throw new GameRuleException("Nominations are already open.");
		}
		openNominations();
	}

	/** Nominations open, timed as the settings say, and the town is told to take their seats. */
	private void openNominations() {
		int seconds = settings.get().day().nominationSeconds();
		begin(Part.NOMINATIONS, seconds);
		game.announce("Nominations are open" + (seconds > 0 ? " (" + duration(seconds) + ")" : "") + ". Take your seats.");
	}

	/**
	 * The day's execution has taken place, and something is still to come of it: until dusk nothing is timed but what the
	 * Storyteller times. The town still sees the day as it was, for as long as it watches how the execution ends.
	 */
	void goesOnUntimed() {
		if (part == Part.AFTERWARDS) {
			return;
		}
		if (game.townIsWatching()) {
			staysAsItWas();
		}
		begin(Part.AFTERWARDS, 0);
	}

	/** To the town the day is as it is now until it knows more ({@link #changeSeen}). */
	private void staysAsItWas() {
		if (asItWas == null) {
			asItWas = new Seen(timer(true), text(), timerBar(), townNumbers(), wantsToSpeak);
		}
	}

	/** A part of the day begins, timed for {@code seconds} (0: no time limit). */
	private void begin(Part newPart, int seconds) {
		part = newPart;
		timerTicks = seconds > 0 ? seconds * VoteClock.TICKS_PER_SECOND : -1;
		timerTotal = timerTicks;
		timerName = null;
		partTicks = 0;
	}

	/** The Storyteller sets how long is left of this part of the day (0 = no time limit). */
	void setTimer(int seconds) {
		if (game.phase() != Phase.DAY || part == null) {
			throw new GameRuleException("The timer is for the day.");
		}
		if (seconds < 0 || seconds > 3600) {
			throw new GameRuleException("Choose a time from 0 to 60 minutes.");
		}
		timerTicks = seconds == 0 ? -1 : seconds * VoteClock.TICKS_PER_SECOND;
		timerTotal = timerTicks;
		String forWhat = part == Part.AFTERWARDS ? "" : " for " + title(part).toLowerCase(Locale.ROOT);
		game.announce((seconds == 0 ? "No time limit" : duration(seconds) + " left") + forWhat + ".");
	}

	/** The Storyteller names the timer in the boss bar, blank for its usual name. Returns the name (null: the usual one). */
	String nameTimer(String name) {
		String trimmed = name == null ? "" : name.strip();
		if (trimmed.length() > 40) {
			throw new GameRuleException("Keep the timer's name under 40 letters.");
		}
		timerName = trimmed.isEmpty() ? null : trimmed;
		return timerName;
	}

	// ======================================================= votes

	/**
	 * A nomination was recorded: the last vote's numbers and the hands up to speak come down (a raised hand is a vote
	 * now), and one made while the town still talks opens the nominations, with no announcement of its own.
	 */
	void nominated() {
		voteOpened();
		if (part == Part.DISCUSSION) {
			begin(Part.NOMINATIONS, settings.get().day().nominationSeconds());
		}
	}

	/** A call for a Traveller's exile was recorded: the last vote's numbers and the hands up to speak come down. */
	void exileCalled() {
		voteOpened();
	}

	/** Players are asked to point: the last vote's numbers and the hands up to speak come down. */
	void pointingStarts() {
		voteOpened();
	}

	private void voteOpened() {
		lastCount = Map.of();
		wantsToSpeak.clear();
	}

	/** The Storyteller starts the voting clock on the open vote: after the settings' countdown, or at once. */
	void startClock(boolean countdown) {
		Nomination vote = game.currentVote().orElseThrow(() -> new GameRuleException("Nobody has been nominated."));
		if (clock != null) {
			throw new GameRuleException("The clock is already running.");
		}
		Settings.Vote timing = settings.get().vote();
		clock = new VoteClock(game.votingOrder(), timing.moveTicks(), timing.pauseTicks(), countdown ? timing.countdownSeconds() : 0);
		game.announce(vote.isSecret() ? "The vote begins. Close your eyes: nobody sees who raises their hand."
			: "The vote begins. The clock hand starts at " + game.seat(vote.nomineeSeatId()).name()
				+ " and goes clockwise; raise your hand before it reaches you.");
	}

	/** The Storyteller has the vote that is open be secret, or not: as long as the clock hasn't been started on it. */
	void setVoteSecret(boolean secret) {
		if (clock != null) {
			throw new GameRuleException("The vote is being counted already.");
		}
		game.setVoteSecret(secret);
	}

	/** The settings changed: a clock going round takes the new speed from the hand's next move. */
	void settingsChanged() {
		if (clock != null) {
			Settings.Vote timing = settings.get().vote();
			clock.setTiming(timing.moveTicks(), timing.pauseTicks());
		}
	}

	/** The Storyteller closes the vote: it is counted as it stands, and a clock going round stops. */
	void closeVote() {
		clock = null;
		game.closeVote();
	}

	/** The Storyteller cancels the vote: nothing is counted, and a clock going round stops. */
	void cancelVote() {
		clock = null;
		game.cancelVote();
	}

	/** A player has left the game: the voting clock goes on past their place, and their hand is no longer up to speak. */
	void leaves(int seatId) {
		hands().remove(seatId);
		if (clock != null) {
			clock.remove(seatId);
		}
	}

	/** Stops the voting clock where it is: an execution came first, or something went wrong. */
	void stopClock() {
		clock = null;
	}

	// ======================================================= hands up to speak

	/** A player's hand goes up to speak, or comes down again. Returns whether it is up now. */
	boolean toggleHand(int seatId) {
		if (hands().remove(seatId)) {
			return false;
		}
		hands().add(seatId);
		return true;
	}

	/** The Storyteller lowers a hand that was up to speak. */
	void lowerHand(int seatId) {
		hands().remove(seatId);
	}

	// ======================================================= time

	/**
	 * Called once per server tick (20 times a second): runs the timer, for as long as it is day for the town (it stands
	 * still while they watch an execution, or point), then the voting clock.
	 */
	List<Event> tick() {
		List<Event> events = new ArrayList<>();
		tickTimer(events);
		tickClock(events);
		return events;
	}

	private void tickTimer(List<Event> events) {
		if (!isDay() || standsStill()) {
			return;
		}
		partTicks++;
		if (timerTicks > 0) {
			timerTicks--;
			if (timerTicks == 10 * VoteClock.TICKS_PER_SECOND) {
				events.add(new Event.TenSecondsLeft());
			}
			if (timerTicks == 0) {
				boolean discussion = part == Part.DISCUSSION;
				game.announce(part == Part.NOMINATIONS ? "The time for nominations is up." : "Time's up.");
				if (discussion) {
					openNominations();
				}
				events.add(new Event.TimeUp(discussion));
				return;
			}
		}
		if (partTicks % VoteClock.TICKS_PER_SECOND == 0) {
			events.add(new Event.Second());
		}
	}

	private void tickClock(List<Event> events) {
		if (clock == null) {
			return;
		}
		Nomination vote = game.currentVote().orElse(null);
		if (vote == null) {
			clock = null;
			events.add(new Event.Stopped());
			return;
		}
		for (VoteClock.Event event : clock.tick(seatId -> vote.raisedHands().contains(seatId))) {
			Event.Clock did = switch (event) {
				case VoteClock.Event.Countdown c -> new Event.Countdown(c.secondsLeft());
				case VoteClock.Event.Moving m -> new Event.HandMoves(m.index(), m.seatId());
				case VoteClock.Event.Locked l -> {
					game.lockHand(l.seatId());
					yield new Event.Locked(l.seatId(), l.counted());
				}
				case VoteClock.Event.Finished f -> {
					lastCount = game.runningCount();
					countIsSecret = vote.isSecret();
					clock = null;
					game.closeVote();
					yield new Event.Counted();
				}
			};
			events.add(vote.isSecret() ? new Event.InSecret(did) : did);
		}
	}

	private static String title(Part part) {
		return switch (part) {
			case DISCUSSION -> "Discussion";
			case NOMINATIONS -> "Nominations";
			case AFTERWARDS -> "Time left";
		};
	}

	/** Whole seconds left on the timer (rounded up), or -1 for no limit. */
	private int secondsLeft() {
		return timerTicks < 0 ? -1 : (timerTicks + VoteClock.TICKS_PER_SECOND - 1) / VoteClock.TICKS_PER_SECOND;
	}

	/** "4:32". */
	private static String time(int seconds) {
		return seconds / 60 + ":" + String.format(Locale.ROOT, "%02d", seconds % 60);
	}

	/** "5 minutes", or "4:32". */
	private static String duration(int seconds) {
		if (seconds % 60 == 0) {
			int minutes = seconds / 60;
			return minutes + " minute" + (minutes == 1 ? "" : "s");
		}
		return time(seconds);
	}
}
