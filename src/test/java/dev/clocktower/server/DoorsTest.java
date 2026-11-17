package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Doors: a home has a spot players are sent to and, apart from it, a door. Walking through a door puts someone in
 * that place's private voice group and walking back out takes them out: homes at night, public places by day.
 */
class DoorsTest {
	private static final String WORLD = "minecraft:overworld";

	private FakeMessenger chat;
	private Controller controller;
	private final VoiceTest.FakeVoice voice = new VoiceTest.FakeVoice();
	private final List<String> commands = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	/** Where everyone stands; the test moves them. */
	private final Map<UUID, Players.Location> at = new HashMap<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@TempDir
	Path config;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), commands::add), config.resolve(Settings.FILE_NAME));
		controller.attachVoice(voice);
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return Optional.ofNullable(at.get(id));
			}
		}, null);
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), CHARACTERS[i - 1]);
			voice.connected.add(p.id());
			stand(p, 0.5, 0.5);
		}
		voice.connected.add(host.id());
		stand(host, 0.5, 0.5);
		controller.setCircle(host, WORLD, 0, 64, 0);

		// Player1's house: its door at 20.5, 17.5 with the house to the south of it; they are sent to 20.5, 20.5.
		look(host, 20.5, 20.5, 0);
		controller.handleAction(host, "{\"a\":\"place.home\",\"seat\":1}");
		look(host, 20.5, 17.5, 0);
		controller.handleAction(host, "{\"a\":\"place.door\",\"seat\":1}");
		// The graveyard: its door at -30.5, 5.5, with the graveyard to the west.
		look(host, -30.5, 5.5, 90);
		controller.handleAction(host, "{\"a\":\"place.add\",\"name\":\"Graveyard\"}");
		stand(host, 0.5, 0.5);
		controller.start(host); // the first night
		controller.tick();
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private void stand(Actor who, double x, double z) {
		at.put(who.id(), new Players.Location(WORLD, x, 64, z));
	}

	private void look(Actor who, double x, double z, float yaw) {
		at.put(who.id(), new Players.Location(WORLD, x, 64, z, yaw));
	}

	/** Walks someone to a spot in steps of half a block, a tick each. */
	private void walk(Actor who, double x, double z) {
		Players.Location from = at.get(who.id());
		int steps = (int) Math.ceil(Math.max(Math.abs(x - from.x()), Math.abs(z - from.z())) / 0.5);
		for (int i = 1; i <= steps; i++) {
			stand(who, from.x() + (x - from.x()) * i / steps, from.z() + (z - from.z()) * i / steps);
			controller.tick();
		}
	}

	/** Puts someone outside Player1's door without walking (a first tick there, so the next step is a walk). */
	private void outsidePlayer1sDoor(Actor who) {
		stand(who, 20.5, 16.0);
		controller.handleAction(host, "{\"a\":\"everyone.square\"}");
		controller.tick();
		controller.tick();
	}

	// ------------------------------------------------------------ the doorway itself

	@Test
	void aStepThroughTheDoorwayGoesInOrOutAndNothingElseDoes() {
		Settings.Door door = new Settings.Door(10.5, 64, 9.5, "south", 1);
		Players.Location outside = new Players.Location(WORLD, 10.5, 64, 8.9);
		Players.Location inside = new Players.Location(WORLD, 10.5, 64, 10.1);
		assertEquals(Doors.Crossing.IN, Doors.crossing(door, outside, inside));
		assertEquals(Doors.Crossing.OUT, Doors.crossing(door, inside, outside));
		assertEquals(Doors.Crossing.NONE, Doors.crossing(door, outside, new Players.Location(WORLD, 10.5, 64, 9.3)), "not through yet");
		// Round the side of the house, or over its roof, is not through its door.
		assertEquals(Doors.Crossing.NONE, Doors.crossing(door, new Players.Location(WORLD, 12.5, 64, 8.9), new Players.Location(WORLD, 12.5, 64, 10.1)));
		assertEquals(Doors.Crossing.NONE, Doors.crossing(door, new Players.Location(WORLD, 10.5, 70, 8.9), new Players.Location(WORLD, 10.5, 70, 10.1)));
		// A wider doorway reaches further to the sides.
		Settings.Door wide = new Settings.Door(10.5, 64, 9.5, "south", 3);
		assertEquals(Doors.Crossing.IN, Doors.crossing(wide, new Players.Location(WORLD, 11.9, 64, 8.9), new Players.Location(WORLD, 11.9, 64, 10.1)));
		// Shuffling about in the doorway flips nothing.
		assertEquals(Doors.Crossing.NONE, Doors.crossing(door, new Players.Location(WORLD, 10.5, 64, 9.4), new Players.Location(WORLD, 10.5, 64, 9.6)));
		// A teleport is not a walk, and another dimension is another place.
		assertEquals(Doors.Crossing.NONE, Doors.crossing(door, new Players.Location(WORLD, 10.5, 64, 5), new Players.Location(WORLD, 10.5, 64, 15)));
		assertEquals(Doors.Crossing.NONE, Doors.crossing(door, new Players.Location("minecraft:the_nether", 10.5, 64, 8.9), inside));
		// The house is on the side the Storyteller looked at as they stood in the doorway.
		assertEquals("south", Doors.sideFacing(0));
		assertEquals("west", Doors.sideFacing(90));
		assertEquals("north", Doors.sideFacing(180));
		assertEquals("north", Doors.sideFacing(-180));
		assertEquals("east", Doors.sideFacing(-90));
		assertEquals("south", Doors.sideFacing(40));
	}

	// ------------------------------------------------------------ homes at night

	@Test
	void atNightWalkingIntoAHomePutsYouInItsGroupAndWalkingOutTakesYouOut() {
		outsidePlayer1sDoor(p(1));
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()));
		walk(p(1), 20.5, 19.0);
		assertEquals("Seat 1's home (Player1)", voice.groupName(p(1).id()));
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as " + p(1).id() + " run title @s actionbar") && c.contains("Seat 1's home (Player1): only those inside hear you")));

		// A visitor walks in: the two of them are in the same group. The Storyteller too.
		outsideOnly(p(2));
		walk(p(2), 20.5, 19.0);
		assertEquals(voice.groupOf(p(1).id()), voice.groupOf(p(2).id()));
		outsideOnly(host);
		walk(host, 20.5, 19.0);
		assertEquals(voice.groupOf(p(1).id()), voice.groupOf(host.id()));

		// The visitor walks out again: back in the open; the owner stays.
		walk(p(2), 20.5, 16.0);
		assertEquals(Optional.empty(), voice.groupOf(p(2).id()));
		assertEquals("Seat 1's home (Player1)", voice.groupName(p(1).id()));
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as " + p(2).id() + " run title @s actionbar") && c.contains("You are back in the open")));
	}

	/** Stands someone outside Player1's door (a tick there first, so the walk that follows is a walk). */
	private void outsideOnly(Actor who) {
		stand(who, 20.5, 16.0);
		controller.tick();
		controller.tick();
	}

	@Test
	void byDayAHomeIsOnlyAHouseAndThePublicPlacesArePrivate() {
		controller.next(host); // day 1
		outsideOnly(p(1));
		walk(p(1), 20.5, 19.0);
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()), "they can walk in, but nobody is private at home by day");

		// The graveyard, by day: whoever walks in is in its group with whoever else is in there.
		stand(p(2), -29.0, 5.5);
		stand(p(3), -29.0, 5.5);
		controller.tick();
		controller.tick();
		walk(p(2), -32.0, 5.5);
		walk(p(3), -32.0, 5.5);
		assertEquals("Graveyard", voice.groupName(p(2).id()));
		assertEquals(voice.groupOf(p(2).id()), voice.groupOf(p(3).id()));
		walk(p(3), -29.0, 5.5);
		assertEquals(Optional.empty(), voice.groupOf(p(3).id()));
	}

	@Test
	void whenNightFallsAndDayBreaksThoseAlreadyInsideChangeGroup() {
		controller.next(host); // day 1
		outsideOnly(p(1));
		walk(p(1), 20.5, 19.0);
		stand(p(2), -29.0, 5.5);
		controller.tick();
		controller.tick();
		walk(p(2), -32.0, 5.5);
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()));
		assertEquals("Graveyard", voice.groupName(p(2).id()));

		controller.next(host); // night 2: nobody was sent anywhere
		assertEquals("Seat 1's home (Player1)", voice.groupName(p(1).id()), "at home already when night fell");
		assertEquals(Optional.empty(), voice.groupOf(p(2).id()), "the graveyard is no private place at night");

		controller.next(host); // day 2
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()));
		assertEquals("Graveyard", voice.groupName(p(2).id()), "still in there as day breaks");
	}

	// ------------------------------------------------------------ the Storyteller's teleports

	@Test
	void everyoneHomePutsThemInsideAndTheTownSquareBringsThemOut() {
		controller.handleAction(host, "{\"a\":\"everyone.home\"}");
		assertEquals("Seat 1's home (Player1)", voice.groupName(p(1).id()));
		assertEquals("Seat 2's home (Player2)", voice.groupName(p(2).id()), "with no home spot they stay put, but are at home all the same");
		assertNotEquals(voice.groupOf(p(1).id()), voice.groupOf(p(2).id()), "each alone: nobody hears anyone");
		assertEquals(Optional.empty(), voice.groupOf(host.id()), "the Storyteller stays out");
		// Sent there, not walked: but walking out of the door still takes them out.
		stand(p(1), 20.5, 20.5);
		controller.tick();
		controller.tick();
		walk(p(1), 20.5, 16.0);
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()));

		controller.handleAction(host, "{\"a\":\"everyone.square\"}");
		for (Actor p : players) {
			assertEquals(Optional.empty(), voice.groupOf(p.id()), "the town square takes everyone out of their groups");
		}
	}

	@Test
	void theStorytellerTeleportingToAPlayerAtHomeLandsOnTheHomeSpotAndJoinsThem() {
		controller.handleAction(host, "{\"a\":\"everyone.home\"}");
		stand(p(1), 21.5, 22.5); // they have walked about inside their house
		commands.clear();
		controller.handleAction(host, "{\"a\":\"tp\",\"seat\":1}");
		assertTrue(commands.contains("execute in " + WORLD + " run tp " + host.id() + " 20.5 64 20.5"), commands.toString());
		assertEquals(voice.groupOf(p(1).id()), voice.groupOf(host.id()), "and is in their home's group");
		assertTrue(chat.texts(host.id()).getLast().contains("seat 1's home, with Player1"), chat.texts(host.id()).getLast());

		// A player out in the open is visited where they stand, and the Storyteller is out of the home's group.
		stand(p(3), 5.5, 7.5);
		commands.clear();
		controller.handleAction(host, "{\"a\":\"everyone.square\"}");
		controller.handleAction(host, "{\"a\":\"tp\",\"seat\":3}");
		assertTrue(commands.contains("execute in " + WORLD + " run tp " + host.id() + " 5.5 64 7.5"), commands.toString());
		assertEquals(Optional.empty(), voice.groupOf(host.id()));

		// Someone offline is visited at their home spot, or with no home, at their seat.
		at.remove(p(1).id());
		commands.clear();
		controller.handleAction(host, "{\"a\":\"tp\",\"seat\":1}");
		assertTrue(commands.contains("execute in " + WORLD + " run tp " + host.id() + " 20.5 64 20.5"), commands.toString());
		at.remove(p(3).id());
		commands.clear();
		controller.handleAction(host, "{\"a\":\"tp\",\"seat\":3}");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute in " + WORLD + " run tp " + host.id() + " ")), "by their seat");
		assertTrue(chat.received(host.id(), "Player3 is offline: you're at their seat."));
	}

	@Test
	void aTeleportTheModDidNotMakeTakesSomeoneOutOfWhereTheyWere() {
		outsideOnly(p(1));
		walk(p(1), 20.5, 19.0);
		assertEquals("Seat 1's home (Player1)", voice.groupName(p(1).id()));
		stand(p(1), 300.5, 300.5); // a command, a respawn
		controller.tick();
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()));
	}

	// ------------------------------------------------------------ checking them

	@Test
	void theDoorsCanBeShownAndMarkThemselvesForAWhile() {
		commands.clear();
		controller.handleAction(host, "{\"a\":\"doors.show\"}");
		assertEquals(4, commands.stream().filter(c -> c.contains("\"ct_door_mark\"")).count(), "a name and \"inside\" for each of the two doors");
		assertTrue(commands.stream().anyMatch(c -> c.contains("Seat 1's door")) && commands.stream().anyMatch(c -> c.contains("Graveyard")));
		for (int i = 0; i <= CircleStage.DOOR_SHOWN_TICKS; i++) {
			controller.tick();
		}
		assertTrue(commands.contains("kill @e[tag=ct_door_mark]"));
	}

	@Test
	void withoutVoiceChatWalkingThroughDoorsDoesNothingAndBreaksNothing() {
		controller.attachVoice(VoiceGroups.NONE);
		outsideOnly(p(1));
		commands.clear();
		walk(p(1), 20.5, 19.0);
		assertTrue(commands.stream().noneMatch(c -> c.contains("actionbar")), "nothing to say");
		// The grimoire still knows they are in there.
		assertEquals("home:1", chat.lastState(host.id()) == null ? null : seatInside(1));
	}

	private String seatInside(int seat) {
		controller.requestState(host);
		var json = chat.lastState(host.id()).getAsJsonArray("seats").get(seat - 1).getAsJsonObject().get("inside");
		return json.isJsonNull() ? null : json.getAsString();
	}
}
