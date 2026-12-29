package dev.clocktower.server;

import static dev.clocktower.server.CircleStage.TAG;
import static dev.clocktower.server.CircleStage.num;

import dev.clocktower.server.Stage.ClockView;
import dev.clocktower.server.Stage.View;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The voting clock as the town sees it in the square: two hands and a hub lying on the floor in the middle of the
 * circle, in proportion to it. While nobody is nominated it ticks like any clock. A nomination sends its hands round
 * clockwise: the short one to the nominator, the long one to the nominee; then the long hand goes round while the
 * votes are counted. Whose turn it is, and how fast the count goes, is the day's voting clock's to say: this one shows
 * it.
 */
final class SquareClock {
	/** The tags of its parts: the long hand, the short hand and the hub. */
	private static final String HAND = "ct_hand";
	private static final String HOUR = "ct_hour";
	private static final String HUB = "ct_hub";
	/** The parts of the voting clock at the centre of the circle: its two hands, its hub and the text over it. */
	private static final String[] PARTS = {HAND, HOUR, HUB, CircleStage.CENTRE};
	/** The hands lie on the floor like a clock face, so the centre stays free for executions. */
	static final double HAND_HEIGHT = 0.02;
	/** The short hand lies on top of the long one. */
	private static final double HOUR_HEIGHT = 0.08;
	/** How long a hand takes to swing to a new nominator or nominee: at least this, and this long for a whole turn. */
	private static final int SWING_TICKS = 12;
	private static final int FULL_TURN_TICKS = 44;
	/** A display turns the short way round: a clockwise swing longer than this is made in steps. */
	private static final double SWING_STEP = 120;
	/** The idle clock: each hand moves once in this many ticks, quickly, like a hand that ticks. */
	private static final int TICK_EVERY = 20;
	private static final int TICK_MOVE = 3;
	/** How far each hand goes with a tick, in degrees: the long one all the way round in a minute. */
	private static final double LONG_TICK = 6;
	private static final double SHORT_TICK = 0.5;
	/** The short hand is this much of the long one. */
	private static final double SHORT_HAND = 0.9;
	/** The hub is this much of the long hand across. */
	private static final double HUB_SIZE = 0.2;
	/** The longest move Minecraft gives a display, in ticks. */
	private static final int MAX_TELEPORT_TICKS = 59;
	/**
	 * Turns a flat item picture (its length along the texture's x, its face towards +z) so it lies on the floor
	 * pointing the way the entity faces (+z). Item displays are drawn turned half way round, which this undoes.
	 */
	private static final String LIE_ALONG = "[0.5f,0.5f,-0.5f,0.5f]";
	/** The same, for one that is turned besides. */
	static final Show.Quat LYING_ALONG = new Show.Quat(0.5, 0.5, -0.5, 0.5);
	/** Lays a flat item picture on the floor, face up. */
	private static final String LIE_FLAT = "[-0.70710677f,0f,0f,0.70710677f]";

	private final CircleStage circle;
	private final Consumer<String> run;
	/** The seats the clock's hands point at (-1: nobody; the hands tick). */
	private int shownHourSeat = -1;
	private int shownMinuteSeat = -1;
	/** Which way each hand points (a yaw: 180 is north, and it grows clockwise), and how long its moves take. */
	private double longYaw = 180;
	private double shortYaw = 180;
	private final Map<String, Integer> handTicks = new HashMap<>();
	/** How long the long hand is, as the clock was last laid. */
	private double handLength = 1;
	/** How many of the shows playing have the clock out of sight. */
	private int hiddenBy;
	/** Whether its hands and hub are out of sight for as long as players point at each other: they would seem to point too. */
	private boolean handsAway;

	/** The clock of this circle: the circle says where the seats are and runs what comes later; the clock's own commands go to {@code run}. */
	SquareClock(CircleStage circle, Consumer<String> run) {
		this.circle = circle;
		this.run = run;
	}

