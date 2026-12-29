package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Message;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.Team;
import dev.clocktower.core.VoteResult;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Votes nobody but the Storyteller sees the count of: with an Organ Grinder at work. */
class SecretVoteTest {
	/** Seven players, the Organ Grinder in seat 6, on the first day. */
	private final Table t = Table.amongAll("chef", "empath", "washerwoman", "librarian", "monk", "organgrinder", "imp").start().next();
	private final Game game = t.game();

	private VoteResult vote(int nominator, int nominee, int... hands) {
		game.nominate(nominator, nominee);
		return count(hands);
	}

	private VoteResult count(int... hands) {
		for (int hand : hands) {
			game.setHand(hand, true);
		}
		return game.closeVote();
	}

	private List<String> said(Audience.Kind to) {
		List<Message> all = game.drainOutbox();
		return all.stream().filter(message -> message.audience().kind() == to).map(Message::text).toList();
	}

	private Integer marked() {
		return game.townView().aboutToDie();
	}

	private boolean seemsToHaveTheirVote(int seat) {
		return game.townView().seat(seat).orElseThrow().hasGhostVote();
	}

	@Test
	void theTownHearsOnlyThatItIsOver() {
		game.drainOutbox();
		VoteResult result = vote(1, 7, 1, 2, 3, 4);
		assertEquals(VoteResult.Outcome.ABOUT_TO_DIE, result.outcome());
		List<Message> all = game.drainOutbox();
		assertEquals(List.of("P1 nominates P7. The vote is secret.", "The vote is over. Who is about to die is secret until dusk."),
			all.stream().filter(message -> message.audience().kind() == Audience.Kind.EVERYONE).map(Message::text).toList());
		assertEquals(List.of("P7 received 4 votes (4 needed). P7 is about to die."),
			all.stream().filter(message -> message.audience().kind() == Audience.Kind.STORYTELLER).map(Message::text).toList());
		assertEquals(7, game.aboutToDie().orElseThrow().id());
		assertNull(marked());
		t.next();
		assertTrue(said(Audience.Kind.EVERYONE).contains("P7 is executed."), "at dusk they learn it");
	}

	/** By the night nobody is about to die, and there is nothing left to keep from the town. */
	@Test
	void whoIsAboutToDieIsSecretUntilDuskAndNoLonger() {
		vote(1, 7, 1);
		assertTrue(game.markIsSecret());
		t.next();
		assertFalse(game.markIsSecret());
	}

	@Test
	void onlyWhileTheOrganGrinderIsAtWork() {
		ReminderToken drunk = t.put("organgrinder", "Drunk", 6);
		assertFalse(game.nominate(1, 2).isSecret());
		game.cancelVote();
		game.removeReminder(drunk.id());
		assertTrue(game.nominate(2, 3).isSecret());
		game.cancelVote();
		game.kill(6, DeathCause.DAY_KILL);
		assertFalse(game.nominate(3, 4).isSecret());
	}

	@Test
	void anExileIsNeverSecret() {
		game.addTraveller("uuid-8", "P8", Table.role("thief"), Team.GOOD);
		assertFalse(game.callForExile(1, 8).isSecret());
		assertEquals("An exile is never secret.", assertThrows(GameRuleException.class, () -> game.setVoteSecret(true)).getMessage());
	}

	/** A hand that went up in secret isn't shown, nor one that everybody saw kept from them. */
	@Test
	void switchedByTheStorytellerEveryHandComesDownFirst() {
		game.nominate(1, 7);
		game.setHand(2, true);
		game.setHand(3, true);
		game.setVoteSecret(false);
		assertFalse(game.currentVote().orElseThrow().isSecret());
		assertEquals(List.of(), List.copyOf(game.currentVote().orElseThrow().raisedHands()));
		game.setHand(4, true);
		game.drainOutbox();
		game.setVoteSecret(false);
		assertEquals(List.of(4), List.copyOf(game.currentVote().orElseThrow().raisedHands()), "it isn't already");
		assertEquals(List.of(), said(Audience.Kind.EVERYONE));
		game.setVoteSecret(true);
		assertEquals(List.of("The vote is secret now: raise your hands again."), said(Audience.Kind.EVERYONE));
		assertEquals(List.of(), List.copyOf(game.currentVote().orElseThrow().raisedHands()));
		game.lockHand(1);
		assertEquals("The vote is being counted already.", assertThrows(GameRuleException.class, () -> game.setVoteSecret(true)).getMessage());
	}

