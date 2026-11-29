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

/** The night helper in the grimoire: the true answer and what may change it, and who won't wake. */
class NightHelperTest {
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
				return id.equals(host.id()) ? Optional.of(new Location("minecraft:overworld", 40, 70, 40)) : Optional.empty();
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
		assertEquals("Poisoned (Poisoner)", caveats.get(0).getAsString(), "a few words, not a rule");

		controller.handleAction(host, "{\"a\":\"prompt\",\"seat\":1}");
		JsonObject again = state().getAsJsonArray("pendingInfo").get(0).getAsJsonObject();
		assertEquals(1, again.get("seat").getAsInt(), "turning to them again, their answer is there at once");
		assertTrue(again.getAsJsonArray("caveats").toString().contains("Poisoned"));
	}

	private String current() {
		for (var e : state().getAsJsonArray("nightSheet")) {
			if (e.getAsJsonObject().get("current").getAsBoolean()) {
				return e.getAsJsonObject().get("key").getAsString();
			}
		}
		return null;
	}

	private JsonObject pending(int seat) {
		for (var e : state().getAsJsonArray("pendingInfo")) {
			if (e.getAsJsonObject().get("seat").getAsInt() == seat) {
				return e.getAsJsonObject();
			}
		}
		return null;
	}

	/** Tonight: the Poisoner (Player2), the Washerwoman (Player3), the Investigator (Player5), the Empath (Player1). */
	@Test
	void theHelperGoesThroughTheNightAStepAtATimeAndTellsNobodyAnythingByItself() {
		assertEquals("character:2", current(), "the Poisoner is first tonight");
		assertEquals(2, state().getAsJsonObject("prompt").get("seat").getAsInt(), "their prompt is open: they choose a player");
		assertEquals("", state().getAsJsonObject("prompt").get("instruction").getAsString(), "and it doesn't explain the Poisoner");
		assertEquals(0, state().getAsJsonArray("pendingInfo").size());

		// The Poisoner's choice is worked out: their step is done and the helper is on the Washerwoman. Her answer
		// waits for the poison to be applied or dismissed first (it could change what she is told).
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":2,\"targets\":[3]}");
		assertEquals("character:3", current());
		assertNull(pending(3), "not while a suggestion waits");
		int poison = state().getAsJsonArray("suggestions").get(0).getAsJsonObject().get("id").getAsInt();
		controller.handleAction(host, "{\"a\":\"apply\",\"id\":" + poison + "}");
		JsonObject answer = pending(3);
		assertNotNull(answer, "her answer is there, worked out ahead");
		assertEquals(3, answer.getAsJsonArray("parts").size(), "two players and a character, as they go on her card");
		assertEquals("[\"Poisoned (Poisoner)\"]", answer.getAsJsonArray("caveats").toString());
		assertFalse(state().has("prompt"), "nothing to work out by hand");
		assertTrue(chat.texts(players.get(2).id(), Line.Kind.PRIVATE).stream().noneMatch(t -> t.startsWith("You learn")),
			"nothing is told until the Storyteller sends it");
		String before = answer.get("brief").getAsString();
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:3\"}");
		assertEquals(before, pending(3).get("brief").getAsString(), "and it stays as it is while it waits");

		// Sent: a night card on her screen, her step done, the helper on the Investigator.
		controller.handleAction(host, "{\"a\":\"sendinfo\",\"seat\":3}");
		assertEquals("You learn: " + before, chat.texts(players.get(2).id(), Line.Kind.PRIVATE).getLast());
		assertTrue(chat.opened.contains(players.get(2).id() + " cards -1"), chat.opened.toString());
		assertEquals("character:5", current());
		for (var e : state().getAsJsonArray("seats")) {
			if (e.getAsJsonObject().get("id").getAsInt() == 3) {
				assertFalse(e.getAsJsonObject().get("awake").getAsBoolean(), "her step is done: nobody has to put her to sleep by hand");
			}
		}

		// The Storyteller can turn to any step: the Empath's answer is 1 (the Poisoner sits beside them).
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		assertEquals("character:1", current());
		assertEquals("1", pending(1).get("brief").getAsString());
		// Done without telling them: the answer is dropped, and the helper is back on the first step still to do.
		controller.handleAction(host, "{\"a\":\"night.done\",\"key\":\"character:1\",\"done\":true}");
		assertNull(pending(1));
		assertEquals("character:5", current());
		assertTrue(chat.texts(players.get(0).id(), Line.Kind.PRIVATE).stream().noneMatch(t -> t.startsWith("You learn")));
		controller.handleAction(host, "{\"a\":\"sendinfo\",\"seat\":5}");
		assertNull(current(), "the night's steps are done: dawn is the Storyteller's to call");
	}

	/** A player's answer on their night card is the choice their ability asked for. */
	@Test
	void aPlayersAnswerIsWorkedOutButItsEffectIsStillTheStorytellersToApply() {
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":2,\"card\":\"make_a_choice\",\"items\":[]}");
		assertEquals("character:2", current(), "asking them isn't their step done");
		controller.handleAction(players.get(1), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\",\"v\":\"1\"}]}");
		assertEquals("Place \"Poisoned\" on Player1 (until dusk)",
			state().getAsJsonArray("suggestions").get(0).getAsJsonObject().get("text").getAsString());
		assertEquals("character:3", current(), "the helper moves on");
		JsonObject empath = null;
		for (var e : state().getAsJsonArray("seats")) {
			if (e.getAsJsonObject().get("id").getAsInt() == 1) {
				empath = e.getAsJsonObject();
			}
		}
		assertEquals(0, empath.getAsJsonArray("tokens").size(), "nobody is poisoned until the Storyteller applies it");

		// An answer that isn't what was asked for (no player, or too many) is left to the Storyteller.
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:2\"}");
		int suggestions = state().getAsJsonArray("suggestions").size();
		controller.handleAction(players.get(1), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"word\",\"v\":\"Got it\"}]}");
		assertEquals(suggestions, state().getAsJsonArray("suggestions").size());
		assertEquals("character:2", current());
	}

	/** Showing them something else than the answer that was waiting is the Storyteller's choice, and closes their step. */
	@Test
	void aCardOfTheStorytellersOwnReplacesTheAnswerThatWasWaiting() {
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		assertEquals("1", pending(1).get("brief").getAsString());
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"you_learn\",\"items\":[{\"k\":\"word\",\"v\":\"2\"}]}");
		assertNull(pending(1));
		assertEquals("You learn: 2", chat.texts(players.get(0).id(), Line.Kind.PRIVATE).getLast());
		for (var e : state().getAsJsonArray("nightSheet")) {
			if (e.getAsJsonObject().get("key").getAsString().equals("character:1")) {
				assertTrue(e.getAsJsonObject().get("done").getAsBoolean());
			}
		}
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
