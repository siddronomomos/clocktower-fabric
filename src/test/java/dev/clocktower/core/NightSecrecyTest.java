package dev.clocktower.core;

import static dev.clocktower.core.TestRoles.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** What the town sees of the night: deaths and revivals come out at dawn, the Storyteller's quiet changes at once. */
class NightSecrecyTest {
	@Test
	void aDeathInTheNightIsTheTownsToLearnAtDawn() {
		Game game = startedGame(7);
		game.kill(2, DeathCause.NIGHT_KILL);
		Seat p2 = game.seat(2);
		assertFalse(p2.isAlive());
		assertEquals(3, game.voteThreshold(), "the Storyteller counts six living");
		assertTrue(town(game, 2).alive(), "not on anyone's screen before dawn");
		assertEquals(4, game.townView().votesToExecute(), "the town still counts seven");
		assertEquals(4, game.townView().votesNeeded());
		game.advancePhase();
		assertFalse(town(game, 2).alive());
		assertEquals(3, game.townView().votesNeeded());
	}

	@Test
	void aQuietKillInTheNightIsSeenAtOnce() {
		Game game = startedGame(7);
		game.kill(3, DeathCause.NIGHT_KILL, true);
		assertFalse(town(game, 3).alive());
		assertEquals(3, game.townView().votesToExecute());
	}

	@Test
	void aVoteSpentByDayStaysSpentInTheNight() {
		Game game = dayOne(7);
		game.kill(3, DeathCause.DAY_KILL);
		game.takeGhostVote(3);
		game.advancePhase();
		assertFalse(town(game, 3).hasGhostVote());
	}

	@Test
	void backToLifeInTheNightIsTheTownsToLearnAtDawn() {
		Game game = dayOne(7);
		game.kill(2, DeathCause.DAY_KILL);
		game.takeGhostVote(2);
		game.advancePhase();
		game.revive(2);
		Seat p2 = game.seat(2);
		assertTrue(p2.isAlive());
		assertEquals(4, game.voteThreshold());
		assertFalse(town(game, 2).alive());
		assertTrue(p2.hasGhostVote(), "the grimoire gives them a vote for when they next die");
		assertFalse(town(game, 2).hasGhostVote(), "the town still sees it spent");
		assertEquals(3, game.townView().votesToExecute());
		game.advancePhase();
		assertTrue(town(game, 2).alive());
		assertEquals(4, game.townView().votesToExecute());
		game.kill(2, DeathCause.DAY_KILL);
		game.advancePhase();
		assertEquals(p2.hasGhostVote(), town(game, 2).hasGhostVote(), "a new night shows the grimoire's vote");
	}

	@Test
	void deadAtDuskRevivedAndKilledAgainLooksAsItDidUntilDawn() {
		Game game = dayOne(7);
		game.kill(2, DeathCause.DAY_KILL);
		game.takeGhostVote(2);
		game.advancePhase();
		game.revive(2);
		game.kill(2, DeathCause.NIGHT_KILL);
		Seat p2 = game.seat(2);
		assertFalse(town(game, 2).alive());
		assertFalse(town(game, 2).hasGhostVote(), "the vote the town saw spent stays spent");
		assertEquals(3, game.townView().votesToExecute());
		game.revive(2);
		assertFalse(town(game, 2).hasGhostVote(), "however often they come back to life before dawn");
	}

	@Test
	void aQuietRevivalInTheNightIsSeenAtOnce() {
		Game game = dayOne(7);
		game.kill(2, DeathCause.DAY_KILL);
		game.advancePhase();
		game.revive(2, true);
		assertTrue(town(game, 2).alive());
		assertEquals(4, game.townView().votesToExecute());
		assertEquals(new PhaseChange.Dawn(List.of(), List.of()), game.advancePhase(), "and dawn has nothing to tell");
	}

	@Test
	void aQuietRevivalAndAQuietKillInTheSameNightShowTheGrimoireAsItIs() {
		Game game = dayOne(7);
		game.kill(2, DeathCause.DAY_KILL);
		game.takeGhostVote(2);
		game.advancePhase();
		game.revive(2, true);
		game.kill(2, DeathCause.NIGHT_KILL, true);
		Seat p2 = game.seat(2);
		assertFalse(town(game, 2).alive());
		assertEquals(p2.hasGhostVote(), town(game, 2).hasGhostVote(),
			"the vote the grimoire has, not the one spent");
		assertEquals(game.voteThreshold(), game.townView().votesToExecute());
	}

	@Test
	void aTravellerWhoJoinsInTheNightIsSeenAtOnce() {
		Game game = startedGame(8);
		assertEquals(4, game.townView().votesToExecute());
		Seat tess = game.addTraveller("t", "Tess", SCAPEGOAT, Team.EVIL);
		assertTrue(town(game, tess.id()).alive());
		assertEquals(5, game.townView().votesToExecute());
	}
}
