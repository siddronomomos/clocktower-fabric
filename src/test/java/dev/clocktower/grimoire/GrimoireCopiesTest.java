package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.Team;
import dev.clocktower.grimoire.Gestures.Does;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.server.Line;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.GrimoireCopy;
import dev.clocktower.snapshot.Snapshot.GrimoireSeat;
import dev.clocktower.snapshot.Snapshot.Token;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The copy of the Grimoire a player is sent: what the Storyteller changes in it, and what of it arrives. */
class GrimoireCopiesTest {
	private static final int SPY = 2;

	private static Snapshot.Character character(Table t, String id) {
		return t.state().characters().stream().filter(is -> is.id().equals(id)).findFirst().orElseThrow();
	}

	private static GrimoireSeat seat(GrimoireCopy copy, int id) {
		return copy.seats().stream().filter(seat -> seat.id() == id).findFirst().orElseThrow();
	}

	private static List<String> tokens(GrimoireSeat seat) {
		return seat.tokens().stream().map(Token::label).toList();
	}

	private static void send(Table t, GrimoireCopy copy) {
		t.act(new Action.SendMessage(List.of(SPY), List.of(Action.Card.of(InfoCard.GRIMOIRE)), GrimoireCopies.toSend(copy)));
	}

	@Test
	void whatTheStorytellerMadeOfItIsWhatThePlayerGetsAndTheirOwnStaysAsItIs() {
		Table t = Nights.theSpysGrimoire();
		t.act(new Action.Bluffs(List.of("monk", "chef", "mayor")));
		t.act(new Action.AddToken(5, "Poisoned", "poisoner"));
		t.act(new Action.AddToken(5, "said they're the Chef", null));
		Snapshot before = t.state();
		GrimoireCopy copy = GrimoireCopies.of(before);
		copy = GrimoireCopies.withCharacter(copy, 4, character(t, "saint"));
		copy = GrimoireCopies.turned(copy, 7);
		copy = GrimoireCopies.withToken(copy, 1, "Red Herring", "fortuneteller");
		copy = GrimoireCopies.withTokenMoved(copy, seat(copy, 5).tokens().getFirst().id(), 6);
		copy = GrimoireCopies.withoutToken(copy, seat(copy, 5).tokens().getFirst().id());
		copy = copy.withBluffs(copy.bluffs().subList(0, 1));
		send(t, copy);

		GrimoireCopy got = t.copyOf(SPY);
		assertEquals("saint", seat(got, 4).character().id());
		assertEquals(Team.GOOD, seat(got, 4).team(), "on the side the Saint is on");
		assertEquals(Team.EVIL, seat(got, 7).team());
		assertEquals("soldier", seat(got, 7).character().id());
		assertEquals(List.of("Red Herring"), tokens(seat(got, 1)));
		assertEquals(List.of(), tokens(seat(got, 5)));
		assertEquals(List.of("Poisoned"), tokens(seat(got, 6)));
		assertEquals("poisoner", seat(got, 6).tokens().getFirst().source());
		assertEquals(List.of("monk"), got.bluffs().stream().map(Snapshot.Character::id).toList());
		assertEquals(before.seats().stream().map(is -> is.character().id()).toList(), t.state().seats().stream().map(is -> is.character().id()).toList());
		assertEquals(2, t.state().seats().get(4).tokens().size());
	}

	/** The numbers of the tokens would say which was laid down first: they are given anew, round the circle. */
	@Test
	void theTokensSayNothingOfWhenTheyWereLaidDown() {
		Table t = Nights.theSpysGrimoire();
		for (int seat : new int[] {6, 1, 4}) {
			t.act(new Action.AddToken(seat, "Safe", "monk"));
		}
		t.showGrimoire(SPY);
		assertEquals(List.of(1, 2, 3), t.copyOf(SPY).seats().stream().flatMap(seat -> seat.tokens().stream()).map(Token::id).toList());
	}

