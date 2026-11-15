package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.VoteClock;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The boss-bar timer, the setup count and the Storyteller's night row. */
class HudTest {
	private FakeMessenger chat;
	private Controller controller;
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@TempDir
	Path config;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), c -> { }), config.resolve(Settings.FILE_NAME));
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), CHARACTERS[i - 1]);
		}
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
	}

	private JsonObject hud(Actor who) {
		return chat.lastState(who.id()).getAsJsonObject("hud");
	}

	private void ticks(int n) {
		for (int i = 0; i < n; i++) {
			controller.tick();
		}
	}

	@Test
	void theBarShowsOnlyWhileATimerRuns() {
		assertNull(controller.timerBar(), "no timer at night");
		assertFalse(hud(host).get("timer").getAsBoolean());
		controller.next(host);
		controller.setDayTimer(host, 120);
		Controller.Bar bar = controller.timerBar();
		assertEquals("Discussion 2:00", bar.title());
		assertEquals("discussion", bar.kind());
		assertEquals(1f, bar.progress(), 0.001);
		assertTrue(hud(players.getFirst()).get("timer").getAsBoolean(), "the client knows to draw the count under it");
		ticks(60 * VoteClock.TICKS_PER_SECOND);
		assertEquals("Discussion 1:00", controller.timerBar().title());
		assertEquals(0.5f, controller.timerBar().progress(), 0.01);

		controller.setDayTimer(host, 0);
		assertNull(controller.timerBar(), "no time limit, no bar");
		assertFalse(hud(host).get("timer").getAsBoolean());
	}

	@Test
	void theStorytellerNamesTheTimerUntilThePartOfTheDayChanges() {
		controller.next(host);
		controller.setDayTimer(host, 90);
		controller.handleAction(host, "{\"a\":\"timer.name\",\"name\":\"Town meeting\"}");
		assertEquals("Town meeting 1:30", controller.timerBar().title());
		controller.handleAction(players.getFirst(), "{\"a\":\"timer.name\",\"name\":\"Mine\"}");
		assertEquals("Town meeting 1:30", controller.timerBar().title(), "only the Storyteller names it");
		controller.handleAction(host, "{\"a\":\"timer.name\",\"name\":\"\"}");
		assertEquals("Discussion 1:30", controller.timerBar().title());

		controller.handleAction(host, "{\"a\":\"timer.name\",\"name\":\"Town meeting\"}");
		controller.startNominations(host);
		controller.setDayTimer(host, 60);
		assertEquals("Nominations 1:00", controller.timerBar().title(), "a new part of the day has its usual name");
		assertEquals("nominations", controller.timerBar().kind());
	}

	@Test
	void theVotingClockShowsInTheBar() {
		controller.next(host);
		controller.nominate(host, "Player1", "Player2"); // opens nominations, with their usual timer
		controller.setDayTimer(host, 0);
		assertNull(controller.timerBar(), "a nomination alone isn't timed");
		controller.startClock(host);
		Controller.Bar bar = controller.timerBar();
		assertEquals("vote", bar.kind());
		assertTrue(bar.title().startsWith("Vote on Player2 in "), bar.title());
		ticks(3 * VoteClock.TICKS_PER_SECOND + 10); // past the countdown, before the hand has gone round
		assertTrue(controller.timerBar().title().startsWith("Vote on Player2: "), controller.timerBar().title());
	}

	@Test
	void everyoneSeesTheBaseSetupCount() {
		assertEquals(Distribution.forPlayerCount(5), controller.setupCount());
		assertEquals("[3,0,1,1]", hud(players.getFirst()).get("count").toString());
		assertEquals("[3,0,1,1]", hud(host).get("count").toString());
	}

	@Test
	void eachPersonTurnsTheirHudOffAndOn() {
		assertTrue(controller.hudViewers().contains(players.getFirst().id()));
		controller.handleAction(players.getFirst(), "{\"a\":\"hud.toggle\",\"part\":\"hud\"}");
		assertFalse(controller.hudViewers().contains(players.getFirst().id()), "no boss bar for them");
		assertFalse(hud(players.getFirst()).get("shown").getAsBoolean());
		assertTrue(controller.hudViewers().contains(players.get(1).id()), "only for them");
		controller.handleAction(players.getFirst(), "{\"a\":\"hud.toggle\",\"part\":\"hud\"}");
		assertTrue(hud(players.getFirst()).get("shown").getAsBoolean());

		controller.handleAction(host, "{\"a\":\"hud.toggle\",\"part\":\"night\"}");
		assertFalse(hud(host).get("night").getAsBoolean());
		controller.handleAction(host, "{\"a\":\"hud.toggle\",\"part\":\"clock\"}");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("There is no \"clock\" on the HUD"));
	}

	@Test
	void theStorytellerTicksOffTonightsStepsAndANewNightStartsAfresh() {
		JsonObject step = firstCharacterStep();
		String key = step.get("key").getAsString();
		assertFalse(step.get("done").getAsBoolean());
		controller.handleAction(host, "{\"a\":\"night.done\",\"key\":\"" + key + "\",\"done\":true}");
		assertTrue(stepWithKey(key).get("done").getAsBoolean());
		controller.handleAction(host, "{\"a\":\"night.done\",\"key\":\"" + key + "\",\"done\":false}");
		assertFalse(stepWithKey(key).get("done").getAsBoolean());

		int seat = step.get("seat").getAsInt();
		controller.handleAction(host, "{\"a\":\"tell\",\"seat\":" + seat + ",\"text\":\"You learn nothing.\"}");
		assertTrue(stepWithKey(key).get("done").getAsBoolean(), "telling them their information ticks their step off");

		controller.next(host); // day
		controller.next(host); // night 2
		JsonObject sheet = chat.lastState(host.id());
		for (var e : sheet.getAsJsonArray("nightSheet")) {
			assertFalse(e.getAsJsonObject().get("done").getAsBoolean(), "a new night starts with nothing done");
		}
	}

	private JsonObject firstCharacterStep() {
		for (var e : chat.lastState(host.id()).getAsJsonArray("nightSheet")) {
			if (e.getAsJsonObject().get("kind").getAsString().equals("character")) {
				return e.getAsJsonObject();
			}
		}
		throw new AssertionError("no character wakes tonight");
	}

	private JsonObject stepWithKey(String key) {
		for (var e : chat.lastState(host.id()).getAsJsonArray("nightSheet")) {
			if (e.getAsJsonObject().get("key").getAsString().equals(key)) {
				return e.getAsJsonObject();
			}
		}
		throw new AssertionError("no step " + key);
	}
}
