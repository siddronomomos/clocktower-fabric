package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.ExecutionResult;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.RuleWarning;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ActionAbilityTest {
	@Test
	void nothingChangesUntilTheStorytellerAppliesASuggestionAndADismissedOneIsGone() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").toNightTwo();
		AbilityResult kill = t.night(4, 3);
		assertTrue(t.seat(3).isAlive(), "the mod only suggests");
		assertEquals(1, kill.suggestions().size());
		assertEquals("Kill P3", kill.suggestions().getFirst().text());
		t.runner().apply(kill.suggestions().getFirst().id());
		assertFalse(t.seat(3).isAlive());
		assertTrue(t.runner().pendingSuggestions().isEmpty());

		Table other = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").toNightTwo();
		AbilityResult dismissed = other.night(4, 3);
		other.runner().dismiss(dismissed.suggestions().getFirst().id());
		assertTrue(other.seat(3).isAlive());
		assertThrows(GameRuleException.class, () -> other.runner().apply(dismissed.suggestions().getFirst().id()));
	}

	@Test
	void aKillOnSomeoneWhoHasDiedSinceIsRefusedAndGoes() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").toNightTwo();
		int kill = t.night(4, 3).suggestions().getFirst().id();
		t.game().kill(3, DeathCause.NIGHT_KILL);
		assertEquals("P3 is already dead.", assertThrows(GameRuleException.class, () -> t.runner().apply(kill)).getMessage());
		assertTrue(t.runner().pendingSuggestions().stream().noneMatch(s -> s.id() == kill), "the suggestion is gone");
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
	void assassinCanWaitThenSuggestsAKillThroughProtectionOnce() {
		Table t = Table.of("monk", "assassin", "washerwoman", "imp", "empath").toNightTwo();
		t.night(2);
		t.next().next();
		assertTrue(t.runner().nightPrompt(2).isPresent(), "declining doesn't use it up");
		t.nightApplied(1, 3);
		AbilityResult kill = t.nightApplied(2, 3);
		assertEquals("Kill P3 (even if protected)", kill.suggestions().getFirst().text());
		assertFalse(t.seat(3).isAlive());
		t.next().next();
		assertTrue(t.runner().nightPrompt(2).isEmpty(), "once per game");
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
		assertTrue(t.game().drainOutbox().stream().noneMatch(m -> m.audience().equals(Audience.everyone())),
			"the Storyteller narrates; the mod announces nothing");
		assertTrue(t.runner().dayPrompt(1).isEmpty());
	}

	@Test
	void playerWhoOnlyBelievesTheyAreTheSlayerMisses() {
		Table t = Table.of("drunk", "poisoner", "washerwoman", "imp", "empath");
		t.game().tellCharacter(1, Table.role("slayer"));
		t.start().next();
		AbilityResult shot = t.day(1, 4);
		assertFalse(shot.worked());
		assertTrue(shot.suggestions().isEmpty());
	}

	@Test
	void slayerShootingTheImpWhoPassedItOnMisses() {
		Table t = Table.of("slayer", "poisoner", "chef", "imp", "baron", "empath", "monk").toNightTwo();
		t.nightApplied(4, 4);
		apply(t, "P2 (Poisoner) becomes the Imp");
		t.next();
		assertTrue(t.day(1, 4).suggestions().isEmpty(), "the Imp who passed it on is dead");
	}

	@Test
	void aNominationTrapSuggestsKillingAnEvilNominator() {
		Table t = Table.of("virgin=nominationTrap", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().nominate(2, 1);
		assertEquals("Kill P2 (evil player nominated the Virgin)", t.runner().pendingSuggestions().getFirst().text());
		t.applyAll();
		assertFalse(t.seat(2).isAlive());
	}

	@Test
	void aNominationTrapIsSpentByAGoodNominator() {
		Table t = Table.of("virgin=nominationTrap", "poisoner", "washerwoman", "imp", "empath").start().next();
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
	void actingTwiceInANightIsAWarningOnceSomethingOfItIsAppliedOrDismissed() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start();
		t.night(2, 5);
		assertEquals(List.of(), t.runner().wakeWarnings(2), "all of it still waits: a wrong click is put right with no more ado");
		t.nightApplied(2, 1);
		RuleWarning warning = assertThrows(RuleWarning.class, () -> t.night(2, 3));
		assertEquals(List.of("P2 has already acted tonight."), warning.warnings());
		t.runner().resolveNight(2, List.of(3), true);
		assertEquals(List.of(), t.runner().wakeWarnings(2));
		t.runner().dismiss(t.runner().pendingSuggestions().getFirst().id());
		assertEquals(List.of("P2 has already acted tonight."), t.runner().wakeWarnings(2));
	}

	@Test
	void whatAnAbilitySuggestedAndStillWaitsGoesWhenItIsWorkedOutAgain() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "monk").toNightTwo();
		t.nightApplied(2, 1);
		t.night(5, 1);
		t.runner().resolveNight(2, List.of(3), true);
		t.runner().resolveNight(5, List.of(3), true);
		assertEquals(List.of("Place \"Poisoned\" on P3 (until dusk)", "Place \"Safe\" on P3 (until dawn)"),
			t.runner().pendingSuggestions().stream().map(Suggestion::text).toList(), "the Monk's first choice is gone");
		assertEquals(1, t.game().remindersOn(1).size(), "what was applied stays: taking it back is the Storyteller's");
	}

	@Test
	void wakingADeadPlayerIsAWarning() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		t.next();
		assertEquals(List.of("P1 is dead."), t.runner().wakeWarnings(1));
		assertThrows(RuleWarning.class, () -> t.night(1));
		assertNotNull(t.runner().resolveNight(1, List.of(), true).suggestedInfo());
	}

	@Test
	void charactersWithoutABehaviourHaveNoPrompts() {
		Table t = Table.of("recluse", "poisoner", "washerwoman", "imp", "empath").start();
		assertTrue(t.runner().nightPrompt(1).isEmpty());
		assertThrows(GameRuleException.class, () -> t.night(1));
	}

	@Test
	void aTownsfolkWhoNominatesTheVirginIsExecutedOnTheSpot() {
		Table t = Table.of("virgin", "poisoner", "washerwoman", "imp", "undertaker").start().next();
		t.game().nominate(3, 1);
		Suggestion execute = t.runner().pendingSuggestions().getFirst();
		assertEquals("Execute P3 (Townsfolk nominated the Virgin)", execute.text());
		assertTrue(t.seat(3).isAlive(), "the mod only suggests");
		t.runner().apply(execute.id());
		assertFalse(t.seat(3).isAlive());
		assertTrue(t.game().executedToday(), "it is today's execution");
		assertTrue(t.game().currentVote().isEmpty(), "and the vote on the Virgin isn't counted");
		RuleWarning closed = assertThrows(RuleWarning.class, () -> t.game().nominate(5, 2));
		assertEquals(List.of("There has already been an execution today, so nominations are normally closed."), closed.warnings());
		t.next();
		assertEquals("The player executed today, P3, is the Washerwoman.", t.night(5).suggestedInfo(), "the Undertaker sees it as any execution");
	}

	@Test
	void applyingASuggestionSaysWhichExecutionItCarriedOut() {
		Table day = Table.of("virgin", "poisoner", "washerwoman", "imp", "undertaker").start().next();
		day.game().nominate(3, 1);
		Suggestion execute = day.runner().pendingSuggestions().getFirst();
		assertEquals("Execute P3 (Townsfolk nominated the Virgin)", execute.text());
		assertEquals(Optional.of(new ExecutionResult(day.seat(3), ExecutionResult.Outcome.DIED)), day.runner().apply(execute.id()));
		assertTrue(day.runner().pendingSuggestions().stream().noneMatch(s -> s.id() == execute.id()), "carried out, it waits no more");

		Table night = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").toNightTwo();
		AbilityResult kill = night.night(4, 3);
		assertEquals(Optional.empty(), night.runner().apply(kill.suggestions().getFirst().id()), "a kill in the night is no execution");
	}

	@Test
	void theVirginIsSpentByWhoeverNominatesHerFirst() {
		Table t = Table.of("virgin", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().drainOutbox();
		t.game().nominate(2, 1);
		assertTrue(t.runner().pendingSuggestions().isEmpty(), "the Poisoner is no Townsfolk");
		assertTrue(t.game().drainOutbox().stream().anyMatch(m -> m.audience().equals(Audience.storyteller())
			&& m.text().equals("Virgin (P1) was nominated for the first time by P2 (Poisoner); nothing happens.")),
			"the Storyteller is told who it was: a Spy's nomination is theirs to rule on");
		t.game().closeVote();
		t.next().next();
		t.game().nominate(3, 1);
		assertTrue(t.runner().pendingSuggestions().isEmpty(), "only the first time");
	}

	@Test
	void aPoisonedVirginExecutesNobodyAndIsSpentAllTheSame() {
		Table t = Table.of("virgin", "poisoner", "washerwoman", "imp", "empath").start();
		t.nightApplied(2, 1);
		t.next();
		t.game().nominate(3, 1);
		assertTrue(t.runner().pendingSuggestions().isEmpty());
		t.game().closeVote();
		t.next();
		t.applyAll(); // dusk: the poison ends
		t.next();
		t.game().nominate(5, 1);
		assertTrue(t.runner().pendingSuggestions().isEmpty(), "her one time has gone");
	}

	@Test
	void theButlersMasterIsAReminderTokenUntilDusk() {
		Table t = Table.of("butler", "poisoner", "washerwoman", "imp", "empath").start();
		AbilityResult chosen = t.nightApplied(1, 3);
		assertEquals("Place \"Master\" on P3 (until dusk)", chosen.suggestions().getFirst().text());
		assertEquals("Master", t.game().remindersOn(3).getFirst().label());
		assertEquals("butler", t.game().remindersOn(3).getFirst().sourceRoleId(), "the Butler's own token, with its picture");
		assertFalse(t.game().abilityIsBroken(3), "it does nothing by itself");
		t.next();
		assertTrue(t.runner().pendingSuggestions().isEmpty(), "it lasts through the day");
		t.next();
		assertTrue(t.runner().pendingSuggestions().getFirst().text().startsWith("It's dusk"));
		RuleWarning self = assertThrows(RuleWarning.class, () -> t.night(1, 1));
		assertEquals(List.of("Butler (P1) normally can't choose themselves."), self.warnings());
	}

	@Test
	void aPoisonedButlerHasNoMaster() {
		Table t = Table.of("butler", "poisoner", "washerwoman", "imp", "empath").start();
		t.nightApplied(2, 1);
		AbilityResult chosen = t.night(1, 3);
		assertFalse(chosen.worked());
		assertTrue(chosen.suggestions().isEmpty());
	}

	@Test
	void theSoldierAndTheMayorAreFlaggedWhenTheDemonAttacksThem() {
		Table t = Table.of("soldier", "poisoner", "mayor", "imp", "empath").toNightTwo();
		AbilityResult onSoldier = t.night(4, 1);
		assertEquals("Kill P1 (Soldier!)", onSoldier.suggestions().getFirst().text(), "suggested all the same: the Storyteller decides");
		assertTrue(onSoldier.storytellerNote().endsWith("P1 would die, but: Soldier."), onSoldier.storytellerNote());
		t.runner().dismiss(onSoldier.suggestions().getFirst().id());
		t.next().next();
		assertEquals("Kill P3 (Mayor!)", t.night(4, 3).suggestions().getFirst().text());
	}

	private static List<String> waiting(Table t) {
		return t.runner().pendingSuggestions().stream().map(Suggestion::text).toList();
	}

	private static void apply(Table t, String text) {
		t.runner().apply(t.runner().pendingSuggestions().stream().filter(s -> s.text().equals(text)).findFirst().orElseThrow().id());
	}

	@Test
	void anImpWhoKillsThemselvesPassesOnToAMinionOfTheStorytellersChoice() {
		Table t = Table.of("washerwoman", "poisoner", "chef", "imp", "baron", "empath", "monk").toNightTwo();
		t.nightApplied(4, 4);
		assertFalse(t.seat(4).isAlive());
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner(), "for now, the Demon is dead");
		assertEquals(List.of("P2 (Poisoner) becomes the Imp", "Or P5 (Baron) becomes the Imp"), waiting(t));

		apply(t, "Or P5 (Baron) becomes the Imp");
		assertEquals("imp", t.seat(5).trueRole().id());
		assertEquals("poisoner", t.seat(2).trueRole().id(), "one of them: the other suggestion is gone");
		assertTrue(t.game().pendingWin().isEmpty(), "the game goes on");
		assertEquals(List.of("Tell P5 who they are"), waiting(t));
		t.applyAll();
		assertEquals("You are: Imp, evil", t.seat(5).inbox().getLast().text());
		assertEquals(new AbilityRunner.Wake(false, "not tonight"), t.runner().wakeTonight(5), "the new Imp doesn't act tonight");
		t.next().next();
		assertTrue(t.runner().wakeTonight(5).wakes(), "and kills from the next night");
	}

	@Test
	void theScarletWomanAndNoOtherMinionTakesOverFromAnImpWhoKillsThemselves() {
		Table t = Table.of("washerwoman", "scarletwoman", "chef", "imp", "baron", "empath", "monk").toNightTwo();
		t.nightApplied(4, 4);
		assertEquals(List.of("P2 (Scarlet Woman) becomes the Imp"), waiting(t), "five or more alive: it must be her");
		t.applyAll();
		assertEquals("imp", t.seat(2).trueRole().id());
		assertTrue(t.game().pendingWin().isEmpty());
		assertEquals(List.of("Tell P2 who they are"), waiting(t));
	}

	@Test
	void withFewerThanFiveAliveTheScarletWomanIsOneMinionAmongTheOthers() {
		Table t = Table.of("washerwoman", "scarletwoman", "chef", "imp", "baron").start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		t.next();
		t.nightApplied(4, 4);
		assertEquals(List.of("P2 (Scarlet Woman) becomes the Imp", "Or P5 (Baron) becomes the Imp"), waiting(t));
	}

	@Test
	void anImpWithNoMinionLeftPassesNothingOnAndNeitherDoesOneKilledOtherwise() {
		Table t = Table.of("washerwoman", "poisoner", "chef", "imp", "empath").start().next();
		t.game().execute(2, true);
		t.next();
		t.nightApplied(4, 4);
		assertEquals(List.of(), waiting(t));
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner(), "good wins");

		Table slain = Table.of("washerwoman", "poisoner", "chef", "imp", "empath").toNightTwo();
		slain.nightApplied(4, 3);
		slain.game().kill(4, DeathCause.NIGHT_KILL);
		assertEquals(List.of(), waiting(slain), "the Imp didn't choose themself");
	}

	@Test
	void aPoisonedSoldierIsNobodySpecialAndTheAssassinKillsOneAnyway() {
		Table t = Table.of("soldier", "poisoner", "washerwoman", "imp", "empath").toNightTwo();
		t.nightApplied(2, 1);
		assertEquals("Kill P1", t.night(4, 1).suggestions().getFirst().text());

		Table bmr = Table.of("soldier", "assassin", "washerwoman", "imp", "empath").toNightTwo();
		assertEquals("Kill P1 (even if protected)", bmr.night(2, 1).suggestions().getFirst().text(), "safe from the Demon only");
	}
}
