package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.ExecutionResult;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Caveats;
import dev.clocktower.core.PhaseChange;
import dev.clocktower.core.RuleWarning;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The characters of Bad Moon Rising, with the behaviours the mod gives them: what each suggests, and what it flags. */
class BadMoonRisingTest {
	private static List<String> texts(AbilityResult result) {
		return result.suggestions().stream().map(Suggestion::text).toList();
	}

	private static List<String> waiting(Table t) {
		return t.runner().pendingSuggestions().stream().map(Suggestion::text).toList();
	}

	// ------------------------------------------------------------ Sailor

	@Test
	void theSailorOrWhoeverTheyDrinkWithIsDrunkAndWhichIsTheStorytellersChoice() {
		Table t = Table.of("sailor", "assassin", "chambermaid", "imp", "goon").start();
		AbilityResult drink = t.night(1, 3);
		assertEquals(List.of("Place \"Drunk\" on P3 (until dusk)", "Or place \"Drunk\" on P1 (until dusk)"), texts(drink),
			"a Townsfolk they chose comes first: the usual ruling");
		t.runner().apply(drink.suggestions().get(1).id());
		assertTrue(t.game().abilityIsBroken(1), "the Storyteller made the Sailor the drunk one");
		assertFalse(t.game().abilityIsBroken(3));
		assertEquals(List.of(), waiting(t), "one of the two: the other suggestion is gone");

		t.next().next();
		t.applyAll(); // dusk: the Sailor sobers up
		assertEquals(List.of("Place \"Drunk\" on P1 (until dusk)", "Or place \"Drunk\" on P5 (until dusk)"), texts(t.night(1, 5)),
			"an Outsider: the Sailor comes first");
	}

	@Test
	void aSailorWhoChoosesThemselvesIsTheDrunkOne() {
		Table t = Table.of("sailor", "assassin", "chambermaid", "imp", "goon").start();
		assertEquals(List.of("Place \"Drunk\" on P1 (until dusk)"), texts(t.night(1, 1)));
	}

	@Test
	void aSoberSailorIsFlaggedWhenTheyWouldDie() {
		Table t = Table.of("sailor", "assassin", "chambermaid", "imp", "goon").toNightTwo();
		assertEquals("Kill P1 (Sailor!)", t.night(4, 1).suggestions().getFirst().text());
		assertEquals(List.of("P1 wouldn't normally die: Sailor."), t.runner().executionWarnings(1), "nor by execution");
		t.game().placeReminder("sailor", "Drunk", 1, TokenEffect.DRUNK);
		assertEquals(List.of(), t.runner().executionWarnings(1), "drunk, they die like anyone");
	}

	// ------------------------------------------------------------ Innkeeper

	@Test
	void theInnkeepersTwoAreSafeTonightAndOneOfThemDrunk() {
		Table t = Table.of("innkeeper", "assassin", "chambermaid", "imp", "pacifist").toNightTwo();
		AbilityResult safe = t.night(1, 3, 5);
		assertEquals(List.of("Place \"Safe\" on P3 (until dawn)", "Place \"Safe\" on P5 (until dawn)",
			"Place \"Drunk\" on P3 (until dusk)", "Or place \"Drunk\" on P5 (until dusk)"), texts(safe));
		safe.suggestions().subList(0, 3).forEach(s -> t.runner().apply(s.id()));
		assertEquals(List.of(), waiting(t));
		assertTrue(t.game().abilityIsBroken(3));
		assertEquals("Kill P5 (they are protected!)", t.night(4, 5).suggestions().getFirst().text());
		assertEquals(List.of("they are protected"), t.runner().spares(t.seat(5), DeathCause.NIGHT_KILL, false),
			"and from any other death in the night");
		assertEquals(List.of(), t.runner().spares(t.seat(5), DeathCause.EXECUTION, false), "but not by day");
	}

	@Test
	void theInnkeeperMayChooseThemselvesAndAMonksTokenIsOnlyAgainstTheDemon() {
		Table t = Table.of("innkeeper", "assassin", "chambermaid", "imp", "pacifist").toNightTwo();
		assertEquals(4, t.night(1, 1, 3).suggestions().size(), "no warning");

		Table monk = Table.of("monk", "assassin", "chambermaid", "imp", "pacifist").toNightTwo();
		monk.nightApplied(1, 5);
		assertEquals(List.of("they are protected"), monk.runner().spares(monk.seat(5), DeathCause.NIGHT_KILL, true));
		assertEquals(List.of(), monk.runner().spares(monk.seat(5), DeathCause.NIGHT_KILL, false));
	}

	// ------------------------------------------------------------ Devil's Advocate

	@Test
	void theDevilsAdvocatesPlayerIsFlaggedAtTheirExecutionAndCantBeChosenTwiceRunning() {
		Table t = Table.of("pacifist", "devilsadvocate", "chambermaid", "imp", "innkeeper").start();
		assertEquals(List.of("Place \"Survives Execution\" on P3 (until dusk)"), texts(t.nightApplied(2, 3)));
		assertEquals(List.of("P3 wouldn't normally die: Devil's Advocate."), t.runner().executionWarnings(3));
		assertEquals(List.of(), t.runner().executionWarnings(1));

		t.next().next();
		assertTrue(waiting(t).getFirst().startsWith("It's dusk"), waiting(t).toString());
		t.applyAll();
		assertEquals(List.of(), t.runner().executionWarnings(3), "the token is gone");
		RuleWarning again = assertThrows(RuleWarning.class, () -> t.night(2, 3));
		assertEquals(List.of("Devil's Advocate (P2) chose P3 last night; normally they must choose someone else."), again.warnings());
		assertEquals(1, t.night(2, 1).suggestions().size());
	}

