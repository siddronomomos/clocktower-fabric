package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Caveats;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import dev.clocktower.core.ability.AbilityResult.Part;
import dev.clocktower.server.ServerData;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The characters of Sects &amp; Violets, with the behaviours the mod gives them: what each learns, suggests and holds up. */
class SectsAndVioletsTest {
	private static List<String> texts(AbilityResult result) {
		return result.suggestions().stream().map(Suggestion::text).toList();
	}

	private static List<String> waiting(Table t) {
		return t.runner().pendingSuggestions().stream().map(Suggestion::text).toList();
	}

	// ------------------------------------------------------------ Mathematician, Juggler

	@Test
	void theMathematicianLearnsTheTallyOfTheirTokensAndDawnClearsIt() {
		Table t = Table.of("mathematician", "witch", "dreamer", "vortox", "oracle").start();
		assertEquals(List.of(Part.number(0)), t.runner().previewNight(1).orElseThrow().answer());
		t.game().placeReminder("mathematician", "Abnormal", 3, TokenEffect.NONE);
		t.game().placeReminder("mathematician", "Abnormal", 5, TokenEffect.NONE);
		t.game().placeReminder("", "Abnormal", 2, TokenEffect.NONE); // a note of the Storyteller's own isn't one of theirs
		assertEquals(List.of(Part.number(2)), t.runner().previewNight(1).orElseThrow().answer());
		assertEquals("2 \"Abnormal\" tokens in the grimoire.", t.night(1).suggestedInfo(), "what the mod counted, not what it judged");
		assertEquals(List.of(), waiting(t), "working it out changes nothing");

		t.next();
		assertEquals(List.of("It's dawn: remove the Mathematician's \"Abnormal\" tokens"), waiting(t));
		t.applyAll();
		assertEquals(1, t.game().reminders().size(), "the Storyteller's own note stays");
	}

	@Test
	void theJugglerLearnsTheirCorrectGuessesOnTheSecondNightOnly() {
		Table t = Table.of("juggler", "witch", "dreamer", "vortox", "oracle").start();
		assertEquals(new AbilityRunner.Wake(false, "not tonight"), t.runner().wakeTonight(1));
		t.next();
		t.game().placeReminder("juggler", "Correct", 1, TokenEffect.NONE);
		t.game().placeReminder("juggler", "Correct", 1, TokenEffect.NONE);
		t.next();
		assertTrue(t.runner().wakeTonight(1).wakes());
		assertEquals(List.of(Part.number(2)), t.runner().previewNight(1).orElseThrow().answer());
		t.next();
		assertEquals(List.of("It's dawn: remove the Juggler's \"Correct\" tokens"), waiting(t));
		t.applyAll();
		t.next();
		assertFalse(t.runner().wakeTonight(1).wakes(), "that was their night");
	}

	// ------------------------------------------------------------ Flowergirl

	/** (Lil' Monsta has a new babysitter by the time she wakes.) */
	@Test
	void theFlowergirlLearnsWhetherWhoeverWasTheDemonThenVoted() {
		for (boolean voted : new boolean[] {true, false}) {
			Table t = Table.amongAll("flowergirl", "witch", "dreamer", "cerenovus", "oracle", "sage", "clockmaker");
			t.game().setNobodys(List.of(Table.role("lilmonsta")));
			t.start();
			t.put("lilmonsta", "Is The Demon", 2);
			t.next();
			t.game().nominate(3, 5);
			t.game().setHand(voted ? 2 : 4, true);
			t.game().closeVote();
			t.next();
			t.put("lilmonsta", "Is The Demon", 4);
			assertEquals(voted ? "Yes: the Demon voted today (P2)." : "No: the Demon didn't vote today.", t.night(1).suggestedInfo());
		}
	}

