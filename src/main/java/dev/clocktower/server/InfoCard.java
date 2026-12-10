package dev.clocktower.server;

import java.util.Locale;
import java.util.Optional;

/**
 * Generic cards the Storyteller shows a woken player, so any character
 * (including custom ones the mod knows nothing about) can be run by hand.
 * Each card has a title; the Storyteller adds players, characters or text.
 */
public enum InfoCard {
	USE_YOUR_ABILITY("Use your ability?"),
	MAKE_A_CHOICE("Make a choice"),
	NOT_IN_PLAY("These characters are not in play"),
	THIS_IS_THE_DEMON("This is the Demon"),
	THESE_ARE_YOUR_MINIONS("These are your Minions"),
	YOU_ARE("You are"),
	THIS_PLAYER_IS("This player is"),
	THIS_CHARACTER_SELECTED_YOU("This character selected you"),
	YOU_LEARN("You learn"),
	CHOOSE_A_PLAYER("Choose a player"),
	CHOOSE_A_CHARACTER("Choose a character"),
	YOUR_ALIGNMENT("Your alignment is"),
	CUSTOM("");

	private final String title;

	InfoCard(String title) {
		this.title = title;
	}

	public String title() {
		return title;
	}

	/** Whether the card asks the player something, and tells them nothing: the Storyteller waits for their answer. */
	public boolean asks() {
		return switch (this) {
			case USE_YOUR_ABILITY, MAKE_A_CHOICE, CHOOSE_A_PLAYER, CHOOSE_A_CHARACTER -> true;
			default -> false;
		};
	}

	/** The id used in commands and network messages, e.g. {@code this_is_the_demon}. */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static Optional<InfoCard> byId(String id) {
		for (InfoCard card : values()) {
			if (card.id().equalsIgnoreCase(id) || card.name().replace("_", "").equalsIgnoreCase(id)) {
				return Optional.of(card);
			}
		}
		return Optional.empty();
	}
}