	@Test
	void aDeadDevilsAdvocateSavesNobody() {
		Table t = Table.of("pacifist", "devilsadvocate", "chambermaid", "imp", "innkeeper").start();
		t.nightApplied(2, 3);
		t.next();
		t.game().kill(2, DeathCause.DAY_KILL);
		assertEquals(List.of(), t.runner().executionWarnings(3));
	}

	// ------------------------------------------------------------ Exorcist

	@Test
	void theExorcistsDemonLearnsWhoChoseThemAndDoesntWake() {
		Table t = Table.of("exorcist", "assassin", "chambermaid", "imp", "pacifist").start();
		assertTrue(t.runner().nightPrompt(1).isEmpty(), "not on the first night");
		t.next().next();
		AbilityResult chosen = t.night(1, 4);
		assertEquals(List.of("Place \"Chosen\" on P4 (until dawn)", "Show P4: This character selected you, Exorcist, P1"), texts(chosen));
		assertTrue(t.runner().wakeTonight(4).wakes(), "nothing has happened until the Storyteller applies it");
		t.applyAll();
		assertEquals(new AbilityRunner.Wake(false, "Exorcist"), t.runner().wakeTonight(4));
		assertEquals("This character selected you: Exorcist, P1", t.seat(4).inbox().getLast().text());

		t.next();
		t.applyAll(); // dawn: the token goes
		t.next();
		assertTrue(t.runner().wakeTonight(4).wakes(), "the next night the Demon wakes again");
		RuleWarning again = assertThrows(RuleWarning.class, () -> t.night(1, 4));
		assertEquals(List.of("Exorcist (P1) chose P4 last night; normally they must choose someone else."), again.warnings());
		assertEquals(List.of("Place \"Chosen\" on P3 (until dawn)"), texts(t.night(1, 3)), "not the Demon: only the token");
	}

	@Test
	void anExorcistWhoDiesLaterThatNightStillKeepsTheDemonAsleepUntilDawn() {
		Table t = Table.of("exorcist", "assassin", "chambermaid", "imp", "pacifist").toNightTwo();
		t.nightApplied(1, 4);
		t.nightApplied(2, 1);
		assertFalse(t.seat(1).isAlive());
		assertEquals(new AbilityRunner.Wake(false, "Exorcist"), t.runner().wakeTonight(4), "they have been told that they don't wake");
	}

	// ------------------------------------------------------------ Professor

	@Test
	void theProfessorBringsBackADeadTownsfolkOnce() {
		Table t = Table.of("professor", "assassin", "chambermaid", "imp", "goon").start().next();
		t.game().kill(3, DeathCause.DAY_KILL);
		t.next();
		RuleWarning alive = assertThrows(RuleWarning.class, () -> t.night(1, 2));
		assertEquals(List.of("Professor (P1) normally must choose a dead player; P2 is alive."), alive.warnings());
		assertNull(t.night(1).suggestedInfo(), "they may wait");
		t.next().next();
		AbilityResult back = t.night(1, 3);
		assertEquals(List.of("Revive P3"), texts(back));
		assertFalse(t.seat(3).isAlive(), "the mod only suggests");
		t.applyAll();
		assertTrue(t.seat(3).isAlive());
		t.next().next();
		assertEquals(new AbilityRunner.Wake(false, "used up"), t.runner().wakeTonight(1));
	}

	@Test
	void anAbilityUsedOnceIsUsedUpWhenTheNightIsOverSoAWrongClickCanBePutRight() {
		Table t = Table.of("professor", "courtier", "chambermaid", "imp", "goon", "assassin").start().next();
		t.game().kill(3, DeathCause.DAY_KILL);
		t.game().kill(5, DeathCause.DAY_KILL);
		t.next();
		t.night(1, 5); // the Goon is no Townsfolk
		assertEquals(List.of("Revive P3"), texts(t.night(1, 3)));
		t.night(6, 1);
		assertEquals(List.of("Kill P2 (even if protected)"), texts(t.night(6, 2)));
		t.runner().resolveNight(2, List.of(), List.of(Table.role("goon")), false);
		assertEquals(List.of("Place \"Drunk\" on P4 (for 3 days)"),
			texts(t.runner().resolveNight(2, List.of(), List.of(Table.role("imp")), false)));
		assertEquals(List.of("Revive P3", "Kill P2 (even if protected)", "Place \"Drunk\" on P4 (for 3 days)"), waiting(t), "the first choices are gone");
		t.runner().pendingSuggestions().forEach(s -> t.runner().dismiss(s.id()));
		t.next().next();
		for (int seat : new int[] {1, 2, 6}) {
			assertEquals(new AbilityRunner.Wake(false, "used up"), t.runner().wakeTonight(seat));
		}
	}

	// ------------------------------------------------------------ the Demons

	@Test
	void theShabalothsTwoAreBothSuggested() {
		Table t = Table.of("pacifist", "assassin", "chambermaid", "shabaloth", "innkeeper").toNightTwo();
		GameRuleException one = assertThrows(GameRuleException.class, () -> t.night(4, 1));
		assertEquals("Shabaloth (P4) must choose 2 players, not 1.", one.getMessage());
		assertEquals(List.of("Kill P1", "Kill P3"), texts(t.night(4, 1, 3)));
	}

