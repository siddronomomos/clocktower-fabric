package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.SettingsChange;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The voting clock in the square, told everything by the test as a circle tells it: how it is laid, how its hands
 * follow a nomination and the count, how it ticks while nobody is nominated, and how the shows hide it.
 */
class SquareClockTest {
	/** A circle in the nether, its middle where x and z differ: every command the clock runs says just where it is. */
	private static final Settings PLACED = Settings.defaults().withCircle(Settings.defaults().circle().at("minecraft:the_nether", 10.5, 64, -3.5));
	private static final String IN = "execute in minecraft:the_nether run ";
	private static final String HAND = "ct_hand";
	private static final SettingsChange.Circle WIDER = new SettingsChange.Circle(6.0, null, null);
	private static final SettingsChange.Clock OF_BLOCKS = new SettingsChange.Clock(false);
	private static final String HOUR = "ct_hour";
	/** Nobody is nominated and nothing is counted. */
	private static final Stage.View IDLE = new Stage.View(seats(), null, "");
	/** Player2 has nominated Player3. */
	private static final Stage.View NOMINATED = new Stage.View(seats(), null, "", 2, 3);
	/** What puts the clock and the text over it out of sight... */
	private static final List<String> HIDDEN = List.of(
		"execute as @e[tag=ct_hand] run data merge entity @s {view_range:0f}",
		"execute as @e[tag=ct_hour] run data merge entity @s {view_range:0f}",
		"execute as @e[tag=ct_hub] run data merge entity @s {view_range:0f}",
		"execute as @e[tag=ct_centre] run data merge entity @s {view_range:0f}");
	/** ...and what brings them back. */
	private static final List<String> BACK = List.of(
		"execute as @e[tag=ct_hand] run data merge entity @s {view_range:1f}",
		"execute as @e[tag=ct_hour] run data merge entity @s {view_range:1f}",
		"execute as @e[tag=ct_hub] run data merge entity @s {view_range:1f}",
		"execute as @e[tag=ct_centre] run data merge entity @s {view_range:1f}");

	private Commands commands;
	private RecordingStage stage;
	private SquareClock clock;

	private static List<Stage.SeatView> seats() {
		List<Stage.SeatView> seats = new ArrayList<>();
		for (int id = 1; id <= 5; id++) {
			seats.add(new Stage.SeatView(id, new UUID(0, id), "Player" + id, true, true, false, false, null));
		}
		return seats;
	}

	/** The votes on Player2's nomination of Player3 being counted, the long hand bound for {@code seat}. */
	private static Stage.View counting(int seat, int moveTicks, int countdown) {
		return new Stage.View(seats(), new Stage.ClockView(3, seat, 0, moveTicks, countdown, 0, 3, false), "", 2, 3);
	}

	private static Settings changed(SettingsChange.Circle circle, SettingsChange.Clock clock) {
		return PLACED.with(new SettingsChange(null, null, circle, null, null, clock), new ArrayList<>());
	}

	/** What tells a hand how long its moves take. */
	private static String told(String hand, int ticks) {
		return "data merge entity @e[tag=" + hand + ",limit=1] {teleport_duration:" + ticks + "}";
	}

	/** How a turn of a hand begins: all of it but where the hand points. */
	private static String turning(String hand) {
		return IN + "tp @e[tag=" + hand + ",limit=1] 10.5 " + (hand.equals(HAND) ? "64.02" : "64.08") + " -3.5 ";
	}

	private static String turn(String hand, String yaw) {
		return turning(hand) + yaw + " 0";
	}

	/** A seat placed by hand, {@code dx} east and {@code dz} south of the middle of the circle. */
	private static Settings.Pos fromTheMiddle(double dx, double dz) {
		return new Settings.Pos(10.5 + dx, 64, -3.5 + dz);
	}

	private static List<String> twice(List<String> commands) {
		List<String> out = new ArrayList<>(commands);
		out.addAll(commands);
		return out;
	}

	@BeforeEach
	void placeTheCircle() {
		placeAt(PLACED);
	}

	/** A circle with these settings, never drawn, and a clock of its own that the test tells everything. */
	private void placeAt(Settings settings) {
		commands = new Commands();
		CircleStage circle = new CircleStage(settings, commands);
		stage = new RecordingStage(circle, commands);
		clock = new SquareClock(circle, commands);
	}

	private void ticks(int n) {
		for (int i = 0; i < n; i++) {
			stage.tick();
		}
	}

	/** Each tick the circle runs what was left for it, and then the clock is told the time (a built circle tells it first). */
	private void ticksTelling(Stage.View view, int n) {
		for (int i = 0; i < n; i++) {
			stage.tick();
			clock.tick(view, commands.now());
		}
	}