	/** Hands for an exile are no votes, and calling for one is no nomination; and in a vote that is cancelled nobody has voted. */
	@Test
	void neitherAnExileNorACancelledVoteIsToldOfAtNight() {
		Table t = Table.amongAll("flowergirl", "witch", "towncrier", "cerenovus", "oracle", "sage", "vortox");
		t.game().addTraveller("uuid-8", "P8", Table.role("thief"), Team.GOOD);
		t.start().next();
		t.game().callForExile(2, 8);
		t.game().setHand(7, true);
		t.game().closeVote();
		t.game().nominate(1, 5);
		t.game().setHand(7, true);
		t.game().cancelVote();
		t.next();
		assertEquals("No: the Demon didn't vote today.", t.night(1).suggestedInfo());
		assertEquals("No: no Minion nominated today.", t.night(3).suggestedInfo());
	}

	// ------------------------------------------------------------ Witch

	@Test
	void theWitchsCursedPlayerDiesIfTheyNominate() {
		Table t = Table.of("clockmaker", "witch", "dreamer", "vortox", "oracle", "sage").start();
		assertEquals(List.of("Place \"Cursed\" on P3 (until dusk)"), texts(t.nightApplied(2, 3)));
		t.next();
		t.game().nominate(5, 1);
		assertEquals(List.of(), waiting(t), "not cursed");
		t.game().closeVote();
		t.game().nominate(3, 5);
		assertEquals(List.of("Kill P3 (Cursed)"), waiting(t));
		assertTrue(t.game().currentVote().isPresent(), "the nomination stands: the vote goes on");
		t.applyAll();
		assertFalse(t.seat(3).isAlive());
	}

	@Test
	void theWitchHasNoAbilityOnceThreePlayersLive() {
		Table t = Table.of("clockmaker", "witch", "dreamer", "vortox", "oracle").start();
		t.nightApplied(2, 3);
		t.next();
		t.game().kill(1, DeathCause.DAY_KILL);
		t.game().kill(5, DeathCause.DAY_KILL);
		t.game().nominate(3, 2);
		assertEquals(List.of(), waiting(t), "three alive: the curse does nothing");
		t.game().closeVote();
		t.next();
		assertEquals(new AbilityRunner.Wake(false, "not tonight"), t.runner().wakeTonight(2));
	}

	@Test
	void aDeadWitchsCurseKillsNobody() {
		Table t = Table.of("clockmaker", "witch", "dreamer", "vortox", "oracle", "sage").start();
		t.nightApplied(2, 3);
		t.next();
		t.game().kill(2, DeathCause.DAY_KILL);
		t.game().nominate(3, 5);
		assertEquals(List.of(), waiting(t));
	}

	// ------------------------------------------------------------ Sweetheart, Klutz, Barber

	@Test
	void whenTheSweetheartDiesThePlayerTheStorytellerPicksIsDrunkFromThenOn() {
		Table t = Table.of("sweetheart", "witch", "dreamer", "vortox", "oracle").toNightTwo();
		assertEquals(new AbilityRunner.Wake(false, "not tonight"), t.runner().wakeTonight(1), "alive, she has no step of the night");
		t.game().kill(1, DeathCause.NIGHT_KILL);
		assertTrue(t.runner().wakeTonight(1).wakes(), "killed tonight: seen to tonight");
		AbilityPrompt prompt = t.runner().nightPrompt(1).orElseThrow();
		assertTrue(prompt.byStoryteller(), "the Storyteller's own choice: nobody is asked");
		assertEquals(List.of("Place \"Drunk\" on P3"), texts(t.nightApplied(1, 3)), "with no end");
		assertTrue(t.game().abilityIsBroken(3));
		t.next().next();
		assertEquals(List.of(), waiting(t), "nothing takes it off at dusk");
		assertEquals(new AbilityRunner.Wake(false, "dead"), t.runner().wakeTonight(1));
	}

