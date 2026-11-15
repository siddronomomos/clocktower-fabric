package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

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

/** Seats and homes anywhere on the map, the town square, and giving back a ghost vote. */
class PlacesTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> commands = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	/** Where the Storyteller is standing. */
	private Players.Location hostAt = new Players.Location("minecraft:overworld", 0.5, 64, 0.5);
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
				return id.equals(host.id()) ? Optional.of(hostAt) : Optional.empty();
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
		controller.start(host);
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private void standAt(double x, double y, double z) {
		hostAt = new Players.Location("minecraft:overworld", x, y, z);
	}

	private Settings saved() {
		return Settings.load(config.resolve(Settings.FILE_NAME), new ArrayList<>());
	}

	@Test
	void aSeatCanBeAnywhereAndTheCircleIsBuiltWithIt() {
		standAt(10.2, 70.9, -4.7);
		commands.clear();
		controller.handleAction(host, "{\"a\":\"place.seat\",\"seat\":2}");
		assertTrue(chat.received(host.id(), "Seat 2 (Player2) is here now."));
		assertEquals(new Settings.Pos(10.5, 70, -4.5), saved().circle().seat(1), "saved to settings.json");
		assertNull(saved().circle().seat(0), "the other seats stay on the circle");
		assertTrue(commands.stream().anyMatch(c -> c.contains("summon minecraft:block_display 10.5 70 -4.5") && c.contains("\"ct_s2\"")),
			"the cushion is where the Storyteller stood");
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + p(2).id() + " 10.5 70.25 -4.5"), "and the player sits there");
		// The long hand turns towards that seat: from the centre (0.5, 0.5) towards (10.5, -4.5).
		controller.next(host); // nominations happen by day
		controller.nominate(host, "Player1", "Player2");
		String expected = CircleStage.num(CircleStage.yawToward(10, -5));
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute in minecraft:overworld run tp @e[tag=ct_hand") && c.endsWith(" " + expected + " 0")),
			"the hand points at the seat's real place");

		controller.handleAction(host, "{\"a\":\"place.auto\"}");
		assertFalse(saved().circle().hasCustomSeats());
	}

	@Test
	void theDirectionToASeatIsTheSameOnTheCircleAndAnywhere() {
		for (int count : new int[] {5, 7, 12}) {
			for (int i = 0; i < count; i++) {
				assertEquals(CircleStage.yawTowards(i, count), CircleStage.yawToward(Math.sin(CircleStage.angle(i, count)),
					-Math.cos(CircleStage.angle(i, count))), 0.01);
			}
		}
	}

	@Test
	void seatsAndHomesMustBeInTheCirclesDimension() {
		hostAt = new Players.Location("minecraft:the_nether", 1, 64, 1);
		controller.handleAction(host, "{\"a\":\"place.home\",\"seat\":1}");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("A home must be in the same dimension"));
	}

	@Test
	void everyoneGoesHomeAndIsNotKeptSeatedUntilTheTownSquare() {
		controller.handleAction(host, "{\"a\":\"everyone.home\"}");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("Nobody has a home yet"));

		standAt(30.3, 66, 30.8);
		controller.handleAction(host, "{\"a\":\"place.home\",\"seat\":1}");
		standAt(-20, 70, 5);
		controller.handleAction(host, "{\"a\":\"place.home\",\"seat\":3}");
		controller.next(host); // day
		controller.startNominations(host);
		commands.clear();
		controller.handleAction(host, "{\"a\":\"everyone.home\"}");
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + p(1).id() + " 30.5 66 30.5"));
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + p(3).id() + " -19.5 70 5.5"));
		assertFalse(commands.stream().anyMatch(c -> c.contains("tp " + p(2).id())), "no home: stays put");
		assertTrue(chat.received(host.id(), "No home yet, so they stayed put: Player2, Player4, Player5."));
		assertTrue(chat.received(p(1).id(), "Everyone goes home."));

		commands.clear();
		for (int i = 0; i < 40; i++) {
			controller.tick();
		}
		assertTrue(commands.stream().noneMatch(c -> c.contains("ct_seated")), "players at home aren't pulled back to their seats");
		controller.handleAction(host, "{\"a\":\"everyone.square\"}");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("ride " + p(1).id() + " mount")), "the town square seats everyone");
		commands.clear();
		for (int i = 0; i < 40; i++) {
			controller.tick();
		}
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_seated")), "and they're kept seated again during nominations");
	}

	@Test
	void theStorytellerGivesBackAGhostVote() {
		controller.next(host);
		controller.kill(host, "Player3");
		controller.handleAction(host, "{\"a\":\"ghostvote.give\",\"seat\":3}");
		assertEquals("Player3 still has their ghost vote.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		controller.nominate(host, "Player1", "Player2");
		controller.vote(p(3), true);
		controller.closeVote(host);
		assertFalse(chat.lastState(p(1).id()).getAsJsonArray("seats").get(2).getAsJsonObject().get("ghost").getAsBoolean(), "spent");
		controller.handleAction(host, "{\"a\":\"ghostvote.give\",\"seat\":3}");
		assertTrue(chat.lastState(p(1).id()).getAsJsonArray("seats").get(2).getAsJsonObject().get("ghost").getAsBoolean());
		assertTrue(chat.received(p(1).id(), "Player3 has their ghost vote back."), "public");
		controller.handleAction(host, "{\"a\":\"ghostvote.give\",\"seat\":1}");
		assertEquals("Player1 is alive; only dead players have a ghost vote.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	@Test
	void seatsAndHomesAreReadAndWrittenWithGapsAndBadEntriesAreSkipped() throws IOException {
		Path file = config.resolve("places").resolve(Settings.FILE_NAME);
		Files.createDirectories(file.getParent());
		Files.writeString(file, """
			{"circle": {"placed": true, "x": 0.5, "y": 64, "z": 0.5,
			  "seats": [null, {"x": 4.5, "y": 65, "z": 0.5}, {"x": "far"}],
			  "homes": [{"x": 10.5, "y": 70, "z": 10.5}]}}""");
		List<String> problems = new ArrayList<>();
		Settings s = Settings.load(file, problems);
		assertNull(s.circle().seat(0));
		assertEquals(new Settings.Pos(4.5, 65, 0.5), s.circle().seat(1));
		assertNull(s.circle().seat(2));
		assertEquals(1, problems.size());
		assertTrue(problems.getFirst().contains("seats entry 3"));
		assertEquals(new Settings.Pos(10.5, 70, 10.5), s.circle().home(0));
		assertNull(s.circle().home(4));
		assertEquals(s, Settings.parse(s.toJson(), new ArrayList<>()), "saving and loading keeps them");
		assertEquals(List.of(), Settings.parse("{\"circle\": {\"placed\": true}}", new ArrayList<>()).circle().seats(), "old files have none");
	}

	@Test
	void theStorytellerAndPeopleWatchingFollowAPlayerButPlayersCant() {
		controller.handleAction(host, "{\"a\":\"follow\",\"seat\":2}");
		assertEquals(2, chat.lastState(host.id()).get("following").getAsInt());
		assertTrue(chat.received(host.id(), "You're following Player2. They glow for you."));
		assertEquals(p(2).id().toString(), chat.lastState(host.id()).getAsJsonArray("seats").get(1).getAsJsonObject().get("uuid").getAsString(),
			"the client finds the player to make glow by their UUID");
		assertEquals(p(3).id().toString(), chat.lastState(p(1).id()).getAsJsonArray("seats").get(2).getAsJsonObject().get("uuid").getAsString(),
			"players see who sits where too, for the faces");
		controller.handleAction(host, "{\"a\":\"follow\",\"seat\":2}");
		assertTrue(chat.lastState(host.id()).get("following").isJsonNull(), "the same seat again stops");

		controller.handleAction(p(1), "{\"a\":\"follow\",\"seat\":2}");
		assertTrue(chat.texts(p(1).id(), Line.Kind.ERROR).getLast().startsWith("Players can't follow others"));

		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		controller.requestState(passerby);
		controller.handleAction(passerby, "{\"a\":\"follow\",\"seat\":4}");
		assertEquals(4, chat.lastState(passerby.id()).get("following").getAsInt());
		assertEquals(5, chat.lastState(passerby.id()).getAsJsonArray("seats").size(), "the lobby shows the circle");
	}
}