	@Test
	void aDrawnClockLiesInTheMiddleOfTheCircleWithBothHandsPointingNorth() {
		clock.lay(5);
		assertEquals(List.of(
			IN + "summon minecraft:item_display 10.5 64.02 -3.5 {Tags:[\"clocktower\",\"ct_hand\"],Rotation:[180f,0f],"
				+ "item:{id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"clocktower:clock_hand_long\"}},"
				+ "transformation:{left_rotation:[0.5f,0.5f,-0.5f,0.5f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,1f],scale:[2f,2f,1f]}}",
			IN + "summon minecraft:item_display 10.5 64.08 -3.5 {Tags:[\"clocktower\",\"ct_hour\"],Rotation:[180f,0f],"
				+ "item:{id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"clocktower:clock_hand_short\"}},"
				+ "transformation:{left_rotation:[0.5f,0.5f,-0.5f,0.5f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0.9f],scale:[1.8f,1.8f,1f]}}",
			IN + "summon minecraft:item_display 10.5 64.12 -3.5 {Tags:[\"clocktower\",\"ct_hub\"],"
				+ "item:{id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"clocktower:clock_hub\"}},"
				+ "transformation:{left_rotation:[-0.70710677f,0f,0f,0.70710677f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.4f,0.4f,2f]}}"),
			commands);
	}

