package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The voting clock, the circle in the world, and settings.json. */
class CircleAndClockTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> commands = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@TempDir
	Path config;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), commands::add), config.resolve(Settings.FILE_NAME));
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), CHARACTERS[i - 1]);
		}
		controller.start(host);
		controller.next(host); // day 1
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private void ticks(int n) {
		for (int i = 0; i < n; i++) {
			controller.tick();
		}
	}

	private List<String> commandsMatching(String text) {
		return commands.stream().filter(c -> c.contains(text)).toList();
	}

	// ------------------------------------------------------------ clock

	@Test
	void theClockCountsClockwiseFromThePlayerAfterTheNomineeAndLocksHands() {
		controller.nominate(host, "Player1", "Player3");
		controller.vote(p(4), true); // in time
		controller.vote(p(1), true); // in time
		controller.handleAction(host, "{\"a\":\"clock\"}");
		JsonObject clock = chat.lastState(p(2).id()).getAsJsonObject("vote").getAsJsonObject("clock");
		assertEquals(3, clock.get("countdown").getAsInt());
		assertEquals("[4,5,1,2,3]", clock.getAsJsonArray("order").toString(), "starts after the nominee, ends with them");

		int perPlayer = controller.settings().vote().ticksPerPlayer();
		ticks(60 + perPlayer + 1); // countdown, then the hand reaches Player4
		assertTrue(chat.lastState(p(4).id()).getAsJsonObject("vote").get("myVoteLocked").getAsBoolean());
		controller.vote(p(4), false);
		assertTrue(chat.texts(p(4).id(), Line.Kind.ERROR).getLast().contains("locked in"));

		ticks(perPlayer); // reaches Player5, who didn't vote
		controller.vote(p(5), true);
		assertTrue(chat.texts(p(5).id(), Line.Kind.ERROR).getLast().contains("locked in"), "too late");
		controller.vote(p(2), true); // the hand hasn't reached Player2 yet

		ticks(perPlayer * 3 + 1);
		assertFalse(chat.lastState(host.id()).get("vote").isJsonObject(), "the vote is counted when the hand is back at the nominee");
		assertTrue(chat.received(p(1).id(), "Player3 received 3 votes"));
		assertEquals(3, chat.lastState(p(1).id()).get("aboutToDie").getAsInt());
	}

	@Test
	void theClockPlaysSoundsToEveryone() {
		RecordingStage stage = new RecordingStage();
		controller.attachStage(stage, null);
		controller.nominate(host, "Player1", "Player2");
		assertEquals(6, stage.sounds(Stage.Sound.NOMINATION), "five players and the Storyteller");
		controller.startClock(host);
		ticks(400);
		assertEquals(18, stage.sounds(Stage.Sound.COUNTDOWN), "3 countdown seconds for 6 people");
		assertEquals(6, stage.sounds(Stage.Sound.COUNTDOWN_GO));
		assertEquals(30, stage.sounds(Stage.Sound.VOTE_NOT_COUNTED), "5 voters, nobody voted");
		assertEquals(6, stage.sounds(Stage.Sound.CLOCK_DONE));
	}

	@Test
	void cancellingStopsTheClock() {
		controller.nominate(host, "Player1", "Player2");
		controller.startClock(host);
		ticks(30);
		controller.cancelVote(host);
		ticks(400);
		assertFalse(chat.received(p(1).id(), "received"));
		controller.nominate(host, "Player3", "Player4");
		controller.startClock(host);
		controller.startClock(host);
		assertEquals("The clock is already running.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	// ------------------------------------------------------------ circle

	@Test
	void nothingIsBuiltUntilTheCircleIsPlaced() {
		assertEquals(List.of(), commands);
		controller.setCircle(host, "minecraft:overworld", 10.7, 64, -3.2);
		assertEquals(5, commandsMatching("\"ct_cushion\"").stream().filter(c -> c.contains("summon")).count());
		assertEquals(5, commandsMatching("ride ").stream().filter(c -> c.contains("mount @e")).count(), "everyone is seated");
		assertTrue(commands.getFirst().startsWith("kill @e[tag=clocktower]"));
		Settings saved = Settings.load(config.resolve(Settings.FILE_NAME), new ArrayList<>());
		assertTrue(saved.circle().placed());
		assertEquals(10.5, saved.circle().x());
		assertEquals(-3.5, saved.circle().z());
	}

	/**
	 * Minecraft 26.3 reads a block in entity data as its id, or as {id, properties}. The older
	 * {Name, Properties} form is silently dropped, leaving invisible displays (found by runWorldCheck).
	 */
	@Test
	void blocksAreWrittenTheWayMinecraft26Reads() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.kill(host, "Player2");
		controller.execute(host, "Player3", true);
		ticks(5);
		List<String> withBlocks = commandsMatching("block_state");
		assertTrue(withBlocks.size() >= 12, "cushions, hand, hub and cage");
		for (String command : withBlocks) {
			assertFalse(command.contains("Name:") || command.contains("Properties:"), command);
			assertTrue(command.contains("block_state:\"minecraft:") || command.contains("block_state:{id:\"minecraft:"), command);
		}
		assertTrue(withBlocks.stream().anyMatch(c -> c.contains("block_state:{id:\"minecraft:iron_bars\",properties:{north:\"true\",south:\"true\"}}")));
	}

	@Test
	void seatsGoClockwiseFromNorthLikeTheScreen() {
		CircleStage stage = new CircleStage(Settings.defaults().withCircle(Settings.defaults().circle().at("minecraft:overworld", 0, 64, 0)), c -> { });
		double[] north = stage.seatPosition(0, 4);
		double[] east = stage.seatPosition(1, 4);
		double[] south = stage.seatPosition(2, 4);
		assertTrue(north[1] < -2 && Math.abs(north[0]) < 1e-9, "seat 1 is north (negative z)");
		assertTrue(east[0] > 2 && Math.abs(east[1]) < 1e-9, "seat 2 is east (positive x)");
		assertTrue(south[1] > 2);
		assertEquals(180f, CircleStage.yawTowards(0, 4));
		assertEquals(270f, CircleStage.yawTowards(1, 4));
	}

	@Test
	void deadAndMarkedPlayersAreShownOnTheirCushionAndLabel() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		commands.clear();
		controller.kill(host, "Player2");
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_cushion,tag=ct_s2") && c.contains("minecraft:gray_wool")));
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_label,tag=ct_s2") && c.contains("☠ Dead (ghost vote)")));

		commands.clear();
		controller.nominate(host, "Player1", "Player3");
		for (int i = 1; i <= 5; i++) {
			controller.vote(p(i), true);
		}
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_label,tag=ct_s4") && c.contains("Hand raised")),
			"raised hands show in the world as they happen");
		controller.closeVote(host);
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_cushion,tag=ct_s3") && c.contains("Glowing:1b")));
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_label,tag=ct_s3") && c.contains("Marked for execution")));
		assertTrue(chat.lastState(p(1).id()).get("aboutToDie").getAsInt() == 3, "players' screens show it too");
	}

	@Test
	void theClockHandTurnsTowardsEachVoter() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.nominate(host, "Player1", "Player3");
		commands.clear();
		controller.startClock(host);
		assertTrue(commandsMatching("tp @e[tag=ct_hand").getFirst().endsWith(" 0.5 64.02 0.5 " + CircleStage.num(CircleStage.yawTowards(2, 5)) + " 0"),
			"the hand starts at the nominee");
		commands.clear();
		ticks(61);
		assertEquals("data merge entity @e[tag=ct_hand,limit=1] {teleport_duration:20}", commandsMatching("ct_hand").getFirst());
		assertTrue(commandsMatching("tp @e[tag=ct_hand").getFirst().endsWith(CircleStage.num(CircleStage.yawTowards(3, 5)) + " 0"),
			"then turns to the player after them");
	}

	@Test
	void anExecutionIsStagedAtTheCentreAndThePlayerReturnsToTheirSeat() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		commands.clear();
		controller.execute(host, "Player2", true);
		ticks(1);
		String uuid = p(2).id().toString();
		assertTrue(commands.contains("ride " + uuid + " dismount"));
		assertTrue(commands.contains("execute in minecraft:overworld run tp " + uuid + " 0.5 64 0.5"));
		assertEquals(4, commandsMatching("ct_cage").stream().filter(c -> c.contains("summon")).count());
		ticks(200);
		assertTrue(commands.contains("kill @e[tag=ct_cage]"));
		assertTrue(commandsMatching("soul_fire_flame").size() == 1, "they died");
		int cageRemoved = commands.indexOf("kill @e[tag=ct_cage]");
		assertTrue(commands.subList(cageRemoved, commands.size()).stream().anyMatch(c -> c.startsWith("ride " + uuid + " mount")),
			"back to their cushion");
	}

	@Test
	void endingTheGameRemovesTheCircle() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		commands.clear();
		controller.endGame(host);
		assertTrue(commands.contains("kill @e[tag=clocktower]"));
	}

	// ---------------------------------------------------------- settings

	@Test
	void settingsFileIsCreatedAndWrongValuesFallBackToDefaults() throws IOException {
		Path file = config.resolve("other").resolve(Settings.FILE_NAME);
		List<String> problems = new ArrayList<>();
		assertEquals(Settings.defaults(), Settings.load(file, problems));
		assertTrue(Files.exists(file));
		assertEquals(List.of(), problems);

		Files.writeString(file, """
			{"circle": {"placed": true, "x": 5, "y": 70, "z": 5, "radius": 500, "cushion": "not a block"},
			 "vote": {"secondsPerPlayer": 2, "countdownSeconds": 5}}""");
		Settings s = Settings.load(file, problems);
		assertEquals(5, s.circle().x());
		assertEquals(0, s.circle().radius());
		assertEquals("minecraft:red_wool", s.circle().cushion());
		assertEquals(40, s.vote().ticksPerPlayer());
		assertEquals(2, problems.size());
		assertEquals(s, Settings.parse(s.toJson(), new ArrayList<>()), "saving and loading gives the same settings");
	}

	@Test
	void theRadiusFitsThePlayersUnlessSet() {
		Settings.Circle auto = Settings.defaults().circle();
		assertEquals(3.0, auto.radiusFor(5));
		assertTrue(auto.radiusFor(20) > 5);
		assertEquals(8.0, new Settings.Circle(true, "minecraft:overworld", 0, 0, 0, 8, "a:b", "a:c").radiusFor(5));
	}

	/** Records sounds. */
	private static final class RecordingStage implements Stage {
		private final List<Sound> sounds = new ArrayList<>();

		@Override
		public void sound(UUID player, Sound sound) {
			sounds.add(sound);
		}

		long sounds(Sound sound) {
			return sounds.stream().filter(s -> s == sound).count();
		}
	}
}
