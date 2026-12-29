package dev.clocktower.grimoire;

import dev.clocktower.action.Action;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The box in the middle of the table while the town decides something together: a vote, or players pointing at players. Two
 * lines, a number that counts down, and buttons. What it says and offers is worked out here, from the state of whoever's
 * grimoire it is; the screen only draws it.
 *
 * @param title     the first line
 * @param tick      something to switch at the end of that line; null for none
 * @param line      the second line, smaller
 * @param countdown the seconds counted down; 0 while none are
 * @param alone     whether that number has the box to itself; else it takes the first line's place
 * @param buttons   its buttons, in their places
 * @param space     what the space bar does: what the main button does; for a voter, whose lit button is the hand they have,
 *                  the other hand. Null for nothing
 */
public record MiddleBox(String title, Tick tick, Line line, int countdown, boolean alone, List<Button> buttons, Gestures.Does space) {
	public MiddleBox {
		buttons = List.copyOf(buttons);
	}

	/**
	 * Whether what it says is on the tokens too: its words give way then, to the tokens and to its buttons, which stay where
	 * they are whatever it comes to say.
	 */
	public boolean givesWay() {
		return !alone;
	}

	/**
	 * A line that may name two players: where it is too long, it is the names that give way.
	 *
	 * @param first  the first name, or all there is of the line
	 * @param verb   what goes between the two; "" for none
	 * @param second the second name, which gives way last
	 * @param end    what is after them, and stays whole
	 */
	public record Line(String first, String verb, String second, String end) {
		private static Line of(String words) {
			return new Line(words, "", "", "");
		}

		/** All of it. */
		public String whole() {
			return first + verb + second + end;
		}
	}

	/** Something at the end of the first line that is on or off, and is switched with a click. */
	public record Tick(String words, boolean on, String tip, Action action) {
	}

	/** How a button is drawn. */
	public enum Look {
		/** The next thing to do; the space bar does it. */
		MAIN, PLAIN,
		/** Something that can't be taken back, or stops what is going on. */
		DANGER
	}

	/**
	 * A button.
	 *
	 * @param does   what it does; null: it is there, greyed (what has done its work stays where it was)
	 * @param tip    its tooltip, or null
	 * @param widest the longest words its place will hold meanwhile: it is that wide from the start, and stays where it is
	 */
	public record Button(String words, Look look, Gestures.Does does, String tip, String widest) {
		private static Button of(String words, Look look, Action action) {
			return new Button(words, look, action == null ? null : new Gestures.Does.Send(action), null, words);
		}

		private Button as(Look other) {
			return new Button(words, other, does, tip, widest);
		}

		private Button tip(String words) {
			return new Button(this.words, look, does, words, widest);
		}

		private Button room(String forThese) {
			return new Button(words, look, does, tip, forThese);
		}
	}

	/** What the main button does now; null for nothing. */
	private static Gestures.Does main(List<Button> buttons) {
		return buttons.stream().filter(button -> button.look() == Look.MAIN && button.does() != null).map(Button::does).findFirst().orElse(null);
	}

	/** The box for this state; empty while there is nothing for the town to decide together. */
	public static Optional<MiddleBox> of(Snapshot state) {
		if (state.pointing() != null) {
			return Optional.of(pointing(state, state.pointing()));
		}
		return state.vote() == null ? Optional.empty() : Optional.of(vote(state, state.vote()));
	}

	private static String name(Snapshot state, int seat) {
		return state.seats().stream().filter(at -> at.id() == seat).map(Snapshot.Seat::name).findFirst().orElse("Seat " + seat);
	}

	// ======================================================= a vote

