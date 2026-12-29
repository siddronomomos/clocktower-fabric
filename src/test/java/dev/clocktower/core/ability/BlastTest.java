package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameListener;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Message;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PhaseChange;
import dev.clocktower.core.RuleWarning;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** A Boomdandy's blast: everyone but three dies at once. */
class BlastTest {
	private static Table table(String... others) {
		return Table.amongAll(others).start().next();
	}

	/** The Boomdandy in seat 5, and a Traveller in seat 8. */
	private static Table withATraveller() {
		Table t = Table.amongAll("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
		t.game().addTraveller("uuid-8", "P8", Table.role("thief"), Team.GOOD);
		return t.start().next();
	}

	private static List<Integer> alive(Game game) {
		return game.seats().stream().filter(Seat::isAlive).map(Seat::id).toList();
	}

	private static List<String> said(Game game) {
		return game.drainOutbox().stream().filter(message -> message.audience().kind() == Audience.Kind.EVERYONE).map(Message::text).toList();
	}

	private static Suggestion explode(Table t) {
		return t.runner().pendingSuggestions().stream().filter(s -> s.effect() instanceof Suggestion.Explode).findFirst().orElseThrow();
	}

	private static List<String> pending(Table t) {
		return t.runner().pendingSuggestions().stream().map(Suggestion::text).toList();
	}

	/** At dusk or by the Storyteller's own hand, whether or not they die of it; the day goes on until it is dealt with. */
	@Test
	void executedTheyExplodeAndNightWaits() {
		for (boolean atDusk : new boolean[] {true, false}) {
			Table t = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
			Game game = t.game();
			if (atDusk) {
				game.markForExecution(5);
				assertFalse(((PhaseChange.Dusk) game.advancePhase()).nightFell());
				assertEquals(Phase.DAY, game.phase());
			} else {
				game.execute(5, false);
				assertTrue(game.seat(5).isAlive(), "spared, and they explode all the same");
			}
			game.townWatches(false);
			Suggestion.Explode explosion = (Suggestion.Explode) explode(t).effect();
			assertEquals(List.of(7), explosion.picked(), "the Demon is among those who live");
			assertTrue(t.runner().blastAndPointing().asksWhoLives(explosion));
			assertEquals(List.of("P5 hasn't exploded."), t.runner().blastAndPointing().duskWarnings());
			t.runner().apply(explode(t).id(), List.of(7, 1, 2), false);
			assertEquals(List.of(1, 2, 7), alive(game));
			assertEquals(List.of("Everyone points at who dies"), pending(t));
			assertEquals(List.of("Nobody has pointed yet."), t.runner().blastAndPointing().duskWarnings());
			game.advancePhase();
			assertEquals(Phase.NIGHT, game.phase(), "the second dusk: there is no execution left to wait for");
			assertEquals(List.of(), pending(t));
		}
	}

	@Test
	void whatIsUnusualIsWarnedOf() {
		Table t = Table.amongAll("chef", "empath", "sailor", "librarian", "boomdandy", "vizier", "imp", "monk").start().next();
		t.runner().pendingSuggestions().forEach(s -> t.runner().dismiss(s.id()));
		t.game().execute(5, true);
		t.game().townWatches(false);
		int id = explode(t).id();
		assertEquals(Map.of(3, "Sailor", 6, "Vizier"), t.runner().blastAndPointing().sparedFromABlast());
		assertEquals(List.of("4 would live, not 3.", "P6 wouldn't normally die: Vizier.", "P7 is the Demon, and would die."),
			assertThrows(RuleWarning.class, () -> t.runner().apply(id, List.of(1, 2, 3, 4), false)).warnings());
		assertEquals(7, alive(t.game()).size(), "nothing has happened");
		t.runner().apply(id, List.of(1, 2, 3, 4), true);
		assertEquals(List.of(1, 2, 3, 4), alive(t.game()));
	}

	/** Travellers are players too, but it is the others that decide the game: three of them live. */
	@Test
	void aTravellerWhoLivesIsNotOneOfTheThree() {
		Table t = withATraveller();
		t.game().execute(5, true);
		t.game().townWatches(false);
		assertEquals(List.of("2 would live, not 3."),
			assertThrows(RuleWarning.class, () -> t.runner().apply(explode(t).id(), List.of(1, 7, 8), false)).warnings());
		t.runner().apply(explode(t).id(), List.of(1, 2, 7, 8), false);
		assertEquals(List.of(1, 2, 7, 8), alive(t.game()));
	}

	@Test
	void aTravellerPickedToLiveMayHaveLeftByThen() {
		Table t = withATraveller();
		t.game().execute(5, true);
		t.game().townWatches(false);
		t.game().travellerLeaves(8);
		t.runner().apply(explode(t).id(), List.of(1, 2, 7, 8), false);
		assertEquals(List.of(1, 2, 7), alive(t.game()));
	}

	/** Spared by mistake, and then executed after all: they explode once, whether that is put right before it or after. */
	@Test
	void anExecutionPutRightIsOneExplosion() {
		Table t = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
		t.game().execute(5, false);
		t.game().execute(5, true, true);
		t.game().townWatches(false);
		assertEquals(List.of("P5 explodes"), pending(t));
		t.runner().apply(explode(t).id(), List.of(1, 2, 7), false);
		assertEquals(List.of("Everyone points at who dies"), pending(t));

		Table after = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
		after.game().execute(5, false);
		after.game().townWatches(false);
		after.runner().apply(explode(after).id(), List.of(1, 5, 7), false);
		after.game().townWatches(false);
		after.game().execute(5, true, true);
		assertEquals(List.of("Everyone points at who dies"), pending(after));
		assertFalse(after.game().seat(5).isAlive());
	}

	/** Spared, they explode again when they are executed on another day. */
	@Test
	void theyExplodeEachDayTheyAreExecuted() {
		Table t = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
		t.game().execute(5, false);
		t.game().townWatches(false);
		t.runner().apply(explode(t).id(), List.of(1, 2, 5, 7), true);
		t.game().townWatches(false);
		t.next().next();
		t.game().execute(5, true);
		assertEquals(List.of("P5 explodes"), pending(t));
	}

	/** All of it: here another explosion (an Alchemist with the same ability explodes too), and the pointing after the first. */
	@Test
	void whatIsStillToComeOfADayIsGoneByNight() {
		Table t = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "boomdandy", "imp", "monk");
		t.put("alchemist", "Is The Alchemist", 6);
		Game game = t.game();
		game.execute(5, false);
		game.execute(6, false, true);
		game.townWatches(false);
		t.runner().apply(explode(t).id(), List.of(1, 2, 3, 7), true);
		assertEquals(List.of("P6 hasn't exploded.", "Nobody has pointed yet."), t.runner().blastAndPointing().duskWarnings());
		t.next();
		assertEquals(Phase.NIGHT, game.phase());
		assertEquals(List.of(), pending(t));
		t.next();
		game.markForExecution(1);
		assertTrue(((PhaseChange.Dusk) game.advancePhase()).nightFell(), "nothing keeps the next day from ending");
	}

