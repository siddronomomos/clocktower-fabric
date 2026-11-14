package dev.clocktower.server;

/**
 * One piece of output for a player, independent of Minecraft. The Minecraft
 * layer turns it into styled chat (or, for {@link Kind#CARD}, an on-screen card).
 *
 * @param kind         how to style it
 * @param text         the text (for a card, its title)
 * @param clickCommand a command to run when clicked, or null
 * @param suggest      true to put the command in the chat box instead of running it
 * @param hover        hover text, or null
 * @param detail       for a card, the line under the title (players, characters, ...); otherwise null
 */
public record Line(Kind kind, String text, String clickCommand, boolean suggest, String hover, String detail) {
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
		/** A rule warning the Storyteller can override. */
		WARNING,
		/** A heading. */
		HEADER,
		/** An info card shown to a woken player (title + detail). */
		CARD
	}

	public static Line of(Kind kind, String text) {
		return new Line(kind, text, null, false, null, null);
	}

	public static Line card(String title, String detail) {
		return new Line(Kind.CARD, title, null, false, null, detail);
	}

	/** Clicking runs the command. */
	public Line runs(String command, String hoverText) {
		return new Line(kind, text, command, false, hoverText, detail);
	}

	/** Clicking puts the command in the chat box to finish typing. */
	public Line suggests(String command, String hoverText) {
		return new Line(kind, text, command, true, hoverText, detail);
	}
}
