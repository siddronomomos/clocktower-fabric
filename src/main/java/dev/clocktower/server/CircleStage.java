package dev.clocktower.server;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The circle in the world, built from vanilla entities with commands:
 * <ul>
 *   <li>a cushion per seat, which the player sits on: Minecraft's own cushion (grey when dead, glowing red when
 *       marked for execution),</li>
 *   <li>a label above each seat (☠ dead, with a vote token once their ghost vote is spent; ⚖ marked for execution;
 *       ✋ hand raised),</li>
 *   <li>a big number over each voter's head once the clock has counted them (1, 2, 3 ...),</li>
 *   <li>a clock in the middle. While nobody is nominated it ticks like any clock. A nomination sends its hands
 *       round clockwise: the short one to the nominator, the long one to the nominee; then the long hand goes
 *       round while votes are counted,</li>
 *   <li>a text in the middle.</li>
 * </ul>
 * Seats go clockwise (seen from above) starting north of the centre, the same
 * order as the grimoire screen. Every entity is tagged {@code clocktower}.
 *
 * <p>This class only produces commands; the Minecraft side runs them. Entity data follows
 * Minecraft 26.3: a block is written as its id ({@code block_state:"minecraft:red_wool"}) or as
 * {@code {id:"...",properties:{...}}}. {@code gradlew runWorldCheck} runs every command in a real world.
 */
public final class CircleStage implements Stage {
	static final String TAG = "clocktower";
	/**
	 * How high a cushion lies over the floor: on the seat of its chair, so whoever sits on it sits at a chair's height
	 * and not on the ground. (A cushion is a quarter of a block deep. Minecraft drops a cushion with no block under it;
	 * the mod's mixin keeps the circle's up, on chairs that are drawn, not built.)
	 */
	static final double SEAT_HEIGHT = 0.28;
	/** How high a cushion's top is over the floor: where a player or a stand-in is put before they sit down on it. */
	static final double CUSHION_HEIGHT = SEAT_HEIGHT + 0.25;
	/** The tag of the circle's cushions; the mod keeps these on their chairs (see the seat cushion mixin). */
	public static final String SEAT_TAG = "ct_seat";
	/** The team a marked cushion is in, which makes its glow red. */
	private static final String MARKED_TEAM = "ct_marked";
	/** The hands lie on the floor like a clock face, so the centre stays free for executions. */
	private static final double HAND_HEIGHT = 0.02;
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
	static final double SHORT_HAND = 0.9;
	/** The hub is this much of the long hand across. */
	private static final double HUB = 0.2;
	/** The count above a voter's head: just over a seated player's head and the top of their chair, below the label. */
	private static final double COUNT_HEIGHT = 2.38;
	/** Just above the count, so everyone in the circle can read it without looking up far. */
	private static final double LABEL_HEIGHT = 2.78;
	private static final int MAX_TELEPORT_TICKS = 59;
	/** The resource pack recognises the executioner by how its name starts ("Executioner.axe.dies" ...). */
	static final String EXECUTIONER_NAME = "Executioner";

	private final Consumer<String> commands;
	private Settings settings;
	private boolean built;
	private List<Integer> builtSeats = List.of();
	private final Map<Integer, SeatView> shown = new HashMap<>();
	/** The seats the clock's hands point at (-1: nobody; the hands tick). */
	private int shownHourSeat = -1;
	private int shownMinuteSeat = -1;
	/** Which way each hand points (a yaw: 180 is north, and it grows clockwise), and how long its moves take. */
	private double longYaw = 180;
	private double shortYaw = 180;
	private final Map<String, Integer> handTicks = new HashMap<>();
	private final Map<Integer, Integer> shownNumbers = new HashMap<>();
	private String shownCentre = "";
	private View lastView;
	private long now;
	private final TreeMap<Long, List<Cue>> scheduled = new TreeMap<>();
	private final Map<Integer, SeatView> pendingSeats = new HashMap<>();
	/** How many shows about each seat's player are still running. */
	private final Map<Integer, Integer> pendingShows = new HashMap<>();
	/** Whether everyone was last sent home (not seated): a show that ends then sends its player home after them. */
	private boolean atHome;

	public CircleStage(Settings settings, Consumer<String> commands) {
		this.settings = Objects.requireNonNull(settings);
		this.commands = Objects.requireNonNull(commands);
	}

	// ------------------------------------------------------------ geometry

	/** Where a seat is: {x, z} for the seat at {@code index} of {@code count}. */
	double[] seatPosition(int index, int count) {
		Settings.Circle c = settings.circle();
		double angle = angle(index, count);
		double r = c.radiusFor(count);
		return new double[] {c.x() + r * Math.sin(angle), c.z() - r * Math.cos(angle)};
	}

	/** Clockwise from north, in radians. */
	static double angle(int index, int count) {
		return 2 * Math.PI * index / count;
	}

	/**
	 * Where seat {@code index} of {@code count} is: {x, y, z} of the floor its cushion stands on.
	 * A seat with its own place ("seats" in the world's file) is there; the others are on the circle.
	 */
	double[] seatPlace(int index, int count) {
		Settings.Circle c = settings.circle();
		Settings.Pos own = c.seat(index);
		if (own != null) {
			return new double[] {own.x(), own.y(), own.z()};
		}
		double[] p = seatPosition(index, count);
		return new double[] {p[0], c.y(), p[1]};
	}

	/** The yaw that faces from the centre towards a seat, wherever it is. */
	float yawToSeat(int index, int count) {
		double[] p = seatPlace(index, count);
		return yawToward(p[0] - settings.circle().x(), p[2] - settings.circle().z());
	}

	/** The yaw that faces along (dx, dz), from 0 to 360 (Minecraft: 0 = south, 90 = west, 180 = north). */
	static float yawToward(double dx, double dz) {
		if (Math.abs(dx) < 1e-9 && Math.abs(dz) < 1e-9) {
			return 180;
		}
		double yaw = Math.toDegrees(Math.atan2(-dx, dz));
		return (float) (((yaw % 360) + 360) % 360);
	}

	/** The yaw that faces from the centre towards a seat on the circle (Minecraft: 0 = south, 180 = north). */
	static float yawTowards(int index, int count) {
		return (float) ((180 + Math.toDegrees(angle(index, count))) % 360);
	}

	/** How high a chair's arms are, and its back posts (their brass knobs sit on top). */
	private static final double ARM_HEIGHT = 0.95;
	private static final double BACK_HEIGHT = 1.98;
	/** How far behind the middle of the seat the back stands (its posts), and how far to each side the posts are. */
	private static final double BACK_AT = -0.575;
	private static final double SIDE_AT = 0.575;

