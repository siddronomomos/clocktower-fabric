package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Message;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import dev.clocktower.core.VoteResult;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Votes that count for more or less than one by a token beside the voter (the Bureaucrat's, the Thief's, the God of
 * Ug's hat), the tokens everyone sees, and every ghost vote given back at once.
 */
class VotesAndTokensTest {
	/** Seven players and a Bureaucrat in seat 8, on the first day. */
	private final Table t = withATraveller("bureaucrat");

	private static Table withATraveller(String character) {
		Table t = Table.amongAll("chef", "empath", "washerwoman", "librarian", "monk", "poisoner", "imp");
		t.game().addTraveller("uuid-8", "P8", Table.role(character), Team.GOOD);
		return t.start().next();
	}

	/** A vote on {@code nominee} counted by the clock, with these hands up. */
	private VoteResult vote(int nominator, int nominee, int... hands) {
		t.game().nominate(nominator, nominee);
		for (int hand : hands) {
			t.game().setHand(hand, true);
		}
		return t.game().closeVote();
	}

	private List<String> said() {
		return t.game().drainOutbox().stream().map(Message::text).toList();
	}

	@Test
	void theBureaucratsVoterCountsThreeTheThiefsOneFewerAndWithBothThreeFewer() {
		t.put("bureaucrat", "3 Votes", 1);
		VoteResult three = vote(2, 7, 1, 3);
		assertEquals(4, three.votes());
		assertEquals(VoteResult.Outcome.ABOUT_TO_DIE, three.outcome(), "four of the eight, with two hands up");
		t.put("thief", "Negative Vote", 4);
		assertEquals(3 - 1 + 1, vote(3, 6, 1, 4, 5).votes());
		t.put("thief", "Negative Vote", 1);
		VoteResult fewer = vote(4, 5, 1, 2);
		assertEquals(-3 + 1, fewer.votes());
		assertEquals(VoteResult.Outcome.NOT_ENOUGH, fewer.outcome());
		assertTrue(said().contains("P5 received -2 votes (4 needed). P7 is still about to die."));
	}

	@Test
	void theCountGoesOnFromWhatItHadComeTo() {
		t.put("bureaucrat", "3 Votes", 2);
		t.put("thief", "Negative Vote", 1);
		t.game().nominate(3, 7);
		for (int voter : List.of(1, 2, 4)) {
			t.game().setHand(voter, true);
		}
		assertEquals(Map.of(), t.game().runningCount());
		assertEquals(0, t.game().votesCounted());
		t.game().lockHand(8);
		t.game().lockHand(1);
		assertEquals(Map.of(1, -1), t.game().runningCount(), "it can go below nothing");
		for (int voter : List.of(2, 3, 4)) {
			t.game().lockHand(voter);
		}
		assertEquals(Map.of(1, -1, 2, 2, 4, 3), t.game().runningCount());
		assertEquals(3, t.game().votesCounted());
		assertEquals(3, t.game().closeVote().votes());
	}

	@Test
	void anExileIsNoMatterOfAbilities() {
		t.put("bureaucrat", "3 Votes", 1);
		t.game().callForExile(2, 8);
		t.game().setHand(1, true);
		t.game().setHand(2, true);
		assertEquals(2, t.game().closeVote().votes());
	}

	@Test
	void theTokenDoesNothingOnceItsCharactersAbilityIsGone() {
		t.put("bureaucrat", "3 Votes", 1);
		ReminderToken poisoned = t.game().placeReminder("poisoner", "Poisoned", 8, TokenEffect.POISONED);
		assertEquals(1, vote(1, 2, 1).votes(), "the Bureaucrat is poisoned");
		t.game().removeReminder(poisoned.id());
		assertEquals(3, vote(2, 3, 1).votes());
		t.game().kill(8, DeathCause.DAY_KILL);
		assertEquals(1, vote(3, 4, 1).votes(), "dead");
	}

	@Test
	void aTravellersTokensLeaveWithThem() {
		t.put("bureaucrat", "3 Votes", 1);
		t.put("thief", "Negative Vote", 2);
		t.game().travellerLeaves(8);
		assertEquals(List.of("Negative Vote"), t.game().reminders().stream().map(ReminderToken::label).toList());
		assertEquals(1, vote(3, 4, 1).votes());
	}

	@Test
	void theyStayWhileAnotherPlayerHasThatCharacter() {
		t.game().addTraveller("uuid-9", "P9", Table.role("bureaucrat"), Team.EVIL);
		t.put("bureaucrat", "3 Votes", 1);
		t.game().travellerLeaves(8);
		assertEquals(3, vote(3, 4, 1).votes());
	}

	/** Nobody has the Thief here: the Storyteller has put the token down of their own accord. */
	@Test
	void theTokenOfACharacterNobodyHasCounts() {
		t.put("thief", "Negative Vote", 1);
		assertEquals(-1, vote(1, 2, 1).votes());
		t.put("bureaucrat", "A note", 3);
		assertEquals(3, vote(2, 4, 3).votes(), "any token of theirs, as in the app");
		t.put("", "3 Votes", 5);
		assertEquals(1, vote(3, 6, 5).votes(), "a custom one is only words");
	}

	@Test
	void aDeadPlayersGhostVoteCountsAsManyAndIsSpentOnce() {
		t.put("bureaucrat", "3 Votes", 1);
		t.game().kill(1, DeathCause.DAY_KILL);
		assertEquals(3, vote(2, 3, 1).votes());
		assertFalse(t.seat(1).hasGhostVote());
	}

	/** They choose each night, not themselves, and the token goes at dusk like the Butler's. */
	@Test
	void theNightHelperLaysTheirTokens() {
		for (String[] traveller : new String[][] {{"bureaucrat", "3 Votes"}, {"thief", "Negative Vote"}}) {
			Table t = Table.amongAll("chef", "empath", "washerwoman", "librarian", "monk", "poisoner", "imp");
			t.game().addTraveller("uuid-8", "P8", Table.role(traveller[0]), Team.EVIL);
			t.start();
			assertFalse(t.runner().nightPrompt(8).orElseThrow().allowSelf());
			t.nightApplied(8, 3);
			assertEquals(List.of(traveller[1]), t.game().remindersOn(3).stream().map(ReminderToken::label).toList());
			t.next();
			assertEquals(1, t.game().remindersOn(3).size(), "all day");
			t.next();
			t.applyAll();
			assertEquals(List.of(), t.game().remindersOn(3), "until dusk");
		}
	}

	// ------------------------------------------------------------ the hat

	@Test
	void theHatIsSeenByEveryoneWhereverItGoes() {
		said();
		ReminderToken hat = t.put("godofug", "Hat", 2);
		assertTrue(hat.isPublic());
		assertEquals(List.of("The Storyteller places a \"Hat\" token by P2."), said());
		assertEquals(2, vote(1, 3, 2).votes(), "a Loric's token counts while it is there");
		said();
		t.game().moveReminder(hat.id(), 5);
		assertEquals(List.of("The Storyteller places a \"Hat\" token by P5."), said());
		t.game().moveReminder(hat.id(), 5);
		assertEquals(List.of(), said(), "it hasn't gone anywhere");
		ReminderToken mine = t.put("poisoner", "Poisoned", 1);
		t.game().moveReminder(mine.id(), 4);
		assertFalse(mine.isPublic());
		assertEquals(List.of(), said(), "nothing is said of any other");
	}

	@Test
	void aHatPutDownBeforeTheGameIsToldOfAsItBegins() {
		Game game = Table.amongAll("chef", "empath", "washerwoman", "poisoner", "imp").game();
		assertTrue(game.placeReminder("godofug", "Hat", 1, TokenEffect.NONE).isPublic());
		game.placeReminder("poisoner", "Poisoned", 2, TokenEffect.NONE);
		assertEquals(List.of(), game.drainOutbox());
		game.start();
		assertEquals(List.of("The game begins. Night 1 falls.", "The Storyteller places a \"Hat\" token by P1."),
			game.drainOutbox().stream().filter(message -> message.audience().equals(Audience.everyone())).map(Message::text).toList());
	}

	// ------------------------------------------------------------ ghost votes

	@Test
	void everySpentGhostVoteComesBackAtOnce() {
		assertEquals("Nobody has spent their ghost vote.", assertThrows(GameRuleException.class, t.game()::giveGhostVotes).getMessage());
		for (int seat : List.of(1, 2, 3)) {
			t.game().kill(seat, DeathCause.DAY_KILL);
		}
		vote(4, 5, 1, 3);
		said();
		t.game().giveGhostVotes();
		assertEquals(List.of("The dead have their ghost votes back: P1, P3."), said());
		assertTrue(t.game().seats().stream().allMatch(Seat::hasGhostVote));
	}
}