	/**
	 * Summons the clock in the middle of a circle of {@code count} seats, both hands pointing north. It is laid after
	 * {@link #removed}, which sets the clock's own record of its hands back to match.
	 */
	void lay(int count) {
		Settings.Circle c = circle.settings().circle();
		// The long hand reaches almost to the nearest cushion; the short one is nearly as long. Everything about the
		// clock is in proportion to that length: how broad the hands are, and how big the hub.
		double nearest = Double.MAX_VALUE;
		for (int i = 0; i < count; i++) {
			double[] place = circle.seatPlace(i, count);
			nearest = Math.min(nearest, Math.hypot(place[0] - c.x(), place[2] - c.z()));
		}
		handLength = Math.max(1.0, (count == 0 ? c.radiusFor(count) : nearest) - 1.0);
		double hourLength = handLength * SHORT_HAND;
		if (circle.settings().drawnClock()) {
			drawnClock(handLength, hourLength);
		} else {
			blockClock(handLength, hourLength);
		}
	}

	/**
	 * The circle has been taken away, and the clock with it: the next one is laid pointing north, its hands told
	 * everything afresh. The shows still playing hide it as they hid this one ({@link #laid}).
	 */
	void removed() {
		shownHourSeat = -1;
		shownMinuteSeat = -1;
		longYaw = 180;
		shortYaw = 180;
		handTicks.clear();
	}

	/** Where the long hand points (a yaw), and how long it is: a show that has a hand of its own begins with one like it. */
	double longHand() {
		return longYaw;
	}

	double handLength() {
		return handLength;
	}

	/** Whether these settings lay the clock another way: drawn by the mod, or made of blocks. */
	boolean looksOtherwise(Settings newSettings) {
		return newSettings.drawnClock() != circle.settings().drawnClock();
	}

	/**
	 * The clock has two hands. While nobody is nominated they tick (see {@link #tick}). When someone is nominated,
	 * the short hand swings clockwise to the nominator and the long hand to the nominee. While the votes are
	 * counted, the long hand goes round from player to player, stopping at each.
	 */
	void moveHands(View view) {
		int count = view.seats().size();
		ClockView clock = view.clock();
		if (ticking(view)) {
			shownHourSeat = -1;
			shownMinuteSeat = -1;
			return;
		}
		if (view.nominator() >= 0 && view.nominator() != shownHourSeat) {
			int index = indexOf(view, view.nominator());
			if (index >= 0) {
				shortYaw = swing(HOUR, HOUR_HEIGHT, shortYaw, circle.yawToSeat(index, count));
				shownHourSeat = view.nominator();
			}
		}
		int target = clock != null ? clock.toSeat() : view.nominee();
		if (target < 0 || target == shownMinuteSeat) {
			return;
		}
		int index = indexOf(view, target);
		if (index < 0) {
			return;
		}
		if (clock != null && clock.countdown() == 0) {
			// Counting: on to the next player, in the time the settings give it.
			longYaw = circle.yawToSeat(index, count);
			point(HAND, HAND_HEIGHT, longYaw, Math.min(MAX_TELEPORT_TICKS, clock.moveTicks()), 0, false);
		} else {
			longYaw = swing(HAND, HAND_HEIGHT, longYaw, circle.yawToSeat(index, count));
		}
		shownMinuteSeat = target;
	}

	/** The circle has ticked, for the {@code tick}th time: while nobody is nominated, each hand steps on once a second. */
	void tick(View view, long tick) {
		if (ticking(view) && tick % TICK_EVERY == 0) {
			longYaw = (longYaw + LONG_TICK) % 360;
			shortYaw = (shortYaw + SHORT_TICK) % 360;
			point(HAND, HAND_HEIGHT, longYaw, TICK_MOVE, 0, true);
			point(HOUR, HOUR_HEIGHT, shortYaw, TICK_MOVE, 0, true);
		}
	}

