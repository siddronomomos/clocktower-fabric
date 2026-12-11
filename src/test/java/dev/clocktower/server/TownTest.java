package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Game;
import dev.clocktower.core.Seat;
import dev.clocktower.core.script.Script;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The town on its own, without a controller: the test moves people, turns the clock and tells the town what happened,
 * so what a door does on a given tick can be seen. ({@link DoorsTest} plays doors through whole games.)
 */
class TownTest {
	private static final String WORLD = "minecraft:overworld";
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	private final Map<UUID, Players.Location> at = new HashMap<>();
	private final VoiceTest.FakeVoice voice = new VoiceTest.FakeVoice();
	/** Where the town teleported people: the test moves them there when it chooses, as a command can land late. */
	private final Map<UUID, Players.Location> sentTo = new HashMap<>();
	/** The lines the town showed over people's hotbars. */
	private final List<String> hotbar = new ArrayList<>();
	private final UUID storyteller = UUID.randomUUID();
	private final List<UUID> players = new ArrayList<>();
	private long ticks;
	private Game game;
	private Town town;

	@BeforeEach
	void setUp() {
		ServerData data = ServerData.builtInOnly();
		Script tb = data.script("tb").orElseThrow();
		game = new Game();
		game.setNightOrderSheet(data.nightOrder());
		game.useScript(tb);
		for (int i = 0; i < CHARACTERS.length; i++) {
			UUID id = UUID.randomUUID();
			Seat seat = game.addPlayer(id.toString(), "Player" + (i + 1));
			game.assignCharacter(seat.id(), tb.find(CHARACTERS[i]).orElseThrow());
			players.add(id);
			voice.connected.add(id);
			stand(id, 0.5, 0.5);
		}
		voice.connected.add(storyteller);
		stand(storyteller, 0.5, 0.5);
		// The circle is round 0, 0. Seat 1's house is to the south of its door, at 20.5, 17.5; it has no home spot.
		Settings settings = data.settings();
		Settings laidOut = settings.withCircle(settings.circle().at(WORLD, 0.5, 64, 0.5))
			.withTown(new Settings.Town(List.of(new Settings.Door(20.5, 64, 17.5, "south", 1)), List.of()));
		Players world = new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return Optional.ofNullable(at.get(id));
			}

