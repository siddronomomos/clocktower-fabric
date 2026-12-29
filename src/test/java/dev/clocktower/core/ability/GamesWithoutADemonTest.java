package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.NightOrder;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RuleWarning;
import dev.clocktower.server.ServerData;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A game in which no player is the Demon: with the Atheist there is none, and Lil' Monsta is nobody's. */
class GamesWithoutADemonTest {
	private static Table lilMonsta() {
		Table t = Table.amongAll("chef", "empath", "washerwoman", "librarian", "monk", "poisoner", "baron");
		t.game().setNightOrderSheet(ServerData.builtInOnly().nightOrder());
		t.game().setNobodys(List.of(Table.role("lilmonsta")));
		return t;
	}

	private static String win(Table t) {
		return t.game().pendingWin().map(win -> win.winner() + ": " + win.reason()).orElse("");
	}

	private static ReminderToken babysits(Table t, int seat) {
		return t.put("lilmonsta", "Is The Demon", seat);
	}

	@Test
	void aGameWithNoDemonIsUnusualAndNotRefused() {
		Table t = Table.of("chef", "empath", "washerwoman", "librarian", "atheist");
		assertEquals(List.of("Expected 3 Townsfolk for 5 players, found 5. This is fine only if a character in play changes the setup.",
			"Expected 1 Minion for 5 players, found 0. This is fine only if a character in play changes the setup.",
			"Expected 1 Demon for 5 players, found 0. This is fine only if a character in play changes the setup."), t.game().startWarnings());
		t.start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		assertEquals("", win(t), "no Demon has died");
		t.game().kill(2, DeathCause.DAY_KILL);
		t.game().kill(3, DeathCause.DAY_KILL);
		assertEquals("EVIL: Only two players are left alive.", win(t));
	}

	/** (The Baron asks for two Outsiders: that is all that is unusual here.) */
	@Test
	void lilMonstaIsInPlayThoughNobodyHasIt() {
		Table t = lilMonsta();
		assertEquals(List.of("Expected 3 Townsfolk for 7 players, found 5. This is fine only if a character in play changes the setup.",
			"Expected 2 Outsiders for 7 players, found 0. This is fine only if a character in play changes the setup."), t.game().startWarnings(),
			"one Demon, and one Minion beside the one dealt in its place");
		assertTrue(t.game().charactersInPlay().contains("lilmonsta"));
		t.start();
		NightStep step = NightOrder.tonight(t.game()).stream().filter(line -> line.roleId().equals("lilmonsta")).findFirst().orElseThrow();
		assertEquals(-1, step.seatId());
		assertEquals("Lil' Monsta", step.label());
		assertFalse(step.reminder().isEmpty());
		assertEquals(List.of("Lil' Monsta"), t.game().evilInfo().skippedBy(), "evil isn't told of each other the usual way");
		t.next().next();
		assertTrue(NightOrder.tonight(t.game()).stream().anyMatch(line -> line.roleId().equals("lilmonsta")), "every night");
	}

	@Test
	void theBabysittersDeathIsTheDemons() {
		Table t = lilMonsta().start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		assertEquals("", win(t), "nobody has it yet");
		ReminderToken token = babysits(t, 6);
		assertTrue(t.game().demonAlive());
		t.game().kill(2, DeathCause.DAY_KILL);
		assertEquals("", win(t));
		t.game().moveReminder(token.id(), 7);
		t.game().kill(6, DeathCause.DAY_KILL);
		assertEquals("", win(t), "they only had it the night before");
		t.game().kill(7, DeathCause.DAY_KILL);
		assertEquals("GOOD: The Demon is dead.", win(t));
	}

	/** (By their official jinx the Scarlet Woman babysits from then on: the Storyteller puts the token beside her.) */
	@Test
	void withTheTokenBesideSomeoneAliveTheDemonIsNotDead() {
		Table t = lilMonsta().start().next();
		ReminderToken token = babysits(t, 6);
		t.game().execute(6, true);
		assertEquals("GOOD: The Demon is dead.", win(t));
		t.game().moveReminder(token.id(), 7);
		assertEquals("", win(t));
		assertEquals(Phase.NIGHT, t.next().game().phase(), "no win keeps the night from falling");
	}