	/**
	 * Puts the voting clock and the text over it out of sight for a show ({@code shown} false), or back in sight when a
	 * show is over. Hidden, it stays where it is and still turns; it just isn't drawn, so nothing pokes through the
	 * guillotine or lies on what the anvil leaves. Shows that overlap are watched as one: it is back when the last of them
	 * is over.
	 */
	void inSight(boolean shown) {
		hiddenBy += shown ? -1 : 1;
		if (shown && hiddenBy > 0) {
			return;
		}
		viewRange(shown);
	}

	/** The clock and the text over it have been laid: whatever hides the clock, it goes out of sight at once. */
	void laid() {
		if (hiddenBy > 0 || handsAway) {
			viewRange(hiddenBy == 0);
		}
	}

	/** Players point at each other, or don't any more: the clock's own hands, and its hub, are out of the way meanwhile. */
	void handsAway(boolean away) {
		if (handsAway != away) {
			handsAway = away;
			viewRange(hiddenBy == 0);
		}
	}

	/** Every show still playing is cut (the game is closed, or its ending taken back): none of them hides the clock any more. */
	void showsCut() {
		hiddenBy = 0;
	}

	/** Puts every part of the clock, and the text over it, in sight ({@code shown}) or out of it. */
	private void viewRange(boolean shown) {
		for (String part : PARTS) {
			boolean inSight = shown && (!handsAway || part.equals(CircleStage.CENTRE));
			run.accept("execute as @e[tag=" + part + "] run data merge entity @s {view_range:" + (inSight ? "1f" : "0f") + "}");
		}
	}

	/** Nobody is nominated and no votes are being counted: the clock just ticks. */
	private static boolean ticking(View view) {
		return view.nominator() < 0 && view.nominee() < 0 && view.clock() == null;
	}

	/**
	 * Sends a hand round <em>clockwise</em> from where it points to {@code to}, however far that is. A display
	 * turns the short way round, so a long swing is made in steps of at most a third of a turn, one after another.
	 *
	 * @return where the hand points afterwards
	 */
	private double swing(String hand, double height, double from, double to) {
		double turn = ((to - from) % 360 + 360) % 360;
		if (turn < 0.5) {
			return to;
		}
		int steps = (int) Math.ceil(turn / SWING_STEP);
		int each = (int) Math.round(Math.max(SWING_TICKS, turn / 360 * FULL_TURN_TICKS) / steps);
		for (int i = 1; i <= steps; i++) {
			point(hand, height, from + turn * i / steps, each, (i - 1) * each, true);
		}
		return to;
	}

	/**
	 * Turns a hand to point along a yaw, smoothly over {@code ticks}, starting in {@code delay} ticks. With
	 * {@code early}, a change in how long a turn takes is told to the hand a tick before the turn itself: a player's
	 * game only uses it for moves it hears of afterwards. (The count keeps one speed, and its timing, without that.)
	 */
	private void point(String hand, double height, double yaw, int ticks, int delay, boolean early) {
		Settings.Circle c = circle.settings().circle();
		String turn = circle.in() + "tp @e[tag=" + hand + ",limit=1] " + num(c.x()) + " " + num(c.y() + height) + " " + num(c.z()) + " "
			+ num(((yaw % 360) + 360) % 360) + " 0";
		if (handTicks.getOrDefault(hand, -1) != ticks) {
			handTicks.put(hand, ticks);
			String set = "data merge entity @e[tag=" + hand + ",limit=1] {teleport_duration:" + ticks + "}";
			run.accept(set);
			delay += early ? 1 : 0;
		}
		if (delay == 0) {
			run.accept(turn);
		} else {
			circle.schedule(delay, List.of(turn));
		}
	}

	private static int indexOf(View view, int seatId) {
		for (int i = 0; i < view.seats().size(); i++) {
			if (view.seats().get(i).seatId() == seatId) {
				return i;
			}
		}
		return -1;
	}

