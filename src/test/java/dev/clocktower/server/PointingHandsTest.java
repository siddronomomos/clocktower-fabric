package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.SettingsChange;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Players pointing at each other, as the circle shows it: a small hand before each chair, whom over it, and how many over a head. */
class PointingHandsTest {
	private static final Settings PLACED = Settings.defaults().withCircle(Settings.defaults().circle().at("minecraft:overworld", 0.5, 64, 0.5));
	/** The same circle with its clock made of blocks, for players without the mod. */
	private static final Settings OF_BLOCKS = PLACED.with(new SettingsChange(null, null, null, null, null, new SettingsChange.Clock(false)), new ArrayList<>());

	private final Commands commands = new Commands();
	private CircleStage circle;
	private RecordingStage stage;

	@BeforeEach
	void aCircleOfFive() {
		circle = new CircleStage(PLACED, commands);
		stage = new RecordingStage(circle, commands);
		show(5, null);
		commands.clear();
	}

	/** The circle with each of these pointing at another, by seat; null: nobody is asked to. */
	private void show(int count, Map<Integer, Integer> pointing) {
		List<Stage.SeatView> seats = new ArrayList<>();
		for (int id = 1; id <= count; id++) {
			seats.add(new Stage.SeatView(id, new UUID(0, id), "Player" + id, true, true, false, false, null));
		}
		stage.show(new Stage.View(seats, null, "", -1, -1, pointing));
	}

	private static Map<Integer, Integer> pointing(int... pairs) {
		Map<Integer, Integer> pointing = new TreeMap<>();
		for (int i = 0; i < pairs.length; i += 2) {
			pointing.put(pairs[i], pairs[i + 1]);
		}
		return pointing;
	}

	@Test
	void aHandFloatsBeforeWhoeverPointsWithTheNameOverIt() {
		show(5, pointing(1, 1));
		assertEquals(List.of("execute in minecraft:overworld run summon minecraft:item_display 0.5 64.48 -1 {Tags:[\"clocktower\",\"ct_finger\",\"ct_s1\"],"
			+ "Rotation:[0f,25f],item:{id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"clocktower:clock_finger\"}},"
			+ "transformation:{left_rotation:[0.50000f,-0.50000f,0.50000f,0.50000f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[1.2f,1.2f,2f]}}"),
			commands.summons("ct_finger"), "back at themselves: turned right round from the way their chair faces");
		assertEquals(1, commands.summons("ct_finger_name").size());
		assertTrue(commands.summons("ct_finger_name").getFirst().contains("text:{text:\"☞ Player1\",color:\"gold\",bold:1b}"));
		commands.clear();
		show(5, pointing(1, 1));
		assertEquals(List.of(), commands, "nothing changed");
		show(5, pointing(1, 3));
		assertEquals(List.of(), commands.summons("ct_finger"));
		assertTrue(commands.matching("tag=ct_finger,tag=ct_s1]").getFirst().contains("{start_interpolation:0,interpolation_duration:6,transformation:"), "it turns");
		assertTrue(commands.contains("data merge entity @e[tag=ct_finger_name,tag=ct_s1,limit=1] {text:{text:\"☞ Player3\",color:\"gold\",bold:1b}}"));
		commands.clear();
		show(5, pointing());
		assertEquals(List.of("kill @e[tag=ct_finger,tag=ct_s1]", "kill @e[tag=ct_finger_name,tag=ct_s1]"), commands.matching("tag=ct_s1]").stream()
			.filter(command -> command.startsWith("kill")).toList());
	}

	@Test
	void howManyPointAtSomebodyIsOverTheirHead() {
		show(5, pointing(1, 3, 2, 3));
		assertEquals(1, commands.summons("ct_finger_count").size());
		assertTrue(commands.summons("ct_finger_count").getFirst().contains("\"ct_s3\"") && commands.summons("ct_finger_count").getFirst().contains("{text:\"2\",color:\"gold\",bold:1b}"));
		commands.clear();
		show(5, pointing(1, 3, 2, 4));
		assertEquals(List.of("data merge entity @e[tag=ct_finger_count,tag=ct_s3,limit=1] {text:{text:\"1\",color:\"gold\",bold:1b}}"), commands.matching("ct_finger_count,"));
		assertEquals(1, commands.summons("ct_finger_count").size());
		commands.clear();
		show(5, null);
		assertEquals(List.of("kill @e[tag=ct_finger_count,tag=ct_s3]", "kill @e[tag=ct_finger_count,tag=ct_s4]"), commands.matching("ct_finger_count"));
	}

	/** The clock's own hands would seem to point at somebody too: they are out of sight meanwhile, and its words aren't. */
	@Test
	void theClocksHandsAreAwayMeanwhile() {
		show(5, pointing());
		assertEquals(Commands.sight("ct_hand", false), commands.matching("ct_hand]").getFirst());
		assertEquals(Commands.sight("ct_hub", false), commands.matching("ct_hub]").getFirst());
		assertTrue(commands.contains(Commands.sight("ct_centre", true)));
		commands.clear();
		show(5, pointing(1, 2));
		assertEquals(List.of(), commands.matching("ct_hand]"));
		stage.settingsChanged(OF_BLOCKS);
		assertTrue(commands.contains(Commands.sight("ct_hand", false)), "laid again meanwhile");
		commands.clear();
		show(5, null);
		assertEquals(List.of(Commands.sight("ct_hand", true)), commands.matching("ct_hand]"));
	}

