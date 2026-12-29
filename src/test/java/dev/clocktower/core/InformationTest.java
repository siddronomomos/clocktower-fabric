package dev.clocktower.core;

import static dev.clocktower.core.TestRoles.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Information must only reach the people entitled to it. */
class InformationTest {
	@Test
	void eachPlayerIsPrivatelyToldOnlyTheirOwnCharacter() {
		Game game = seatedGame(7);
		game.start();
		List<Message> sent = game.drainOutbox();
		for (Seat seat : game.seats()) {
			List<Message> mine = sent.stream().filter(m -> m.audience().equals(Audience.player(seat.id()))).toList();
			assertEquals(1, mine.size());
			assertTrue(mine.getFirst().text().startsWith("You are the " + seat.trueRole().name() + "."));
		}
		assertTrue(sent.stream().filter(m -> m.audience().equals(Audience.everyone()))
			.noneMatch(m -> m.text().contains("Imp") || m.text().contains("Poisoner")),
			"no public message may name a hidden character");
	}

	@Test
	void aPlayerLearnsWhoTheyAreWhenTheGameStartsNotWhenItIsDealt() {
		Game game = seatedGame(7);
		game.setTeam(1, Team.EVIL, false);
		assertNull(game.viewFor(1).character(), "dealt, but nobody is told anything yet");
		assertNull(game.viewFor(1).toldTeam());
		game.start();
		assertEquals(EMPATH, game.viewFor(1).character());
		assertEquals(Team.EVIL, game.viewFor(1).toldTeam());
	}

	@Test
	void misledPlayerIsToldTheCharacterTheyBelieveTheyAre() {
		Game game = seatedGame(8);
		game.tellCharacter(6, SOLDIER); // Drunk thinks they're the Soldier
		game.start();
		String told = game.seat(6).inbox().getFirst().text();
		assertTrue(told.startsWith("You are the Soldier."), told);
		assertFalse(told.contains("Drunk"));
		assertEquals(SOLDIER, game.viewFor(6).character());
	}

	@Test
	void playerViewHidesOtherCharactersButShowsTravellers() {
		Game game = startedGame(7);
		game.addTraveller("t", "Tess", SCAPEGOAT, Team.EVIL);
		PlayerView view = game.viewFor(1);
		assertEquals(EMPATH, view.character());
		for (TownView.PublicSeat s : game.townView().seats()) {
			if (s.name().equals("Tess")) {
				assertEquals("Scapegoat", s.travellerCharacter());
			} else {
				assertNull(s.travellerCharacter());
			}
		}
		assertTrue(view.inbox().stream().allMatch(m -> m.audience().includesPlayer(1)));
	}

	@Test
	void travellerIsToldTheirAlignmentButOthersAreNot() {
		Game game = startedGame(7);
		Seat tess = game.addTraveller("t", "Tess", SCAPEGOAT, Team.EVIL);
		assertEquals(Team.EVIL, game.viewFor(tess.id()).toldTeam());
		assertTrue(tess.inbox().getFirst().text().contains("You are evil."));
		assertNull(game.viewFor(1).toldTeam());
		assertTrue(game.drainOutbox().stream().filter(m -> m.audience().equals(Audience.everyone()))
			.noneMatch(m -> m.text().contains("evil")), "a Traveller's alignment must stay secret");
	}

	@Test
	void minionInfoGoesOnlyToMinions() {
		Game game = startedGame(10); // seats 8, 9 Minions; 10 Demon
		game.giveMinionInfo();
		List<Message> sent = game.drainOutbox();
		assertEquals(2, sent.size());
		assertTrue(sent.stream().allMatch(m -> m.audience().kind() == Audience.Kind.PLAYER
			&& (m.audience().seatId() == 8 || m.audience().seatId() == 9)));
		Message toEight = sent.stream().filter(m -> m.audience().seatId() == 8).findFirst().orElseThrow();
		assertEquals("The Demon is: P10. The other Minions are: P9.", toEight.text());
	}