	@Test
	void aSweetheartWhoDiedByDayIsSeenToThatNightAndWaitsUntilSheIs() {
		Table t = Table.of("sweetheart", "witch", "dreamer", "vortox", "oracle", "sage").start().next();
		t.game().execute(1, true);
		t.next();
		assertTrue(t.runner().wakeTonight(1).wakes());
		t.next().next();
		assertTrue(t.runner().wakeTonight(1).wakes(), "not done yet: it still waits");
	}

	@Test
	void theDeadKlutzWhoChoosesAnEvilPlayerLosesTheGame() {
		Table t = Table.of("klutz", "witch", "dreamer", "vortox", "oracle").start().next();
		assertTrue(t.runner().dayPrompt(1).isEmpty(), "not while they live");
		t.game().execute(1, true);
		AbilityResult chosen = t.day(1, 2);
		assertEquals(List.of("evil wins: The Klutz chose an evil player."), texts(chosen));
		assertTrue(t.runner().dayPrompt(1).isEmpty(), "once");

		Table good = Table.of("klutz", "witch", "dreamer", "vortox", "oracle").start().next();
		good.game().execute(1, true);
		AbilityResult nothing = good.day(1, 3);
		assertEquals(List.of(), texts(nothing));
		assertEquals("Klutz (P1): P3 is good; nothing would happen.", nothing.storytellerNote());
	}

	@Test
	void theTwoTheDemonChoosesForTheBarberSwapCharactersAndAreThenTold() {
		Table t = Table.of("barber", "witch", "dreamer", "vortox", "oracle").start().next();
		t.game().execute(1, true);
		t.next();
		assertTrue(t.runner().wakeTonight(1).wakes(), "died today: tonight");
		AbilityPrompt prompt = t.runner().nightPrompt(1).orElseThrow();
		assertEquals(2, prompt.maxTargets());
		assertTrue(prompt.byStoryteller(), "the Demon is asked, not the Barber: the Storyteller enters it");
		GameRuleException one = assertThrows(GameRuleException.class, () -> t.night(1, 3));
		assertEquals("Barber (P1): two players swap, or none.", one.getMessage());

		assertEquals(List.of("P3 becomes the Oracle", "P5 becomes the Dreamer"), texts(t.night(1, 3, 5)));
		t.applyAll();
		assertEquals("oracle", t.seat(3).trueRole().id());
		assertEquals("dreamer", t.seat(5).trueRole().id());
		assertEquals("dreamer", t.seat(3).shownRole().id(), "they haven't been told");
		assertEquals(List.of("Tell P3 who they are", "Tell P5 who they are"), waiting(t), "which is the next thing to apply");
		t.applyAll();
		assertEquals("oracle", t.seat(3).shownRole().id());
		assertEquals("You are: Good, Oracle", t.seat(3).inbox().getLast().text());

		t.next().next();
		assertEquals(new AbilityRunner.Wake(false, "dead"), t.runner().wakeTonight(1), "that night alone");
	}

	/** A Philosopher hands on who they truly are; a Drunk, whom nobody can tell that they are one, the character they hold. */
	@Test
	void whatAPhilosopherOrADrunkHandsOnToWhoeverTheySwapWith() {
		for (List<String> who : List.of(List.of("philosopher", "Philosopher"), List.of("drunk", "Dreamer"))) {
			Table t = Table.amongAll("barber", "witch", "dreamer", "vortox", "oracle").start().next();
			t.put(who.getFirst(), "Is The " + (who.getFirst().equals("drunk") ? "Drunk" : "Philosopher"), 3);
			t.game().execute(1, true);
			t.next();
			assertEquals(List.of("P3 becomes the Oracle", "P5 becomes the " + who.getLast()), texts(t.night(1, 3, 5)));
		}
	}

	// ------------------------------------------------------------ Philosopher, Cerenovus, Pit-Hag

