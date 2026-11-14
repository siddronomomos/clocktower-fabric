package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.RuleWarning;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.List;
import org.junit.jupiter.api.Test;

class ActionAbilityTest {
	@Test
	void nothingChangesUntilTheStorytellerAppliesASuggestion() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").toNightTwo();
		AbilityResult kill = t.night(4, 3);
		assertTrue(t.seat(3).isAlive(), "the mod only suggests");
		assertEquals(1, kill.suggestions().size());
		assertEquals("Kill P3", kill.suggestions().getFirst().text());
		t.runner().apply(kill.suggestions().getFirst().id());
		assertFalse(t.seat(3).isAlive());
		assertTrue(t.runner().pendingSuggestions().isEmpty());
	}

	@Test
	void storytellerCanDismissASuggestion() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").toNightTwo();
		AbilityResult kill = t.night(4, 3);
		t.runner().dismiss(kill.suggestions().getFirst().id());
		assertTrue(t.seat(3).isAlive());
		assertThrows(GameRuleException.class, () -> t.runner().apply(kill.suggestions().getFirst().id()));
	}

	@Test
	void monkProtectionIsSuggestedAndItsRemovalIsSuggestedAtDawn() {
		Table t = Table.of("monk", "poisoner", "washerwoman", "imp", "empath").start();
		assertTrue(t.runner().nightPrompt(1).isEmpty(), "doesn't act on the first night");
		t.next().next();
		t.nightApplied(1, 5);
		assertTrue(t.game().hasEffect(5, TokenEffect.PROTECTED));
		AbilityResult kill = t.night(4, 5);
		assertTrue(kill.storytellerNote().contains("protected"), kill.storytellerNote());
		assertEquals("Kill P5 (they are protected!)", kill.suggestions().getFirst().text(), "the Storyteller still decides");
		t.runner().dismiss(kill.suggestions().getFirst().id());
		t.next();
		assertTrue(t.game().hasEffect(5, TokenEffect.PROTECTED), "nothing is removed automatically");
		Suggestion expiry = t.runner().pendingSuggestions().getFirst();
		assertTrue(expiry.text().startsWith("It's dawn"), expiry.text());
		t.applyAll();
		assertFalse(t.game().hasEffect(5, TokenEffect.PROTECTED));
	}

	@Test
	void choosingThemselvesIsAWarningTheStorytellerCanOverride() {
		Table t = Table.of("monk", "poisoner", "washerwoman", "imp", "empath").toNightTwo();
		RuleWarning warning = assertThrows(RuleWarning.class, () -> t.night(1, 1));
		assertEquals(List.of("Monk (P1) normally can't choose themselves."), warning.warnings());
		assertEquals(1, t.runner().resolveNight(1, List.of(1), true).suggestions().size());
	}

	@Test
	void poisonedMonkSuggestsNothing() {
		Table t = Table.of("monk", "poisoner", "washerwoman", "imp", "empath").toNightTwo();
		t.nightApplied(2, 1);
		AbilityResult protect = t.night(1, 5);
		assertFalse(protect.worked());
		assertTrue(protect.suggestions().isEmpty());
	}

	@Test
	void poisonerPoisonRemovalIsSuggestedAtDusk() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start();
		t.nightApplied(2, 1);
		assertTrue(t.game().abilityIsBroken(1));
		t.next();
		assertTrue(t.runner().pendingSuggestions().isEmpty(), "poison lasts through the day");
		t.next();
		assertTrue(t.runner().pendingSuggestions().getFirst().text().startsWith("It's dusk"));
		t.applyAll();
		assertFalse(t.game().abilityIsBroken(1));
	}

	@Test
	void poisonerDeathSuggestsEndingThePoison() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start();
		t.nightApplied(2, 1);
		t.next();
		t.game().execute(2, true);
		assertTrue(t.runner().pendingSuggestions().getFirst().text().startsWith("The Poisoner died"));
		t.applyAll();
		assertFalse(t.game().abilityIsBroken(1));
	}

	@Test
	void impTargetingTheDeadSuggestsNothing() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").toNightTwo();
		t.nightApplied(4, 3);
		t.next().next();
		AbilityResult again = t.night(4, 3);
		assertTrue(again.storytellerNote().contains("already dead"));
		assertTrue(again.suggestions().isEmpty());
	}

	@Test
	void poisonedDemonSuggestsNoKill() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").toNightTwo();
		t.nightApplied(2, 4);
		AbilityResult kill = t.night(4, 5);
		assertFalse(kill.worked());
		assertTrue(kill.suggestions().isEmpty());
	}

	@Test
	void noDashiiSuggestsTheKillAndPoisoningTheNeighbours() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "nodashii", "investigator").toNightTwo();
		AbilityResult result = t.nightApplied(4, 1);
		assertEquals(3, result.suggestions().size());
		assertFalse(t.seat(1).isAlive());
		assertTrue(t.game().hasEffect(5, TokenEffect.POISONED));
		assertTrue(t.game().hasEffect(2, TokenEffect.POISONED));
		assertFalse(t.game().hasEffect(3, TokenEffect.POISONED));
	}

	@Test
	void assassinSuggestsAKillThroughProtectionOnce() {
		Table t = Table.of("monk", "assassin", "washerwoman", "imp", "empath").toNightTwo();
		t.nightApplied(1, 3);
		AbilityResult kill = t.nightApplied(2, 3);
		assertEquals("Kill P3 (even if protected)", kill.suggestions().getFirst().text());
		assertFalse(t.seat(3).isAlive());
		t.next().next();
		assertTrue(t.runner().nightPrompt(2).isEmpty(), "once per game");
	}

	@Test
	void assassinCanWait() {
		Table t = Table.of("monk", "assassin", "washerwoman", "imp", "empath").toNightTwo();
		t.night(2);
		t.next().next();
		assertTrue(t.runner().nightPrompt(2).isPresent(), "declining doesn't use it up");
	}

	@Test
	void slayerHittingTheDemonSuggestsTheKill() {
		Table t = Table.of("slayer", "poisoner", "washerwoman", "imp", "empath").start().next();
		AbilityResult shot = t.day(1, 4);
		assertTrue(shot.worked());
		assertTrue(t.seat(4).isAlive());
		t.applyAll();
		assertFalse(t.seat(4).isAlive());
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner());
	}

	@Test
	void slayerMissMakesNoSuggestionAndUsesTheAbilityUp() {
		Table t = Table.of("slayer", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().drainOutbox();
		AbilityResult shot = t.day(1, 2);
		assertTrue(shot.suggestions().isEmpty());
		assertTrue(shot.storytellerNote().contains("not the Demon"));
		assertTrue(t.game().drainOutbox().stream().noneMatch(m -> m.audience().equals(dev.clocktower.core.Audience.everyone())),
			"the Storyteller narrates; the mod announces nothing");
		assertTrue(t.runner().dayPrompt(1).isEmpty());
	}

	@Test
	void playerWhoOnlyBelievesTheyAreTheSlayerMisses() {
		Table t = Table.of("drunk", "poisoner", "washerwoman", "imp", "empath");
		t.game().setBelievedCharacter(1, Table.role("slayer"));
		t.start().next();
		AbilityResult shot = t.day(1, 4);
		assertFalse(shot.worked());
		assertTrue(shot.suggestions().isEmpty());
	}

	@Test
	void virginSuggestsKillingAnEvilNominator() {
		Table t = Table.of("virgin", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().nominate(2, 1);
		assertEquals("Kill P2 (evil player nominated the Virgin)", t.runner().pendingSuggestions().getFirst().text());
		t.applyAll();
		assertFalse(t.seat(2).isAlive());
	}

	@Test
	void virginIsSpentByAGoodNominator() {
		Table t = Table.of("virgin", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().nominate(3, 1);
		t.game().closeVote();
		t.next().next();
		t.game().nominate(2, 1);
		assertTrue(t.runner().pendingSuggestions().isEmpty());
	}

	@Test
	void dayAbilitiesOnlyByDayAndNightAbilitiesOnlyByNight() {
		Table t = Table.of("slayer", "poisoner", "washerwoman", "imp", "empath").start();
		assertThrows(GameRuleException.class, () -> t.runner().dayPrompt(1));
		t.next();
		assertThrows(GameRuleException.class, () -> t.runner().nightPrompt(2));
	}

	@Test
	void actingTwiceInANightIsAWarning() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start();
		t.night(2, 1);
		RuleWarning warning = assertThrows(RuleWarning.class, () -> t.night(2, 3));
		assertEquals(List.of("P2 has already acted tonight."), warning.warnings());
		t.runner().resolveNight(2, List.of(3), true);
	}

	@Test
	void wakingADeadPlayerIsAWarning() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		t.next();
		assertEquals(List.of("P1 is dead; dead players normally don't act."), t.runner().wakeWarnings(1));
		assertThrows(RuleWarning.class, () -> t.night(1));
		assertNotNull(t.runner().resolveNight(1, List.of(), true).suggestedInfo());
	}

	@Test
	void charactersWithoutABehaviourHaveNoPrompts() {
		Table t = Table.of("butler", "poisoner", "washerwoman", "imp", "empath").start();
		assertTrue(t.runner().nightPrompt(1).isEmpty());
		assertThrows(GameRuleException.class, () -> t.night(1));
	}
}