	/** With no script, and nobody told that it is in the game: whoever has the token is the Demon, and is to be shown it. */
	@Test
	void lilMonstaCanBeRunByHand() {
		Table t = Table.amongAll("chef", "empath", "washerwoman", "poisoner", "monk").start();
		t.game().drainOutbox();
		babysits(t, 4);
		assertEquals(List.of(), t.game().drainOutbox(), "nothing went wrong");
		assertEquals(List.of("Show P4: You are: Lil' Monsta"), t.runner().pendingSuggestions().stream().map(Suggestion::text).toList());
		t.applyAll();
		assertEquals("You are: Lil' Monsta", t.seat(4).inbox().getLast().text());
	}

	/** Whoever babysits is the Demon to the others' abilities too. */
	@Test
	void theBabysitterIsTheDemonToAbilities() {
		Table t = Table.amongAll("fortuneteller", "slayer", "clockmaker", "sage", "poisoner", "mastermind", "monk");
		t.game().setNobodys(List.of(Table.role("lilmonsta")));
		t.start();
		assertEquals("No: neither P5 nor P7 is the Demon.", t.night(1, 5, 7).suggestedInfo());
		assertEquals("There is no Demon or no Minion in play, so the answer is 0.", t.night(3).suggestedInfo());
		babysits(t, 5);
		assertEquals("Yes (P5 is the Demon).", t.night(1, 5, 7).suggestedInfo());
		assertEquals("The Demon is 1 step from its nearest Minion.", t.night(3).suggestedInfo(), "not from the one who babysits");
		t.next();
		assertEquals("P7 is not the Demon; nothing would happen.", t.day(2, 7).storytellerNote().replaceFirst("^.*: ", ""));
		t.next();
		t.game().kill(4, DeathCause.NIGHT_KILL);
		assertTrue(t.night(4).suggestedInfo().endsWith("is the Demon (P5)."), "one of the Sage's two");
	}

	@Test
	void theSlayersShotKillsTheBabysitter() {
		Table t = Table.amongAll("chef", "slayer", "washerwoman", "librarian", "poisoner", "baron", "monk");
		t.game().setNobodys(List.of(Table.role("lilmonsta")));
		t.start().next();
		babysits(t, 5);
		assertEquals("P5 is the Demon and would die.", t.day(2, 5).storytellerNote().replaceFirst("^.*: ", ""));
		t.applyAll();
		assertEquals("GOOD: The Demon is dead.", win(t));
	}

	/** Executed as the Demon, the babysitter leaves the Mastermind their one more day. */
	@Test
	void theMastermindMayPlayOnAfterTheBabysittersExecution() {
		Table t = Table.amongAll("chef", "empath", "washerwoman", "librarian", "poisoner", "mastermind", "monk");
		t.game().setNobodys(List.of(Table.role("lilmonsta")));
		t.start().next();
		babysits(t, 5);
		t.game().execute(5, true);
		assertEquals(List.of("Play one more day (Mastermind)"), t.runner().pendingSuggestions().stream().map(Suggestion::text).toList());
	}

	/** With no Demon anywhere, who the Sage is shown is the Storyteller's to make up. */
	@Test
	void theSageIsToldNothingOfThereBeingNoDemon() {
		Table t = Table.of("chef", "sage", "washerwoman", "librarian", "atheist").toNightTwo();
		t.game().kill(2, DeathCause.NIGHT_KILL);
		AbilityResult result = t.night(2);
		assertNull(result.suggestedInfo());
		assertTrue(result.storytellerNote().contains("There is no Demon in play."), result.storytellerNote());
	}

	/** The Demon made into someone else: from then on none is alive, and the next death says so. */
	@Test
	void aGameThatHasLostItsDemonIsGoods() {
		Table t = Table.of("chef", "empath", "washerwoman", "pithag", "imp").start().next();
		t.game().changeCharacter(5, Table.role("monk"), false);
		assertEquals("", win(t));
		t.game().kill(1, DeathCause.DAY_KILL);
		assertEquals("GOOD: The Demon is dead.", win(t));
	}