	/** The clock made of blocks: a gold long hand, a grey short hand and a netherite hub, which every player sees. */
	private void blockClock(double handLength, double hourLength) {
		Settings.Circle c = circle.settings().circle();
		run.accept(circle.in() + goldHand(false, num(c.x()) + " " + num(c.y() + HAND_HEIGHT) + " " + num(c.z()), 180, handLength, handLength, TAG, HAND));
		run.accept(circle.in() + "summon minecraft:block_display " + num(c.x()) + " " + num(c.y() + HOUR_HEIGHT) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"" + HOUR + "\"],Rotation:[180f,0f],block_state:\"minecraft:iron_block\","
			+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[" + num(-hourLength * 0.015) + "f,0f,0f],"
			+ "scale:[" + num(hourLength * 0.03) + "f,0.06f," + num(hourLength) + "f]}}");
		run.accept(circle.in() + "summon minecraft:block_display " + num(c.x()) + " " + num(c.y()) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"" + HUB + "\"],block_state:\"minecraft:netherite_block\","
			+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[" + num(-handLength * HUB_SIZE * 0.2) + "f,0f,"
			+ num(-handLength * HUB_SIZE * 0.2) + "f],scale:[" + num(handLength * HUB_SIZE * 0.4) + "f,0.16f," + num(handLength * HUB_SIZE * 0.4) + "f]}}");
	}

	/**
	 * The clock drawn by the mod: pixel-art gold hands and a netherite hub (item pictures in the mod's assets), shown as
	 * flat item pictures lying on the floor. Players need the client mod (or the animation pack) to see them.
	 */
	private void drawnClock(double handLength, double hourLength) {
		Settings.Circle c = circle.settings().circle();
		run.accept(circle.in() + goldHand(true, num(c.x()) + " " + num(c.y() + HAND_HEIGHT) + " " + num(c.z()), 180, handLength, handLength, TAG, HAND));
		run.accept(circle.in() + "summon minecraft:item_display " + num(c.x()) + " " + num(c.y() + HOUR_HEIGHT) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"" + HOUR + "\"],Rotation:[180f,0f]," + clockItem("clock_hand_short")
			+ ",transformation:{left_rotation:" + LIE_ALONG + ",right_rotation:[0f,0f,0f,1f],translation:[0f,0f," + num(hourLength / 2) + "f],"
			+ "scale:[" + num(hourLength) + "f," + num(hourLength) + "f,1f]}}");
		run.accept(circle.in() + "summon minecraft:item_display " + num(c.x()) + " " + num(c.y() + 0.12) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"" + HUB + "\"]," + clockItem("clock_hub")
			+ ",transformation:{left_rotation:" + LIE_FLAT + ",right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],"
			+ "scale:[" + num(handLength * HUB_SIZE) + "f," + num(handLength * HUB_SIZE) + "f,2f]}}");
	}

	/**
	 * What summons a gold hand of the clock lying on the floor: it turns about {@code at} and points along {@code yaw}, its
	 * tip {@code reach} blocks away. It is {@code length} blocks long, and broad to match; drawn by the mod, or made of a
	 * block.
	 */
	static String goldHand(boolean drawn, String at, double yaw, double reach, double length, String... tags) {
		String begins = at + " {Tags:[\"" + String.join("\",\"", tags) + "\"],Rotation:[" + num(yaw) + "f,0f],";
		return drawn
			? "summon minecraft:item_display " + begins + clockItem("clock_hand_long") + ",transformation:{left_rotation:" + LIE_ALONG
				+ ",right_rotation:[0f,0f,0f,1f],translation:[0f,0f," + num(reach - length / 2) + "f],scale:[" + num(length) + "f," + num(length) + "f,1f]}}"
			: "summon minecraft:block_display " + begins + "block_state:\"minecraft:gold_block\",transformation:{left_rotation:[0f,0f,0f,1f],"
				+ "right_rotation:[0f,0f,0f,1f],translation:[" + num(-length * 0.015) + "f,0f," + num(reach - length) + "f],scale:["
				+ num(length * 0.03) + "f,0.06f," + num(length) + "f]}}";
	}

	/** An item display's item, shown with one of the mod's item models. */
	static String clockItem(String model) {
		return "item:{id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"clocktower:" + model + "\"}}";
	}
}