	/** Its own clock made of blocks is for players without the mod: they see an arrow that every game has. */
	@Test
	void aCircleLaidAgainHasThemAgain() {
		show(5, pointing(1, 3));
		commands.clear();
		stage.settingsChanged(OF_BLOCKS);
		assertEquals(1, commands.summons("ct_finger").size());
		assertTrue(commands.summons("ct_finger").getFirst().contains("item:{id:\"minecraft:arrow\",count:1}"));
	}

	/** In a circle set wide, where all sit far off, the hands and the names are larger; and still nothing of a hand is near a chair or the next hand. */
	@Test
	void inAWideCircleTheyAreLarger() {
		Pattern laid = Pattern.compile("item_display ([-0-9.]+) ([-0-9.]+) ([-0-9.]+) .*scale:\\[([0-9.]+)f");
		for (int radius : new int[] {0, 6, 8, 12, 20}) {
			for (int count : new int[] {5, 7, 12, 15, 20}) {
				if (radius > 0 && radius < Settings.defaults().circle().radiusFor(count)) {
					continue;
				}
				circle = new CircleStage(PLACED.with(new SettingsChange(null, null, new SettingsChange.Circle((double) radius, null, null), null, null, null), new ArrayList<>()), commands);
				stage = new RecordingStage(circle, commands);
				show(count, null);
				commands.clear();
				show(count, pointing(1, 2, 2, 1));
				List<double[]> hands = new ArrayList<>();
				for (String command : commands.summons("ct_finger")) {
					Matcher at = laid.matcher(command);
					assertTrue(at.find(), command);
					hands.add(new double[] {Double.parseDouble(at.group(1)), Double.parseDouble(at.group(2)), Double.parseDouble(at.group(3)), Double.parseDouble(at.group(4))});
				}
				String which = count + " seats, radius " + radius;
				double length = hands.getFirst()[3];
				assertTrue(length >= 1.2 && length <= 3, which + ": " + length);
				double[] own = circle.seatPlace(0, count);
				assertEquals(0.9, Math.hypot(hands.get(0)[0] - own[0], hands.get(0)[2] - own[2]) - length / 2, 0.01, which + ": its own chair");
				assertTrue(Math.hypot(hands.get(0)[0] - hands.get(1)[0], hands.get(0)[2] - hands.get(1)[2]) > length, which + ": the next hand");
				assertEquals(0.23, hands.getFirst()[1] - 64 - length / 2 * Math.sin(Math.toRadians(25)), 0.01, which + ": the floor");
				if (radius == 12 && count == 7) {
					assertEquals(3, length, 0.01);
					assertTrue(commands.summons("ct_finger_name").getFirst().contains("scale:[1.5f,1.5f,1.5f]"), commands.summons("ct_finger_name").getFirst());
				}
			}
		}
	}

	private static final Pattern LAID = Pattern.compile("item_display ([-0-9.]+) ([-0-9.]+) ([-0-9.]+) .*Rotation:\\[([-0-9.]+)f.*left_rotation:\\[([-0-9.]+)f,([-0-9.]+)f,([-0-9.]+)f,([-0-9.]+)f\\]");

	/** Wherever they sit and at whomever they point, the hand points there: seen from above, its picture's length goes that way. */
	@Test
	void eachPointsWhereItShould() {
		// The gold hand's tip is at the right of its picture; the arrow's, with a clock made of blocks, at the top right.
		everyonePointsAtEveryone(PLACED, new double[] {1, 0, 0});
		everyonePointsAtEveryone(OF_BLOCKS, new double[] {1, 1, 0});
	}

	/** Each in turn, in circles with these settings: the {@code tip} of the hand, seen from the middle of its picture, is always that way. */
	private void everyonePointsAtEveryone(Settings settings, double[] tip) {
		circle = new CircleStage(settings, commands);
		stage = new RecordingStage(circle, commands);
		for (int count : new int[] {5, 8, 15, 20}) {
			for (int from = 1; from <= count; from++) {
				for (int to = 1; to <= count; to++) {
					show(count, null);
					commands.clear();
					show(count, pointing(from, to));
					String summoned = commands.summons("ct_finger").getFirst();
					Matcher laid = LAID.matcher(summoned);
					assertTrue(laid.find(), summoned);
					double x = Double.parseDouble(laid.group(1));
					double z = Double.parseDouble(laid.group(3));
					Show.Quat turn = new Show.Quat(Double.parseDouble(laid.group(5)), Double.parseDouble(laid.group(6)), Double.parseDouble(laid.group(7)),
						Double.parseDouble(laid.group(8)));
					// (A display turns what it shows half round, before it turns it as it is told.)
					double[] points = turn.rotate(new double[] {-tip[0], tip[1], tip[2]});
					double yaw = Double.parseDouble(laid.group(4)) + CircleStage.yawToward(points[0], points[2]);
					double[] place = circle.seatPlace(to - 1, count);
					double wanted = CircleStage.yawToward(place[0] - x, place[2] - z);
					double off = Math.abs(((yaw - wanted) % 360 + 540) % 360 - 180);
					assertTrue(off < 0.1, count + " seats, " + from + " at " + to + ": " + yaw + ", not " + wanted + ": " + summoned);
				}
			}
		}
	}
}