	/**
	 * On a day with secret votes and open ones, what the open ones say gives nothing of the others away: that somebody is
	 * about to die by five votes would say that the secret one had come to fewer.
	 */
	@Test
	void anOpenVoteAfterASecretOneSaysNothingOfWhoIsAboutToDie() {
		vote(1, 7, 1, 2, 3, 4, 5);
		game.nominate(2, 1);
		game.setVoteSecret(false);
		game.drainOutbox();
		assertEquals(VoteResult.Outcome.NOT_ENOUGH, count(1, 2, 3, 4).outcome(), "five hands were up before");
		List<Message> all = game.drainOutbox();
		assertEquals(List.of("P1 received 4 votes (4 needed). Who is about to die is secret until dusk."),
			all.stream().filter(m -> m.audience().kind() == Audience.Kind.EVERYONE).map(Message::text).toList());
		assertEquals(List.of("P7 is still about to die."), all.stream().filter(m -> m.audience().kind() == Audience.Kind.STORYTELLER).map(Message::text).toList());
		assertNull(marked());
		game.nominate(3, 2);
		game.setVoteSecret(false);
		game.drainOutbox();
		count(1, 2, 3, 4, 5, 6);
		assertEquals(List.of("P2 received 6 votes (4 needed). Who is about to die is secret until dusk."), said(Audience.Kind.EVERYONE));
		assertNull(marked());
		assertEquals(2, game.aboutToDie().orElseThrow().id());
	}

	/** The mark of an open vote goes out of the town's sight with the first secret one, and it is told why. */
	@Test
	void aMarkEveryoneSawIsSecretFromTheFirstSecretVoteOn() {
		game.nominate(1, 7);
		game.setVoteSecret(false);
		count(1, 2, 3, 4);
		assertEquals(7, marked());
		game.drainOutbox();
		vote(2, 1, 1);
		assertNull(marked());
		assertEquals("The vote is over. Who is about to die is secret until dusk.", said(Audience.Kind.EVERYONE).getLast());
	}

	/** By their official jinx both are drunk then, and the votes are open. */
	@Test
	void anAlchemistWithTheSameAbilityMakesThemOpen() {
		Table two = Table.amongAll("chef", "empath", "washerwoman", "librarian", "organgrinder", "organgrinder", "imp").start().next();
		two.put("alchemist", "Is The Alchemist", 5);
		assertFalse(two.game().nominate(1, 2).isSecret());
		two.game().cancelVote();
		two.put("poisoner", "Poisoned", 6);
		assertTrue(two.game().nominate(2, 3).isSecret(), "one of them isn't at work");
		assertEquals("Organ Grinder", two.game().votesHiddenBy().orElseThrow().name());
		assertTrue(Table.of("chef", "empath", "washerwoman", "librarian", "imp").start().next().game().votesHiddenBy().isEmpty());
	}

	/** The Vigormortis killed them and they keep their ability: an open vote would tell the town who they were. */
	@Test
	void anOrganGrinderWhoKeepsTheirAbilityDeadKeepsTheVotesSecret() {
		game.kill(6, DeathCause.DAY_KILL);
		t.put("vigormortis", "Has Ability", 6);
		assertTrue(game.nominate(1, 2).isSecret());
	}

	/** The Preacher's choice has no ability. */
	@Test
	void anOrganGrinderThePreacherChoseHasNoAbility() {
		t.put("preacher", "No Ability", 6);
		assertFalse(game.nominate(1, 2).isSecret());
	}