	/**
	 * The parts of a seat's chair: block, then how wide, how high and how deep it is, where its middle is (to one side,
	 * and in front: the back is behind, so negative), and how high its underside is. A high-backed wooden armchair the
	 * size a player sits in: the cushion (a block across) lies on its seat, between its arms, at a chair's height; the
	 * back stands over a seated player's head, with a padded panel to lean on (see {@link #PAD}).
	 */
	private static final Object[][] CHAIR = {
		// Four legs: the back two go on up as the posts of the back, the front two up to the arms.
		{"minecraft:dark_oak_planks", 0.12, BACK_HEIGHT, 0.12, -SIDE_AT, BACK_AT, 0.0},
		{"minecraft:dark_oak_planks", 0.12, BACK_HEIGHT, 0.12, SIDE_AT, BACK_AT, 0.0},
		{"minecraft:dark_oak_planks", 0.11, ARM_HEIGHT, 0.11, -0.57, 0.47, 0.0},
		{"minecraft:dark_oak_planks", 0.11, ARM_HEIGHT, 0.11, 0.57, 0.47, 0.0},
		// The seat the cushion lies on (its edge shows round the cushion), and a rail under its front edge.
		{"minecraft:spruce_planks", 1.06, 0.08, 1.04, 0.0, 0.0, SEAT_HEIGHT - 0.08},
		{"minecraft:dark_oak_planks", 1.03, 0.10, 0.06, 0.0, 0.5, SEAT_HEIGHT - 0.18},
		// The sides, closed from the seat up to the arms, and an arm along the top of each.
		{"minecraft:spruce_planks", 0.06, ARM_HEIGHT - 0.07 - (SEAT_HEIGHT - 0.08), 0.98, -0.57, -0.03, SEAT_HEIGHT - 0.08},
		{"minecraft:spruce_planks", 0.06, ARM_HEIGHT - 0.07 - (SEAT_HEIGHT - 0.08), 0.98, 0.57, -0.03, SEAT_HEIGHT - 0.08},
		{"minecraft:dark_oak_planks", 0.17, 0.07, 1.16, -0.57, -0.02, ARM_HEIGHT - 0.07},
		{"minecraft:dark_oak_planks", 0.17, 0.07, 1.16, 0.57, -0.02, ARM_HEIGHT - 0.07},
		// The back: a panel between the posts from the seat up, a rail along its top with a raised middle, and a brass
		// knob on each post.
		{"minecraft:spruce_planks", 1.03, 1.80 - SEAT_HEIGHT, 0.07, 0.0, BACK_AT, SEAT_HEIGHT},
		{"minecraft:dark_oak_planks", 1.30, 0.14, 0.15, 0.0, BACK_AT, 1.80},
		{"minecraft:dark_oak_planks", 0.62, 0.10, 0.13, 0.0, BACK_AT, 1.94},
		{"minecraft:gold_block", 0.12, 0.12, 0.12, -SIDE_AT, BACK_AT, BACK_HEIGHT},
		{"minecraft:gold_block", 0.12, 0.12, 0.12, SIDE_AT, BACK_AT, BACK_HEIGHT},
	};
	/**
	 * The padded panel on the back that the seated player leans on: wool the colour of the cushion (grey when they are
	 * dead, glowing red with it when they are marked). Same layout as a part of {@link #CHAIR}, without the block.
	 */
	private static final double[] PAD = {0.86, 1.0, 0.06, 0.0, -0.505, 0.62};
	/** How many entities a chair is, with its pad (the world check counts them). */
	public static final int CHAIR_PARTS = CHAIR.length + 1;

	/**
	 * Builds the chair round a cushion: block displays, which nobody can bump into, sit on or break. They are turned
	 * the way the seat faces, so the back is always on the far side from the centre (the mod draws the cushion turned
	 * the same way: Minecraft would square it to north, south, east or west).
	 */
	private void chair(String tags, double x, double floor, double z, double yaw, SeatView seat) {
		for (Object[] part : CHAIR) {
			run(in() + "summon minecraft:block_display " + num(x) + " " + num(floor) + " " + num(z) + " {" + tags + "\"ct_chair\"],"
				+ "Rotation:[" + num(yaw) + "f,0f],block_state:\"" + part[0] + "\"," + chairPart((double) part[1], (double) part[2],
				(double) part[3], (double) part[4], (double) part[5], (double) part[6]) + "}");
		}
		run(in() + "summon minecraft:block_display " + num(x) + " " + num(floor) + " " + num(z) + " {" + tags + "\"ct_chair\",\"ct_pad\"],"
			+ "Rotation:[" + num(yaw) + "f,0f]," + padData(seat).substring(1, padData(seat).length() - 1) + ","
			+ chairPart(PAD[0], PAD[1], PAD[2], PAD[3], PAD[4], PAD[5]) + "}");
	}

	/** A part's shape: a block display's own corner is its origin, so the part is moved to have its middle where it goes. */
	private static String chairPart(double w, double h, double d, double side, double front, double bottom) {
		return "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],"
			+ "translation:[" + num(side - w / 2) + "f," + num(bottom) + "f," + num(front - d / 2) + "f],"
			+ "scale:[" + num(w) + "f," + num(h) + "f," + num(d) + "f]}";
	}

	// ----------------------------------------------------------------- view

	@Override
	public void show(View view) {
		draw(view);
		// What a scene handed over a moment ago does with the view, now that the seats look as the town sees them.
		List<Runnable> due = List.copyOf(withTheView);
		withTheView.clear();
		due.forEach(Runnable::run);
	}

	/** Draws the circle as the town sees it, wherever that changed. */
	private void draw(View view) {
		lastView = view;
		if (!settings.circle().placed()) {
			return;
		}
		List<Integer> ids = view.seats().stream().map(SeatView::seatId).toList();
		if (!built || !ids.equals(builtSeats)) {
			boolean again = built;
			if (again) {
				// Laid again with a seat more, or fewer: whoever is sitting now is noted, to sit down again in the new one.
				run("tag @a remove " + RESEAT);
				run("execute as @e[type=minecraft:cushion,tag=" + SEAT_TAG + "] on passengers run tag @s add " + RESEAT);
			}
			build(view);
			// The circle was built again while a show is being watched: the stand-ins sit down again.
			List.copyOf(watching.keySet()).forEach(this::putStandIn);
			if (again) {
				sitDownAgain(view);
			}
		}
		int count = view.seats().size();
		for (int i = 0; i < count; i++) {
			SeatView seat = view.seats().get(i);
			if (shownNumbers.getOrDefault(seat.seatId(), 0) != seat.voteNumber()) {
				run(entity("ct_count", seat.seatId()) + " {text:" + countText(seat) + "}");
				shownNumbers.put(seat.seatId(), seat.voteNumber());
			}
			if (lookHeld.containsKey(seat.seatId())) {
				// A show about this seat hasn't reached the moment that changes it: it stays as it is until then.
				continue;
			}
			SeatView before = shown.get(seat.seatId());
			if (before != null && before.player() != null && !before.player().equals(seat.player())) {
				// The seat has changed hands (a substitute), or was given up: whoever sat in it gets up. (A cushion
				// takes whoever is put on it, so the two of them would be sitting in each other.)
				run("execute as " + before.player() + " on vehicle if entity @s[tag=" + SEAT_TAG + ",tag=ct_s" + seat.seatId()
					+ "] run ride " + before.player() + " dismount");
			}
			if (before != null && before.alive() != seat.alive()) {
				lookBefore.put(seat.seatId(), before);
				lookChanged.put(seat.seatId(), now);
			}
			drawLook(before, seat);
		}
		String centre = centreText(view);
		if (!centre.equals(shownCentre)) {
			run("data merge entity @e[type=minecraft:text_display,tag=ct_centre,limit=1] {text:" + centre + "}");
			shownCentre = centre;
		}
		moveHands(view);
		}

	/** The tag on players who were sitting when the circle was laid again. */
	private static final String RESEAT = "ct_reseat";