			@Override
			public boolean hasFloor(String dimension, double x, double y, double z) {
				return y < 64.5;
			}
		};
		Stage stage = new EmptyStage() {
			@Override
			public void actionBar(UUID who, String text) {
				hotbar.add(text);
			}

			@Override
			public void teleport(UUID who, String dimension, double x, double y, double z, float yaw) {
				sentTo.put(who, new Players.Location(dimension, x, y, z, yaw));
			}
		};
		town = new Town(game, () -> laidOut, () -> world, () -> voice, () -> stage, () -> ticks);
		game.start(); // the first night: a home is private
		town.tick(storyteller); // where everyone stands, to begin with
	}

	private void stand(UUID who, double x, double z) {
		at.put(who, new Players.Location(WORLD, x, 64, z));
	}

	/** Player 1, from just outside their door, takes a step into their house. */
	private UUID player1GoesHome() {
		UUID p1 = players.getFirst();
		stand(p1, 20.5, 17.0);
		town.tick(storyteller);
		stand(p1, 20.5, 19.0);
		town.tick(storyteller);
		return p1;
	}

	@Test
	void theTownSaysOnTheTickSomeoneWalksInOrOutAndOnlyThen() {
		UUID p1 = players.getFirst();
		stand(p1, 20.5, 17.0);
		assertFalse(town.tick(storyteller), "from the circle to the doorstep in one jump: nothing changes");
		stand(p1, 20.5, 18.0);
		assertTrue(town.tick(storyteller), "a step through the doorway");
		assertEquals(Optional.of("home:1"), town.insideOf(p1));
		assertTrue(town.isPrivate("home:1"));
		assertEquals("Seat 1's home (Player1)", voice.groupName(p1));
		assertEquals("Seat 1's home (Player1): only those inside hear you", hotbar.getLast());
		stand(p1, 20.5, 19.0);
		assertFalse(town.tick(storyteller), "further in");
		stand(p1, 20.5, 17.0);
		assertTrue(town.tick(storyteller), "back out");
		assertEquals(Optional.empty(), town.insideOf(p1));
		assertEquals(Optional.empty(), voice.groupOf(p1));
		assertEquals("You are back in the open", hotbar.getLast());
	}

	@Test
	void aTeleportOfTheTownsOwnThatLandsLateIsNotLeavingButAJumpOfTheirOwnIs() {
		UUID p1 = player1GoesHome();
		Stage.SeatView seat1 = new Stage.SeatView(1, p1, "Player1", true, true, false, false, 0);
		assertEquals("You're with Player1.", town.visit(storyteller, game.seats().getFirst(), seat1));
		assertEquals(Optional.of("home:1"), town.insideOf(storyteller), "with them at once");
		assertEquals(voice.groupOf(p1), voice.groupOf(storyteller));

		// The teleport lands a tick late: first the Storyteller is still where they were, then they are beside the player.
		ticks++;
		town.tick(storyteller);
		ticks++;
		at.put(storyteller, sentTo.get(storyteller));
		town.tick(storyteller);
		assertEquals(Optional.of("home:1"), town.insideOf(storyteller), "the town's own teleport took them there");

		// Long after, a jump of their own (a command, a respawn) takes them out.
		ticks += 20;
		stand(storyteller, 0.5, 0.5);
		assertTrue(town.tick(storyteller));
		assertEquals(Optional.empty(), town.insideOf(storyteller));
		assertEquals(Optional.empty(), voice.groupOf(storyteller));
	}

	@Test
	void whoeverStopsFollowingLeavesTheGroupFollowingPutThemInButNotOneOfTheirOwn() {
		UUID p1 = player1GoesHome();
		UUID watcher = UUID.randomUUID();
		voice.connected.add(watcher);
		town.follow(watcher, game.seats().getFirst().id());
		assertEquals(voice.groupOf(p1), voice.groupOf(watcher), "following, they hear Player1's home");
		town.stopFollowing(watcher);
		assertEquals(Optional.empty(), voice.groupOf(watcher));

		// Someone who follows an empty seat and then takes it follows themself: the group they are in is their own.
		Seat last = game.seats().getLast();
		game.vacateSeat(last.id());
		town.follow(watcher, last.id());
		game.claimSeat(last.id(), watcher.toString(), "Watcher");
		UUID theirOwn = UUID.randomUUID();
		voice.joinGroup(watcher, theirOwn);
		town.stopFollowing(watcher);
		assertEquals(Optional.of(theirOwn), voice.groupOf(watcher));
	}

	@Test
	void whereSomeoneWalkedWhileOutOfTheGameIsNoJumpWhenTheyTakeASeatAgain() {
		town.everyoneHome();
		UUID p1 = players.getFirst();
		Seat seat1 = game.seats().getFirst();
		game.vacateSeat(seat1.id());
		town.leftTheGame(p1);
		// Out of the game, the town doesn't watch them: they walk a long way off, then take their seat again.
		stand(p1, 60.5, 60.5);
		town.tick(storyteller);
		game.claimSeat(seat1.id(), p1.toString(), "Player1");
		town.arrives(p1, seat1, new Stage.SeatView(1, p1, "Player1", true, true, false, false, 0));
		town.tick(storyteller);
		assertEquals(Optional.of("home:1"), town.insideOf(p1), "everyone is at home: so are they, where they stand (no home spot)");
		assertEquals("Seat 1's home (Player1)", voice.groupName(p1));
	}

	@Test
	void someoneWhoComesBackIsPutBackInTheirGroupOnceTheirVoiceChatIsReady() {
		UUID p1 = player1GoesHome();
		assertEquals("Seat 1's home (Player1)", voice.groupName(p1));
		// They left the server and came back: voice chat has them in no group, and can't put them in one yet.
		voice.leave(p1);
		town.cameBack(p1);
		ticks += 99;
		town.tick(storyteller);
		assertEquals(Optional.empty(), voice.groupOf(p1), "not yet");
		ticks++;
		town.tick(storyteller);
		assertEquals("Seat 1's home (Player1)", voice.groupName(p1), "still inside, and heard there again");
	}
}
