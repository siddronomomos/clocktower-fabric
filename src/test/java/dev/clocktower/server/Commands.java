package dev.clocktower.server;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The commands a circle ran, in order, each with the tick it ran in: the circle's own count of its ticks, so a command
 * run before its first tick ran in tick 0. It reads as the list of their texts, so a check on a command's text stays a
 * check on its exact text. {@link RecordingStage} ticks it with its circle; a record ticked by two would count every
 * tick twice.
 */
final class Commands extends AbstractList<String> implements Consumer<String> {
	/** Of last night's shows each begins a moment after the one before is over: so long after a death in the night began, or a revival. */
	static final int NEXT_DEATH = NightDeath.NIGHT_END + CircleStage.BETWEEN_SHOWS;
	static final int NEXT_REVIVAL = Revival.REVIVE_END + CircleStage.BETWEEN_SHOWS;

	/** The tags of the clock in the middle of the circle: its two hands, their hub, and the words over them. */
	static final List<String> CLOCK_PARTS = List.of("ct_hand", "ct_hour", "ct_hub", "ct_centre");

	private record Ran(int tick, String text) {
	}

	private final List<Ran> ran = new ArrayList<>();
	private int now;

	/** A tick passes: what runs after this runs in the next tick. */
	void tick() {
		now++;
	}

	/** The tick a command run at this moment is noted in. */
	int now() {
		return now;
	}

	@Override
	public void accept(String command) {
		ran.add(new Ran(now, command));
		modCount++;
	}

	@Override
	public String get(int index) {
		return ran.get(index).text();
	}

	@Override
	public int size() {
		return ran.size();
	}

	/** Forgets what has run, but not the time: what runs next keeps its tick. */
	@Override
	public void clear() {
		ran.clear();
		modCount++;
	}

	/** The tick the first command containing {@code part} ran in, or -1 if none has. */
	int firstTick(String part) {
		for (Ran command : ran) {
			if (command.text().contains(part)) {
				return command.tick();
			}
		}
		return -1;
	}

	/** The commands containing {@code part}, in order. */
	List<String> matching(String part) {
		return stream().filter(c -> c.contains(part)).toList();
	}

	/** The commands that summon something carrying this tag. */
	List<String> summons(String tag) {
		return stream().filter(c -> c.contains("summon") && c.contains("\"" + tag + "\"")).toList();
	}

	/** The commands that sit this player on their cushion, unless they sit on it already. */
	List<String> seating(UUID player) {
		return matching(sitsDown(player));
	}

	/** The steps up (positive) and down by which a figure with this tag was moved, in order. */
	List<Double> steps(String tag) {
		String prefix = "execute as @e[tag=" + tag + ",limit=1] at @s run tp @s ~ ~";
		return stream().filter(c -> c.startsWith(prefix) && c.endsWith(" ~"))
			.map(c -> Double.parseDouble(c.substring(prefix.length(), c.length() - 2))).toList();
	}

	/** How a command that sits this player on their cushion begins: all of it but the cushion. */
	static String sitsDown(UUID player) {
		return "execute as " + player + " unless entity @s[tag=ct_seated] run ride @s mount";
	}

	/** What takes the figures with a tag out of sight (far overhead, and too small to see)... */
	static String whisked(String tag) {
		return "execute as @e[tag=" + tag + ",tag=!ct_leaving] at @s run tp @s ~ ~300 ~";
	}

	/** The same for whichever of a show's figures are still there when everything with its tag is cleared away. */
	static String whiskedAtTheEnd(String tag) {
		return "execute as @e[type=minecraft:mannequin,tag=" + tag + ",tag=!ct_leaving] at @s run tp @s ~ ~300 ~";
	}

	/** ...and what ends them there, a few ticks later. */
	static String gone(String tag) {
		return "kill @e[tag=" + tag + ",tag=ct_leaving]";
	}

	/** What puts the figures with a tag out of sight where they are, and what brings them back. */
	static String sight(String tag, boolean inSight) {
		return "execute as @e[tag=" + tag + "] run data merge entity @s {view_range:" + (inSight ? "1f" : "0f") + "}";
	}

	/** What puts the name over a seat out of sight, and what brings it back. */
	static String nameOver(int seatId, boolean inSight) {
		return sight("ct_label,tag=ct_s" + seatId, inSight);
	}
}
