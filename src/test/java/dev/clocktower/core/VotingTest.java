package dev.clocktower.core;

import static dev.clocktower.core.TestRoles.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class VotingTest {
	@Test
	void thresholdIsHalfTheLivingPlayersRoundedUpTravellersIncluded() {
		Game game = dayOne(7);
		assertEquals(4, game.voteThreshold());
		game.kill(1, DeathCause.DAY_KILL);
		assertEquals(3, game.voteThreshold());
		Game eight = dayOne(8);
		assertEquals(4, eight.voteThreshold());

		Game travellers = dayOne(7);
		travellers.addTraveller("t", "Tess", SCAPEGOAT, Team.GOOD);
		assertEquals(4, travellers.voteThreshold()); // 8 living -> 4
		travellers.addTraveller("u", "Uma", SCAPEGOAT, Team.GOOD);
		assertEquals(5, travellers.voteThreshold()); // 9 living -> 5
	}

	@Test
	void enoughVotesPutsNomineeAboutToDie() {
		Game game = dayOne(7);
		VoteResult result = vote(game, 1, 2, 1, 3, 4, 5);
		assertEquals(VoteResult.Outcome.ABOUT_TO_DIE, result.outcome());
		assertEquals(4, result.votes());
		assertEquals(2, game.aboutToDie().orElseThrow().id());
	}

	@Test
	void tooFewVotesDoesNothing() {
		Game game = dayOne(7);
		VoteResult result = vote(game, 1, 2, 1, 3, 4);
		assertEquals(VoteResult.Outcome.NOT_ENOUGH, result.outcome());
		assertTrue(game.aboutToDie().isEmpty());
	}

	@Test
	void tieWithLeaderMeansNobodyIsAboutToDieAndNextMustBeatTheTie() {
		Game game = dayOne(7);
		vote(game, 1, 2, 1, 3, 4, 5);
		VoteResult tie = vote(game, 3, 4, 1, 2, 3, 5);
		assertEquals(VoteResult.Outcome.TIED, tie.outcome());
		assertTrue(game.aboutToDie().isEmpty());

		VoteResult sameAgain = vote(game, 5, 6, 1, 2, 3, 4);
		assertEquals(VoteResult.Outcome.TIED, sameAgain.outcome(), "matching the tie is still a tie");

		VoteResult beats = vote(game, 6, 7, 1, 2, 3, 4, 5);
		assertEquals(VoteResult.Outcome.ABOUT_TO_DIE, beats.outcome());
		assertEquals(7, game.aboutToDie().orElseThrow().id());
	}

	@Test
	void fewerVotesThanLeaderKeepsLeaderAboutToDie() {
		Game game = dayOne(7);
		vote(game, 1, 2, 1, 3, 4, 5, 6);
		VoteResult lower = vote(game, 3, 4, 1, 2, 3, 5);
		assertEquals(VoteResult.Outcome.NOT_ENOUGH, lower.outcome());
		assertEquals(2, game.aboutToDie().orElseThrow().id());
	}

	@Test
	void eachPlayerNominatesAndIsNominatedOncePerDayAndTheLimitsResetEachDay() {
		Game game = dayOne(7);
		vote(game, 1, 2);
		assertThrows(GameRuleException.class, () -> game.nominate(1, 3), "nominator already used");
		assertThrows(GameRuleException.class, () -> game.nominate(3, 2), "nominee already used");
		game.nominate(3, 1);
		game.closeVote();
		game.advancePhase();
		game.advancePhase();
		game.nominate(1, 2);
	}

	@Test
	void whoMayNominateWhomAndWhen() {
		assertThrows(GameRuleException.class, () -> startedGame(7).nominate(1, 2), "only by day");
		Game game = dayOne(7);
		game.kill(1, DeathCause.DAY_KILL);
		assertThrows(GameRuleException.class, () -> game.nominate(1, 2), "the dead can't nominate");
		game.nominate(2, 1);
		assertThrows(GameRuleException.class, () -> game.nominate(3, 4), "one vote at a time");
		game.closeVote();
		assertEquals(3, game.nominate(3, 3).nomineeSeatId(), "a player may nominate themselves");
		game.closeVote();
		Seat traveller = game.addTraveller("t", "Tess", SCAPEGOAT, Team.GOOD);
		assertEquals(traveller.id(), game.nominate(4, traveller.id()).nomineeSeatId(), "Travellers can be nominated for execution too");
	}

	@Test
	void aDeadVoterSpendsTheirGhostVoteButOneWhoLowersTheirHandKeepsIt() {
		Game game = dayOne(7);
		game.kill(1, DeathCause.DAY_KILL);
		game.nominate(2, 3);
		game.setHand(1, true);
		game.setHand(1, false);
		game.closeVote();
		assertTrue(game.seat(1).hasGhostVote());
		vote(game, 4, 5, 1);
		assertFalse(game.seat(1).hasGhostVote());
		game.nominate(5, 6);
		assertThrows(GameRuleException.class, () -> game.setHand(1, true));
	}

	@Test
	void votingOrderStartsAfterNomineeAndEndsWithNominee() {
		Game game = dayOne(5);
		game.nominate(1, 3);
		assertEquals(List.of(4, 5, 1, 2, 3), game.votingOrder());
	}

	@Test
	void cancelledVoteChangesNothingButUsesUpTheNomination() {
		Game game = dayOne(7);
		game.nominate(1, 2);
		game.setHand(3, true);
		game.cancelVote();
		assertTrue(game.aboutToDie().isEmpty());
		assertTrue(game.currentVote().isEmpty());
		assertThrows(GameRuleException.class, () -> game.nominate(1, 4));
	}

	@Test
	void anyoneCanCallForExileAndDeadVoteFreely() {
		Game game = dayOne(7);
		Seat traveller = game.addTraveller("t", "Tess", SCAPEGOAT, Team.EVIL);
		game.kill(1, DeathCause.DAY_KILL);
		game.callForExile(1, traveller.id());
		for (int voter = 1; voter <= 4; voter++) {
			game.setHand(voter, true);
		}
		VoteResult result = game.closeVote();
		assertEquals(VoteResult.Outcome.EXILED, result.outcome());
		assertTrue(traveller.isExiled());
		assertFalse(traveller.isAlive());
		assertTrue(game.seat(1).hasGhostVote(), "voting on an exile doesn't use the ghost vote");
		assertFalse(game.executedToday(), "an exile is not an execution");
	}

	@Test
	void exileNeedsEnoughVotesAndOnlyTravellers() {
		Game game = dayOne(7);
		Seat traveller = game.addTraveller("t", "Tess", SCAPEGOAT, Team.GOOD);
		assertThrows(GameRuleException.class, () -> game.callForExile(1, 2));
		game.callForExile(1, traveller.id());
		game.setHand(2, true);
		assertEquals(VoteResult.Outcome.NOT_ENOUGH, game.closeVote().outcome());
		assertTrue(traveller.isAlive());
		assertThrows(GameRuleException.class, () -> game.callForExile(3, traveller.id()), "once per Traveller per day");
	}

	@Test
	void anExileNeedsHalfOfAllThePlayersTheDeadOnesToo() {
		Game game = dayOne(7);
		Seat traveller = game.addTraveller("t", "Tess", SCAPEGOAT, Team.GOOD);
		game.kill(1, DeathCause.DAY_KILL);
		game.kill(2, DeathCause.DAY_KILL);
		// Eight players, six alive: an execution needs three votes, an exile four.
		assertEquals(3, game.voteThreshold());
		assertEquals(4, game.exileThreshold());
		game.callForExile(3, traveller.id());
		assertEquals(4, game.currentThreshold(), "the open vote is an exile");
		assertEquals(4, game.townView().votesNeeded(), "the town counts an exile the same");
		for (int voter = 3; voter <= 5; voter++) {
			game.setHand(voter, true);
		}
		VoteResult result = game.closeVote();
		assertEquals(VoteResult.Outcome.NOT_ENOUGH, result.outcome(), "three of eight is not half");
		assertEquals(4, result.threshold());
		assertEquals(3, game.currentThreshold(), "with no vote open, an execution's");
	}

	@Test
	void exileDoesNotAffectWhoIsAboutToDie() {
		Game game = dayOne(7);
		Seat traveller = game.addTraveller("t", "Tess", SCAPEGOAT, Team.GOOD);
		vote(game, 1, 2, 1, 3, 4, 5);
		game.callForExile(3, traveller.id());
		for (int voter = 1; voter <= 5; voter++) {
			game.setHand(voter, true);
		}
		game.closeVote();
		assertEquals(2, game.aboutToDie().orElseThrow().id());
	}

	/** Nominates and closes a vote with the given hands raised. */
	static VoteResult vote(Game game, int nominator, int nominee, int... voters) {
		game.nominate(nominator, nominee);
		for (int voter : voters) {
			game.setHand(voter, true);
		}
		return game.closeVote();
	}
}