	@Test
	void demonInfoGoesOnlyToTheDemonWithBluffs() {
		Game game = seatedGame(10);
		game.setDemonBluffs(List.of(SOLDIER, MAYOR, DRUNK));
		game.start();
		game.drainOutbox();
		game.giveDemonInfo();
		List<Message> sent = game.drainOutbox().stream().filter(m -> m.audience().kind() != Audience.Kind.STORYTELLER).toList();
		assertEquals(1, sent.size());
		assertEquals(Audience.player(10), sent.getFirst().audience());
		assertEquals("Your Minions are: P8, P9. These characters are not in play: Soldier, Mayor, Drunk.",
			sent.getFirst().text());
	}

	@Test
	void evilInfoOnlyOnTheFirstNight() {
		Game game = startedGame(7);
		game.advancePhase();
		assertThrows(GameRuleException.class, game::giveMinionInfo);
		assertThrows(GameRuleException.class, game::giveDemonInfo);
	}

	@Test
	void reminderTokensAreStorytellerOnlyAndDriveAbilityChecks() {
		Game game = startedGame(7);
		ReminderToken token = game.placeReminder("poisoner", "Poisoned", 1, TokenEffect.POISONED);
		assertTrue(game.abilityIsBroken(1));
		assertFalse(game.abilityIsBroken(2));
		assertTrue(game.drainOutbox().isEmpty(), "placing a token must not tell anyone");
		assertEquals(List.of(token), game.remindersOn(1));
		game.removeReminder(token.id());
		assertFalse(game.abilityIsBroken(1));
		assertThrows(GameRuleException.class, () -> game.removeReminder(token.id()));
	}

	@Test
	void disconnectKeepsTheSeatAndReconnectKeepsTheInbox() {
		Game game = startedGame(7);
		assertTrue(game.setConnected("uuid-1", false));
		game.advancePhase();
		assertEquals(Phase.DAY, game.phase(), "a disconnect never pauses or changes the game");
		assertFalse(game.seat(1).isConnected());
		assertFalse(town(game, 1).connected(), "the others see them offline");
		game.sendPrivate(1, "You learn a 2.");
		assertTrue(game.setConnected("uuid-1", true));
		List<String> inbox = game.viewFor(1).inbox().stream().map(Message::text).toList();
		assertTrue(inbox.getFirst().startsWith("You are the Empath."));
		assertEquals("You learn a 2.", inbox.getLast());
		assertFalse(game.setConnected("stranger", false));
	}

	@Test
	void substituteTakesOverTheSeatAndItsInformation() {
		Game game = startedGame(7);
		game.substitutePlayer(1, "uuid-new", "Newcomer");
		assertEquals("Newcomer", game.seat(1).name());
		assertTrue(game.seatOfPlayer("uuid-1").isEmpty());
		assertTrue(game.viewFor(1).inbox().getFirst().text().startsWith("You are the Empath."));
		assertThrows(GameRuleException.class, () -> game.substitutePlayer(2, "uuid-new", "Twice"));
	}

	@Test
	void travellerLeavingMidVoteRemovesTheirHand() {
		Game game = dayOne(7);
		Seat tess = game.addTraveller("t", "Tess", SCAPEGOAT, Team.GOOD);
		game.nominate(1, 2);
		game.setHand(tess.id(), true);
		game.travellerLeaves(tess.id());
		VoteResult result = game.closeVote();
		assertEquals(0, result.votes());
		assertThrows(GameRuleException.class, () -> game.travellerLeaves(3), "only Travellers can leave");
	}

	@Test
	void refusedActionLeavesStateUntouched() {
		Game game = dayOne(7);
		game.kill(1, DeathCause.DAY_KILL);
		game.drainOutbox();
		assertThrows(GameRuleException.class, () -> game.nominate(1, 2));
		assertTrue(game.nominationsToday().isEmpty());
		assertTrue(game.currentVote().isEmpty());
		assertTrue(game.drainOutbox().isEmpty());
		game.nominate(2, 3); // seat 3 was not marked as nominated by the refused attempt
	}
}
