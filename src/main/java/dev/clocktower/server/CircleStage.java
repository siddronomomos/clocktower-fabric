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
 *   <li>a clock hand and a text in the middle.</li>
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
	/** The hand lies on the floor like a clock face, so the centre stays free for executions. */
	private static final double HAND_HEIGHT = 0.02;
	/** Just above a seated player's head, so everyone in the circle can read it without looking up. */
	private static final double LABEL_HEIGHT = 2.1;
	private static final int MAX_TELEPORT_TICKS = 59;
	private static final int MARKED_GLOW = 0xFF3030;

	private final Consumer<String> commands;
	private Settings settings;
	private boolean built;
	private List<Integer> builtSeats = List.of();
	private final Map<Integer, SeatView> shown = new HashMap<>();
	private ClockView shownClock;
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

	/** The yaw that faces from the centre towards a seat (Minecraft: 0 = south, 180 = north). */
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
			shown.put(seat.seatId(), seat);
		}
		String centre = centreText(view);
		if (!centre.equals(shownCentre)) {
			run("data merge entity @e[type=minecraft:text_display,tag=ct_centre,limit=1] {text:" + centre + "}");
			shownCentre = centre;
		}
		moveHand(view);
	}

	private void moveHand(View view) {
		ClockView clock = view.clock();
		if (Objects.equals(clock, shownClock)) {
			return;
		}
		ClockView before = shownClock;
		shownClock = clock;
		if (clock == null) {
			return;
		}
		boolean started = clock.countdown() == 0;
		if (before != null && before.toSeat() == clock.toSeat() && (before.countdown() == 0) == started) {
			return;
		}
		int count = view.seats().size();
		int to = indexOf(view, clock.toSeat());
		if (to < 0) {
			return;
		}
		boolean moving = started && before != null;
		int duration = moving ? Math.min(MAX_TELEPORT_TICKS, clock.ticks()) : 0;
		Settings.Circle c = settings.circle();
		run("data merge entity @e[tag=ct_hand,limit=1] {teleport_duration:" + duration + "}");
		run(in() + "tp @e[tag=ct_hand,limit=1] " + num(c.x()) + " " + num(c.y() + HAND_HEIGHT) + " " + num(c.z()) + " "
			+ num(yawTowards(to, count)) + " 0");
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
			double[] p = seatPosition(i, count);
			String tags = "Tags:[\"" + TAG + "\",\"ct_s" + seat.seatId() + "\",";
			run(in() + "summon minecraft:block_display " + num(p[0]) + " " + num(c.y()) + " " + num(p[1]) + " {" + tags + "\"ct_cushion\"],"
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.4f,0f,-0.4f],"
				+ "scale:[0.8f," + num(CUSHION_HEIGHT) + "f,0.8f]}," + cushionData(seat).substring(1));
			float facing = (yawTowards(i, count) + 180) % 360;
			run(in() + "summon minecraft:item_display " + num(p[0]) + " " + num(c.y() + CUSHION_HEIGHT) + " " + num(p[1])
				+ " {" + tags + "\"ct_seat\"],Rotation:[" + num(facing) + "f,0f]}");
			run(in() + "summon minecraft:text_display " + num(p[0]) + " " + num(c.y() + LABEL_HEIGHT) + " " + num(p[1])
				+ " {" + tags + "\"ct_label\"],billboard:\"center\",background:0,shadow:1b,text:" + label(seat) + "}");
			shown.put(seat.seatId(), seat);
		}
		double handLength = Math.max(1.0, c.radiusFor(count) - 1.0);
		run(in() + "summon minecraft:block_display " + num(c.x()) + " " + num(c.y() + HAND_HEIGHT) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hand\"],Rotation:[180f,0f],block_state:\"minecraft:gold_block\","
			+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.07f,0f,0f],"
			+ "scale:[0.14f,0.06f," + num(handLength) + "f]}}");
		run(in() + "summon minecraft:block_display " + num(c.x()) + " " + num(c.y()) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_hub\"],block_state:\"minecraft:gold_block\","
			+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.15f,0f,-0.15f],"
			+ "scale:[0.3f,0.12f,0.3f]}}");
		shownCentre = centreText(view);
		run(in() + "summon minecraft:text_display " + num(c.x()) + " " + num(c.y() + 2.4) + " " + num(c.z())
			+ " {Tags:[\"" + TAG + "\",\"ct_centre\"],billboard:\"center\",text:" + shownCentre + "}");
		shownClock = null;
		built = true;
		builtSeats = view.seats().stream().map(SeatView::seatId).toList();
	}

	private void removeAll() {
		run("kill @e[tag=" + TAG + "]");
		shown.clear();
		shownClock = null;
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
		if (seat.voteCounted()) {
			parts.add(component("✋ Vote counted", "green", true));
		} else if (seat.handRaised()) {
			parts.add(component("✋ Hand raised", "yellow", true));
		}
		if (parts.isEmpty()) {
			return "\"\"";
		}
		return "{text:\"\",extra:[" + String.join(",{text:\"\\n\"},", parts) + "]}";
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
			double[] p = seatPosition(index, builtSeats.size());
			String player = seat.player().toString();
			String seatEntity = "@e[type=minecraft:item_display,tag=ct_seat,tag=ct_s" + seat.seatId() + ",limit=1]";
			String standing = "execute as " + player + " unless entity @s[tag=ct_seated] ";
			run("tag " + player + " remove ct_seated");
			run("execute as " + seatEntity + " on passengers run tag @s add ct_seated");
			run(standing + "run ride @s dismount");
			run(standing + "in " + settings.circle().dimension() + " run tp @s " + num(p[0]) + " "
				+ num(settings.circle().y() + CUSHION_HEIGHT) + " " + num(p[1]));
			run(standing + "run ride @s mount " + seatEntity);
		}
	}

	private void seat(SeatView seat) {
		int count = builtSeats.size();
		int index = builtSeats.indexOf(seat.seatId());
		if (index < 0) {
			return;
		}
		double[] p = seatPosition(index, count);
		String player = seat.player().toString();
		run("ride " + player + " dismount");
		run(in() + "tp " + player + " " + num(p[0]) + " " + num(settings.circle().y() + CUSHION_HEIGHT) + " " + num(p[1]));
		run("ride " + player + " mount @e[type=minecraft:item_display,tag=ct_seat,tag=ct_s" + seat.seatId() + ",limit=1]");
	}

	/**
	 * The executed player is brought to the centre. An iron cage drops over them, a
	 * bell tolls three times, then soul fire (dies) or a totem (survives), and the
	 * cage lifts and they go back to their cushion.
	 */
	@Override
	public void execution(SeatView seat, boolean dies) {
		Settings.Circle c = settings.circle();
		if (!c.placed() || !settings.executionAnimation()) {
			return;
		}
		String x = num(c.x());
		String y = num(c.y());
		String z = num(c.z());
		String at = x + " " + y + " " + z;
		List<String> start = new ArrayList<>();
		if (seat.player() != null) {
			start.add("ride " + seat.player() + " dismount");
			start.add(in() + "tp " + seat.player() + " " + x + " " + y + " " + z);
		}
		double[][] sides = {{-0.6, 0, 1}, {0.6, 0, 1}, {0, -0.6, 0}, {0, 0.6, 0}};
		for (double[] side : sides) {
			String props = side[2] == 1 ? "north:\"true\",south:\"true\"" : "east:\"true\",west:\"true\"";
			start.add(in() + "summon minecraft:block_display " + num(c.x() + side[0]) + " " + num(c.y() + 6) + " "
				+ num(c.z() + side[1]) + " {Tags:[\"" + TAG + "\",\"ct_cage\"],teleport_duration:20,"
				+ "block_state:{id:\"minecraft:iron_bars\",properties:{" + props + "}},"
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[-0.5f,0f,-0.5f],"
				+ "scale:[1f,2.2f,1f]}}");
		}
		start.add(in() + "playsound minecraft:block.bell.resonate master @a " + at + " 2 0.6");
		schedule(0, start);
		schedule(2, List.of("execute as @e[tag=ct_cage] at @s run tp @s ~ ~-6 ~"));
		schedule(22, List.of(in() + "playsound minecraft:block.iron_door.close master @a " + at + " 2 0.5",
			in() + "playsound minecraft:block.chain.place master @a " + at + " 2 0.6"));
		for (int toll = 0; toll < 3; toll++) {
			schedule(32 + toll * 20, List.of(in() + "playsound minecraft:block.bell.use master @a " + at + " 3 0.5"));
		}
		String px = x;
		String py = num(c.y() + 1);
		if (dies) {
			schedule(94, List.of(
				in() + "particle minecraft:soul_fire_flame " + px + " " + py + " " + z + " 0.3 0.7 0.3 0.02 60 force",
				in() + "particle minecraft:large_smoke " + px + " " + py + " " + z + " 0.3 0.7 0.3 0.01 30 force",
				in() + "playsound minecraft:entity.wither.ambient master @a " + at + " 2 0.6"));
		} else {
			schedule(94, List.of(
				in() + "particle minecraft:totem_of_undying " + px + " " + py + " " + z + " 0.3 0.7 0.3 0.4 80 force",
				in() + "playsound minecraft:item.totem.use master @a " + at + " 1.5 1"));
		}
		schedule(120, List.of("execute as @e[tag=ct_cage] at @s run tp @s ~ ~6 ~"));
		schedule(142, List.of("kill @e[tag=ct_cage]"));
		if (seat.player() != null) {
			scheduled.computeIfAbsent(now + 143, k -> new ArrayList<>()).add("__seat " + seat.seatId());
			pendingSeats.put(seat.seatId(), seat);
		}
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
		boolean moved = !newSettings.circle().equals(settings.circle());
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
		scheduled.computeIfAbsent(now + delay, k -> new ArrayList<>()).addAll(list);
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
