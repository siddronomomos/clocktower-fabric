package dev.clocktower.server;

import dev.clocktower.core.EndingSeen;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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
 *   <li>the voting clock in the middle ({@link SquareClock}),</li>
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
	private static final double COUNT_HEIGHT = 2.38;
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
	private final Map<Integer, Integer> shownNumbers = new HashMap<>();
	private String shownCentre = "";
	private View lastView;
	private long now;
	/** What the stage does at the ticks to come, by its own count: each tick's in the order it was given. */
	private final TreeMap<Long, List<Runnable>> scheduled = new TreeMap<>();
	/**
	 * Each seat's player as the last show to take them found them: nothing else seats them while a show has them. Kept in
	 * step with the seats the shows playing took.
	 */
	private final Map<Integer, SeatView> pendingSeats = new HashMap<>();
	/** Whether everyone was last sent home (not seated): a show that ends then sends those it took home after them. */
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
				// A show about this seat hasn't reached the moment that changes it: it stays as it is until then.
				continue;
			}
			SeatView before = shown.get(seat.seatId());
			if (before != null && before.alive() != seat.alive()) {
				lookBefore.put(seat.seatId(), before);
				lookChanged.put(seat.seatId(), now);
			}
			drawLook(before, seat);
		}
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

	/** The yaw that looks from a seat at the centre: the way its cushion, its player and their stand-in face. */
	private float facingCentre(int index, int count) {
		return (yawToSeat(index, count) + 180) % 360;
	}

	private void removeAll() {
		run("kill @e[tag=" + GONE + "]");
		allGoes(TAG);
		standIns.clear();
		shown.keySet().removeIf(id -> !keepsLook(id));
		shownNumbers.clear();
		clock.removed();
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
			// Someone watching a show stays a spectator: the show seats them when it ends.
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
			// Someone watching a show goes home when it ends.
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
	 * When the end of the execution being shown is seen, by this stage's ticks: the town waits until then. Not once the
	 * stage is cleared ({@link #clear}): the show is cut, and there is no end left to wait for.
	 */
	private long unseenUntil;
	/** What the scenes just handed over do with the town's view, once it is drawn (in the same call: see {@link #play}). */
	private final List<Runnable> withTheView = new ArrayList<>();
	/** The parts of the end of the game that wait for an execution to be seen ({@link #afterTheExecution}). */
	private final List<Runnable> endWaits = new ArrayList<>();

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

	/** An execution: how it ends is unseen from now until its show gets there; the show plays with the view. */
	private Runnable execution(Scene.Executed executed) {
		Execution show = Execution.of(this, executed.style());
		unseenUntil = Math.max(unseenUntil, now + show.outcomeTicks());
		return () -> show.play(executed.seat(), executed.dies());
	}

	@Override
	public boolean executionUnseen() {
		return now < unseenUntil;
	}

	@Override
	public EndingSeen endingSeen() {
		return ending.seen();
	}

	@Override
	public void revealBegins(List<SeatView> seats, Collection<UUID> audience) {
		afterTheExecution(() -> ending.revealBegins(seats, audience));
	}

	@Override
	public void gameOver(boolean goodWon, Collection<UUID> audience) {
		afterTheExecution(() -> ending.gameOver(goodWon, audience));
	}

	@Override
	public void reveal(List<Reveal> reveals) {
		afterTheExecution(() -> {
			// The tokens are to turn in the grimoires whether or not a show can be played for them: one clock for both.
			long begins = turns.reveal(now, now + ending.untilTokensOut(reveals), reveals);
			ending.reveal(reveals, (int) (begins - now));
		});
	}

	/**
	 * While an execution is being shown, a part of the end of the game waits until a tick before that show ends: it
	 * gives nothing of the execution away, and comes up through nothing of it. A tick before, so that the stand-ins stay
	 * in their chairs and the voting clock stays out of sight.
	 */
	private void afterTheExecution(Runnable part) {
		long ends = playing.stream().filter(show -> Execution.EXEC.equals(show.props)).mapToLong(show -> show.ends).max().orElse(now);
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
	 * A show playing, from when it is handed over until the seats it took are sat in again: the seat it is about (none: the
	 * end of the game, until the game is closed), when it ends, and what it holds of the circle meanwhile.
	 */
	static final class Playing {
		private final SeatView about;
		private final long ends;
		/** Its audience in the circle's order, with what puts each one where it wants them (null: the seat it is about). */
		private final Map<Integer, List<String>> seats = new LinkedHashMap<>();
		/** The seats whose players it took: each is back in their own as it ends, unless another show has them. */
		private final List<Integer> taken = new ArrayList<>();
		/** The seats of the players it has its own figure of: none of them gets a stand-in. */
		private final Set<Integer> figures = new HashSet<>();
		/** Once it has ended, whoever it took and isn't seen again yet; and the seats those of them are in who sat down again. */
		private final Set<UUID> unseen = new LinkedHashSet<>();
		private final Set<Integer> unseenIn = new HashSet<>();
		/** The tag of whatever it puts in the world, which goes at its end ({@link CircleStage#over}). */
		private String props;
		private boolean holdsLook;
		private boolean begun;
		private boolean ended;

		private Playing(SeatView about, long ends) {
			this.about = about;
			this.ends = ends;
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
		return playing.stream().anyMatch(show -> !show.ended && show.seats.containsKey(seatId));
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

	/** Whether a show about this seat hasn't reached the moment that changes it: the seat keeps the look it has. */
	boolean keepsLook(int seatId) {
		return playing.stream().anyMatch(show -> show.holdsLook && show.about.seatId() == seatId);
	}

	/**
	 * A show about this seat plays from {@code from} ticks from now until {@code until}: its player watches it from
	 * where {@code place} puts them, with no stand-in in their seat (the show has its own figure of them), and so does
	 * the circle ({@link #audience}); as it ends they are all back in their seats, and a moment later everyone sees them
	 * there. Until {@code keepsLook} the seat keeps the look it had (its cushion's colour, the pad on its chair, its label):
	 * nobody reads off a cushion what the show hasn't got to yet.
	 */
	Playing begins(SeatView about, int from, int until, int keepsLook, Function<SeatView, List<String>> place) {
		Playing show = audience(new Playing(about, now + until), from, place);
		int id = about.seatId();
		take(show, about);
		schedule(from, place.apply(about));
		cue(until, () -> ended(show));
		cue(until + UNSEEN, () -> seenAgain(show));
		if (built && shown.containsKey(id)) {
			SeatView is = shown.get(id);
			SeatView was = lookBefore.get(id);
			if (was != null && was.alive() != is.alive() && lookChanged.getOrDefault(id, Long.MIN_VALUE) == now) {
				// It changed a moment ago, in this same tick: drawn again as it was, before anyone has seen it.
				drawLook(is, was);
			}
			show.holdsLook = true;
			cue(keepsLook, () -> lookTaken(show));
		}
		return show;
	}

	/**
	 * The end of the game: everyone watches it from where {@code place} puts them, a stand-in in their seat, until the
	 * game is closed. Whoever is at home is brought back for it: nobody is at home any more.
	 */
	void endingWatched(Function<SeatView, List<String>> place) {
		atHome = false;
		audience(new Playing(null, Long.MAX_VALUE), 0, place);
	}

	/**
	 * The circle's audience of a show handed over now: from {@code from} ticks from now a stand-in sits in every seat
	 * but the one the show is about, and its player is a spectator, put where the show wants them ({@code place}: the
	 * commands that do it). While everyone is at home, nobody but the player the show is about: what happens in the
	 * square then is nobody else's to see.
	 */
	private Playing audience(Playing show, int from, Function<SeatView, List<String>> place) {
		playing.add(show);
		cue(from, () -> begun(show));
		if (!built) {
			return show;
		}
		for (SeatView seat : lastView.seats()) {
			int id = seat.seatId();
			boolean about = show.about != null && show.about.seatId() == id;
			if (atHome && !about) {
				continue;
			}
			show.seats.put(id, about ? null : place.apply(seat));
			if (!about) {
				take(show, seat);
			}
		}
		audienceChanged |= !show.seats.isEmpty();
		return show;
	}

	/**
	 * The show takes a seat's player, if it has one. Someone else may have had the seat when an earlier show took it: no
	 * show will seat them again, so they get their game mode back now.
	 */
	private void take(Playing show, SeatView seat) {
		if (seat.player() == null) {
			return;
		}
		show.taken.add(seat.seatId());
		SeatView before = pendingSeats.put(seat.seatId(), seat);
		if (before != null && !before.player().equals(seat.player())) {
			Show.fromSpectator(before.player()).forEach(this::run);
		}
	}

	/**
	 * From {@code delay} ticks from now the end of the game has its own figure of this seat's player there (it reveals
	 * one player after another), until the game is closed: the stand-in makes room.
	 */
	void figureFrom(int delay, int seatId) {
		cue(delay, () -> {
			playing.stream().filter(show -> show.about == null).forEach(show -> show.figures.add(seatId));
			takeStandIn(seatId);
		});
	}

	/**
	 * At its end the show is over: whatever carries its tag ({@code props}) goes, the name over its seat is back unless
	 * another show about that seat is still to end, and so is the voting clock unless another show hides it.
	 */
	void over(Playing show, String props) {
		show.props = props;
		cue((int) (show.ends - now), () -> {
			allGoes(props);
			clock.inSight(true);
			if (playing.stream().noneMatch(other -> !other.ended && other.about != null && other.about.seatId() == show.about.seatId())) {
				run(Show.seatLabel(show.about, true));
			}
		});
	}

	/** In {@code delay} ticks a show puts the voting clock out of sight, until no show playing hides it. */
	void clockOutOfSight(int delay) {
		cue(delay, () -> clock.inSight(false));
	}

	/** A show begins: the seat it is about loses its stand-in, and everyone else is put where it wants them, a stand-in in their seat. */
	private void begun(Playing show) {
		show.begun = true;
		away.addAll(show.seats.keySet());
		show.seats.forEach((id, place) -> {
			if (place == null) {
				show.figures.add(id);
				takeStandIn(id);
			} else {
				putStandIn(id);
				place.forEach(this::run);
			}
		});
	}

	/**
	 * How long after a show its audience still isn't seen. A player's game takes a moment to hear where the others have
	 * gone, and would draw them all where the show's camera was until then.
	 */
	static final int UNSEEN = 3;

	/**
	 * A show ends, and its things go. In that same moment whoever it took is back in their own place and looks out of their
	 * own eyes, unless another show has them. For a moment they are spectators still, whom nobody sees, and whoever sat down
	 * in their seat again has a stand-in there.
	 */
	private void ended(Playing show) {
		show.ended = true;
		show.figures.clear();
		for (int seatId : show.taken) {
			if (playing.stream().noneMatch(other -> !other.ended && other.taken.contains(seatId))) {
				SeatView seat = pendingSeats.remove(seatId);
				show.unseen.add(seat.player());
				if (backInPlace(seat)) {
					show.unseenIn.add(seatId);
				}
			}
		}
		away.removeIf(id -> playing.stream().noneMatch(other -> !other.ended && other.seats.containsKey(id)));
		show.seats.keySet().forEach(this::standInOrNone);
		audienceChanged |= !show.seats.isEmpty();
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

	/** A show has reached the moment that changes its seat: the seat takes the look it has now, unless another show holds it. */
	private void lookTaken(Playing show) {
		show.holdsLook = false;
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
		if (seat == null || !built || !wantsStandIn(seatId) || playing.stream().anyMatch(show -> show.figures.contains(seatId)) || !standIns.add(seatId)) {
			return;
		}
		new Show(this, 0).standInFor(seat).forEach(this::run);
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
		holders.clear();
		removeAll();
		audienceChanged = true;
		atHome = false;
		lastView = null;
	}

	/**
	 * Someone who left during a show they were watching comes back as a spectator. Unless that show is still running,
	 * they get their game mode back at once: the game may have ended, or the server restarted, while they were away.
	 */
	@Override
	public void playerJoined(UUID player) {
		if (!awayInAShow(player)) {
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
		if (built && lastView != null) {
			clock.tick(lastView, now);
		}
		while (!scheduled.isEmpty() && scheduled.firstKey() <= now) {
			scheduled.pollFirstEntry().getValue().forEach(Runnable::run);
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
