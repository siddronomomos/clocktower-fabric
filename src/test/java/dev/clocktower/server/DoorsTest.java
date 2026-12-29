package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Doors: a home has a spot players are sent to and, apart from it, a door. Walking through a door puts someone in
 * that place's private voice group and walking back out takes them out: homes at night, public places by day.
 */
class DoorsTest {
	private static final String WORLD = "minecraft:overworld";

	private FakeMessenger chat;
	private Controller controller;
	private final VoiceTest.FakeVoice voice = new VoiceTest.FakeVoice();
	private final Commands commands = new Commands();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	/** Where everyone stands; the test moves them. */
	private final Map<UUID, Players.Location> at = new HashMap<>();
	/** The blocks of the test's world that are solid ("x,y,z"): walls and roofs. The ground is flat, its top at 64. */
	private final Set<String> solid = new HashSet<>();
	/** Whether Minecraft's locator bar is on in the test's world. */
	private boolean locatorBar;
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new RecordingStage(controller.settings(), commands));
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

			@Override
			public boolean fits(String dimension, double x, double y, double z) {
				// A person is 0.6 wide and 1.8 high.
				for (int bx = (int) Math.floor(x - 0.3); bx <= (int) Math.floor(x + 0.3); bx++) {
					for (int by = (int) Math.floor(y + 0.001); by <= (int) Math.floor(y + 1.8); by++) {
						for (int bz = (int) Math.floor(z - 0.3); bz <= (int) Math.floor(z + 0.3); bz++) {
							if (solid.contains(bx + "," + by + "," + bz)) {
								return false;
							}
						}
					}
				}
				return true;
			}

			@Override
			public boolean hasFloor(String dimension, double x, double y, double z) {
				return y < 64.5;
			}

			@Override
			public boolean solidAt(String dimension, double x, double y, double z) {
				return solid.contains((int) Math.floor(x) + "," + (int) Math.floor(y) + "," + (int) Math.floor(z));
			}

			@Override
			public boolean locatorBarOn() {
				return locatorBar;
			}
		}, null);
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, chat.seat(p.name()), CHARACTERS[i - 1]);
			voice.connected.add(p.id());
			stand(p, 0.5, 0.5);
		}
		voice.connected.add(host.id());
		stand(host, 0.5, 0.5);
		controller.setCircle(host, WORLD, 0, 64, 0);

		// Player1's house: its door at 20.5, 17.5 with the house to the south of it; they are sent to 20.5, 20.5.
		look(host, 20.5, 20.5, 0);
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		look(host, 20.5, 17.5, 0);
		controller.handleAction(host, new Action.SetTownSpot("door", 0, false));
		// The graveyard: its door at -30.5, 5.5, with the graveyard to the west.
		look(host, -30.5, 5.5, 90);
		controller.handleAction(host, new Action.AddPlace("Graveyard"));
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

	/** A wall two blocks high over these blocks of the ground (x and z from one corner to the other). */
	private void wall(int x1, int z1, int x2, int z2) {
		for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
			for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
				solid.add(x + ",64," + z);
				solid.add(x + ",65," + z);
			}
		}
	}

	/** The command that teleports the Storyteller to a spot, turned to look along {@code yaw}. */
	private String tp(double x, double z, double yaw) {
		return "execute in " + WORLD + " run tp " + host.id() + " " + CircleStage.num(x) + " 64 " + CircleStage.num(z) + " " + CircleStage.num(yaw) + " 0";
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
		controller.handleAction(host, new Action.SeatEveryone());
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

	/** Last night's deaths are shown one after another to those they are about, while everyone else stays at home. */
	@Test
	void whoeverIsInAPrivatePlaceIsInItUntilTheirOwnShowTakesThem() {
		controller.handleAction(host, new Action.EveryoneHome());
		controller.kill(host, chat.seat("Player2"));
		controller.kill(host, chat.seat("Player3"));
		controller.next(host); // day 1
		for (int i = 0; i < 30; i++) {
			controller.tick();
		}
		stand(p(3), -29.0, 5.5);
		controller.tick();
		controller.tick();
		walk(p(3), -32.0, 5.5);
		assertEquals("Graveyard", voice.groupName(p(3).id()));
		controller.handleAction(host, new Action.ShowNightDeaths());
		for (int i = 0; i < 20; i++) {
			controller.tick();
		}
		assertEquals("Graveyard", voice.groupName(p(3).id()), "Player2's death is being shown, theirs is still to come");
		walk(p(3), -29.0, 5.5);
		assertEquals(Optional.empty(), voice.groupOf(p(3).id()), "they are free to walk out");
		walk(p(3), -32.0, 5.5);
		assertEquals("Graveyard", voice.groupName(p(3).id()));
		for (int i = 0; i < Commands.NEXT_DEATH + NightDeath.NIGHT_END; i++) {
			controller.tick();
		}
		assertEquals(Optional.empty(), voice.groupOf(p(3).id()), "their show has put them in their home");
	}

	// ------------------------------------------------------------ the Storyteller's teleports

	@Test
	void withTheLocatorBarOnTheStorytellerIsToldOnceAsEveryoneGoesHome() {
		controller.handleAction(host, new Action.EveryoneHome());
		assertFalse(chat.texts(host.id()).stream().anyMatch(t -> t.contains("locator bar")), "off: nothing to say");
		locatorBar = true;
		controller.handleAction(host, new Action.EveryoneHome());
		Line said = chat.lines(host.id()).stream().filter(l -> l.text().contains("locator bar")).findFirst().orElseThrow();
		assertEquals("/gamerule minecraft:locator_bar false", said.clickCommand());
		assertTrue(said.suggest(), "the command is put in their chat box: theirs to send");
		assertFalse(chat.texts(p(1).id()).stream().anyMatch(t -> t.contains("locator bar")), "the Storyteller alone is told");
		controller.handleAction(host, new Action.EveryoneHome());
		assertEquals(1, chat.lines(host.id()).stream().filter(l -> l.text().contains("locator bar")).count(), "once a game");
	}

	@Test
	void theStorytellersGrimoireIsToldWhoIsSomewherePrivateAndNobodyElsesIs() {
		controller.handleAction(host, new Action.EveryoneHome());
		var first = seatOf(host, 1);
		assertEquals("home:1", first.inside());
		assertTrue(first.isPrivate(), "at home, at night: the grimoire marks it on their picture");

		// A visitor walks in through Player1's door: in seat 1's home, and that is private too.
		outsideOnly(p(2));
		walk(p(2), 20.5, 19.0);
		assertEquals("home:1", seatOf(host, 2).inside());
		assertTrue(seatOf(host, 2).isPrivate());
		// Out again: in the open, nothing to mark.
		walk(p(2), 20.5, 16.0);
		assertNull(seatOf(host, 2).inside());
		assertFalse(seatOf(host, 2).isPrivate());

		// By day a home is only a house: whoever is in one is inside it still, but nothing is private about it.
		controller.next(host); // day 1
		assertEquals("home:1", seatOf(host, 1).inside());
		assertFalse(seatOf(host, 1).isPrivate());
		// ...and a public place is private.
		stand(p(3), -29.0, 5.5);
		controller.tick();
		controller.tick();
		walk(p(3), -32.0, 5.5);
		assertTrue(seatOf(host, 3).inside().startsWith("place:"), seatOf(host, 3).toString());
		assertTrue(seatOf(host, 3).isPrivate());

		// No player's grimoire is told any of it.
		for (var seat : chat.lastState(p(1).id()).seats()) {
			assertFalse(seat.inside() != null || seat.isPrivate(), seat.toString());
		}
	}

	private Snapshot.Seat seatOf(Actor whose, int number) {
		return chat.lastState(whose.id()).seats().get(number - 1);
	}

	@Test
	void everyoneHomePutsThemInsideAndTheTownSquareBringsThemOut() {
		controller.handleAction(host, new Action.EveryoneHome());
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

		controller.handleAction(host, new Action.SeatEveryone());
		for (Actor p : players) {
			assertEquals(Optional.empty(), voice.groupOf(p.id()), "the town square takes everyone out of their groups");
		}
	}

	@Test
	void theStorytellerTeleportingToAPlayerAtHomeLandsOnTheHomeSpotAndJoinsThem() {
		controller.handleAction(host, new Action.EveryoneHome());
		stand(p(1), 21.5, 22.5); // they have walked about inside their house
		commands.clear();
		controller.handleAction(host, new Action.TeleportTo(1));
		assertTrue(commands.contains(tp(20.5, 20.5, CircleStage.yawToward(1, 2))), "on the home spot, looking at them: " + commands);
		assertEquals(voice.groupOf(p(1).id()), voice.groupOf(host.id()), "and is in their home's group");
		assertTrue(chat.texts(host.id()).getLast().contains("seat 1's home, with Player1"), chat.texts(host.id()).getLast());

		// A player out in the open is visited where they stand: a step and a half in front of them, looking at them,
		// never on top of them. And the Storyteller is out of the home's group.
		stand(p(3), 5.5, 7.5);
		commands.clear();
		controller.handleAction(host, new Action.SeatEveryone());
		controller.handleAction(host, new Action.TeleportTo(3));
		assertTrue(commands.contains(tp(5.5, 9, 180)), commands.toString());
		assertEquals(Optional.empty(), voice.groupOf(host.id()));

		// Someone offline is visited at their home spot, or with no home, at their seat.
		at.remove(p(1).id());
		commands.clear();
		controller.handleAction(host, new Action.TeleportTo(1));
		assertTrue(commands.contains("execute in " + WORLD + " run tp " + host.id() + " 20.5 64 20.5"), commands.toString());
		at.remove(p(3).id());
		commands.clear();
		controller.handleAction(host, new Action.TeleportTo(3));
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute in " + WORLD + " run tp " + host.id() + " ")), "by their seat");
		assertTrue(chat.received(host.id(), "Player3 is offline: you're at their seat."));
	}

	@Test
	void visitingSomeoneOnTheirHomeSpotTheStorytellerLandsBesideThemAndStaysInsideTheHouse() {
		// A small house: the home spot is one block inside the door.
		look(host, 20.5, 18.5, 0);
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.EveryoneHome());
		look(p(1), 20.5, 18.5, 180); // sent there; they look out of their door
		commands.clear();
		controller.handleAction(host, new Action.TeleportTo(1));
		// In front of them is the doorway, and outside: the Storyteller lands at their side instead, looking at them.
		assertTrue(commands.contains(tp(22, 18.5, 90)), commands.toString());
		assertEquals(voice.groupOf(p(1).id()), voice.groupOf(host.id()));

		// With room in front of them, that is where the Storyteller lands.
		look(p(1), 20.5, 18.5, 0);
		commands.clear();
		controller.handleAction(host, new Action.TeleportTo(1));
		assertTrue(commands.contains(tp(20.5, 20, 180)), commands.toString());
	}

	@Test
	void aWallInFrontOfSomeoneSendsTheStorytellerRoundToTheirSide() {
		controller.handleAction(host, new Action.SeatEveryone());
		look(p(3), 40.5, 40.5, 0);
		wall(38, 41, 42, 42); // two blocks in front of them, and to both sides of that
		commands.clear();
		controller.handleAction(host, new Action.TeleportTo(3));
		assertTrue(commands.contains(tp(39, 40.5, 270)), "beside them, not in the wall: " + commands);

		// Walled in all round: where they stand, as a last resort.
		wall(38, 38, 42, 42);
		solid.remove("40,64,40");
		solid.remove("40,65,40");
		commands.clear();
		controller.handleAction(host, new Action.TeleportTo(3));
		assertTrue(commands.contains("execute in " + WORLD + " run tp " + host.id() + " 40.5 64 40.5"), commands.toString());
	}

	@Test
	void inAPassageOneBlockWideTheStorytellerLandsInItNotInsideThePlayer() {
		controller.handleAction(host, new Action.SeatEveryone());
		// A hallway running north to south, one block wide, closed at its south end; they stand in it, looking askew.
		wall(39, 37, 39, 42);
		wall(41, 37, 41, 42);
		wall(40, 42, 40, 42);
		look(p(3), 40.5, 40.5, 103);
		commands.clear();
		controller.handleAction(host, new Action.TeleportTo(3));
		// (No spot round them, as they lie, has room for a person: the middle of the next block of the hallway has.)
		assertTrue(commands.contains(tp(40.5, 39.5, 0)), "in the hallway, a block from them, looking at them: " + commands);
	}

	@Test
	void someoneSittingInTheCircleIsVisitedFromInFrontOfTheirSeat() {
		controller.handleAction(host, new Action.SeatEveryone());
		CircleStage stage = new CircleStage(controller.settings(), c -> { });
		double[] seat = stage.seatPlace(2, 5);
		// Sitting, a player is lower than the floor their chair stands on.
		at.put(p(3).id(), new Players.Location(WORLD, seat[0], 63.2, seat[2], 0));
		commands.clear();
		controller.handleAction(host, new Action.TeleportTo(3));
		// From the middle of the circle out to the seat.
		double dx = seat[0] - controller.settings().circle().x();
		double dz = seat[2] - controller.settings().circle().z();
		double out = Math.hypot(dx, dz);
		String expected = tp(seat[0] - dx / out * CircleStage.BEFORE_SEAT, seat[2] - dz / out * CircleStage.BEFORE_SEAT,
			CircleStage.yawToward(dx, dz));
		assertTrue(commands.contains(expected), "on the floor inside the circle, looking at them: " + expected + " in " + commands);
	}

	@Test
	void aDoorwayIsMeasuredFromWallToWallWhenItIsSet() {
		// Player2's house has a double door: a gap two blocks wide in its north wall.
		wall(26, 57, 29, 57);
		wall(32, 57, 35, 57);
		look(host, 30.5, 57.5, 0); // in one leaf, looking in
		controller.handleAction(host, new Action.SetTownSpot("door", 1, false));
		Settings.Door door = controller.settings().town().door(1);
		assertEquals(2, door.width(), "both leaves");
		assertEquals(31.0, door.x(), 1e-9, "its middle is between them");
		assertEquals(57.5, door.z(), 1e-9);
		assertTrue(chat.lines(host.id()).stream().anyMatch(l -> l.text().startsWith("Seat 2's door is here, 2 wide; the home is to the south")),
			"a double door says so as it is set: " + chat.lines(host.id()));
		// So whoever walks through the other leaf is noticed too.
		outsideOnly(p(2));
		stand(p(2), 31.6, 56.0);
		controller.tick();
		walk(p(2), 31.6, 59.0);
		assertEquals("Seat 2's home (Player2)", voice.groupName(p(2).id()));

		// In the open (nothing either side), a door is the block the Storyteller stands in; so is a gap too wide to be a doorway.
		assertEquals(1, controller.settings().town().door(0).width());
		wall(40, 57, 43, 57);
		wall(50, 57, 53, 57);
		look(host, 46.5, 57.5, 0);
		controller.handleAction(host, new Action.SetTownSpot("door", 2, false));
		assertEquals(1, controller.settings().town().door(2).width());
		assertEquals(46.5, controller.settings().town().door(2).x(), 1e-9);
		assertTrue(chat.lines(host.id()).stream().anyMatch(l -> l.text().startsWith("Seat 3's door is here; the home is to the south")),
			"a single one says nothing of its width: " + chat.lines(host.id()));
	}

	@Test
	void leavingThroughTheRoofOrGoingFarAwayIsLeavingToo() {
		outsideOnly(p(1));
		walk(p(1), 20.5, 19.5);
		assertEquals("Seat 1's home (Player1)", voice.groupName(p(1).id()));
		// A roof over the house; they fly up through it (a spectator).
		for (int x = 18; x <= 22; x++) {
			for (int z = 18; z <= 24; z++) {
				solid.add(x + ",68," + z);
			}
		}
		for (double y = 64.5; y <= 70; y += 0.5) {
			at.put(p(1).id(), new Players.Location(WORLD, 20.5, y, 19.5));
			controller.tick();
		}
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()), "out, the moment their head was in the roof");

		// Out by a way the mod can't see (a back door): once they are far from the door, they aren't inside any more.
		outsideOnly(p(2));
		walk(p(2), 20.5, 19.5);
		assertEquals("Seat 1's home (Player1)", voice.groupName(p(2).id()));
		walk(p(2), 20.5, 17.5 + Town.LEFT_BEHIND - 1);
		assertEquals("Seat 1's home (Player1)", voice.groupName(p(2).id()), "a long house is still the house");
		walk(p(2), 20.5, 17.5 + Town.LEFT_BEHIND + 1);
		assertEquals(Optional.empty(), voice.groupOf(p(2).id()));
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
		controller.handleAction(host, new Action.ShowDoors());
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
		return chat.lastState(host.id()).seats().get(seat - 1).inside();
	}
}
