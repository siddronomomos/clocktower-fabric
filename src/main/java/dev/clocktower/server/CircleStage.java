package dev.clocktower.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The circle in the world, built from vanilla display entities with commands:
 * <ul>
 *   <li>a cushion per seat (grey when dead, glowing red when marked for execution),</li>
 *   <li>an invisible seat on each cushion that the player rides,</li>
 *   <li>a label above each seat (☠, ⚖ marked for execution, ✋ hand raised),</li>
 *   <li>a big number over each voter's head once the clock has counted them (1, 2, 3 ...),</li>
 *   <li>a clock in the middle: a short hand for the nominator, a long hand for the nominee that
 *       goes round while votes are counted, and a netherite hub,</li>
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
	private static final double CUSHION_HEIGHT = 0.25;
	/** The hands lie on the floor like a clock face, so the centre stays free for executions. */
	private static final double HAND_HEIGHT = 0.02;
	/** The short hand lies on top of the long one. */
	private static final double HOUR_HEIGHT = 0.08;
	/** How long a hand takes to swing to a new nominator or nominee. */
	private static final int SWING_TICKS = 12;
	/** The count above a voter's head: just over a seated player's head, below the label. */
	private static final double COUNT_HEIGHT = 1.62;
	/** Just above a seated player's head, so everyone in the circle can read it without looking up. */
	private static final double LABEL_HEIGHT = 2.1;
	private static final int MAX_TELEPORT_TICKS = 59;
	/** The resource pack recognises the executioner by this name. */
	static final String EXECUTIONER_NAME = "Executioner";
	private static final double EXECUTIONER_DISTANCE = 1.6;
	private static final double AXE_RESTING = -20;
	private static final double AXE_RAISED = -165;
	private static final double AXE_DOWN = -35;
	private static final int MARKED_GLOW = 0xFF3030;

	private final Consumer<String> commands;
	private Settings settings;
	private boolean built;
	private List<Integer> builtSeats = List.of();
	private final Map<Integer, SeatView> shown = new HashMap<>();
	/** The seats the clock's hands point at (-1: straight up, north). */
	private int shownHourSeat = -1;
	private int shownMinuteSeat = -1;
	private final Map<Integer, Integer> shownNumbers = new HashMap<>();
	private String shownCentre = "";
	private View lastView;
	private long now;
	private final TreeMap<Long, List<String>> scheduled = new TreeMap<>();
	private final Map<Integer, SeatView> pendingSeats = new HashMap<>();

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
	 * A seat with its own place (settings.json "seats") is there; the others are on the circle.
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

	// ----------------------------------------------------------------- view

	@Override
	public void show(View view) {
		lastView = view;
		if (!settings.circle().placed()) {
			return;
		}
		List<Integer> ids = view.seats().stream().map(SeatView::seatId).toList();
		if (!built || !ids.equals(builtSeats)) {
			build(view);
		}
		int count = view.seats().size();
		for (int i = 0; i < count; i++) {
			SeatView seat = view.seats().get(i);
			SeatView before = shown.get(seat.seatId());
			if (before == null || before.alive() != seat.alive() || before.marked() != seat.marked()) {
				run(entity("ct_cushion", seat.seatId()) + " " + cushionData(seat));
			}
			if (before == null || !label(before).equals(label(seat))) {
				run(entity("ct_label", seat.seatId()) + " {text:" + label(seat) + "}");
			}
			if (shownNumbers.getOrDefault(seat.seatId(), 0) != seat.voteNumber()) {
				run(entity("ct_count", seat.seatId()) + " {text:" + countText(seat) + "}");
				shownNumbers.put(seat.seatId(), seat.voteNumber());
			}
			shown.put(seat.seatId(), seat);
		}
		String centre = centreText(view);
		if (!centre.equals(shownCentre)) {
			run("data merge entity @e[type=minecraft:text_display,tag=ct_centre,limit=1] {text:" + centre + "}");
			shownCentre = centre;
		}
		moveHands(view);
		}

	/**
	 * The clock has two hands. When someone is nominated, the short hand swings to the nominator
	 * and the long hand to the nominee. While the votes are counted, the long hand goes round
	 * from player to player, stopping at each.
	 */
	private void moveHands(View view) {
		int count = view.seats().size();
		if (view.nominator() >= 0 && view.nominator() != shownHourSeat) {
			int index = indexOf(view, view.nominator());
			if (index >= 0) {
				turn("ct_hour", HOUR_HEIGHT, index, count, SWING_TICKS);
				shownHourSeat = view.nominator();
			}
		}
		ClockView clock = view.clock();
		int target = clock != null ? clock.toSeat() : view.nominee();
		if (target < 0 || target == shownMinuteSeat) {
			return;
		}
		int index = indexOf(view, target);
		if (index < 0) {
			return;
		}
		boolean counting = clock != null && clock.countdown() == 0;
		turn("ct_hand", HAND_HEIGHT, index, count, counting ? Math.min(MAX_TELEPORT_TICKS, clock.moveTicks()) : SWING_TICKS);
		shownMinuteSeat = target;
	}

	/** Turns a hand to point at a seat, smoothly over {@code ticks}. */
	private void turn(String hand, double height, int index, int count, int ticks) {
		Settings.Circle c = settings.circle();
		run("data merge entity @e[tag=" + hand + ",limit=1] {teleport_duration:" + ticks + "}");
		run(in() + "tp @e[tag=" + hand + ",limit=1] " + num(c.x()) + " " + num(c.y() + height) + " " + num(c.z()) + " "
			+ num(yawToSeat(index, count)) + " 0");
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
		for (int i = 0; i < count; i++) {
			SeatView seat = view.seats().get(i);
			double[] place = seatPlace(i, count);
			double[] p = {place[0], place[2]};
			double floor = place[1];
			String tags = "Tags:[\"" + TAG + "\",\"ct_s" + seat.seatId() + "\",";
			run(in() + "summon minecraft:block_display " + num(p[0]) + " " + num(floor) + " " + num(p[1]) + " {" + tags + "\"ct_cushion\"],"
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.4f,0f,-0.4f],"
				+ "scale:[0.8f," + num(CUSHION_HEIGHT) + "f,0.8f]}," + cushionData(seat).substring(1));
			float facing = (yawToSeat(i, count) + 180) % 360;
			run(in() + "summon minecraft:item_display " + num(p[0]) + " " + num(floor + CUSHION_HEIGHT) + " " + num(p[1])
				+ " {" + tags + "\"ct_seat\"],Rotation:[" + num(facing) + "f,0f]}");
			run(in() + "summon minecraft:text_display " + num(p[0]) + " " + num(floor + LABEL_HEIGHT) + " " + num(p[1])
				+ " {" + tags + "\"ct_label\"],billboard:\"center\",background:0,shadow:1b,text:" + label(seat) + "}");
			run(in() + "summon minecraft:text_display " + num(p[0]) + " " + num(floor + COUNT_HEIGHT) + " " + num(p[1])
				+ " {" + tags + "\"ct_count\"],billboard:\"center\",background:0,shadow:1b,"
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[2f,2f,2f]},"
				+ "text:" + countText(seat) + "}");
			shownNumbers.put(seat.seatId(), seat.voteNumber());
			shown.put(seat.seatId(), seat);
		}
		// The long hand (minute hand) reaches almost to the nearest cushion; the short one (hour hand) half way.
		double nearest = Double.MAX_VALUE;
		for (int i = 0; i < count; i++) {
			double[] place = seatPlace(i, count);
			nearest = Math.min(nearest, Math.hypot(place[0] - c.x(), place[2] - c.z()));
		}
		double handLength = Math.max(1.0, (count == 0 ? c.radiusFor(count) : nearest) - 1.0);
		double hourLength = Math.max(0.7, handLength * 0.55);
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
		built = true;
		builtSeats = view.seats().stream().map(SeatView::seatId).toList();
	}

	/** The clock made of blocks: gold hands and a netherite hub, which every player sees. */
	private void blockClock(double handLength, double hourLength) {
		Settings.Circle c = settings.circle();
		run(in() + "summon minecraft:block_display " + num(c.x()) + " " + num(c.y() + HAND_HEIGHT) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hand\"],Rotation:[180f,0f],block_state:\"minecraft:gold_block\","
			+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.07f,0f,0f],"
			+ "scale:[0.14f,0.06f," + num(handLength) + "f]}}");
		run(in() + "summon minecraft:block_display " + num(c.x()) + " " + num(c.y() + HOUR_HEIGHT) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hour\"],Rotation:[180f,0f],block_state:\"minecraft:gold_block\","
			+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.12f,0f,0f],"
			+ "scale:[0.24f,0.06f," + num(hourLength) + "f]}}");
		run(in() + "summon minecraft:block_display " + num(c.x()) + " " + num(c.y()) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hub\"],block_state:\"minecraft:netherite_block\","
			+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.18f,0f,-0.18f],"
			+ "scale:[0.36f,0.16f,0.36f]}}");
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
			+ "scale:[" + num(handLength) + "f,1f,1f]}}");
		run(in() + "summon minecraft:item_display " + num(c.x()) + " " + num(c.y() + HOUR_HEIGHT) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hour\"],Rotation:[180f,0f]," + clockItem("clock_hand_short")
			+ ",transformation:{left_rotation:" + LIE_ALONG + ",right_rotation:[0f,0f,0f,1f],translation:[0f,0f," + num(hourLength / 2) + "f],"
			+ "scale:[" + num(hourLength) + "f,1f,1f]}}");
		run(in() + "summon minecraft:item_display " + num(c.x()) + " " + num(c.y() + 0.12) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hub\"]," + clockItem("clock_hub")
			+ ",transformation:{left_rotation:" + LIE_FLAT + ",right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],"
			+ "scale:[0.9f,0.9f,2f]}}");
	}

	/** An item display's item, shown with one of the mod's item models. */
	private static String clockItem(String model) {
		return "item:{id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"clocktower:" + model + "\"}}";
	}

	private void removeAll() {
		run("kill @e[tag=" + TAG + "]");
		shown.clear();
		shownNumbers.clear();
		shownHourSeat = -1;
		shownMinuteSeat = -1;
		shownCentre = "";
		built = false;
		builtSeats = List.of();
	}

	private String cushionData(SeatView seat) {
		Settings.Circle c = settings.circle();
		return "{block_state:\"" + (seat.alive() ? c.cushion() : c.deadCushion()) + "\",Glowing:"
			+ (seat.marked() ? "1b" : "0b") + ",glow_color_override:" + (seat.marked() ? MARKED_GLOW : -1) + "}";
	}

	/** The text above a seat, as an SNBT text component. Shows only public things. */
	static String label(SeatView seat) {
		List<String> parts = new ArrayList<>();
		if (seat.marked()) {
			parts.add(component("⚖ Marked for execution", "red", true));
		}
		if (!seat.alive()) {
			parts.add(component(seat.ghostVote() ? "☠ Dead (ghost vote)" : "☠ Dead", "gray", false));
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
			show(new View(seats, null, ""));
		}
		for (SeatView seat : seats) {
			if (seat.player() != null) {
				seat(seat);
			}
		}
	}

	/**
	 * Sends players to their homes: each stands up and is teleported to the home of their seat.
	 * Seats without a home are left where they are.
	 */
	@Override
	public void sendHome(List<SeatView> seats) {
		Settings.Circle c = settings.circle();
		for (int i = 0; i < seats.size(); i++) {
			SeatView seat = seats.get(i);
			Settings.Pos home = c.home(i);
			if (seat.player() == null || home == null) {
				continue;
			}
			String player = seat.player().toString();
			run("ride " + player + " dismount");
			run(in() + "tp " + player + " " + num(home.x()) + " " + num(home.y()) + " " + num(home.z()));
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
			String seatEntity = "@e[type=minecraft:item_display,tag=ct_seat,tag=ct_s" + seat.seatId() + ",limit=1]";
			String standing = "execute as " + player + " unless entity @s[tag=ct_seated] ";
			run("tag " + player + " remove ct_seated");
			run("execute as " + seatEntity + " on passengers run tag @s add ct_seated");
			run(standing + "run ride @s dismount");
			run(standing + "in " + settings.circle().dimension() + " run tp @s " + num(p[0]) + " "
				+ num(place[1] + CUSHION_HEIGHT) + " " + num(p[1]));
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
		run("ride " + player + " dismount");
		run(in() + "tp " + player + " " + num(p[0]) + " " + num(place[1] + CUSHION_HEIGHT) + " " + num(p[1]));
		run("ride " + player + " mount @e[type=minecraft:item_display,tag=ct_seat,tag=ct_s" + seat.seatId() + ",limit=1]");
	}

	// ------------------------------------------------------------ executions

	/** When each part of an execution happens, in ticks from its start (20 ticks = 1 second). */
	private static final int TOLL_1 = 32;
	private static final int TOLL_2 = 52;
	private static final int TOLL_3 = 72;
	private static final int STRIKE = 91;
	private static final int AFTERMATH = 94;
	private static final int LEAVE = 120;
	private static final int END = 142;
	/** Every execution prop has this tag, so one command removes them all. */
	private static final String EXEC = "ct_exec";

	/**
	 * Shows an execution at the centre of the circle in one of the {@link ExecutionStyle styles}.
	 * Every style brings the player to the centre, tolls the bell three times, then shows whether
	 * they die or survive, clears everything away and sits the player back on their cushion.
	 *
	 * <p>Styles with an executioner use a vanilla armor stand named "Executioner", posed step by
	 * step. The optional resource pack (with the Entity Model Features and Entity Texture Features
	 * mods) replaces how that armor stand looks; see docs/ANIMATIONS.md.
	 */
	@Override
	public void execution(SeatView seat, boolean dies, ExecutionStyle style) {
		Settings.Circle c = settings.circle();
		if (!c.placed() || !settings.executionAnimation()) {
			return;
		}
		List<String> start = new ArrayList<>();
		if (seat.player() != null) {
			start.add("ride " + seat.player() + " dismount");
			start.add(in() + "tp " + seat.player() + " " + num(c.x()) + " " + num(c.y()) + " " + num(c.z()));
		}
		start.add(in() + "playsound minecraft:block.bell.resonate master @a " + at(0) + " 2 0.6");
		schedule(0, start);
		for (int toll : new int[] {TOLL_1, TOLL_2, TOLL_3}) {
			schedule(toll, List.of(in() + "playsound minecraft:block.bell.use master @a " + at(0) + " 3 0.5"));
		}
		switch (style) {
			case AXE -> axe(dies);
			case GUILLOTINE -> guillotine(dies);
			case PYRE -> pyre(dies);
			case ANVIL -> anvil(dies);
			case JUDGEMENT -> judgement(dies);
		}
		schedule(AFTERMATH, dies ? soulFire() : totem());
		schedule(END, List.of("kill @e[tag=" + EXEC + "]"));
		if (seat.player() != null) {
			scheduled.computeIfAbsent(now + END + 1, k -> new ArrayList<>()).add("__seat " + seat.seatId());
			pendingSeats.put(seat.seatId(), seat);
		}
	}

	/** An iron cage drops over the player; the executioner raises an axe and strikes. */
	private void axe(boolean dies) {
		Settings.Circle c = settings.circle();
		List<String> start = new ArrayList<>();
		double[][] sides = {{-0.6, 0, 1}, {0.6, 0, 1}, {0, -0.6, 0}, {0, 0.6, 0}};
		for (double[] side : sides) {
			String props = side[2] == 1 ? "north:\"true\",south:\"true\"" : "east:\"true\",west:\"true\"";
			start.add(summonBlock("ct_cage", c.x() + side[0], c.y() + 6, c.z() + side[1],
				"{id:\"minecraft:iron_bars\",properties:{" + props + "}}", -0.5, 0, -0.5, 1, 2.2, 1, 20));
		}
		start.addAll(executioner("minecraft:iron_axe"));
		schedule(0, start);
		schedule(2, List.of(move("ct_cage", -6, 20)));
		schedule(22, List.of(in() + "playsound minecraft:block.iron_door.close master @a " + at(0) + " 2 0.5",
			in() + "playsound minecraft:block.chain.place master @a " + at(0) + " 2 0.6"));
		// The axe rises with the first toll, and stays up until the third has rung.
		for (int step = 0; step <= 10; step++) {
			schedule(TOLL_1 - 2 + step * 2, List.of(arm(AXE_RESTING + (AXE_RAISED - AXE_RESTING) * step / 10.0)));
		}
		schedule(STRIKE, List.of(arm(AXE_RAISED * 0.65), in() + "playsound minecraft:entity.player.attack.sweep master @a " + at(0) + " 2 0.6"));
		if (dies) {
			schedule(STRIKE + 1, List.of(arm(AXE_RAISED * 0.3)));
			schedule(STRIKE + 2, List.of(arm(AXE_DOWN)));
		} else {
			// The axe is stopped half way.
			schedule(STRIKE + 2, List.of(arm(AXE_RAISED * 0.5), in() + "playsound minecraft:item.shield.block master @a " + at(0) + " 2 0.8"));
		}
		double from = dies ? AXE_DOWN : AXE_RAISED * 0.5;
		for (int step = 0; step <= 5; step++) {
			schedule(108 + step * 2, List.of(arm(from + (AXE_RESTING - from) * step / 5.0)));
		}
		schedule(LEAVE, List.of(move("ct_cage", 6, 20)));
		schedule(END - 4, executionerLeaves());
	}

	/** A guillotine rises from the floor around the player; the executioner pulls the rope and the blade falls. */
	private void guillotine(boolean dies) {
		Settings.Circle c = settings.circle();
		double below = -3.6;
		List<String> start = new ArrayList<>();
		for (double side : new double[] {-0.85, 0.85}) {
			start.add(summonBlock("ct_frame", c.x(), c.y() + below, c.z() + side, "\"minecraft:dark_oak_log\"",
				-0.15, 0, -0.15, 0.3, 3.3, 0.3, 20));
		}
		start.add(summonBlock("ct_frame", c.x(), c.y() + 3.3 + below, c.z(), "\"minecraft:dark_oak_planks\"",
			-0.2, 0, -1.0, 0.4, 0.35, 2.0, 20));
		start.add(summonBlock("ct_blade", c.x(), c.y() + 2.7 + below, c.z(), "\"minecraft:iron_block\"",
			-0.06, 0, -0.7, 0.12, 0.5, 1.4, 20));
		start.addAll(executioner("minecraft:lead"));
		schedule(0, start);
		schedule(2, List.of(move("ct_frame", -below, 20), move("ct_blade", -below, 20),
			in() + "playsound minecraft:block.wood.place master @a " + at(0) + " 2 0.5"));
		schedule(22, List.of(in() + "playsound minecraft:block.chain.place master @a " + at(0) + " 2 0.7"));
		// The executioner reaches up for the rope while the bell tolls.
		for (int step = 0; step <= 8; step++) {
			schedule(TOLL_2 + step * 2, List.of(arm(AXE_RESTING + (-150 - AXE_RESTING) * step / 8.0)));
		}
		schedule(STRIKE, List.of(arm(-40), in() + "playsound minecraft:block.chain.break master @a " + at(0) + " 2 0.8"));
		if (dies) {
			schedule(STRIKE + 1, List.of(move("ct_blade", -2.5, 3)));
			schedule(STRIKE + 4, List.of(in() + "playsound minecraft:block.anvil.land master @a " + at(0) + " 1.5 0.7"));
		} else {
			// The blade jams half way down.
			schedule(STRIKE + 1, List.of(move("ct_blade", -0.6, 3)));
			schedule(STRIKE + 4, List.of(in() + "playsound minecraft:item.shield.block master @a " + at(0) + " 2 0.6"));
		}
		schedule(108, List.of(arm(AXE_RESTING)));
		schedule(LEAVE, List.of(move("ct_frame", below, 20), move("ct_blade", below - 3, 20),
			in() + "playsound minecraft:block.wood.break master @a " + at(0) + " 2 0.5"));
		schedule(END - 4, executionerLeaves());
	}

	/** Logs gather around the player's feet and the executioner lights them with a torch. */
	private void pyre(boolean dies) {
		Settings.Circle c = settings.circle();
		List<String> start = new ArrayList<>();
		// Four logs in a square around the feet, lying down, and a stake behind the player.
		double[][] logs = {{0, -0.6, 1}, {0, 0.6, 1}, {-0.6, 0, 0}, {0.6, 0, 0}};
		for (double[] log : logs) {
			boolean alongX = log[2] == 1;
			start.add(summonBlock("ct_logs", c.x() + log[0], c.y() - 0.6, c.z() + log[1],
				"{id:\"minecraft:oak_log\",properties:{axis:\"" + (alongX ? "x" : "z") + "\"}}",
				alongX ? -0.75 : -0.18, 0, alongX ? -0.18 : -0.75, alongX ? 1.5 : 0.36, 0.36, alongX ? 0.36 : 1.5, 10));
		}
		start.add(summonBlock("ct_stake", c.x(), c.y() - 2.5, c.z() + 0.42, "\"minecraft:stripped_dark_oak_log\"",
			-0.11, 0, -0.11, 0.22, 2.5, 0.22, 10));
		start.addAll(executioner("minecraft:torch"));
		schedule(0, start);
		schedule(4, List.of(move("ct_logs", 0.6, 10), move("ct_stake", 2.5, 14),
			in() + "playsound minecraft:block.wood.place master @a " + at(0) + " 2 0.6"));
		// The torch is raised while the bell tolls, then lowered to the logs.
		for (int step = 0; step <= 6; step++) {
			schedule(TOLL_1 + step * 3, List.of(arm(AXE_RESTING + (-110 - AXE_RESTING) * step / 6.0)));
		}
		schedule(STRIKE, List.of(arm(-55), in() + "playsound minecraft:item.flintandsteel.use master @a " + at(0) + " 2 0.8"));
		if (dies) {
			List<String> fire = new ArrayList<>();
			for (double[] log : logs) {
				fire.add(summonBlock("ct_fire", c.x() + log[0], c.y() + 0.2, c.z() + log[1], "\"minecraft:fire\"",
					-0.4, 0, -0.4, 0.8, 1.0, 0.8, 0));
			}
			fire.add(in() + "playsound minecraft:item.firecharge.use master @a " + at(0) + " 2 0.7");
			schedule(STRIKE + 2, fire);
			for (int t = STRIKE + 6; t < LEAVE; t += 6) {
				schedule(t, List.of(in() + "particle minecraft:flame " + at(0.5) + " 0.5 0.6 0.5 0.02 25 force",
					in() + "particle minecraft:campfire_cosy_smoke " + at(1.5) + " 0.4 0.4 0.4 0.01 3 force",
					in() + "playsound minecraft:block.fire.ambient master @a " + at(0) + " 1.5 1"));
			}
			schedule(LEAVE - 2, List.of("kill @e[tag=ct_fire]", in() + "playsound minecraft:block.fire.extinguish master @a " + at(0) + " 1.5 0.8"));
		} else {
			// The flame won't take: a puff of steam and it goes out.
			schedule(STRIKE + 3, List.of(in() + "particle minecraft:cloud " + at(0.4) + " 0.6 0.2 0.6 0.02 40 force",
				in() + "particle minecraft:falling_water " + at(3) + " 0.8 0.2 0.8 0 60 force",
				in() + "playsound minecraft:block.fire.extinguish master @a " + at(0) + " 2 1"));
		}
		schedule(108, List.of(arm(AXE_RESTING)));
		schedule(LEAVE, List.of(move("ct_logs", -3, 20), move("ct_stake", -3, 20)));
		schedule(END - 4, executionerLeaves());
	}

	/** An anvil appears high above, creeps down with each toll, and falls. */
	private void anvil(boolean dies) {
		Settings.Circle c = settings.circle();
		schedule(0, List.of(summonBlock("ct_anvil", c.x(), c.y() + 16, c.z(), "{id:\"minecraft:anvil\",properties:{facing:\"north\"}}",
			-0.5, 0, -0.5, 1, 1, 1, 10)));
		schedule(TOLL_1, List.of(move("ct_anvil", -4, 10), in() + "playsound minecraft:block.chain.step master @a " + at(10) + " 2 0.6"));
		schedule(TOLL_2, List.of(move("ct_anvil", -4, 10), in() + "playsound minecraft:block.chain.step master @a " + at(7) + " 2 0.6"));
		schedule(TOLL_3, List.of(move("ct_anvil", -3, 10), in() + "playsound minecraft:block.chain.step master @a " + at(5) + " 2 0.6",
			in() + "particle minecraft:white_ash " + at(4) + " 0.4 0.2 0.4 0 30 force"));
		if (dies) {
			schedule(STRIKE, List.of(move("ct_anvil", -5, 3)));
			schedule(STRIKE + 3, List.of(in() + "playsound minecraft:block.anvil.land master @a " + at(0) + " 2 0.7",
				in() + "particle minecraft:cloud " + at(0.2) + " 0.7 0.1 0.7 0.05 30 force",
				in() + "particle minecraft:crit " + at(0.5) + " 0.5 0.3 0.5 0.3 30 force"));
			schedule(LEAVE, List.of(move("ct_anvil", -1.2, 20)));
		} else {
			// It stops just above their head, then floats away.
			schedule(STRIKE, List.of(move("ct_anvil", -2.8, 4)));
			schedule(STRIKE + 4, List.of(in() + "playsound minecraft:block.anvil.place master @a " + at(2) + " 2 1.4"));
			schedule(108, List.of(move("ct_anvil", 14, 30)));
		}
	}

	/** A column of light comes down from above, with thunder. */
	private void judgement(boolean dies) {
		Settings.Circle c = settings.circle();
		schedule(0, List.of(summonBlock("ct_light", c.x(), c.y() + 60, c.z(), "\"minecraft:sea_lantern\"",
			-0.35, 0, -0.35, 0.7, 40, 0.7, 6, ",brightness:{sky:15,block:15}"),
			in() + "particle minecraft:end_rod " + at(6) + " 1.5 2 1.5 0.01 60 force"));
		schedule(TOLL_2, List.of(in() + "particle minecraft:end_rod " + at(4) + " 1 2 1 0.01 60 force",
			in() + "playsound minecraft:block.beacon.ambient master @a " + at(0) + " 2 0.6"));
		schedule(TOLL_3, List.of(in() + "playsound minecraft:block.beacon.power_select master @a " + at(0) + " 2 0.5"));
		schedule(STRIKE, List.of(move("ct_light", -60, 4), in() + "playsound minecraft:entity.lightning_bolt.thunder master @a " + at(0) + " 2 0.8"));
		schedule(STRIKE + 4, List.of(in() + "playsound minecraft:entity.lightning_bolt.impact master @a " + at(0) + " 2 0.9",
			in() + "particle minecraft:electric_spark " + at(1) + " 0.6 1 0.6 0.4 80 force",
			in() + "particle minecraft:end_rod " + at(1) + " 0.6 1 0.6 0.15 60 force"));
		if (!dies) {
			// The light fades without harming them.
			schedule(AFTERMATH + 2, List.of(in() + "playsound minecraft:block.beacon.deactivate master @a " + at(0) + " 2 1"));
		}
		schedule(LEAVE, List.of(move("ct_light", 60, 20)));
	}

	/** The executioner appears west of the centre in a puff of smoke, facing it, holding an item. */
	private List<String> executioner(String item) {
		Settings.Circle c = settings.circle();
		String ex = num(c.x() - EXECUTIONER_DISTANCE);
		return List.of(
			in() + "summon minecraft:armor_stand " + ex + " " + num(c.y()) + " " + num(c.z()) + " {Tags:[\"" + TAG + "\",\"" + EXEC
				+ "\",\"ct_executioner\"],CustomName:\"" + EXECUTIONER_NAME + "\",NoGravity:1b,Invulnerable:1b,ShowArms:1b,"
				+ "NoBasePlate:1b,DisabledSlots:4144959,Rotation:[-90f,0f],equipment:{mainhand:{id:\"" + item + "\",count:1},"
				+ "head:{id:\"minecraft:wither_skeleton_skull\",count:1}},"
				+ "Pose:{RightArm:[" + num(AXE_RESTING) + "f,0f,0f],LeftArm:[-10f,0f,-10f],Head:[12f,0f,0f]}}",
			in() + "particle minecraft:large_smoke " + ex + " " + num(c.y() + 1) + " " + num(c.z()) + " 0.25 0.6 0.25 0.01 25 force");
	}

	private List<String> executionerLeaves() {
		Settings.Circle c = settings.circle();
		return List.of(in() + "particle minecraft:large_smoke " + num(c.x() - EXECUTIONER_DISTANCE) + " " + num(c.y() + 1) + " "
			+ num(c.z()) + " 0.25 0.6 0.25 0.01 25 force", "kill @e[tag=ct_executioner]");
	}

	private List<String> soulFire() {
		return List.of(in() + "particle minecraft:soul_fire_flame " + at(1) + " 0.3 0.7 0.3 0.02 60 force",
			in() + "particle minecraft:large_smoke " + at(1) + " 0.3 0.7 0.3 0.01 30 force",
			in() + "playsound minecraft:entity.wither.ambient master @a " + at(0) + " 2 0.6");
	}

	private List<String> totem() {
		return List.of(in() + "particle minecraft:totem_of_undying " + at(1) + " 0.3 0.7 0.3 0.4 80 force",
			in() + "playsound minecraft:item.totem.use master @a " + at(0) + " 1.5 1");
	}

	/** A block display for an execution prop: placed at (x, y, z), its block shifted and scaled inside it. */
	private String summonBlock(String tag, double x, double y, double z, String block,
	                           double tx, double ty, double tz, double sx, double sy, double sz, int teleportTicks) {
		return summonBlock(tag, x, y, z, block, tx, ty, tz, sx, sy, sz, teleportTicks, "");
	}

	/** @param extra more entity data, starting with a comma (e.g. {@code ",brightness:{sky:15,block:15}"}) */
	private String summonBlock(String tag, double x, double y, double z, String block,
	                           double tx, double ty, double tz, double sx, double sy, double sz, int teleportTicks, String extra) {
		return in() + "summon minecraft:block_display " + num(x) + " " + num(y) + " " + num(z) + " {Tags:[\"" + TAG + "\",\"" + EXEC
			+ "\",\"" + tag + "\"],teleport_duration:" + teleportTicks + ",block_state:" + block
			+ ",transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[" + num(tx) + "f," + num(ty) + "f,"
			+ num(tz) + "f],scale:[" + num(sx) + "f," + num(sy) + "f," + num(sz) + "f]}" + extra + "}";
	}

	/** Moves every prop with a tag up or down, smoothly over {@code ticks}. */
	private static String move(String tag, double dy, int ticks) {
		return "execute as @e[tag=" + tag + "] at @s run data merge entity @s {teleport_duration:" + ticks + "}\n"
			+ "execute as @e[tag=" + tag + "] at @s run tp @s ~ ~" + num(dy) + " ~";
	}

	/** The centre of the circle, {@code up} blocks above the floor, as "x y z". */
	private String at(double up) {
		Settings.Circle c = settings.circle();
		return num(c.x()) + " " + num(c.y() + up) + " " + num(c.z());
	}

	/** Sets the executioner's right arm: 0 hangs down, negative raises it forwards and up. */
	private static String arm(double degrees) {
		return "data merge entity @e[tag=ct_executioner,limit=1] {Pose:{RightArm:[" + num(degrees) + "f,0f,0f]}}";
	}

	// ------------------------------------------------------------ deaths in the night

	static final String REAPER_NAME = "Reaper";
	static final String CROW_NAME = "Crow";
	/** Every prop of a death in the night has this tag, plus one for that death. */
	private static final String NIGHT = "ct_night";
	/** When a death in the night has finished and its props are gone (less than {@link Controller#NIGHT_DEATH_TICKS}). */
	private static final int NIGHT_END = 92;
	private static final int BLACK_CLOTH = 0x141418;

	/** Where a seat is, and which way is "out" (away from the centre), to place things around it. */
	private record Spot(String dimension, double x, double y, double z, double ox, double oz) {
		/** A point {@code out} blocks further out than the seat (negative: towards the centre), {@code side} to its right. */
		String at(double out, double side, double up) {
			return num(x + ox * out - oz * side) + " " + num(y + up) + " " + num(z + oz * out + ox * side);
		}

		double[] xyz(double out, double side, double up) {
			return new double[] {x + ox * out - oz * side, y + up, z + oz * out + ox * side};
		}

		/** The yaw that faces the seat from outside it (towards the centre). */
		float facingIn() {
			return yawToward(-ox, -oz);
		}
	}

	/**
	 * Shows a death in the night at the player's seat. The player stays in their seat; the show happens around
	 * it, and everything it summoned is gone {@link #NIGHT_END} ticks later.
	 */
	@Override
	public void nightDeath(SeatView seat, NightDeathStyle style, int delay) {
		Settings.Circle c = settings.circle();
		int index = builtSeats.indexOf(seat.seatId());
		if (!c.placed() || !built || index < 0) {
			return;
		}
		double[] p = seatPlace(index, builtSeats.size());
		double dx = p[0] - c.x();
		double dz = p[2] - c.z();
		double length = Math.hypot(dx, dz);
		Spot spot = new Spot(c.dimension(), p[0], p[1], p[2], length < 1e-6 ? 0 : dx / length, length < 1e-6 ? 1 : dz / length);
		String tag = NIGHT + "_" + seat.seatId();
		switch (style) {
			case REAPER -> reaper(spot, tag, delay);
			case CROWS -> crows(spot, tag, delay);
			case GHOST -> ghost(spot, tag, delay);
			case CANDLE -> candle(spot, tag, delay);
		}
		schedule(delay + NIGHT_END, List.of("kill @e[tag=" + tag + "]"));
	}

	/** A hooded reaper rises out of the ground behind the seat, raises a scythe and swings it; a soul escapes. */
	private void reaper(Spot s, String tag, int t0) {
		String reaper = tag + "_reaper";
		schedule(t0, List.of(
			in() + "summon minecraft:armor_stand " + s.at(1.3, 0, -2) + " {Tags:[\"" + TAG + "\",\"" + NIGHT + "\",\"" + tag + "\",\""
				+ reaper + "\"],CustomName:\"" + REAPER_NAME + "\",NoGravity:1b,Invulnerable:1b,ShowArms:1b,NoBasePlate:1b,"
				+ "DisabledSlots:4144959,Rotation:[" + num(s.facingIn()) + "f,0f],equipment:{mainhand:{id:\"minecraft:netherite_hoe\",count:1},"
				+ "head:{id:\"minecraft:wither_skeleton_skull\",count:1}," + dyed("chest", "leather_chestplate") + ","
				+ dyed("legs", "leather_leggings") + "," + dyed("feet", "leather_boots") + "},"
				+ "Pose:{RightArm:[-20f,0f,0f],LeftArm:[-30f,0f,-10f],Head:[15f,0f,0f]}}",
			in() + "particle minecraft:large_smoke " + s.at(1.3, 0, 0.3) + " 0.4 0.2 0.4 0.01 30 force",
			in() + "playsound minecraft:entity.vex.charge master @a " + s.at(0, 0, 1) + " 1.5 0.5"));
		// It rises out of the ground.
		for (int step = 1; step <= 10; step++) {
			schedule(t0 + step * 2, List.of(nudge(reaper, 0.2),
				in() + "particle minecraft:soul " + s.at(1.3, 0, 0.1) + " 0.3 0.05 0.3 0.01 2 force"));
		}
		// The scythe goes up...
		for (int step = 0; step <= 10; step++) {
			schedule(t0 + 24 + step * 2, List.of(pose(reaper, "RightArm", -20 + (-160 + 20) * step / 10.0)));
		}
		// ...and comes down.
		schedule(t0 + 48, List.of(pose(reaper, "RightArm", -100),
			in() + "playsound minecraft:entity.player.attack.sweep master @a " + s.at(0, 0, 1) + " 2 0.5"));
		schedule(t0 + 50, List.of(pose(reaper, "RightArm", -35),
			in() + "particle minecraft:sweep_attack " + s.at(0.3, 0, 1.2) + " 0.2 0.2 0.2 0 2 force"));
		schedule(t0 + 54, List.of(in() + "particle minecraft:soul " + s.at(0, 0, 1) + " 0.25 0.5 0.25 0.03 30 force",
			in() + "particle minecraft:soul_fire_flame " + s.at(0, 0, 1) + " 0.2 0.4 0.2 0.02 20 force",
			in() + "playsound minecraft:particle.soul_escape master @a " + s.at(0, 0, 1) + " 2 0.8"));
		// It sinks back into the ground.
		for (int step = 1; step <= 10; step++) {
			schedule(t0 + 70 + step * 2, List.of(nudge(reaper, -0.22)));
		}
		schedule(t0 + 72, List.of(in() + "particle minecraft:large_smoke " + s.at(1.3, 0, 0.6) + " 0.4 0.4 0.4 0.01 20 force"));
	}

	/** Three crows circle down above the seat, dive at it, and fly off. */
	private void crows(Spot s, String tag, int t0) {
		int crows = 3;
		List<String> start = new ArrayList<>();
		for (int i = 0; i < crows; i++) {
			start.add(in() + "summon minecraft:armor_stand " + s.at(0, 0, 6) + " {Tags:[\"" + TAG + "\",\"" + NIGHT + "\",\"" + tag + "\",\""
				+ tag + "_crow" + i + "\"],CustomName:\"" + CROW_NAME + "\",Small:1b,NoGravity:1b,Invulnerable:1b,ShowArms:1b,NoBasePlate:1b,"
				// No equipment: the animation pack's crow model would show it floating around the bird.
				+ "DisabledSlots:4144959,Pose:{RightArm:[0f,0f,80f],LeftArm:[0f,0f,-80f]}}");
		}
		start.add(in() + "playsound minecraft:entity.parrot.ambient master @a " + s.at(0, 0, 5) + " 2 0.5");
		schedule(t0, start);
		// Circling down: from 6 blocks up to 2.5, a third of the way round apart.
		int steps = 16;
		for (int step = 0; step < steps; step++) {
			int t = t0 + 2 + step * 3;
			List<String> list = new ArrayList<>();
			double up = 6 - 3.5 * step / (steps - 1.0);
			for (int i = 0; i < crows; i++) {
				double a = 2 * Math.PI * i / crows + step * 0.45;
				double[] p = s.xyz(0, 0, up);
				double x = p[0] + Math.cos(a) * 1.5;
				double z = p[2] + Math.sin(a) * 1.5;
				// Flying round: facing along the circle.
				float yaw = yawToward(-Math.sin(a), Math.cos(a));
				list.add(in() + "tp @e[tag=" + tag + "_crow" + i + ",limit=1] " + num(x) + " " + num(up + s.y()) + " " + num(z) + " " + num(yaw) + " 0");
				list.add(pose(tag + "_crow" + i, "RightArm", 0, step % 2 == 0 ? 60 : 110));
				list.add(pose(tag + "_crow" + i, "LeftArm", 0, step % 2 == 0 ? -60 : -110));
			}
			if (step % 5 == 2) {
				list.add(in() + "playsound minecraft:entity.parrot.ambient master @a " + s.at(0, 0, up) + " 1.5 " + num(0.45 + 0.05 * (step % 3)));
			}
			schedule(t, list);
		}
		// The dive.
		for (int i = 0; i < crows; i++) {
			double a = 2 * Math.PI * i / crows;
			schedule(t0 + 52, List.of(in() + "tp @e[tag=" + tag + "_crow" + i + ",limit=1] "
				+ s.at(Math.cos(a) * 0.4, Math.sin(a) * 0.4, 1.3) + " ~ 40"));
		}
		schedule(t0 + 53, List.of(in() + "particle minecraft:squid_ink " + s.at(0, 0, 1.3) + " 0.4 0.3 0.4 0.02 25 force",
			in() + "playsound minecraft:entity.phantom.bite master @a " + s.at(0, 0, 1) + " 1.5 0.7",
			in() + "playsound minecraft:entity.parrot.hurt master @a " + s.at(0, 0, 1) + " 1.5 0.5"));
		// And away, up and out.
		for (int step = 1; step <= 10; step++) {
			List<String> list = new ArrayList<>();
			for (int i = 0; i < crows; i++) {
				double a = 2 * Math.PI * i / crows;
				list.add(in() + "tp @e[tag=" + tag + "_crow" + i + ",limit=1] "
					+ s.at(Math.cos(a) * 0.4 + step * 0.7, Math.sin(a) * (0.4 + step * 0.3), 1.3 + step * 0.8) + " "
					+ num(s.facingIn() + 180) + " -30");
				list.add(pose(tag + "_crow" + i, "RightArm", 0, step % 2 == 0 ? 60 : 110));
				list.add(pose(tag + "_crow" + i, "LeftArm", 0, step % 2 == 0 ? -60 : -110));
			}
			schedule(t0 + 60 + step * 2, list);
		}
	}

	/** A pale figure of glass rises from the seat in a column of light and fades away. */
	private void ghost(Spot s, String tag, int t0) {
		String ghost = tag + "_ghost";
		String light = ",brightness:{sky:15,block:15}";
		schedule(t0, List.of(
			summonProp(List.of(NIGHT, tag, ghost), s.xyz(0, 0, 0.6), "\"minecraft:white_stained_glass\"",
				-0.25, 0, -0.15, 0.5, 0.9, 0.3, 50, light),
			summonProp(List.of(NIGHT, tag, ghost), s.xyz(0, 0, 1.55), "\"minecraft:white_stained_glass\"",
				-0.2, 0, -0.2, 0.4, 0.4, 0.4, 50, light),
			in() + "playsound minecraft:entity.vex.ambient master @a " + s.at(0, 0, 1) + " 1.5 0.6",
			in() + "particle minecraft:end_rod " + s.at(0, 0, 1) + " 0.3 0.6 0.3 0.02 20 force"));
		schedule(t0 + 10, List.of(move(ghost, 4.5, 50)));
		for (int t = 0; t <= 60; t += 4) {
			double up = 1 + 4.5 * Math.min(1, t / 60.0);
			schedule(t0 + 10 + t, List.of(in() + "particle minecraft:end_rod " + s.at(0, 0, up) + " 0.2 0.4 0.2 0.01 4 force",
				in() + "particle minecraft:soul " + s.at(0, 0, up - 0.5) + " 0.25 0.3 0.25 0.01 2 force",
				in() + "particle minecraft:white_ash " + s.at(0, 0, up) + " 0.4 1 0.4 0 10 force"));
		}
		schedule(t0 + 30, List.of(in() + "playsound minecraft:particle.soul_escape master @a " + s.at(0, 0, 2) + " 2 1.2"));
		schedule(t0 + 66, List.of("kill @e[tag=" + ghost + "]",
			in() + "particle minecraft:cloud " + s.at(0, 0, 5.8) + " 0.3 0.4 0.3 0.02 20 force",
			in() + "playsound minecraft:block.amethyst_block.chime master @a " + s.at(0, 0, 5) + " 1.5 1.4"));
	}

	/** A tall candle burns on the floor in front of the seat, flickers and goes out; its smoke drifts up. */
	private void candle(Spot s, String tag, int t0) {
		String candle = tag + "_candle";
		double[] at = s.xyz(-1.0, 0, 0);
		// A candle block is small: this one is drawn 2.5 times its size, its flame just above the top.
		String flame = s.at(-1.0, 0, 1.0);
		schedule(t0, List.of(summonProp(List.of(NIGHT, tag, candle), at,
			"{id:\"minecraft:white_candle\",properties:{candles:\"1\",lit:\"true\"}}", -1.25, 0, -1.25, 2.5, 2.5, 2.5, 0,
			",brightness:{sky:15,block:15}"),
			in() + "playsound minecraft:block.candle.place master @a " + flame + " 1 1"));
		for (int t = 2; t < 60; t += 3) {
			// Steady at first, then it gutters.
			boolean gutter = t > 40 && t % 2 == 0;
			if (!gutter) {
				schedule(t0 + t, List.of(in() + "particle minecraft:flame " + flame + " 0.01 0.02 0.01 0.002 1 force"));
			}
		}
		schedule(t0 + 20, List.of(in() + "playsound minecraft:block.candle.ambient master @a " + flame + " 1 0.8"));
		schedule(t0 + 62, List.of(
			"data merge entity @e[tag=" + candle + ",limit=1] {block_state:{id:\"minecraft:white_candle\",properties:{candles:\"1\",lit:\"false\"}}}",
			in() + "playsound minecraft:block.candle.extinguish master @a " + flame + " 2 0.8",
			in() + "particle minecraft:smoke " + flame + " 0.02 0.05 0.02 0.01 10 force"));
		for (int t = 66; t < 88; t += 4) {
			schedule(t0 + t, List.of(in() + "particle minecraft:smoke " + s.at(-1.0, 0, 1.1 + (t - 66) * 0.05) + " 0.02 0.1 0.02 0.005 2 force"));
		}
	}

	/** An armor slot holding a piece of black leather armour, as SNBT ({@code chest:{...}}). */
	private static String dyed(String slot, String item) {
		return slot + ":{id:\"minecraft:" + item + "\",count:1,components:{\"minecraft:dyed_color\":" + BLACK_CLOTH + "}}";
	}

	/** Moves an armor stand up or down a little (armor stands can't glide like display entities). */
	private static String nudge(String tag, double dy) {
		return "execute as @e[tag=" + tag + ",limit=1] at @s run tp @s ~ ~" + num(dy) + " ~";
	}

	/** Sets one limb of an armor stand: {@code x} degrees forward (negative raises it). */
	private static String pose(String tag, String limb, double x) {
		return pose(tag, limb, x, 0);
	}

	private static String pose(String tag, String limb, double x, double z) {
		return "data merge entity @e[tag=" + tag + ",limit=1] {Pose:{" + limb + ":[" + num(x) + "f,0f," + num(z) + "f]}}";
	}

	/** A block display with Clocktower's tag and the given ones. */
	private String summonProp(List<String> tags, double[] xyz, String block, double tx, double ty, double tz,
	                          double sx, double sy, double sz, int teleportTicks, String extra) {
		StringBuilder t = new StringBuilder("\"" + TAG + "\"");
		tags.forEach(tag -> t.append(",\"").append(tag).append('"'));
		return in() + "summon minecraft:block_display " + num(xyz[0]) + " " + num(xyz[1]) + " " + num(xyz[2]) + " {Tags:[" + t
			+ "],teleport_duration:" + teleportTicks + ",block_state:" + block
			+ ",transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[" + num(tx) + "f," + num(ty) + "f,"
			+ num(tz) + "f],scale:[" + num(sx) + "f," + num(sy) + "f," + num(sz) + "f]}" + extra + "}";
	}

	@Override
	public void teleport(UUID who, String dimension, double x, double y, double z) {
		run("execute in " + dimension + " run tp " + who + " " + num(x) + " " + num(y) + " " + num(z));
	}

	@Override
	public void teleportToSeat(UUID who, SeatView seat) {
		int index = builtSeats.indexOf(seat.seatId());
		if (!settings.circle().placed() || index < 0) {
			return;
		}
		double[] p = seatPlace(index, builtSeats.size());
		// Just outside the cushion, so the Storyteller doesn't land on the player sitting there.
		double dx = p[0] - settings.circle().x();
		double dz = p[2] - settings.circle().z();
		double length = Math.max(1e-6, Math.hypot(dx, dz));
		teleport(who, settings.circle().dimension(), p[0] + dx / length * 1.2, p[1], p[2] + dz / length * 1.2);
	}

	@Override
	public void clear() {
		removeAll();
		scheduled.clear();
		pendingSeats.clear();
		lastView = null;
	}

	@Override
	public void sound(UUID player, Sound sound) {
		run("execute as " + player + " at @s run playsound " + sound.id + " master @s ~ ~ ~ " + num(sound.volume) + " " + num(sound.pitch));
	}

	@Override
	public void tick() {
		now++;
		while (!scheduled.isEmpty() && scheduled.firstKey() <= now) {
			for (String command : scheduled.pollFirstEntry().getValue()) {
				if (command.startsWith("__seat ")) {
					SeatView seat = pendingSeats.remove(Integer.parseInt(command.substring(7)));
					if (seat != null && built) {
						seat(seat);
					}
				} else {
					run(command);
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
				show(lastView);
			}
		}
	}

	// ---------------------------------------------------------- commands

	private void schedule(int delay, List<String> list) {
		List<String> at = scheduled.computeIfAbsent(now + delay, k -> new ArrayList<>());
		for (String command : list) {
			at.addAll(List.of(command.split("\n")));
		}
	}

	private String in() {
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