	@Test
	void thePhilosopherBecomesTheGoodCharacterTheyChooseAndWhoeverHadItIsDrunk() {
		Table t = Table.of("philosopher", "witch", "dreamer", "vortox", "oracle").start();
		AbilityPrompt prompt = t.runner().nightPrompt(1).orElseThrow();
		assertEquals(0, prompt.maxTargets());
		assertEquals(1, prompt.characters());
		GameRuleException evil = assertThrows(GameRuleException.class,
			() -> t.runner().resolveNight(1, List.of(), List.of(Table.role("witch")), false));
		assertEquals("Philosopher (P1) chooses a good character; the Witch isn't one.", evil.getMessage());
		assertTrue(t.runner().nightPrompt(1).isPresent(), "and that didn't spend it");

		AbilityResult becomes = t.runner().resolveNight(1, List.of(), List.of(Table.role("dreamer")), false);
		assertEquals(List.of("P1 (Philosopher) becomes the Dreamer", "Place \"Is The Philosopher\" on P1", "Place \"Drunk\" on P3"), texts(becomes));
		t.applyAll();
		assertEquals("dreamer", t.seat(1).trueRole().id());
		assertTrue(t.game().abilityIsBroken(3), "the Dreamer who was in play");
		assertEquals(List.of("Tell P1 who they are"), waiting(t));
		t.applyAll();
		t.next().next();
		assertEquals(1, t.runner().nightPrompt(1).orElseThrow().maxTargets(), "and wakes as a Dreamer from then on");
	}

	@Test
	void whoeverBecomesSomeoneElseInTheNightHasYetToActAsThem() {
		Table t = Table.of("philosopher", "witch", "dreamer", "vortox", "oracle").start();
		t.runner().resolveNight(1, List.of(), List.of(Table.role("clockmaker")), false);
		t.applyAll().applyAll(); // and told who they are
		assertEquals("clockmaker", t.seat(1).shownRole().id());
		assertEquals(List.of(), t.runner().wakeWarnings(1));
		assertTrue(t.runner().previewNight(1).orElseThrow().hasInfo(), "their answer can be worked out ahead");
		assertTrue(t.runner().actedTonight(1), "they did wake tonight");
	}

	@Test
	void whatThePhilosophersChoiceSuggestedStillWaitsWhenTheyActAsWhoTheyBecame() {
		Table t = Table.of("philosopher", "witch", "dreamer", "vortox", "oracle").start();
		AbilityResult becomes = t.runner().resolveNight(1, List.of(), List.of(Table.role("dreamer")), false);
		t.runner().apply(becomes.suggestions().getFirst().id());
		t.runner().apply(t.runner().pendingSuggestions().getLast().id()); // told who they are
		t.runner().resolveNight(1, List.of(4), true);
		assertEquals(List.of("Place \"Is The Philosopher\" on P1", "Place \"Drunk\" on P3"), waiting(t),
			"the Dreamer's choice doesn't take the place of the Philosopher's");
	}

	@Test
	void theCerenovussPlayerIsMarkedAndShownWhoChoseThemAndWhatToBe() {
		Table t = Table.of("clockmaker", "cerenovus", "dreamer", "vortox", "oracle").start();
		AbilityResult mad = t.runner().resolveNight(2, List.of(3), List.of(Table.role("oracle")), false);
		assertEquals(List.of("Place \"Mad\" on P3 (until dusk)", "Show P3: This character selected you, Cerenovus, Oracle"), texts(mad));
		t.applyAll();
		assertEquals("This character selected you: Cerenovus, Oracle", t.seat(3).inbox().getLast().text());
		assertEquals("Mad", t.game().remindersOn(3).getFirst().label());

		t.next().next();
		GameRuleException evil = assertThrows(GameRuleException.class,
			() -> t.runner().resolveNight(2, List.of(3), List.of(Table.role("vortox")), false));
		assertEquals("Cerenovus (P2) chooses a good character; the Vortox isn't one.", evil.getMessage());
	}

