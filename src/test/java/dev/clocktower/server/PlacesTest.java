package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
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

/** Seats and homes anywhere on the map, the town square, and following a player. */
class PlacesTest {
	private FakeMessenger chat;
	private Controller controller;
	private final Commands commands = new Commands();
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
		controller.attachStage(new RecordingStage(controller.settings(), commands));
		controller.attachFiles(config.resolve(Settings.FILE_NAME), config.resolve(Settings.WORLD_FILE_NAME));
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
			controller.assign(host, chat.seat(p.name()), CHARACTERS[i - 1]);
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

	private Settings saved() throws IOException {
		return Settings.defaults().withWorldJson(Files.readString(config.resolve(Settings.WORLD_FILE_NAME)), new ArrayList<>());
	}

	@Test
	void aSeatCanBeAnywhereAndTheCircleIsBuiltWithIt() throws IOException {
		standAt(10.2, 70.9, -4.7);
		commands.clear();
		controller.handleAction(host, new Action.SetTownSpot("seat", 1, false));
		assertTrue(chat.received(host.id(), "Seat 2 is here now."));
		assertEquals(new Settings.Pos(10.5, 70, -4.5), saved().circle().seat(1), "saved with the world");
		assertNull(saved().circle().seat(0), "the other seats stay on the circle");
		assertTrue(commands.stream().anyMatch(c -> c.contains("summon minecraft:cushion 10.5 70.28 -4.5") && c.contains("\"ct_s2\"")),
			"the cushion is where the Storyteller stood, on the seat of its chair");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as " + p(2).id()
			+ " unless entity @s[tag=ct_seated] in minecraft:overworld run tp @s 10.5 70.53 -4.5 ")), "and the player sits there");
		// The long hand turns towards that seat: from the centre (0.5, 0.5) towards (10.5, -4.5).
		controller.next(host); // nominations happen by day
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		for (int i = 0; i < 30; i++) {
			controller.tick();
		}
		String expected = CircleStage.num(CircleStage.yawToward(10, -5));
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute in minecraft:overworld run tp @e[tag=ct_hand") && c.endsWith(" " + expected + " 0")),
			"the hand points at the seat's real place");

		controller.handleAction(host, new Action.SeatsOnCircle());
		assertFalse(saved().circle().hasCustomSeats());
	}

	@Test
	void aSeatNearerTheMiddleThanTheCircleShortensTheClocksHands() {
		// Two blocks east of the middle (0.5, 0.5), where the other seats are three blocks away.
		standAt(2.7, 64, 0.2);
		commands.clear();
		controller.handleAction(host, new Action.SetTownSpot("seat", 1, false));
		List<String> hands = commands.summons("ct_hand");
		assertEquals(1, hands.size(), "the clock is laid again with the circle");
		assertTrue(hands.getFirst().endsWith("translation:[0f,0f,0.5f],scale:[1f,1f,1f]}}"), "the long hand stops a block short of that seat: " + hands);
	}

	@Test
	void seatsAndHomesMustBeInTheCirclesDimension() {
		hostAt = new Players.Location("minecraft:the_nether", 1, 64, 1);
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("A home must be in the same dimension"));
	}

	@Test
	void everyoneGoesHomeAndIsNotKeptSeatedUntilTheTownSquare() throws IOException {
		controller.handleAction(host, new Action.EveryoneHome());
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("No seat has a home yet"));

		// A home spot keeps the way the Storyteller looks as they set it: west, then south-east.
		standAt(30.3, 66, 30.8, 90);
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		assertTrue(chat.received(host.id(), "Seat 1's home spot is here: its player is sent here, looking the way you look now."));
		standAt(-20, 70, 5, -45.4f);
		controller.handleAction(host, new Action.SetTownSpot("home", 2, false));
		assertEquals(90f, saved().circle().home(0).yaw(), "kept with the spot");
		assertEquals(315f, saved().circle().home(2).yaw(), "in whole degrees, from 0 to 359");
		controller.next(host); // day
		controller.startNominations(host);
		commands.clear();
		controller.handleAction(host, new Action.EveryoneHome());
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + p(1).id() + " 30.5 66 30.5 90 0"), commands.toString());
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + p(3).id() + " -19.5 70 5.5 315 0"), "they arrive looking that way");
		assertFalse(commands.stream().anyMatch(c -> c.contains("tp " + p(2).id())), "no home: stays put");
		assertTrue(chat.received(host.id(), "These seats have no home spot, so their players stayed put: 2 (Player2), 4 (Player4), 5 (Player5)."));
		assertTrue(chat.received(p(1).id(), "Everyone goes home."));

		// Whoever takes a seat while everyone is at home is sent to its home, looking the same way.
		Actor newcomer = new Actor(UUID.randomUUID(), "Newcomer", false);
		controller.substitute(host, chat.seat("Player3"), newcomer.id(), newcomer.name());
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + newcomer.id() + " -19.5 70 5.5 315 0"), commands.toString());

		commands.clear();
		for (int i = 0; i < 40; i++) {
			controller.tick();
		}
		assertTrue(commands.stream().noneMatch(c -> c.contains("ct_seated")), "players at home aren't pulled back to their seats");
		controller.handleAction(host, new Action.SeatEveryone());
		assertFalse(commands.seating(p(1).id()).isEmpty(), "the town square seats everyone");
		commands.clear();
		for (int i = 0; i < 40; i++) {
			controller.tick();
		}
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_seated")), "and they're kept seated again during nominations");
	}

	@Test
	void aSeatsPlaceOrTheCircleSetWhileEveryoneIsAtHomeMovesNobody() {
		// Every seat has a home but seat 5: its player stays put in the circle, seated, when everyone goes home.
		for (int i = 0; i < 4; i++) {
			standAt(20 + 4 * i, 64, 20, 0);
			controller.handleAction(host, new Action.SetTownSpot("home", i, false));
		}
		controller.handleAction(host, new Action.SeatEveryone());
		controller.handleAction(host, new Action.EveryoneHome());
		assertTrue(chat.received(host.id(), "These seats have no home spot, so their players stayed put: 5 (Player5)."));

		commands.clear();
		standAt(10.2, 70.9, -4.7);
		controller.handleAction(host, new Action.SetTownSpot("seat", 1, false));
		assertTrue(commands.stream().anyMatch(c -> c.contains("summon minecraft:cushion 10.5 70.28 -4.5") && c.contains("\"ct_s2\"")),
			"seat 2 is where the Storyteller stood");
		for (Actor player : players) {
			assertEquals(List.of(), commands.matching(player.id().toString()), player.name() + " isn't moved by the seat");
		}

		commands.clear();
		standAt(-6, 64, 3);
		controller.handleAction(host, new Action.BuildCircleHere());
		assertTrue(commands.stream().anyMatch(c -> c.contains("summon minecraft:cushion -5.5 64.28 0.5") && c.contains("\"ct_s1\"")),
			"the circle is round where the Storyteller stands now");
		for (Actor player : players) {
			assertEquals(List.of(), commands.matching(player.id().toString()), player.name() + " isn't moved by the circle");
		}

		controller.handleAction(host, new Action.SeatEveryone());
		for (Actor player : players) {
			assertFalse(commands.seating(player.id()).isEmpty(), "the town square seats " + player.name());
		}
	}

	@Test
	void theStorytellerAndPeopleWatchingFollowAPlayerButPlayersCant() {
		controller.handleAction(host, new Action.Follow(2));
		assertEquals(2, chat.lastState(host.id()).following());
		assertTrue(chat.received(host.id(), "You're following Player2. They glow for you."));
		assertEquals(p(2).id().toString(), chat.lastState(host.id()).seats().get(1).uuid(),
			"the client finds the player to make glow by their UUID");
		assertEquals(p(3).id().toString(), chat.lastState(p(1).id()).seats().get(2).uuid(),
			"players see who sits where too, for the faces");
		controller.handleAction(host, new Action.Follow(2));
		assertNull(chat.lastState(host.id()).following(), "the same seat again stops");

		controller.handleAction(p(1), new Action.Follow(2));
		assertTrue(chat.texts(p(1).id(), Line.Kind.ERROR).getLast().startsWith("Players can't follow others"));

		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		controller.requestState(passerby);
		controller.handleAction(passerby, new Action.Follow(4));
		assertEquals(4, chat.lastState(passerby.id()).following());
		assertEquals(5, chat.lastState(passerby.id()).seats().size(), "the lobby shows the circle");
	}

	@Test
	void aFollowWithNoSeatStopsFollowing() {
		controller.handleAction(host, new Action.Follow(null));
		assertNull(chat.lastState(host.id()).following(), "nobody is followed");
		controller.handleAction(host, new Action.Follow(2));
		controller.handleAction(host, new Action.Follow(null));
		assertNull(chat.lastState(host.id()).following());
		assertEquals("You stopped following.", chat.texts(host.id(), Line.Kind.FEEDBACK).getLast());
	}
}
