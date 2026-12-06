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

/** Seats and homes anywhere on the map, the town square, and following a player. */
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

	private void standAt(double x, double y, double z, float yaw) {
		hostAt = new Players.Location("minecraft:overworld", x, y, z, yaw);
	}

	private Settings saved() {
		return Settings.load(config.resolve(Settings.FILE_NAME), new ArrayList<>());
	}

	@Test
	void aSeatCanBeAnywhereAndTheCircleIsBuiltWithIt() {
		standAt(10.2, 70.9, -4.7);
		commands.clear();
		controller.handleAction(host, "{\"a\":\"place.seat\",\"seat\":2}");
		assertTrue(chat.received(host.id(), "Seat 2 is here now (Player2 sits in it)."));
		assertEquals(new Settings.Pos(10.5, 70, -4.5), saved().circle().seat(1), "saved to settings.json");
		assertNull(saved().circle().seat(0), "the other seats stay on the circle");
		assertTrue(commands.stream().anyMatch(c -> c.contains("summon minecraft:cushion 10.5 70.28 -4.5") && c.contains("\"ct_s2\"")),
			"the cushion is where the Storyteller stood, on the seat of its chair");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as " + p(2).id()
			+ " unless entity @s[tag=ct_seated] in minecraft:overworld run tp @s 10.5 70.53 -4.5 ")), "and the player sits there");
		// The long hand turns towards that seat: from the centre (0.5, 0.5) towards (10.5, -4.5).
		controller.next(host); // nominations happen by day
		controller.nominate(host, "Player1", "Player2");
		for (int i = 0; i < 30; i++) {
			controller.tick();
		}
		String expected = CircleStage.num(CircleStage.yawToward(10, -5));
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute in minecraft:overworld run tp @e[tag=ct_hand") && c.endsWith(" " + expected + " 0")),
			"the hand points at the seat's real place");

		controller.handleAction(host, "{\"a\":\"place.auto\"}");
		assertFalse(saved().circle().hasCustomSeats());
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
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("No seat has a home yet"));

		// A home spot keeps the way the Storyteller looks as they set it: west, then south-east.
		standAt(30.3, 66, 30.8, 90);
		controller.handleAction(host, "{\"a\":\"place.home\",\"seat\":1}");
		assertTrue(chat.received(host.id(), "Seat 1's home spot is here: whoever sits in seat 1 is sent here, looking the way you look now."));
		standAt(-20, 70, 5, -45.4f);
		controller.handleAction(host, "{\"a\":\"place.home\",\"seat\":3}");
		assertEquals(90f, saved().circle().home(0).yaw(), "kept with the spot");
		assertEquals(315f, saved().circle().home(2).yaw(), "in whole degrees, from 0 to 359");
		controller.next(host); // day
		controller.startNominations(host);
		commands.clear();
		controller.handleAction(host, "{\"a\":\"everyone.home\"}");
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + p(1).id() + " 30.5 66 30.5 90 0"), commands.toString());
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + p(3).id() + " -19.5 70 5.5 315 0"), "they arrive looking that way");
		assertFalse(commands.stream().anyMatch(c -> c.contains("tp " + p(2).id())), "no home: stays put");
		assertTrue(chat.received(host.id(), "These seats have no home spot, so their players stayed put: 2 (Player2), 4 (Player4), 5 (Player5)."));
		assertTrue(chat.received(p(1).id(), "Everyone goes home."));

		// Whoever takes a seat while everyone is at home is sent to its home, looking the same way.
		Actor newcomer = new Actor(UUID.randomUUID(), "Newcomer", false);
		controller.substitute(host, "Player3", newcomer.id(), newcomer.name());
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + newcomer.id() + " -19.5 70 5.5 315 0"), commands.toString());

		commands.clear();
		for (int i = 0; i < 40; i++) {
			controller.tick();
		}
		assertTrue(commands.stream().noneMatch(c -> c.contains("ct_seated")), "players at home aren't pulled back to their seats");
		controller.handleAction(host, "{\"a\":\"everyone.square\"}");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as " + p(1).id() + " unless entity @s[tag=ct_seated] run ride @s mount")), "the town square seats everyone");
		commands.clear();
		for (int i = 0; i < 40; i++) {
			controller.tick();
		}
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_seated")), "and they're kept seated again during nominations");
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