	/** There can always be one more Village Idiot, their jinx says; Lil' Monsta is in play though no player has it. */
	@Test
	void thePitHagMakesOneMoreVillageIdiotButNoSecondLilMonsta() {
		Table t = Table.of("villageidiot", "pithag", "dreamer", "monk", "oracle");
		t.game().setNobodys(List.of(Table.role("lilmonsta")));
		t.toNightTwo();
		assertEquals(List.of("P3 becomes the Village Idiot"),
			texts(t.runner().resolveNight(2, List.of(3), List.of(Table.role("villageidiot")), false)));
		t.next().next();
		AbilityResult inPlay = t.runner().resolveNight(2, List.of(3), List.of(Table.role("lilmonsta")), false);
		assertEquals(List.of(), texts(inPlay));
		assertEquals("Pit-Hag (P2): The Lil' Monsta is in play; nothing would happen.", inPlay.storytellerNote());
	}

	/** Whoever is made someone else is that from now on, whatever a token beside them said they really were. */
	@Test
	void whoeverThePitHagMakesSomeoneElseIsNoLongerTheDrunk() {
		Table t = Table.amongAll("clockmaker", "pithag", "dreamer", "vortox", "oracle").toNightTwo();
		t.put("drunk", "Is the Drunk", 3);
		t.put("philosopher", "Is The Philosopher", 3);
		t.put("poisoner", "Poisoned", 1);
		assertEquals("drunk", t.game().characterOf(t.seat(3)).id());
		t.runner().resolveNight(2, List.of(3), List.of(Table.role("sage")), false);
		t.game().drainOutbox();
		t.applyAll();
		assertEquals("sage", t.game().characterOf(t.seat(3)).id());
		assertFalse(t.game().abilityIsBroken(3));
		assertEquals(List.of("Poisoned"), t.game().reminders().stream().map(token -> token.label()).toList(), "no other token goes");
		List<String> said = t.game().drainOutbox().stream().map(message -> message.text()).toList();
		assertTrue(said.contains("The \"Is the Drunk\" token beside them is gone.") && said.contains("The \"Is The Philosopher\" token beside them is gone."),
			said::toString);
	}

	/** The Philosopher's own token says who they really are, and stays through their change. */
	@Test
	void thePhilosophersOwnTokenStaysWhicheverIsAppliedFirst() {
		for (boolean tokenFirst : new boolean[] {true, false}) {
			Table t = Table.amongAll("philosopher", "witch", "clockmaker", "vortox", "oracle").start();
			List<Suggestion> becomes = t.runner().resolveNight(1, List.of(), List.of(Table.role("dreamer")), false).suggestions();
			t.runner().apply(becomes.get(tokenFirst ? 1 : 0).id());
			t.runner().apply(becomes.get(tokenFirst ? 0 : 1).id());
			assertEquals("dreamer", t.seat(1).trueRole().id());
			assertEquals("philosopher", t.game().characterOf(t.seat(1)).id(), "with the token " + (tokenFirst ? "first" : "last"));
		}
	}

	@Test
	void thePitHagsPlayerBecomesACharacterThatIsntInPlay() {
		Table t = Table.of("clockmaker", "pithag", "dreamer", "vortox", "oracle").toNightTwo();
		AbilityResult inPlay = t.runner().resolveNight(2, List.of(3), List.of(Table.role("oracle")), false);
		assertEquals(List.of(), texts(inPlay));
		assertEquals("Pit-Hag (P2): The Oracle is in play; nothing would happen.", inPlay.storytellerNote());

		t.next().next();
		AbilityResult made = t.runner().resolveNight(2, List.of(3), List.of(Table.role("fanggu")), false);
		assertEquals(List.of("P3 becomes the Fang Gu"), texts(made));
		assertTrue(made.storytellerNote().endsWith("A Demon is made: who dies tonight is yours to choose."), made.storytellerNote());
		t.applyAll();
		assertEquals("fanggu", t.seat(3).trueRole().id());
		assertEquals(Team.GOOD, t.seat(3).team(), "their alignment is as it was");
		assertEquals(List.of("Tell P3 who they are"), waiting(t));
	}

