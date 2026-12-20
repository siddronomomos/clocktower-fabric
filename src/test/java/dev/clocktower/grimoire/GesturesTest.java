package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.clocktower.action.Action;
import dev.clocktower.core.Phase;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.server.Actor;
import dev.clocktower.snapshot.Snapshot;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Which grimoire is only looked at, in real games: the Grimoire the Storyteller is showing a player, and no other. */
class GesturesTest {
	/** The Spy's seat at the table of seven. */
	private static final int SPY = 2;

	/** The latest state the game sent the player in that seat. */
	private static Snapshot own(Table t, int seat) {
		return t.sent().latest(t.players().get(seat - 1).id());
	}

	/** The Grimoire as that player's screen reads it while it is shown. */
	private static Snapshot shownTo(Table t, int seat) {
		Snapshot own = own(t, seat);
		assertNotNull(own.grimoire(), "the Grimoire is being shown");
		return own.grimoire().seenWith(own);
	}

	/** Neither the Storyteller's grimoire nor any player's own is only looked at, at this moment of the game. */
	private static void noOwnGrimoireIsOnlyLookedAt(Table t, String moment) {
		assertFalse(Gestures.lookOnly(t.state()), moment + ": the Storyteller's grimoire");
		for (Actor player : t.players()) {
			Snapshot own = t.sent().latest(player.id());
			assertNotNull(own, moment + ": " + player.name() + " has been sent a state");
			assertFalse(Gestures.lookOnly(own), moment + ": " + player.name() + "'s grimoire");
		}
	}

	@Test
	void theGrimoireShownToTheSpyIsOnlyLookedAt() {
		Table t = Nights.seven();
		t.act(new Action.ShowGrimoire(SPY, false));
		Snapshot own = own(t, SPY);
		assertEquals(Phase.FIRST_NIGHT, own.phase());
		assertTrue(Gestures.lookOnly(own.grimoire()), "the Grimoire as it is sent");
		assertTrue(Gestures.lookOnly(shownTo(t, SPY)), "the Grimoire as it is read");
		assertFalse(Gestures.lookOnly(own), "the Spy's own grimoire");
	}

	@Test
	void theStorytellersOwnGrimoireIsNeverOnlyLookedAt() {
		Table t = Nights.seven();
		assertFalse(Gestures.lookOnly(t.state()), "the first night");
		t.act(new Action.ShowGrimoire(SPY, false));
		assertFalse(Gestures.lookOnly(t.state()), "the Grimoire being shown");
		t.act(new Action.Next());
		assertEquals(Phase.DAY, t.state().phase());
		assertFalse(Gestures.lookOnly(t.state()), "the day");
		t.act(new Action.Next());
		assertEquals(Phase.NIGHT, t.state().phase());
		assertFalse(Gestures.lookOnly(t.state()), "the next night");
		t.act(new Action.DeclareWinner("evil", null));
		assertEquals(Phase.ENDED, t.state().phase());
		assertFalse(Gestures.lookOnly(t.state()), "the game over");
		t.act(new Action.NewGame("tb"));
		assertEquals(Phase.SETUP, t.state().phase());
		assertFalse(Gestures.lookOnly(t.state()), "the next game, before it starts");
	}

	/**
	 * Every night of {@link Nights}, with whatever waits in it for the Storyteller (a prompt, a warning, a win to
	 * confirm): the grimoires the game sends are each their owner's own.
	 */
	@Test
	void inEveryNightNoOwnGrimoireIsOnlyLookedAt() throws ReflectiveOperationException {
		int nights = 0;
		for (Method recipe : Nights.class.getDeclaredMethods()) {
			if (Modifier.isPrivate(recipe.getModifiers()) || recipe.getReturnType() != Table.class) {
				continue;
			}
			noOwnGrimoireIsOnlyLookedAt((Table) recipe.invoke(null), recipe.getName());
			nights++;
		}
		assertTrue(nights > 40, nights + " nights");
	}

	@Test
	void noOwnGrimoireIsOnlyLookedAtWhileAVoteIsOn() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		t.act(new Action.Nominate(1, 3));
		assertNotNull(t.state().vote(), "a vote is on");
		noOwnGrimoireIsOnlyLookedAt(t, "the vote");
	}

	@Test
	void anOnlookersGrimoireIsNotOnlyLookedAt() {
		Table t = Nights.seven();
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		t.controller().requestState(passerby);
		Snapshot state = t.sent().latest(passerby.id());
		assertEquals(Snapshot.Role.NONE, state.role());
		assertFalse(Gestures.lookOnly(state));
	}

	@Test
	void aGrimoireShownByDayIsOnlyLookedAtBeforeAVoteAndThroughIt() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		t.act(new Action.ShowGrimoire(SPY, false));
		Snapshot before = shownTo(t, SPY);
		assertEquals(Phase.DAY, before.phase());
		assertNull(before.vote(), "no vote yet");
		assertTrue(Gestures.lookOnly(before), "before the vote");
		t.act(new Action.Nominate(1, 3));
		Snapshot shown = shownTo(t, SPY);
		assertNotNull(shown.vote(), "a vote is on");
		assertTrue(Gestures.lookOnly(shown), "through the vote");
	}

	@Test
	void aGrimoireShownByDayIsStillOnlyLookedAtInTheNightThatFollows() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		t.act(new Action.ShowGrimoire(SPY, false));
		t.act(new Action.Next());
		Snapshot shown = shownTo(t, SPY);
		assertEquals(Phase.NIGHT, shown.phase());
		assertTrue(Gestures.lookOnly(shown));
	}

	@Test
	void whereTheGameEndsWithTheGrimoireShownItIsStillOnlyLookedAt() {
		Table t = Nights.seven();
		t.act(new Action.ShowGrimoire(SPY, false));
		t.act(new Action.DeclareWinner("evil", null));
		Snapshot shown = shownTo(t, SPY);
		assertEquals(Phase.ENDED, shown.phase());
		assertTrue(Gestures.lookOnly(shown));
	}
}
