package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.Caveats;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Phase;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PassiveAbilityTest {
	@Test
	void drunkDrunkTokenIsSuggestedAtStartAndTheyAreWokenAsTheirBelievedTownsfolk() {
		Table t = Table.of("drunk", "poisoner", "washerwoman", "imp", "investigator");
		t.game().tellCharacter(1, Table.role("empath"));
		t.start();
		assertEquals("Place \"Drunk\" on P1", t.runner().pendingSuggestions().getFirst().text());
		t.applyAll();
		assertTrue(t.game().hasEffect(1, TokenEffect.DRUNK));
		assertTrue(t.runner().nightPrompt(1).isPresent(), "woken as the Empath");
		assertFalse(t.night(1).worked());
		assertTrue(t.seat(1).inbox().getFirst().text().startsWith("You are the Empath."));

		Table unset = Table.of("drunk", "poisoner", "washerwoman", "imp", "investigator").start();
		assertTrue(unset.game().log().stream().anyMatch(m -> m.audience().equals(Audience.storyteller())
			&& m.text().contains("should believe they are a Townsfolk")), "the Storyteller is reminded to give them one");
	}

	@Test
	void saintExecutionSuggestsTheOtherTeamWins() {
		Table t = Table.of("saint", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().execute(1, true);
		Suggestion win = t.runner().pendingSuggestions().getFirst();
		assertEquals("evil wins: The Saint was executed.", win.text());
		assertEquals(Phase.DAY, t.game().phase(), "not until the Storyteller says so");
		t.runner().apply(win.id());
		assertEquals(Team.EVIL, t.game().result().orElseThrow().winner());
	}

	@Test
	void aPoisonedSaintCanBeExecutedSafelyAndAMartyrKilledAtNightIsNoExecution() {
		Table t = Table.of("saint", "poisoner", "washerwoman", "imp", "empath").start();
		t.nightApplied(2, 1);
		t.next();
		t.game().execute(1, true);
		assertTrue(t.runner().pendingSuggestions().stream().noneMatch(s -> s.effect() instanceof Suggestion.DeclareWin));

		Table night = Table.of("saint", "poisoner", "washerwoman", "imp", "empath").toNightTwo();
		night.nightApplied(4, 1);
		assertTrue(night.runner().pendingSuggestions().stream().noneMatch(s -> s.effect() instanceof Suggestion.DeclareWin));
	}

	@Test
	void noGhostVoteRemovalIsSuggested() {
		Table t = Table.of("recluse=noGhostVote", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		assertTrue(t.seat(1).hasGhostVote(), "not until applied");
		t.applyAll();
		assertFalse(t.seat(1).hasGhostVote());
	}

	@Test
	void scarletwomanTakeoverIsSuggestedAndApplyingItClearsTheWaitingWin() {
		Table t = Table.of("empath", "washerwoman", "investigator", "seamstress", "ravenkeeper", "scarletwoman", "imp").start().next();
		t.game().execute(7, true);
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner(), "the Demon is dead for now");
		Suggestion takeover = t.runner().pendingSuggestions().getFirst();
		assertEquals("P6 (Scarlet Woman) becomes the Imp", takeover.text());
		t.runner().apply(takeover.id());
		assertTrue(t.game().pendingWin().isEmpty());
		assertEquals(CharacterType.DEMON, t.seat(6).trueRole().type());
		// Only the grimoire changes: the player still believes they are the Scarlet Woman until the Storyteller tells them.
		assertEquals("scarletwoman", t.seat(6).shownRole().id());
		assertFalse(t.seat(6).inbox().getLast().text().contains("Imp"), "nothing was said to them");
		assertEquals(List.of("Tell P6 who they are"), t.runner().pendingSuggestions().stream().map(Suggestion::text).toList(),
			"telling her is the next suggestion: by day, it can wait for the night");
		t.game().tellCharacter(6, t.seat(6).trueRole());
		assertEquals("imp", t.game().viewFor(6).character().id(), "once told, their own screen shows it");
		t.next();
		assertTrue(t.runner().nightPrompt(6).isPresent(), "the new Demon kills tonight");
	}

	@Test
	void scarletwomanTakeoverCanStillBeAppliedOnceTheWinIsDismissed() {
		Table t = Table.of("empath", "washerwoman", "investigator", "seamstress", "ravenkeeper", "scarletwoman", "imp").start().next();
		t.game().execute(7, true);
		t.game().dismissWin();
		t.applyAll();
		assertEquals("imp", t.seat(6).trueRole().id());
		assertEquals(List.of("Tell P6 who they are"), t.runner().pendingSuggestions().stream().map(Suggestion::text).toList());
	}

	@Test
	void scarletwomanDoesNotInheritWithFewerThanFiveAlive() {
		Table t = Table.of("empath", "washerwoman", "scarletwoman", "imp", "investigator").start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		t.game().execute(4, true); // 4 alive when the Demon dies
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner());
		assertEquals(List.of(), t.runner().pendingSuggestions());
	}

	/** The Preacher's token lies beside her from first to last: it does something only while the Preacher's own ability works. */
	@Test
	void whoeverThePreacherChoseHasTheirAbilityBackWithoutThePreacher() {
		Table t = Table.amongAll("empath", "washerwoman", "investigator", "seamstress", "preacher", "scarletwoman", "imp").start().next();
		t.put("preacher", "No Ability", 6);
		assertTrue(t.game().abilityIsBroken(6));
		assertEquals(List.of("No ability (Preacher)"), Caveats.ownState(t.game(), t.seat(6)));
		ReminderToken poison = t.put("poisoner", "Poisoned", 5);
		assertFalse(t.game().abilityIsBroken(6));
		assertEquals(List.of(), Caveats.ownState(t.game(), t.seat(6)), "nor is the Storyteller told so");
		t.game().removeReminder(poison.id());
		assertTrue(t.game().abilityIsBroken(6));
		t.game().kill(5, DeathCause.DAY_KILL);
		t.game().execute(7, true);
		assertEquals(List.of("P6 (Scarlet Woman) becomes the Imp"), t.runner().pendingSuggestions().stream().map(Suggestion::text).toList());
	}

	/** Put down as a note that the Preacher has none, or one seat too far: whether it says so isn't asked of itself. */
	@Test
	void theirOwnTokenBesideThePreacherTakesTheirAbility() {
		Table t = Table.amongAll("empath", "washerwoman", "investigator", "poisoner", "preacher", "scarletwoman", "imp").start();
		t.put("preacher", "No Ability", 4);
		assertTrue(t.game().abilityIsBroken(4));
		t.put("preacher", "No Ability", 5);
		assertTrue(t.game().abilityIsBroken(5));
		assertFalse(t.game().abilityIsBroken(4), "the Preacher's own doesn't work any more");
		t.next();
		t.game().nominate(1, 7);
		t.game().setHand(5, true);
		assertEquals(1, t.game().closeVote().votes(), "their hand is a vote like any other");
	}

	/** By their official jinxes: whoever the Preacher or the Courtier chose has no ability, and can't die by day all the same. */
	@Test
	void aVizierWhoseAbilityThePreacherOrTheCourtierTookStillCantDieByDay() {
		Table t = Table.amongAll("preacher", "courtier", "washerwoman", "poisoner", "vizier", "imp", "empath").start().next();
		for (List<String> token : List.of(List.of("preacher", "No Ability"), List.of("courtier", "Drunk 3"))) {
			ReminderToken taken = t.put(token.getFirst(), token.getLast(), 5);
			assertTrue(t.game().abilityIsBroken(5));
			assertEquals(List.of("P5 wouldn't normally die: Vizier."), t.runner().executionWarnings(5));
			assertEquals(Map.of(5, "Vizier"), t.runner().blastAndPointing().sparedFromABlast());
			t.game().removeReminder(taken.id());
		}
		t.put("poisoner", "Poisoned", 5);
		assertEquals(List.of(), t.runner().executionWarnings(5), "poisoned by anyone else, they die like anyone");
		t.put("preacher", "No Ability", 5);
		assertEquals(List.of("P5 wouldn't normally die: Vizier."), t.runner().executionWarnings(5));
		t.game().kill(1, DeathCause.DAY_KILL);
		assertEquals(List.of(), t.runner().executionWarnings(5), "the Preacher is dead: it is the poison alone");
	}

	/** By the official jinx, though nothing else kills them by day. */
	@Test
	void aVizierWhoBabysitsLilMonstaDiesWhenExecuted() {
		Table t = Table.amongAll("chef", "slayer", "washerwoman", "poisoner", "vizier", "empath", "monk");
		t.game().setNobodys(List.of(Table.role("lilmonsta")));
		t.start().next();
		t.put("lilmonsta", "Is The Demon", 5);
		assertEquals(List.of(), t.runner().executionWarnings(5));
		assertEquals(Map.of(5, "Vizier"), t.runner().blastAndPointing().sparedFromABlast());
		assertEquals("Kill P5 (they are the Demon; Vizier!)", t.day(2, 5).suggestions().getFirst().text());
	}

	/** They nominate: under the Witch's curse, and somebody with a trap for whoever is evil. */
	@Test
	void whateverWouldKillAVizierWhoNominatesIsFlagged() {
		Table t = Table.of("virgin=nominationTrap", "witch", "washerwoman", "vizier", "imp", "empath").start();
		t.nightApplied(2, 4);
		t.next();
		t.game().nominate(4, 1);
		assertEquals(List.of("Kill P4 (evil player nominated the Virgin; Vizier!)", "Kill P4 (Cursed; Vizier!)"),
			t.runner().pendingSuggestions().stream().map(Suggestion::text).toList());
	}

	/** Day 1 with the Mayor in seat 1, a Poisoner, a Washerwoman, the Imp and an Empath. */
	private static Table mayorsDay() {
		return Table.of("mayor", "poisoner", "washerwoman", "imp", "empath").start().next();
	}

	@Test
	void theMayorsTeamWinsADayWithNoExecutionAndThreeAlive() {
		Table t = mayorsDay();
		t.game().kill(3, DeathCause.DAY_KILL);
		t.game().kill(5, DeathCause.DAY_KILL);
		t.next(); // dusk, and nobody was executed
		Suggestion win = t.runner().pendingSuggestions().getFirst();
		assertEquals("good wins: No execution with 3 players alive (Mayor).", win.text());
		assertEquals(Phase.NIGHT, t.game().phase(), "proposed as night falls; not until the Storyteller says so");
		t.runner().apply(win.id());
		assertEquals(Team.GOOD, t.game().result().orElseThrow().winner());
	}

	@Test
	void theMayorWinsNothingWithAnExecutionOrMoreThanThreeAlive() {
		Table executed = mayorsDay();
		executed.game().kill(5, DeathCause.DAY_KILL);
		executed.game().execute(3, true);
		executed.next();
		assertEquals(List.of(), executed.runner().pendingSuggestions(), "three alive, but there was an execution");

		Table four = mayorsDay();
		four.game().kill(5, DeathCause.DAY_KILL);
		four.next();
		assertEquals(List.of(), four.runner().pendingSuggestions(), "four alive");

		// A Traveller is a player too: with one alive beside the three, they are four.
		Table traveller = mayorsDay();
		traveller.game().addTraveller("uuid-6", "P6", Table.role("scapegoat"), Team.GOOD);
		traveller.game().kill(3, DeathCause.DAY_KILL);
		traveller.game().kill(5, DeathCause.DAY_KILL);
		traveller.next();
		assertEquals(List.of(), traveller.runner().pendingSuggestions());
	}

	@Test
	void aPoisonedOrDeadMayorWinsNothing() {
		Table poisoned = Table.of("mayor", "poisoner", "washerwoman", "imp", "empath").start();
		poisoned.nightApplied(2, 1);
		poisoned.next();
		poisoned.game().kill(3, DeathCause.DAY_KILL);
		poisoned.game().kill(5, DeathCause.DAY_KILL);
		poisoned.next();
		assertTrue(poisoned.runner().pendingSuggestions().stream().noneMatch(s -> s.effect() instanceof Suggestion.DeclareWin),
			"still poisoned as the day ends");

		Table dead = Table.of("mayor", "poisoner", "washerwoman", "imp", "empath", "chef").start().next();
		dead.game().kill(1, DeathCause.DAY_KILL);
		dead.game().kill(3, DeathCause.DAY_KILL);
		dead.game().kill(5, DeathCause.DAY_KILL);
		dead.next();
		assertEquals(List.of(), dead.runner().pendingSuggestions());
	}

	@Test
	void baronAddsTwoOutsidersToTheExpectedSetup() {
		Table with = Table.of("empath", "washerwoman", "investigator", "drunk", "saint", "baron", "imp");
		assertEquals(List.of(), with.game().start());

		Table without = Table.of("empath", "washerwoman", "investigator", "drunk", "saint", "poisoner", "imp");
		assertEquals(2, without.game().start().size(), "3 Townsfolk and 2 Outsiders is wrong without the Baron");
	}
}