	// ------------------------------------------------------------ Evil Twin

	@Test
	void theTwinsAreShownEachOtherOnTheFirstNight() {
		Table t = Table.of("clockmaker", "eviltwin", "dreamer", "vortox", "oracle").start();
		AbilityPrompt prompt = t.runner().nightPrompt(2).orElseThrow();
		assertTrue(prompt.byStoryteller(), "who the twin is: the Storyteller's choice");
		assertEquals(List.of("Place \"Twin\" on P3", "Show P2: This player is, P3, Dreamer", "Show P3: This player is, P2, Evil Twin"),
			texts(t.night(2, 3)));
		t.applyAll();
		assertEquals("This player is: P3, Dreamer", t.seat(2).inbox().getLast().text());
		assertEquals("This player is: P2, Evil Twin", t.seat(3).inbox().getLast().text());
		t.next().next();
		assertFalse(t.runner().wakeTonight(2).wakes(), "the first night only");
	}

	@Test
	void aTwinWhoHasLeftIsLeftOutOfWhatTheOtherIsShown() {
		Table t = Table.of("clockmaker", "eviltwin", "dreamer", "vortox", "oracle");
		t.game().useScript(ServerData.builtInOnly().script("snv").orElseThrow());
		t.start().game().addTraveller("uuid-6", "P6", Table.role("barista"), Team.GOOD);
		Suggestion toTheEvilTwin = t.night(2, 6).suggestions().get(1);
		assertEquals("Show P2: This player is, P6, Barista", toTheEvilTwin.text());
		t.game().travellerLeaves(6);
		t.runner().apply(toTheEvilTwin.id());
		assertEquals("This player is: Barista", t.seat(2).inbox().getLast().text());
	}

	@Test
	void goodCantWinWhileBothTwinsLive() {
		Table t = Table.of("clockmaker", "eviltwin", "dreamer", "vortox", "oracle", "sage").start();
		t.nightApplied(2, 3);
		t.next();
		t.game().drainOutbox();
		t.game().execute(4, true);
		assertTrue(t.game().pendingWin().isEmpty(), "the Demon is dead, and yet");
		assertTrue(t.game().drainOutbox().stream().anyMatch(m -> m.audience().equals(Audience.storyteller())
			&& m.text().equals("Evil Twin (P2): good can't win while both twins live.")), "the Storyteller is told why");
		t.next().next();
		t.game().execute(2, true);
		assertEquals(Team.GOOD, t.game().pendingWin().orElseThrow().winner(), "with the Evil Twin dead, the Demon's death counts");
	}

	@Test
	void aZombuulExecutedForGoodIsADemonsDeathToTheEvilTwin() {
		Table t = Table.of("clockmaker", "eviltwin", "dreamer", "zombuul", "oracle", "sage").start();
		t.nightApplied(2, 3);
		t.next();
		t.game().execute(4, true);
		t.applyAll(); // the Zombuul lives on, dead to everyone's eyes
		t.next().next();
		t.game().drainOutbox();
		t.game().execute(4, true);
		assertTrue(t.game().pendingWin().isEmpty(), "the Demon is dead, and yet");
		assertTrue(t.game().drainOutbox().stream().anyMatch(m -> m.audience().equals(Audience.storyteller())
			&& m.text().equals("Evil Twin (P2): good can't win while both twins live.")), "the Storyteller is told why, as at any Demon's death");
	}

	@Test
	void theTwinsSayNothingOfADemonsDeathWhileAnotherOnlyLooksDead() {
		Table t = Table.of("clockmaker", "eviltwin", "dreamer", "vortox", "zombuul", "sage").start();
		t.nightApplied(2, 3);
		t.next();
		t.game().execute(5, true);
		t.applyAll(); // the Zombuul lives on, dead to everyone's eyes
		t.next().next();
		t.game().drainOutbox();
		t.game().execute(4, true);
		assertTrue(t.game().pendingWin().isEmpty(), "a Demon is alive");
		assertTrue(t.game().drainOutbox().stream().noneMatch(m -> m.text().endsWith("good can't win while both twins live.")),
			"the twins are not why good hasn't won");
	}