	/** To wait for somebody who is away, or by a wrong click on the end of the game: who dies is still to be decided. */
	@Test
	void aPointingCalledOffIsStillToCome() {
		Table t = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
		Game game = t.game();
		game.startPointing(Table.role("boomdandy"), Set.of());
		game.closePointing();
		assertEquals(List.of(), pending(t), "but not on a day without an explosion");
		game.execute(5, true);
		game.townWatches(false);
		t.runner().apply(explode(t).id(), List.of(1, 2, 7), false);
		Runnable wrongEnding = () -> {
			game.declareWinner(Team.EVIL, "");
			game.cancelEnding();
		};
		List<Runnable> waysToCallItOff = List.of(game::closePointing, wrongEnding, () -> {
			game.point(1, 2);
			game.freezePointing();
			wrongEnding.run();
		});
		for (Runnable callOff : waysToCallItOff) {
			game.startPointing(Table.role("boomdandy"), Set.of());
			assertEquals(List.of(), pending(t));
			callOff.run();
			assertEquals(List.of("Nobody has pointed yet."), t.runner().blastAndPointing().duskWarnings());
		}
		game.startPointing(Table.role("boomdandy"), Set.of());
		game.freezePointing();
		game.closePointing();
		assertEquals(List.of(), pending(t), "they were asked, and nobody pointed");
		game.startPointing(Table.role("boomdandy"), Set.of());
		game.closePointing();
		assertEquals(List.of(), pending(t), "asked once more by mistake: nothing is to come of that");
	}

