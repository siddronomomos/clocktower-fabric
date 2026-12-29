package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.clocktower.action.Action;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.snapshot.Snapshot;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Whom players point at, as the tokens on the table say it, in real games. */
class FingersTest {
	/** The first day of five: the Boomdandy in seat 4 and the Imp in seat 5. */
	private static Table aDay() {
		Table t = Nights.seated("tb", "washerwoman", "empath", "chef", "boomdandy", "imp");
		t.act(new Action.Next());
		return t;
	}

	/** The Boomdandy has exploded, and everyone is asked to point. */
	private static Table theyPoint() {
		Table t = aDay();
		t.act(new Action.Execute(4, false, null));
		t.act(new Action.ApplySuggestion(t.state().suggestions().getFirst().id(), List.of(1, 2, 5)));
		t.act(new Action.StartPointing("boomdandy", List.of()));
		return t;
	}

	private static void points(Table t, int from, Integer at) {
		t.controller().handleAction(t.players().get(from - 1), new Action.Point(at));
	}

	private static Snapshot own(Table t, int seat) {
		return t.sent().latest(t.players().get(seat - 1).id());
	}

	/** The seats that lie in the shade. */
	private static List<Integer> shaded(Snapshot state) {
		Fingers fingers = Fingers.of(state);
		return state.seats().stream().map(Snapshot.Seat::id).filter(fingers::isShaded).toList();
	}

	@Test
	void whileNobodyIsAskedToPointThereIsNothingOfIt() {
		Table t = aDay();
		assertEquals(Fingers.NONE, Fingers.of(t.state()));
		assertEquals(List.of(), shaded(t.state()));
		t = theyPoint();
		t.act(new Action.ClosePointing());
		assertEquals(Fingers.NONE, Fingers.of(own(t, 1)));
	}

	/** The same in everyone's grimoire: the dead have a finger too, and anyone may point at themselves. */
	@Test
	void eachTokenSaysWhomItsPlayerPointsAtAndHowManyPointAtThem() {
		Table t = theyPoint();
		points(t, 1, 5);
		points(t, 3, 5);
		points(t, 5, 5);
		points(t, 2, 1);
		points(t, 4, 1);
		points(t, 4, null);
		for (Snapshot state : List.of(t.state(), own(t, 1), own(t, 4))) {
			Fingers fingers = Fingers.of(state);
			assertEquals(Map.of(1, "☞ Dinnerbone", 3, "☞ Dinnerbone", 5, "☞ Dinnerbone", 2, "☞ Notch"), fingers.words());
			assertEquals(Map.of(5, 3, 1, 1), fingers.count());
			assertEquals(List.of(), shaded(state));
		}
		// They stay as they were once it is frozen.
		Fingers before = Fingers.of(own(t, 1));
		t.act(new Action.FreezePointing());
		assertEquals(before, Fingers.of(own(t, 1)));
	}

	@Test
	void inAContestEveryoneButTheTwoLiesInTheShade() {
		Table t = aDay();
		t.act(new Action.AddFabled("fiddler"));
		t.act(new Action.StartPointing("fiddler", List.of(5, 2)));
		assertEquals(Set.of(2, 5), Fingers.of(t.state()).among());
		assertEquals(List.of(1, 3, 4), shaded(t.state()));
		assertEquals(List.of(1, 3, 4), shaded(own(t, 2)));
	}

	/** Told to close their eyes, the Minions see no fingers any more; and nobody is in the shade, though they can point at nobody. */
	@Test
	void whoeverClosesTheirEyesSeesATableLikeAnyOther() {
		Table t = Nights.lilMonstasLine();
		List<Integer> minions = t.state().evilInfo().minions().seats();
		int minion = minions.getFirst();
		t.act(new Action.StartPointing("lilmonsta", List.of()));
		minions.forEach(id -> points(t, id, minion));
		assertEquals(Map.of(minion, minions.size()), Fingers.of(own(t, minion)).count());
		t.act(new Action.FreezePointing());
		t.act(new Action.ClosePointing());
		assertEquals("Close your eyes", own(t, minion).pointing().title());
		assertEquals(Fingers.NONE, Fingers.of(own(t, minion)));
		assertEquals(List.of(), shaded(own(t, minion)));
	}

	/** They are written large on every token or on none: where the longest of them has the room. */
	@Test
	void theyFitWhereTheLongestOfThemDoes() {
		Table t = theyPoint();
		assertTrue(Fingers.of(t.state()).fitIn(0, String::length), "nobody points yet");
		points(t, 1, 5);
		points(t, 5, 2);
		Fingers fingers = Fingers.of(t.state());
		int longest = "☞ TheOneAndOnly".length();
		assertTrue(fingers.fitIn(longest, String::length));
		assertFalse(fingers.fitIn(longest - 0.5, String::length), "though the other one does");
	}
}
