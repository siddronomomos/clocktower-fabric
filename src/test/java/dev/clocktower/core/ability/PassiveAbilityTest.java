package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.List;
import org.junit.jupiter.api.Test;

class PassiveAbilityTest {
	@Test
	void drunkIsDrunkAndWokenAsTheTownsfolkTheyBelieveIn() {
		Table t = Table.of("drunk", "poisoner", "washerwoman", "imp", "investigator");
		t.game().setBelievedCharacter(1, Table.role("empath"));
		t.start();
		assertTrue(t.game().hasEffect(1, TokenEffect.DRUNK));
		assertTrue(t.runner().nightPrompt(1).isPresent(), "woken as the Empath");
		AbilityResult result = t.night(1);
		assertFalse(result.worked());
		assertTrue(t.seat(1).inbox().getFirst().text().startsWith("You are the Empath."));
	}

	@Test
	void storytellerIsRemindedToGiveTheDrunkATownsfolk() {
		Table t = Table.of("drunk", "poisoner", "washerwoman", "imp", "investigator").start();
		assertTrue(t.game().log().stream().anyMatch(m -> m.audience().equals(Audience.storyteller())
			&& m.text().contains("should believe they are a Townsfolk")));
	}

	@Test
	void saintExecutionProposesAWinForTheOtherTeam() {
		Table t = Table.of("saint", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().execute(1, true);
		assertEquals(Team.EVIL, t.game().pendingWin().orElseThrow().winner());
		assertEquals("The Saint was executed.", t.game().pendingWin().orElseThrow().reason());
	}

	@Test
	void poisonedSaintCanBeExecutedSafely() {
		Table t = Table.of("saint", "poisoner", "washerwoman", "imp", "empath").start();
		t.night(2, 1);
		t.next();
		t.game().execute(1, true);
		assertTrue(t.game().pendingWin().isEmpty());
	}

	@Test
	void saintKilledAtNightIsNotAnExecution() {
		Table t = Table.of("saint", "poisoner", "washerwoman", "imp", "empath").toNightTwo();
		t.night(4, 1);
		assertTrue(t.game().pendingWin().isEmpty());
	}

	@Test
	void recluseGetsNoGhostVote() {
		Table t = Table.of("recluse", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		assertFalse(t.seat(1).hasGhostVote());
	}

	@Test
	void scarletwomanBecomesTheDemonWithFiveOrMoreAlive() {
		Table t = Table.of("empath", "washerwoman", "investigator", "seamstress", "ravenkeeper", "scarletwoman", "imp").start().next();
		t.game().execute(7, true);
		assertTrue(t.game().pendingWin().isEmpty(), "a Demon is still alive");
		assertEquals(CharacterType.DEMON, t.seat(6).trueRole().type());
		assertEquals("You are now the Imp. Each night*, choose a player: they die.", t.seat(6).inbox().getLast().text());
		t.next();
		assertTrue(t.runner().nightPrompt(6).isPresent(), "the new Demon kills tonight");
	}

	@Test
	void scarletwomanDoesNotInheritWithFewerThanFiveAlive() {
		Table t = Table.of("empath", "washerwoman", "scarletwoman", "imp", "investigator").start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		t.game().execute(4, true); // 4 alive when the Demon dies
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner());
		assertEquals(CharacterType.MINION, t.seat(3).trueRole().type());
	}

	@Test
	void baronAddsTwoOutsidersToTheExpectedSetup() {
		Table with = Table.of("empath", "washerwoman", "investigator", "drunk", "saint", "baron", "imp");
		assertEquals(List.of(), with.game().start());

		Table without = Table.of("empath", "washerwoman", "investigator", "drunk", "saint", "poisoner", "imp");
		assertEquals(2, without.game().start().size(), "3 Townsfolk and 2 Outsiders is wrong without the Baron");
	}
}