	/**
	 * A vote: the majority, who nominated whom, and the hands up, or the votes the clock has counted. The Storyteller runs it
	 * from here, as in the app: the clock with its countdown or at once, the count as it stands, or no vote at all. A player
	 * has two hands: the one that is theirs now stands out.
	 */
	private static MiddleBox vote(Snapshot state, Snapshot.Vote vote) {
		boolean storyteller = state.role() == Snapshot.Role.STORYTELLER;
		boolean exile = vote.kind() == Nomination.Kind.EXILE;
		Snapshot.Clock clock = vote.clock();
		// (A player doesn't see how many hands are up in a secret vote, nor that it is being kept from them that some are.)
		String end = vote.secret() && !storyteller ? " in secret" : "  ✋ " + (clock == null ? vote.hands().size() : vote.counted());
		Line line = new Line(name(state, vote.nominator()), exile ? " exiles " : " nominated ", name(state, vote.nominee()), end);
		List<Button> buttons = new ArrayList<>();
		Gestures.Does space = null;
		if (storyteller) {
			if (clock == null) {
				buttons.add(Button.of("Countdown", Look.MAIN, new Action.StartClock(false)));
				buttons.add(Button.of("Start", Look.PLAIN, new Action.StartClock(true)));
				buttons.add(Button.of("Count now", Look.PLAIN, new Action.CloseVote()));
			}
			buttons.add(Button.of("Cancel vote", Look.DANGER, new Action.CancelVote()));
			space = main(buttons);
		} else if (state.role() == Snapshot.Role.PLAYER && !vote.myVoteLocked() && vote.canVote()) {
			boolean up = vote.myHand();
			buttons.add(Button.of("✋ Down", up ? Look.PLAIN : Look.MAIN, new Action.Vote(false)));
			buttons.add(Button.of("✋ Up", up ? Look.MAIN : Look.PLAIN, new Action.Vote(true)));
			space = new Gestures.Does.Send(new Action.Vote(!up));
		}
		Tick secret = vote.hiddenBy() == null ? null
			: new Tick("Secret", vote.secret(), vote.hiddenBy().isEmpty() ? null : vote.hiddenBy(), new Action.SetVoteSecret(!vote.secret()));
		int threshold = state.threshold();
		return new MiddleBox("Majority is " + threshold + " vote" + (threshold == 1 ? "" : "s"), secret, line, clock == null ? 0 : clock.countdown(), true, buttons,
			space);
	}

	// ======================================================= pointing

	/**
	 * Players pointing at players. The Storyteller's three buttons keep their places from the beginning to the end: what has
	 * done its work is greyed where it is, or makes way for what is next.
	 */
	private static MiddleBox pointing(Snapshot state, Snapshot.Pointing pointing) {
		List<Button> buttons = state.role() == Snapshot.Role.STORYTELLER ? pointingButtons(state, pointing) : List.of();
		// (The space bar never ends the game: that takes a click.)
		boolean ends = pointing.outcome() != null && pointing.outcome().ends();
		return new MiddleBox(pointing.title(), null, Line.of(pointing.line()), pointing.countdown(), false, buttons, ends ? new Gestures.Does.Nothing() : main(buttons));
	}

	private static List<Button> pointingButtons(Snapshot state, Snapshot.Pointing pointing) {
		boolean night = state.phase() != null && state.phase().isNight();
		boolean frozen = pointing.frozen();
		// (By day the countdown is what everyone waits for; the Minions, who see each other's fingers, need none.)
		String widest = widestOutcome(state, night);
		Button first;
		if (!frozen) {
			first = Button.of("Countdown", night ? Look.PLAIN : Look.MAIN, pointing.countdown() > 0 ? null : new Action.CountDownPointing());
		} else if (pointing.outcome() != null) {
			first = Button.of(pointing.outcome().button(), Look.MAIN, new Action.ApplySuggestion(pointing.outcome().suggestion()));
		} else if (night) {
			first = new Button("Choose…", Look.MAIN, new Gestures.Does.ChooseBabysitter(), "They don't agree: you choose", "Choose…");
		} else {
			first = Button.of("Countdown", Look.PLAIN, null);
		}
		Button second = frozen ? Button.of("Point again", Look.PLAIN, new Action.PointAgain()).tip("They still point as now, and may change their mind")
			: Button.of("Freeze", night ? Look.MAIN : Look.PLAIN, new Action.FreezePointing());
		Button third = Button.of(frozen ? "Close" : "Cancel", frozen ? Look.PLAIN : Look.DANGER, new Action.ClosePointing())
			.tip(frozen ? "Nothing comes of it" : null);
		boolean nothingComes = frozen && pointing.outcome() == null && !night;
		return List.of(first.room(widest), second.room("Point again"), nothingComes ? third.as(Look.MAIN).room("Cancel") : third.room("Cancel"));
	}

	/** The longest words the first button may come to hold: whoever has the longest name dies, or babysits. */
	private static String widestOutcome(Snapshot state, boolean night) {
		String longest = state.seats().stream().map(Snapshot.Seat::name).max((a, b) -> Integer.compare(a.length(), b.length())).orElse("");
		return night ? longest + " babysits" : state.phase() == Phase.DAY ? longest + " dies" : "Countdown";
	}
}
