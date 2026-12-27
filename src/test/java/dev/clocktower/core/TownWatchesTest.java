package dev.clocktower.core;

import static dev.clocktower.core.TestRoles.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** What the town sees while it watches an execution: the game as it was before it, until they have seen how it ends. */
class TownWatchesTest {
	@Test
	void howAnExecutionEndedIsTheStorytellersAloneUntilItIsSeen() {
		Game game = dayOne(7);
		game.markForExecution(2);
		game.execute(2, true);
		assertFalse(game.townWatches(true), "nothing new for them yet");
		Seat p2 = game.seat(2);
		assertFalse(p2.isAlive());
		assertEquals(Optional.empty(), game.aboutToDie());
		assertEquals(3, game.voteThreshold(), "the Storyteller counts six living");
		assertTrue(town(game, 2).alive());
		assertEquals(4, game.townView().votesToExecute(), "the town still counts seven");
		assertEquals(4, game.townView().votesNeeded());
		assertEquals(2, game.townView().aboutToDie(), "and sees them marked");

		assertTrue(game.townWatches(false), "now there is news");
		assertFalse(town(game, 2).alive());
		assertEquals(3, game.townView().votesNeeded());
		assertNull(game.townView().aboutToDie());
		assertFalse(game.townWatches(false), "once");
	}

	@Test
	void withNobodyToShowItTheTownSeesItAtOnce() {
		Game game = dayOne(7);
		game.execute(2, true);
		assertFalse(town(game, 2).alive());
		assertEquals(List.of("P2 is executed.", "P2 dies."), toldEveryone(game));
	}

	@Test
	void whileTheyWatchNothingTellsHowItEndsNorWhatFollows() {
		Game dies = markedOnDayOne();
		dies.execute(2, true);
		Game spared = markedOnDayOne();
		spared.execute(2, false);
		Game nightFalls = markedOnDayOne();
		nightFalls.advancePhase();
		Game winWaits = markedOnDayOne();
		winWaits.changeCharacter(7, EMPATH, false);
		winWaits.changeCharacter(2, IMP, false);
		winWaits.advancePhase();
		assertEquals(Phase.NIGHT, nightFalls.phase());
		assertTrue(winWaits.pendingWin().isPresent(), "it stays day for the Storyteller's answer");
		Game over = markedOnDayOne();
		over.advancePhase();
		over.declareWinner(Team.EVIL, null);

		TownView before = markedOnDayOne().townView();
		for (Game game : List.of(dies, spared, nightFalls, winWaits, over)) {
			game.townWatches(true);
			assertEquals(before, game.townView());
			assertEquals(Phase.DAY, game.publicPhase());
		}
		nightFalls.townWatches(false);
		assertEquals(Phase.NIGHT, nightFalls.publicPhase());
		assertEquals(2, nightFalls.townView().night());
		winWaits.townWatches(false);
		assertEquals(Phase.DAY, winWaits.publicPhase());
		assertFalse(town(winWaits, 2).alive());
	}

	@Test
	void thePublicTokensStayAsTheyWereToo() {
		Game game = dayOne(7);
		int beside2 = game.placeReminder("", "Poisoned", 2, TokenEffect.NONE).id();
		int beside3 = game.placeReminder("", "Drunk", 3, TokenEffect.NONE).id();
		game.setReminderPublic(beside2, true);
		game.execute(2, true);
		game.townWatches(true);
		game.removeReminder(beside2);
		game.setReminderPublic(beside3, true);
		assertEquals(List.of(beside2), game.townView().tokens().stream().map(ReminderToken::id).toList());
		game.townWatches(false);
		assertEquals(List.of(beside3), game.townView().tokens().stream().map(ReminderToken::id).toList());
	}

	private static Game markedOnDayOne() {
		Game game = dayOne(7);
		game.markForExecution(2);
		return game;
	}

	@Test
	void whatEveryoneIsToldWaitsWithItInOrderAndTheRestDoesNot() {
		Game game = dayOne(7);
		game.execute(2, true);
		game.townWatches(true);
		game.drainOutbox();
		game.sendPrivate(1, "Psst.");
		game.announce("Keep your voices down.");
		game.tellStoryteller("Theirs alone.");
		assertEquals(List.of("Psst.", "Theirs alone."), game.drainOutbox().stream().map(Message::text).toList());
		assertEquals(List.of(), game.drainOutbox());
		game.townWatches(false);
		assertEquals(List.of("P2 is executed.", "P2 dies.", "Keep your voices down."), toldEveryone(game));
		assertEquals(List.of(), game.drainOutbox(), "once");
	}

	@Test
	void whoeverComesOrGoesWhileTheyWatchDoesSoAtOnce() {
		Game game = dayOne(7);
		Seat tess = game.addTraveller("t", "Tess", SCAPEGOAT, Team.GOOD);
		game.markForExecution(tess.id());
		game.execute(2, true);
		game.townWatches(true);
		game.travellerLeaves(tess.id());
		Seat late = game.addTraveller("l", "Late", SCAPEGOAT, Team.GOOD);
		game.substitutePlayer(3, "new", "Newcomer");
		TownView town = game.townView();
		assertEquals(Optional.empty(), town.seat(tess.id()));
		assertNull(town.aboutToDie(), "the one who was marked has left");
		assertTrue(town(game, late.id()).alive());
		assertEquals("Newcomer", town(game, 3).name());
		assertTrue(town(game, 2).alive(), "the execution is still to be seen");
		assertEquals(4, town.votesToExecute());
	}

	@Test
	void aSecondExecutionDuringTheFirstWaitsWithIt() {
		Game game = dayOne(7);
		game.execute(2, true);
		game.townWatches(true);
		game.execute(3, true, true);
		assertFalse(game.townWatches(true));
		assertTrue(town(game, 2).alive());
		assertTrue(town(game, 3).alive());
		game.townWatches(false);
		assertFalse(town(game, 2).alive());
		assertFalse(town(game, 3).alive());
		// The next one is watched from how they see the game by now.
		game.execute(4, true, true);
		game.townWatches(true);
		assertFalse(town(game, 2).alive());
		assertTrue(town(game, 4).alive());
	}

	@Test
	void whatAPlayerIsToldInTheNightIsKeptAsToldInTheNight() {
		Game game = markedOnDayOne();
		game.advancePhase();
		game.townWatches(true);
		game.sendPrivate(1, "You learn a 1.");
		assertEquals(Phase.DAY, game.publicPhase());
		assertEquals(Phase.NIGHT, game.viewFor(1).inbox().getLast().phase());
	}

	@Test
	void beforeAnyExecutionThereIsNothingToWatch() {
		Game game = dayOne(7);
		assertFalse(game.townWatches(true));
		assertFalse(game.townIsWatching());
		game.kill(2, DeathCause.DAY_KILL);
		assertFalse(town(game, 2).alive());
	}

	private static List<String> toldEveryone(Game game) {
		return game.drainOutbox().stream().filter(m -> m.audience().equals(Audience.everyone())).map(Message::text).toList();
	}
}
