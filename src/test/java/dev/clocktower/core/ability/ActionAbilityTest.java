package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import org.junit.jupiter.api.Test;

class ActionAbilityTest {
	@Test
	void monkProtectsFromTheDemonUntilDawn() {
		Table t = Table.of("monk", "poisoner", "washerwoman", "imp", "empath").start();
		assertTrue(t.runner().nightPrompt(1).isEmpty(), "doesn't act on the first night");
		t.next().next();
		t.night(1, 5);
		AbilityResult kill = t.night(4, 5);
		assertTrue(t.seat(5).isAlive());
		assertTrue(kill.storytellerNote().contains("protected"), kill.storytellerNote());
		t.next();
		assertFalse(t.game().hasEffect(5, TokenEffect.PROTECTED), "protection ends at dawn");
	}

	@Test
	void monkCannotProtectThemselves() {
		Table t = Table.of("monk", "poisoner", "washerwoman", "imp", "empath").toNightTwo();
		assertEquals("Monk (P1) can't choose themselves.",
			assertThrows(GameRuleException.class, () -> t.night(1, 1)).getMessage());
	}

	@Test
	void poisonedMonkDoesNotProtect() {
		Table t = Table.of("monk", "poisoner", "washerwoman", "imp", "empath").toNightTwo();
		t.night(2, 1);
		assertFalse(t.night(1, 5).worked());
		t.night(4, 5);
		assertFalse(t.seat(5).isAlive());
	}

	@Test
	void poisonerPoisonLastsUntilDusk() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start();
		t.night(2, 1);
		assertTrue(t.game().abilityIsBroken(1));
		t.next();
		assertTrue(t.game().abilityIsBroken(1), "still poisoned during the day");
		t.next();
		assertFalse(t.game().abilityIsBroken(1), "poison ends at dusk");
	}

	@Test
	void poisonerPoisonEndsWhenThePoisonerDies() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start();
		t.night(2, 1);
		t.next();
		t.game().execute(2, true);
		assertFalse(t.game().abilityIsBroken(1));
	}

	@Test
	void impKillsAndNothingHappensToTheDead() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").toNightTwo();
		t.night(4, 3);
		assertFalse(t.seat(3).isAlive());
		t.next().next();
		assertTrue(t.night(4, 3).storytellerNote().contains("already dead"));
	}

	@Test
	void poisonedDemonKillsNobody() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").toNightTwo();
		t.night(2, 4);
		assertFalse(t.night(4, 5).worked());
		assertTrue(t.seat(5).isAlive());
	}

	@Test
	void noDashiiPoisonsTheVictimsLivingNeighbours() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "nodashii", "investigator").toNightTwo();
		t.night(4, 1);
		assertFalse(t.seat(1).isAlive());
		assertTrue(t.game().hasEffect(5, TokenEffect.POISONED));
		assertTrue(t.game().hasEffect(2, TokenEffect.POISONED));
		assertFalse(t.game().hasEffect(3, TokenEffect.POISONED));
		t.next().next();
		assertFalse(t.game().hasEffect(5, TokenEffect.POISONED), "until dusk");
	}

	@Test
	void assassinKillsThroughProtectionOnce() {
		Table t = Table.of("monk", "assassin", "washerwoman", "imp", "empath").toNightTwo();
		t.night(1, 3);
		t.night(2, 3);
		assertFalse(t.seat(3).isAlive());
		t.next().next();
		assertTrue(t.runner().nightPrompt(2).isEmpty(), "once per game");
	}

	@Test
	void assassinCanWait() {
		Table t = Table.of("monk", "assassin", "washerwoman", "imp", "empath").toNightTwo();
		t.night(2);
		assertTrue(t.runner().nightPrompt(2).isEmpty(), "one action per night");
		t.next().next();
		assertTrue(t.runner().nightPrompt(2).isPresent(), "declining doesn't use it up");
	}

	@Test
	void slayerKillsTheDemonAndAWinIsProposed() {
		Table t = Table.of("slayer", "poisoner", "washerwoman", "imp", "empath").start().next();
		assertTrue(t.day(1, 4).worked());
		assertFalse(t.seat(4).isAlive());
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner());
	}

	@Test
	void slayerMissIsPublicAndUsesTheAbilityUp() {
		Table t = Table.of("slayer", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().drainOutbox();
		t.day(1, 2);
		assertTrue(t.seat(2).isAlive());
		var publicText = t.game().drainOutbox().stream().map(m -> m.text()).toList();
		assertTrue(publicText.contains("P1 uses their ability on P2."));
		assertTrue(publicText.contains("Nothing happens."));
		assertTrue(t.runner().dayPrompt(1).isEmpty());
	}

	@Test
	void playerWhoOnlyBelievesTheyAreTheSlayerMisses() {
		Table t = Table.of("drunk", "poisoner", "washerwoman", "imp", "empath");
		t.game().setBelievedCharacter(1, Table.role("slayer"));
		t.start().next();
		assertFalse(t.day(1, 4).worked());
		assertTrue(t.seat(4).isAlive());
	}

	@Test
	void virginKillsAnEvilNominatorOnlyOnTheFirstNomination() {
		Table t = Table.of("virgin", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().nominate(2, 1);
		assertFalse(t.seat(2).isAlive());
	}

	@Test
	void virginIsSpentByAGoodNominator() {
		Table t = Table.of("virgin", "poisoner", "washerwoman", "imp", "empath").start().next();
		t.game().nominate(3, 1);
		t.game().closeVote();
		t.next().next();
		t.game().nominate(2, 1);
		assertTrue(t.seat(2).isAlive());
	}

	@Test
	void dayAbilitiesOnlyByDayAndNightAbilitiesOnlyByNight() {
		Table t = Table.of("slayer", "poisoner", "washerwoman", "imp", "empath").start();
		assertThrows(GameRuleException.class, () -> t.runner().dayPrompt(1));
		t.next();
		assertThrows(GameRuleException.class, () -> t.runner().nightPrompt(2));
	}

	@Test
	void eachPlayerActsOncePerNight() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start();
		t.night(2, 1);
		assertEquals("P2 has already acted tonight.", assertThrows(GameRuleException.class, () -> t.night(2, 3)).getMessage());
	}

	@Test
	void deadPlayersDoNotAct() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator").start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		t.next();
		assertTrue(t.runner().nightPrompt(1).isEmpty());
	}

	@Test
	void charactersWithoutABehaviourHaveNoPrompts() {
		Table t = Table.of("butler", "poisoner", "washerwoman", "imp", "empath").start();
		assertTrue(t.runner().nightPrompt(1).isEmpty());
		assertThrows(GameRuleException.class, () -> t.night(1));
	}
}