	/** The official jinx: a Spy doesn't see the Demon's or the Magician's character; and nothing else may tell which is which. */
	@Test
	void theDemonAndTheMagicianTakenOutLookAlike() {
		Table t = Nights.seated("tb", "washerwoman", "spy", "magician", "imp", "empath", "butler", "soldier");
		GrimoireCopy copy = GrimoireCopies.withoutDemonAndMagician(GrimoireCopies.of(t.state())).orElseThrow();
		assertEquals(List.of(3, 4), copy.seats().stream().filter(seat -> seat.character() == null).map(GrimoireSeat::id).toList());
		send(t, copy);
		for (int id : new int[] {3, 4}) {
			GrimoireSeat seat = seat(t.copyOf(SPY), id);
			assertNull(seat.character());
			assertNull(seat.believes());
			assertNull(seat.team(), "the colour round it would tell");
		}
		assertTrue(GrimoireCopies.withoutDemonAndMagician(copy).isEmpty(), "nothing left to take out");
		assertTrue(GrimoireCopies.withoutDemonAndMagician(GrimoireCopies.of(Nights.theSpysGrimoire().state())).isEmpty(), "nor without a Magician");
	}

	/** Every click in it changes the copy, and none of them is for the game. */
	@Test
	void noClickInItGoesToTheGame() {
		Table t = Nights.theSpysGrimoire();
		t.act(new Action.AddToken(5, "Poisoned", "poisoner"));
		for (GrimoireSeat seat : GrimoireCopies.of(t.state()).seats()) {
			assertEquals(new Does.ChangeCharacter(seat.id()), Gestures.copyClick(seat).does());
			List<Does> menu = Gestures.copyMenu(seat).stream().map(Gestures.Entry::does).filter(does -> does != null).toList();
			assertTrue(menu.stream().noneMatch(does -> does instanceof Does.Send || does instanceof Does.SendAndPutDown), menu::toString);
			assertEquals(seat.id() == 5, menu.stream().anyMatch(Does.TakeTokenOff.class::isInstance), "a row for each token");
		}
		// A place nobody sits in has nothing to change; and a seat whose character is off can only be given one.
		t.act(new Action.VacateSeat(3));
		GrimoireSeat empty = seat(GrimoireCopies.of(t.state()), 3);
		assertTrue(empty.empty());
		assertEquals(new Does.Nothing(), Gestures.copyClick(empty).does());
		assertEquals(List.of(), Gestures.copyMenu(empty));
		GrimoireSeat bare = seat(GrimoireCopies.withCharacter(GrimoireCopies.of(t.state()), 1, null), 1);
		assertEquals(List.of("Change character…", "Add a reminder token…"), Gestures.copyMenu(bare).stream().map(Gestures.Entry::words).toList());
	}

	@Test
	void aCopyOfACircleThatHasChangedIsRefused() {
		Table t = Nights.theSpysGrimoire();
		GrimoireCopy copy = GrimoireCopies.of(t.state());
		send(t, copy.withSeats(copy.seats().subList(0, 5)));
		Line last = t.sent().lines(t.host().id()).getLast();
		assertEquals("The circle has changed since that copy was made: open it again.", last.text());
		assertEquals(List.of(), t.state().seats().get(1).exchange());
	}

	@Test
	void eachTokenAddedHasANumberOfItsOwn() {
		Table t = Nights.theSpysGrimoire();
		GrimoireCopy copy = GrimoireCopies.of(t.state());
		for (int i = 0; i < 4; i++) {
			copy = GrimoireCopies.withToken(copy, 1 + i % 2, "Safe", "monk");
		}
		List<Integer> ids = copy.seats().stream().flatMap(seat -> seat.tokens().stream()).map(Token::id).toList();
		assertEquals(4, ids.stream().distinct().count());
		assertEquals(copy, GrimoireCopies.withoutToken(copy, 99), "one that isn't there takes nothing off");
	}
}
