package dev.clocktower.server;

import static dev.clocktower.server.Commands.*;
import static dev.clocktower.server.SeatLooks.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.action.ActionJson;
import dev.clocktower.action.SettingsChange;
import dev.clocktower.core.Phase;
import dev.clocktower.snapshot.SnapshotJson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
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
	private final Commands commands = new Commands();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@TempDir
	Path config;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new RecordingStage(controller.settings(), commands));
		controller.attachFiles(config.resolve(Settings.FILE_NAME), config.resolve(Settings.WORLD_FILE_NAME));
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, chat.seat(p.name()), CHARACTERS[i - 1]);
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

	/** How many lines the town has told someone in the chat so far. */
	private int heard(Actor who) {
		return chat.texts(who.id(), Line.Kind.PUBLIC).size();
	}

	/** The lines the town has told someone in the chat since they had heard {@code before}. */
	private List<String> heardSince(Actor who, int before) {
		List<String> all = chat.texts(who.id(), Line.Kind.PUBLIC);
		return all.subList(before, all.size());
	}

	// ------------------------------------------------------------ clock

	@Test
	void theClockCountsClockwiseFromThePlayerAfterTheNomineeAndLocksHands() {
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player3"));
		controller.vote(p(4), true); // in time
		controller.vote(p(1), true); // in time
		controller.handleAction(host, new Action.StartClock(false));
		var clock = chat.lastState(p(2).id()).vote().clock();
		assertEquals(3, clock.countdown());
		assertEquals(List.of(4, 5, 1, 2, 3), clock.order(), "starts after the nominee, ends with them");

		int perPlayer = controller.settings().vote().ticksPerPlayer();
		ticks(60 + perPlayer + 1); // countdown, then the hand reaches Player4
		assertTrue(chat.lastState(p(4).id()).vote().myVoteLocked());
		controller.vote(p(4), false);
		assertTrue(chat.texts(p(4).id(), Line.Kind.ERROR).getLast().contains("locked in"));

		ticks(perPlayer); // reaches Player5, who didn't vote
		controller.vote(p(5), true);
		assertTrue(chat.texts(p(5).id(), Line.Kind.ERROR).getLast().contains("locked in"), "too late");
		controller.vote(p(2), true); // the hand hasn't reached Player2 yet

		ticks(perPlayer * 3 + 1);
		assertNull(chat.lastState(host.id()).vote(), "the vote is counted when the hand is back at the nominee");
		assertTrue(chat.received(p(1).id(), "Player3 received 3 votes"));
		assertEquals(3, chat.lastState(p(1).id()).aboutToDie());
	}

	@Test
	void theClockPlaysSoundsToEveryone() {
		RecordingStage stage = new RecordingStage();
		controller.attachStage(stage);
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		assertEquals(6, Collections.frequency(stage.sounds, Stage.Sound.NOMINATION), "five players and the Storyteller");
		controller.startClock(host);
		ticks(400);
		assertEquals(18, Collections.frequency(stage.sounds, Stage.Sound.COUNTDOWN), "3 countdown seconds for 6 people");
		assertEquals(6, Collections.frequency(stage.sounds, Stage.Sound.COUNTDOWN_GO));
		assertEquals(30, Collections.frequency(stage.sounds, Stage.Sound.VOTE_NOT_COUNTED), "5 voters, nobody voted");
		assertEquals(6, Collections.frequency(stage.sounds, Stage.Sound.CLOCK_DONE));
	}

	@Test
	void theClockCanStartAtOnceAndCancellingStopsIt() {
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		controller.handleAction(host, new Action.StartClock(true));
		assertEquals(0, chat.lastState(host.id()).vote().clock().countdown(),
			"\"Start\": the hand sets off at once");
		ticks(30);
		controller.cancelVote(host);
		ticks(400);
		assertFalse(chat.received(p(1).id(), "received"));
		controller.nominate(host, chat.seat("Player3"), chat.seat("Player4"));
		controller.startClock(host);
		controller.startClock(host);
		assertEquals("The clock is already running.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	// ------------------------------------------------------------ circle

	@Test
	void nothingIsBuiltUntilTheCircleIsPlaced() throws IOException {
		// Before the circle is placed the only commands are the hotbar items everyone is given when the game starts.
		assertEquals(List.of(), commands.stream().filter(c -> !c.contains(" run give @s minecraft:rabbit_foot[")).toList());
		assertEquals(2 * (5 * 3 + 1), commands.size(), "a hand, a grimoire and a bell for each player and a grimoire for the "
			+ "Storyteller, offered when the game starts and again at dawn (only whoever lacks one gets it)");
		commands.clear();
		controller.setCircle(host, "minecraft:overworld", 10.7, 64, -3.2);
		// The seats are Minecraft's own cushions, red, which nobody can break; each faces the centre.
		List<String> cushions = commands.matching("\"ct_cushion\"").stream().filter(c -> c.contains("summon minecraft:cushion ")).toList();
		assertEquals(5, cushions.size());
		assertTrue(cushions.stream().allMatch(c -> c.contains("color:\"red\"") && c.contains("Invulnerable:1b") && c.contains("\"ct_seat\"")), cushions.toString());
		assertTrue(cushions.getFirst().contains("Rotation:[0f,0f]"), "the seat to the north faces south, at the centre");
		// Each lies on the seat of a chair turned the same way, with a padded back the colour of the cushion.
		assertTrue(cushions.stream().allMatch(c -> c.contains(" " + (64 + CircleStage.SEAT_HEIGHT) + " ")), "on the seat of its chair");
		List<String> pads = commands.matching("\"ct_pad\"").stream().filter(c -> c.contains("summon minecraft:block_display ")).toList();
		assertEquals(5, pads.size());
		assertTrue(pads.stream().allMatch(c -> c.contains("block_state:\"minecraft:red_wool\"")), pads.toString());
		assertEquals(5 * CircleStage.CHAIR_PARTS, commands.matching("\"ct_chair\"").stream().filter(c -> c.contains("summon minecraft:block_display ")).count());
		assertTrue(pads.getFirst().contains("Rotation:[0f,0f]"), "turned like its cushion");
		assertEquals(5, commands.matching("ride ").stream().filter(c -> c.contains("mount @e")).count(), "everyone is seated");
		int cleared = commands.indexOf("kill @e[tag=clocktower]");
		assertTrue(cleared >= 0 && cleared < commands.indexOf(commands.matching("summon ").getFirst()), "the old circle goes first");
		assertTrue(commands.indexOf("execute as @e[type=minecraft:mannequin,tag=clocktower] at @s run tp @s ~ ~300 ~") < cleared,
			"body models are whisked away first, so nobody sees them topple over");
		Settings saved = Settings.defaults().withWorldJson(Files.readString(config.resolve(Settings.WORLD_FILE_NAME)), new ArrayList<>());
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
		controller.kill(host, chat.seat("Player2"));
		controller.execute(host, chat.seat("Player3"), false, "anvil");
		assertFalse(chat.lastState(host.id()).seats().get(2).alive(), "the anvil kills them");
		ticks(5);
		List<String> withBlocks = commands.matching("block_state");
		assertTrue(withBlocks.size() >= 1, "the anvil and its chain (the cushions are entities, the clock is drawn with items)");
		for (String command : withBlocks) {
			assertFalse(command.contains("Name:") || command.contains("Properties:"), command);
			assertTrue(command.contains("block_state:\"minecraft:") || command.contains("block_state:{id:\"minecraft:"), command);
		}
		assertTrue(withBlocks.stream().anyMatch(c -> c.contains("block_state:{id:\"minecraft:iron_chain\",properties:{axis:\"y\"}}")));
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
		// The direction to a seat on the circle is the same as the direction to that spot anywhere.
		for (int count : new int[] {5, 7, 12}) {
			for (int i = 0; i < count; i++) {
				assertEquals(CircleStage.yawTowards(i, count), CircleStage.yawToward(Math.sin(CircleStage.angle(i, count)),
					-Math.cos(CircleStage.angle(i, count))), 0.01);
			}
		}
	}

	/** A voter's hand is over their seat until the clock has counted it: then the number is. That stays after the vote, and a hand raised to speak is seen beside it. */
	@Test
	void aHandIsOverItsSeatUntilItIsCountedAndAgainWhenItIsRaisedToSpeak() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player3"));
		controller.vote(p(4), true);
		assertTrue(commands.matching("ct_label,tag=ct_s4").getLast().contains("Hand raised"));
		controller.startClock(host);
		while (commands.matching("ct_count,tag=ct_s4").stream().noneMatch(c -> c.contains("green"))) {
			ticks(1);
		}
		assertNotNull(chat.lastState(host.id()).vote(), "the vote is still on");
		assertFalse(commands.matching("ct_label,tag=ct_s4").getLast().contains("Hand raised"));
		while (chat.lastState(host.id()).vote() != null) {
			ticks(1);
		}
		assertTrue(commands.matching("ct_count,tag=ct_s4").getLast().contains("green"), "the number stays");
		controller.handleAction(p(4), new Action.ToggleHand());
		assertTrue(commands.matching("ct_label,tag=ct_s4").getLast().contains("Hand raised"));
	}

	@Test
	void deadAndMarkedPlayersAreShownOnTheirCushionAndLabel() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		commands.clear();
		controller.kill(host, chat.seat("Player2"));
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_cushion,tag=ct_s2") && c.contains("color:\"gray\"")), "a dead player's cushion is grey");
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_pad,tag=ct_s2") && c.contains("block_state:\"minecraft:gray_wool\"")),
			"and so is the padded back of their chair");
		// While they still have their vote, nothing is beside the word. (A vote token is a letter of the mod's token font,
		// painted purple.)
		String voteToken = Tokens.voteToken().written(null);
		assertTrue(voteToken.contains("font:\"clocktower:token\""), voteToken);
		String dead = commands.matching("ct_label,tag=ct_s2").getLast();
		assertTrue(dead.contains("☠ Dead") && !dead.contains(voteToken), dead);
		assertFalse(commands.stream().anyMatch(c -> c.contains("ghost vote")), "in no words");

		commands.clear();
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player3"));
		for (int i = 1; i <= 5; i++) {
			controller.vote(p(i), true);
		}
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_label,tag=ct_s4") && c.contains("Hand raised")),
			"raised hands show in the world as they happen");
		controller.closeVote(host);
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_cushion,tag=ct_s3") && c.contains("Glowing:1b")));
		assertTrue(commands.contains("team join ct_marked @e[tag=ct_cushion,tag=ct_s3]"), "its glow is red: the colour of its team");
		assertTrue(commands.contains("team join ct_marked @e[tag=ct_pad,tag=ct_s3]"), "the back of the chair glows red with it");
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_label,tag=ct_s3") && c.contains("Marked for execution")));
		assertTrue(chat.lastState(p(1).id()).aboutToDie() == 3, "players' screens show it too");
		// Player2 voted from the grave: the vote is spent, and its token is beside the word without anyone putting it there.
		String label = commands.matching("ct_label,tag=ct_s2").getLast();
		assertTrue(label.contains("☠ Dead") && label.contains(voteToken), label);
	}

	@Test
	void theClockIsDrawnByTheModOrMadeOfBlocksForEveryone() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		String hand = commands.matching("\"ct_hand\"").getFirst();
		assertTrue(hand.startsWith("execute in minecraft:overworld run summon minecraft:item_display "), hand);
		assertTrue(hand.contains("\"minecraft:item_model\":\"clocktower:clock_hand_long\""));
		assertTrue(commands.matching("\"ct_hour\"").getFirst().contains("clocktower:clock_hand_short"));

		commands.clear();
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(null, null, null, null, null, new SettingsChange.Clock(false))));
		assertTrue(commands.contains("kill @e[tag=clocktower]"), "the circle is rebuilt");
		assertTrue(commands.matching("\"ct_hand\"").getFirst().contains("block_state:\"minecraft:gold_block\""));
		assertTrue(commands.matching("\"ct_hour\"").getFirst().contains("block_state:\"minecraft:iron_block\""), "the nominator's hand is grey");
		assertTrue(commands.matching("\"ct_hub\"").getFirst().contains("block_state:\"minecraft:netherite_block\""));
		assertFalse(Settings.load(config.resolve(Settings.FILE_NAME), new ArrayList<>()).drawnClock(), "saved");
	}

	@Test
	void theShortHandPointsAtTheNominatorAndTheLongHandGoesRoundFromTheNominee() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		assertTrue(commands.matching("ct_hub").getFirst().contains("\"minecraft:item_model\":\"clocktower:clock_hub\""));
		commands.clear();
		// Both hands point north at first. A nomination sends them round clockwise.
		controller.nominate(host, chat.seat("Player2"), chat.seat("Player3"));
		ticks(30);
		List<String> shortHand = commands.matching("tp @e[tag=ct_hour");
		assertEquals(1, shortHand.size());
		assertTrue(shortHand.getFirst().endsWith(" 0.5 64.08 0.5 " + CircleStage.num(CircleStage.yawTowards(1, 5)) + " 0"), "the short hand points at the nominator");
		// The long hand has more than a third of a turn to go: a display would take a short cut, so it goes in two steps.
		List<String> longHand = commands.matching("tp @e[tag=ct_hand");
		assertEquals(2, longHand.size(), longHand.toString());
		assertTrue(longHand.getFirst().endsWith(" 0.5 64.02 0.5 252 0"), "half way first: " + longHand.getFirst());
		assertTrue(longHand.getLast().endsWith(" 0.5 64.02 0.5 " + CircleStage.num(CircleStage.yawTowards(2, 5)) + " 0"), "the long hand at the nominee");
		int told = commands.indexOf("data merge entity @e[tag=ct_hand,limit=1] {teleport_duration:9}");
		assertTrue(told >= 0 && told < commands.indexOf(longHand.getFirst()), "it is told how long the swing takes before it sets off");
		commands.clear();
		controller.startClock(host);
		assertEquals(List.of(), commands.matching("tp @e[tag=ct_hand"), "the clock starts where the long hand already is");
		ticks(61);
		int move = controller.settings().vote().moveTicks();
		assertEquals("data merge entity @e[tag=ct_hand,limit=1] {teleport_duration:" + move + "}", commands.matching("ct_hand").getFirst(),
			"it moves to the next player over the move time, then stops there");
		assertTrue(commands.matching("tp @e[tag=ct_hand").getFirst().endsWith(CircleStage.num(CircleStage.yawTowards(3, 5)) + " 0"),
			"then turns to the player after them");
		assertEquals(List.of(), commands.matching("tp @e[tag=ct_hour"), "the short hand stays on the nominator");
	}

	@Test
	void eachVoterGetsANumberOverTheirHeadThatStaysAfterTheCount() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player3"));
		controller.vote(p(5), true);
		controller.vote(p(1), true);
		commands.clear();
		controller.startClock(host);
		ticks(400);
		// The order is Player4, Player5, Player1, Player2, Player3: Player5 is the first vote, Player1 the second.
		assertTrue(commands.contains("data merge entity @e[tag=ct_count,tag=ct_s5,limit=1] {text:{text:\"1\",color:\"green\",bold:1b}}"));
		assertTrue(commands.contains("data merge entity @e[tag=ct_count,tag=ct_s1,limit=1] {text:{text:\"2\",color:\"green\",bold:1b}}"));
		assertFalse(commands.stream().anyMatch(c -> c.contains("ct_count,tag=ct_s4") && c.contains("green")), "no number without a vote");
		var counts = chat.lastState(p(2).id()).voteCounts();
		assertEquals(1, counts.get(5), "screens show the same numbers, after the vote too");
		assertEquals(2, counts.get(1));
		commands.clear();
		controller.nominate(host, chat.seat("Player2"), chat.seat("Player4"));
		assertTrue(commands.contains("data merge entity @e[tag=ct_count,tag=ct_s5,limit=1] {text:\"\"}"), "cleared at the next nomination");
		assertEquals(0, chat.lastState(p(2).id()).voteCounts().size());
	}

	/** The clock's speed is only in settings.json; a reload changes it, even for a clock that is counting. */
	@Test
	void theClockSpeedComesFromSettingsAndAReloadChangesItWhileRunning() throws IOException {
		assertFalse(SnapshotJson.write(chat.lastState(host.id())).contains("clockSpeed"), "not in the grimoire");
		controller.handleAction(host, "{\"a\":\"clock.speed\",\"move\":1.5,\"pause\":1}");
		assertEquals("Unknown action \"clock.speed\".", chat.texts(host.id(), Line.Kind.ERROR).getLast());

		controller.nominate(host, chat.seat("Player1"), chat.seat("Player3"));
		controller.startClock(host);
		ticks(61);
		var clock = chat.lastState(p(1).id()).vote().clock();
		assertEquals(12, clock.move(), "0.6 seconds by default");

		Path folder = Files.createDirectories(config.resolve("reload"));
		Files.writeString(folder.resolve(Settings.FILE_NAME), "{\"vote\": {\"moveSeconds\": 1.5, \"pauseSeconds\": 1}}");
		controller.reload(host, () -> ServerData.load(folder));
		ticks(25); // the hand finishes this move and stop, then takes the new speed
		assertEquals(30, chat.lastState(p(1).id()).vote().clock().move());
	}

	/** Five seconds a player: the count's own time, and the longest move Minecraft gives a display. */
	@Test
	void aSlowCountMovesTheLongHandAsSlowlyAsADisplayCanMove() {
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(5.0, null, null))));
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.nominate(host, chat.seat("Player2"), chat.seat("Player3"));
		ticks(30);
		commands.clear();
		controller.startClock(host);
		ticks(61);
		assertEquals(100, chat.lastState(p(1).id()).vote().clock().move(), "the count takes five seconds a player");
		assertEquals("data merge entity @e[tag=ct_hand,limit=1] {teleport_duration:59}", commands.matching("ct_hand").getFirst(),
			"the hand is given the longest move Minecraft gives a display");
		assertTrue(commands.matching("tp @e[tag=ct_hand").getFirst().endsWith(" " + CircleStage.num(CircleStage.yawTowards(3, 5)) + " 0"),
			"and turns to the player after the nominee");
	}

	@Test
	void aCircleWithNoSeatsYetGetsAClockForTheSmallestCircle() {
		Commands laid = new Commands();
		CircleStage stage = new CircleStage(Settings.defaults().withCircle(Settings.defaults().circle().at("minecraft:overworld", 0, 64, 0)), laid);
		// Placed before anyone has a seat: the hands are sized for the smallest circle the settings give.
		stage.show(new Stage.View(List.of(), null, ""));
		assertTrue(laid.summons("ct_hand").getFirst().endsWith("translation:[0f,0f,1f],scale:[2f,2f,1f]}}"), laid.summons("ct_hand").toString());
		assertTrue(laid.summons("ct_hour").getFirst().endsWith("translation:[0f,0f,0.9f],scale:[1.8f,1.8f,1f]}}"));
		assertTrue(laid.summons("ct_hub").getFirst().endsWith("scale:[0.4f,0.4f,2f]}}"));
	}

	@Test
	void whileNobodyIsNominatedTheClockTicksAStepASecond() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		commands.clear();
		ticks(40);
		String step = "execute in minecraft:overworld run tp @e[tag=ct_hand,limit=1] 0.5 64.02 0.5 ";
		assertEquals(List.of(step + "186 0", step + "192 0"), commands.matching("tp @e[tag=ct_hand"), "a sixtieth of a turn a second");
		String hourStep = "execute in minecraft:overworld run tp @e[tag=ct_hour,limit=1] 0.5 64.08 0.5 ";
		assertEquals(List.of(hourStep + "180.5 0", hourStep + "181 0"), commands.matching("tp @e[tag=ct_hour"), "the short hand a twelfth as far");
		assertEquals(List.of("data merge entity @e[tag=ct_hand,limit=1] {teleport_duration:3}"), commands.matching("data merge entity @e[tag=ct_hand"),
			"told once how quick a step is");
		// The circle counts its ticks with the record: a step at every twentieth, the first told how quick it is a tick before.
		assertEquals(20, commands.firstTick("data merge entity @e[tag=ct_hand,limit=1] {teleport_duration:3}"));
		assertEquals(21, commands.firstTick(step + "186 0"));
		assertEquals(40, commands.firstTick(step + "192 0"));
	}

	@Test
	void aClockLaidAgainSwingsItsHandsFromNorthAgain() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.nominate(host, chat.seat("Player2"), chat.seat("Player3"));
		ticks(30);
		commands.clear();
		// Made of blocks instead: the circle is laid again, its hands pointing north, while the nomination stands.
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(null, null, null, null, null, new SettingsChange.Clock(false))));
		ticks(30);
		assertTrue(commands.contains("data merge entity @e[tag=ct_hour,limit=1] {teleport_duration:12}"), "each hand is told its time again");
		assertTrue(commands.contains("data merge entity @e[tag=ct_hand,limit=1] {teleport_duration:9}"));
		assertEquals(1, commands.matching("tp @e[tag=ct_hour").size(), "the short hand goes to the nominator again");
		List<String> longHand = commands.matching("tp @e[tag=ct_hand");
		assertEquals(2, longHand.size(), longHand.toString());
		assertTrue(longHand.getFirst().endsWith(" 0.5 64.02 0.5 252 0"), "from north, half way first: " + longHand.getFirst());
		assertTrue(longHand.getLast().endsWith(" 0.5 64.02 0.5 " + CircleStage.num(CircleStage.yawTowards(2, 5)) + " 0"));
	}

	@Test
	void aRevivalPutsTheClockOutOfSightUntilItIsOver() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.kill(host, chat.seat("Player2"));
		commands.clear();
		controller.revive(host, chat.seat("Player2"));
		ticks(Revival.REVIVE_END + 5);
		// It goes with the label over the seat, and comes back with it.
		int hidden = commands.firstTick(nameOver(2, false));
		int back = commands.firstTick(nameOver(2, true));
		assertTrue(hidden >= 0 && back > hidden, "the revival is shown");
		for (String part : CLOCK_PARTS) {
			assertEquals(hidden, commands.firstTick(sight(part, false)), part);
			assertEquals(List.of(sight(part, true)), commands.matching(sight(part, true)), part);
			assertEquals(back, commands.firstTick(sight(part, true)), part + " is back");
		}
	}

	@Test
	void theClockGoesWhenTheGameIsOverAndStaysAwayWhileItsEndIsShown() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		commands.clear();
		controller.declareWinner(host, "good", null);
		ticks(Ending.tokensSettled(5) + 20);
		int begins = commands.firstTick("team add ct_good");
		assertTrue(begins >= 0, "the end of the game is shown");
		for (String part : CLOCK_PARTS) {
			assertEquals(begins, commands.firstTick(sight(part, false)), part);
			assertEquals(List.of(), commands.matching(sight(part, true)), part + " stays away until the game is closed");
		}
	}

	@Test
	void theClockStaysOutOfSightWhileTheGrimoireComesUpWhereItLies() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		commands.clear();
		ticks(Execution.END + Ending.BOOK_OPENS);
		assertTrue(commands.contains("team add ct_good"), "the end of the game is shown");
		assertTrue(commands.contains("kill @e[tag=ct_exec]"), "and the execution is over");
		assertFalse(commands.summons(GrimoireBook.BOOK).isEmpty(), "the book has come up");
		for (String part : CLOCK_PARTS) {
			assertFalse(commands.matching(sight(part, false)).isEmpty(), part);
			assertEquals(List.of(), commands.matching(sight(part, true)), part + " stays out of sight: the book is still in the middle");
		}
	}

	@Test
	void aCircleLaidAgainDuringAShowLaysItsClockOutOfSight() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.execute(host, chat.seat("Player2"), false, "axe");
		ticks(20);
		commands.clear();
		// The circle is built somewhere else while the execution plays: a new clock, and a new text over the middle.
		controller.setCircle(host, "minecraft:overworld", 20, 64, 20);
		int laid = commands.now();
		ticks(Execution.END);
		int over = commands.firstTick("kill @e[tag=" + Execution.EXEC + "]");
		assertTrue(over > laid, "the execution is over");
		for (String part : CLOCK_PARTS) {
			assertEquals(laid, commands.firstTick(sight(part, false)), part);
			assertTrue(commands.indexOf(sight(part, false)) > commands.indexOf(commands.summons(part).getFirst()), part + " goes once it is laid");
			assertEquals(List.of(sight(part, true)), commands.matching(sight(part, true)), part);
			assertEquals(over, commands.firstTick(sight(part, true)), part + " is back when the execution is over");
		}
	}

	@Test
	void anEndingTakenBackLaysTheCircleAgainWithItsClockInSight() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.declareWinner(host, "good", null);
		ticks(10);
		commands.clear();
		// The end of the game had taken the clock away.
		controller.handleAction(host, new Action.CancelReveal());
		assertEquals(1, commands.summons("ct_hand").size(), "the clock is laid again");
		assertEquals(List.of(), commands.matching("{view_range:0f}"), "in sight");
	}

	@Test
	void nothingOfTheClockTurnsBeforeTheCircleIsPlaced() {
		ticks(40);
		assertEquals(List.of(), commands.matching("ct_hand"));
	}

	@Test
	void theTextOverTheMiddleIsLaidWithTheCircleAndShowsTheCountdown() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		assertEquals(1, commands.summons("ct_centre").size(), "laid with the circle");
		controller.nominate(host, chat.seat("Player2"), chat.seat("Player3"));
		commands.clear();
		controller.startClock(host);
		assertEquals(List.of("data merge entity @e[type=minecraft:text_display,tag=ct_centre,limit=1] {text:{text:\"3\",color:\"gold\",bold:1b}}"),
			commands.matching("ct_centre"));
	}

	@Test
	void duringNominationsWhoeverStandsUpIsSatOnTheirOwnCushionAgain() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.nominate(host, chat.seat("Player2"), chat.seat("Player3"));
		commands.clear();
		ticks(20);
		String cushion = "@e[type=minecraft:cushion,tag=ct_seat,tag=ct_s1,limit=1]";
		assertTrue(commands.contains("execute as " + cushion + " on passengers run tag @s add ct_seated"), "whoever sits on it is noted");
		assertTrue(commands.contains("execute as " + p(1).id() + " unless entity @s[tag=ct_seated] run ride @s mount " + cushion),
			"and whoever does not is sat on it again");
	}

	/** Minecraft takes along what somebody sits on as they leave the server: they get up before that, and the cushion stays on their chair. */
	@Test
	void whoeverLeavesTheServerLeavesTheirCushionOnTheirChair() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		commands.clear();
		controller.playerLeft(p(4).id());
		assertEquals(List.of("execute as " + p(4).id() + " on vehicle if entity @s[tag=ct_seat,tag=ct_s4] run ride " + p(4).id() + " dismount"),
			commands.matching("dismount"));
		assertEquals(List.of(), commands.matching("ct_cushion"));
	}

	@Test
	void anExecutionIsStagedAtTheCentreAndThePlayerReturnsToTheirSeat() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		commands.clear();
		controller.execute(host, chat.seat("Player2"), false, "axe");
		ticks(1);
		String uuid = p(2).id().toString();
		// The player watches as a spectator; a stand-in with their skin takes their place at the centre.
		assertTrue(commands.contains("execute as " + uuid + " unless entity @s[gamemode=spectator] run ride @s dismount"));
		assertTrue(commands.contains("execute as " + uuid + " unless entity @s[gamemode=spectator] run gamemode spectator @s"));
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute in minecraft:overworld run summon minecraft:mannequin 0.5 64 0.5 ")
			&& c.contains("profile:{name:\"Player2\"}") && c.contains("\"ct_exec\"")), "their stand-in at the centre");
		assertEquals(1, commands.summons("ct_block").size(), "the block they kneel at");
		ticks(200);
		assertTrue(commands.contains("kill @e[tag=ct_exec]"));
		// The executioner: a body model (a mannequin in the executioner's skin) with an axe, named for what it does. The
		// animation pack raises the axe and strikes: the server never moves its arm.
		String summon = commands.matching("CustomName:\"Executioner.axe.dies\"").getFirst();
		assertTrue(summon.contains("summon minecraft:mannequin") && summon.contains("profile:{texture:\"clocktower:entity/figure/executioner\",model:\"wide\"}")
			&& summon.contains("mainhand:{id:\"minecraft:iron_axe\",count:1}"), summon);
		assertEquals(0, commands.matching("minecraft:armor_stand").size(), "no armor stands");
		assertEquals(0, commands.matching("Pose:{").size(), "no arm is posed by the server");
		// The stand-in kneels (it is lowered a step a tick, as the pack folds its legs back: hardly at first, so that its
		// legs rest on the floor all the way down), is struck (it flashes red), and a pool of blood spreads.
		List<Double> kneel = commands.steps("ct_condemned");
		assertEquals(-Execution.KNEEL_DEPTH, kneel.stream().mapToDouble(Double::doubleValue).sum(), 1e-9, "down to kneeling: " + kneel);
		assertEquals(Execution.KNEEL_DEPTH, Execution.kneelDepth(1), 1e-9);
		assertTrue(kneel.stream().allMatch(step -> step < 0 && step > -0.1), kneel.toString());
		assertTrue(kneel.size() < AxeExecution.KNEEL_TO - AxeExecution.KNEEL_FROM && -kneel.getFirst() < -kneel.get(kneel.size() / 2) / 3,
			"not at all until the legs have turned a little, then slowly: " + kneel);
		assertTrue(commands.contains("execute as @e[tag=ct_condemned,limit=1] run damage @s 1 minecraft:out_of_world"));
		assertEquals(1, commands.summons("ct_head").size(), "their head comes off");
		assertEquals(1, commands.summons("ct_pool").size());
		assertTrue(commands.contains(gone("ct_executioner")));
		assertTrue(commands.matching("soul_fire_flame").size() == 1, "they died");
		int cleared = commands.firstTick("kill @e[tag=ct_exec]");
		assertEquals(cleared, commands.firstTick(sitsDown(p(2).id())), "back on their cushion");
		assertEquals(cleared + CircleStage.UNSEEN, commands.firstTick("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"),
			"and seen there, in their own game mode");
	}

	@Test
	void whenTheExecutedPlayerSurvivesTheAxeIsStoppedShort() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		commands.clear();
		controller.handleAction(host, new Action.Execute(2, true, "axe"));
		// How it ends is the show's to tell: the chat says it only once the axe has stopped.
		assertFalse(chat.received(p(1).id(), "Player2 does not die."), "the chat doesn't give the ending away");
		assertTrue(chat.lastState(p(1).id()).seats().get(1).alive());
		ticks(Execution.AXE_CHOP - 1);
		assertFalse(chat.received(p(1).id(), "Player2 does not die."));
		ticks(1);
		assertTrue(chat.received(p(1).id(), "Player2 does not die."), "said at the stroke");
		ticks(200);
		// The executioner and the stand-in have the names of the clips in which the axe stops and they get up again.
		assertEquals(1, commands.matching("CustomName:\"Executioner.axe.survives\"").size());
		assertEquals(1, commands.matching("CustomName:\"" + AxeExecution.BODY_AXE_SURVIVES + "\"").size());
		List<Double> rise = commands.steps("ct_condemned").stream().filter(step -> step > 0).toList();
		assertEquals(Execution.KNEEL_DEPTH, rise.stream().mapToDouble(Double::doubleValue).sum(), 1e-9, "they get up again: " + rise);
		assertEquals(0, commands.steps("ct_condemned").stream().mapToDouble(Double::doubleValue).sum(), 1e-9, "back where they stood");
		assertEquals(0, commands.matching("\"ct_head\"").size(), "they keep their head");
		assertEquals(0, commands.matching("\"ct_pool\"").size(), "no blood");
		assertEquals(1, commands.matching("summon minecraft:item_display").stream().filter(c -> c.contains("totem_of_undying")).count(), "a totem pops out of them");
		assertEquals(1, commands.matching("spared!").size(), "they are spared");
		assertEquals(1, commands.matching("item.shield.block").size());
		assertEquals(0, commands.matching("soul_fire_flame").size());
	}

	@Test
	void atDuskTheTownHearsOfTheExecutionWhenTheBlowFalls() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(null, "axe"))));
		controller.handleAction(host, new Action.Mark(2));
		controller.next(host); // dusk: Player2 is executed, and the night falls
		assertFalse(chat.received(p(1).id(), "Player2 is executed."), "the chat doesn't give the ending away");
		assertEquals(MARKED, cushion(commands, 2), "nor does their seat");
		ticks(Execution.AXE_CHOP - 1);
		assertFalse(chat.received(p(1).id(), "Player2 dies."));
		assertFalse(chat.received(p(1).id(), "Night 2 falls."));
		assertEquals(MARKED, cushion(commands, 2));
		ticks(1);
		assertTrue(chat.received(p(1).id(), "Player2 is executed."), "said at the stroke");
		assertTrue(chat.received(p(1).id(), "Player2 dies."));
		assertTrue(chat.received(p(1).id(), "Night 2 falls."));
		assertEquals(DEAD, cushion(commands, 2));
	}

	@Test
	void aCondemnedPlayerWhoDiesKeepsTheirSeatsLookUntilTheBlow() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.Mark(2));
		assertEquals(MARKED, cushion(commands, 2));
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		assertEquals(MARKED, cushion(commands, 2), "their cushion doesn't give the ending away");
		ticks(Execution.AXE_CHOP - 1);
		assertEquals(MARKED, cushion(commands, 2));
		ticks(1);
		assertEquals(DEAD, cushion(commands, 2), "it turns at the stroke");
	}

	@Test
	void aSparedPlayersSeatLosesTheMarkAtTheStrokeToo() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.Mark(2));
		controller.handleAction(host, new Action.Execute(2, true, "axe"));
		ticks(Execution.AXE_CHOP - 1);
		assertEquals(MARKED, cushion(commands, 2), "as if they were to die");
		ticks(1);
		assertEquals(ALIVE, cushion(commands, 2));
		commands.clear();
		ticks(Execution.END);
		assertEquals("", cushion(commands, 2), "nothing changes it after that");
	}

	/** Whoever is marked and whoever is condemned: until the blow, the seats are drawn the same whether they die or are spared. */
	@Test
	void untilItsEndIsSeenNothingInTheSquareTellsHowAnExecutionEnds() {
		for (int marked : new int[] {2, 3}) {
			List<List<String>> seats = new ArrayList<>();
			for (boolean spared : new boolean[] {false, true}) {
				FivePlayerGame game = FivePlayerGame.seated();
				game.controller().setCircle(game.host(), "minecraft:overworld", 0, 64, 0);
				game.controller().start(game.host());
				game.controller().next(game.host()); // day 1
				game.controller().handleAction(game.host(), new Action.Mark(marked));
				game.controller().handleAction(game.host(), new Action.Execute(2, spared, "axe"));
				for (int i = 1; i < Execution.AXE_CHOP; i++) {
					game.controller().tick();
				}
				seats.add(game.commands().stream().filter(c -> c.contains("ct_cushion") || c.contains("ct_pad") || c.contains("ct_label")).toList());
			}
			assertEquals(seats.getFirst(), seats.getLast(), "with seat " + marked + " marked");
		}
	}

	@Test
	void aCircleLaidAgainDuringAnExecutionStillTellsNothingOfItsEnd() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.Mark(2));
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		List<Runnable> laidAgain = List.of(
			() -> controller.addTraveller(host, UUID.randomUUID(), "Tess", "scapegoat", "good"),
			() -> controller.setCircle(host, "minecraft:overworld", 30, 64, 0));
		for (Runnable again : laidAgain) {
			commands.clear();
			again.run();
			ticks(10);
			List<String> seat = commands.stream().filter(c -> c.startsWith("in minecraft:overworld run summon minecraft:cushion")
				|| c.contains("summon minecraft:cushion")).filter(c -> c.contains("\"ct_s2\"")).toList();
			assertEquals(1, seat.size());
			assertTrue(seat.getFirst().endsWith(MARKED.substring(1)), seat.getFirst());
			assertFalse(commands.contains("Dead"), "nor do the words over it");
		}
		ticks(Execution.AXE_CHOP - 20);
		assertEquals(DEAD, cushion(commands, 2), "it turns at the stroke, as ever");
	}

	@Test
	void theEndOfTheGameWaitsUntilTheExecutionThatBroughtItIsAllButOver() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		int begins = commands.now() + Execution.END - 1;
		commands.clear();
		// Before the axe falls, the Storyteller confirms the win, shows who won, and turns Player1's token over.
		controller.handleAction(host, new Action.ConfirmWin());
		controller.handleAction(host, new Action.ShowResult());
		controller.handleAction(host, new Action.RevealCharacter(1));
		String words = "execute as " + p(2).id() + " run title @s title {text:\"";
		String placed = "execute as " + p(2).id() + " unless entity @s[tag=!ct_gm_survival,tag=!ct_gm_adventure,tag=!ct_gm_creative] "
			+ "in minecraft:overworld anchored eyes run tp @s ";
		ticks(Execution.END - 2);
		// Nothing of it is seen while the execution plays: it would give its end away, and the book would come up through it.
		assertEquals(List.of(), commands.matching(words), "no words across anyone's screen");
		assertEquals(1, commands.matching(placed).size(), "everyone is still at the execution's camera");
		assertEquals(List.of(), commands.matching(Ending.ENDING), "nothing of the ending is in the square");
		ticks(1);
		// A tick before the execution's end it begins: everyone is put at their own seat, and reads that the game has ended.
		assertEquals(List.of(words + "Grimoire reveal\",color:\"gold\",bold:true}"), commands.matching(words));
		assertEquals(2, commands.matching(placed).size(), "everyone is at their own seat now");
		assertTrue(commands.contains("team add ct_good"));
		assertEquals(List.of(), commands.matching("kill @e[tag=ct_exec]"), "the execution isn't cleared away yet");
		ticks(1);
		assertTrue(commands.contains("kill @e[tag=ct_exec]"), "it is a tick later");
		ticks(1);
		// So the end of the game has everyone before the execution would have sat them down.
		assertEquals(List.of(), commands.seating(p(2).id()), "nobody sits down in between");
		assertEquals(List.of(), commands.matching(whisked("ct_standin_s2")), "and no stand-in leaves its seat");
		// What was clicked meanwhile comes as ever: who won once the book lies open, Player1 once their token is out.
		int turned = -1;
		int told = -1;
		while (commands.now() < begins + Ending.tokensSettled(1) + Ending.REVEAL_LAND) {
			ticks(1);
			if (told < 0 && chat.received(p(2).id(), "The Good team has won!")) {
				told = commands.now();
			}
			if (turned < 0 && chat.lastState(p(2).id()).seats().getFirst().revealed() != null) {
				turned = commands.now();
			}
		}
		assertEquals(begins + Ending.BOOK_OPENS + GrimoireBook.BOOK_OPEN_TICKS, commands.firstTick(words + "GOOD\""), "who won");
		assertEquals(commands.firstTick(words + "GOOD\""), told, "and in the chat with it");
		int lands = commands.firstTick("\"ct_ending_s1_figure\"");
		assertTrue(commands.firstTick("\"ct_ending_s1_beam\"") >= commands.firstTick("\"ct_ending_s1_name\""), "the light comes once the token is out");
		assertEquals(lands, commands.firstTick("execute as @e[tag=ct_ending_s1_icon] run data merge entity @s {text:{text:\""), "face up as it lands");
		assertEquals(lands, turned, "and in the grimoires");
	}

	@Test
	void whileTheExecutionThatEndedItIsShownOnlyTheStorytellerKnowsTheGameIsOver() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.setDayTimer(host, 300);
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		controller.requestState(passerby);
		controller.watch(passerby);
		int before = heard(p(1));
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		assertEquals(Phase.ENDED, chat.lastState(host.id()).phase(), "the Storyteller's grimoire turns to the reveal at once");
		assertNull(chat.lastState(host.id()).dayTimer());
		ticks(Execution.AXE_CHOP);
		assertEquals(List.of("Player4 is executed.", "Player4 dies."), heardSince(p(1), before), "the axe has fallen: no more than that");
		// Someone comes back and someone else looks in, in the seconds that are left of the execution.
		controller.playerLeft(p(2).id());
		controller.playerJoined(p(2).id(), p(2).name());
		assertTrue(chat.received(p(2).id(), "Welcome back to the game (day 1)."));
		controller.circle(p(3));
		assertTrue(chat.texts(p(3).id(), Line.Kind.HEADER).getLast().startsWith("The circle (day 1, "), "nor in the chat's list of the circle");
		assertNotNull(controller.whisperRefusal(p(1).id(), p(3).id(), sitting -> true), "nor by a whisper across the circle");
		ticks(Execution.END - Execution.AXE_CHOP - 2);
		for (Actor who : List.of(p(1), p(2), p(4))) {
			assertEquals(Phase.DAY, chat.lastState(who.id()).phase(), who.name() + "'s grimoire: the day goes on");
			assertNotNull(chat.lastState(who.id()).dayTimer(), "and so does its timer");
			assertTrue(chat.lastState(who.id()).hud().timer(), "in the bar too");
		}
		assertEquals(1 - (Execution.END - 2 - Execution.AXE_CHOP + 1) / (300f * 20), controller.timerBar().progress(), 1e-4,
			"which goes on from where it stood as they watched");
		assertEquals(Phase.DAY, chat.lastState(passerby.id()).game().phase(), "the lobby says no more");
		assertFalse(chat.received(p(1).id(), "The game has ended."));
		// The execution is all but over: the end of the game begins, and everyone is told so.
		ticks(1);
		for (Actor who : List.of(p(1), p(2), p(4), passerby, host)) {
			assertEquals("The game has ended.", chat.texts(who.id(), Line.Kind.PUBLIC).getLast(), who.name());
		}
		assertEquals(Phase.ENDED, chat.lastState(p(1).id()).phase());
		assertNull(chat.lastState(p(1).id()).dayTimer());
		assertNull(controller.whisperRefusal(p(1).id(), p(3).id(), sitting -> true));
		controller.circle(p(3));
		assertTrue(chat.texts(p(3).id(), Line.Kind.HEADER).getLast().startsWith("The circle (game over"), "it is no secret now");
		assertNull(controller.timerBar());
		assertEquals(Phase.ENDED, chat.lastState(passerby.id()).game().phase());
	}

	@Test
	void whoeverTakesTheGameOverWhileItsEndWaitsKnowsItAtOnceAndWhoeverRanItNoMore() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		Actor backup = new Actor(UUID.randomUUID(), "Backup", true);
		controller.playerLeft(host.id());
		controller.takeOver(backup);
		controller.requestState(host);
		assertEquals(Phase.ENDED, chat.lastState(backup.id()).phase(), "theirs to tell now");
		assertEquals(Phase.DAY, chat.lastState(host.id()).game().phase(), "outside the game it is the town's to know");
	}

	@Test
	void whenTheGameIsClosedDuringAnExecutionTheTownHearsAtOnceHowItEnded() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		int before = heard(p(1));
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		ticks(Execution.AXE_CHOP - 1);
		assertEquals(List.of(), heardSince(p(1), before), "the chat doesn't give the ending away");
		controller.endGame(host);
		// The show is cut with the game, and its end will never be seen: the town hears now how it ended, and then that
		// the game is closed.
		List<String> told = List.of("Player2 is executed.", "Player2 dies.", "The Storyteller has ended the game.");
		assertEquals(told, heardSince(p(1), before));
		commands.clear();
		ticks(Execution.END);
		assertEquals(told, heardSince(p(1), before), "once: not again when the axe would have fallen");
		assertEquals(List.of(), commands.matching(Execution.EXEC), "nothing more of the show is played");
	}

	@Test
	void aGameHostedWhileTheLastOnesExecutionWasShownHearsNothingOfItAndWaitsForNothing() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		int before = heard(p(1));
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		ticks(10);
		controller.endGame(host);
		// Another Storyteller hosts the next game at once, with the same players, and starts it before the axe would fall.
		Actor next = new Actor(UUID.randomUUID(), "NextHost", true);
		controller.newGame(next, "tb");
		controller.sameSeatsAgain(next);
		for (int i = 1; i <= 5; i++) {
			controller.assign(next, chat.seat("Player" + i), CHARACTERS[i - 1]);
		}
		controller.start(next);
		// The last game's lines were told as it closed, and the next game's are told as they are said: nothing waits for
		// a show that was cut.
		List<String> lastGame = List.of("Player2 is executed.", "Player2 dies.", "The Storyteller has ended the game.");
		List<String> told = new ArrayList<>(lastGame);
		told.add("The game begins. Night 1 falls.");
		assertEquals(told, heardSince(p(1), before));
		ticks(Execution.AXE_CHOP);
		assertEquals(told, heardSince(p(1), before), "nothing of the last game when the axe would have fallen");
		List<String> nextHeard = chat.texts(next.id(), Line.Kind.PUBLIC);
		assertTrue(lastGame.stream().noneMatch(nextHeard::contains), "nor for the next game's Storyteller, who wasn't in it: " + nextHeard);
	}

	@Test
	void aGameHostedOverTheLastOnesEndingTellsThatOnesTownHowItsExecutionEnded() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		int before = heard(p(1));
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		ticks(10);
		assertEquals(List.of(), heardSince(p(1), before), "the chat doesn't give the ending away");
		// Nor does the game to another host, for whom it still goes on.
		Actor other = new Actor(UUID.randomUUID(), "OtherHost", true);
		controller.newGame(other, "tb");
		controller.setCircle(other, "minecraft:overworld", 50, 64, 50);
		controller.handleAction(other, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(null, "pyre"))));
		assertEquals(List.of("Host is already running a game. It must end first.", "Only the Storyteller (Host) can do that.",
			"Only the Storyteller (Host) can change the settings during a game."), chat.texts(other.id(), Line.Kind.ERROR));
		// Over the ending, the Storyteller hosts the next game: the last one's ending goes, and the execution with it.
		controller.newGame(host, "tb");
		List<String> told = List.of("Player4 is executed.", "Player4 dies.", "The game has ended.", "The Good team has won!");
		assertEquals(told, heardSince(p(1), before), "its town hears it now");
		ticks(Execution.AXE_CHOP);
		assertEquals(told, heardSince(p(1), before), "once");
	}

	@Test
	void aGameHostedOverTheLastOnesEndingDuringItsExecutionWaitsForNothingOfIt() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		Actor watcher = new Actor(UUID.randomUUID(), "Watcher", false);
		controller.watch(watcher);
		int before = heard(p(1));
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		ticks(10);
		// The Storyteller hosts the next one over its ending, seats the same players and starts it before the axe would
		// fall.
		controller.newGame(host, "tb");
		commands.clear();
		controller.sameSeatsAgain(host);
		for (int i = 1; i <= 5; i++) {
			controller.assign(host, chat.seat("Player" + i), CHARACTERS[i - 1]);
		}
		controller.start(host);
		// The last game's town heard how its execution ended as the next game was hosted, and the next game's lines are
		// told as they are said: nothing waits for a show that was cut.
		List<String> lastGame = List.of("Player4 is executed.", "Player4 dies.", "The game has ended.", "The Good team has won!");
		List<String> told = new ArrayList<>(lastGame);
		told.add("The game begins. Night 1 falls.");
		assertEquals(told, heardSince(p(1), before));
		assertEquals(List.of("Player4 is executed.", "Player4 dies.", "The game has ended.", "The Good team has won!", "Host is starting a game of Clocktower.",
			"The game begins. Night 1 falls."), chat.texts(watcher.id(), Line.Kind.PUBLIC), "who watched it heard it with its town");
		ticks(Execution.AXE_CHOP);
		assertEquals(told, heardSince(p(1), before), "nothing of the last game when the axe would have fallen");
		assertEquals(List.of(), commands.matching(Execution.EXEC), "nothing more of its show is played");
	}

	@Test
	void anEndingTakenBackDuringItsExecutionChangesNothingForTheTown() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		int before = heard(p(1));
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		ticks(10);
		assertEquals(List.of(), heardSince(p(1), before), "the chat doesn't give the ending away");
		commands.clear();
		controller.handleAction(host, new Action.CancelReveal());
		assertEquals(List.of(), commands, "the execution goes on, with everyone where they are");
		assertEquals(List.of(), heardSince(p(1), before));
		ticks(Execution.AXE_CHOP - 10);
		List<String> told = List.of("Player4 is executed.", "Player4 dies.");
		assertEquals(told, heardSince(p(1), before), "as the axe falls");
		ticks(Execution.END);
		assertEquals(told, heardSince(p(1), before), "that the game was over for a moment, they never learn");
		assertEquals(List.of(), commands.matching(Ending.ENDING), "nothing of the end follows");
	}

	@Test
	void anEndingTakenBackAndCalledAgainDuringItsExecutionBeginsOnce() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		ticks(10);
		controller.handleAction(host, new Action.CancelReveal());
		controller.handleAction(host, new Action.DeclareWinner("good", null));
		ticks(Execution.END);
		assertEquals(1, chat.texts(p(1).id(), Line.Kind.PUBLIC).stream().filter("The game has ended."::equals).count());
		assertEquals(1, commands.stream().filter(command -> command.contains("Grimoire reveal") && command.contains(p(1).id().toString())).count());
	}

	@Test
	void whoeverTakesASeatWhileTheEndStillWaitsHasTheGamesItemsLikeEveryoneElse() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		Actor newcomer = new Actor(UUID.randomUUID(), "Newcomer", false);
		controller.substitute(host, chat.seat("Player3"), newcomer.id(), newcomer.name());
		assertEquals(3, commands.matching("execute as " + newcomer.id() + " unless items entity @s container.*").size());
	}

	@Test
	void whoeverGivesTheirSeatAwayWhileTheEndStillWaitsGetsTheirOwnGameModeBack() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		ticks(10);
		String ownGameMode = "execute as " + p(3).id() + " if entity @s[tag=ct_gm_";
		controller.substitute(host, chat.seat("Player3"), UUID.randomUUID(), "Newcomer");
		commands.clear();
		ticks(Execution.END);
		assertEquals(Phase.ENDED, chat.lastState(host.id()).phase());
		assertFalse(commands.matching(ownGameMode).isEmpty(), "they were watching the execution, and are out of the game");
	}

	@Test
	void whoeverTakesASeatDuringTheEndingHasTheGamesItemsOnceItIsTakenBack() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.declareWinner(host, "good", null);
		ticks(2);
		Actor newcomer = new Actor(UUID.randomUUID(), "Newcomer", false);
		String items = "execute as " + newcomer.id() + " unless items entity @s container.*";
		controller.substitute(host, chat.seat("Player3"), newcomer.id(), newcomer.name());
		assertEquals(List.of(), commands.matching(items), "the game is over");
		controller.handleAction(host, new Action.CancelReveal());
		assertEquals(3, commands.matching(items).size());
	}

	// ---------------------------------------------------------- settings

	@Test
	void theStorytellerChangesTheSettingsInGameAndTheyAreSaved() throws IOException {
		var shown = chat.lastState(host.id()).settings();
		assertEquals(0.6, shown.getAsJsonObject("vote").get("moveSeconds").getAsDouble(), 1e-9, "the grimoire gets the settings");
		assertNull(chat.lastState(p(1).id()).settings(), "players don't");

		controller.nominate(host, chat.seat("Player1"), chat.seat("Player3"));
		controller.startClock(host);
		ticks(61);
		controller.handleAction(host, "{\"a\":\"settings\",\"changes\":{\"vote\":{\"moveSeconds\":1.5,\"pauseSeconds\":1},"
			+ "\"execution\":{\"style\":\"pyre\"},\"circle\":{\"x\":999,\"radius\":6}}}");
		assertTrue(chat.received(host.id(), "Settings saved."));
		ticks(25);
		assertEquals(30, chat.lastState(p(1).id()).vote().clock().move(),
			"a running clock takes the new speed");
		Settings saved = Settings.load(config.resolve(Settings.FILE_NAME), new ArrayList<>());
		assertEquals(1.5, saved.vote().moveSeconds(), 1e-9, "saved to settings.json");
		assertEquals("pyre", saved.executionStyle());
		assertEquals(6, saved.circle().radius(), 1e-9);
		assertEquals(controller.settings().circle().x(), saved.circle().x(), "the circle's position isn't changed from here");

		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(0.0, null, null))));
		assertEquals("Nothing was changed. \"moveSeconds\" must be a number from 0.1 to 10; using 1.5.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		assertEquals(1.5, controller.settings().vote().moveSeconds(), 1e-9);
		controller.handleAction(p(1), new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(2.0, null, null))));
		assertTrue(chat.texts(p(1).id(), Line.Kind.ERROR).getLast().startsWith("You don't have permission"));
	}

	@Test
	void everySettingTheScreenChangesIsTakenAndSaved() throws IOException {
		controller.handleAction(host, ActionJson.write(new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(1.5, 0.8, 2.5),
			new SettingsChange.Day(2.5, 0.0), new SettingsChange.Circle(6.0, "blue", "black"), new SettingsChange.Execution(false, "axe"),
			new SettingsChange.NightDeaths(false, "crows"), new SettingsChange.Clock(false)))));
		assertTrue(chat.received(host.id(), "Settings saved."));
		Settings s = controller.settings();
		assertEquals(new Settings.Vote(1.5, 0.8, 2), s.vote(), "a countdown of 2.5 seconds is kept as 2");
		assertEquals(new Settings.Day(2.5, 0), s.day());
		assertEquals(6, s.circle().radius(), 1e-9);
		assertEquals("blue", s.circle().cushion());
		assertEquals("black", s.circle().deadCushion());
		assertFalse(s.executionAnimation());
		assertEquals("axe", s.executionStyle());
		assertEquals(new Settings.NightDeaths(false, "crows"), s.nightDeaths());
		assertFalse(s.drawnClock());
		assertEquals(s.configJson(), Files.readString(config.resolve(Settings.FILE_NAME)), "and saved");
	}

	@Test
	void aMessageWithNaNOrInfinityIsRefusedInTheSettingsFilesWords() {
		controller.handleAction(host, ActionJson.write(new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(Double.NaN, null, null)))));
		assertEquals("Nothing was changed. \"moveSeconds\" must be a number from 0.1 to 10; using 0.6.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(null, Double.POSITIVE_INFINITY, null))));
		assertEquals("Nothing was changed. \"pauseSeconds\" must be a number from 0 to 10; using 0.4.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		assertEquals(Settings.defaults().vote(), controller.settings().vote());
		assertFalse(chat.received(host.id(), "Settings saved."));
	}

	@Test
	void aRefusedChangeKeepsTheSettingsAndSaysWhatIsWrong() {
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(null, null, new SettingsChange.Circle(null, "blue", null),
			new SettingsChange.Execution(null, "pyre"), new SettingsChange.NightDeaths(null, "crows"), null)));
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(null, "meteor"))));
		assertEquals("Nothing was changed. \"style\" must be one of " + String.join(", ", ExecutionStyle.settingValues()) + "; using pyre.",
			chat.texts(host.id(), Line.Kind.ERROR).getLast());
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.NightDeaths(null, "meteor"))));
		assertEquals("Nothing was changed. night deaths' \"style\" must be one of " + String.join(", ", NightDeathStyle.settingValues())
			+ "; using crows.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(null, null, new SettingsChange.Circle(null, "plaid", null), null, null, null)));
		assertEquals("Nothing was changed. \"cushion\" must be a colour (" + String.join(", ", Settings.CUSHION_COLOURS) + "); using blue.",
			chat.texts(host.id(), Line.Kind.ERROR).getLast());
		assertEquals("pyre", controller.settings().executionStyle(), "the old settings are kept");
		assertEquals("crows", controller.settings().nightDeaths().style());
		assertEquals("blue", controller.settings().circle().cushion());
	}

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
		assertEquals("red", s.circle().cushion());
		// A file from when cushions were blocks: the block's colour is the cushion's.
		Settings old = Settings.parse("{\"circle\": {\"cushion\": \"minecraft:light_blue_wool\", \"deadCushion\": \"gray_wool\"}}", new ArrayList<>());
		assertEquals("light_blue", old.circle().cushion());
		assertEquals("gray", old.circle().deadCushion());
		assertEquals(40, s.vote().ticksPerPlayer());
		assertEquals(2, problems.size());
		assertEquals(s, Settings.parse(s.toJson(), new ArrayList<>()), "saving and loading gives the same settings");

		// The radius fits the players unless it is set.
		Settings.Circle auto = Settings.defaults().circle();
		assertEquals(3.0, auto.radiusFor(5));
		assertTrue(auto.radiusFor(20) > 5);
		assertEquals(8.0, new Settings.Circle(true, "minecraft:overworld", 0, 0, 0, 8, "a:b", "a:c").radiusFor(5));

		// The day's times, and how deaths in the night are shown.
		problems.clear();
		Settings times = Settings.parse("{\"day\": {\"discussionMinutes\": 2.5, \"nominationMinutes\": 0},"
			+ "\"nightDeaths\":{\"automatic\":false,\"style\":\"crows\"},\"clock\":{\"drawn\":false}}", problems);
		assertEquals(List.of(), problems);
		assertEquals(150, times.day().discussionSeconds());
		assertEquals(0, times.day().nominationSeconds());
		assertEquals(new Settings.NightDeaths(false, "crows"), times.nightDeaths());
		assertFalse(times.drawnClock());
		assertEquals(times, Settings.parse(times.toJson(), new ArrayList<>()));
		Settings bad = Settings.parse("{\"nightDeaths\":{\"style\":\"meteor\"}}", problems);
		assertEquals(NightDeathStyle.RANDOM, bad.nightDeaths().style());
		assertTrue(problems.getLast().contains("must be one of random, reaper, crows, ghost, clock"));
		assertTrue(Settings.defaults().nightDeaths().automatic());
		assertTrue(Settings.defaults().drawnClock());
	}
}
