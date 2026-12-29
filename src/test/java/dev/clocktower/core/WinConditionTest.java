package dev.clocktower.core;

import static dev.clocktower.core.TestRoles.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WinConditionTest {
	// In a 7-player test game, seats 1-5 are Townsfolk, 6 is the Minion, 7 is the Demon.

	@Test
	void demonExecutedProposesAGoodWinToTheStorytellerOnlyUntilTheyConfirmIt() {
		Game game = dayOne(7);
		game.execute(7, true);
		assertEquals(Phase.DAY, game.phase(), "the game doesn't end until the Storyteller confirms");
		assertTrue(game.result().isEmpty());
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
		List<Message> sent = game.drainOutbox();
		assertTrue(sent.stream().anyMatch(m -> m.audience().equals(Audience.storyteller()) && m.text().startsWith("Win condition met")));
		assertTrue(sent.stream().filter(m -> !m.audience().equals(Audience.storyteller()))
			.noneMatch(m -> m.text().contains("wins")), "players must not learn of a win before it's confirmed");

		GameResult result = game.confirmWin();
		assertEquals(Team.GOOD, result.winner());
		assertEquals(Phase.ENDED, game.phase());
		assertEquals(result, game.result().orElseThrow());
		assertTrue(game.pendingWin().isEmpty());
	}

	@Test
	void theTownIsToldThatTheGameIsOverAndWhoWonAsItSeesIt() {
		Game game = dayOne(7);
		game.declareWinner(Team.GOOD, null);
		assertEquals(Phase.DAY, game.publicPhase(), "for the town the game goes on");
		assertEquals(List.of(), PhaseAndDeathTest.publicTexts(game));
		assertFalse(game.townHasSeen(EndingSeen.NOTHING));
		assertTrue(game.townHasSeen(EndingSeen.BEGUN));
		assertEquals(Phase.ENDED, game.publicPhase());
		assertEquals(List.of("The game has ended."), PhaseAndDeathTest.publicTexts(game));
		// Who won is the Storyteller's to show, once: nobody can have seen it before.
		assertFalse(game.townHasSeen(EndingSeen.WINNER));
		assertFalse(game.resultAnnounced());
		assertTrue(game.announceResult());
		assertTrue(game.resultAnnounced());
		assertFalse(game.announceResult(), "only once");
		assertTrue(game.publicResult().isEmpty(), "shown, and not seen yet");
		assertEquals(List.of(), PhaseAndDeathTest.publicTexts(game));
		assertTrue(game.townHasSeen(EndingSeen.WINNER));
		assertEquals(game.result(), game.publicResult());
		assertEquals(List.of("The Good team has won!"), PhaseAndDeathTest.publicTexts(game));
		// What they have seen, they have seen.
		assertFalse(game.townHasSeen(EndingSeen.WINNER));
		assertFalse(game.townHasSeen(EndingSeen.NOTHING));
		assertEquals(Phase.ENDED, game.publicPhase());
		assertEquals(List.of(), PhaseAndDeathTest.publicTexts(game));
	}

	@Test
	void whoeverSeesAllOfTheEndAtOnceIsToldItInOrder() {
		Game game = dayOne(7);
		assertFalse(game.townHasSeen(EndingSeen.WINNER), "there is no end to see yet");
		game.declareWinner(Team.EVIL, null);
		game.announceResult();
		PhaseAndDeathTest.publicTexts(game);
		assertTrue(game.townHasSeen(EndingSeen.WINNER));
		assertEquals(List.of("The game has ended.", "The Evil team has won!"), PhaseAndDeathTest.publicTexts(game));
	}

	@Test
	void aDeathInTheNightTheGameEndedOnComesOutOnceTheEndingStands() {
		Game game = startedGame(7);
		game.kill(7, DeathCause.NIGHT_KILL);
		game.confirmWin();
		assertTrue(town(game, 7).alive(), "it is still night for the town");
		assertEquals(4, game.townView().votesToExecute());
		game.townHasSeen(EndingSeen.BEGUN);
		assertTrue(town(game, 7).alive(), "it can still be taken back");
		game.letTheEndingStand();
		assertFalse(town(game, 7).alive());
		assertEquals(3, game.townView().votesToExecute());
		assertThrows(GameRuleException.class, game::cancelEnding);
	}

	@Test
	void anEndingTakenBackInTheNightTellsNobodyWhoDiedInIt() {
		Game game = dayOne(7);
		game.kill(1, DeathCause.DAY_KILL);
		game.advancePhase(); // night 2
		game.kill(6, DeathCause.NIGHT_KILL);
		game.revive(1);
		TownView nightfall = game.townView();
		game.declareWinner(Team.GOOD, null);
		game.townHasSeen(EndingSeen.BEGUN);
		assertEquals(nightfall.seats(), game.townView().seats());
		game.cancelEnding();
		assertEquals(nightfall, game.townView());
		game.advancePhase();
		assertFalse(town(game, 6).alive());
		assertTrue(town(game, 1).alive());
	}

	@Test
	void anEndingCanBeTakenBackUntilEveryoneKnowsWhoWon() {
		Game game = dayOne(7);
		Phase was = game.phase();
		int day = game.day();
		game.declareWinner(Team.EVIL, null);
		game.townHasSeen(EndingSeen.BEGUN);
		assertEquals(Phase.ENDED, game.phase());
		PhaseAndDeathTest.publicTexts(game);
		// A wrong click: the game goes on from where it was, with no winner.
		game.cancelEnding();
		assertEquals(was, game.phase());
		assertEquals(day, game.day());
		assertTrue(game.result().isEmpty());
		assertTrue(PhaseAndDeathTest.publicTexts(game).contains("The game goes on."));
		assertThrows(GameRuleException.class, game::cancelEnding, "it hasn't ended");
		// Taken back before the town saw anything of it, there is nothing to tell them.
		game.declareWinner(Team.EVIL, null);
		game.cancelEnding();
		assertEquals(was, game.publicPhase());
		assertEquals(List.of(), PhaseAndDeathTest.publicTexts(game));
		// Once who won has been shown, it stands.
		game.declareWinner(Team.GOOD, null);
		game.announceResult();
		assertThrows(GameRuleException.class, game::cancelEnding);
		assertEquals(Phase.ENDED, game.phase());
	}

	@Test
	void whoCameBackInTheNightIsAliveToTheTownOnceTheEndingStands() {
		Game game = dayOne(7);
		game.kill(1, DeathCause.DAY_KILL);
		game.advancePhase(); // night 2
		game.revive(1);
		game.declareWinner(Team.GOOD, null);
		game.announceResult();
		assertFalse(town(game, 1).alive(), "for the town it is still night");
		game.townHasSeen(EndingSeen.BEGUN);
		assertTrue(town(game, 1).alive());
	}

	@Test
	void whatAPlayerIsToldBeforeTheTownSeesTheEndBelongsToTheDay() {
		Game game = dayOne(7);
		game.declareWinner(Team.GOOD, null);
		game.sendPrivate(1, "A word with you.");
		assertEquals(Phase.DAY, game.seat(1).inbox().getLast().phase(), "their list of what they were told doesn't give it away");
		game.townHasSeen(EndingSeen.BEGUN);
		game.sendPrivate(1, "Another.");
		assertEquals(Phase.ENDED, game.seat(1).inbox().getLast().phase());
	}

	@Test
	void theEndOfTheGameCancelsAnOpenVote() {
		Game game = dayOne(7);
		game.nominate(1, 2);
		PhaseAndDeathTest.publicTexts(game);
		game.declareWinner(Team.EVIL, null);
		assertTrue(game.currentVote().isEmpty());
		assertEquals(List.of("The vote is cancelled."), PhaseAndDeathTest.publicTexts(game));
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
		assertEquals(new PhaseChange.Dusk(new ExecutionResult(game.seat(7), ExecutionResult.Outcome.DIED), false),
			game.advancePhase()); // executes the Demon
		assertEquals(Phase.DAY, game.phase());
		assertTrue(game.pendingWin().isPresent());
		game.dismissWin();
		assertEquals(new PhaseChange.Dusk(null, true), game.advancePhase(), "no second execution; night falls");
		assertEquals(Phase.NIGHT, game.phase());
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
	void aWaitingWinStandsUntilTheStorytellerAnswersIt() {
		Game game = dayOne(5); // seats 1-3 Townsfolk, 4 Minion, 5 Demon
		game.kill(1, DeathCause.DAY_KILL);
		game.execute(5, true);
		game.changeCharacter(4, IMP, false); // the Storyteller makes the Minion the Demon, and leaves the win waiting
		game.kill(2, DeathCause.DAY_KILL);
		assertEquals(new GameResult(Team.GOOD, "The Demon is dead."), game.pendingWin().orElseThrow(),
			"two are left with a Demon among them, and the win waiting is still the one the Storyteller hasn't answered");
	}

	@Test
	void theGameGoingOnAnswersOnlyTheDemonsDeath() {
		Game good = dayOne(7);
		good.execute(7, true);
		good.dismissDemonIsDead();
		assertTrue(good.pendingWin().isEmpty());

		Game evil = dayOne(5); // seats 1-3 Townsfolk, 4 Minion, 5 Demon
		evil.kill(1, DeathCause.DAY_KILL);
		evil.kill(2, DeathCause.DAY_KILL);
		evil.execute(3, true);
		evil.drainOutbox();
		evil.dismissDemonIsDead();
		assertEquals(new GameResult(Team.EVIL, "Only two players are left alive."), evil.pendingWin().orElseThrow(),
			"a win for two left alive stays");
		assertTrue(evil.drainOutbox().isEmpty());

		assertDoesNotThrow(dayOne(7)::dismissDemonIsDead, "nothing waits: nothing to dismiss");
	}

	@Test
	void aPlayerWhoLivesOnCountsAmongTheLivingAndAsTheDemon() {
		Game game = dayOne(5); // seats 1-3 Townsfolk, 4 Minion, 5 Demon
		game.execute(5, true);
		game.drainOutbox();
		game.livesOn(5);
		assertTrue(game.pendingWin().isEmpty(), "the Demon lives on");
		assertEquals(List.of("Win dismissed (Good: The Demon is dead.). The game continues.", "P5 lives on, dead to everyone's eyes only."),
			storytellerTexts(game));
		assertTrue(game.onlyLooksDead(game.seat(5)));
		assertFalse(game.seat(5).isAlive(), "dead to everyone's eyes");
		game.kill(1, DeathCause.DAY_KILL);
		game.kill(2, DeathCause.DAY_KILL);
		assertTrue(game.pendingWin().isEmpty(), "two look alive, and the Demon is the third");
		game.kill(3, DeathCause.DAY_KILL);
		assertEquals(new GameResult(Team.EVIL, "Only two players are left alive."), game.pendingWin().orElseThrow());
	}

	@Test
	void livingOnOnceTheStorytellerHasDismissedTheWinDismissesNothing() {
		Game game = dayOne(7);
		game.execute(7, true);
		game.dismissWin();
		game.drainOutbox();
		game.livesOn(7);
		assertEquals(List.of("P7 lives on, dead to everyone's eyes only."), storytellerTexts(game));
		assertTrue(game.onlyLooksDead(game.seat(7)));
	}

	@Test
	void aPlayerWhoOnlyLooksDeadDiesForGoodUnseenAndTheWinIsChecked() {
		Game game = dayOne(7);
		game.execute(7, true);
		game.livesOn(7);
		game.drainOutbox();
		game.killForGood(7, DeathCause.DAY_KILL);
		assertFalse(game.onlyLooksDead(game.seat(7)));
		List<Message> sent = game.drainOutbox();
		assertTrue(sent.stream().noneMatch(m -> m.audience().equals(Audience.everyone())), "the town saw them die before");
		assertEquals(List.of("P7 dies, this time for good.",
			"Win condition met: Good wins. The Demon is dead. Confirm to end the game, or dismiss if an ability changes this."),
			sent.stream().filter(m -> m.audience().equals(Audience.storyteller())).map(Message::text).toList());
		assertEquals(new GameResult(Team.GOOD, "The Demon is dead."), game.pendingWin().orElseThrow());
	}

	@Test
	void onlyAPlayerWhoOnlyLooksDeadCanDieForGood() {
		Game game = dayOne(7);
		assertThrows(GameRuleException.class, () -> game.killForGood(1, DeathCause.DAY_KILL), "alive");
		game.kill(2, DeathCause.DAY_KILL);
		game.drainOutbox();
		assertThrows(GameRuleException.class, () -> game.killForGood(2, DeathCause.DAY_KILL), "dead to everyone, and in truth");
		assertTrue(game.drainOutbox().isEmpty(), "and nothing has happened");
	}

	@Test
	void anExecutionKillsForGoodBeforeAbilitiesHearOfIt() {
		Game game = dayOne(7);
		game.execute(7, true);
		game.livesOn(7);
		game.advancePhase(); // night 2
		game.advancePhase(); // day 2
		List<Boolean> looked = new ArrayList<>();
		game.addListener(new GameListener() {
			@Override
			public void onExecution(Game g, Seat seat) {
				looked.add(g.onlyLooksDead(seat));
			}
		});
		game.drainOutbox();
		assertEquals(new ExecutionResult(game.seat(7), ExecutionResult.Outcome.ALREADY_DEAD), game.execute(7, true));
		assertEquals(List.of(false), looked, "the game sees it at once");
		List<Message> sent = game.drainOutbox();
		assertEquals(List.of("P7 is executed."),
			sent.stream().filter(m -> m.audience().equals(Audience.everyone())).map(Message::text).toList());
		assertEquals(List.of("P7 dies, this time for good.",
			"Win condition met: Good wins. The Demon is dead. Confirm to end the game, or dismiss if an ability changes this."),
			sent.stream().filter(m -> m.audience().equals(Audience.storyteller())).map(Message::text).toList());
	}

	@Test
	void anExecutionTheyDontDieOfLeavesThemLookingDead() {
		Game game = dayOne(7);
		game.execute(7, true);
		game.livesOn(7);
		game.advancePhase(); // night 2
		game.advancePhase(); // day 2
		game.drainOutbox();
		assertEquals(new ExecutionResult(game.seat(7), ExecutionResult.Outcome.ALREADY_DEAD), game.execute(7, false));
		assertTrue(game.onlyLooksDead(game.seat(7)));
		assertEquals(List.of("P7 was already dead."), storytellerTexts(game));
		assertTrue(game.pendingWin().isEmpty());
	}

	@Test
	void executingSomeoneReallyDeadIsNoDeathForGood() {
		Game game = dayOne(7);
		game.kill(1, DeathCause.DAY_KILL);
		game.drainOutbox();
		assertEquals(new ExecutionResult(game.seat(1), ExecutionResult.Outcome.ALREADY_DEAD), game.execute(1, true));
		assertEquals(List.of("P1 was already dead."), storytellerTexts(game));
	}

	@Test
	void aDeathEndsLookingDead() {
		Game game = dayOne(7);
		game.execute(7, true);
		game.livesOn(7);
		game.revive(7);
		assertFalse(game.onlyLooksDead(game.seat(7)), "alive again");
		game.kill(7, DeathCause.DAY_KILL);
		assertFalse(game.onlyLooksDead(game.seat(7)), "they were alive to die: whatever they looked like before is over");
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
	}

	@Test
	void aDeathForGoodIsADeathAbilitiesHearOfOnce() {
		List<DeathCause> heard = new ArrayList<>();
		List<Boolean> winWaiting = new ArrayList<>();
		GameListener listening = new GameListener() {
			@Override
			public void onDeath(Game g, Seat seat, DeathCause cause) {
				heard.add(cause);
				winWaiting.add(g.pendingWin().isPresent());
			}
		};
		Game killed = dayOne(7);
		killed.execute(7, true);
		killed.livesOn(7);
		killed.addListener(listening);
		killed.killForGood(7, DeathCause.DAY_KILL);
		assertEquals(List.of(DeathCause.DAY_KILL), heard);
		assertEquals(List.of(false), winWaiting, "heard before the win is checked");
		assertEquals(Team.GOOD, killed.pendingWin().orElseThrow().winner());

		heard.clear();
		winWaiting.clear();
		Game executed = dayOne(7);
		executed.execute(7, true);
		executed.livesOn(7);
		executed.advancePhase(); // night 2
		executed.advancePhase(); // day 2
		executed.addListener(listening);
		assertEquals(new ExecutionResult(executed.seat(7), ExecutionResult.Outcome.ALREADY_DEAD), executed.execute(7, true),
			"the town saw them die before");
		assertEquals(List.of(DeathCause.EXECUTION), heard);
		assertEquals(List.of(false), winWaiting, "heard before the win is checked");
		assertEquals(Team.GOOD, executed.pendingWin().orElseThrow().winner());
	}

	@Test
	void aDemonWhoOnlyLooksDeadIsADemonAlive() {
		Game game = dayOne(7);
		assertTrue(game.demonAlive());
		game.execute(7, true);
		assertFalse(game.demonAlive());
		game.livesOn(7);
		assertTrue(game.demonAlive(), "dead to everyone's eyes only");
	}

	/** Whom a contest and an explosion begin with: with two alive it isn't clear. */
	@Test
	void theOneDemonIsTheOnlyOneReallyAlive() {
		Game game = dayOne(7);
		assertEquals(Optional.of(game.seat(7)), game.theOneDemon());
		game.changeCharacter(6, IMP, false);
		assertEquals(Optional.empty(), game.theOneDemon());
		game.execute(7, true);
		assertEquals(Optional.of(game.seat(6)), game.theOneDemon());
		game.livesOn(7);
		assertEquals(Optional.empty(), game.theOneDemon());
		game.kill(6, DeathCause.DAY_KILL);
		assertEquals(Optional.of(game.seat(7)), game.theOneDemon(), "though it looks dead");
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
	void anExecutionThatEndsTheGameInAHookDoesNothingMoreToThePlayer() {
		GameListener endsTheGame = new GameListener() {
			@Override
			public void onExecution(Game g, Seat seat) {
				g.declareWinner(Team.EVIL, "A special character was executed.");
			}
		};
		Game game = dayOne(7);
		game.addListener(endsTheGame);
		assertEquals(new ExecutionResult(game.seat(3), ExecutionResult.Outcome.SPARED), game.execute(3, true));
		assertTrue(game.seat(3).isAlive());
		assertEquals(Phase.ENDED, game.phase());

		Game dead = dayOne(7);
		dead.kill(3, DeathCause.DAY_KILL);
		dead.addListener(endsTheGame);
		assertEquals(new ExecutionResult(dead.seat(3), ExecutionResult.Outcome.ALREADY_DEAD), dead.execute(3, true), "they were dead before it");
	}

	@Test
	void duskWhoseExecutionEndsTheGameInAHookSaysNightDidNotFall() {
		Game game = dayOne(7);
		game.addListener(new GameListener() {
			@Override
			public void onExecution(Game g, Seat seat) {
				g.declareWinner(Team.EVIL, "A special character was executed.");
			}
		});
		game.markForExecution(3);
		assertEquals(new PhaseChange.Dusk(new ExecutionResult(game.seat(3), ExecutionResult.Outcome.SPARED), false), game.advancePhase());
		assertEquals(Phase.ENDED, game.phase());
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

	private static List<String> storytellerTexts(Game game) {
		return game.drainOutbox().stream().filter(m -> m.audience().equals(Audience.storyteller())).map(Message::text).toList();
	}
}
