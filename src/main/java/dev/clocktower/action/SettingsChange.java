package dev.clocktower.action;

import dev.clocktower.core.GameRuleException;

/**
 * A change to the settings, as the settings screen saves it: a setting left out (null) stays as it is. It holds only
 * what the screen changes, so not where the circle is. Its sections and their parts have the settings file's names:
 * the server puts each value under its name there. Styles and cushion colours are the file's words ("axe",
 * "light_blue").
 */
public record SettingsChange(Vote vote, Day day, Circle circle, Execution execution, NightDeaths nightDeaths, Clock clock) {
	/** The voting clock, in seconds: the hand's move to a player, its stop there, and the countdown before it starts. */
	public record Vote(Double moveSeconds, Double pauseSeconds, Double countdownSeconds) {
	}

	/** The day's parts, in minutes (0 for no limit). */
	public record Day(Double discussionMinutes, Double nominationMinutes) {
	}

	/** The circle's radius (0 fits the players), and the colours of a living and a dead player's cushion. */
	public record Circle(Double radius, String cushion, String deadCushion) {
	}

	/** Whether executions and revivals are shown, and in which style. */
	public record Execution(Boolean animation, String style) {
	}

	/** Whether the night's deaths are shown at dawn by themselves, and in which style. */
	public record NightDeaths(Boolean automatic, String style) {
	}

	/** Whether the clock's hands and hub are drawn, or made of blocks. */
	public record Clock(Boolean drawn) {
	}

	/** A change of the voting clock only. */
	public SettingsChange(Vote vote) {
		this(vote, null, null, null, null, null);
	}

	/** A change of the executions only. */
	public SettingsChange(Execution execution) {
		this(null, null, null, execution, null, null);
	}

	/** A change of the night's deaths only. */
	public SettingsChange(NightDeaths nightDeaths) {
		this(null, null, null, null, nightDeaths, null);
	}

	/**
	 * A number as typed in a box of the settings screen, a comma read as a point. An empty box is left out (null); NaN
	 * and infinities are passed on, for the server to refuse.
	 *
	 * @throws GameRuleException if it isn't a number, saying so in words
	 */
	public static Double number(String text) {
		String typed = text.trim();
		if (typed.isEmpty()) {
			return null;
		}
		try {
			return Double.parseDouble(typed.replace(',', '.'));
		} catch (NumberFormatException e) {
			throw new GameRuleException("Nothing was changed. \"" + typed + "\" isn't a number.");
		}
	}
}
