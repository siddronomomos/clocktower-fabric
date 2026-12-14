package dev.clocktower.core;

import static dev.clocktower.core.TestRoles.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Optional;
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
	void aDayDeathIsAnnouncedAtOnceAndTheDeadGetAGhostVoteAndCantDieTwice() {
		Game game = dayOne(7);
		game.kill(2, DeathCause.DAY_KILL);
		assertTrue(publicTexts(game).contains("P2 has died."));
		Seat seat = game.seat(2);
		assertFalse(seat.isAlive());
		assertTrue(seat.hasGhostVote());
		assertThrows(GameRuleException.class, () -> game.kill(2, DeathCause.DAY_KILL));
	}

	@Test
	void revivedPlayerIsRemovedFromTonightsDeathsAndAQuietNightIsAnnounced() {
		Game game = startedGame(7);
		game.kill(1, DeathCause.NIGHT_KILL);
		game.revive(1);
		game.advancePhase();
		assertTrue(publicTexts(game).contains("Nobody died last night."));
		assertTrue(game.seat(1).isAlive());
	}

	@Test
	void dawnSaysWhoDiedInTheOrderTheyDiedAndWhoCameBackRoundTheCircle() {
		Game game = seatedGame(7);
		game.moveSeat(5, 0); // P5 sits first in the circle
		game.start();
		game.advancePhase(); // day 1
		game.kill(5, DeathCause.DAY_KILL);
		game.kill(1, DeathCause.DAY_KILL);
		game.advancePhase(); // night 2
		game.revive(1);
		game.revive(5);
		game.kill(3, DeathCause.NIGHT_KILL);
		game.kill(2, DeathCause.NIGHT_KILL);
		game.drainOutbox();
		assertEquals(new PhaseChange.Dawn(List.of(game.seat(3), game.seat(2)), List.of(game.seat(5), game.seat(1))), game.advancePhase());
		List<String> told = publicTexts(game);
		assertTrue(told.contains("P3, P2 died last night."), told::toString);
		assertTrue(told.contains("P5, P1 have come back to life."), told::toString);
	}

	@Test
	void aQuietKillAndADeathUndoneInTheSameNightAreNotToldAtDawn() {
		Game game = startedGame(7);
		game.kill(1, DeathCause.NIGHT_KILL, true);
		game.kill(2, DeathCause.NIGHT_KILL);
		game.revive(2);
		assertEquals(new PhaseChange.Dawn(List.of(), List.of()), game.advancePhase());
	}

	@Test
	void deadAtDuskRevivedAndKilledAgainIsToldAsNeither() {
		Game game = dayOne(7);
		game.kill(2, DeathCause.DAY_KILL);
		game.advancePhase(); // night 2
		game.revive(2);
		game.kill(2, DeathCause.NIGHT_KILL);
		assertEquals(new PhaseChange.Dawn(List.of(), List.of()), game.advancePhase());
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
	void duskSaysWhomItExecutedAndThatNightFell() {
		Game game = dayOne(7);
		game.markForExecution(2);
		assertEquals(Optional.of(game.seat(2)), game.duskWouldExecute());
		assertEquals(new PhaseChange.Dusk(new ExecutionResult(game.seat(2), ExecutionResult.Outcome.DIED), true), game.advancePhase());
	}

	@Test
	void duskWithNobodyAboutToDieSaysItExecutedNobody() {
		Game game = dayOne(7);
		assertEquals(Optional.empty(), game.duskWouldExecute());
		assertEquals(new PhaseChange.Dusk(null, true), game.advancePhase());
		game.markForExecution(2);
		assertEquals(Optional.empty(), game.duskWouldExecute(), "marked in the night: dawn comes next, and executes nobody");
	}

	@Test
	void afterTheDaysExecutionDuskDoesNotSayNobodyWasExecuted() {
		Game game = dayOne(7);
		game.execute(1, true);
		game.drainOutbox();
		assertEquals(new PhaseChange.Dusk(null, true), game.advancePhase());
		assertFalse(publicTexts(game).contains("Nobody was executed today."), "somebody was");
	}

	@Test
	void afterTheDaysExecutionDuskExecutesNobodyThoughSomeoneIsMarked() {
		Game game = dayOne(7);
		game.execute(1, true);
		game.markForExecution(2);
		game.drainOutbox();
		assertEquals(Optional.empty(), game.duskWouldExecute());
		assertEquals(new PhaseChange.Dusk(null, true), game.advancePhase());
		assertTrue(game.seat(2).isAlive());
		assertFalse(publicTexts(game).contains("Nobody was executed today."), "somebody was");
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
	void anExecutionSaysHowItEnded() {
		Game game = dayOne(7);
		ExecutionResult died = game.execute(1, true);
		assertEquals(new ExecutionResult(game.seat(1), ExecutionResult.Outcome.DIED), died);
		assertTrue(died.died());
		ExecutionResult spared = game.execute(2, false, true);
		assertEquals(new ExecutionResult(game.seat(2), ExecutionResult.Outcome.SPARED), spared);
		assertFalse(spared.died());
		ExecutionResult again = game.execute(1, true, true);
		assertEquals(new ExecutionResult(game.seat(1), ExecutionResult.Outcome.ALREADY_DEAD), again);
		assertFalse(again.died(), "they were dead before it");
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
