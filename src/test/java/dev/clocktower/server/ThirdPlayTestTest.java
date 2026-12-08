package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the third play-test asked for: the Demon's bluffs are never chosen by the mod, the Drunk is a reminder token
 * on a Townsfolk and nobody's own token, a Fabled or Loric can be taken out again, the Grimoire is shown on screen and
 * only to a character that looks at it, and the town (seats, homes, doors, places) is kept with the world.
 */
class ThirdPlayTestTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> commands = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private Players.Location hostAt = new Players.Location("minecraft:overworld", 0.5, 64, 0.5, 0);

	@TempDir
	Path folder;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = controller(folder.resolve("config"), folder.resolve("world"));
	}

	/** A server: its config folder, and the world it has open. */
	private Controller controller(Path config, Path world) {
		Controller c = new Controller(ServerData.load(config), chat, new Random(1), (m, e) -> {
			if (e != null) {
				fail(m, e);
			}
		});
		c.attachStage(new CircleStage(c.settings(), commands::add), config.resolve(Settings.FILE_NAME));
		c.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return id.equals(host.id()) ? Optional.of(hostAt) : Optional.empty();
			}
		}, null);
		c.attachWorld(world.resolve(Settings.WORLD_FILE_NAME));
		return c;
	}

	private void game(String script, int count) {
		controller.newGame(host, script);
		players.clear();
		for (int i = 1; i <= count; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
		}
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private JsonObject state() {
		return chat.lastState(host.id());
	}

	private static JsonObject seat(JsonObject state, int id) {
		for (JsonElement seat : state.getAsJsonArray("seats")) {
			if (seat.getAsJsonObject().get("id").getAsInt() == id) {
				return seat.getAsJsonObject();
			}
		}
		throw new AssertionError("no seat " + id);
	}

	private String lastError() {
		return chat.texts(host.id(), Line.Kind.ERROR).getLast();
	}

	// ------------------------------------------------------------ bluffs and the Drunk

	@Test
	void dealingNeverChoosesTheDemonsBluffs() {
		game("tb", 9);
		controller.handleAction(host, "{\"a\":\"deal\"}");
		assertEquals(0, state().getAsJsonArray("bluffs").size(), "a random deal leaves the bluffs to the Storyteller");
		JsonObject needed = state().getAsJsonObject("distribution");
		assertEquals(5, needed.get("townsfolk").getAsInt(), "the chooser is told what nine players need");
		assertEquals(1, needed.get("demon").getAsInt());
		List<String> chosen = List.of("empath", "chef", "washerwoman", "investigator", "librarian", "saint", "recluse", "poisoner", "imp");
		controller.handleAction(host, "{\"a\":\"deal.chosen\",\"characters\":[\"" + String.join("\",\"", chosen) + "\"]}");
		List<String> dealt = new ArrayList<>();
		state().getAsJsonArray("seats").forEach(s -> dealt.add(s.getAsJsonObject().getAsJsonObject("char").get("id").getAsString()));
		assertEquals(chosen.stream().sorted().toList(), dealt.stream().sorted().toList(), "each chosen character is dealt once");
		assertEquals(0, state().getAsJsonArray("bluffs").size(), "and so does dealing the chosen characters");
		controller.start(host);
		assertEquals(0, state().getAsJsonArray("bluffs").size(), "starting the game doesn't choose them either");
	}

	@Test
	void theDrunkIsAReminderTokenOnATownsfolkAndNobodysOwnToken() {
		game("tb", 8);
		// Eight players: 5 Townsfolk, 1 Outsider, 1 Minion, 1 Demon. The Drunk is the Outsider:
		// it isn't dealt, so six Townsfolk are, and one of them gets its token.
		String six = "\"empath\",\"chef\",\"washerwoman\",\"investigator\",\"librarian\",\"fortuneteller\"";
		controller.handleAction(host, "{\"a\":\"deal.chosen\",\"characters\":[\"empath\",\"chef\",\"washerwoman\",\"investigator\","
			+ "\"librarian\",\"poisoner\",\"imp\",\"drunk\"]}");
		assertTrue(lastError().contains("7 characters were chosen to deal to 8 players") && lastError().contains("isn't dealt"), lastError());
		controller.handleAction(host, "{\"a\":\"deal.chosen\",\"characters\":[" + six + ",\"poisoner\",\"imp\",\"drunk\"]}");

		int drunks = 0;
		for (JsonElement e : state().getAsJsonArray("seats")) {
			JsonObject s = e.getAsJsonObject();
			assertNotEquals("drunk", s.getAsJsonObject("char").get("id").getAsString(), "nobody holds the Drunk's token");
			assertTrue(s.get("believes").isJsonNull());
			for (JsonElement t : s.getAsJsonArray("tokens")) {
				JsonObject token = t.getAsJsonObject();
				if (token.get("source").getAsString().equals("drunk")) {
					drunks++;
					assertEquals("Is The Drunk", token.get("label").getAsString());
					assertEquals("townsfolk", s.getAsJsonObject("char").get("type").getAsString(), "the Drunk is one of the Townsfolk");
				}
			}
		}
		assertEquals(1, drunks);
		// Dealing again takes the old token away with the old deal.
		controller.handleAction(host, "{\"a\":\"deal.chosen\",\"characters\":[" + six + ",\"poisoner\",\"imp\",\"drunk\"]}");
		long tokens = 0;
		for (JsonElement e : state().getAsJsonArray("seats")) {
			tokens += e.getAsJsonObject().getAsJsonArray("tokens").size();
		}
		assertEquals(1, tokens, "one Drunk, however often the characters are dealt");

		// The town has its Outsider: the counts are right when the game starts.
		chat.clear();
		controller.start(host);
		assertTrue(chat.texts(host.id()).stream().noneMatch(t -> t.startsWith("Expected ")), chat.texts(host.id()).toString());
	}

	@Test
	void choosingTheDrunkForAPlayerPutsItsTokenBesideTheirTownsfolk() {
		game("tb", 5);
		String[] characters = {"empath", "poisoner", "washerwoman", "imp", "investigator"};
		for (int i = 1; i <= 5; i++) {
			controller.assign(host, p(i).name(), characters[i - 1]);
		}
		controller.assign(host, "Player2", "drunk");
		assertTrue(lastError().startsWith("The Drunk isn't handed out: give Player2 a Townsfolk"), lastError());
		controller.assign(host, "Player1", "drunk");
		assertEquals("empath", seat(state(), 1).getAsJsonObject("char").get("id").getAsString(), "they keep their Townsfolk");
		assertEquals("drunk", seat(state(), 1).getAsJsonArray("tokens").get(0).getAsJsonObject().get("source").getAsString());
		// Chosen for someone else, the token moves: there is one Drunk.
		controller.assign(host, "Player3", "drunk");
		assertEquals(0, seat(state(), 1).getAsJsonArray("tokens").size());
		assertEquals(1, seat(state(), 3).getAsJsonArray("tokens").size());
		// The chooser is told which characters aren't dealt.
		boolean marked = false;
		for (JsonElement c : state().getAsJsonArray("characters")) {
			JsonObject character = c.getAsJsonObject();
			assertEquals(character.get("id").getAsString().equals("drunk"), character.has("notDealt"), character.get("id").getAsString());
			marked |= character.has("notDealt");
		}
		assertTrue(marked);
	}

	// ------------------------------------------------------------ Fabled and Loric

	@Test
	void aBaseEditionBringsNoFabledAndOneThatIsAddedCanBeRemoved() {
		game("tb", 5);
		assertEquals(0, state().getAsJsonArray("fabled").size());

		controller.endGame(host);
		game("tb", 5);
		controller.addFabled(host, "angel");
		controller.addFabled(host, "doomsayer");
		assertEquals(2, state().getAsJsonArray("fabled").size());
		controller.handleAction(host, "{\"a\":\"fabled.remove\",\"character\":\"angel\"}");
		assertEquals(1, state().getAsJsonArray("fabled").size());
		assertEquals("doomsayer", state().getAsJsonArray("fabled").get(0).getAsJsonObject().get("id").getAsString());
		controller.handleAction(host, "{\"a\":\"fabled.remove\",\"character\":\"angel\"}");
		assertEquals("That character isn't in play.", lastError());
	}

	// ------------------------------------------------------------ showing the Grimoire

	@Test
	void theGrimoireIsShownOnScreenAndOnlyToACharacterThatLooksAtIt() {
		game("tb", 5);
		String[] characters = {"washerwoman", "spy", "chef", "imp", "empath"};
		for (int i = 1; i <= 5; i++) {
			controller.assign(host, p(i).name(), characters[i - 1]);
		}
		controller.handleAction(host, "{\"a\":\"bluffs\",\"characters\":[\"soldier\",\"mayor\",\"monk\"]}");
		controller.start(host);
		assertTrue(seat(state(), 2).get("seesGrimoire").getAsBoolean(), "the Spy sees the Grimoire");
		assertFalse(seat(state(), 1).get("seesGrimoire").getAsBoolean(), "the Washerwoman doesn't");

		controller.handleAction(host, "{\"a\":\"grimoire.show\",\"seat\":1}");
		assertTrue(lastError().contains("doesn't look at the Grimoire"), lastError());
		assertFalse(chat.lastState(p(1).id()).has("grimoire"));

		controller.addToken(host, "Player3", "Poisoned", null);
		controller.handleAction(host, "{\"a\":\"grimoire.show\",\"seat\":2}");
		assertTrue(chat.opened.contains(p(2).id() + " grimoire -1"), "it opens on their screen: " + chat.opened);
		JsonObject shown = chat.lastState(p(2).id()).getAsJsonObject("grimoire");
		assertEquals("imp", seat(shown, 4).getAsJsonObject("char").get("id").getAsString(), "every character");
		assertEquals("evil", seat(shown, 4).get("team").getAsString(), "every alignment");
		assertEquals("Poisoned", seat(shown, 3).getAsJsonArray("tokens").get(0).getAsJsonObject().get("label").getAsString(), "every reminder token");
		assertEquals(0, shown.getAsJsonArray("bluffs").size(), "but not the Demon's bluffs");
		for (String key : List.of("suggestions", "pendingInfo", "prompt", "cards", "settings", "scripts")) {
			assertFalse(shown.has(key), "nothing of the Storyteller's own work: " + key);
		}
		assertTrue(seat(state(), 2).get("grimoireShown").getAsBoolean());
		assertFalse(chat.lastState(p(1).id()).has("grimoire"), "nobody else sees it");

		// It follows the Storyteller's changes while it is shown, and goes when day comes.
		controller.addToken(host, "Player5", "Drunk", null);
		assertEquals(1, seat(chat.lastState(p(2).id()).getAsJsonObject("grimoire"), 5).getAsJsonArray("tokens").size());
		controller.next(host);
		assertFalse(chat.lastState(p(2).id()).has("grimoire"), "day has come");

		// Taken away by hand.
		controller.next(host);
		controller.handleAction(host, "{\"a\":\"grimoire.show\",\"seat\":2}");
		assertTrue(chat.lastState(p(2).id()).has("grimoire"));
		controller.handleAction(host, "{\"a\":\"grimoire.show\",\"seat\":2,\"off\":true}");
		assertFalse(chat.lastState(p(2).id()).has("grimoire"));
	}

	// ------------------------------------------------------------ the town is the world's

	private void standAt(double x, double y, double z, float yaw) {
		hostAt = new Players.Location("minecraft:overworld", x, y, z, yaw);
	}

	@Test
	void theTownIsKeptWithTheWorldAndIsTheSameForEveryStoryteller() throws IOException {
		Path config = folder.resolve("config").resolve(Settings.FILE_NAME);
		Path world = folder.resolve("world").resolve(Settings.WORLD_FILE_NAME);
		game("tb", 5);
		controller.setCircle(host, "minecraft:overworld", 10, 64, 10);
		// Seat 9: nobody sits there yet, but the town can be laid out for them.
		standAt(40.2, 70, 12.7, 135);
		controller.handleAction(host, "{\"a\":\"town.set\",\"what\":\"home\",\"index\":8}");
		standAt(40.2, 70, 9.4, 0);
		controller.handleAction(host, "{\"a\":\"town.set\",\"what\":\"door\",\"index\":8}");
		standAt(3.5, 64, 3.5, 0);
		controller.handleAction(host, "{\"a\":\"town.set\",\"what\":\"seat\",\"index\":1}");
		standAt(-12, 64, 30, 270);
		controller.handleAction(host, "{\"a\":\"place.add\",\"name\":\"Graveyard\"}");

		// The Town screen is told all of it.
		JsonObject town = state().getAsJsonObject("town");
		assertTrue(town.get("placed").getAsBoolean());
		assertEquals("10 64 10", town.getAsJsonObject("centre").get("at").getAsString());
		assertEquals(9, town.getAsJsonArray("seats").size());
		JsonObject ninth = town.getAsJsonArray("seats").get(8).getAsJsonObject();
		assertEquals("40 70 12", ninth.getAsJsonObject("home").get("at").getAsString());
		assertEquals("north-west", ninth.getAsJsonObject("home").get("looks").getAsString(), "the way its player will look, in a word");
		assertEquals(List.of("south", "south", "south-west", "west", "north", "east", "south-east", "south"),
			List.of(0f, 22f, 23f, 90f, 180f, 270f, 315f, 359f).stream().map(Snapshots::compass).toList());
		assertEquals("south", ninth.getAsJsonObject("door").get("inside").getAsString(), "the way the Storyteller looked");
		assertTrue(ninth.get("seat").isJsonNull());
		assertEquals("3 64 3", town.getAsJsonArray("seats").get(1).getAsJsonObject().getAsJsonObject("seat").get("at").getAsString());
		assertEquals("Graveyard", town.getAsJsonArray("places").get(0).getAsJsonObject().get("name").getAsString());
		assertEquals("Graveyard", state().getAsJsonArray("places").get(0).getAsString(), "and the grimoire's menus know it by name");

		// It is written to the world's own file; the config folder keeps only what isn't the world's.
		String worldJson = Files.readString(world);
		assertTrue(worldJson.contains("\"homes\"") && worldJson.contains("\"doors\"") && worldJson.contains("Graveyard") && worldJson.contains("\"placed\": true"),
			worldJson);
		String configJson = Files.readString(config);
		assertFalse(configJson.contains("\"homes\"") || configJson.contains("\"places\"") || configJson.contains("\"placed\""), configJson);
		assertTrue(configJson.contains("\"moveSeconds\"") && configJson.contains("\"cushion\""), "timings and looks stay in the config");

		// Another Storyteller, after a restart: the same world has the same town.
		controller.endGame(host);
		Controller later = controller(folder.resolve("config"), folder.resolve("world"));
		assertTrue(later.settings().circle().placed());
		assertEquals(new Settings.Pos(40.5, 70, 12.5).facing(135), later.settings().circle().home(8), "with the way the Storyteller looked");
		assertEquals(new Settings.Door(40.5, 70, 9.5, "south", 1), later.settings().town().door(8));
		assertEquals("Graveyard", later.settings().town().places().getFirst().name());

		// Another world on the same server starts with nothing placed.
		Controller elsewhere = controller(folder.resolve("config"), folder.resolve("other-world"));
		assertFalse(elsewhere.settings().circle().placed());
		assertTrue(elsewhere.settings().town().isEmpty());
		assertNull(elsewhere.settings().circle().home(8));

		// Clearing a spot takes it out of the world's file.
		controller = later;
		game("tb", 5);
		controller.handleAction(host, "{\"a\":\"town.set\",\"what\":\"door\",\"index\":8,\"clear\":true}");
		assertNull(controller.settings().town().door(8));
		assertFalse(Files.readString(world).contains("\"inside\": \"south\""));
		controller.handleAction(host, "{\"a\":\"town.set\",\"what\":\"door\",\"index\":40}");
		assertTrue(lastError().startsWith("There are seats 1 to 30"), lastError());
		// So do a seat's door and a place taken away from a player's menu.
		standAt(20.5, 64, 17.5, 0);
		controller.handleAction(host, "{\"a\":\"place.door\",\"seat\":1}");
		assertEquals(new Settings.Door(20.5, 64, 17.5, "south", 1), controller.settings().town().door(0));
		controller.handleAction(host, "{\"a\":\"place.door.remove\",\"seat\":1}");
		controller.handleAction(host, "{\"a\":\"place.remove\",\"name\":\"graveyard\"}");
		assertTrue(controller.settings().town().isEmpty(), controller.settings().town().toString());
		assertFalse(Files.readString(world).contains("Graveyard"));
	}

	@Test
	void aSeatsHomeAndDoorStayWithTheSeatWhoeverSitsInIt() {
		game("tb", 5);
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		standAt(40, 70, 12, 0);
		controller.handleAction(host, "{\"a\":\"town.set\",\"what\":\"home\",\"index\":0}");
		controller.handleAction(host, "{\"a\":\"town.set\",\"what\":\"door\",\"index\":0}");
		assertEquals("Player1", state().getAsJsonArray("seats").get(0).getAsJsonObject().get("name").getAsString());
		assertTrue(state().getAsJsonArray("seats").get(0).getAsJsonObject().get("home").getAsBoolean());

		// Player1 moves to the third seat: seat 1's home and door stay with seat 1, and so with Player2 who sits there now.
		controller.handleAction(host, "{\"a\":\"seat.move\",\"seat\":1,\"index\":2}");
		JsonObject first = state().getAsJsonArray("seats").get(0).getAsJsonObject();
		assertEquals("Player2", first.get("name").getAsString());
		assertTrue(first.get("home").getAsBoolean() && first.get("door").getAsBoolean());
		JsonObject moved = seat(state(), 1);
		assertFalse(moved.get("home").getAsBoolean() || moved.get("door").getAsBoolean(), "Player1 took no home with them");
		assertEquals(new Settings.Pos(40.5, 70, 12.5).facing(0), controller.settings().circle().home(0));
	}

	@Test
	void aTownFromBeforeTheWorldsFileMovesIntoItOnce() throws IOException {
		Path configDir = folder.resolve("old-config");
		Path config = configDir.resolve(Settings.FILE_NAME);
		Files.createDirectories(configDir);
		Settings old = Settings.defaults();
		old = old.withCircle(old.circle().at("minecraft:overworld", 5.5, 70, 5.5).withHome(0, new Settings.Pos(20.5, 70, 20.5)))
			.withTown(old.town().withDoor(0, new Settings.Door(20.5, 70, 18.5, "south", 1)));
		Files.writeString(config, old.toJson());

		Controller first = controller(configDir, folder.resolve("first-world"));
		assertTrue(first.settings().circle().placed(), "the world that is open takes the town the config had");
		assertEquals(new Settings.Pos(20.5, 70, 20.5), first.settings().circle().home(0));
		assertTrue(Files.readString(folder.resolve("first-world").resolve(Settings.WORLD_FILE_NAME)).contains("\"doors\""));
		assertFalse(Files.readString(config).contains("\"homes\""), "and the config lets go of it");

		Controller second = controller(configDir, folder.resolve("second-world"));
		assertFalse(second.settings().circle().placed(), "so the next world doesn't get a town from somewhere else");
	}

	@Test
	void theWorldsFileCanBeWrittenByHandWithGapsAndWhatIsWrongIsLeftOut() throws IOException {
		Path world = folder.resolve("world").resolve(Settings.WORLD_FILE_NAME);
		Files.createDirectories(world.getParent());
		Files.writeString(world, """
			{"circle": {"placed": true, "dimension": "minecraft:overworld", "x": 1.5, "y": 64, "z": 1.5,
			  "seats": [null, {"x": 4.5, "y": 65, "z": 0.5}, {"x": "far"}],
			  "homes": [{"x": 40.5, "y": 70, "z": 12.5}, {"x": 41.5, "y": 70, "z": 12.5, "yaw": -90},
			            {"x": 42.5, "y": 70, "z": 12.5, "yaw": "north"}],
			  "doors": [{"x": 40.5, "y": 70, "z": 9.5, "inside": "up", "width": 1}, null,
			            {"x": 5.5, "y": 64, "z": 2.5, "inside": "East", "width": 2}]},
			 "places": [{"name": "Church", "door": {"x": 2.5, "y": 64, "z": 8.5, "inside": "east", "width": 2}},
			            {"name": "church", "door": {"x": 4, "y": 64, "z": 4, "inside": "north"}},
			            {"name": "Well"},
			            {"name": "Mill", "door": {"x": 4, "y": 64, "z": 4, "inside": "south", "width": 9}}]}""");
		List<String> problems = new ArrayList<>();
		Settings read = Settings.defaults().withWorldJson(Files.readString(world), problems);
		assertTrue(read.circle().placed());
		// Seats and homes: a gap is a seat on the circle, or a seat without a home.
		assertNull(read.circle().seat(0));
		assertEquals(new Settings.Pos(4.5, 65, 0.5), read.circle().seat(1));
		assertNull(read.circle().seat(2), "a seat somewhere that isn't a number is left out");
		assertEquals(new Settings.Pos(40.5, 70, 12.5), read.circle().home(0));
		assertNull(read.circle().home(0).yaw(), "a home without a facing (an older file's) leaves its player looking as they were");
		assertEquals(270f, read.circle().home(1).yaw(), "the way its player looks on arriving: Minecraft's degrees, from 0 to 359");
		assertEquals(new Settings.Pos(42.5, 70, 12.5), read.circle().home(2), "a facing that isn't a number is left out; the spot stands");
		assertNull(read.circle().home(4));
		// Doors and places.
		assertNull(read.town().door(0), "a door that faces nowhere is left out");
		assertNull(read.town().door(1));
		assertEquals(new Settings.Door(5.5, 64, 2.5, "east", 2), read.town().door(2));
		assertEquals(List.of("Church"), read.town().places().stream().map(Settings.Place::name).toList(),
			"the same name twice, a place without a door and a doorway too wide are left out");
		assertEquals(2, read.town().places().getFirst().door().width());
		assertEquals(6, problems.size(), problems.toString());
		assertTrue(problems.stream().allMatch(p -> p.startsWith(Settings.WORLD_FILE_NAME)), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("seats entry 3")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("homes entry 3") && p.contains("yaw")), problems.toString());
		assertTrue(read.worldJson().contains("\"yaw\": 270"), read.worldJson());
		assertEquals(read, Settings.defaults().withWorldJson(read.worldJson(), new ArrayList<>()), "what it writes, it reads back the same");
		assertEquals(List.of(), Settings.parse("{\"circle\": {\"placed\": true}}", new ArrayList<>()).circle().seats(), "old files have no seats");
	}

	// ------------------------------------------------------------ nobody is fetched from home to watch

	@Test
	void nobodyIsFetchedFromHomeToWatchAShowInTheSquare() {
		game("tb", 5);
		String[] characters = {"empath", "poisoner", "washerwoman", "imp", "investigator"};
		for (int i = 1; i <= 5; i++) {
			controller.assign(host, p(i).name(), characters[i - 1]);
		}
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
		standAt(30, 66, 30, 0);
		controller.handleAction(host, "{\"a\":\"town.set\",\"what\":\"home\",\"index\":0}");
		controller.kill(host, "Player2");
		controller.handleAction(host, "{\"a\":\"everyone.home\"}");
		for (int i = 0; i < NightDeath.NIGHT_END + 20; i++) {
			controller.tick();
		}
		commands.clear();
		controller.revive(host, "Player2");
		for (int i = 0; i < 5; i++) {
			controller.tick();
		}
		assertTrue(commands.stream().noneMatch(c -> c.contains("gamemode spectator") && c.contains(p(1).id().toString())),
			"what happens in the square while they are at home isn't theirs to see");
		assertTrue(commands.stream().noneMatch(c -> c.contains("ct_standin")));
	}
}
