package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import org.junit.jupiter.api.Test;

/** Who a player truly is where a token says they aren't who they hold: the Drunk, Marionette, Philosopher and Alchemist. */
class WhoTheyTrulyAreTest {
	private static String truly(Table t, int seat) {
		return t.game().characterOf(t.seat(seat)).id();
	}

	@Test
	void theFourCharactersWhoHoldAnother() {
		Table t = Table.amongAll("chef", "dreamer", "poisoner", "washerwoman", "imp");
		t.put("drunk", "Is the Drunk", 1);
		t.put("philosopher", "Is the Philosopher", 2);
		t.put("alchemist", "Is the Alchemist", 3);
		t.put("marionette", "Is the Marionette", 4);
		assertEquals("drunk", truly(t, 1));
		assertEquals("philosopher", truly(t, 2));
		assertEquals("alchemist", truly(t, 3));
		assertEquals("marionette", truly(t, 4));
		assertEquals("chef", t.seat(1).trueRole().id(), "what they hold stays");
		// The two who aren't to know it, and the two who do.
		assertTrue(t.game().isSecretlySomeoneElse(t.seat(1)) && t.game().isSecretlySomeoneElse(t.seat(4)));
		assertFalse(t.game().isSecretlySomeoneElse(t.seat(2)) || t.game().isSecretlySomeoneElse(t.seat(3)));
	}

	/** A token stays where it lies when the character beside it changes: then it says nothing of who they are. */
	@Test
	void aTokenBesideACharacterItCantHideBehindSaysNothing() {
		Table t = Table.amongAll("saint", "imp", "washerwoman", "poisoner", "chef");
		t.put("drunk", "Is the Drunk", 1);
		t.put("philosopher", "Is the Philosopher", 2);
		t.put("alchemist", "Is the Alchemist", 3);
		t.put("marionette", "Is the Marionette", 4);
		for (int seat = 1; seat <= 4; seat++) {
			assertEquals(t.seat(seat).trueRole().id(), truly(t, seat));
			assertTrue(t.game().tokenNamingThem(seat).isPresent(), "though it still lies there");
		}
		assertTrue(t.game().tokenNamingThem(5).isEmpty());
		// Any other token of theirs doesn't either.
		t.put("philosopher", "Drunk", 5);
		assertEquals("chef", truly(t, 5));
	}

	@Test
	void ofTwoSuchTokensTheOneTheyAreNotToKnowOfCounts() {
		Table t = Table.amongAll("chef", "poisoner", "washerwoman", "imp", "empath");
		t.put("philosopher", "Is the Philosopher", 1);
		t.put("drunk", "Is the Drunk", 1);
		assertEquals("drunk", truly(t, 1));
	}

	/** The Marionette is evil, and the Alchemist good: the token takes them over, quietly, and back when it goes. */
	@Test
	void theirSideGoesWithTheToken() {
		Table t = Table.amongAll("chef", "poisoner", "washerwoman", "imp", "empath").start();
		int inbox = t.seat(1).inbox().size();
		ReminderToken marionette = t.put("marionette", "Is the Marionette", 1);
		assertEquals(Team.EVIL, t.seat(1).team());
		assertEquals(inbox, t.seat(1).inbox().size(), "they are told nothing");
		assertTrue(t.game().abilityIsBroken(1), "and their ability does nothing");
		t.game().moveReminder(marionette.id(), 3);
		assertEquals(Team.GOOD, t.seat(1).team());
		assertEquals(Team.EVIL, t.seat(3).team());
		t.game().removeReminder(marionette.id());
		assertEquals(Team.GOOD, t.seat(3).team());

		ReminderToken alchemist = t.put("alchemist", "Is the Alchemist", 2);
		assertEquals(Team.GOOD, t.seat(2).team());
		t.game().removeReminder(alchemist.id());
		assertEquals(Team.EVIL, t.seat(2).team());
	}

	/** Someone the Storyteller has put on the other side stays there. */
	@Test
	void aSideTheyWereGivenIsNotTheTokensToTake() {
		Table t = Table.amongAll("chef", "poisoner", "washerwoman", "imp", "empath").start();
		t.game().setTeam(1, Team.EVIL, false);
		ReminderToken drunk = t.put("drunk", "Is the Drunk", 1);
		assertEquals(Team.EVIL, t.seat(1).team());
		t.game().removeReminder(drunk.id());
		assertEquals(Team.EVIL, t.seat(1).team());
	}

	@Test
	void whoeverIsGivenACharacterUnderAMarionettesTokenIsEvilAndNotToldSo() {
		Table t = Table.amongAll("chef", "poisoner", "washerwoman", "imp", "empath");
		t.put("marionette", "Is the Marionette", 1);
		t.game().assignCharacter(1, Table.role("monk"));
		Seat seat = t.seat(1);
		assertEquals(Team.EVIL, seat.team());
		assertEquals(Team.GOOD, seat.knownTeam(), "a Marionette thinks they are good");
		assertEquals(CharacterType.MINION, t.game().characterOf(seat).type());
	}

	/** The Storyteller gives a player the Marionette: they keep the good character they hold, and it is a token beside them. */
	@Test
	void theDrunkAndTheMarionetteAreGivenAsATokenBesideAGoodCharacter() {
		Table t = Table.amongAll("chef", "poisoner", "washerwoman", "imp", "empath");
		assertTrue(t.game().isGivenAsAToken(Table.role("marionette"), t.seat(1)));
		assertFalse(t.game().isGivenAsAToken(Table.role("marionette"), t.seat(2)), "a Minion becomes it");
		assertTrue(t.game().isGivenAsAToken(Table.role("drunk"), t.seat(2)), "the Drunk is never anyone's own character");
		assertEquals("Is The Marionette", t.game().makeSecretly(1, Table.role("marionette")).label(), "the official token");
		t.game().makeSecretly(3, Table.role("marionette"));
		assertEquals("chef", truly(t, 1), "there is one at a time");
		assertEquals("marionette", truly(t, 3));
	}
}
