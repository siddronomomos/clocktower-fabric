package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What people outside the game see (the lobby), and everything the Storyteller does with
 * people by name from the grimoire: adding, Travellers, substitutes, taking over, reloading.
 */
class LobbyAndPeopleTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<Players.Person> online = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final Actor backup = new Actor(UUID.randomUUID(), "Backup", true);
	private final Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
	private final List<Actor> players = new ArrayList<>();
	private int reloads;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.copyOf(online);
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return id.equals(host.id()) ? Optional.of(new Location("minecraft:the_nether", 8.9, 70.2, -3.1)) : Optional.empty();
			}
		}, () -> {
			reloads++;
			return ServerData.builtInOnly();
		});
		for (Actor a : List.of(host, backup, passerby)) {
			online.add(new Players.Person(a.id(), a.name()));
		}
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			online.add(new Players.Person(p.id(), p.name()));
		}
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private void act(Actor who, String json) {
		controller.handleAction(who, json);
	}

	private JsonObject state(Actor who) {
		return chat.lastState(who.id());
	}

	private void startedGame() {
		act(host, "{\"a\":\"new\",\"script\":\"tb\"}");
		String[] characters = {"empath", "poisoner", "washerwoman", "imp", "investigator"};
		for (int i = 1; i <= 5; i++) {
			act(host, "{\"a\":\"add\",\"player\":\"player" + i + "\"}");
			controller.assign(host, "Player" + i, characters[i - 1]);
		}
		controller.start(host);
	}

	// ------------------------------------------------------------- lobby

	@Test
	void withNoGameTheLobbySaysSoAndWhoMayHost() {
		controller.requestState(host);
		controller.requestState(passerby);
		assertEquals("none", state(host).get("role").getAsString());
		assertTrue(state(host).get("canHost").getAsBoolean());
		assertFalse(state(passerby).get("canHost").getAsBoolean());
		assertFalse(state(host).has("game"));
	}

	@Test
	void peopleOutsideARunningGameSeeOnlyPublicFactsAboutIt() {
		startedGame();
		controller.requestState(passerby);
		JsonObject lobby = state(passerby);
		assertEquals("none", lobby.get("role").getAsString());
		JsonObject game = lobby.getAsJsonObject("game");
		assertEquals("Host", game.get("storyteller").getAsString());
		assertEquals("first_night", game.get("phase").getAsString());
		assertEquals(5, game.get("players").getAsInt());
		assertEquals("Trouble Brewing", game.get("script").getAsString());
		String text = lobby.toString().toLowerCase();
		for (String secret : List.of("empath", "poisoner", "imp", "tokens", "team")) {
			assertFalse(text.contains(secret), "the lobby must not mention \"" + secret + "\"");
		}
		// Who sits where is public (everyone sees the players in the world), so people watching can follow them.
		for (JsonElement seat : lobby.getAsJsonArray("seats")) {
			assertEquals(Set.of("id", "name", "alive", "ghost", "connected", "traveller", "uuid", "empty"), seat.getAsJsonObject().keySet());
		}
	}

	@Test
	void theLobbyFollowsTheGameAndWatchingIsAToggle() {
		startedGame();
		controller.requestState(passerby);
		controller.next(host);
		assertEquals("day", state(passerby).getAsJsonObject("game").get("phase").getAsString(), "kept up to date");
		assertFalse(state(passerby).get("watching").getAsBoolean());
		controller.announce(host, "Before watching");
		assertFalse(chat.received(passerby.id(), "Before watching"), "the town's news is for the people in the game");
		act(passerby, "{\"a\":\"watch\"}");
		assertTrue(state(passerby).get("watching").getAsBoolean());
		controller.announce(host, "Hello town");
		assertTrue(chat.texts(passerby.id(), Line.Kind.PUBLIC).contains("Hello town"), "and for whoever watches");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Hello town"));
		assertTrue(chat.texts(host.id(), Line.Kind.PUBLIC).contains("Hello town"));
		act(passerby, "{\"a\":\"watch\"}");
		assertFalse(state(passerby).get("watching").getAsBoolean());
		controller.endGame(host);
		assertFalse(state(passerby).has("game"));
	}

	// --------------------------------------------------------- take over

	@Test
	void anotherHostTakesOverFromTheLobbyOnlyWhileTheStorytellerIsOffline() {
		startedGame();
		controller.requestState(backup);
		assertTrue(state(backup).getAsJsonObject("game").get("storytellerOnline").getAsBoolean());
		act(backup, "{\"a\":\"takeover\"}");
		assertTrue(chat.texts(backup.id(), Line.Kind.ERROR).getLast().startsWith("Host is online"));

		controller.playerLeft(host.id());
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).stream().anyMatch(t -> t.startsWith("The Storyteller has disconnected")));
		assertFalse(state(backup).getAsJsonObject("game").get("storytellerOnline").getAsBoolean());
		act(passerby, "{\"a\":\"takeover\"}");
		assertTrue(chat.texts(passerby.id(), Line.Kind.ERROR).getLast().startsWith("You don't have permission"));
		act(backup, "{\"a\":\"takeover\"}");
		assertEquals("storyteller", state(backup).get("role").getAsString());
		controller.next(backup);
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Day 1 begins."), "and runs the game from now on");

		controller.playerJoined(host.id(), host.name());
		controller.requestState(host);
		assertEquals("none", state(host).get("role").getAsString(), "the old Storyteller is now outside the game");
		assertEquals("Backup", state(host).getAsJsonObject("game").get("storyteller").getAsString());
	}

	// ------------------------------------------------------------ people

	@Test
	void playersAreAddedByNameOrAllAtOnce() {
		act(host, "{\"a\":\"new\",\"script\":\"tb\"}");
		act(host, "{\"a\":\"add\",\"player\":\"PLAYER2\"}");
		assertEquals(List.of("Player2"), controller.seatNames());
		act(host, "{\"a\":\"add\",\"player\":\"Nobody\"}");
		assertEquals("Nobody isn't online.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		act(host, "{\"a\":\"addall\"}");
		assertEquals(7, controller.seatNames().size(), "everyone online except the Storyteller, nobody twice");
		assertFalse(controller.seatNames().contains("Host"));
		assertTrue(chat.received(host.id(), "6 players added."));
		act(p(1), "{\"a\":\"addall\"}");
		assertTrue(chat.texts(p(1).id(), Line.Kind.ERROR).getLast().startsWith("Only the Storyteller"));
	}

	@Test
	void aTravellerJoinsMidGameFromTheGrimoire() {
		startedGame();
		act(host, "{\"a\":\"traveller\",\"player\":\"Passerby\",\"character\":\"scapegoat\",\"team\":\"evil\"}");
		assertEquals("player", state(passerby).get("role").getAsString());
		assertEquals("Scapegoat", state(p(1)).getAsJsonArray("seats").get(5).getAsJsonObject().get("traveller").getAsString(),
			"a Traveller's character is public");
		assertFalse(state(p(1)).getAsJsonArray("seats").get(5).getAsJsonObject().has("team"), "their alignment is not");
		act(host, "{\"a\":\"traveller\",\"player\":\"Backup\",\"character\":\"empath\",\"team\":\"good\"}");
		assertEquals("Empath is not a Traveller.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	@Test
	void aSubstituteTakesASeatWithItsCharacterAndTheOldPlayerIsOut() {
		startedGame();
		act(host, "{\"a\":\"substitute\",\"seat\":2,\"player\":\"Passerby\"}");
		assertEquals("poisoner", state(passerby).getAsJsonObject("me").getAsJsonObject("char").get("id").getAsString());
		assertEquals("none", state(p(2)).get("role").getAsString());
		assertTrue(chat.received(p(1).id(), "Passerby takes over Player2's seat."));

		act(host, "{\"a\":\"substitute\",\"seat\":1,\"player\":\"Host\"}");
		assertEquals("The Storyteller can't also play.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		act(host, "{\"a\":\"substitute\",\"seat\":1,\"player\":\"Player3\"}");
		assertEquals("Player3 is already in the game.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	// ------------------------------------------------------ reload, circle

	@Test
	void hostsReloadFromTheGrimoireAndOthersCant() {
		act(host, "{\"a\":\"reload\"}");
		assertEquals(1, reloads);
		assertTrue(chat.texts(host.id(), Line.Kind.FEEDBACK).getLast().startsWith("Reloaded: "));
		act(passerby, "{\"a\":\"reload\"}");
		assertEquals(1, reloads);
		assertTrue(chat.texts(passerby.id(), Line.Kind.ERROR).getLast().startsWith("You don't have permission"));
	}

	@Test
	void theCircleIsBuiltWhereTheStorytellerStands() {
		act(host, "{\"a\":\"circle.here\"}");
		Settings.Circle circle = controller.settings().circle();
		assertTrue(circle.placed());
		assertEquals("minecraft:the_nether", circle.dimension());
		assertEquals(8.5, circle.x());
		assertEquals(70.0, circle.y());
		assertEquals(-3.5, circle.z());
		act(backup, "{\"a\":\"circle.here\"}");
		assertEquals("Couldn't tell where you are standing.", chat.texts(backup.id(), Line.Kind.ERROR).getLast());
	}

	// ------------------------------------------------------- day timer

	@Test
	void theDayTimerStopsBeingSentOnceTheGameEnds() {
		startedGame();
		controller.next(host);
		assertTrue(state(p(1)).get("dayTimer").isJsonObject());
		controller.declareWinner(host, "good", null);
		assertFalse(state(p(1)).get("dayTimer").isJsonObject(), "no countdown on screen after the game is over");
	}
}
