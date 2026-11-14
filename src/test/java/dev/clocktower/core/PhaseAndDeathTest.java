package dev.clocktower.core;

import static dev.clocktower.core.TestRoles.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class PhaseAndDeathTest {
	@Test
	void nightAndDayAlternateWithCounters() {
		Game game = startedGame(5);
		game.advancePhase();
		assertEquals(Phase.DAY, game.phase());
		assertEquals(1, game.day());
		game.advancePhase();
		assertEquals(Phase.NIGHT, game.phase());
		assertEquals(2, game.night());
		game.advancePhase();
		assertEquals(2, game.day());
	}

	@Test
	void nightDeathsAreAnnouncedAtDawnNotBefore() {
		Game game = startedGame(7);
		game.kill(1, DeathCause.NIGHT_KILL);
		assertTrue(game.drainOutbox().stream().noneMatch(m -> m.audience().equals(Audience.everyone())),
			"a night death must not be announced during the night");
		game.advancePhase();
		List<String> publicText = publicTexts(game);
		assertTrue(publicText.contains("P1 died last night."), publicText::toString);
	}

	@Test
	void quietNightIsAnnounced() {
		Game game = startedGame(7);
		game.advancePhase();
		assertTrue(publicTexts(game).contains("Nobody died last night."));
	}

	@Test
	void dayDeathsAreAnnouncedImmediately() {
		Game game = dayOne(7);
		game.kill(2, DeathCause.DAY_KILL);
		assertTrue(publicTexts(game).contains("P2 has died."));
	}

	@Test
	void deadPlayerGetsGhostVoteAndCannotDieTwice() {
		Game game = dayOne(7);
		game.kill(2, DeathCause.DAY_KILL);
		Seat seat = game.seat(2);
		assertFalse(seat.isAlive());
		assertTrue(seat.hasGhostVote());
		assertThrows(GameRuleException.class, () -> game.kill(2, DeathCause.DAY_KILL));
	}

	@Test
	void revivedPlayerIsRemovedFromTonightsDeaths() {
		Game game = startedGame(7);
		game.kill(1, DeathCause.NIGHT_KILL);
		game.revive(1);
		game.advancePhase();
		assertTrue(publicTexts(game).contains("Nobody died last night."));
		assertTrue(game.seat(1).isAlive());
	}

	@Test
	void duskExecutesWhoeverIsAboutToDie() {
		Game game = dayOne(7);
		game.nominate(1, 2);
		for (int voter = 1; voter <= 4; voter++) {
			game.setHand(voter, true);
		}
		game.closeVote();
		game.advancePhase();
		assertFalse(game.seat(2).isAlive());
		assertEquals(Phase.NIGHT, game.phase());
		assertTrue(game.log().stream().anyMatch(m -> m.text().equals("P2 is executed.")));
	}

	@Test
	void duskWithNobodyAboutToDieAnnouncesNoExecution() {
		Game game = dayOne(7);
		game.advancePhase();
		assertTrue(publicTexts(game).contains("Nobody was executed today."));
	}

	@Test
	void onlyOneExecutionPerDayAndNominationsCloseAfterIt() {
		Game game = dayOne(7);
		game.execute(1, true);
		assertThrows(GameRuleException.class, () -> game.execute(2, true));
		assertThrows(GameRuleException.class, () -> game.nominate(3, 4));
	}

	@Test
	void executionThatDoesNotKillStillCountsAsTheDaysExecution() {
		Game game = dayOne(7);
		game.execute(1, false);
		assertTrue(game.seat(1).isAlive());
		assertTrue(game.executedToday());
		assertTrue(publicTexts(game).contains("P1 does not die."));
	}

	@Test
	void deadPlayerCanBeExecutedAndStaysDead() {
		Game game = dayOne(7);
		game.kill(1, DeathCause.DAY_KILL);
		game.execute(1, true);
		assertFalse(game.seat(1).isAlive());
		assertTrue(game.executedToday());
	}

	@Test
	void cannotAdvanceWhileVoteIsOpen() {
		Game game = dayOne(7);
		game.nominate(1, 2);
		GameRuleException e = assertThrows(GameRuleException.class, game::advancePhase);
		assertEquals(Phase.DAY, game.phase(), "a refused action must not change the phase: " + e.getMessage());
	}

	@Test
	void advancingBeforeStartOrAfterEndIsRefused() {
		Game game = seatedGame(5);
		assertThrows(GameRuleException.class, game::advancePhase);
		game.start();
		game.declareWinner(Team.GOOD, "test");
		assertThrows(GameRuleException.class, game::advancePhase);
	}

	static List<String> publicTexts(Game game) {
		return game.drainOutbox().stream().filter(m -> m.audience().equals(Audience.everyone())).map(Message::text).toList();
	}
}
