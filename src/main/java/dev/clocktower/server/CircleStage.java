package dev.clocktower.server;

import dev.clocktower.core.EndingSeen;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The circle in the world, built from vanilla entities with commands:
 * <ul>
 *   <li>a cushion per seat, which the player sits on: Minecraft's own cushion (grey when dead, glowing red when
 *       marked for execution),</li>
 *   <li>a label above each seat (☠ dead, with a vote token once their ghost vote is spent; ⚖ marked for execution;
 *       ✋ hand raised),</li>
 *   <li>a big number over each voter's head once the clock has counted them (1, 2, 3 ...),</li>
 *   <li>the voting clock in the middle ({@link SquareClock}); and while players point at each other, a small hand of it
 *       before the chair of each ({@link PointingHands}),</li>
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
	/** The tag of the text over the middle of the circle: the day, the timer, the nominee or the count. */
	static final String CENTRE = "ct_centre";
	/** The team a marked cushion is in, which makes its glow red. */
	private static final String MARKED_TEAM = "ct_marked";
	/** The count above a voter's head: just over a seated player's head and the top of their chair, below the label. */
	static final double COUNT_HEIGHT = 2.38;
	/** Just above the count, so everyone in the circle can read it without looking up far. */
	private static final double LABEL_HEIGHT = 2.78;
	/** The resource pack recognises the executioner by how its name starts ("Executioner.axe.dies" ...). */
	static final String EXECUTIONER_NAME = "Executioner";

	private final Consumer<String> commands;
	private Settings settings;
	private boolean built;
	private List<Integer> builtSeats = List.of();
	private final Map<Integer, SeatView> shown = new HashMap<>();
	/** Whose each seat is, as it was last drawn: the players who are here. */
	private final Map<Integer, UUID> holders = new HashMap<>();
	/** The voting clock in the middle; its commands go out through {@link #run}, like the circle's own. */
	private final SquareClock clock = new SquareClock(this, this::run);
	private final PointingHands fingers = new PointingHands(this, this::run);
	private final Map<Integer, Integer> shownNumbers = new HashMap<>();
	private String shownCentre = "";
	private View lastView;
	private long now;
	/** What the stage does at the ticks to come, by its own count: each tick's in the order it was given. */
	private final TreeMap<Long, List<Runnable>> scheduled = new TreeMap<>();
	/** Each seat's player as the last show to take them found them: nothing else seats them while a show has them. */
	private final Map<Integer, SeatView> pendingSeats = new LinkedHashMap<>();
	/** Whether everyone was last sent home (not seated): a show that ends then sends those it took home after them. */
	private boolean atHome;

	public CircleStage(Settings settings, Consumer<String> commands) {
		this.settings = Objects.requireNonNull(settings);
		this.commands = Objects.requireNonNull(commands);
	}

	// ------------------------------------------------------------ geometry

	/** Clockwise from north, in radians. */
	static double angle(int index, int count) {
		return 2 * Math.PI * index / count;
	}

	/** Where seat {@code index} of {@code count} is: {x, y, z} of the floor its cushion stands on. */
	double[] seatPlace(int index, int count) {
		return settings.circle().place(index, count);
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
		if (!outcomeUnseen()) {
			// (From now on the town's view says so itself.)
			aheadOfTheView.clear();
		}
		looksBefore = Map.copyOf(shown);
		draw(view);
		// What a scene handed over a moment ago does with the view, now that the seats look as the town sees them.
		List<Runnable> due = List.copyOf(withTheView);
		withTheView.clear();
		due.forEach(Runnable::run);
		looksBefore = Map.of();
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
				// (Laid again with a seat more, or fewer.)
				noteWhoSits();
			}
			build(view);
			// The circle was built again while a show is being watched: the stand-ins sit down again.
			ids.stream().sorted().forEach(this::putStandIn);
			if (again) {
				sitDownAgain(view);
			}
		}
		holders.keySet().retainAll(ids);
		int count = view.seats().size();
		for (int i = 0; i < count; i++) {
			SeatView seat = view.seats().get(i);
			if (!Objects.equals(shownNumbers.get(seat.seatId()), seat.voteNumber())) {
				run(entity("ct_count", seat.seatId()) + " {text:" + countText(seat) + "}");
				shownNumbers.put(seat.seatId(), seat.voteNumber());
			}
			UUID satThere = seat.player() == null ? holders.remove(seat.seatId()) : holders.put(seat.seatId(), seat.player());
			if (satThere != null && !satThere.equals(seat.player())) {
				// The seat has changed hands (a substitute), or was given up, or its player is leaving the server: whoever sat
				// in it gets up. (A cushion takes whoever is put on it, so two of them would be sitting in each other. And
				// Minecraft takes what a player sits on out of the world with them.)
				run("execute as " + satThere + " on vehicle if entity @s[tag=" + SEAT_TAG + ",tag=ct_s" + seat.seatId()
					+ "] run ride " + satThere + " dismount");
			}
			if (keepsLook(seat.seatId())) {
				// A show about this seat hasn't reached the moment that changes it, or is past it while the town's view is still
				// from before: it stays as it is until then.
				continue;
			}
			drawLook(shown.get(seat.seatId()), seat);
		}
		fingers.draw(view);
		clock.handsAway(view.pointing() != null);
		String centre = centreText(view);
		if (!centre.equals(shownCentre)) {
			run("data merge entity @e[type=minecraft:text_display,tag=" + CENTRE + ",limit=1] {text:" + centre + "}");
			shownCentre = centre;
		}
		clock.moveHands(view);
	}

	/** The tag on players who were sitting when the circle was laid again. */
	private static final String RESEAT = "ct_reseat";

	/** The circle is about to be laid again: whoever is sitting now is noted, to sit down again in the new one ({@link #sitDownAgain}). */
	private void noteWhoSits() {
		run("tag @a remove " + RESEAT);
		run("execute as @e[type=minecraft:cushion,tag=" + SEAT_TAG + "] on passengers run tag @s add " + RESEAT);
	}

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
			// (A cushion that has been blown up is laid again as its seat looks by then.)
			boolean hasACushion = !chairsGone.contains(seat.seatId());
			if (hasACushion) {
				run(entity("ct_cushion", seat.seatId()) + " " + cushionData(seat));
			}
			run(entity("ct_pad", seat.seatId()) + " " + padData(seat));
			if (before != null && before.marked() != seat.marked()) {
				for (String part : hasACushion ? List.of("ct_cushion", "ct_pad") : List.of("ct_pad")) {
					run("team " + (seat.marked() ? "join " + MARKED_TEAM : "leave") + " @e[tag=" + part + ",tag=ct_s" + seat.seatId() + "]");
				}
			}
		}
		if (before == null || !label(before).equals(label(seat))) {
			run(entity("ct_label", seat.seatId()) + " {text:" + label(seat) + "}");
		}
		shown.put(seat.seatId(), seat);
	}

	/** How each seat looked before the town's view that is being drawn now: for what was handed over with it ({@link #holdsLook}). */
	private Map<Integer, SeatView> looksBefore = Map.of();

	/** Removes everything and summons the circle for these seats. */
	private void build(View view) {
		removeAll();
		Settings.Circle c = settings.circle();
		int count = view.seats().size();
		// A marked cushion glows red: a cushion's glow takes the colour of its team.
		run("team add " + MARKED_TEAM);
		run("team modify " + MARKED_TEAM + " color red");
		for (int i = 0; i < count; i++) {
			// (A seat that a show keeps as it was is laid again as it was.)
			SeatView seat = shown.getOrDefault(view.seats().get(i).seatId(), view.seats().get(i));
			double[] place = seatPlace(i, count);
			double[] p = {place[0], place[2]};
			double floor = place[1];
			String tags = tagsOf(seat);
			cushion(i, count, seat);
			chair(tags, p[0], floor, p[1], facingCentre(i, count), seat);
			if (seat.marked()) {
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
		chairsGone.forEach(this::takeChair);
		clock.lay(count);
		shownCentre = centreText(view);
		run(in() + "summon minecraft:text_display " + num(c.x()) + " " + num(c.y() + 2.4) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"" + CENTRE + "\"],billboard:\"center\",text:" + shownCentre + "}");
		clock.laid();
		playing.stream().filter(show -> show.about != null && show.figures.contains(show.about.seatId()))
			.forEach(show -> run(Show.seatLabel(show.about, false)));
		built = true;
		builtSeats = view.seats().stream().map(SeatView::seatId).toList();
	}

	/** How the tags of everything that belongs to a seat begin, as entity data. */
	private static String tagsOf(SeatView seat) {
		return "Tags:[\"" + TAG + "\",\"ct_s" + seat.seatId() + "\",";
	}

	/**
	 * Lays a seat's cushion. It is the seat: Minecraft's own, which a player sits on, lying on the seat of its chair.
	 * Nobody can break it or carry it off. (It is told where it is and which block that is in its own data too: Minecraft
	 * checks the one against the other as it reads them, before the command has put it in place, and logs an error for each
	 * cushion otherwise.)
	 */
	private void cushion(int index, int count, SeatView seat) {
		double[] p = seatPlace(index, count);
		double y = p[1] + SEAT_HEIGHT;
		run(in() + "summon minecraft:cushion " + num(p[0]) + " " + num(y) + " " + num(p[2]) + " {" + tagsOf(seat) + "\"ct_cushion\",\"" + SEAT_TAG + "\"],"
			+ "Pos:[" + num(p[0]) + "d," + num(y) + "d," + num(p[2]) + "d],"
			+ "block_pos:[I;" + (int) Math.floor(p[0]) + "," + (int) Math.floor(y) + "," + (int) Math.floor(p[2]) + "],"
			+ "Invulnerable:1b,Rotation:[" + num(facingCentre(index, count)) + "f,0f]," + cushionData(seat).substring(1));
		if (seat.marked()) {
			run("team join " + MARKED_TEAM + " @e[tag=ct_cushion,tag=ct_s" + seat.seatId() + "]");
		}
	}

	// ------------------------------------------------------------ a chair that blows up

	/** The seats without a chair at this moment: a show has blown it up. */
	private final Set<Integer> chairsGone = new HashSet<>();

	/** A show blows up a seat's chair: it is gone, cushion and all, until {@link #chairBack}. */
	void chairGone(int seatId) {
		if (built && builtSeats.contains(seatId) && chairsGone.add(seatId)) {
			takeChair(seatId);
		}
	}

	/** (Its wood is only put out of sight; a cushion can't be, so it goes.) */
	private void takeChair(int seatId) {
		run("execute as @e[tag=ct_chair,tag=ct_s" + seatId + "] run data merge entity @s {view_range:0f}");
		run("kill @e[tag=ct_cushion,tag=ct_s" + seatId + "]");
	}

	/**
	 * In {@code delay} ticks the seat has its chair again, with a cushion that looks as the seat does by then. (Players hear
	 * of a new cushion at once, and of the wood's being in sight a tick later: it is told a tick before.)
	 */
	void chairBack(int seatId, int delay) {
		cue(delay - 1, () -> {
			if (chairsGone.contains(seatId)) {
				run("execute as @e[tag=ct_chair,tag=ct_s" + seatId + "] run data merge entity @s {view_range:1f}");
			}
		});
		cue(delay, () -> {
			int index = builtSeats.indexOf(seatId);
			if (chairsGone.remove(seatId) && built && index >= 0) {
				cushion(index, builtSeats.size(), shown.get(seatId));
			}
		});
	}

	/** The chair's cushions flash white, or have their own colour again. */
	void chairFlashes(int seatId, boolean white) {
		SeatView seat = shown.get(seatId);
		if (built && seat != null && !chairsGone.contains(seatId)) {
			run(entity("ct_cushion", seatId) + " " + (white ? "{color:\"white\"}" : cushionData(seat)));
			run(entity("ct_pad", seatId) + " " + (white ? "{block_state:\"minecraft:white_wool\"}" : padData(seat)));
		}
	}

	/** How far it is from the middle of a seat to the middle of the nearer of its neighbours'. */
	double toTheNextSeat(int seatId) {
		int count = builtSeats.size();
		int index = builtSeats.indexOf(seatId);
		double[] own = seatPlace(index, count);
		double least = Double.MAX_VALUE;
		for (int next : new int[] {(index + 1) % count, (index + count - 1) % count}) {
			double[] place = seatPlace(next, count);
			least = next == index ? least : Math.min(least, Math.hypot(place[0] - own[0], place[2] - own[2]));
		}
		return least;
	}

	/** The yaw that looks from a seat at the centre: the way its cushion, its player and their stand-in face. */
	private float facingCentre(int index, int count) {
		return (yawToSeat(index, count) + 180) % 360;
	}

	private void removeAll() {
		if (!clockStrikes()) {
			// (The hand and what everyone looks through stay when the circle is laid again while it goes round: they don't have the
			// circle's tag. Neither is left otherwise.)
			run("kill @e[tag=" + ClockStrikes.STRIKES + ",tag=!" + TAG + "]");
		}
		run("kill @e[tag=" + GONE + "]");
		allGoes(TAG);
		standIns.clear();
		shown.keySet().removeIf(id -> !keepsLook(id));
		shownNumbers.clear();
		clock.removed();
		fingers.removed();
		shownCentre = "";
		built = false;
		builtSeats = List.of();
	}

	/**
	 * Everything with this tag goes. The body models (stand-ins, the shows' figures) and the crows go without a death scene:
	 * they are out of sight at once, and die there a tick later. Killed where they are, each would topple over, red.
	 */
	private void allGoes(String tag) {
		for (String kind : new String[] {"minecraft:mannequin", "minecraft:parrot"}) {
			Show.whiskedAway("type=" + kind + ",tag=" + tag).forEach(this::run);
			run("execute as @e[type=" + kind + ",tag=" + tag + "] run tag @s add " + GONE);
		}
		run("execute as @e[tag=" + GONE + "] run tag @s remove " + tag);
		run("kill @e[tag=" + tag + "]");
		schedule(1, List.of("execute as @e[tag=" + GONE + "] run data merge entity @s {DeathTime:19s}", "kill @e[tag=" + GONE + "]"));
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
		if (seat.handRaised()) {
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

	static String component(String text, String color, boolean bold) {
		return "{text:\"" + text + "\",color:\"" + color + "\"" + (bold ? ",bold:1b" : "") + "}";
	}

	private static String centreText(View view) {
		ClockView clock = view.clock();
		if (clock != null) {
			if (clock.countdown() > 0) {
				return component(String.valueOf(clock.countdown()), "gold", true);
			}
			return component(clock.secret() ? "Secret vote" : clock.counted() + " vote" + (clock.counted() == 1 ? "" : "s") + " (" + clock.needed() + " needed)",
				"gold", true);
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
			// Someone watching a show stays a spectator: the show seats them when it ends.
			if (seat.player() == null || pendingSeats.containsKey(seat.seatId())) {
				continue;
			}
			// (Whoever has come in the middle of one that has its own figure in their seat sits down there once that has gone.)
			withAFigure(seat.seatId()).ifPresentOrElse(show -> show.sitDownAfter.add(seat.seatId()), () -> seat(seat));
		}
	}

	/** The show that has its own figure of this seat's player, if one does. */
	private Optional<Playing> withAFigure(int seatId) {
		return playing.stream().filter(show -> show.figures.contains(seatId)).findFirst();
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
			if (seat.player() == null || home == null) {
				continue;
			}
			// Someone watching a show, or about to, goes home when it ends. (Not whoever has taken over the seat meanwhile.)
			if (inAShow(seat.seatId()) && pendingSeats.computeIfAbsent(seat.seatId(), id -> seat).player().equals(seat.player())) {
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
			// (Not who is offline, who isn't in the circle, or who watches a show; nor who is back in the middle of one: a
			// stand-in sits in their chair.)
			if (seat.player() != null && builtSeats.contains(seat.seatId()) && !pendingSeats.containsKey(seat.seatId()) && !away.contains(seat.seatId())) {
				sitDown(seat);
			}
		}
	}

	private void seat(SeatView seat) {
		if (!builtSeats.contains(seat.seatId())) {
			return;
		}
		if (playing.stream().noneMatch(show -> show.unseen.contains(seat.player()))) {
			// Someone who left during a show comes back as a spectator: they get their game mode back before they sit. And
			// whoever takes a seat during one is seen in it from now on: the stand-in that sat there makes room.
			Show.fromSpectator(seat.player()).forEach(this::run);
			away.remove(seat.seatId());
			takeStandIn(seat.seatId());
		}
		sitDown(seat);
	}

	/** They sit down on their own cushion, whatever their game mode. */
	private void sitDown(SeatView seat) {
		int count = builtSeats.size();
		int index = builtSeats.indexOf(seat.seatId());
		double[] place = seatPlace(index, count);
		double[] p = {place[0], place[2]};
		String player = seat.player().toString();
		// Whoever sits on their own cushion already stays as they are: nobody is made to get up and sit down again
		// (the view would jump, and "press Shift to get up" would be said again).
		String seatEntity = "@e[type=minecraft:cushion,tag=" + SEAT_TAG + ",tag=ct_s" + seat.seatId() + ",limit=1]";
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
	 * When it is seen what came of the execution being shown, or whom the clock struck, or a revival has its turn, by this
	 * stage's ticks: the town waits until then. Not once the stage is cleared ({@link #clear}): the show is cut, and there is
	 * no end left to wait for.
	 */
	private long unseenUntil;
	/** The seats whose look is ahead of the town's view: their players have been seen to die, or to come back, and it hears of that once all of it is seen. */
	private final Set<Integer> aheadOfTheView = new HashSet<>();
	/** What the scenes just handed over do with the town's view, once it is drawn (in the same call: see {@link #play}). */
	private final List<Runnable> withTheView = new ArrayList<>();
	/** The parts of the end of the game that wait for the shows to be over ({@link #afterTheShows}). */
	private final List<Runnable> endWaits = new ArrayList<>();

	@Override
	public void play(Scene scene) {
		switch (scene) {
			case Scene.Executed executed -> withTheView.add(execution(executed));
			case Scene.Revived revived -> {
				keepFromTheTown(0);
				withTheView.add(() -> revival(revived.seat(), 0));
			}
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
			case Scene.ClockStrikes strikes -> {
				ClockStrikes show = new ClockStrikes(this, strikes.blownUp(), strikes.struck());
				boolean isShown = show.outcomeTicks() > 0;
				if (isShown) {
					keepFromTheTown(show.outcomeTicks());
				}
				withTheView.add(() -> {
					atHome = false;
					if (isShown) {
						inTurn(show.first(), 0, show.ends(), show.ends(), show::play);
					}
				});
			}
			case Scene.LastNight lastNight -> {
				int pause = lastNight.afterAPause() ? NightDeath.DAWN_PAUSE : 0;
				for (Died died : lastNight.deaths()) {
					NightDeath show = NightDeath.of(this, died.style());
					inTurn(died.seat(), pause, NightDeath.NIGHT_END, show.kills, show::play);
				}
				lastNight.revivals().forEach(seat -> revival(seat, pause));
			}
			case Scene.BackInTheSquare back -> {
				seatEveryone(back.seated());
				if (back.lastNight() != null) {
					play(back.lastNight());
				}
			}
			case Scene.EndingTakenBack takenBack -> {
				if (ending.seen() == EndingSeen.NOTHING) {
					endWaits.clear();
					return;
				}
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

	/** An execution: how it ends is unseen from now until its show gets there; the show is handed over with the view. */
	private Runnable execution(Scene.Executed executed) {
		Execution show = Execution.of(this, executed.style());
		int seen = show.outcomeTicks();
		if (seen == 0) {
			return () -> {
			};
		}
		keepFromTheTown(seen);
		return () -> inTurn(executed.seat(), 0, Execution.END, seen, playing -> show.play(playing, executed.dies()));
	}

	/** A revival: their seat stays a dead player's until they sit in it again, alive. */
	private void revival(SeatView seat, int pause) {
		if (settings.executionAnimation()) {
			inTurn(seat, pause, Revival.REVIVE_END, Revival.REVIVE_BACK, new Revival(this)::play);
		}
	}

	/** The town is told nothing of a show handed over now until it is so many ticks into it, in its turn. */
	private void keepFromTheTown(int tick) {
		unseenUntil = Math.max(unseenUntil, now + onceTheShowsAreOver() + tick);
	}

	@Override
	public boolean outcomeUnseen() {
		return now < unseenUntil;
	}

	@Override
	public EndingSeen endingSeen() {
		return ending.seen();
	}

	@Override
	public void revealBegins(List<SeatView> seats, Collection<UUID> audience) {
		afterTheShows(() -> ending.revealBegins(seats, audience));
	}

	@Override
	public void gameOver(boolean goodWon, Collection<UUID> audience) {
		afterTheShows(() -> ending.gameOver(goodWon, audience));
	}

	@Override
	public void reveal(List<Reveal> reveals) {
		afterTheShows(() -> {
			// The tokens are to turn in the grimoires whether or not a show can be played for them: one clock for both.
			long begins = turns.reveal(now, now + ending.untilTokensOut(reveals), reveals);
			ending.reveal(reveals, (int) (begins - now));
		});
	}

	/**
	 * While something is still to be shown, a part of the end of the game waits until a tick before the last of it ends: it
	 * gives nothing of that away, and comes up through nothing of it. A tick before, so that the stand-ins stay in their
	 * chairs and the voting clock stays out of sight.
	 */
	private void afterTheShows(Runnable part) {
		long ends = playing.stream().filter(show -> show.about != null).mapToLong(show -> show.ends).max().orElse(now);
		if (ends - 1 > now) {
			endWaits.add(part);
			cue((int) (ends - 1 - now), () -> {
				if (endWaits.remove(part)) {
					part.run();
				}
			});
		} else {
			part.run();
		}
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

	// ------------------------------------------------------- the shows playing

	/**
	 * A show, from when it is handed over until everyone it took is seen in their seat again: the seat it is about (none: the
	 * end of the game, until the game is closed), when it begins and ends, by the stage's ticks, and what it holds of the
	 * circle meanwhile.
	 */
	static final class Playing {
		private SeatView about;
		private final long begins;
		private final long ends;
		/** Whether the whole circle watches it, though everyone may have gone home before its turn: they were there as it was handed over. */
		private final boolean isForEveryone;
		/** Whether it is still to have its turn: nothing of it is worked out before. */
		private boolean isWaiting = true;
		/** Its audience, and what puts each where it wants them: in the circle's order, and whoever it is about last. */
		private final Map<Integer, List<String>> seats = new LinkedHashMap<>();
		private Function<SeatView, List<String>> place;
		/** The seats of the players it has its own figure of: none of them gets a stand-in. */
		private final Set<Integer> figures = new HashSet<>();
		/** Those of them whose players are here in person, and are to sit down as it ends. */
		private final Set<Integer> sitDownAfter = new LinkedHashSet<>();
		/** Once it has ended, whoever it took and isn't seen again yet; and the seats those of them are in who sat down again. */
		private final Set<UUID> unseen = new LinkedHashSet<>();
		private final Set<Integer> unseenIn = new HashSet<>();
		/** The seats that keep the look they had, each until it is seen what becomes of its player ({@link CircleStage#holdsLook}). */
		private final Set<Integer> holds = new HashSet<>();
		/** The tag of whatever it puts in the world, which goes at its end ({@link CircleStage#over}). */
		private String props;
		private boolean begun;
		private boolean ended;

		private Playing(SeatView about, long begins, long ends, boolean isForEveryone) {
			this.about = about;
			this.begins = begins;
			this.ends = ends;
			this.isForEveryone = isForEveryone;
		}

		/** The seat it is about, as it was when its turn came. */
		SeatView about() {
			return about;
		}
	}

	/** The shows playing, in the order they were handed over. */
	private final List<Playing> playing = new ArrayList<>();
	/** The seats whose players are away: a show has taken them where it wants them, and none has let them go since. */
	private final Set<Integer> away = new HashSet<>();
	/** The seats a stand-in sits in at this moment. */
	private final Set<Integer> standIns = new HashSet<>();
	/** Whether who is in a show has changed since the controller last asked. */
	private boolean audienceChanged;

	@Override
	public boolean inAShow(int seatId) {
		return playing.stream().anyMatch(show -> !show.ended && isFor(show, seatId));
	}

	/** Whether a show has this seat in its audience, or will when its turn comes: while everyone is at home, only the player it is about. */
	private boolean isFor(Playing show, int seatId) {
		return show.isWaiting ? builtSeats.contains(seatId) && (show.isForEveryone || !atHome || show.about.seatId() == seatId) : show.seats.containsKey(seatId);
	}

	@Override
	public boolean takenByAShow(int seatId) {
		return playing.stream().anyMatch(show -> show.begun && !show.ended && show.seats.containsKey(seatId));
	}

	@Override
	public boolean audienceChanged() {
		boolean changed = audienceChanged;
		audienceChanged = false;
		return changed;
	}

	/** Whether a show hasn't reached the moment that changes this seat, or the town's view doesn't say so yet: it keeps the look it has. */
	boolean keepsLook(int seatId) {
		return aheadOfTheView.contains(seatId) || playing.stream().anyMatch(show -> show.holds.contains(seatId));
	}

	/**
	 * A show about this seat's player is handed over. There is one at a time, each with its own camera: it has its turn
	 * {@code pause} ticks from now, or once every show still to be seen is over, if that is later. Until then there is no more
	 * of it than that the circle is in it ({@link #inAShow}), and that the seat keeps its look; everything else is worked out
	 * as its turn comes ({@code play}), with the circle and the players as they are by then.
	 *
	 * @param lasts     how many ticks it takes
	 * @param keepsLook how far into it the seat keeps the look it had ({@link #holdsLook})
	 */
	private void inTurn(SeatView about, int pause, int lasts, int keepsLook, Consumer<Playing> play) {
		if (!builtSeats.contains(about.seatId())) {
			return;
		}
		int wait = Math.max(pause, onceTheShowsAreOver());
		Playing show = new Playing(about, now + wait, now + wait + lasts, !atHome);
		playing.add(show);
		holdsLook(show, about.seatId(), wait + keepsLook);
		if (wait == 0) {
			itsTurn(show, play);
		} else {
			audienceChanged = true;
			cue(wait, () -> itsTurn(show, play));
		}
	}

	private void itsTurn(Playing show, Consumer<Playing> play) {
		show.about = asItIsNow(show.about);
		play.accept(show);
		if (show.isWaiting) {
			// There is nothing of it to see by now (its seat is gone, or the shows were turned off): it is over at once.
			show.isWaiting = false;
			show.holds.clear();
			ended(show);
			nameIsBack(show);
			cue(UNSEEN, () -> seenAgain(show));
		}
	}

	/** The name over the seat of a show that is over is in sight again, unless another show about that seat is still to end. */
	private void nameIsBack(Playing show) {
		if (playing.stream().noneMatch(other -> !other.ended && other.about != null && other.about.seatId() == show.about.seatId())) {
			run(Show.seatLabel(show.about, true));
		}
	}

	/** This seat as the town sees it now, with whoever has it; one that has gone, as it was. */
	SeatView asItIsNow(SeatView seat) {
		return lastView.seats().stream().filter(now -> now.seatId() == seat.seatId()).findFirst().orElse(seat);
	}

	/**
	 * A show begins: everyone watches it from where {@code place} puts them (the commands that do it), as a spectator, with a
	 * stand-in in their seat; but for the player it is about, whom the show has its own figure of. As it ends they are back in
	 * their seats, and a moment later everyone sees them there. While everyone is at home, nobody but that player watches:
	 * what happens in the square then is nobody else's to see.
	 */
	void watched(Playing show, Function<SeatView, List<String>> place) {
		List<SeatView> audience = lastView.seats().stream().filter(seat -> isFor(show, seat.seatId()))
			.sorted(Comparator.comparing(seat -> show.about != null && show.about.seatId() == seat.seatId())).toList();
		show.isWaiting = false;
		show.place = place;
		for (SeatView seat : audience) {
			show.seats.put(seat.seatId(), place.apply(seat));
			take(seat);
		}
		audienceChanged = true;
		cue(0, () -> begun(show));
		if (show.about != null) {
			int ends = (int) (show.ends - now);
			cue(ends, () -> ended(show));
			cue(ends + UNSEEN, () -> seenAgain(show));
		}
	}

	/**
	 * Until {@code until} ticks from now this seat keeps the look it had (its cushion's colour, the pad on its chair, its
	 * label), for a show that has something to tell of its player: nobody reads off a cushion what the show hasn't got to
	 * yet.
	 */
	private void holdsLook(Playing show, int seatId, int until) {
		if (!built || !shown.containsKey(seatId)) {
			return;
		}
		SeatView is = shown.get(seatId);
		SeatView was = looksBefore.get(seatId);
		if (was != null && was.alive() != is.alive()) {
			// It has just changed with the town's view: drawn again as it was, before anyone has seen it.
			drawLook(is, was);
		}
		show.holds.add(seatId);
		cue(until, () -> lookTaken(show, seatId));
	}

	/**
	 * A show has got to this player's death, or has them alive again, or spared: their seat looks like that from now on, and
	 * isn't marked any more. Mostly the town's view says so in this same tick. But it may be told later (of all the deaths of
	 * one show at once, and of whatever others wait behind with those), or another show about them, still to come, holds the
	 * seat's look: then it is drawn here.
	 */
	void seenToBe(int seatId, boolean alive) {
		if (outcomeUnseen()) {
			aheadOfTheView.add(seatId);
		} else if (!keepsLook(seatId)) {
			return;
		}
		SeatView seat = shown.get(seatId);
		if (built && seat != null && (seat.alive() != alive || seat.marked())) {
			drawLook(seat, new SeatView(seatId, seat.player(), seat.name(), alive, seat.ghostVote(), false, false, null));
		}
	}

	/** Whether this seat looks like a living player's. */
	boolean looksAlive(int seatId) {
		return shown.containsKey(seatId) && shown.get(seatId).alive();
	}

	/**
	 * The end of the game: everyone watches it from where {@code place} puts them, a stand-in in their seat, until the
	 * game is closed. Whoever is at home is brought back for it: nobody is at home any more.
	 */
	Playing endingWatched(Function<SeatView, List<String>> place) {
		atHome = false;
		Playing show = new Playing(null, now, Long.MAX_VALUE, true);
		playing.add(show);
		watched(show, place);
		return show;
	}

	/**
	 * A show takes a seat's player, if they are here. (Whoever left in the middle of the show before is in this one too, for
	 * when they are back.) Someone else may have had the seat when that one took it: no show will seat them again, so they get
	 * their game mode back now.
	 */
	private void take(SeatView seat) {
		if (seat.player() == null) {
			return;
		}
		SeatView before = pendingSeats.remove(seat.seatId());
		pendingSeats.put(seat.seatId(), seat);
		if (before != null && !before.player().equals(seat.player())) {
			Show.fromSpectator(before.player()).forEach(this::run);
		}
	}

	/**
	 * From {@code delay} ticks from now a show has its own figure of this seat's player there, until it ends: the stand-in
	 * makes room. (The end of the game reveals one player after another; the clock strikes one after another.)
	 */
	void figureFrom(Playing show, int delay, int seatId) {
		cue(delay, () -> {
			show.figures.add(seatId);
			takeStandIn(seatId);
		});
	}

	/**
	 * At its end the show is over: whatever carries its tag ({@code props}) goes, the name over its seat is back, and so is
	 * the voting clock unless another show hides it, or one that begins in a moment.
	 */
	void over(Playing show, String props) {
		show.props = props;
		cue((int) (show.ends - now), () -> {
			allGoes(props);
			long next = playing.stream().filter(other -> !other.begun).mapToLong(other -> other.begins - now).min().orElse(Long.MAX_VALUE);
			if (next > BETWEEN_SHOWS) {
				clock.inSight(true);
			} else {
				// (Once that one has hidden it.)
				cue((int) next + 1, () -> clock.inSight(true));
			}
			nameIsBack(show);
		});
	}

	/** A show puts the voting clock out of sight, until no show playing hides it. */
	void clockOutOfSight() {
		cue(0, () -> clock.inSight(false));
	}

	/** A show has begun: everyone is put where it wants them, a stand-in in their seat; and none in the seat it is about. */
	private void begun(Playing show) {
		show.begun = true;
		away.addAll(show.seats.keySet());
		show.seats.forEach((id, place) -> {
			if (show.about != null && show.about.seatId() == id) {
				show.figures.add(id);
				takeStandIn(id);
			} else {
				putStandIn(id);
			}
			place.forEach(this::run);
		});
	}

	/**
	 * How long after a show its audience still isn't seen. A player's game takes a moment to hear where the others have
	 * gone, and would draw them all where the show's camera was until then.
	 */
	static final int UNSEEN = 3;

	/**
	 * A show ends, and its things go. In that same moment whoever watched it is back in their own place and looks out of their
	 * own eyes, unless another show takes them in a moment ({@link #staysAway}). For a moment they are spectators still, whom
	 * nobody sees, and whoever sat down in their seat again has a stand-in there.
	 */
	private void ended(Playing show) {
		show.ended = true;
		show.figures.clear();
		for (SeatView seat : List.copyOf(pendingSeats.values())) {
			if (!staysAway(seat.seatId())) {
				pendingSeats.remove(seat.seatId());
				show.unseen.add(seat.player());
				if (backInPlace(seat)) {
					show.unseenIn.add(seat.seatId());
				}
			}
		}
		away.removeIf(id -> !staysAway(id));
		if (built && !atHome) {
			lastView.seats().stream().filter(seat -> show.sitDownAfter.contains(seat.seatId()) && seat.player() != null && !staysAway(seat.seatId())).forEach(this::seat);
		}
		builtSeats.forEach(this::standInOrNone);
		audienceChanged = true;
	}

	/** Whether a show has this seat's player, or another has its turn in a moment: then they stay where they are until it takes them. */
	private boolean staysAway(int seatId) {
		return playing.stream().anyMatch(show -> !show.ended && show.begins - now <= BETWEEN_SHOWS && isFor(show, seatId));
	}

	/** A moment after a show ended whoever it took is seen again, in their own game mode, unless another show has them by now. */
	private void seenAgain(Playing show) {
		playing.remove(show);
		show.unseen.stream().filter(player -> !awayInAShow(player)).forEach(player -> Show.fromSpectator(player).forEach(this::run));
		show.unseenIn.forEach(this::standInOrNone);
	}

	/** Whether a show has this player: one that is still to begin takes them only then. */
	private boolean awayInAShow(UUID player) {
		return pendingSeats.values().stream().anyMatch(seat -> player.equals(seat.player()) && away.contains(seat.seatId()));
	}

	/** A show has reached the moment that changes a seat: it takes the look it has now, unless another show holds it. */
	private void lookTaken(Playing show, int seatId) {
		show.holds.remove(seatId);
		if (built) {
			draw(lastView);
		}
	}

	/**
	 * Whoever a show took from this seat sits down in it again (true), or goes home after everyone. In a seat that changed
	 * hands while it played, whoever holds it by then sits down instead.
	 */
	private boolean backInPlace(SeatView seat) {
		int index = builtSeats.indexOf(seat.seatId());
		if (!built || index < 0) {
			// Their seat is gone (they left the game during the show): there is no cushion for them.
			return false;
		}
		SeatView holds = lastView.seats().get(index);
		Settings.Pos home = atHome ? settings.circle().home(index) : null;
		if (!seat.player().equals(holds.player())) {
			// The seat is someone else's by then, or nobody's (given to a substitute, emptied, its player gone from the
			// server): whoever the show took stays where they are, and whoever holds it sits down. Nobody is sent to its home:
			// who takes a seat while everyone is at home is sent there at once.
			if (holds.player() != null && home == null) {
				seat(holds);
			}
			return false;
		}
		if (home != null) {
			// Everyone went home while they watched: they follow, rather than sit in the circle alone.
			run(in() + "tp " + seat.player() + " " + spot(home));
			return false;
		}
		sitDown(seat);
		return true;
	}

	/** The circle goes while a show has them: they are left where their chair was, or at home with everyone. */
	private void upFromTheirChair(SeatView seat) {
		int index = builtSeats.indexOf(seat.seatId());
		if (!built || index < 0 || !seat.player().equals(lastView.seats().get(index).player())) {
			return;
		}
		Settings.Pos home = atHome ? settings.circle().home(index) : null;
		double[] place = seatPlace(index, builtSeats.size());
		run(in() + "tp " + seat.player() + " " + (home != null ? spot(home)
			: num(place[0]) + " " + num(place[1]) + " " + num(place[2]) + " " + num(facingCentre(index, builtSeats.size())) + " 0"));
	}

	/** Whether the clock's hand is going round, or is about to. */
	private boolean clockStrikes() {
		return playing.stream().anyMatch(show -> ClockStrikes.STRIKES.equals(show.props));
	}

	/** In how many ticks every show handed over by now is over, and a moment has passed (0: there is none). */
	private int onceTheShowsAreOver() {
		long over = playing.stream().filter(show -> show.about != null).mapToLong(show -> show.ends).max().orElse(Long.MIN_VALUE);
		return over < now ? 0 : (int) (over - now) + BETWEEN_SHOWS;
	}

	/** The moment between two shows, one played after the other. */
	static final int BETWEEN_SHOWS = 8;

	/** The seats of the circle whose players are here to watch a show: every seat with a player in it. */
	List<SeatView> playersSeated() {
		if (lastView == null || !built) {
			return List.of();
		}
		return lastView.seats().stream().filter(seat -> seat.player() != null && builtSeats.contains(seat.seatId())).toList();
	}

	/** Whether a stand-in is wanted in this seat: its player is away, or was a moment ago and isn't seen in it yet. */
	private boolean wantsStandIn(int seatId) {
		return away.contains(seatId) || playing.stream().anyMatch(show -> show.unseenIn.contains(seatId));
	}

	/** Sits a stand-in in a seat that wants one, unless one is there or a show has its own figure of its player. */
	private void putStandIn(int seatId) {
		SeatView seat = shown.get(seatId);
		if (seat == null || !built || !wantsStandIn(seatId) || withAFigure(seatId).isPresent() || !standIns.add(seatId)) {
			return;
		}
		new Show(this).standInFor(seat).forEach(this::run);
	}

	private void standInOrNone(int seatId) {
		if (wantsStandIn(seatId)) {
			putStandIn(seatId);
		} else {
			takeStandIn(seatId);
		}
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

	SquareClock clock() {
		return clock;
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
		{"hand", "ui_hand", "Raise or lower your hand", "To speak, to vote or to point"},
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
		// Every show still playing is cut: whoever was watching one stands where their chair was, as everyone does when the
		// circle goes (all of them looked out of the same spot), and gets their game mode back.
		pendingSeats.values().forEach(this::upFromTheirChair);
		Stream.concat(pendingSeats.values().stream().map(SeatView::player), playing.stream().flatMap(show -> show.unseen.stream())).distinct()
			.forEach(player -> Show.fromSpectator(player).forEach(this::run));
		scheduled.clear();
		withTheView.clear();
		endWaits.clear();
		unseenUntil = 0;
		ending.forget();
		turns.clear();
		clock.showsCut();
		pendingSeats.clear();
		playing.clear();
		away.clear();
		aheadOfTheView.clear();
		chairsGone.clear();
		holders.clear();
		removeAll();
		audienceChanged = true;
		atHome = false;
		lastView = null;
	}

	/**
	 * Someone who left during a show they were watching comes back as a spectator. If one is still running they watch it with
	 * everyone; if not, they get their game mode back at once: the game may have ended, or the server restarted, while they
	 * were away.
	 */
	@Override
	public void playerJoined(UUID player) {
		if (!awayInAShow(player)) {
			Show.fromSpectator(player).forEach(this::run);
			return;
		}
		for (Playing show : playing) {
			if (show.begun && !show.ended) {
				pendingSeats.values().stream().filter(seat -> player.equals(seat.player())).flatMap(seat -> show.place.apply(seat).stream()).toList().forEach(this::run);
			}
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
		if (built && lastView != null) {
			clock.tick(lastView, now);
		}
		while (!scheduled.isEmpty() && scheduled.firstKey() <= now) {
			scheduled.pollFirstEntry().getValue().forEach(Runnable::run);
		}
		if (now > unseenUntil && !aheadOfTheView.isEmpty()) {
			// The town has been told by now. (Its view may be what it was before: somebody put right quietly meanwhile.)
			aheadOfTheView.clear();
			draw(lastView);
		}
	}

	@Override
	public void settingsChanged(Settings newSettings) {
		boolean moved = !newSettings.circle().equals(settings.circle()) || clock.looksOtherwise(newSettings);
		settings = newSettings;
		if (moved) {
			// (With everyone at home nobody is sat down in the circle.)
			boolean again = built && !atHome;
			if (again) {
				noteWhoSits();
			}
			removeAll();
			if (lastView != null) {
				draw(lastView);
				if (again) {
					sitDownAgain(lastView);
				}
			}
		}
	}

	// ---------------------------------------------------------- commands

	void schedule(int delay, List<String> commands) {
		commands.forEach(command -> cue(delay, () -> run(command)));
	}

	void cue(int delay, Runnable cue) {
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
