package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The sky over the people of a game: dark in the game's night, light in its day, and the world's own before and after. */
class SkyTest {
	private FakeMessenger chat;
	private Controller controller;
	private Actor host;
	private List<Actor> players;
	/** The world's own time of day. */
	private long worldTime = 1000;

	@BeforeEach
	void setUp() {
		FivePlayerGame game = FivePlayerGame.seated();
		chat = game.chat();
		controller = game.controller();
		host = game.host();
		players = game.players();
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return Optional.empty();
			}

			@Override
			public long worldTime() {
				return worldTime;
			}
		}, null);
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.tick();
	}

	private void ticks(int count) {
		for (int i = 0; i < count; i++) {
			controller.tick();
		}
	}

	/** Until the sun has come to rest. */
	private void sunTurns() {
		ticks(Sky.TURN + 1);
	}

	private double time(Actor person) {
		return chat.skies.get(person.id()).time();
	}

	/** The hour a person sees, whatever the day. */
	private int hour(Actor person) {
		return (int) (time(person) % Sky.DAY);
	}

	@Test
	void theSunGoesDownAsTheGameBeginsAndComesUpWithTheDay() {
		assertEquals(Optional.empty(), Optional.ofNullable(chat.skies.get(host.id())), "before the game the sky is the world's own");
		controller.start(host);
		ticks(1);
		assertEquals(1000, time(host), "it sets out from the world's own time");
		sunTurns();
		assertEquals(Sky.MIDNIGHT, hour(host));
		assertEquals(Sky.MIDNIGHT, hour(players.getFirst()));
		controller.next(host); // day 1
		ticks(NightDeath.DAWN_PAUSE + 1);
		assertEquals(0, hour(host), "the sun is up as the shows of the night's deaths begin");
		sunTurns();
		assertEquals(Sky.NOON, hour(host));
		double noon = time(host);
		controller.next(host); // night 2
		sunTurns();
		assertEquals(noon + Sky.DAY / 2.0, time(host), "a new night each time, so the moon changes");
	}

	@Test
	void theSunOnlyGoesForwardAndSaysHowFarItGoesInTheNextTick() {
		controller.start(host);
		ticks(1);
		for (int i = 0; i < Sky.TURN; i++) {
			FakeMessenger.Sun before = chat.skies.get(host.id());
			assertTrue(before.perTick() > 0, "tick " + i);
			ticks(1);
			assertEquals(before.time() + before.perTick(), time(host), 1e-6, "tick " + i);
		}
		assertEquals(0, chat.skies.get(host.id()).perTick(), "and there it stands still");
	}

	@Test
	void whenTheWorldsOwnMidnightHasOnlyJustPassedTheSunDoesNotGoRoundForIt() {
		worldTime = 5 * Sky.DAY + 19000;
		controller.tick();
		controller.start(host);
		sunTurns();
		assertEquals(5 * Sky.DAY + Sky.MIDNIGHT, time(host));
	}

	@Test
	void atDuskTheSunWaitsForTheEndOfTheExecutionBeingShown() {
		controller.start(host);
		controller.next(host); // day 1
		sunTurns();
		double noon = time(host);
		controller.handleAction(host, new Action.Mark(2));
		controller.next(host); // dusk, with the execution
		controller.tick();
		int watched = 0;
		while (chat.lastState(players.getFirst().id()).watching()) {
			assertEquals(noon, time(host), "the execution is watched in daylight");
			controller.tick();
			watched++;
		}
		assertTrue(watched > 100, "all of it: " + watched);
		sunTurns();
		assertEquals(noon + Sky.DAY / 2.0, time(host));
	}

	@Test
	void anEndingIsSeenInDaylightAndTakenBackItIsNightAgain() {
		controller.start(host);
		sunTurns();
		controller.handleAction(host, new Action.DeclareWinner("good", null));
		sunTurns();
		assertEquals(Sky.NOON, hour(players.getFirst()));
		controller.handleAction(host, new Action.CancelReveal());
		sunTurns();
		assertEquals(Sky.MIDNIGHT, hour(players.getFirst()));
	}

	@Test
	void aSkyThatStandsStillIsSentAgainOnceASecond() {
		controller.start(host);
		sunTurns();
		int sent = chat.skiesSent.get(host.id());
		ticks(10 * Sky.AGAIN);
		assertEquals(sent + 10, chat.skiesSent.get(host.id()));
	}

	@Test
	void whoeverStartsToWatchHasTheGamesSkyAtOnceAndWhoeverLeavesHasTheWorldsBack() {
		controller.start(host);
		sunTurns();
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		controller.watch(passerby);
		ticks(1);
		assertEquals(Sky.MIDNIGHT, hour(passerby));
		controller.watch(passerby);
		ticks(1);
		assertFalse(chat.skies.containsKey(passerby.id()));
		assertTrue(chat.skies.containsKey(host.id()));
	}

	@Test
	void closingTheGameGivesEveryoneTheWorldsSkyBack() {
		controller.start(host);
		sunTurns();
		controller.endGame(host);
		assertTrue(chat.skies.isEmpty(), chat.skies.toString());
		ticks(2);
		assertTrue(chat.skies.isEmpty(), "and nothing is sent after it");
	}
}
