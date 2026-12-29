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
	void minionAndDemonInfoAreForTheFirstNightAndTheDemonsWithItsBluffs() {
		String firstNight = "Minion and Demon info is normally given on the first night.";
		Game game = seatedGame(7);
		assertThrows(GameRuleException.class, () -> game.evilInfo().warnings(NightStep.Kind.MINION_INFO));
		game.start();
		assertEquals(List.of(), game.evilInfo().warnings(NightStep.Kind.MINION_INFO));
		assertEquals(List.of("No bluffs are chosen for the Demon: they would be told of none."), game.evilInfo().warnings(NightStep.Kind.DEMON_INFO));
		game.setDemonBluffs(List.of(SOLDIER, MAYOR), true);
		assertEquals(List.of("Only 2 of the 3 bluffs are chosen for the Demon."), game.evilInfo().warnings(NightStep.Kind.DEMON_INFO));
		game.advancePhase();
		assertEquals(List.of(firstNight), game.evilInfo().warnings(NightStep.Kind.MINION_INFO));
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
