package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Deaths in the night: shown at dawn at each dead player's seat, by themselves or on the Storyteller's button. */
class NightDeathTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> commands = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@TempDir
	Path config;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), commands::add), config.resolve(Settings.FILE_NAME));
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return Optional.of(new Location("minecraft:overworld", 30, 64, 30));
			}
		}, null);
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), CHARACTERS[i - 1]);
		}
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		settings("{\"nightDeaths\":{\"style\":\"reaper\"}}");
		controller.start(host);
	}

	private void settings(String changes) {
		controller.handleAction(host, "{\"a\":\"settings\",\"changes\":" + changes + "}");
	}

	private void ticks(int n) {
		for (int i = 0; i < n; i++) {
			controller.tick();
		}
	}

	private List<String> matching(String text) {
		return commands.stream().filter(c -> c.contains(text)).toList();
	}

	@Test
	void whoeverDiedInTheNightIsShownAtTheirSeatAtDawnOneAfterAnother() {
		controller.kill(host, "Player2");
		controller.kill(host, "Player3"); // not Player4, the Demon: that would end the game
		commands.clear();
		controller.next(host); // dawn
		ticks(45);
		List<String> reapers = matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"");
		assertEquals(1, reapers.size(), "the first death starts after a pause");
		assertTrue(reapers.getFirst().contains("\"ct_night_2\""), "Player2's, at seat 2");
		ticks(Controller.NIGHT_DEATH_TICKS);
		assertEquals(2, matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"").size(), "then the next one");
		assertTrue(commands.contains("kill @e[tag=ct_night_2]"), "and the first one's props are gone");
		ticks(Controller.NIGHT_DEATH_TICKS);
		assertTrue(commands.contains("kill @e[tag=ct_night_3]"));
		assertTrue(chat.lastState(host.id()).get("nightDeathsShown").getAsBoolean());
		assertEquals("[\"Player2\",\"Player3\"]", chat.lastState(host.id()).get("nightDeaths").toString());
	}

	@Test
	void byButtonTheyWaitForTheStoryteller() {
		settings("{\"nightDeaths\":{\"automatic\":false}}");
		controller.kill(host, "Player3");
		controller.next(host);
		ticks(200);
		assertTrue(matching("ct_night").isEmpty(), "nothing at dawn");
		assertFalse(chat.lastState(host.id()).get("nightDeathsShown").getAsBoolean(), "the grimoire offers the button");
		controller.handleAction(host, "{\"a\":\"nightdeaths.show\"}");
		ticks(5);
		assertEquals(1, matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"").size());
		assertTrue(chat.lastState(host.id()).get("nightDeathsShown").getAsBoolean());
	}

	@Test
	void whenEveryoneIsAtHomeTheyWaitForTheTownSquare() {
		controller.handleAction(host, "{\"a\":\"place.home\",\"seat\":1}");
		controller.handleAction(host, "{\"a\":\"everyone.home\"}");
		controller.kill(host, "Player5");
		controller.next(host);
		ticks(200);
		assertTrue(matching("ct_night").isEmpty(), "nobody is there to see it");
		controller.handleAction(host, "{\"a\":\"everyone.square\"}");
		ticks(45);
		assertTrue(matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"").getFirst().contains("\"ct_night_5\""));
	}

	@Test
	void sentHomeDuringTheirOwnExecutionTheyFollowWhenItEnds() {
		// Dusk, then "Everyone home" at once: the executed player is still watching their execution as a spectator.
		String uuid = players.get(1).id().toString();
		controller.handleAction(host, "{\"a\":\"place.home\",\"seat\":2}");
		controller.next(host); // day
		controller.execute(host, "Player2", true, "pyre");
		ticks(20);
		commands.clear();
		controller.handleAction(host, "{\"a\":\"everyone.home\"}");
		assertTrue(matching(uuid).isEmpty(), "they are left watching");
		ticks(Shows.END + 5);
		int restored = commands.indexOf("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s");
		List<String> home = matching("run tp " + uuid + " ");
		assertEquals(1, home.size(), "then they go home, like everyone else");
		assertTrue(restored >= 0 && commands.indexOf(home.getFirst()) > restored, "with their game mode back first");
		assertTrue(matching("ride " + uuid + " mount").isEmpty(), "and aren't sat in the circle alone");
	}

	@Test
	void deathsByDayAreNotNightDeathsAndAQuietNightShowsNothing() {
		controller.next(host); // dawn: nobody died
		assertEquals("[]", chat.lastState(host.id()).get("nightDeaths").toString());
		controller.handleAction(host, "{\"a\":\"nightdeaths.show\"}");
		assertEquals("Nobody died last night.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		controller.kill(host, "Player1"); // by day
		controller.next(host); // night 2
		controller.next(host); // dawn 2
		ticks(200);
		assertTrue(matching("ct_night").isEmpty());
	}

	@Test
	void everyStyleTagsItsPropsAndClearsThemAway() {
		for (NightDeathStyle style : NightDeathStyle.values()) {
			settings("{\"nightDeaths\":{\"style\":\"" + style.id() + "\"}}");
			while (!chat.lastState(host.id()).get("phase").getAsString().contains("night")) {
				controller.next(host);
			}
			controller.kill(host, "Player2");
			commands.clear();
			controller.next(host); // dawn
			ticks(45 + Controller.NIGHT_DEATH_TICKS);
			// (Reviving the player for the next round plays its own show; only this death's props are looked at.)
			List<String> summons = matching("summon ").stream().filter(c -> !c.contains("\"ct_revive\"")).toList();
			assertFalse(summons.isEmpty(), style + " shows something");
			assertTrue(commands.contains("ride @e[tag=ct_night_2_body,limit=1] mount @e[type=minecraft:item_display,tag=ct_seat,tag=ct_s2,limit=1]"),
				style + ": their stand-in sits in their seat");
			for (String summon : summons) {
				assertTrue(summon.contains("\"ct_night_2\""), style + ": every prop is tagged for this death: " + summon);
				assertFalse(summon.matches(".*[{,]Name:.*") || summon.contains("Properties:"), summon);
			}
			assertTrue(commands.contains("kill @e[tag=ct_night_2]"), style + " clears away");
			controller.revive(host, "Player2");
		}
	}

	@Test
	void theSettingsKeepTheStyleAndRefuseUnknownOnes() {
		List<String> problems = new ArrayList<>();
		Settings s = Settings.parse("{\"nightDeaths\":{\"automatic\":false,\"style\":\"crows\"},\"clock\":{\"drawn\":false}}", problems);
		assertEquals(new Settings.NightDeaths(false, "crows"), s.nightDeaths());
		assertFalse(s.drawnClock());
		assertEquals(s, Settings.parse(s.toJson(), new ArrayList<>()));
		Settings bad = Settings.parse("{\"nightDeaths\":{\"style\":\"meteor\"}}", problems);
		assertEquals(NightDeathStyle.RANDOM, bad.nightDeaths().style());
		assertTrue(problems.getLast().contains("must be one of random, reaper, crows, ghost, candle"));
		assertTrue(Settings.defaults().nightDeaths().automatic());
		assertTrue(Settings.defaults().drawnClock());
	}
}