	@Test
	void thePoWhoChoseNobodyChoosesUpToThreeTheNextTime() {
		Table t = Table.of("pacifist", "assassin", "chambermaid", "po", "innkeeper", "gossip", "tinker").toNightTwo();
		assertEquals(1, t.runner().nightPrompt(4).orElseThrow().maxTargets());
		AbilityResult nobody = t.night(4);
		assertEquals(List.of(), texts(nobody));
		assertEquals("Po (P4): chose nobody tonight.", nobody.storytellerNote());

		t.next().next();
		// A night they don't act at all (an Exorcist chose them) isn't a choice of nobody: the three wait.
		t.next().next();
		AbilityPrompt three = t.runner().nightPrompt(4).orElseThrow();
		assertEquals(3, three.maxTargets());
		assertEquals(0, three.minTargets(), "the Storyteller isn't held to exactly three");
		assertEquals(List.of("Kill P1", "Kill P3", "Kill P5"), texts(t.night(4, 1, 3, 5)));

		t.next().next();
		assertEquals(1, t.runner().nightPrompt(4).orElseThrow().maxTargets(), "and then one again");
	}

	@Test
	void aChoiceMadeAgainTheSameNightIsAskedAsItWasTheFirstTime() {
		Table t = Table.of("exorcist", "assassin", "chambermaid", "po", "innkeeper", "gossip", "tinker").toNightTwo();
		t.night(1, 4);
		t.night(4);
		assertEquals(1, t.runner().nightPrompt(4).orElseThrow().maxTargets(), "nobody is tonight's choice, not the last one");
		t.applyAll();

		t.next().next();
		t.runner().pendingSuggestions().forEach(s -> t.runner().dismiss(s.id()));
		t.night(1, 3);
		RuleWarning again = assertThrows(RuleWarning.class, () -> t.night(1, 4));
		assertEquals(List.of("Exorcist (P1) chose P4 last night; normally they must choose someone else."), again.warnings());
		t.runner().pendingSuggestions().forEach(s -> t.runner().dismiss(s.id()));
		t.night(4, 1, 3, 5);
		t.runner().resolveNight(4, List.of(1, 3, 6), true);
		assertEquals(List.of("Kill P1", "Kill P3", "Kill P6"), waiting(t));
	}

	@Test
	void theZombuulWakesOnlyAfterADayWithoutADeath() {
		Table t = Table.of("pacifist", "assassin", "chambermaid", "zombuul", "innkeeper", "gossip").toNightTwo();
		assertTrue(t.runner().wakeTonight(4).wakes(), "nobody died on the first day");
		assertEquals(List.of("Kill P1"), texts(t.nightApplied(4, 1)));
		t.next().next();
		assertTrue(t.runner().wakeTonight(4).wakes(), "a death in the night doesn't count");
		t.next();
		t.game().execute(3, true);
		t.next();
		assertEquals(new AbilityRunner.Wake(false, "not tonight"), t.runner().wakeTonight(4), "someone died today");
	}

	@Test
	void thePukkasPoisonKillsOnTheNextNight() {
		Table t = Table.of("pacifist", "assassin", "chambermaid", "pukka", "innkeeper").start();
		assertEquals(List.of("Place \"Poisoned\" on P1"), texts(t.nightApplied(4, 1)), "on the first night too");
		assertTrue(t.game().abilityIsBroken(1));
		t.next().next();
		assertEquals(List.of(), waiting(t), "it isn't gone at dusk");
		assertEquals(List.of("Kill P1", "Remove \"Poisoned\" from P1", "Place \"Poisoned\" on P3"), texts(t.nightApplied(4, 3)));
		assertFalse(t.seat(1).isAlive());
		assertFalse(t.game().abilityIsBroken(1), "healthy again, and dead");
		assertTrue(t.game().abilityIsBroken(3));

		t.next();
		t.game().execute(4, true);
		assertTrue(waiting(t).getFirst().startsWith("The Pukka died, so their poison ends"), waiting(t).toString());
	}

	@Test
	void aPukkasChoiceMadeAgainKillsNobodyChosenByMistake() {
		Table t = Table.of("pacifist", "assassin", "chambermaid", "pukka", "innkeeper").start();
		t.nightApplied(4, 1);
		t.next().next();
		// Last night's victim chosen again by mistake, and nothing applied: they still die.
		t.night(4, 1);
		assertEquals(List.of("Kill P1", "Remove \"Poisoned\" from P1", "Place \"Poisoned\" on P3"), texts(t.nightApplied(4, 3)));
		// P3 was the mistake, and is poisoned already: that comes off again, and that is all.
		assertEquals(List.of("Remove \"Poisoned\" from P3", "Place \"Poisoned\" on P5"), texts(t.runner().resolveNight(4, List.of(5), true)));
		t.applyAll();
		t.next().next();
		assertEquals("Kill P5", texts(t.night(4, 2)).getFirst());
	}

	@Test
	void aPukkasPoisonAppliedOnlyTheNextNightIsStillLastNights() {
		Table t = Table.of("pacifist", "assassin", "chambermaid", "pukka", "innkeeper").start();
		t.night(4, 1);
		t.next().next();
		t.applyAll();
		assertEquals(List.of("Kill P1", "Remove \"Poisoned\" from P1", "Place \"Poisoned\" on P3"), texts(t.night(4, 3)));
	}

	@Test
	void aPoisonedPukkaPoisonsAndKillsNobody() {
		Table t = Table.of("pacifist", "assassin", "chambermaid", "pukka", "innkeeper").start();
		t.nightApplied(4, 1);
		t.next().next();
		t.game().placeReminder("", "Poisoned", 4, TokenEffect.POISONED);
		AbilityResult nothing = t.night(4, 3);
		assertFalse(nothing.worked());
		assertEquals(List.of(), texts(nothing));
		assertTrue(t.seat(1).isAlive(), "last night's poison is left as it is: the Storyteller's to rule on");
	}

