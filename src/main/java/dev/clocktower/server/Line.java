package dev.clocktower.server;

import java.util.ArrayList;
import java.util.List;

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
 * @param buttons      buttons after the text ("[TP] [Message]"), each running a command of its own; usually none
 */
public record Line(Kind kind, String text, String clickCommand, boolean suggest, String hover, String detail, List<Button> buttons) {
	/** A button at the end of a chat line: clicking it runs a command. */
	public record Button(String label, String command, String hover) {
	}

	public Line(Kind kind, String text, String clickCommand, boolean suggest, String hover, String detail) {
		this(kind, text, clickCommand, suggest, hover, detail, List.of());
	}

	public Line {
		buttons = List.copyOf(buttons);
	}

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
		return new Line(kind, text, command, false, hoverText, detail, buttons);
	}

	/** The same line with one more button after its text. */
	public Line button(String label, String command, String hoverText) {
		List<Button> all = new ArrayList<>(buttons);
		all.add(new Button(label, command, hoverText));
		return new Line(kind, text, clickCommand, suggest, hover, detail, all);
	}

	/** Clicking puts the command in the chat box to finish typing. */
	public Line suggests(String command, String hoverText) {
		return new Line(kind, text, command, true, hoverText, detail);
	}
}