	/** By their official jinx a Butler may raise their hand in a secret vote, and it counts only if their master's is up. */
	@Test
	void aButlersVoteCountsInSecretOnlyWithTheirMasters() {
		Table with = Table.amongAll("butler", "empath", "washerwoman", "librarian", "monk", "organgrinder", "imp").start();
		with.put("butler", "Master", 2);
		with.next();
		Game game = with.game();
		game.nominate(3, 7);
		List.of(1, 3, 4, 5).forEach(hand -> game.setHand(hand, true));
		game.drainOutbox();
		assertEquals(3, game.closeVote().votes());
		assertEquals(List.of("P7 received 3 votes (4 needed). Nobody is about to die.", "P1's vote doesn't count: P2 didn't vote."),
			game.drainOutbox().stream().filter(m -> m.audience().kind() == Audience.Kind.STORYTELLER).map(Message::text).toList());
		game.nominate(4, 7, true);
		List.of(1, 2, 3, 4).forEach(hand -> game.setHand(hand, true));
		assertEquals(4, game.closeVote().votes());
		game.nominate(5, 6);
		game.setVoteSecret(false);
		List.of(1, 3).forEach(hand -> game.setHand(hand, true));
		assertEquals(2, game.closeVote().votes(), "in an open one the Butler sees for themself");
	}

	@Test
	void theStorytellersOwnMarkIsTheirsToKnowAfterASecretVote() {
		game.markForExecution(3);
		assertEquals(3, marked());
		vote(1, 7, 1);
		game.drainOutbox();
		game.markForExecution(4);
		game.markForExecution(null);
		List<Message> all = game.drainOutbox();
		assertTrue(all.stream().allMatch(message -> message.audience().kind() == Audience.Kind.STORYTELLER));
		assertEquals(List.of("P4 is marked for execution.", "Nobody is marked for execution now."), all.stream().map(Message::text).toList());
		t.next();
		t.next();
		game.markForExecution(4);
		assertEquals(4, marked(), "a new day");
	}

	/** By the official page a dead player's vote token goes at the end of the day: until then only they and the Storyteller know. */
	@Test
	void aGhostVoteSpentInSecretIsSeenToGoAtDusk() {
		game.kill(2, DeathCause.DAY_KILL);
		game.kill(3, DeathCause.DAY_KILL);
		vote(1, 7, 2);
		assertFalse(game.seat(2).hasGhostVote());
		assertFalse(game.seat(2).canVoteForExecution(), "it is spent all the same");
		assertTrue(seemsToHaveTheirVote(2));
		t.next();
		assertFalse(seemsToHaveTheirVote(2));
		assertTrue(seemsToHaveTheirVote(3));
	}

	@Test
	void givenBackBeforeDuskNobodyHearsThatItWasSpent() {
		for (int dead : List.of(1, 2, 3)) {
			game.kill(dead, DeathCause.DAY_KILL);
		}
		game.takeGhostVote(3);
		vote(4, 7, 1, 2);
		game.drainOutbox();
		game.giveGhostVote(1);
		assertEquals(List.of(), said(Audience.Kind.EVERYONE));
		game.giveGhostVotes();
		assertEquals(List.of("The dead have their ghost votes back: P3."), said(Audience.Kind.EVERYONE));
		assertTrue(game.seat(1).hasGhostVote() && game.seat(2).hasGhostVote());
		t.next();
		assertTrue(seemsToHaveTheirVote(2), "it isn't taken from them at dusk");
	}

	/** Asked each night whether they are to be drunk until dusk: the Storyteller reads what they said, whether it does anything or not. */
	@Test
	void theirNoIsWrittenDownToo() {
		t.next();
		game.drainOutbox();
		assertEquals(List.of(), t.night(6).suggestions());
		assertEquals(List.of("Organ Grinder (P6): no."), said(Audience.Kind.STORYTELLER));
		assertEquals(List.of("Place \"Drunk\" on P6 (until dusk)"), t.night(6, 6).suggestions().stream().map(Suggestion::text).toList());
		assertEquals(List.of("Organ Grinder (P6): P6 would be drunk until dusk."), said(Audience.Kind.STORYTELLER));
	}

	/** The Minstrel's token lies beside the Minstrel, and everyone else is drunk, the Organ Grinder too. */
	@Test
	void whileAMinstrelHasEveryoneDrunkTheVotesAreOpen() {
		Table with = Table.amongAll("chef", "minstrel", "washerwoman", "librarian", "monk", "organgrinder", "imp").start().next();
		ReminderToken everyone = with.put("minstrel", "Everyone Is Drunk", 2);
		assertFalse(with.game().nominate(1, 2).isSecret());
		with.game().cancelVote();
		with.game().removeReminder(everyone.id());
		assertTrue(with.game().nominate(2, 3).isSecret());
	}
}
