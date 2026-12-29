package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.clocktower.action.Action;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.snapshot.Snapshot;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The box in the middle of the table, in real games: what it says and offers while the town votes. */
class MiddleBoxTest {
	/** The Storyteller's box; none is an error. */
	private static MiddleBox box(Table t) {
		return box(t.state());
	}

	private static MiddleBox box(Snapshot state) {
		return MiddleBox.of(state).orElseThrow();
	}

	/** The box of the player in that seat. */
	private static MiddleBox boxOf(Table t, int seat) {
		return box(own(t, seat));
	}

	private static Snapshot own(Table t, int seat) {
		return t.sent().latest(t.players().get(seat - 1).id());
	}

	/** Its buttons: "[Countdown]* [Start] [Cancel vote]!", with a star on the lit one and "!" on a red one. */
	private static String read(MiddleBox box) {
		return box.buttons().stream().map(button -> "[" + button.words() + "]" + switch (button.look()) {
			case MAIN -> "*";
			case PLAIN -> "";
			case DANGER -> "!";
		}).collect(Collectors.joining(" "));
	}

	private static Gestures.Does send(Action action) {
		return new Gestures.Does.Send(action);
	}

	private static void as(Table t, int seat, Action action) {
		t.controller().handleAction(t.players().get(seat - 1), action);
	}

	/** The first day of seven players, with everyone who raises a hand here. */
	private static Table aDay(String... characters) {
		Table t = Nights.seated("tb", characters);
		t.act(new Action.Next());
		return t;
	}

	// ------------------------------------------------------------ a vote

	@Test
	void theStorytellerRunsAVoteFromIt() {
		Table t = aDay("washerwoman", "empath", "chef", "monk", "imp");
		assertTrue(MiddleBox.of(t.state()).isEmpty());
		t.act(new Action.Nominate(1, 3));
		MiddleBox box = box(t);
		assertEquals("Majority is 3 votes", box.title());
		assertNull(box.tick(), "nobody in the game makes votes secret");
		assertEquals("Notch nominated Papa  ✋ 0", box.line().whole());
		assertEquals("[Countdown]* [Start] [Count now] [Cancel vote]!", read(box));
		assertEquals(send(new Action.StartClock(false)), box.space());
		as(t, 2, new Action.Vote(true));
		assertEquals("Notch nominated Papa  ✋ 1", box(t).line().whole());

		t.act(new Action.StartClock(false));
		box = box(t);
		assertEquals(3, box.countdown());
		assertEquals("[Cancel vote]!", read(box));
		assertNull(box.space(), "it stops nothing");
	}

	@Test
	void aVotersHandsAreInItAndTheSpaceBarIsTheOtherOne() {
		Table t = aDay("washerwoman", "empath", "chef", "monk", "imp");
		t.act(new Action.Nominate(1, 3));
		assertEquals("[✋ Down]* [✋ Up]", read(boxOf(t, 2)));
		assertEquals(send(new Action.Vote(true)), boxOf(t, 2).space());
		as(t, 2, new Action.Vote(true));
		assertEquals("[✋ Down] [✋ Up]*", read(boxOf(t, 2)));
		assertEquals(send(new Action.Vote(false)), boxOf(t, 2).space());

		t.act(new Action.CancelVote());
		t.act(new Action.Kill(4, false));
		t.act(new Action.TakeGhostVote(4));
		t.act(new Action.Nominate(2, 1));
		assertEquals("", read(boxOf(t, 4)), "a dead player without a vote has no hand to raise");
		assertNull(boxOf(t, 4).space());
	}

	@Test
	void aVoteIsMadeSecretOrOpenInIt() {
		Table t = aDay("washerwoman", "empath", "chef", "organgrinder", "imp");
		t.act(new Action.Nominate(1, 3));
		as(t, 2, new Action.Vote(true));
		MiddleBox box = box(t);
		assertEquals(new MiddleBox.Tick("Secret", true, "Organ Grinder", new Action.SetVoteSecret(false)), box.tick());
		assertEquals("Notch nominated Papa  ✋ 1", box.line().whole(), "the Storyteller sees the hands");
		assertEquals("Notch nominated Papa in secret", boxOf(t, 1).line().whole());
		assertNull(boxOf(t, 1).tick());
		assertEquals("[✋ Down] [✋ Up]*", read(boxOf(t, 2)), "and everyone their own");

		t.act(box.tick().action());
		assertFalse(box(t).tick().on());
		assertEquals(new Action.SetVoteSecret(true), box(t).tick().action());
		assertEquals("Notch nominated Papa  ✋ 0", boxOf(t, 1).line().whole());
	}
}
