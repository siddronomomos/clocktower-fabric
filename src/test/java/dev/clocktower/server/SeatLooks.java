package dev.clocktower.server;

import java.util.List;

/** How a seat of the circle was last drawn, read from the commands the circle ran (in the default colours). */
final class SeatLooks {
	static final String ALIVE = "{color:\"red\",Glowing:0b}";
	/** Alive, and marked for execution: the cushion glows. */
	static final String MARKED = "{color:\"red\",Glowing:1b}";
	static final String DEAD = "{color:\"gray\",Glowing:0b}";

	private SeatLooks() {
	}

	/** The look the seat's cushion was last given, or "" if it was given none. */
	static String cushion(List<String> commands, int seat) {
		String drawn = "data merge entity @e[tag=ct_cushion,tag=ct_s" + seat + ",limit=1] ";
		return commands.stream().filter(c -> c.startsWith(drawn)).map(c -> c.substring(drawn.length())).reduce((a, b) -> b).orElse("");
	}
}
