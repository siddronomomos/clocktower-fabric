package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameListener;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Message;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** A blast: everyone but a few dies at once. */
class BlastTest {
	private static Table table(String... others) {
		return Table.amongAll(others).start().next();
	}

	private static List<Integer> alive(Game game) {
		return game.seats().stream().filter(Seat::isAlive).map(Seat::id).toList();
	}

	private static List<String> said(Game game) {
		return game.drainOutbox().stream().filter(message -> message.audience().kind() == Audience.Kind.EVERYONE).map(Message::text).toList();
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
