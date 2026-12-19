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
		assertTrue(game.publicSeat(p2).alive());
		assertTrue(seen(game, 1, 2).alive(), "not on anyone's screen before dawn");
		assertTrue(seen(game, 2, 2).alive(), "not even their own");
		assertEquals(4, game.publicVoteThreshold(), "the town still counts seven");
		assertEquals(4, game.publicCurrentThreshold());
		game.advancePhase();
		assertFalse(game.publicSeat(p2).alive());
		assertFalse(seen(game, 1, 2).alive());
		assertEquals(3, game.publicCurrentThreshold());
	}

	@Test
	void aQuietKillInTheNightIsSeenAtOnce() {
		Game game = startedGame(7);
		game.kill(3, DeathCause.NIGHT_KILL, true);
		assertFalse(game.publicSeat(game.seat(3)).alive());
		assertFalse(seen(game, 1, 3).alive());
		assertEquals(3, game.publicVoteThreshold());
	}

	@Test
	void aVoteSpentByDayStaysSpentInTheNight() {
		Game game = dayOne(7);
		game.kill(3, DeathCause.DAY_KILL);
		game.takeGhostVote(3);
		game.advancePhase();
		assertFalse(game.publicSeat(game.seat(3)).hasGhostVote());
		assertFalse(seen(game, 1, 3).hasGhostVote());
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
		assertFalse(game.publicSeat(p2).alive());
		assertFalse(seen(game, 1, 2).alive());
		assertTrue(p2.hasGhostVote(), "the grimoire gives them a vote for when they next die");
		assertFalse(game.publicSeat(p2).hasGhostVote(), "the town still sees it spent");
		assertFalse(seen(game, 1, 2).hasGhostVote());
		assertEquals(3, game.publicVoteThreshold());
		game.advancePhase();
		assertTrue(game.publicSeat(p2).alive());
		assertEquals(4, game.publicVoteThreshold());
		game.kill(2, DeathCause.DAY_KILL);
		game.advancePhase();
		assertEquals(p2.hasGhostVote(), game.publicSeat(p2).hasGhostVote(), "a new night shows the grimoire's vote");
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
		assertFalse(game.publicSeat(p2).alive());
		assertFalse(game.publicSeat(p2).hasGhostVote(), "the vote the town saw spent stays spent");
		assertEquals(3, game.publicVoteThreshold());
		game.revive(2);
		assertFalse(game.publicSeat(p2).hasGhostVote(), "however often they come back to life before dawn");
		assertFalse(seen(game, 1, 2).hasGhostVote());
	}

	@Test
	void aQuietRevivalInTheNightIsSeenAtOnce() {
		Game game = dayOne(7);
		game.kill(2, DeathCause.DAY_KILL);
		game.advancePhase();
		game.revive(2, true);
		assertTrue(game.publicSeat(game.seat(2)).alive());
		assertTrue(seen(game, 1, 2).alive());
		assertEquals(4, game.publicVoteThreshold());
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
		assertFalse(game.publicSeat(p2).alive());
		assertEquals(p2.hasGhostVote(), game.publicSeat(p2).hasGhostVote(),
			"the vote the grimoire has, not the one spent");
		assertEquals(p2.hasGhostVote(), seen(game, 1, 2).hasGhostVote());
		assertEquals(game.voteThreshold(), game.publicVoteThreshold());
	}

	@Test
	void aTravellerWhoJoinsInTheNightIsSeenAtOnce() {
		Game game = startedGame(8);
		assertEquals(4, game.publicVoteThreshold());
		Seat tess = game.addTraveller("t", "Tess", SCAPEGOAT, Team.EVIL);
		assertTrue(game.publicSeat(tess).alive());
		assertTrue(seen(game, 1, tess.id()).alive());
		assertEquals(5, game.publicVoteThreshold());
	}

	private static PlayerView.PublicSeat seen(Game game, int viewer, int seatId) {
		return game.viewFor(viewer).circle().stream().filter(s -> s.seatId() == seatId).findFirst().orElseThrow();
	}
}