	/**
	 * The circle has just been laid again, and every seat has moved: the players who were sitting when it was (tagged
	 * {@link #RESEAT}) are sat in their seats again. Whoever was up and about stays where they are.
	 */
	private void sitDownAgain(View view) {
		int count = view.seats().size();
		for (int i = 0; i < count; i++) {
			SeatView seat = view.seats().get(i);
			if (seat.player() == null || pendingSeats.containsKey(seat.seatId())) {
				continue;
			}
			double[] place = seatPlace(i, count);
			String sat = "execute as " + seat.player() + " if entity @s[tag=" + RESEAT + "] ";
			run(sat + "in " + settings.circle().dimension() + " run tp @s " + num(place[0]) + " " + num(place[1] + CUSHION_HEIGHT) + " "
				+ num(place[2]) + " " + num(facingCentre(i, count)) + " 0");
			run(sat + "run ride @s mount @e[type=minecraft:cushion,tag=" + SEAT_TAG + ",tag=ct_s" + seat.seatId() + ",limit=1]");
		}
		run("tag @a remove " + RESEAT);
	}

	/** Draws what has changed of a seat's look (its cushion, the pad on its chair, its label) since {@code before}. */
	private void drawLook(SeatView before, SeatView seat) {
		if (before == null || before.alive() != seat.alive() || before.marked() != seat.marked()) {
			run(entity("ct_cushion", seat.seatId()) + " " + cushionData(seat));
			run(entity("ct_pad", seat.seatId()) + " " + padData(seat));
			if (before != null && before.marked() != seat.marked()) {
				run("team " + (seat.marked() ? "join " + MARKED_TEAM : "leave") + " @e[tag=ct_cushion,tag=ct_s" + seat.seatId() + "]");
				run("team " + (seat.marked() ? "join " + MARKED_TEAM : "leave") + " @e[tag=ct_pad,tag=ct_s" + seat.seatId() + "]");
			}
		}
		if (before == null || !label(before).equals(label(seat))) {
			run(entity("ct_label", seat.seatId()) + " {text:" + label(seat) + "}");
		}
		shown.put(seat.seatId(), seat);
	}

	/** How each seat looked before its player last died or came back to life, and when that was (by this stage's ticks). */
	private final Map<Integer, SeatView> lookBefore = new HashMap<>();
	private final Map<Integer, Long> lookChanged = new HashMap<>();
	/** The seats that keep their look until a show about them reaches the moment that changes it (and how many shows). */
	private final Map<Integer, Integer> lookHeld = new HashMap<>();

	/**
	 * A show about this seat's player is beginning, and they die in it, or come back to life: the seat keeps the look it
	 * had (its cushion's colour, the pad on its chair, its label) for {@code ticks} more, until the show gets there. So
	 * nobody reads the end of an execution off a cushion that has turned grey before the blow falls.
	 */
	void holdLook(int seatId, int ticks) {
		if (ticks <= 0 || !built || !shown.containsKey(seatId)) {
			return;
		}
		SeatView is = shown.get(seatId);
		SeatView was = lookBefore.get(seatId);
		if (was != null && was.alive() != is.alive() && lookChanged.getOrDefault(seatId, Long.MIN_VALUE) == now) {
			// It changed a moment ago, in this same tick: drawn again as it was, before anyone has seen it.
			drawLook(is, was);
		}
		lookHeld.merge(seatId, 1, Integer::sum);
		cue(ticks, new Cue.LookChanges(seatId));
	}

	/** The show has reached the moment that changes this seat: it takes the look it has now. */
	private void lookChanges(int seatId) {
		if (lookHeld.merge(seatId, -1, Integer::sum) <= 0) {
			lookHeld.remove(seatId);
			if (lastView != null && built) {
				draw(lastView);
			}
		}
	}