	@Test
	void theGoodTwinsExecutionWinsTheGameForEvil() {
		Table t = Table.of("clockmaker", "eviltwin", "dreamer", "vortox", "oracle", "sage").start();
		t.nightApplied(2, 3);
		t.next();
		t.game().execute(3, true);
		assertEquals("evil wins: The Evil Twin's twin was executed.", waiting(t).getFirst());

		Table poisoned = Table.of("clockmaker", "eviltwin", "dreamer", "vortox", "oracle", "sage").start();
		poisoned.nightApplied(2, 3);
		poisoned.next();
		poisoned.game().placeReminder("", "Poisoned", 2, TokenEffect.POISONED);
		poisoned.game().execute(3, true);
		assertEquals(List.of(), waiting(poisoned), "a poisoned Evil Twin has no ability");
	}

	// ------------------------------------------------------------ No Dashii

	/** The No Dashii in seat 4: the Dreamer (P3) is the nearest Townsfolk one way, and the other way the Mutant is passed by for the Oracle (P6). */
	private static Table aroundTheNoDashii() {
		return Table.of("clockmaker", "witch", "dreamer", "nodashii", "mutant", "oracle").start();
	}

	@Test
	void theNoDashiisTownsfolkNeighboursArePoisonedFromTheStartForAsLongAsItLives() {
		Table t = aroundTheNoDashii();
		assertEquals(List.of("Place \"Poisoned\" on P3", "Place \"Poisoned\" on P6"), waiting(t), "the nearest Townsfolk each way");
		t.applyAll();
		assertTrue(t.game().abilityIsBroken(3));
		assertTrue(t.game().abilityIsBroken(6));
		assertFalse(t.game().abilityIsBroken(1));
		assertEquals(List.of("Poisoned (No Dashii)"), Caveats.ownState(t.game(), t.seat(3)));
		t.next().next();
		assertEquals(List.of(), waiting(t), "not just until dusk");
		assertEquals(List.of("Kill P3"), texts(t.nightApplied(4, 3)), "its kill poisons nobody");
		t.next();
		assertEquals(List.of(), waiting(t), "dead, P3 is still its Townsfolk neighbour");
		t.game().execute(4, true);
		assertEquals(List.of("The No Dashii died, so their poison ends: remove \"Poisoned\" on P3, \"Poisoned\" on P6"), waiting(t));
	}

	@Test
	void whenItsNeighboursChangeTheNoDashiisPoisonIsSuggestedWhereItGoesNow() {
		Table t = aroundTheNoDashii();
		t.applyAll();
		t.next();
		t.game().changeCharacter(6, Table.role("sweetheart"), false);
		t.next().next();
		assertEquals(List.of("Remove \"Poisoned\" from P6", "Place \"Poisoned\" on P1"), waiting(t),
			"the Oracle is an Outsider now: the Clockmaker is the nearest Townsfolk that way");
		t.applyAll();
		t.next().next();
		assertEquals(List.of(), waiting(t), "suggested once, not every day");
	}

	@Test
	void aDrunkNoDashiiPoisonsNobodyUntilItIsSoberAgain() {
		Table t = aroundTheNoDashii();
		t.applyAll();
		t.next().next();
		ReminderToken drunk = t.game().placeReminder("sweetheart", "Drunk", 4, TokenEffect.DRUNK);
		t.next();
		assertEquals(List.of("Remove \"Poisoned\" from P3", "Remove \"Poisoned\" from P6"), waiting(t));
		t.applyAll();
		t.game().removeReminder(drunk.id());
		t.next().next();
		assertEquals(List.of("Place \"Poisoned\" on P3", "Place \"Poisoned\" on P6"), waiting(t));
	}
}
