package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.List;
import org.junit.jupiter.api.Test;

class PassiveAbilityTest {
	@Test
	void drunkDrunkTokenIsSuggestedAtStartAndTheyAreWokenAsTheirBelievedTownsfolk() {
		Table t = Table.of("drunk", "poisoner", "washerwoman", "imp", "investigator");
		t.game().setBelievedCharacter(1, Table.role("empath"));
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
		t.game().tellCharacter(6, t.seat(6).trueRole());
		assertEquals("imp", t.game().viewFor(6).character().id(), "once told, their own screen shows it");
		t.next();
		assertTrue(t.runner().nightPrompt(6).isPresent(), "the new Demon kills tonight");
	}

	@Test
	void scarletwomanDoesNotInheritWithFewerThanFiveAlive() {
		Table t = Table.of("empath", "washerwoman", "scarletwoman", "imp", "investigator").start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		t.game().execute(4, true); // 4 alive when the Demon dies
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner());
		assertEquals(List.of(), t.runner().pendingSuggestions());
	}

	@Test
	void baronAddsTwoOutsidersToTheExpectedSetup() {
		Table with = Table.of("empath", "washerwoman", "investigator", "drunk", "saint", "baron", "imp");
		assertEquals(List.of(), with.game().start());

		Table without = Table.of("empath", "washerwoman", "investigator", "drunk", "saint", "poisoner", "imp");
		assertEquals(2, without.game().start().size(), "3 Townsfolk and 2 Outsiders is wrong without the Baron");
	}
}
