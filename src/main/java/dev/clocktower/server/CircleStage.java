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
	static final double CUSHION_HEIGHT = 0.25;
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
	/** The resource pack recognises the executioner by how its name starts ("Executioner.axe.dies" ...). */
	static final String EXECUTIONER_NAME = "Executioner";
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
		atHome = false;
		for (SeatView seat : seats) {
			// Someone watching a show about themselves stays a spectator: the show seats them when it ends.
			if (seat.player() != null && !pendingSeats.containsKey(seat.seatId())) {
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
		// Someone who left during a show comes back as a spectator: they get their game mode back before they sit.
		Shows.fromSpectator(seat.player()).forEach(this::run);
		run("ride " + player + " dismount");
		run(in() + "tp " + player + " " + num(p[0]) + " " + num(place[1] + CUSHION_HEIGHT) + " " + num(p[1]));
		run("ride " + player + " mount @e[type=minecraft:item_display,tag=ct_seat,tag=ct_s" + seat.seatId() + ",limit=1]");
	}

	// ------------------------------------------------------------ shows

	/**
	 * The resource pack recognises the figures of the shows by these names. The reaper, the angel and a soul are
	 * drawn with the player model, so their names have a dot in them: no player can be called that. A crow is a parrot.
	 */
	static final String REAPER_NAME = "ct.reaper";
	static final String ANGEL_NAME = "ct.angel";
	static final String SOUL_NAME = "ct.soul";
	static final String CROW_NAME = "Crow";

	/** Executions, deaths in the night and revivals: see {@link Shows}. */
	private final Shows shows = new Shows(this);

	@Override
	public void execution(SeatView seat, boolean dies, ExecutionStyle style) {
		shows.execution(seat, dies, style);
	}

	@Override
	public void nightDeath(SeatView seat, NightDeathStyle style, int delay) {
		shows.nightDeath(seat, style, delay);
	}

	@Override
	public void revive(SeatView seat) {
		shows.revive(seat);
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
		scheduled.computeIfAbsent(now + delay, k -> new ArrayList<>()).add("__seat " + seat.seatId());
		pendingSeats.put(seat.seatId(), seat);
		// Shows about the same player may overlap (revived, then executed at once): only the last one seats them.
		pendingShows.merge(seat.seatId(), 1, Integer::sum);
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
		// A show cut short by the end of the game: whoever was watching their own gets their game mode back.
		for (SeatView seat : pendingSeats.values()) {
			Shows.fromSpectator(seat.player()).forEach(this::run);
		}
		removeAll();
		scheduled.clear();
		pendingSeats.clear();
		pendingShows.clear();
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
			Shows.fromSpectator(player).forEach(this::run);
		}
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
					int id = Integer.parseInt(command.substring(7));
					if (pendingShows.merge(id, -1, Integer::sum) > 0) {
						continue; // another show about them is still running
					}
					pendingShows.remove(id);
					SeatView seat = pendingSeats.remove(id);
					if (seat == null) {
						continue;
					}
					int index = builtSeats.indexOf(id);
					Settings.Pos home = atHome && index >= 0 ? settings.circle().home(index) : null;
					if (home != null) {
						// Everyone went home while they watched: they follow, rather than sit in the circle alone.
						Shows.fromSpectator(seat.player()).forEach(this::run);
						run(in() + "tp " + seat.player() + " " + num(home.x()) + " " + num(home.y()) + " " + num(home.z()));
					} else if (built && index >= 0) {
						seat(seat);
					} else {
						// Their seat is gone (they left the game during the show): no cushion, but still their game mode.
						Shows.fromSpectator(seat.player()).forEach(this::run);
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

	void schedule(int delay, List<String> list) {
		List<String> at = scheduled.computeIfAbsent(now + delay, k -> new ArrayList<>());
		for (String command : list) {
			at.addAll(List.of(command.split("\n")));
		}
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