	@Test
	void aDemonMadeInTheGameCanBeLostToo() {
		Table t = Table.of("chef", "empath", "washerwoman", "summoner", "monk", "mayor").start().next();
		t.game().kill(1, DeathCause.DAY_KILL);
		assertEquals("", win(t), "there has been none yet");
		t.game().changeCharacter(5, Table.role("imp"), false);
		t.game().changeCharacter(5, Table.role("chef"), false);
		t.game().kill(2, DeathCause.DAY_KILL);
		assertEquals("GOOD: The Demon is dead.", win(t));
	}

	@Test
	void onceAPlayerIsGivenItItIsTheirs() {
		Table t = lilMonsta();
		t.game().assignCharacter(7, Table.role("lilmonsta"));
		assertEquals(List.of(), t.game().nobodys());
		t = lilMonsta().start();
		assertEquals("lilmonsta", t.game().nobodys().getFirst().id());
		Table started = t;
		assertThrows(GameRuleException.class, () -> started.game().setNobodys(List.of()), "that is the setup's");
		t.game().changeCharacter(6, Table.role("lilmonsta"), false);
		assertEquals(List.of(), t.game().nobodys());
		assertTrue(NightOrder.tonight(t.game()).stream().noneMatch(line -> line.roleId().equals("lilmonsta")),
			"they wake as who they believe they are");
	}

	@Test
	void whoCanBeInAGameMoreThanOnceIsNoWarning() {
		Table idiots = Table.of("villageidiot", "villageidiot", "villageidiot", "poisoner", "imp");
		assertEquals(List.of(), idiots.game().startWarnings());
		Table chefs = Table.of("chef", "chef", "washerwoman", "poisoner", "imp");
		assertEquals(List.of("The character 'chef' is held by 2 players."), chefs.game().startWarnings());
		chefs.game().addFabled(Table.role("pope"));
		assertEquals(List.of(), chefs.game().startWarnings());
		// With the Pope, one of them may be a bluff as well.
		chefs.game().setDemonBluffs(List.of(Table.role("chef"), Table.role("monk"), Table.role("mayor")));
		assertEquals(3, chefs.game().demonBluffs().size());
	}

	/** Several may have it: that makes it no better a bluff. */
	@Test
	void aVillageIdiotInPlayIsAnUnusualBluff() {
		Table t = Table.of("villageidiot", "chef", "washerwoman", "poisoner", "imp");
		assertEquals(List.of("Village Idiot is in play."), assertThrows(RuleWarning.class,
			() -> t.game().setDemonBluffs(List.of(Table.role("villageidiot"), Table.role("monk"), Table.role("mayor")))).warnings());
	}

	/** The Drunk who thinks they are the Atheist changes nothing: there is a Demon, and one of each character. */
	@Test
	void onlyARealAtheistLetsAnyoneBeThereTwice() {
		Table t = Table.amongAll("atheist", "chef", "chef", "poisoner", "imp");
		assertFalse(t.game().startWarnings().contains("The character 'chef' is held by 2 players."));
		t.game().makeSecretly(1, Table.role("drunk"));
		assertTrue(t.game().startWarnings().contains("The character 'chef' is held by 2 players."));
	}

	/** Of two Drunks dealt, one may hold the very Atheist who makes two of them possible. */
	@Test
	void eachOfTheDrunksDealtKeepsATokenOfTheirOwn() {
		Table t = Table.amongAll("atheist", "chef", "empath", "washerwoman", "librarian");
		t.game().dealSecretly(Map.of(1, Table.role("drunk"), 2, Table.role("drunk")));
		assertEquals(2, t.game().reminders().size());
		assertTrue(t.game().isSecretlySomeoneElse(t.seat(1)) && t.game().isSecretlySomeoneElse(t.seat(2)));
	}

	// ------------------------------------------------------------ what is gone from the setup

	@Test
	void whatWasInAnEarlierSetupIsGoneWithIt() {
		Table t = lilMonsta();
		babysits(t, 6);
		t.game().dealSecretly(Map.of());
		assertEquals(List.of(), t.game().reminders(), "the last deal's Demon");
		t.game().removeAllSeats();
		assertEquals(List.of(), t.game().nobodys());
	}
}
