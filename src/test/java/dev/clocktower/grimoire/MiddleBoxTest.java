package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.clocktower.action.Action;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.server.Actor;
import dev.clocktower.snapshot.Snapshot;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The box in the middle of the table, in real games: what it says and offers while the town votes, and while players point at players. */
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

	/** Its buttons: "[Countdown]* [Freeze] [Cancel]!", with a star on the lit one, "!" on a red one and "-" on a greyed one. */
	private static String read(MiddleBox box) {
		return box.buttons().stream().map(button -> "[" + button.words() + "]" + switch (button.look()) {
			case MAIN -> "*";
			case PLAIN -> "";
			case DANGER -> "!";
		} + (button.does() == null ? "-" : "")).collect(Collectors.joining(" "));
	}

	private static Gestures.Does send(Action action) {
		return new Gestures.Does.Send(action);
	}

	private static void as(Table t, int seat, Action action) {
		t.controller().handleAction(t.players().get(seat - 1), action);
	}

	/** The first day of seven players, with everyone who raises a hand or points here. */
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
		assertFalse(box.givesWay(), "it is as wide as its two lines");
		as(t, 2, new Action.Vote(true));
		assertEquals("Notch nominated Papa  ✋ 1", box(t).line().whole());

		t.act(new Action.StartClock(false));
		box = box(t);
		assertEquals(3, box.countdown());
		assertTrue(box.alone(), "the number has the box to itself");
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

	// ------------------------------------------------------------ players pointing

	/** The Boomdandy has exploded: Notch, TheOneAndOnly and the Imp in seat 5 are alive, and everyone is asked to point. */
	private static Table theyPoint() {
		Table t = aDay("washerwoman", "empath", "chef", "boomdandy", "imp");
		t.act(new Action.Execute(4, false, null));
		t.act(new Action.ApplySuggestion(t.state().suggestions().getFirst().id(), List.of(1, 2, 5)));
		t.act(new Action.StartPointing("boomdandy", List.of()));
		return t;
	}

	@Test
	void pointingIsRunFromThreePlacesThatStayWhereTheyAre() {
		Table t = theyPoint();
		MiddleBox box = box(t);
		assertEquals("Who dies?", box.title());
		assertEquals("0 of 5 point", box.line().whole());
		assertEquals("[Countdown]* [Freeze] [Cancel]!", read(box));
		assertEquals(send(new Action.CountDownPointing()), box.space());
		assertTrue(box.givesWay(), "it is no wider than its buttons, so they stay where they are");
		List<String> places = box.buttons().stream().map(MiddleBox.Button::widest).toList();

		t.act(new Action.CountDownPointing());
		box = box(t);
		assertEquals(10, box.countdown());
		assertFalse(box.alone(), "how many point is still read under it");
		assertEquals("[Countdown]*- [Freeze] [Cancel]!", read(box));
		assertNull(box.space());
		assertEquals(places, box.buttons().stream().map(MiddleBox.Button::widest).toList());

		as(t, 1, new Action.Point(5));
		as(t, 3, new Action.Point(5));
		as(t, 5, new Action.Point(2));
		t.act(new Action.FreezePointing());
		box = box(t);
		assertEquals("2 point at Dinnerbone, 1 at TheOneAndOnly", box.line().whole());
		assertEquals("[Dinnerbone dies]* [Point again] [Close]", read(box));
		assertEquals(send(new Action.ApplySuggestion(t.state().pointing().outcome().suggestion())), box.space());
		assertEquals(places, box.buttons().stream().map(MiddleBox.Button::widest).toList(), "whatever it comes to say");
		assertTrue(places.getFirst().length() >= "TheOneAndOnly dies".length(), "there is room for the longest name");
		assertEquals(List.of(), NightButtons.suggested(t.state()), "what comes of it is in the box, and not in the panel too");

		t.act(new Action.PointAgain());
		as(t, 3, new Action.Point(2));
		as(t, 5, new Action.Point(null));
		t.act(new Action.FreezePointing());
		box = box(t);
		assertEquals("A tie", box.title());
		assertEquals("[Countdown]- [Point again] [Close]*", read(box));
		assertEquals(send(new Action.ClosePointing()), box.space());
	}

	/** The pointing that was suggested has begun, wherever it was begun from. Called off, it is still to come; closed once it was frozen, it is not. */
	@Test
	void aPointingBegunFromTheMenuIsTheOneThatWasSuggested() {
		Table t = theyPoint();
		assertEquals(List.of(), t.state().suggestions());
		t.act(new Action.ClosePointing());
		assertEquals(List.of("Everyone points at who dies"), t.state().suggestions().stream().map(Snapshot.Suggestion::text).toList());
		t.act(new Action.StartPointing("boomdandy", List.of()));
		t.act(new Action.FreezePointing());
		t.act(new Action.ClosePointing());
		assertEquals(List.of(), t.state().suggestions());
	}

	@Test
	void whoeverPointsReadsWhatToDo() {
		Table t = theyPoint();
		MiddleBox box = boxOf(t, 3);
		assertEquals("Who dies?", box.title());
		assertEquals("Click a player", box.line().whole());
		assertEquals("", read(box));
		assertNull(box.space());
		assertTrue(box.givesWay());
		as(t, 1, new Action.Point(5));
		t.act(new Action.FreezePointing());
		assertEquals("1 points at Dinnerbone", boxOf(t, 3).line().whole());
	}

	/** What comes of a contest is the end of the game: it is there to click, and the space bar, which counted down to it, does nothing. */
	@Test
	void theSpaceBarNeverEndsTheGameAfterAContest() {
		Table t = aDay("washerwoman", "empath", "chef", "poisoner", "imp");
		t.act(new Action.AddFabled("fiddler"));
		t.act(new Action.StartPointing("fiddler", List.of(5, 2)));
		as(t, 1, new Action.Point(2));
		assertEquals(send(new Action.CountDownPointing()), box(t).space());
		t.act(new Action.CountDownPointing());
		for (int tick = 0; tick < 200; tick++) {
			t.controller().tick();
		}
		MiddleBox box = box(t);
		assertEquals("TheOneAndOnly won", box.title(), "it has frozen by itself");
		assertEquals("[Good won]* [Point again] [Close]", read(box));
		assertEquals(new Gestures.Does.Nothing(), box.space(), "the key is used up");

		// Nor where nobody has won it: that is evil's.
		t.act(new Action.PointAgain());
		as(t, 3, new Action.Point(5));
		t.act(new Action.FreezePointing());
		assertEquals("A tie: evil wins", box(t).title());
		assertEquals("[Evil won]* [Point again] [Close]", read(box(t)));
		assertEquals(new Gestures.Does.Nothing(), box(t).space());
		assertEquals(Phase.DAY, t.state().phase());
		t.act(((Gestures.Does.Send) box(t).buttons().getFirst().does()).action());
		assertEquals(Phase.ENDED, t.state().phase(), "a click ends it");
	}

	@Test
	void inTheNightTheMinionsAreFrozenFirstOfAll() {
		Table t = Nights.lilMonstasLine();
		List<Integer> minions = t.state().evilInfo().minions().seats();
		t.act(new Action.StartPointing("lilmonsta", List.of()));
		MiddleBox box = box(t);
		assertEquals("Who babysits?", box.title());
		assertEquals("[Countdown] [Freeze]* [Cancel]!", read(box));
		assertEquals(send(new Action.FreezePointing()), box.space());
		Actor other = t.players().get(t.state().seats().stream().map(Snapshot.Seat::id).filter(id -> !minions.contains(id)).findFirst().orElseThrow() - 1);
		assertTrue(MiddleBox.of(t.sent().latest(other.id())).isEmpty(), "nobody else is to know that they are awake");

		as(t, minions.getFirst(), new Action.Point(minions.getFirst()));
		as(t, minions.getLast(), new Action.Point(minions.getLast()));
		t.act(new Action.FreezePointing());
		assertEquals("They don't agree", box(t).title());
		assertEquals("[Choose…]* [Point again] [Close]", read(box(t)));
		assertEquals(new Gestures.Does.ChooseBabysitter(), box(t).space());

		t.act(new Action.Babysits(minions.getFirst()));
		assertTrue(MiddleBox.of(t.state()).isEmpty(), "chosen by the Storyteller: they have nothing more to point at");
		MiddleBox closing = boxOf(t, minions.getFirst());
		assertEquals("Close your eyes", closing.title());
		assertEquals(t.state().seats().get(minions.getFirst() - 1).name() + " babysits", closing.line().whole());
		assertEquals("", read(closing));
		assertNotNull(t.state().nightSheet().stream().filter(step -> step.key().equals(NightStep.characterKey(-1, "lilmonsta")) && step.chosen()).findFirst().orElse(null));
	}
}
