package dev.clocktower.action;

/**
 * The settings that are numbers: each with where the settings file has it, what its box on the settings screen is
 * called, and the numbers it can be. The settings screen and the server both ask here, so they never refuse differently.
 */
public enum NumberSetting {
	MOVE_SECONDS("vote", "moveSeconds", "Move to a player (s)", 0.1, 10),
	PAUSE_SECONDS("vote", "pauseSeconds", "Stop at a player (s)", 0, 10),
	COUNTDOWN_SECONDS("vote", "countdownSeconds", "Countdown (s)", 0, 10),
	DISCUSSION_MINUTES("day", "discussionMinutes", "Discussion", 0, 60),
	NOMINATION_MINUTES("day", "nominationMinutes", "Nominations", 0, 60),
	RADIUS("circle", "radius", "Radius (0 = fit)", 0, 64);

	private final String section;
	private final String key;
	private final String label;
	private final Range range;

	NumberSetting(String section, String key, String label, double from, double to) {
		this.section = section;
		this.key = key;
		this.label = label;
		this.range = new Range(from, to);
	}

	/** The section of the settings file it is in. */
	public String section() {
		return section;
	}

	/** Its name in that section. */
	public String key() {
		return key;
	}

	/** What its box is called on the settings screen. */
	public String label() {
		return label;
	}

	/** The numbers it can be. */
	public Range range() {
		return range;
	}

	/** Whether a Save takes what is typed in its box: a number in its range, or nothing, which leaves it as it is. */
	public boolean takes(String typed) {
		Double number = SettingsChange.number(typed);
		return number == null || range.holds(number);
	}

	/** The numbers a setting can be: from one number to another, both of them included. NaN and the infinities never are. */
	public record Range(double from, double to) {
		public boolean holds(double number) {
			return number >= from && number <= to;
		}

		/** What is said of a number that isn't in it: "must be a number from 0.1 to 10". */
		public String rule() {
			return "must be a number from " + words(from) + " to " + words(to);
		}
	}

	/** A number as it is written in a sentence: 3 or 0.6, a whole one without its point. */
	public static String words(double number) {
		return number == Math.rint(number) ? String.valueOf((long) number) : String.valueOf(number);
	}
}
