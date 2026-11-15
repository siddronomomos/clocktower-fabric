package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The night helper in the grimoire: the true answer and what may change it, who won't wake, and teleporting. */
class NightHelperTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> commands = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private Players.Location player2At;
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@TempDir
	Path config;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), commands::add), config.resolve(Settings.FILE_NAME));
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), CHARACTERS[i - 1]);
		}
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				if (id.equals(host.id())) {
					return Optional.of(new Location("minecraft:overworld", 40, 70, 40));
				}
				return id.equals(players.get(1).id()) ? Optional.ofNullable(player2At) : Optional.empty();
			}
		}, null);
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
	}

	private JsonObject state() {
		return chat.lastState(host.id());
	}

	@Test
	void theTrueAnswerIsWhatToSayUnlessSomethingMayChangeIt() {
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":1,\"targets\":[]}");
		JsonObject info = state().getAsJsonArray("pendingInfo").get(0).getAsJsonObject();
		assertEquals(0, info.getAsJsonArray("caveats").size(), "nothing bends it: the grimoire says \"You should say\"");

		controller.handleAction(host, "{\"a\":\"sendinfo\",\"seat\":1}");
		controller.addToken(host, "Player1", "Poisoned", "poisoned", "poisoner");
		controller.next(host);
		controller.next(host); // night 2
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":1,\"targets\":[]}");
		JsonArray caveats = state().getAsJsonArray("pendingInfo").get(0).getAsJsonObject().getAsJsonArray("caveats");
		assertEquals(1, caveats.size());
		assertTrue(caveats.get(0).getAsString().startsWith("Player1 is poisoned (from the Poisoner)"), caveats.toString());

		controller.handleAction(host, "{\"a\":\"prompt\",\"seat\":1}");
		assertTrue(state().getAsJsonObject("prompt").getAsJsonArray("warnings").toString().contains("is poisoned"),
			"the prompt says so before working it out, too");
	}

	@Test
	void theNightSheetGreysOutWhoWontWake() {
		controller.next(host);
		controller.kill(host, "Player1");
		controller.next(host); // night 2
		for (var e : state().getAsJsonArray("nightSheet")) {
			JsonObject step = e.getAsJsonObject();
			if (step.get("seat").getAsInt() == 1) {
				assertFalse(step.get("wakes").getAsBoolean(), "dead");
				assertEquals("dead", step.get("why").getAsString());
			}
			if (step.get("seat").getAsInt() == 4) {
				assertTrue(step.get("wakes").getAsBoolean(), "the Demon wakes");
			}
		}
	}

	@Test
	void theStorytellerTeleportsToAPlayerTheirHomeOrTheirSeat() {
		player2At = new Players.Location("minecraft:overworld", 12.5, 65, -3.5);
		commands.clear();
		controller.handleAction(host, "{\"a\":\"tp\",\"seat\":2}");
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + host.id() + " 12.5 65 -3.5"), commands.toString());

		player2At = null; // offline
		controller.handleAction(host, "{\"a\":\"place.home\",\"seat\":2}"); // the Storyteller stands at (40, 70, 40)
		commands.clear();
		controller.handleAction(host, "{\"a\":\"tp\",\"seat\":2}");
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + host.id() + " 40.5 70 40.5"), commands.toString());

		commands.clear();
		controller.handleAction(host, "{\"a\":\"tp\",\"seat\":3}");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute in minecraft:overworld run tp " + host.id() + " ")),
			"no home: by their seat");
		assertTrue(chat.received(host.id(), "Player3 is offline: you're at their seat."));
	}

	@Test
	void officialCharactersGetTheModsBehavioursUnlessTheyHaveTheirOwn() {
		List<String> problems = new ArrayList<>();
		JsonArray merged = ReleaseData.rolesWithJinxes("""
			[{"id": "fortuneteller", "name": "Fortune Teller", "team": "townsfolk"},
			 {"id": "monk", "name": "Monk", "team": "townsfolk", "behaviour": {"kind": "protect"}},
			 {"id": "mathematician", "name": "Mathematician", "team": "townsfolk"}]""", null, problems);
		assertEquals(List.of(), problems);
		assertEquals("demonCheck", merged.get(0).getAsJsonObject().getAsJsonObject("behaviour").get("kind").getAsString());
		assertFalse(merged.get(1).getAsJsonObject().getAsJsonObject("behaviour").has("token"), "a behaviour in roles.json wins");
		assertFalse(merged.get(2).getAsJsonObject().has("behaviour"), "not mapped: run by hand");
	}
}
