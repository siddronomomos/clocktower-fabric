package dev.clocktower.core;

import static dev.clocktower.core.TestRoles.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class WinConditionTest {
	// In a 7-player test game, seats 1-5 are Townsfolk, 6 is the Minion, 7 is the Demon.

	@Test
	void demonExecutedProposesAGoodWinThatTheStorytellerConfirms() {
		Game game = dayOne(7);
		game.execute(7, true);
		assertEquals(Phase.DAY, game.phase(), "the game doesn't end until the Storyteller confirms");
		assertTrue(game.result().isEmpty());
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());

		GameResult result = game.confirmWin();
		assertEquals(Team.GOOD, result.winner());
		assertEquals(Phase.ENDED, game.phase());
		assertEquals(result, game.result().orElseThrow());
		assertTrue(game.pendingWin().isEmpty());
	}

	@Test
	void proposedWinIsToldOnlyToTheStoryteller() {
		Game game = dayOne(7);
		game.execute(7, true);
		List<Message> sent = game.drainOutbox();
		assertTrue(sent.stream().anyMatch(m -> m.audience().equals(Audience.storyteller()) && m.text().startsWith("Win condition met")));
		assertTrue(sent.stream().filter(m -> !m.audience().equals(Audience.storyteller()))
			.noneMatch(m -> m.text().contains("wins")), "players must not learn of a win before it's confirmed");
		game.confirmWin();
		assertTrue(PhaseAndDeathTest.publicTexts(game).contains("Good wins! The Demon is dead."));
	}

	@Test
	void dismissedWinLetsTheGameCarryOn() {
		Game game = dayOne(7);
		game.execute(7, true);
		assertThrows(GameRuleException.class, game::advancePhase, "can't move on while a win is waiting");
		game.dismissWin();
		assertTrue(game.pendingWin().isEmpty());
		game.advancePhase();
		assertEquals(Phase.NIGHT, game.phase());
		assertTrue(game.result().isEmpty());
	}

	@Test
	void executionAtDuskThatMeetsAWinKeepsTheDayOpen() {
		Game game = dayOne(7);
		VotingTest.vote(game, 1, 7, 1, 2, 3, 4);
		game.advancePhase(); // executes the Demon
		assertEquals(Phase.DAY, game.phase());
		assertTrue(game.pendingWin().isPresent());
		game.dismissWin();
		game.advancePhase();
		assertEquals(Phase.NIGHT, game.phase(), "no second execution; night falls");
	}

	@Test
	void goodWinIsProposedWhenTheDemonDiesAtNight() {
		Game game = startedGame(7);
		game.kill(7, DeathCause.NIGHT_KILL);
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
	}

	@Test
	void evilWinIsProposedWhenOnlyTwoPlayersAreLeftAlive() {
		Game game = dayOne(5); // seats 1-3 Townsfolk, 4 Minion, 5 Demon
		game.kill(1, DeathCause.DAY_KILL);
		game.kill(2, DeathCause.DAY_KILL);
		assertTrue(game.pendingWin().isEmpty(), "three players are still alive");
		game.execute(3, true);
		assertEquals(Team.EVIL, game.pendingWin().orElseThrow().winner());
	}

	@Test
	void travellersDontCountTowardTheLastTwo() {
		Game game = dayOne(5);
		game.addTraveller("t", "Tess", SCAPEGOAT, Team.GOOD);
		game.kill(1, DeathCause.DAY_KILL);
		game.kill(2, DeathCause.DAY_KILL);
		game.kill(3, DeathCause.DAY_KILL);
		assertEquals(Team.EVIL, game.pendingWin().orElseThrow().winner());
	}

	@Test
	void demonDeathBeatsTheLastTwoRule() {
		Game game = dayOne(5);
		game.kill(1, DeathCause.DAY_KILL);
		game.kill(2, DeathCause.DAY_KILL);
		game.execute(5, true); // three were alive; the Demon dies leaving two
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
	}

	@Test
	void winIsCheckedAgainAfterADismissal() {
		Game game = dayOne(5);
		game.kill(1, DeathCause.DAY_KILL);
		game.kill(2, DeathCause.DAY_KILL);
		game.kill(3, DeathCause.DAY_KILL);
		game.dismissWin();
		game.kill(4, DeathCause.DAY_KILL);
		assertEquals(Team.EVIL, game.pendingWin().orElseThrow().winner());
	}

	@Test
	void anAbilityHookCanPassOnTheDemonBeforeTheWinIsChecked() {
		Game game = dayOne(7);
		game.addListener(new GameListener() {
			@Override
			public void onDeath(Game g, Seat seat, DeathCause cause) {
				if (seat.trueRole().type() == CharacterType.DEMON) {
					g.changeCharacter(6, IMP, true);
				}
			}
		});
		game.execute(7, true);
		assertTrue(game.pendingWin().isEmpty(), "the Minion became the Demon, so no win is proposed");
		assertEquals(CharacterType.DEMON, game.seat(6).trueRole().type());
	}

	@Test
	void anAbilityCanProposeAWin() {
		Game game = dayOne(7);
		game.addListener(new GameListener() {
			@Override
			public void onExecution(Game g, Seat seat) {
				if (seat.id() == 3) {
					g.proposeWinner(Team.EVIL, "A special character was executed.");
				}
			}
		});
		game.execute(3, true);
		assertEquals(new GameResult(Team.EVIL, "A special character was executed."), game.pendingWin().orElseThrow());
	}

	@Test
	void storytellerCanDeclareAWinnerAtOnce() {
		Game game = dayOne(7);
		GameResult result = game.declareWinner(Team.EVIL, "Storyteller's call.");
		assertEquals(Team.EVIL, result.winner());
		assertEquals(Phase.ENDED, game.phase());
		assertThrows(GameRuleException.class, () -> game.nominate(1, 2));
		assertThrows(GameRuleException.class, () -> game.declareWinner(Team.GOOD, "again"));
	}

	@Test
	void confirmAndDismissNeedAWaitingWin() {
		Game game = dayOne(7);
		assertThrows(GameRuleException.class, game::confirmWin);
		assertThrows(GameRuleException.class, game::dismissWin);
	}

	@Test
	void brokenAbilityHookIsReportedAndSkipped() {
		Game game = dayOne(7);
		game.addListener(new GameListener() {
			@Override
			public void onDeath(Game g, Seat seat, DeathCause cause) {
				throw new IllegalStateException("bug in an ability");
			}
		});
		assertDoesNotThrow(() -> game.execute(7, true));
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
		assertTrue(game.log().stream().anyMatch(m -> m.audience().equals(Audience.storyteller())
			&& m.text().contains("bug in an ability")));
	}

	@Test
	void noWinnerDuringSetup() {
		assertTrue(seatedGame(5).checkWin().isEmpty());
	}
}