	/** An Alchemist with the same ability explodes too: that they have pointed once today says nothing of the second time. */
	@Test
	void aPointingCalledOffAfterASecondExplosionIsStillToCome() {
		Table t = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "boomdandy", "imp", "monk");
		t.put("alchemist", "Is The Alchemist", 6);
		Game game = t.game();
		game.execute(5, true);
		game.townWatches(false);
		t.runner().apply(explode(t).id(), List.of(1, 2, 3, 6, 7), true);
		game.townWatches(false);
		game.startPointing(Table.role("boomdandy"), Set.of());
		game.freezePointing();
		game.closePointing();
		game.execute(6, true, true);
		game.townWatches(false);
		t.runner().apply(explode(t).id(), List.of(1, 2, 7), true);
		game.townWatches(false);
		game.startPointing(Table.role("boomdandy"), Set.of());
		game.closePointing();
		assertEquals(List.of("Nobody has pointed yet."), t.runner().blastAndPointing().duskWarnings());
	}

	@Test
	void notWhenTheirAbilityDoesntWorkOrTheyWereDeadAlready() {
		Table poisoned = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
		poisoned.put("poisoner", "Poisoned", 5);
		poisoned.game().execute(5, true);
		assertEquals(List.of(), pending(poisoned));
		Table preached = table("chef", "empath", "preacher", "librarian", "boomdandy", "monk", "imp");
		preached.put("preacher", "No Ability", 5);
		preached.game().markForExecution(5);
		preached.next();
		assertEquals(Phase.NIGHT, preached.game().phase(), "and night falls as on any day");
		Table dead = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
		dead.game().kill(5, DeathCause.DAY_KILL);
		dead.game().execute(5, true);
		assertEquals(List.of(), pending(dead));
	}

	/** A Pit-Hag made them the Boomdandy and nobody has told them: they explode all the same. */
	@Test
	void someoneWhoDoesntKnowItExplodesToo() {
		Table t = table("chef", "empath", "washerwoman", "librarian", "saint", "monk", "imp");
		t.game().changeCharacter(1, Table.role("boomdandy"), false);
		t.game().execute(1, true);
		assertEquals("P1 explodes", explode(t).text());
	}

	@Test
	void everyoneElseDiesAndTheTownIsToldOnceItHasSeenIt() {
		Game game = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp").game();
		game.execute(5, true);
		game.townWatches(true);
		assertEquals("Everyone is still watching how the execution ends.", assertThrows(GameRuleException.class, () -> game.blast(Set.of(2, 4, 7))).getMessage());
		game.townWatches(false);
		game.drainOutbox();
		assertEquals(List.of(1, 3, 6), game.blast(Set.of(2, 4, 7)).stream().map(Seat::id).toList());
		game.townWatches(true);
		assertEquals(List.of(2, 4, 7), alive(game));
		assertTrue(game.townView().seat(1).orElseThrow().alive());
		assertEquals(3, game.townView().votesNeeded(), "six are alive to them");
		assertEquals(List.of(), said(game));
		assertTrue(game.townWatches(false));
		assertFalse(game.townView().seat(1).orElseThrow().alive());
		assertEquals(List.of("An explosion! P1, P3 and P6 die."), said(game));
		assertTrue(game.pendingWin().isEmpty(), "three are alive, the Demon with them");
	}

	@Test
	void withThreeOrFewerLeftNobodyElseDies() {
		Table t = table("chef", "empath", "washerwoman", "boomdandy", "imp");
		Game game = t.game();
		game.kill(1, DeathCause.DAY_KILL);
		game.execute(4, true);
		game.townWatches(false);
		game.drainOutbox();
		assertFalse(t.runner().blastAndPointing().asksWhoLives((Suggestion.Explode) explode(t).effect()));
		t.runner().apply(explode(t).id());
		assertEquals(List.of("An explosion! Nobody else dies."), said(game));
		assertEquals(List.of(2, 3, 5), alive(game));
	}

	/** They die at once: whoever counts the living at the Demon's death counts everyone the blast took with it. */
	@Test
	void theDemonDiesFirstAndTheWinIsCheckedOnce() {
		Table t = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "scarletwoman", "monk", "imp");
		Game game = t.game();
		List<Integer> heard = new ArrayList<>();
		game.addListener(new GameListener() {
			@Override
			public void onDeath(Game of, Seat seat, DeathCause cause) {
				heard.add(seat.id());
				assertEquals(DeathCause.EXPLOSION, cause);
			}
		});
		game.execute(5, false);
		game.blast(Set.of(1, 2, 6));
		assertEquals(List.of(8, 3, 4, 5, 7), heard);
		assertTrue(t.runner().pendingSuggestions().stream().anyMatch(s -> s.effect() instanceof Suggestion.ChangeCharacter), "seven were alive");
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
	}

	/** With the Demon left out on purpose, and her too. */
	@Test
	void aScarletWomanWhoDiesInItTakesNobodysPlace() {
		Table t = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "scarletwoman", "monk", "imp");
		t.game().execute(5, true);
		t.game().townWatches(false);
		t.runner().apply(explode(t).id(), List.of(1, 2, 3), true);
		assertEquals(List.of("Everyone points at who dies"), pending(t));
	}

	/** Whichever of the two dies with the Demon, they don't keep good from winning. */
	@Test
	void nothingIsSaidOfATwinWhoDiesInIt() {
		for (Set<Integer> living : List.of(Set.of(1, 2, 3), Set.of(2, 3, 4))) {
			Table t = Table.amongAll("chef", "empath", "washerwoman", "eviltwin", "boomdandy", "monk", "imp").start();
			t.put("eviltwin", "Twin", 1);
			Game game = t.next().game();
			game.execute(5, true);
			game.blast(living);
			assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
			assertTrue(game.drainOutbox().stream().noneMatch(message -> message.text().contains("twins")));
		}
	}

	/** (Their token was suggested for the Boomdandy's own execution, and is still to be put down.) */
	@Test
	void aMinstrelWhoDiesInItMakesNobodyDrunk() {
		for (boolean lives : new boolean[] {true, false}) {
			Table t = table("minstrel", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
			t.game().execute(5, true);
			t.game().townWatches(false);
			t.runner().apply(explode(t).id(), lives ? List.of(1, 2, 7) : List.of(2, 3, 7), false);
			assertEquals(lives, pending(t).contains("Place \"Everyone Is Drunk\" on P1 (until dusk tomorrow)"));
			if (lives) {
				t.game().townWatches(false);
				t.game().startPointing(Table.role("boomdandy"), Set.of());
				t.game().point(2, 1);
				t.game().freezePointing();
				t.runner().apply(t.runner().blastAndPointing().outcome().orElseThrow().id());
				assertEquals(List.of(), pending(t), "nor do they once everyone has pointed at them");
			}
		}
	}

	/** With two of them in the game: abilities hear of the last one's death as that. */
	@Test
	void oneOfTwoDemonsIsTheLast() {
		Table t = Table.amongAll("chef", "empath", "washerwoman", "scarletwoman", "boomdandy", "imp", "monk", "vortox", "librarian").start().next();
		t.game().execute(5, true);
		t.game().townWatches(false);
		t.runner().apply(explode(t).id(), List.of(1, 2, 4), true);
		assertEquals(List.of("P4 (Scarlet Woman) becomes the Vortox", "Everyone points at who dies"), pending(t));
	}

	/** One who only looks dead is among the living, and dies for good. */
	@Test
	void aZombuulCanDieOfItForGood() {
		Game game = table("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "zombuul").game();
		game.kill(7, DeathCause.DAY_KILL);
		game.livesOn(7);
		game.execute(5, true);
		game.townWatches(false);
		game.drainOutbox();
		game.blast(Set.of(1, 2, 3));
		assertFalse(game.onlyLooksDead(game.seat(7)));
		assertEquals(List.of("An explosion! P4 and P6 die."), said(game), "nobody saw the seventh die");
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
	}

	/** The Demon dies, and with the Evil Twin and their twin alive good can't win: with two alive, evil does. */
	@Test
	void withTheTwoTwinsLeftEvilWins() {
		Table t = Table.amongAll("chef", "eviltwin", "imp", "monk", "saint");
		t.start();
		t.put("eviltwin", "Twin", 1);
		t.next();
		Game game = t.game();
		game.kill(4, DeathCause.DAY_KILL);
		game.kill(5, DeathCause.DAY_KILL);
		game.kill(3, DeathCause.DAY_KILL);
		assertEquals(Team.EVIL, game.pendingWin().orElseThrow().winner());
	}
}
