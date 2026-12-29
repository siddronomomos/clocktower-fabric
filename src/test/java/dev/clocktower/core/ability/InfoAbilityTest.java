package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.PieceKind;
import java.util.List;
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
	void sameTeamChoosesTwoDifferentPlayersAndLearnsWhetherTheyShareATeam() {
		Table t = Table.of("seamstress=sameTeam", "poisoner", "washerwoman", "imp", "empath").start();
		GameRuleException one = assertThrows(GameRuleException.class, () -> t.night(1, 2));
		assertEquals("Seamstress (P1) must choose 2 players, not 1.", one.getMessage());
		assertThrows(GameRuleException.class, () -> t.night(1, 2, 2));
		// The refused attempts didn't use up the night.
		assertEquals("P2 and P4 are on the same team.", t.night(1, 2, 4).suggestedInfo());
		t.next().next();
		assertEquals("P2 and P3 are not on the same team.", t.night(1, 2, 3).suggestedInfo());
	}

	@Test
	void executedTypeLearnsTheTypeOfTodaysExecutedPlayer() {
		Table t = Table.of("undertaker=executedType", "poisoner", "washerwoman", "imp", "empath").start();
		assertTrue(t.runner().nightPrompt(1).isEmpty(), "doesn't act on the first night");
		t.next();
		t.game().execute(2, true);
		t.next();
		assertEquals("The player executed today, P2, is a Minion.", t.night(1).suggestedInfo());
		t.next().next();
		assertTrue(t.runner().nightPrompt(1).isEmpty(), "nobody was executed on day 2");
	}

	@Test
	void aNumberAYesOrNoAndACharacterTypeAreWordsOnACard() {
		Table t = Table.of("empath", "seamstress=sameTeam", "undertaker=executedType", "poisoner", "imp").start();
		assertEquals(word("1"), t.night(1).answer());
		assertEquals(word("Yes"), t.night(2, 1, 3).answer());
		t.next();
		t.game().execute(4, true);
		t.next();
		assertEquals(word("No"), t.night(2, 1, 4).answer());
		assertEquals(word("Minion"), t.night(3).answer());
	}

	@Test
	void aNumberAndWordsOnACardAreToldAsTheyAre() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start();
		t.runner().suggest("Show P1", new Suggestion.ShowCard(1, InfoCard.YOU_LEARN,
			List.of(AbilityResult.Part.number(2), AbilityResult.Part.word("Minion"))));
		t.applyAll();
		assertEquals("You learn: 2, Minion", t.seat(1).inbox().getLast().text());
	}

	private static List<AbilityResult.Part> word(String word) {
		return List.of(new AbilityResult.Part(PieceKind.WORD, word));
	}

	@Test
	void learnCharacterCanWaitThenLearnsACharacterOncePerGame() {
		Table t = Table.of("ravenkeeper=learnCharacter", "poisoner", "washerwoman", "imp", "empath").start();
		assertNull(t.night(1).suggestedInfo());
		t.next().next();
		assertTrue(t.runner().nightPrompt(1).isPresent(), "waiting doesn't use it up");
		assertEquals("P4 is the Imp.", t.night(1, 4).suggestedInfo());
		t.next().next();
		assertTrue(t.runner().nightPrompt(1).isEmpty());
	}

	@Test
	void aChoiceIsMadeAgainWithoutAWarningUntilItsAnswerIsTold() {
		Table t = Table.of("ravenkeeper=learnCharacter", "poisoner", "washerwoman", "imp", "empath").start();
		assertEquals("P4 is the Imp.", t.night(1, 4).suggestedInfo());
		assertEquals(List.of(), t.runner().wakeWarnings(1));
		assertTrue(t.runner().nightPrompt(1).isPresent(), "their one use isn't spent before they are told");
		assertEquals("P2 is the Poisoner.", t.night(1, 2).suggestedInfo());
		assertTrue(t.runner().actedTonight(1), "they woke, whatever they are told");

		t.runner().markActed(1);
		assertEquals(List.of("P1 has already acted tonight."), t.runner().wakeWarnings(1));
		assertEquals(new AbilityRunner.Wake(false, "used up"), t.runner().wakeTonight(1));
	}

	@Test
	void aUseWhoseAnswerIsNeverToldIsSpentWhenTheNightIsOver() {
		Table t = Table.of("ravenkeeper=learnCharacter", "poisoner", "washerwoman", "imp", "empath").start();
		t.night(1, 4);
		t.next().next();
		assertTrue(t.runner().nightPrompt(1).isEmpty());

		// Nobody after all: nothing is spent.
		Table waits = Table.of("ravenkeeper=learnCharacter", "poisoner", "washerwoman", "imp", "empath").start();
		waits.night(1, 4);
		waits.night(1);
		waits.next().next();
		assertTrue(waits.runner().nightPrompt(1).isPresent());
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