	@Test
	void aClockOfBlocksIsLaidInTheSameProportions() {
		placeAt(changed(null, OF_BLOCKS));
		clock.lay(5);
		assertEquals(List.of(
			IN + "summon minecraft:block_display 10.5 64.02 -3.5 {Tags:[\"clocktower\",\"ct_hand\"],Rotation:[180f,0f],block_state:\"minecraft:gold_block\","
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.03f,0f,0f],scale:[0.06f,0.06f,2f]}}",
			IN + "summon minecraft:block_display 10.5 64.08 -3.5 {Tags:[\"clocktower\",\"ct_hour\"],Rotation:[180f,0f],block_state:\"minecraft:iron_block\","
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.027f,0f,0f],scale:[0.054f,0.06f,1.8f]}}",
			IN + "summon minecraft:block_display 10.5 64 -3.5 {Tags:[\"clocktower\",\"ct_hub\"],block_state:\"minecraft:netherite_block\","
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.08f,0f,-0.08f],scale:[0.16f,0.16f,0.16f]}}"),
			commands);

		// On a wider circle the hands are longer and broader and the hub is broader, but none of them is any thicker.
		placeAt(changed(WIDER, OF_BLOCKS));
		clock.lay(5);
		assertEquals(List.of(
			IN + "summon minecraft:block_display 10.5 64.02 -3.5 {Tags:[\"clocktower\",\"ct_hand\"],Rotation:[180f,0f],block_state:\"minecraft:gold_block\","
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.075f,0f,0f],scale:[0.15f,0.06f,5f]}}",
			IN + "summon minecraft:block_display 10.5 64.08 -3.5 {Tags:[\"clocktower\",\"ct_hour\"],Rotation:[180f,0f],block_state:\"minecraft:iron_block\","
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.068f,0f,0f],scale:[0.135f,0.06f,4.5f]}}",
			IN + "summon minecraft:block_display 10.5 64 -3.5 {Tags:[\"clocktower\",\"ct_hub\"],block_state:\"minecraft:netherite_block\","
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.2f,0f,-0.2f],scale:[0.4f,0.16f,0.4f]}}"),
			commands);
	}

	@Test
	void onlyTheChoiceBetweenDrawnAndBlocksLaysTheClockAnotherWay() {
		assertTrue(clock.looksOtherwise(changed(null, OF_BLOCKS)));
		assertFalse(clock.looksOtherwise(PLACED));
		assertFalse(clock.looksOtherwise(PLACED.withCircle(PLACED.circle().at("minecraft:overworld", 5, 64, 5))), "a moved circle is the circle's to see");
		assertFalse(clock.looksOtherwise(changed(WIDER, null)), "and so is a wider one");
	}

	@Test
	void theLongHandReachesToABlockShortOfTheNearestCushion() {
		placeAt(changed(WIDER, null));
		clock.lay(0);
		assertTrue(commands.getFirst().endsWith("translation:[0f,0f,2.5f],scale:[5f,5f,1f]}}"), "no seats yet: the circle's own radius");
		assertTrue(commands.get(1).endsWith("translation:[0f,0f,2.25f],scale:[4.5f,4.5f,1f]}}"), "the short hand nine tenths as long");
		assertTrue(commands.get(2).endsWith("scale:[1f,1f,2f]}}"), "the hub a fifth of it across");

		placeAt(PLACED.withCircle(PLACED.circle().withSeat(0, fromTheMiddle(0, -2.5))));
		clock.lay(5);
		assertTrue(commands.getFirst().endsWith("translation:[0f,0f,0.75f],scale:[1.5f,1.5f,1f]}}"), "a seat brought in closer");

		placeAt(PLACED.withCircle(PLACED.circle().withSeat(4, fromTheMiddle(-1.5, 0))));
		clock.lay(5);
		assertTrue(commands.getFirst().endsWith("translation:[0f,0f,0.5f],scale:[1f,1f,1f]}}"), "however close, a hand is a block long");
	}

	@Test
	void aNominationSendsTheShortHandToTheNominatorAndTheLongHandToTheNomineeClockwise() {
		clock.moveHands(NOMINATED);
		assertEquals(List.of(told(HOUR, 12), told(HAND, 9)), commands, "how long the hands' moves take, first");
		ticks(9);
		// The long hand goes two fifths of the way round: a display turns the short way, so that is made in two moves.
		assertEquals(List.of(told(HOUR, 12), told(HAND, 9), turn(HOUR, "252"), turn(HAND, "252"), turn(HAND, "324")), commands);
		assertEquals(1, commands.firstTick(turn(HOUR, "252")), "a tick after the hand heard how long it takes");
		assertEquals(1, commands.firstTick(turn(HAND, "252")));
		assertEquals(9, commands.firstTick(turn(HAND, "324")), "once the first move is over");

		commands.clear();
		clock.moveHands(NOMINATED);
		ticks(20);
		assertEquals(List.of(), commands, "the same nomination again moves nothing");
	}

	@Test
	void aHandOnlyMovesForSomeoneInTheCircle() {
		clock.moveHands(NOMINATED);
		ticks(9);
		commands.clear();
		clock.moveHands(new Stage.View(seats(), null, "", 9, 8));
		ticks(30);
		assertEquals(List.of(), commands, "neither of them is sitting in the circle");

		clock.moveHands(new Stage.View(seats(), null, "", 9, 4));
		ticks(30);
		assertEquals(List.of(), commands.matching(HOUR));
		assertEquals(List.of(told(HAND, 12), turn(HAND, "36")), commands);
	}

	@Test
	void aHandWithinHalfADegreeOfItsSeatStaysWhereItIs() {
		placeAt(PLACED.withCircle(PLACED.circle().withSeat(0, fromTheMiddle(0.01, -3))));
		clock.moveHands(new Stage.View(seats(), null, "", 1, 3));
		ticks(9);
		assertEquals(List.of(), commands.matching(HOUR));
	}

	@Test
	void aHandTwoDegreesFromItsSeatSwingsToIt() {
		placeAt(PLACED.withCircle(PLACED.circle().withSeat(0, fromTheMiddle(0.1, -3))));
		clock.moveHands(new Stage.View(seats(), null, "", 1, 3));
		ticks(9);
		assertEquals(List.of(told(HOUR, 12), turn(HOUR, "181.909")), commands.matching(HOUR));
	}

	@Test
	void theHandsPointAtASeatPlacedByHandWhereItIs() {
		// Player2's seat is due east of the middle, not where the circle would have it.
		placeAt(PLACED.withCircle(PLACED.circle().withSeat(1, fromTheMiddle(3, 0))));
		clock.moveHands(NOMINATED);
		ticks(9);
		assertEquals(List.of(told(HOUR, 12), turn(HOUR, "270")), commands.matching(HOUR), "the short hand, at the nominator");
		commands.clear();
		clock.moveHands(counting(2, 12, 0));
		assertEquals(List.of(told(HAND, 12), turn(HAND, "270")), commands, "the long hand, as the count reaches them");
	}

	@Test
	void theCountTakesTheLongHandFromVoterToVoterAtTheCountsOwnSpeed() {
		clock.moveHands(counting(3, 12, 3));
		ticks(9);
		assertEquals(List.of(told(HOUR, 12), told(HAND, 9), turn(HOUR, "252"), turn(HAND, "252"), turn(HAND, "324")), commands,
			"before the count starts, the hands swing as for the nomination");

		commands.clear();
		clock.moveHands(counting(3, 12, 2));
		assertEquals(List.of(), commands, "the countdown goes on: nothing moves");
		clock.moveHands(counting(4, 12, 0));
		assertEquals(List.of(told(HAND, 12), turn(HAND, "36")), commands, "on to the next voter at once, in the count's time");
		clock.moveHands(counting(4, 12, 0));
		assertEquals(2, commands.size(), "and it stays there");
		clock.moveHands(counting(5, 100, 0));
		assertEquals(List.of(told(HAND, 12), turn(HAND, "36"), told(HAND, 59), turn(HAND, "108")), commands,
			"a move slower than a display can make takes as long as one can");
		assertEquals(commands.now(), commands.firstTick(turn(HAND, "108")), "at once");
		clock.moveHands(counting(1, 12, 0));
		assertEquals(List.of(told(HAND, 12), turn(HAND, "36"), told(HAND, 59), turn(HAND, "108"), told(HAND, 12), turn(HAND, "180")),
			commands, "and on round to the first seat");
	}

	@Test
	void whileNobodyIsNominatedEachHandStepsOnOnceASecond() {
		ticksTelling(IDLE, 40);
		assertEquals(List.of(told(HAND, 3), told(HOUR, 3), turn(HAND, "186"), turn(HOUR, "180.5"), turn(HAND, "192"), turn(HOUR, "181")),
			commands);
		assertEquals(20, commands.firstTick(told(HAND, 3)));
		assertEquals(21, commands.firstTick(turn(HAND, "186")), "a tick after the hand heard how long it takes");
		assertEquals(40, commands.firstTick(turn(HAND, "192")), "then at once");
	}

	@Test
	void theClockOnlyTicksWhileNobodyIsNominatedAndNothingIsCounted() {
		List<Stage.View> busy = List.of(NOMINATED, counting(4, 12, 0), new Stage.View(seats(), null, "", 2, -1),
			new Stage.View(seats(), null, "", -1, 3), new Stage.View(seats(), new Stage.ClockView(3, 4, 0, 12, 0, 0, 3, false), "", -1, -1));
		for (Stage.View view : busy) {
			clock.tick(view, 20);
		}
		assertEquals(List.of(), commands);
		clock.tick(IDLE, 19);
		clock.tick(IDLE, 21);
		assertEquals(List.of(), commands, "nor between its steps");
	}

	@Test
	void afterAVoteTheClockTicksOnFromWhereItsHandsPointAndTheNextNominationSendsThemRoundAgain() {
		clock.moveHands(NOMINATED);
		ticks(9);
		commands.clear();
		clock.moveHands(IDLE);
		assertEquals(List.of(), commands, "the hands stay where they are");
		ticksTelling(IDLE, 12);
		assertEquals(List.of(told(HAND, 3), told(HOUR, 3), turn(HAND, "330"), turn(HOUR, "252.5")), commands);

		// Each hand has just passed its seat: it goes almost all the way round again, clockwise, in three moves.
		commands.clear();
		clock.moveHands(NOMINATED);
		assertEquals(List.of(told(HOUR, 15), told(HAND, 14)), commands);
		ticks(30);
		assertEquals(List.of(turn(HOUR, "12.333"), turn(HOUR, "132.167"), turn(HOUR, "252")), commands.matching(turning(HOUR)));
		assertEquals(List.of(turn(HAND, "88"), turn(HAND, "206"), turn(HAND, "324")), commands.matching(turning(HAND)));
	}

	@Test
	void aClockLaidAgainStartsFromNorthAndIsToldEverythingAgain() {
		clock.moveHands(NOMINATED);
		ticks(9);
		clock.removed();
		clock.lay(5);
		commands.clear();
		clock.moveHands(NOMINATED);
		ticks(9);
		assertEquals(List.of(told(HOUR, 12), told(HAND, 9), turn(HOUR, "252"), turn(HAND, "252"), turn(HAND, "324")), commands);
	}

	@Test
	void itComesBackOnlyWhenNoShowHidesItAnyMore() {
		// An execution, and a revival begun while it plays: each puts the clock out of sight.
		clock.inSight(false);
		clock.inSight(false);
		assertEquals(twice(HIDDEN), commands);
		commands.clear();
		clock.inSight(true);
		assertEquals(List.of(), commands, "the revival is over, but the execution still plays");
		clock.inSight(true);
		assertEquals(BACK, commands, "back once both are over");
	}

	@Test
	void aClockLaidAgainWhileAShowHidesItIsLaidOutOfSight() {
		// The circle is laid again while an execution plays: the new clock, and the text over it, go out of sight at once.
		clock.inSight(false);
		clock.removed();
		clock.lay(5);
		commands.clear();
		clock.laid();
		assertEquals(HIDDEN, commands);

		// A revival begins before the execution is over, and ends after it.
		commands.clear();
		clock.inSight(false);
		clock.inSight(true);
		assertEquals(HIDDEN, commands, "the execution is over, but the revival still plays");
		commands.clear();
		clock.inSight(true);
		assertEquals(BACK, commands, "back once both are over");
	}

	@Test
	void closingTheGameForgetsTheShowsThatHidTheClock() {
		// The game is closed during a show, whose end never comes: the next game's clock is laid in sight.
		clock.inSight(false);
		clock.showsCut();
		clock.removed();
		clock.lay(5);
		commands.clear();
		clock.laid();
		assertEquals(List.of(), commands, "no show hides it");

		// A show of that game hides it, and is over.
		clock.inSight(false);
		commands.clear();
		clock.inSight(true);
		assertEquals(BACK, commands);
	}
}
