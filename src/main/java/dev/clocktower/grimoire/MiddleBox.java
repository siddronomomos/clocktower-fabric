package dev.clocktower.grimoire;

import dev.clocktower.action.Action;
import dev.clocktower.core.Nomination;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The box in the middle of the table while the town votes. Two lines, a number that counts down, and buttons. What it says
 * and offers is worked out here, from the state of whoever's grimoire it is; the screen only draws it.
 *
 * @param title     the first line
 * @param tick      something to switch at the end of that line; null for none
 * @param line      the second line, smaller
 * @param countdown the seconds counted down, which have the box to themselves; 0 while none are
 * @param buttons   its buttons, in their places
 * @param space     what the space bar does: what the main button does; for a voter, whose lit button is the hand they have,
 *                  the other hand. Null for nothing
 */
public record MiddleBox(String title, Tick tick, Line line, int countdown, List<Button> buttons, Gestures.Does space) {
	public MiddleBox {
		buttons = List.copyOf(buttons);
	}

	/**
	 * A line that names two players: where it is too long, it is the names that give way.
	 *
	 * @param first  the first name
	 * @param verb   what goes between the two
	 * @param second the second name, which gives way last
	 * @param end    what is after them, and stays whole
	 */
	public record Line(String first, String verb, String second, String end) {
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

	/** A button, and what it does. */
	public record Button(String words, Look look, Gestures.Does does) {
		private static Button of(String words, Look look, Action action) {
			return new Button(words, look, new Gestures.Does.Send(action));
		}
	}

	/** What the main button does; null for nothing. */
	private static Gestures.Does main(List<Button> buttons) {
		return buttons.stream().filter(button -> button.look() == Look.MAIN).map(Button::does).findFirst().orElse(null);
	}

	/** The box for this state; empty while there is no vote. */
	public static Optional<MiddleBox> of(Snapshot state) {
		return state.vote() == null ? Optional.empty() : Optional.of(vote(state, state.vote()));
	}

	private static String name(Snapshot state, int seat) {
		return state.seats().stream().filter(at -> at.id() == seat).map(Snapshot.Seat::name).findFirst().orElse("Seat " + seat);
	}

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
		return new MiddleBox("Majority is " + threshold + " vote" + (threshold == 1 ? "" : "s"), secret, line, clock == null ? 0 : clock.countdown(), buttons, space);
	}
}
