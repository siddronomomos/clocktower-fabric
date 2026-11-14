package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.GameRuleException;
import org.junit.jupiter.api.Test;

class InfoAbilityTest {
	@Test
	void empathCountsEvilLivingNeighboursSkippingTheDead() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start();
		AbilityResult first = t.night(1);
		assertTrue(first.worked());
		assertEquals("1 of your living neighbours is evil.", first.suggestedInfo()); // P5 good, P2 evil

		t.next();
		t.game().kill(2, DeathCause.DAY_KILL);
		t.next();
		assertEquals("0 of your living neighbours are evil.", t.night(1).suggestedInfo()); // now P5 and P3
	}

	@Test
	void chefCountsAdjacentEvilPairsOnTheFirstNightOnly() {
		Table t = Table.of("chef", "poisoner", "imp", "washerwoman", "investigator").start();
		assertEquals("There is 1 pair of evil players sitting next to each other.", t.night(1).suggestedInfo());
		t.next().next();
		assertTrue(t.runner().nightPrompt(1).isEmpty());
	}

	@Test
	void investigatorLearnsTwoPlayersOneOfWhomIsTheMinion() {
		Table t = Table.of("investigator", "poisoner", "washerwoman", "imp", "empath").start();
		String info = t.night(1).suggestedInfo();
		assertTrue(info.startsWith("One of "), info);
		assertTrue(info.endsWith(" is the Poisoner."), info);
		assertTrue(info.contains("P2"), info);
		assertFalse(info.contains("P1"), "never shows the Investigator themselves: " + info);
	}

	@Test
	void librarianLearnsThereAreNoOutsiders() {
		Table t = Table.of("librarian", "poisoner", "washerwoman", "imp", "empath").start();
		assertEquals("There are no Outsiders in play (other than you).", t.night(1).suggestedInfo());
	}

	@Test
	void seamstressLearnsWhetherTwoPlayersShareATeam() {
		Table t = Table.of("seamstress", "poisoner", "washerwoman", "imp", "empath").start();
		assertEquals("P2 and P4 are on the same team.", t.night(1, 2, 4).suggestedInfo());
		t.next().next();
		assertEquals("P2 and P3 are not on the same team.", t.night(1, 2, 3).suggestedInfo());
	}

	@Test
	void seamstressMustChooseExactlyTwoDifferentPlayers() {
		Table t = Table.of("seamstress", "poisoner", "washerwoman", "imp", "empath").start();
		GameRuleException one = assertThrows(GameRuleException.class, () -> t.night(1, 2));
		assertEquals("Seamstress (P1) must choose 2 players, not 1.", one.getMessage());
		assertThrows(GameRuleException.class, () -> t.night(1, 2, 2));
		t.night(1, 2, 3); // the refused attempts didn't use up the night
	}

	@Test
	void undertakerLearnsTheTypeOfTodaysExecutedPlayer() {
		Table t = Table.of("undertaker", "poisoner", "washerwoman", "imp", "empath").start();
		assertTrue(t.runner().nightPrompt(1).isEmpty(), "doesn't act on the first night");
		t.next();
		t.game().execute(2, true);
		t.next();
		assertEquals("The player executed today, P2, is a Minion.", t.night(1).suggestedInfo());
		t.next().next();
		assertTrue(t.runner().nightPrompt(1).isEmpty(), "nobody was executed on day 2");
	}

	@Test
	void ravenkeeperLearnsACharacterOncePerGame() {
		Table t = Table.of("ravenkeeper", "poisoner", "washerwoman", "imp", "empath").start();
		assertEquals("P4 is the Imp.", t.night(1, 4).suggestedInfo());
		t.next().next();
		assertTrue(t.runner().nightPrompt(1).isEmpty());
	}

	@Test
	void ravenkeeperCanWaitWithoutUsingTheAbility() {
		Table t = Table.of("ravenkeeper", "poisoner", "washerwoman", "imp", "empath").start();
		assertNull(t.night(1).suggestedInfo());
		t.next().next();
		assertTrue(t.runner().nightPrompt(1).isPresent());
	}

	@Test
	void poisonedInformationIsFlaggedButTheTrueAnswerIsStillShownToTheStoryteller() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start();
		t.nightApplied(2, 1); // Poisoner poisons the Empath
		AbilityResult result = t.night(1);
		assertFalse(result.worked());
		assertEquals("1 of your living neighbours is evil.", result.suggestedInfo());
		assertTrue(result.storytellerNote().contains("not working"), result.storytellerNote());
	}
}
