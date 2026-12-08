package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;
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

	private Snapshot stateOf(Actor actor) {
		return chat.lastState(actor.id());
	}

	@Test
	void playersDontSeeTheirCharacterBeforeTheGameStarts() {
		var me = stateOf(p(1)).me();
		assertNull(me.character());
		controller.start(host);
		assertEquals("empath", stateOf(p(1)).me().character().id());
	}

	@Test
	void playerStateHasNoOtherCharactersAlignmentsOrPrivateTokens() {
		controller.start(host);
		controller.addToken(host, "Player2", "Poisoned", "poisoned");
		var state = stateOf(p(1));
		assertEquals(Snapshot.Role.PLAYER, state.role());
		assertEquals(0, state.publicTokens().size(), "private tokens stay private");
		// What goes over the network to them:
		JsonObject sent = JsonParser.parseString(SnapshotJson.write(state)).getAsJsonObject();
		for (var seat : sent.getAsJsonArray("seats")) {
			for (String hidden : List.of("char", "believes", "team", "tokens", "awake")) {
				assertFalse(seat.getAsJsonObject().has(hidden), "a player's seat list must not include \"" + hidden + "\"");
			}
		}
		for (String key : List.of("suggestions", "nightSheet", "bluffs", "pendingInfo", "prompt", "warning", "scripts")) {
			assertFalse(sent.has(key), "player state must not include \"" + key + "\"");
		}
	}

	/** A public token is on the table for everyone, so it shows its character's icon, like the physical token. */
	@Test
	void publicTokensReachPlayersWithTheirCharacter() {
		controller.start(host);
		controller.addToken(host, "Player3", "Poisoned", "poisoned", "poisoner");
		var st = stateOf(host);
		int tokenId = st.seats().get(2).tokens().get(0).id();
		controller.handleAction(host, "{\"a\":\"token.public\",\"id\":" + tokenId + ",\"public\":true}");
		var token = stateOf(p(1)).publicTokens().get(0);
		assertEquals("Poisoned", token.label());
		assertEquals(3, token.seat());
		assertEquals("poisoner", token.source());
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("The Storyteller places a \"Poisoned\" token by Player3."));
		controller.handleAction(host, "{\"a\":\"token.public\",\"id\":" + tokenId + ",\"public\":false}");
		assertEquals(0, stateOf(p(1)).publicTokens().size(), "only while the Storyteller says so");
		assertTrue(chat.received(host.id(), "\"Poisoned\" is now private."));
	}

	@Test
	void storytellerStateHasTheWholeGrimoire() {
		controller.start(host);
		var st = stateOf(host);
		assertEquals(Snapshot.Role.STORYTELLER, st.role());
		var seat2 = st.seats().get(1);
		assertEquals("poisoner", seat2.character().id());
		assertEquals(Team.EVIL, seat2.team());
		assertTrue(st.nightSheet().size() > 2);
		assertEquals("tb", st.scripts().get(0).key());
	}

	@Test
	void openPromptAndWarningsAreInTheStorytellersState() {
		controller.start(host);
		controller.handleAction(host, "{\"a\":\"prompt\",\"seat\":2}");
		var prompt = stateOf(host).prompt();
		assertEquals(2, prompt.seat());
		assertEquals(1, prompt.max());
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":2,\"targets\":[1]}");
		assertTrue(stateOf(host).prompt() == null || stateOf(host).prompt().seat() != 2,
			"closed once worked out (the night helper may have the next player's open)");
		assertEquals("Place \"Poisoned\" on Player1 (until dusk)",
			stateOf(host).suggestions().get(0).text());

		controller.handleAction(host, "{\"a\":\"act\",\"seat\":2,\"targets\":[3]}");
		var warning = stateOf(host).warning();
		assertEquals("Player2 has already acted tonight.", warning.lines().get(0));
		controller.handleAction(host, "{\"a\":\"confirm\",\"id\":" + warning.id() + "}");
		assertNull(stateOf(host).warning());
	}

	/** A player's guesses and reminder tokens (from a character, or their own words) are theirs alone, and kept. */
	@Test
	void playersNotesAndTokensAreTheirsAloneAndSurviveAReconnect() {
		controller.start(host);
		controller.handleAction(p(1), "{\"a\":\"guess\",\"seat\":2,\"character\":\"Poisoner\"}");
		controller.handleAction(p(1), "{\"a\":\"note.add\",\"seat\":2,\"label\":\"Poisoned\",\"source\":\"Poisoner\"}");
		controller.handleAction(p(1), "{\"a\":\"note.add\",\"seat\":3,\"label\":\"claims Ravenkeeper\",\"source\":\"\"}");
		controller.handleAction(p(1), "{\"a\":\"note.add\",\"seat\":5,\"label\":\"trust\"}");
		var mine = stateOf(p(1));
		assertEquals("poisoner", mine.guesses().get(2));
		var notes = mine.notes();
		assertEquals(3, notes.size());
		assertEquals("poisoner", notes.get(0).source(), "a character's token shows its icon");
		assertEquals("", notes.get(1).source(), "a custom token is text");
		assertEquals("claims Ravenkeeper", notes.get(1).label());
		assertEquals(0, stateOf(p(3)).notes().size());
		assertFalse(SnapshotJson.write(stateOf(host)).contains("claims Ravenkeeper"), "not even the Storyteller sees them");

		int id = notes.get(0).id();
		controller.handleAction(p(1), "{\"a\":\"note.move\",\"id\":" + id + ",\"seat\":4}");
		var moved = stateOf(p(1)).notes().get(0);
		assertEquals(4, moved.seat());
		assertEquals("poisoner", moved.source(), "moving keeps its character");
		controller.handleAction(p(1), "{\"a\":\"note.add\",\"seat\":2,\"label\":\"X\",\"source\":\"nobody\"}");
		assertEquals("Unknown character \"nobody\".", chat.texts(p(1).id(), Line.Kind.ERROR).getLast());

		controller.playerLeft(p(1).id());
		controller.playerJoined(p(1).id(), p(1).name());
		assertEquals("trust", stateOf(p(1)).notes().get(2).label(), "kept through a reconnect");
		controller.handleAction(p(1), "{\"a\":\"note.remove\",\"id\":" + id + "}");
		assertEquals(2, stateOf(p(1)).notes().size());
	}

	@Test
	void playersVoteFromTheirGrimoire() {
		controller.start(host);
		controller.next(host);
		controller.nominate(host, "Player1", "Player2");
		var vote = stateOf(p(3)).vote();
		assertTrue(vote.canVote());
		assertFalse(vote.myHand());
		controller.handleAction(p(3), "{\"a\":\"vote\",\"raised\":true}");
		assertTrue(stateOf(p(3)).vote().myHand());
		assertEquals(1, stateOf(p(5)).vote().hands().size());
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
		assertEquals(Snapshot.Role.NONE, stateOf(p(1)).role());
		assertEquals(Snapshot.Role.NONE, stateOf(host).role());
	}
}