	/**
	 * The clock has two hands. While nobody is nominated they tick (see {@link #tick}). When someone is nominated,
	 * the short hand swings clockwise to the nominator and the long hand to the nominee. While the votes are
	 * counted, the long hand goes round from player to player, stopping at each.
	 */
	private void moveHands(View view) {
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
				shortYaw = swing("ct_hour", HOUR_HEIGHT, shortYaw, yawToSeat(index, count));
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
			longYaw = yawToSeat(index, count);
			point("ct_hand", HAND_HEIGHT, longYaw, Math.min(MAX_TELEPORT_TICKS, clock.moveTicks()), 0, false);
		} else {
			longYaw = swing("ct_hand", HAND_HEIGHT, longYaw, yawToSeat(index, count));
		}
		shownMinuteSeat = target;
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
		int each = Math.max(2, (int) Math.round(Math.max(SWING_TICKS, turn / 360 * FULL_TURN_TICKS) / steps));
		for (int i = 1; i <= steps; i++) {
			point(hand, height, from + turn * i / steps, each, (i - 1) * each, true);
		}
		return to;
	}

	/**
	 * Turns a hand to point along a yaw, smoothly over {@code ticks}, starting {@code delay} ticks from now. With
	 * {@code early}, a change in how long a turn takes is told to the hand a tick before the turn itself: a player's
	 * game only uses it for moves it hears of afterwards. (The count keeps one speed, and its timing, without that.)
	 */
	private void point(String hand, double height, double yaw, int ticks, int delay, boolean early) {
		Settings.Circle c = settings.circle();
		String turn = in() + "tp @e[tag=" + hand + ",limit=1] " + num(c.x()) + " " + num(c.y() + height) + " " + num(c.z()) + " "
			+ num(((yaw % 360) + 360) % 360) + " 0";
		if (handTicks.getOrDefault(hand, -1) != ticks) {
			handTicks.put(hand, ticks);
			String set = "data merge entity @e[tag=" + hand + ",limit=1] {teleport_duration:" + ticks + "}";
			if (delay == 0) {
				run(set);
			} else {
				schedule(delay, List.of(set));
			}
			delay += early ? 1 : 0;
		}
		if (delay == 0) {
			run(turn);
		} else {
			schedule(delay, List.of(turn));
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

	/** Removes everything and summons the circle for these seats. */
	private void build(View view) {
		removeAll();
		Settings.Circle c = settings.circle();
		int count = view.seats().size();
		// A marked cushion glows red: a cushion's glow takes the colour of its team.
		run("team add " + MARKED_TEAM);
		run("team modify " + MARKED_TEAM + " color red");
		for (int i = 0; i < count; i++) {
			SeatView seat = view.seats().get(i);
			double[] place = seatPlace(i, count);
			double[] p = {place[0], place[2]};
			double floor = place[1];
			String tags = "Tags:[\"" + TAG + "\",\"ct_s" + seat.seatId() + "\",";
			// The cushion is the seat: Minecraft's own, which a player sits on, lying on the seat of its chair. Nobody can
			// break it or carry it off. (It is told where it is and which block that is in its own data too: Minecraft
			// checks the one against the other as it reads them, before the command has put it in place, and logs an error
			// for each cushion otherwise.)
			double seatY = floor + SEAT_HEIGHT;
			run(in() + "summon minecraft:cushion " + num(p[0]) + " " + num(seatY) + " " + num(p[1]) + " {" + tags + "\"ct_cushion\",\"" + SEAT_TAG + "\"],"
				+ "Pos:[" + num(p[0]) + "d," + num(seatY) + "d," + num(p[1]) + "d],"
				+ "block_pos:[I;" + (int) Math.floor(p[0]) + "," + (int) Math.floor(seatY) + "," + (int) Math.floor(p[1]) + "],"
				+ "Invulnerable:1b,Rotation:[" + num(facingCentre(i, count)) + "f,0f]," + cushionData(seat).substring(1));
			chair(tags, p[0], floor, p[1], facingCentre(i, count), seat);
			if (seat.marked()) {
				run("team join " + MARKED_TEAM + " @e[tag=ct_cushion,tag=ct_s" + seat.seatId() + "]");
				run("team join " + MARKED_TEAM + " @e[tag=ct_pad,tag=ct_s" + seat.seatId() + "]");
			}
			run(in() + "summon minecraft:text_display " + num(p[0]) + " " + num(floor + LABEL_HEIGHT) + " " + num(p[1])
				+ " {" + tags + "\"ct_label\"],billboard:\"center\",background:0,shadow:1b,text:" + label(seat) + "}");
			run(in() + "summon minecraft:text_display " + num(p[0]) + " " + num(floor + COUNT_HEIGHT) + " " + num(p[1])
				+ " {" + tags + "\"ct_count\"],billboard:\"center\",background:0,shadow:1b,"
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[2f,2f,2f]},"
				+ "text:" + countText(seat) + "}");
			shownNumbers.put(seat.seatId(), seat.voteNumber());
			shown.put(seat.seatId(), seat);
		}
		// The long hand reaches almost to the nearest cushion; the short one is nearly as long. Everything about the
		// clock is in proportion to that length: how broad the hands are, and how big the hub.
		double nearest = Double.MAX_VALUE;
		for (int i = 0; i < count; i++) {
			double[] place = seatPlace(i, count);
			nearest = Math.min(nearest, Math.hypot(place[0] - c.x(), place[2] - c.z()));
		}
		double handLength = Math.max(1.0, (count == 0 ? c.radiusFor(count) : nearest) - 1.0);
		double hourLength = handLength * SHORT_HAND;
		if (settings.drawnClock()) {
			drawnClock(handLength, hourLength);
		} else {
			blockClock(handLength, hourLength);
		}
		shownCentre = centreText(view);
		run(in() + "summon minecraft:text_display " + num(c.x()) + " " + num(c.y() + 2.4) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_centre\"],billboard:\"center\",text:" + shownCentre + "}");
		shownHourSeat = -1;
		shownMinuteSeat = -1;
		longYaw = 180;
		shortYaw = 180;
		handTicks.clear();
		built = true;
		builtSeats = view.seats().stream().map(SeatView::seatId).toList();
	}

	/** The yaw that looks from a seat at the centre: the way its cushion, its player and their stand-in face. */
	private float facingCentre(int index, int count) {
		return (yawToSeat(index, count) + 180) % 360;
	}

	/** The clock made of blocks: a gold long hand, a grey short hand and a netherite hub, which every player sees. */
	private void blockClock(double handLength, double hourLength) {
		Settings.Circle c = settings.circle();
		run(in() + "summon minecraft:block_display " + num(c.x()) + " " + num(c.y() + HAND_HEIGHT) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hand\"],Rotation:[180f,0f],block_state:\"minecraft:gold_block\","
			+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[" + num(-handLength * 0.015) + "f,0f,0f],"
			+ "scale:[" + num(handLength * 0.03) + "f,0.06f," + num(handLength) + "f]}}");
		run(in() + "summon minecraft:block_display " + num(c.x()) + " " + num(c.y() + HOUR_HEIGHT) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hour\"],Rotation:[180f,0f],block_state:\"minecraft:iron_block\","
			+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[" + num(-hourLength * 0.015) + "f,0f,0f],"
			+ "scale:[" + num(hourLength * 0.03) + "f,0.06f," + num(hourLength) + "f]}}");
		run(in() + "summon minecraft:block_display " + num(c.x()) + " " + num(c.y()) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hub\"],block_state:\"minecraft:netherite_block\","
			+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[" + num(-handLength * HUB * 0.2) + "f,0f,"
			+ num(-handLength * HUB * 0.2) + "f],scale:[" + num(handLength * HUB * 0.4) + "f,0.16f," + num(handLength * HUB * 0.4) + "f]}}");
	}

	/**
	 * Turns a flat item picture (its length along the texture's x, its face towards +z) so it lies on the floor
	 * pointing the way the entity faces (+z). Item displays are drawn turned half way round, which this undoes.
	 */
	private static final String LIE_ALONG = "[0.5f,0.5f,-0.5f,0.5f]";
	/** Lays a flat item picture on the floor, face up. */
	private static final String LIE_FLAT = "[-0.70710677f,0f,0f,0.70710677f]";

	/**
	 * The clock drawn by the mod: pixel-art gold hands and a netherite hub (item pictures in the mod's assets), shown as
	 * flat item pictures lying on the floor. Players need the client mod (or the animation pack) to see them.
	 */
	private void drawnClock(double handLength, double hourLength) {
		Settings.Circle c = settings.circle();
		run(in() + "summon minecraft:item_display " + num(c.x()) + " " + num(c.y() + HAND_HEIGHT) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hand\"],Rotation:[180f,0f]," + clockItem("clock_hand_long")
			+ ",transformation:{left_rotation:" + LIE_ALONG + ",right_rotation:[0f,0f,0f,1f],translation:[0f,0f," + num(handLength / 2) + "f],"
			+ "scale:[" + num(handLength) + "f," + num(handLength) + "f,1f]}}");
		run(in() + "summon minecraft:item_display " + num(c.x()) + " " + num(c.y() + HOUR_HEIGHT) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hour\"],Rotation:[180f,0f]," + clockItem("clock_hand_short")
			+ ",transformation:{left_rotation:" + LIE_ALONG + ",right_rotation:[0f,0f,0f,1f],translation:[0f,0f," + num(hourLength / 2) + "f],"
			+ "scale:[" + num(hourLength) + "f," + num(hourLength) + "f,1f]}}");
		run(in() + "summon minecraft:item_display " + num(c.x()) + " " + num(c.y() + 0.12) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hub\"]," + clockItem("clock_hub")
			+ ",transformation:{left_rotation:" + LIE_FLAT + ",right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],"
			+ "scale:[" + num(handLength * HUB) + "f," + num(handLength * HUB) + "f,2f]}}");
	}

	/** An item display's item, shown with one of the mod's item models. */
	private static String clockItem(String model) {
		return "item:{id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"clocktower:" + model + "\"}}";
	}

	private void removeAll() {
		// Body models (stand-ins, the shows' figures) and crows go without a death scene: they are whisked far overhead,
		// out of the circle's tag, and die there a tick later. Killed where they are, each would topple over, red.
		run("kill @e[tag=" + GONE + "]");
		for (String type : new String[] {"minecraft:mannequin", "minecraft:parrot"}) {
			String living = "@e[type=" + type + ",tag=" + TAG + "]";
			run("execute as " + living + " run ride @s dismount");
			run("execute as " + living + " run tag @s add " + GONE);
			run("execute as " + living + " at @s run tp @s ~ ~300 ~");
		}
		run("execute as @e[tag=" + GONE + "] run tag @s remove " + TAG);
		run("kill @e[tag=" + TAG + "]");
		schedule(1, List.of("execute as @e[tag=" + GONE + "] run data merge entity @s {DeathTime:19s}", "kill @e[tag=" + GONE + "]"));
		standIns.clear();
		shown.clear();
		shownNumbers.clear();
		shownHourSeat = -1;
		shownMinuteSeat = -1;
		handTicks.clear();
		shownCentre = "";
		built = false;
		builtSeats = List.of();
	}

	private String cushionData(SeatView seat) {
		Settings.Circle c = settings.circle();
		return "{color:\"" + (seat.alive() ? c.cushion() : c.deadCushion()) + "\",Glowing:" + (seat.marked() ? "1b" : "0b") + "}";
	}

	/** The chair's padded back: wool the colour of its cushion, glowing with it. */
	private String padData(SeatView seat) {
		Settings.Circle c = settings.circle();
		return "{block_state:\"minecraft:" + (seat.alive() ? c.cushion() : c.deadCushion()) + "_wool\",Glowing:" + (seat.marked() ? "1b" : "0b") + "}";
	}

	/** The text above a seat, as an SNBT text component. Shows only public things. */
	static String label(SeatView seat) {
		List<String> parts = new ArrayList<>();
		if (seat.marked()) {
			parts.add(component("⚖ Marked for execution", "red", true));
		}
		if (!seat.alive()) {
			String dead = component("☠ Dead", "gray", false);
			// Once their ghost vote is spent, its token is beside the word: the purple piece that goes on their shroud in
			// the grimoire.
			parts.add(seat.ghostVote() ? dead : dead + ",{text:\" \"}," + Tokens.voteToken().written(null));
		}
		if (seat.handRaised() && !seat.voteCounted()) {
			parts.add(component("✋ Hand raised", "yellow", true));
		}
		if (parts.isEmpty()) {
			return "\"\"";
		}
		return "{text:\"\",extra:[" + String.join(",{text:\"\\n\"},", parts) + "]}";
	}

	/** The big number over a voter's head: the count the clock reached with them, or nothing. */
	static String countText(SeatView seat) {
		return seat.voteCounted() ? component(String.valueOf(seat.voteNumber()), "green", true) : "\"\"";
	}

	private static String component(String text, String color, boolean bold) {
		return "{text:\"" + text + "\",color:\"" + color + "\"" + (bold ? ",bold:1b" : "") + "}";
	}

	private static String centreText(View view) {
		ClockView clock = view.clock();
		if (clock != null) {
			if (clock.countdown() > 0) {
				return component(String.valueOf(clock.countdown()), "gold", true);
			}
			return component(clock.counted() + " vote" + (clock.counted() == 1 ? "" : "s") + " (" + clock.needed() + " needed)", "gold", true);
		}
		return view.centre() == null || view.centre().isEmpty() ? "\"\"" : component(view.centre(), "white", false);
	}

	// --------------------------------------------------------- one-offs

	@Override
	public void seatEveryone(List<SeatView> seats) {
		if (!settings.circle().placed()) {
			return;
		}
		if (lastView == null || !built) {
			draw(new View(seats, null, ""));
		}
		atHome = false;
		for (SeatView seat : seats) {
			// Someone watching a show about themselves stays a spectator: the show seats them when it ends.
			if (seat.player() != null && !pendingSeats.containsKey(seat.seatId())) {
				seat(seat);
			}
		}
	}

	/** A home spot as tp's arguments: where, and (if the spot keeps one) the way to look, level. */
	private static String spot(Settings.Pos home) {
		return num(home.x()) + " " + num(home.y()) + " " + num(home.z()) + (home.yaw() == null ? "" : " " + num(home.yaw()) + " 0");
	}

	/**
	 * Sends players to their homes: each stands up and is teleported to the home of their seat, looking the way the
	 * Storyteller looked when the spot was set. Seats without a home are left where they are.
	 */
	@Override
	public void sendHome(List<SeatView> seats) {
		Settings.Circle c = settings.circle();
		atHome = true;
		for (int i = 0; i < seats.size(); i++) {
			SeatView seat = seats.get(i);
			Settings.Pos home = c.home(i);
			// Someone watching a show about themselves goes home when it ends.
			if (seat.player() == null || home == null || pendingSeats.containsKey(seat.seatId())) {
				continue;
			}
			String player = seat.player().toString();
			run("ride " + player + " dismount");
			run(in() + "tp " + player + " " + spot(home));
		}
	}

	/**
	 * Puts back anyone who stood up. A player counts as seated when they ride their own seat:
	 * the seat tags its passengers, and whoever isn't tagged is sat down again.
	 */
	@Override
	public void keepSeated(List<SeatView> seats) {
		if (!settings.circle().placed() || !built) {
			return;
		}
		for (SeatView seat : seats) {
			int index = builtSeats.indexOf(seat.seatId());
			if (seat.player() == null || index < 0 || pendingSeats.containsKey(seat.seatId())) {
				continue; // offline, not in the circle, or being executed
			}
			double[] place = seatPlace(index, builtSeats.size());
			double[] p = {place[0], place[2]};
			String player = seat.player().toString();
			String seatEntity = "@e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + seat.seatId() + ",limit=1]";
			String standing = "execute as " + player + " unless entity @s[tag=ct_seated] ";
			run("tag " + player + " remove ct_seated");
			run("execute as " + seatEntity + " on passengers run tag @s add ct_seated");
			run(standing + "run ride @s dismount");
			run(standing + "in " + settings.circle().dimension() + " run tp @s " + num(p[0]) + " "
				+ num(place[1] + CUSHION_HEIGHT) + " " + num(p[1]) + " " + num(facingCentre(index, builtSeats.size())) + " 0");
			run(standing + "run ride @s mount " + seatEntity);
		}
	}

	private void seat(SeatView seat) {
		int count = builtSeats.size();
		int index = builtSeats.indexOf(seat.seatId());
		if (index < 0) {
			return;
		}
		double[] place = seatPlace(index, count);
		double[] p = {place[0], place[2]};
		String player = seat.player().toString();
		// Someone who left during a show comes back as a spectator: they get their game mode back before they sit.
		Show.fromSpectator(seat.player()).forEach(this::run);
		// Whoever sits on their own cushion already stays as they are: nobody is made to get up and sit down again
		// (the view would jump, and "press Shift to get up" would be said again).
		String seatEntity = "@e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + seat.seatId() + ",limit=1]";
		String standing = "execute as " + player + " unless entity @s[tag=ct_seated] ";
		run("tag " + player + " remove ct_seated");
		run("execute as " + seatEntity + " on passengers run tag @s add ct_seated");
		run(standing + "run ride @s dismount");
		// They face the centre, as their cushion does (and as their stand-in did, if a show has just ended).
		run(standing + "in " + settings.circle().dimension() + " run tp @s " + num(p[0]) + " " + num(place[1] + CUSHION_HEIGHT) + " "
			+ num(p[1]) + " " + num(facingCentre(index, count)) + " 0");
		run(standing + "run ride @s mount " + seatEntity);
	}

	// ------------------------------------------------------------ shows

	/**
	 * The resource pack recognises the figures of the shows by these names. The reaper, the angel, the shadow and a
	 * soul are drawn with the player model, so their names have a dot in them: no player can be called that. A crow is
	 * a parrot. A soul leaving its body and one coming back act differently; the mod draws both see-through (every name
	 * that begins with {@link #SOUL_NAME}).
	 */
	static final String REAPER_NAME = "ct.reaper";
	static final String ANGEL_NAME = "ct.angel";
	static final String SHADOW_NAME = "ct.shadow";
	static final String SOUL_NAME = "ct.soul";
	static final String SOUL_RETURN_NAME = "ct.soul.return";
	static final String CROW_NAME = "Crow";

	/**
	 * Each {@link Show} is made as it is played: an execution, a death in the night, a revival. Only the end of the game is
	 * kept: it is one show from the moment the game is over until it is closed.
	 */
	private final Ending ending = new Ending(this);
	/** When each revealed token turns over, by this stage's ticks. */
	private final TokenTurns turns = new TokenTurns();
	/**
	 * What the town is told waits until then (by this stage's ticks): the end of the execution being shown. Not once the
	 * stage is cleared ({@link #clear}): the show is cut, and there is no end left to wait for.
	 */
	private long quietUntil;
	/** What the scenes just handed over do with the town's view, once it is drawn (in the same call: see {@link #play}). */
	private final List<Runnable> withTheView = new ArrayList<>();

	@Override
	public void play(Scene scene) {
		switch (scene) {
			case Scene.Executed executed -> withTheView.add(execution(executed));
			case Scene.Revived revived -> withTheView.add(() -> new Revival(this, 0).play(revived.seat()));
			case Scene.Dusk dusk -> {
				// Nobody sits down while everyone is at home: seating even nobody would count the town as back in the
				// circle, and the execution would fetch everyone from their homes to watch it.
				if (!dusk.seated().isEmpty()) {
					withTheView.add(() -> seatEveryone(dusk.seated()));
				}
				if (dusk.executed() != null) {
					withTheView.add(execution(dusk.executed()));
				}
			}
			case Scene.LastNight lastNight -> NightDeath.lastNight(this, lastNight.deaths(), lastNight.revivals(), lastNight.afterAPause());
			case Scene.BackInTheSquare back -> {
				seatEveryone(back.seated());
				if (back.lastNight() != null) {
					play(back.lastNight());
				}
			}
			case Scene.EndingTakenBack takenBack -> {
				// The book, the tokens, the stand-ins: all of it goes with the circle, which is laid again as it was.
				View view = lastView;
				clear();
				if (view != null) {
					draw(view);
				}
				withTheView.add(() -> seatEveryone(takenBack.seated()));
			}
		}
	}

	/** An execution: what the town is told of it waits from now until its end is seen; the show plays with the view. */
	private Runnable execution(Scene.Executed executed) {
		Execution show = Execution.of(this, executed.style());
		quietUntil = Math.max(quietUntil, now + show.outcomeTicks());
		return () -> show.play(executed.seat(), executed.dies());
	}

	@Override
	public boolean chatWaits() {
		return now < quietUntil;
	}

	@Override
	public void revealBegins(List<SeatView> seats, Collection<UUID> audience) {
		ending.revealBegins(seats, audience);
	}

	@Override
	public void gameOver(boolean goodWon, Collection<UUID> audience) {
		ending.gameOver(goodWon, audience);
	}

	@Override
	public void reveal(List<Reveal> reveals) {
		// The tokens are to turn in the grimoires whether or not a show can be played for them.
		turns.reveal(now, reveals);
		ending.reveal(reveals);
	}

	@Override
	public List<Integer> tokensTurned() {
		return turns.turnedBy(now);
	}

	/** Large words in the middle of someone's screen, with a smaller line under them, staying {@code stayTicks} (and a moment to come and go). */
	void title(UUID who, String title, String subtitle, String colour, int stayTicks) {
		String as = "execute as " + who + " run title @s ";
		run(as + "times 10 " + stayTicks + " " + (stayTicks < 70 ? 12 : 20));
		run(as + "subtitle {text:\"" + escape(subtitle) + "\",color:\"white\"}");
		run(as + "title {text:\"" + escape(title) + "\",color:\"" + colour + "\",bold:true}");
	}

	/** Text as a command writes it between double quotes. */
	static String escape(String text) {
		return text == null ? "" : text.replace("\\", "\\\\").replace("\"", "\\\"");
	}

	// ------------------------------------------------- the audience of a show

	/**
	 * How many shows each seat's player is watching, now or soon. While it is any, they are a spectator (free to
	 * fly round and look), and a stand-in with their skin sits in their seat, so the circle never looks empty.
	 */
	private final Map<Integer, Integer> watching = new HashMap<>();
	/** The seats a stand-in sits in at this moment. */
	private final Set<Integer> standIns = new HashSet<>();
	/** The seats a show is about at this moment: the show's own figure of the player is there instead. */
	private final Map<Integer, Integer> subjects = new HashMap<>();
	/** How many shows each seat's player is the subject of, now or soon. */
	private final Map<Integer, Integer> starring = new HashMap<>();
	/** Whether who is in a show has changed since the controller last asked. */
	private boolean audienceChanged;

	@Override
	public boolean inAShow(int seatId) {
		return watching.getOrDefault(seatId, 0) > 0 || starring.getOrDefault(seatId, 0) > 0;
	}

	@Override
	public boolean audienceChanged() {
		boolean changed = audienceChanged;
		audienceChanged = false;
		return changed;
	}

	/**
	 * Everyone watches a show as a spectator: from {@code from} ticks from now until {@code until}, every seat but
	 * the show's own ({@code subject}, or -1) has a stand-in sitting in it, and its player is in spectator mode, put
	 * where the show wants them ({@code place}: the commands that do it, for a seat's player). When the last show they
	 * are watching is over they get their game mode back and sit down again.
	 *
	 * <p>Not while everyone is at home: what happens in the square then is nobody's to see.
	 *
	 * @param until ticks from now, or a negative number for "until the game is closed" (the end of the game)
	 */
	void audience(int from, int until, int subject, Function<SeatView, List<String>> place) {
		if (lastView == null || !built || atHome) {
			return;
		}
		audienceChanged = true;
		for (SeatView seat : lastView.seats()) {
			int id = seat.seatId();
			if (!builtSeats.contains(id)) {
				continue;
			}
			if (id == subject) {
				cue(from, new Cue.SubjectBegins(id));
				if (until >= 0) {
					starring.merge(id, 1, Integer::sum);
					cue(until, new Cue.SubjectEnds(id));
				}
				continue;
			}
			watching.merge(id, 1, Integer::sum);
			cue(from, new Cue.PutStandIn(id));
			if (seat.player() != null) {
				schedule(from, place.apply(seat));
				if (until >= 0) {
					seatAfter(until + 1, seat);
				} else {
					// Until the game is closed: nothing seats them, and closing it gives their game mode back.
					pendingSeats.put(id, seat);
					pendingShows.merge(id, 1, Integer::sum);
				}
			}
			if (until >= 0) {
				cue(until, new Cue.WatchEnds(id));
			}
		}
	}

	/**
	 * From {@code delay} ticks from now the show is about this seat too, until the game is closed (the end of the game
	 * reveals one player after another): its own figure of the seat's player is there, so the stand-in makes room.
	 */
	void subjectFrom(int delay, int seatId) {
		cue(delay, new Cue.SubjectBegins(seatId));
	}

	/** The show is about this seat: its own figure sits there, so the stand-in makes room. */
	private void subjectBegins(int seatId) {
		subjects.merge(seatId, 1, Integer::sum);
		takeStandIn(seatId);
	}

	/** A show about this seat is over: a stand-in sits there again once no show is about it (if its player still watches one). */
	private void subjectEnds(int seatId) {
		if (starring.merge(seatId, -1, Integer::sum) <= 0) {
			starring.remove(seatId);
		}
		audienceChanged = true;
		if (subjects.merge(seatId, -1, Integer::sum) <= 0) {
			subjects.remove(seatId);
			putStandIn(seatId);
		}
	}

	/** A show this seat's player watched is over: once they watch none, their stand-in goes. */
	private void watchEnds(int seatId) {
		if (watching.merge(seatId, -1, Integer::sum) <= 0) {
			watching.remove(seatId);
			takeStandIn(seatId);
		}
		audienceChanged = true;
	}

	/** The seats of the circle whose players are here to watch a show: every seat with a player in it. */
	List<SeatView> playersSeated() {
		if (lastView == null || !built) {
			return List.of();
		}
		return lastView.seats().stream().filter(seat -> seat.player() != null && builtSeats.contains(seat.seatId())).toList();
	}

	/** Sits a stand-in in a seat whose player is watching a show, unless one is there or the show is about them. */
	private void putStandIn(int seatId) {
		SeatView seat = shown.get(seatId);
		if (seat == null || !built || watching.getOrDefault(seatId, 0) <= 0 || subjects.containsKey(seatId) || !standIns.add(seatId)) {
			return;
		}
		new Show(this, 0).standInFor(seat).forEach(this::run);
	}

	/** Takes a seat's stand-in away without a death scene: out of sight at once, and gone a few ticks later. */
	private void takeStandIn(int seatId) {
		if (!standIns.remove(seatId)) {
			return;
		}
		Show.whiskAway(standInTag(seatId)).forEach(this::run);
		schedule(Show.GONE_AFTER, Show.endWhisked(standInTag(seatId)));
	}

	/** Figures on their way out of the world (see {@link #removeAll}). */
	private static final String GONE = "ct_gone";

	/** The tag of the stand-in that sits in a seat while its player watches a show. */
	static String standInTag(int seatId) {
		return "ct_standin_s" + seatId;
	}

	Settings settings() {
		return settings;
	}

	boolean built() {
		return built;
	}

	/** Where a seat is in the circle as built (0 is the first), or -1. */
	int seatIndex(int seatId) {
		return builtSeats.indexOf(seatId);
	}

	int seatCount() {
		return builtSeats.size();
	}

	/**
	 * A show about this player has begun: nothing else seats them until {@code delay} ticks from now, when they are
	 * sat on their cushion again.
	 */
	void seatAfter(int delay, SeatView seat) {
		cue(delay, new Cue.Reseat(seat.seatId()));
		pendingSeats.put(seat.seatId(), seat);
		// Shows about the same player may overlap (revived, then executed at once): only the last one seats them.
		pendingShows.merge(seat.seatId(), 1, Integer::sum);
	}

	/** A show about this seat's player is over: unless another one still is, they sit down again, or go home after everyone. */
	private void reseat(int seatId) {
		if (pendingShows.merge(seatId, -1, Integer::sum) > 0) {
			return; // another show about them is still running
		}
		pendingShows.remove(seatId);
		SeatView seat = pendingSeats.remove(seatId);
		if (seat == null) {
			return;
		}
		int index = builtSeats.indexOf(seatId);
		Settings.Pos home = atHome && index >= 0 ? settings.circle().home(index) : null;
		if (home != null) {
			// Everyone went home while they watched: they follow, rather than sit in the circle alone.
			Show.fromSpectator(seat.player()).forEach(this::run);
			run(in() + "tp " + seat.player() + " " + spot(home));
		} else if (built && index >= 0) {
			seat(seat);
		} else {
			// Their seat is gone (they left the game during the show): no cushion, but still their game mode.
			Show.fromSpectator(seat.player()).forEach(this::run);
		}
	}

	@Override
	public void actionBar(UUID who, String text) {
		// ("title" takes players only, and won't take a bare id for one: so it is run as them, on themselves.)
		run("execute as " + who + " run title @s actionbar {text:\"" + escape(text) + "\",color:\"gold\"}");
	}

	/** How long a door stays marked after "Show the doors", in ticks. */
	public static final int DOOR_SHOWN_TICKS = 200;

	/** How long a reveal at the end of the game lasts, from its light coming down to its last light going back up. */
	public static final int REVEAL_TICKS = Ending.REVEAL_TICKS;

	/** A revealed token turns over this long after its reveal begins: when the light lands on its seat. */
	public static final int REVEAL_LAND = Ending.REVEAL_LAND;

	/** When the remaining players are revealed, each reveal starts this long after the one before. */
	public static final int REVEAL_EVERY = Ending.REVEAL_EVERY;

	/** The stage's own count of ticks: what is scheduled is scheduled by it. */
	long now() {
		return now;
	}

	/** How far the seats are from the middle of the circle, as it is built now. */
	double radius() {
		return settings.circle().radiusFor(builtSeats.size());
	}

	/** The curtain call is over, and the book shut, this long after the last reveal began (when everyone knows who won). */
	public static final int CURTAIN_OVER = Ending.CURTAIN_OVER;

	/** When the game is over: how long until the tokens have dropped into place over a circle of this many seats. */
	public static int tokensSettled(int seats) {
		return Ending.tokensSettled(seats);
	}

	@Override
	public void showDoor(String dimension, Settings.Door door, String name) {
		double[] in = Doors.towards(door.inside());
		String label = escape(name);
		String where = "execute in " + dimension + " run ";
		// Its name over the doorway, and "inside" a block and a half into the house; both go again by themselves.
		run(where + "summon minecraft:text_display " + num(door.x()) + " " + num(door.y() + 2.2) + " " + num(door.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_door_mark\"],billboard:\"center\",shadow:1b,see_through:1b,text:{text:\"" + label + "\",color:\"gold\"}}");
		run(where + "summon minecraft:text_display " + num(door.x() + in[0] * 1.5) + " " + num(door.y() + 1.4) + " " + num(door.z() + in[1] * 1.5)
			+ " {Tags:[\"" + TAG + "\",\"ct_door_mark\"],billboard:\"center\",shadow:1b,see_through:1b,text:{text:\"inside\",color:\"green\"}}");
		// The doorway itself: a line of sparks across its width.
		for (int tick = 0; tick < DOOR_SHOWN_TICKS; tick += 10) {
			double half = door.width() / 2.0;
			schedule(tick, List.of(where + "particle minecraft:end_rod " + num(door.x()) + " " + num(door.y() + 1) + " " + num(door.z()) + " "
				+ num(Math.abs(in[1]) * half * 0.6 + 0.02) + " 0.6 " + num(Math.abs(in[0]) * half * 0.6 + 0.02) + " 0 12 force"));
		}
		schedule(DOOR_SHOWN_TICKS, List.of("kill @e[tag=ct_door_mark]"));
	}

	@Override
	public void teleport(UUID who, String dimension, double x, double y, double z) {
		run("execute in " + dimension + " run tp " + who + " " + num(x) + " " + num(y) + " " + num(z));
	}

	@Override
	public void teleport(UUID who, String dimension, double x, double y, double z, float yaw) {
		run("execute in " + dimension + " run tp " + who + " " + num(x) + " " + num(y) + " " + num(z) + " " + num(yaw) + " 0");
	}

	/** How far in front of a seat's middle the Storyteller lands: clear of the chair and of the legs of whoever sits in it. */
	static final double BEFORE_SEAT = 1.6;

	@Override
	public void teleportToSeat(UUID who, SeatView seat) {
		int index = builtSeats.indexOf(seat.seatId());
		if (!settings.circle().placed() || index < 0) {
			return;
		}
		double[] p = seatPlace(index, builtSeats.size());
		// On the floor in front of the seat, inside the circle, looking at whoever sits there: not on the cushion, and
		// not behind the chair's back.
		double dx = p[0] - settings.circle().x();
		double dz = p[2] - settings.circle().z();
		double length = Math.max(1e-6, Math.hypot(dx, dz));
		teleport(who, settings.circle().dimension(), p[0] - dx / length * BEFORE_SEAT, p[1], p[2] - dz / length * BEFORE_SEAT,
			yawToward(dx, dz));
	}

	@Override
	public boolean atSeat(SeatView seat, String dimension, double x, double z) {
		int index = builtSeats.indexOf(seat.seatId());
		if (!settings.circle().placed() || index < 0 || !settings.circle().dimension().equals(dimension)) {
			return false;
		}
		double[] p = seatPlace(index, builtSeats.size());
		return Math.hypot(x - p[0], z - p[2]) < 0.9;
	}

	/** The key in an item's custom data that says which of the mod's shortcut items it is. */
	public static final String ITEM_DATA = "clocktower_ui";
	private static final String ITEM_BASE = "minecraft:rabbit_foot";
	/** The shortcut items: what each is called in its data, its picture, its name, and what it says underneath. */
	private static final String[][] ITEMS = {
		{"hand", "ui_hand", "Raise or lower your hand", "To speak, or to vote while a vote is open"},
		{"grimoire", "ui_grimoire", "Grimoire", "Opens your grimoire"},
		{"ping", "ui_ping", "Ping a player", "Tells someone you want to talk to them"}};

	@Override
	public void giveItems(UUID player, boolean storyteller) {
		for (String[] item : ITEMS) {
			if (storyteller && !item[0].equals("grimoire")) {
				continue;
			}
			// Only if they don't carry one already, and into a free slot: nothing of theirs is replaced. (Underneath it is
			// a rabbit's foot: an item that does nothing when used and unlocks no recipes, so no toast pops up.)
			run("execute as " + player + " unless items entity @s container.* " + itemTest(item[0]) + " run give @s " + ITEM_BASE + "["
				+ "minecraft:item_model=\"clocktower:" + item[1] + "\",minecraft:custom_name={text:\"" + item[2] + "\",italic:0b,color:\"gold\"},"
				+ "minecraft:lore=[{text:\"" + item[3] + "\",italic:0b,color:\"gray\"}],minecraft:custom_data={" + ITEM_DATA + ":\"" + item[0]
				+ "\"},minecraft:max_stack_size=1]");
		}
	}

	@Override
	public void takeItems(UUID player) {
		for (String[] item : ITEMS) {
			run("execute as " + player + " run clear @s " + itemTest(item[0]));
		}
	}

	/** Any item that is one of the mod's shortcut items of this kind. */
	private static String itemTest(String kind) {
		return "*[minecraft:custom_data~{" + ITEM_DATA + ":\"" + kind + "\"}]";
	}

	@Override
	public void clear() {
		// A show cut short by the end of the game: whoever was watching their own gets their game mode back.
		for (SeatView seat : pendingSeats.values()) {
			Show.fromSpectator(seat.player()).forEach(this::run);
		}
		scheduled.clear();
		withTheView.clear();
		quietUntil = 0;
		ending.forget();
		turns.clear();
		removeAll();
		pendingSeats.clear();
		pendingShows.clear();
		watching.clear();
		subjects.clear();
		starring.clear();
		audienceChanged = true;
		lookHeld.clear();
		atHome = false;
		lastView = null;
	}

	/**
	 * Someone who left during a show about them comes back as a spectator. Unless that show is still running, they
	 * get their game mode back at once: the game may have ended, or the server restarted, while they were away.
	 */
	@Override
	public void playerJoined(UUID player) {
		if (pendingSeats.values().stream().noneMatch(seat -> player.equals(seat.player()))) {
			Show.fromSpectator(player).forEach(this::run);
		}
	}

	@Override
	public void sound(UUID player, Sound sound) {
		run("execute as " + player + " at @s run playsound " + sound.id + " master @s ~ ~ ~ " + num(sound.volume) + " " + num(sound.pitch));
	}

	@Override
	public void tick() {
		// A scene plays with the town's view, handed over with it in the same call (see play). If the view never came
		// (something failed in between), the scene goes now, rather than play later, out of its time.
		withTheView.clear();
		now++;
		if (built && lastView != null && ticking(lastView) && now % TICK_EVERY == 0) {
			// Nobody is nominated: the clock ticks, a step a second, like any clock.
			longYaw = (longYaw + LONG_TICK) % 360;
			shortYaw = (shortYaw + SHORT_TICK) % 360;
			point("ct_hand", HAND_HEIGHT, longYaw, TICK_MOVE, 0, true);
			point("ct_hour", HOUR_HEIGHT, shortYaw, TICK_MOVE, 0, true);
		}
		while (!scheduled.isEmpty() && scheduled.firstKey() <= now) {
			for (Cue cue : scheduled.pollFirstEntry().getValue()) {
				switch (cue) {
					case Cue.Command c -> run(c.command());
					case Cue.PutStandIn p -> putStandIn(p.seat());
					case Cue.WatchEnds w -> watchEnds(w.seat());
					case Cue.SubjectBegins s -> subjectBegins(s.seat());
					case Cue.SubjectEnds s -> subjectEnds(s.seat());
					case Cue.LookChanges l -> lookChanges(l.seat());
					case Cue.Reseat r -> reseat(r.seat());
				}
			}
		}
	}

	@Override
	public void settingsChanged(Settings newSettings) {
		boolean moved = !newSettings.circle().equals(settings.circle()) || newSettings.drawnClock() != settings.drawnClock();
		settings = newSettings;
		if (moved) {
			removeAll();
			if (lastView != null) {
				draw(lastView);
			}
		}
	}

	// ---------------------------------------------------------- commands

	/**
	 * Something the stage does at a tick to come: runs a command, or changes who is in a show. Each tick's cues are
	 * done in the order they were given, commands and changes alike.
	 */
	private sealed interface Cue {
		record Command(String command) implements Cue {
		}

		record PutStandIn(int seat) implements Cue {
		}

		record WatchEnds(int seat) implements Cue {
		}

		record SubjectBegins(int seat) implements Cue {
		}

		record SubjectEnds(int seat) implements Cue {
		}

		record LookChanges(int seat) implements Cue {
		}

		record Reseat(int seat) implements Cue {
		}
	}

	void schedule(int delay, List<String> commands) {
		List<Cue> cues = scheduled.computeIfAbsent(now + delay, k -> new ArrayList<>());
		commands.forEach(command -> cues.add(new Cue.Command(command)));
	}

	private void cue(int delay, Cue cue) {
		scheduled.computeIfAbsent(now + delay, k -> new ArrayList<>()).add(cue);
	}

	String in() {
		return "execute in " + settings.circle().dimension() + " run ";
	}

	private static String entity(String kind, int seatId) {
		return "data merge entity @e[tag=" + kind + ",tag=ct_s" + seatId + ",limit=1]";
	}

	private void run(String command) {
		commands.accept(command);
	}

	static String num(double value) {
		String s = String.format(Locale.ROOT, "%.3f", value);
		s = s.contains(".") ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
		return s.equals("-0") ? "0" : s;
	}
}