	@Test
	void theZombuulsFirstDeathLeavesThemAliveAndDeadToEveryonesEyes() {
		Table t = Table.of("pacifist", "assassin", "chambermaid", "zombuul", "tealady", "gossip").start().next();
		t.game().execute(4, true);
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner(), "for all the game can tell");
		assertEquals(List.of("P4 (Zombuul) lives on, looking dead"), waiting(t));
		t.applyAll();
		assertTrue(t.game().pendingWin().isEmpty(), "the win is dismissed with it");
		assertFalse(t.seat(4).isAlive(), "dead to everyone's eyes");

		t.next();
		assertEquals(new AbilityRunner.Wake(false, "not tonight"), t.runner().wakeTonight(4), "someone died today: they did");
		t.next().next();
		assertTrue(t.runner().wakeTonight(4).wakes(), "they look dead, and kill on");
		assertEquals(List.of(), t.runner().wakeWarnings(4));
		assertEquals(List.of("Kill P1"), texts(t.nightApplied(4, 1)));
		assertTrue(t.game().pendingWin().isEmpty(), "a death doesn't end the game: the Demon lives");

		t.next();
		t.game().execute(4, true);
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner(), "executed again, they are dead");
		assertEquals(List.of(), waiting(t), "and nothing more is suggested");
	}

	@Test
	void aZombuulMarkedForExecutionAgainDiesForGoodAtDusk() {
		Table t = Table.of("pacifist", "assassin", "chambermaid", "zombuul", "tealady", "gossip").start().next();
		t.game().execute(4, true);
		t.applyAll(); // it lives on, dead to everyone's eyes
		t.next().next();
		t.game().markForExecution(4);
		assertEquals(new PhaseChange.Dusk(new ExecutionResult(t.seat(4), ExecutionResult.Outcome.ALREADY_DEAD), false), t.game().advancePhase(),
			"as when executed by hand: the day stays open for the win");
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner(), "this time they are dead");
	}

	@Test
	void aPoisonedZombuulDiesLikeAnyDemonAndNobodyTakesOverFromOneThatLivesOn() {
		Table poisoned = Table.of("pacifist", "assassin", "chambermaid", "zombuul", "tealady", "gossip").start().next();
		poisoned.game().placeReminder("", "Poisoned", 4, TokenEffect.POISONED);
		poisoned.game().execute(4, true);
		assertEquals(List.of(), waiting(poisoned));
		assertEquals(Team.GOOD, poisoned.game().pendingWin().orElseThrow().winner());

		Table t = Table.of("pacifist", "scarletwoman", "chambermaid", "zombuul", "tealady", "mastermind").start().next();
		t.game().execute(4, true);
		assertEquals(List.of("P4 (Zombuul) lives on, looking dead"), waiting(t), "no Demon has died: not the Scarlet Woman's moment, nor the Mastermind's");
	}

	@Test
	void aZombuulThatLooksDeadCountsAmongTheLiving() {
		Table t = Table.of("pacifist", "assassin", "chambermaid", "zombuul", "tealady").start().next();
		t.game().execute(4, true);
		t.applyAll();
		t.next();
		t.game().kill(1, DeathCause.NIGHT_KILL);
		t.game().kill(5, DeathCause.NIGHT_KILL);
		assertTrue(t.game().pendingWin().isEmpty(), "two look alive, and the Zombuul is the third");
		t.game().kill(3, DeathCause.NIGHT_KILL);
		assertEquals(Team.EVIL, t.game().pendingWin().orElseThrow().winner());
	}

	@Test
	void aSlayersShotKillsAZombuulThatOnlyLooksDeadForGood() {
		Table t = Table.of("slayer", "assassin", "chambermaid", "zombuul", "tealady", "gossip").start().next();
		t.game().execute(4, true);
		t.applyAll(); // it lives on, dead to everyone's eyes
		assertEquals(List.of("Kill P4 (they are the Demon)"), texts(t.day(1, 4)), "a Demon still, though it looks dead");
		t.game().drainOutbox();
		t.applyAll();
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner(), "this time it is dead");
		assertTrue(t.game().drainOutbox().stream().anyMatch(m -> m.text().equals("P4 dies, this time for good.")));
		t.game().dismissWin();
		t.next();
		assertEquals(new AbilityRunner.Wake(false, "dead"), t.runner().wakeTonight(4), "dead to everyone, and in truth");
	}

	@Test
	void aZombuulThatLivesThroughItsSecondExecutionStillOnlyLooksDead() {
		Table t = Table.of("pacifist", "assassin", "chambermaid", "zombuul", "tealady", "gossip").start().next();
		t.game().execute(4, true);
		t.applyAll(); // it lives on, dead to everyone's eyes
		t.next().next();
		assertEquals(new ExecutionResult(t.seat(4), ExecutionResult.Outcome.ALREADY_DEAD), t.game().execute(4, false));
		assertTrue(t.game().pendingWin().isEmpty(), "it didn't die of it");
		t.next();
		assertTrue(t.runner().wakeTonight(4).wakes(), "nobody died today: it wakes, and kills on");
	}

	@Test
	void aSlayersShotThatKillsAZombuulForGoodLetsTheScarletWomanTakeOver() {
		Table t = Table.of("slayer", "scarletwoman", "chambermaid", "zombuul", "mastermind", "gossip").start().next();
		t.game().execute(4, true);
		t.applyAll(); // it lives on, dead to everyone's eyes
		t.day(1, 4);
		t.applyAll(); // the Slayer's shot
		assertEquals(List.of("P2 (Scarlet Woman) becomes the Zombuul"), waiting(t),
			"as at any Demon's death with five or more alive; a shot is no execution, so the Mastermind doesn't play on");
		t.applyAll();
		assertTrue(t.game().pendingWin().isEmpty(), "the win is dismissed with it");
	}

	@Test
	void aZombuulThatOnlyLooksDeadIsADemonAliveWhenAnotherDemonDies() {
		Table t = Table.of("pacifist", "scarletwoman", "chambermaid", "zombuul", "mastermind", "imp").start().next();
		t.game().execute(4, true);
		t.applyAll(); // it lives on, dead to everyone's eyes
		t.next().next();
		t.game().execute(6, true);
		assertTrue(t.game().pendingWin().isEmpty(), "a Demon is alive");
		assertEquals(List.of(), waiting(t), "so nobody takes over, and nobody plays on");
	}

	@Test
	void aZombuulRevivedAfterLivingOnDiesAsAnyDemonDoes() {
		Table t = Table.of("pacifist", "scarletwoman", "chambermaid", "zombuul", "tealady", "gossip").start().next();
		t.game().execute(4, true);
		t.applyAll(); // it lives on, dead to everyone's eyes
		t.game().revive(4);
		t.next().next();
		t.game().execute(4, true);
		assertEquals(List.of("P2 (Scarlet Woman) becomes the Zombuul"), waiting(t), "it was alive to die: no Demon is left");
	}

	// ------------------------------------------------------------ Tea Lady, Fool

	@Test
	void theTeaLadysGoodNeighboursAreFlagged() {
		Table t = Table.of("tealady", "chambermaid", "assassin", "po", "pacifist").toNightTwo();
		assertEquals("Kill P2 (Tea Lady!)", t.night(4, 2).suggestions().getFirst().text());
		assertEquals(List.of("P5 wouldn't normally die: Tea Lady."), t.runner().executionWarnings(5));
		assertEquals(List.of(), t.runner().executionWarnings(3), "not her neighbour");
		assertEquals(List.of(), t.runner().executionWarnings(1), "nor herself");

		Table evilBeside = Table.of("tealady", "assassin", "chambermaid", "po", "pacifist").toNightTwo();
		assertEquals("Kill P5", evilBeside.night(4, 5).suggestions().getFirst().text(), "one neighbour is evil: neither is safe");
	}

	@Test
	void theFoolsFirstDeathIsTheKillOrTheirTokenAndNeverBoth() {
		Table t = Table.of("fool", "assassin", "chambermaid", "po", "pacifist").toNightTwo();
		AbilityResult attack = t.night(4, 1);
		assertEquals(List.of("Kill P1 (Fool!)", "Or place \"No Ability\" on P1"), texts(attack));
		t.runner().apply(attack.suggestions().get(1).id());
		assertTrue(t.seat(1).isAlive());
		assertEquals(List.of(), waiting(t), "the kill goes with it");
		t.next().next();
		assertEquals(List.of("Kill P1"), texts(t.night(4, 1)), "their one time has gone");
	}

	@Test
	void aFoolTheStorytellerHasLiveThroughAnExecutionIsSpentToo() {
		Table t = Table.of("fool", "assassin", "chambermaid", "po", "pacifist").start().next();
		assertEquals(List.of("P1 wouldn't normally die: Fool."), t.runner().executionWarnings(1));
		t.game().execute(1, false);
		assertEquals(List.of("Place \"No Ability\" on P1"), waiting(t));
		t.applyAll();
		assertEquals(List.of(), t.runner().executionWarnings(1));
	}

	// ------------------------------------------------------------ Minstrel, Mastermind

	@Test
	void aMinionsExecutionMakesEveryoneButTheMinstrelDrunkUntilDuskTheNextDay() {
		Table t = Table.of("minstrel", "assassin", "chambermaid", "po", "pacifist", "tealady").start().next();
		t.game().addTraveller("uuid-7", "P7", Table.role("thief"), Team.GOOD);
		t.game().execute(2, true);
		assertEquals(List.of("Place \"Everyone Is Drunk\" on P1 (until dusk tomorrow)"), waiting(t));
		t.next();
		assertEquals(1, waiting(t).size(), "today's dusk isn't the one");
		t.applyAll(); // the Storyteller gets round to it in the night
		assertFalse(t.game().abilityIsBroken(1), "not the Minstrel");
		assertFalse(t.game().abilityIsBroken(7), "nor a Traveller");
		assertTrue(t.game().abilityIsBroken(3));
		assertEquals(List.of("Drunk (Minstrel)"), Caveats.ownState(t.game(), t.seat(3)));
		AbilityResult drunkDemon = t.night(4, 5);
		assertFalse(drunkDemon.worked(), "the Demon too");
		assertEquals(List.of(), texts(drunkDemon));

		t.next();
		assertEquals(List.of(), waiting(t), "all through the next day");
		t.next();
		assertEquals(List.of("It's dusk: remove the tokens that last until dusk: \"Everyone Is Drunk\" on P1"), waiting(t));
		t.applyAll();
		assertFalse(t.game().abilityIsBroken(3));
	}

	@Test
	void aPoisonedMinstrelHearsNothingAndADeadOneSobersEveryoneUp() {
		Table poisoned = Table.of("minstrel", "assassin", "chambermaid", "po", "pacifist", "tealady").start().next();
		poisoned.game().placeReminder("", "Poisoned", 1, TokenEffect.POISONED);
		poisoned.game().execute(2, true);
		assertEquals(List.of(), waiting(poisoned));

		Table t = Table.of("minstrel", "assassin", "chambermaid", "po", "pacifist", "tealady").start().next();
		t.game().execute(2, true);
		t.applyAll();
		t.next();
		t.game().kill(1, DeathCause.NIGHT_KILL);
		assertTrue(waiting(t).getFirst().startsWith("The Minstrel died, so everyone is sober again: remove"), waiting(t).toString());
	}

	@Test
	void theMastermindsExtraDayLosesTheGameForWhoeverIsExecutedOnIt() {
		Table t = mastermindsDay();
		t.game().execute(1, true);
		assertEquals("evil wins: A good player was executed on the Mastermind's day.", waiting(t).getFirst());
		assertTrue(t.game().pendingWin().isEmpty(), "and nothing else is proposed meanwhile");
		t.applyAll();
		assertEquals(Team.EVIL, t.game().result().orElseThrow().winner());

		Table evil = mastermindsDay();
		evil.game().execute(2, false);
		assertEquals("good wins: An evil player was executed on the Mastermind's day.", waiting(evil).getFirst(), "whether they die of it or not");

		Table nobody = mastermindsDay();
		nobody.next();
		assertEquals("good wins: Nobody was executed on the Mastermind's day.", waiting(nobody).getFirst());
	}

	/** With no Demon left it isn't their number that decides, but whom the town executes. */
	@Test
	void onTheMastermindsDayTwoLeftAliveDontEndTheGame() {
		Table t = mastermindsDay();
		t.game().kill(3, DeathCause.DAY_KILL);
		t.game().kill(5, DeathCause.DAY_KILL);
		assertTrue(t.game().pendingWin().isEmpty());
		t.next();
		assertEquals("good wins: Nobody was executed on the Mastermind's day.", waiting(t).getFirst());
	}

	/** The Demon was executed on day 1 and the Mastermind (P2) plays on: this is day 2. */
	private static Table mastermindsDay() {
		Table t = Table.of("pacifist", "mastermind", "chambermaid", "po", "tealady", "gossip").start().next();
		t.game().execute(4, true);
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner(), "the Demon is dead");
		assertEquals(List.of("Play one more day (Mastermind)"), waiting(t));
		t.applyAll();
		assertTrue(t.game().pendingWin().isEmpty(), "the win is dismissed with it");
		t.next();
		t.game().kill(6, DeathCause.NIGHT_KILL);
		assertTrue(t.game().pendingWin().isEmpty(), "a death in the night between doesn't end it either");
		return t.next();
	}

	@Test
	void theMastermindDoesNothingForADemonWhoDiesInTheNightOrWhenTheyAreDead() {
		Table night = Table.of("pacifist", "mastermind", "chambermaid", "po", "tealady", "gossip").toNightTwo();
		night.game().kill(4, DeathCause.NIGHT_KILL);
		assertEquals(List.of(), waiting(night));

		Table dead = Table.of("pacifist", "mastermind", "chambermaid", "po", "tealady", "gossip").start().next();
		dead.game().kill(2, DeathCause.DAY_KILL);
		dead.game().execute(4, true);
		assertEquals(List.of(), waiting(dead));
	}

	@Test
	void theMastermindsDayCanStillBeAppliedOnceTheWinIsDismissed() {
		Table t = Table.of("pacifist", "mastermind", "chambermaid", "po", "tealady", "gossip").start().next();
		t.game().execute(4, true);
		t.game().dismissWin();
		t.applyAll(); // one more day
		assertEquals(List.of(), waiting(t));
		assertTrue(t.game().pendingWin().isEmpty());
		t.next().next();
		t.game().execute(1, true);
		assertEquals("evil wins: A good player was executed on the Mastermind's day.", waiting(t).getFirst());
	}

	@Test
	void aZombuulExecutedForGoodIsADemonsDeathToTheMastermind() {
		Table t = Table.of("pacifist", "mastermind", "chambermaid", "zombuul", "tealady", "gossip").start().next();
		t.game().execute(4, true);
		assertEquals(List.of("P4 (Zombuul) lives on, looking dead"), waiting(t), "its first death: not the Mastermind's");
		t.applyAll(); // it lives on, dead to everyone's eyes
		t.next().next();
		t.game().drainOutbox();
		t.game().execute(4, true);
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner(), "the Demon is dead");
		assertEquals(List.of("Play one more day (Mastermind)"), waiting(t), "as at any Demon's execution");
		List<String> told = t.game().drainOutbox().stream().map(m -> m.text()).toList();
		assertTrue(told.contains("P4 dies, this time for good."), told::toString);
		assertFalse(told.contains("P4 was already dead."), "one line, not two");
		t.applyAll();
		assertTrue(t.game().pendingWin().isEmpty(), "played on for one more day");
	}

	// ------------------------------------------------------------ Gambler, Courtier, Moonchild

	@Test
	void theGamblerDiesOfAWrongGuess() {
		Table t = Table.of("gambler", "assassin", "chambermaid", "po", "pacifist").toNightTwo();
		AbilityPrompt prompt = t.runner().nightPrompt(1).orElseThrow();
		assertEquals(1, prompt.maxTargets());
		assertEquals(1, prompt.characters(), "a player, and a character");
		GameRuleException noGuess = assertThrows(GameRuleException.class, () -> t.night(1, 3));
		assertEquals("Gambler (P1) guesses a character too.", noGuess.getMessage());

		AbilityResult right = t.runner().resolveNight(1, List.of(3), List.of(Table.role("chambermaid")), false);
		assertEquals(List.of(), texts(right));
		assertEquals("Gambler (P1): P3 is the Chambermaid: right.", right.storytellerNote());

		t.next().next();
		AbilityResult wrong = t.runner().resolveNight(1, List.of(2), List.of(Table.role("godfather")), false);
		assertEquals(List.of("Kill P1"), texts(wrong));
		assertEquals("Gambler (P1): P2 is the Assassin, not the Godfather: P1 would die.", wrong.storytellerNote());
	}

	@Test
	void aGamblerTheInnkeeperKeepsSafeIsFlagged() {
		Table t = Table.of("gambler", "innkeeper", "chambermaid", "po", "pacifist").toNightTwo();
		t.night(2, 1, 3).suggestions().subList(0, 2).forEach(s -> t.runner().apply(s.id()));
		AbilityResult wrong = t.runner().resolveNight(1, List.of(4), List.of(Table.role("zombuul")), false);
		assertEquals("Kill P1 (they are protected!)", wrong.suggestions().getFirst().text(), "safe from any death tonight, their own included");
	}

	@Test
	void theCourtiersCharacterIsDrunkForThreeNightsAndThreeDays() {
		Table t = Table.of("courtier", "assassin", "chambermaid", "po", "pacifist").start();
		AbilityPrompt prompt = t.runner().nightPrompt(1).orElseThrow();
		assertEquals(0, prompt.maxTargets());
		assertEquals(1, prompt.characters(), "a character, and no player");
		assertTrue(prompt.needsChoice());
		assertTrue(t.runner().previewNight(1).isEmpty(), "nothing to work out ahead: it is theirs to choose");
		assertNull(t.night(1).suggestedInfo(), "they may wait");

		t.next().next();
		AbilityResult drunk = t.runner().resolveNight(1, List.of(), List.of(Table.role("po")), false);
		assertEquals(List.of("Place \"Drunk\" on P4 (for 3 days)"), texts(drunk));
		t.applyAll();
		assertTrue(t.game().abilityIsBroken(4));
		t.next().next();
		assertEquals(List.of(), waiting(t), "night 2 and day 2 are the first of the three");
		assertEquals(new AbilityRunner.Wake(false, "used up"), t.runner().wakeTonight(1));
		t.next().next();
		assertEquals(List.of(), waiting(t));
		t.next().next();
		assertEquals(List.of("It's dusk: remove the tokens that last until dusk: \"Drunk\" on P4"), waiting(t), "at dusk on the third day");
	}

	@Test
	void aCharacterThatIsntInPlaySpendsTheCourtiersAbilityAndTheirDeathEndsTheDrunkenness() {
		Table t = Table.of("courtier", "assassin", "chambermaid", "po", "pacifist").start();
		AbilityResult nobody = t.runner().resolveNight(1, List.of(), List.of(Table.role("zombuul")), false);
		assertEquals(List.of(), texts(nobody));
		assertEquals("Courtier (P1): The Zombuul isn't in play; nothing would happen. The ability is used up.", nobody.storytellerNote());
		t.next().next();
		assertTrue(t.runner().nightPrompt(1).isEmpty());

		Table dies = Table.of("courtier", "assassin", "chambermaid", "po", "pacifist").start();
		dies.runner().resolveNight(1, List.of(), List.of(Table.role("po")), false);
		dies.applyAll();
		dies.next();
		dies.game().kill(1, DeathCause.DAY_KILL);
		assertTrue(waiting(dies).getFirst().startsWith("The Courtier died, so their drunkenness ends"), waiting(dies).toString());
	}

	@Test
	void theMoonchildsChoiceDiesOnTheNightAfterTheyDoIfGood() {
		Table t = Table.of("moonchild", "assassin", "chambermaid", "po", "pacifist").toNightTwo();
		assertEquals(new AbilityRunner.Wake(false, "not tonight"), t.runner().wakeTonight(1), "alive, they have no step of the night");
		t.next();
		t.game().execute(1, true);
		t.next();
		assertTrue(t.runner().wakeTonight(1).wakes(), "dead, and this is the night");
		assertEquals(List.of(), t.runner().wakeWarnings(1));
		AbilityPrompt prompt = t.runner().nightPrompt(1).orElseThrow();
		assertTrue(prompt.byStoryteller(), "what they chose aloud by day: the Storyteller enters it");
		assertEquals(List.of("Kill P3"), texts(t.night(1, 3)));
		t.next().next();
		assertEquals(new AbilityRunner.Wake(false, "dead"), t.runner().wakeTonight(1), "once");
	}

	@Test
	void aMoonchildWhoChoseAnEvilPlayerKillsNobodyAndOneKilledInTheNightActsTheNextNight() {
		Table t = Table.of("moonchild", "assassin", "chambermaid", "po", "pacifist").toNightTwo();
		t.game().kill(1, DeathCause.NIGHT_KILL);
		assertFalse(t.runner().wakeTonight(1).wakes(), "they learn of it at dawn, and choose by day");
		t.next().next();
		AbilityResult evil = t.night(1, 2);
		assertEquals(List.of(), texts(evil));
		assertEquals("Moonchild (P1): P2 is evil; nothing would happen.", evil.storytellerNote());
	}

	// ------------------------------------------------------------ Godfather

	@Test
	void theGodfatherKillsOnTheNightAfterAnOutsiderDiedByDay() {
		Table t = Table.of("pacifist", "godfather", "chambermaid", "shabaloth", "goon", "tinker").start();
		assertEquals("Outsider characters in play: Goon, Tinker.", t.night(2).suggestedInfo());
		t.next().next();
		assertEquals(new AbilityRunner.Wake(false, "not tonight"), t.runner().wakeTonight(2), "no Outsider died today");
		t.game().kill(6, DeathCause.NIGHT_KILL);
		t.next();
		t.game().execute(5, true);
		t.next();
		assertTrue(t.runner().wakeTonight(2).wakes(), "the Goon was executed today");
		assertEquals(List.of("Kill P1"), texts(t.night(2, 1)));
		t.next().next();
		assertFalse(t.runner().wakeTonight(2).wakes(), "the Tinker died in the night: that doesn't count, and yesterday is over");
	}

	@Test
	void theProfessorsAbilityIsSpentOnADeadOutsider() {
		Table t = Table.of("professor", "assassin", "chambermaid", "imp", "goon").start().next();
		t.game().kill(5, DeathCause.DAY_KILL);
		t.next();
		AbilityResult nothing = t.night(1, 5);
		assertEquals(List.of(), texts(nothing));
		assertTrue(nothing.storytellerNote().contains("P5 is the Goon, not a Townsfolk"), nothing.storytellerNote());
		t.next().next();
		assertTrue(t.runner().nightPrompt(1).isEmpty(), "used up all the same");
	}

	// ------------------------------------------------------------ Grandmother

	@Test
	void theGrandchildIsMarkedAtTheStartAndIsWhoTheGrandmotherLearns() {
		Table t = Table.of("grandmother", "assassin", "chambermaid", "po", "tinker", "gossip").start();
		List<Suggestion> marking = t.runner().pendingSuggestions();
		assertEquals(1, marking.size());
		Suggestion.PlaceToken mark = (Suggestion.PlaceToken) marking.getFirst().effect();
		assertEquals("Grandchild", mark.label());
		assertTrue(List.of(3, 5, 6).contains(mark.seatId()), "a good player, never herself: " + marking.getFirst().text());

		// The Storyteller would rather it were the Tinker: who carries the mark is theirs to choose.
		t.runner().dismiss(marking.getFirst().id());
		t.game().placeReminder("grandmother", "Grandchild", 5, TokenEffect.NONE);
		AbilityResult learnt = t.runner().previewNight(1).orElseThrow();
		assertEquals(List.of(AbilityResult.Part.player(t.seat(5)), AbilityResult.Part.character(Table.role("tinker"))), learnt.answer());
		assertEquals(learnt.answer(), t.night(1).answer(), "worked out again, the same grandchild");
	}

	/** The Grandmother (P1), with the Grandchild token beside the player in that seat. */
	private static Table grandchildIs(int seatId) {
		return grandchildIs(seatId, "gossip");
	}

	/** As {@link #grandchildIs(int)}, with that character in seat 6. */
	private static Table grandchildIs(int seatId, String sixth) {
		Table t = Table.of("grandmother", "assassin", "chambermaid", "po", "tinker", sixth).start();
		t.runner().pendingSuggestions().forEach(s -> t.runner().dismiss(s.id()));
		t.game().placeReminder("grandmother", "Grandchild", seatId, TokenEffect.NONE);
		return t;
	}

	@Test
	void theDemonsKillOnTheGrandchildIsFollowedByTheGrandmothersDeath() {
		Table t = grandchildIs(3);
		t.next().next();
		t.nightApplied(4, 3);
		assertEquals(List.of("Kill P1 (Grandmother)"), waiting(t));
		t.applyAll();
		assertFalse(t.seat(1).isAlive());
	}

	@Test
	void theGrandmotherLivesOnWhenTheGrandchildDiesAnyOtherWay() {
		Table assassin = grandchildIs(3);
		assassin.next().next();
		assassin.nightApplied(2, 3);
		assertFalse(assassin.seat(3).isAlive());
		assertEquals(List.of(), waiting(assassin), "the Assassin's kill isn't the Demon's");

		Table executed = grandchildIs(3);
		executed.next();
		executed.game().execute(3, true);
		assertEquals(List.of(), waiting(executed));

		Table byHand = grandchildIs(3);
		byHand.next().next();
		byHand.game().kill(3, DeathCause.NIGHT_KILL);
		assertEquals(List.of(), waiting(byHand), "a death the Storyteller gives by hand: whose doing it was is theirs to say");
	}

	@Test
	void aDrunkGrandmotherIsGivenNoGrandchildAndLivesOn() {
		Table t = grandchildIs(3);
		t.next().next();
		t.game().placeReminder("sailor", "Drunk", 1, TokenEffect.DRUNK);
		t.nightApplied(4, 3);
		assertEquals(List.of(), waiting(t));

		Table drunkFromTheStart = Table.of("grandmother", "assassin", "chambermaid", "po", "tinker", "gossip");
		drunkFromTheStart.game().makeSecretly(1, Table.role("drunk"));
		drunkFromTheStart.start();
		assertEquals(List.of(), waiting(drunkFromTheStart), "her ability doesn't work: nothing to mark");
	}

	@Test
	void aGrandmotherTheInnkeeperKeepsSafeIsFlaggedAndTheMonksTokenDoesntCount() {
		Table t = grandchildIs(3, "innkeeper");
		t.next().next();
		t.game().placeReminder("innkeeper", "Safe", 1, TokenEffect.PROTECTED);
		t.nightApplied(4, 3);
		assertEquals(List.of("Kill P1 (Grandmother; they are protected!)"), waiting(t), "safe from any death tonight, this one too");

		Table monk = grandchildIs(3, "monk");
		monk.next().next();
		monk.game().placeReminder("monk", "Safe", 1, TokenEffect.PROTECTED);
		monk.nightApplied(4, 3);
		assertEquals(List.of("Kill P1 (Grandmother)"), waiting(monk), "the Monk's is against the Demon only");
	}
}
