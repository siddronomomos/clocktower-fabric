package dev.clocktower.server;

/**
 * One line of chat output, independent of Minecraft. The Minecraft layer turns
 * it into a styled chat component.
 *
 * @param kind         how to style it
 * @param text         the text
 * @param clickCommand a command to run when clicked, or null
 * @param suggest      true to put the command in the chat box instead of running it
 * @param hover        hover text, or null
 */
public record Line(Kind kind, String text, String clickCommand, boolean suggest, String hover) {
	public enum Kind {
		/** Something everyone in the game hears. */
		PUBLIC,
		/** Private information for this player. */
		PRIVATE,
		/** Storyteller-only information. */
		STORYTELLER,
		/** A reply to a command. */
		FEEDBACK,
		/** A command was refused. */
		ERROR,
		/** A heading. */
		HEADER
	}

	public static Line of(Kind kind, String text) {
		return new Line(kind, text, null, false, null);
	}

	/** Clicking runs the command. */
	public Line runs(String command, String hoverText) {
		return new Line(kind, text, command, false, hoverText);
	}

	/** Clicking puts the command in the chat box to finish typing. */
	public Line suggests(String command, String hoverText) {
		return new Line(kind, text, command, true, hoverText);
	}
}
