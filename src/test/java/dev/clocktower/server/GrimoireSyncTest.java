package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What each person's grimoire screen is sent, and actions coming back from screens. */
class GrimoireSyncTest {
	private FakeMessenger chat;
	private Controller controller;
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m));
		players.clear();
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), CHARACTERS[i - 1]);
		}
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private JsonObject stateOf(Actor actor) {
		return chat.lastState(actor.id());
	}

	@Test
	void playersDontSeeTheirCharacterBeforeTheGameStarts() {
		JsonObject me = stateOf(p(1)).getAsJsonObject("me");
		assertTrue(me.get("char").isJsonNull());
		controller.start(host);
		assertEquals("empath", stateOf(p(1)).getAsJsonObject("me").getAsJsonObject("char").get("id").getAsString());
	}

	@Test
	void playerStateHasNoOtherCharactersAlignmentsOrPrivateTokens() {
		controller.start(host);
		controller.addToken(host, "Player2", "Poisoned", "poisoned");
		JsonObject state = stateOf(p(1));
		assertEquals("player", state.get("role").getAsString());
		for (JsonElement seat : state.getAsJsonArray("seats")) {
			JsonObject s = seat.getAsJsonObject();
			for (String hidden : List.of("char", "believes", "team", "tokens", "awake")) {
				assertFalse(s.has(hidden), "a player's seat list must not include \"" + hidden + "\"");
			}
		}
		assertEquals(0, state.getAsJsonArray("publicTokens").size(), "private tokens stay private");
		for (String key : List.of("suggestions", "nightSheet", "bluffs", "pendingInfo", "prompt", "warning", "scripts")) {
			assertFalse(state.has(key), "player state must not include \"" + key + "\"");
		}
	}

	/** A public token is on the table for everyone, so it shows its character's icon, like the physical token. */
	@Test
	void publicTokensReachPlayersWithTheirCharacter() {
		controller.start(host);
		controller.addToken(host, "Player3", "Poisoned", "poisoned", "poisoner");
		JsonObject st = stateOf(host);
		int tokenId = st.getAsJsonArray("seats").get(2).getAsJsonObject().getAsJsonArray("tokens").get(0).getAsJsonObject().get("id").getAsInt();
		controller.handleAction(host, "{\"a\":\"token.public\",\"id\":" + tokenId + ",\"public\":true}");
		JsonObject token = stateOf(p(1)).getAsJsonArray("publicTokens").get(0).getAsJsonObject();
		assertEquals("Poisoned", token.get("label").getAsString());
		assertEquals(3, token.get("seat").getAsInt());
		assertEquals("poisoner", token.get("source").getAsString());
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("The Storyteller places a \"Poisoned\" token by Player3."));
		controller.handleAction(host, "{\"a\":\"token.public\",\"id\":" + tokenId + ",\"public\":false}");
		assertEquals(0, stateOf(p(1)).getAsJsonArray("publicTokens").size(), "only while the Storyteller says so");
		assertTrue(chat.received(host.id(), "\"Poisoned\" is now private."));
	}

	@Test
	void storytellerStateHasTheWholeGrimoire() {
		controller.start(host);
		JsonObject st = stateOf(host);
		assertEquals("storyteller", st.get("role").getAsString());
		JsonObject seat2 = st.getAsJsonArray("seats").get(1).getAsJsonObject();
		assertEquals("poisoner", seat2.getAsJsonObject("char").get("id").getAsString());
		assertEquals("evil", seat2.get("team").getAsString());
		assertTrue(st.getAsJsonArray("nightSheet").size() > 2);
		assertEquals("tb", st.getAsJsonArray("scripts").get(0).getAsJsonObject().get("key").getAsString());
	}

	@Test
	void openPromptAndWarningsAreInTheStorytellersState() {
		controller.start(host);
		controller.handleAction(host, "{\"a\":\"prompt\",\"seat\":2}");
		JsonObject prompt = stateOf(host).getAsJsonObject("prompt");
		assertEquals(2, prompt.get("seat").getAsInt());
		assertEquals(1, prompt.get("max").getAsInt());
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":2,\"targets\":[1]}");
		assertTrue(!stateOf(host).has("prompt") || stateOf(host).getAsJsonObject("prompt").get("seat").getAsInt() != 2,
			"closed once worked out (the night helper may have the next player's open)");
		assertEquals("Place \"Poisoned\" on Player1 (until dusk)",
			stateOf(host).getAsJsonArray("suggestions").get(0).getAsJsonObject().get("text").getAsString());

		controller.handleAction(host, "{\"a\":\"act\",\"seat\":2,\"targets\":[3]}");
		JsonObject warning = stateOf(host).getAsJsonObject("warning");
		assertEquals("Player2 has already acted tonight.", warning.getAsJsonArray("lines").get(0).getAsString());
		controller.handleAction(host, "{\"a\":\"confirm\",\"id\":" + warning.get("id").getAsInt() + "}");
		assertFalse(stateOf(host).has("warning"));
	}

	/** A player's guesses and reminder tokens (from a character, or their own words) are theirs alone, and kept. */
	@Test
	void playersNotesAndTokensAreTheirsAloneAndSurviveAReconnect() {
		controller.start(host);
		controller.handleAction(p(1), "{\"a\":\"guess\",\"seat\":2,\"character\":\"Poisoner\"}");
		controller.handleAction(p(1), "{\"a\":\"note.add\",\"seat\":2,\"label\":\"Poisoned\",\"source\":\"Poisoner\"}");
		controller.handleAction(p(1), "{\"a\":\"note.add\",\"seat\":3,\"label\":\"claims Ravenkeeper\",\"source\":\"\"}");
		controller.handleAction(p(1), "{\"a\":\"note.add\",\"seat\":5,\"label\":\"trust\"}");
		JsonObject mine = stateOf(p(1));
		assertEquals("poisoner", mine.getAsJsonObject("guesses").get("2").getAsString());
		var notes = mine.getAsJsonArray("notes");
		assertEquals(3, notes.size());
		assertEquals("poisoner", notes.get(0).getAsJsonObject().get("source").getAsString(), "a character's token shows its icon");
		assertEquals("", notes.get(1).getAsJsonObject().get("source").getAsString(), "a custom token is text");
		assertEquals("claims Ravenkeeper", notes.get(1).getAsJsonObject().get("label").getAsString());
		assertEquals(0, stateOf(p(3)).getAsJsonArray("notes").size());
		assertFalse(stateOf(host).toString().contains("claims Ravenkeeper"), "not even the Storyteller sees them");

		int id = notes.get(0).getAsJsonObject().get("id").getAsInt();
		controller.handleAction(p(1), "{\"a\":\"note.move\",\"id\":" + id + ",\"seat\":4}");
		JsonObject moved = stateOf(p(1)).getAsJsonArray("notes").get(0).getAsJsonObject();
		assertEquals(4, moved.get("seat").getAsInt());
		assertEquals("poisoner", moved.get("source").getAsString(), "moving keeps its character");
		controller.handleAction(p(1), "{\"a\":\"note.add\",\"seat\":2,\"label\":\"X\",\"source\":\"nobody\"}");
		assertEquals("Unknown character \"nobody\".", chat.texts(p(1).id(), Line.Kind.ERROR).getLast());

		controller.playerLeft(p(1).id());
		controller.playerJoined(p(1).id(), p(1).name());
		assertEquals("trust", stateOf(p(1)).getAsJsonArray("notes").get(2).getAsJsonObject().get("label").getAsString(), "kept through a reconnect");
		controller.handleAction(p(1), "{\"a\":\"note.remove\",\"id\":" + id + "}");
		assertEquals(2, stateOf(p(1)).getAsJsonArray("notes").size());
	}

	@Test
	void playersVoteFromTheirGrimoire() {
		controller.start(host);
		controller.next(host);
		controller.nominate(host, "Player1", "Player2");
		JsonObject vote = stateOf(p(3)).getAsJsonObject("vote");
		assertTrue(vote.get("canVote").getAsBoolean());
		assertFalse(vote.get("myHand").getAsBoolean());
		controller.handleAction(p(3), "{\"a\":\"vote\",\"raised\":true}");
		assertTrue(stateOf(p(3)).getAsJsonObject("vote").get("myHand").getAsBoolean());
		assertEquals(1, stateOf(p(5)).getAsJsonObject("vote").getAsJsonArray("hands").size());
	}

	@Test
	void screensCantDoMoreThanCommands() {
		controller.start(host);
		controller.handleAction(p(1), "{\"a\":\"kill\",\"seat\":2}");
		assertTrue(chat.texts(p(1).id(), Line.Kind.ERROR).getLast().startsWith("Only the Storyteller"));
		controller.handleAction(p(1), "{\"a\":\"teleport\"}");
		assertEquals("Unknown action \"teleport\".", chat.texts(p(1).id(), Line.Kind.ERROR).getLast());
		controller.handleAction(p(1), "not json");
		assertEquals("That action couldn't be read.", chat.texts(p(1).id(), Line.Kind.ERROR).getLast());
		controller.handleAction(p(1), "{\"a\":\"note.add\",\"seat\":2,\"label\":\"" + "x".repeat(9000) + "\"}");
		assertEquals("That action is too large.", chat.texts(p(1).id(), Line.Kind.ERROR).getLast());
	}

	@Test
	void unchangedStateIsNotResent() {
		controller.start(host);
		int before = chat.stateCount(p(1).id());
		controller.announce(host, "Hello");
		assertEquals(before, chat.stateCount(p(1).id()), "an announcement doesn't change anyone's grimoire");
		controller.requestState(p(1));
		assertEquals(before + 1, chat.stateCount(p(1).id()), "a screen opening always gets the state");
	}

	@Test
	void endingTheGameClearsEveryonesGrimoire() {
		controller.start(host);
		controller.endGame(host);
		assertEquals("none", stateOf(p(1)).get("role").getAsString());
		assertEquals("none", stateOf(host).get("role").getAsString());
	}
}
