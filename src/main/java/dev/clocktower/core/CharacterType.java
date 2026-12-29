package dev.clocktower.core;

import java.util.Locale;

/**
 * The kinds of character a script can contain. The first five sit in the
 * circle; Fabled and Loric are Storyteller-side characters that change how the
 * game is run and are never assigned to a player.
 */
public enum CharacterType {
	TOWNSFOLK(Team.GOOD, true),
	OUTSIDER(Team.GOOD, true),
	MINION(Team.EVIL, true),
	DEMON(Team.EVIL, true),
	/** Alignment is chosen by the Storyteller, so there is no default team. */
	TRAVELLER(null, true),
	FABLED(null, false),
	LORIC(null, false);

	private final Team defaultTeam;
	private final boolean seatable;

	CharacterType(Team defaultTeam, boolean seatable) {
		this.defaultTeam = defaultTeam;
		this.seatable = seatable;
	}

	/** The team a player with this character starts on, or null when the Storyteller decides. */
	public Team defaultTeam() {
		return defaultTeam;
	}

	/** Whether a player can hold this character. */
	public boolean isSeatable() {
		return seatable;
	}

	/** In a word: "Townsfolk", "Demon". */
	public String displayName() {
		return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
	}

	/** What so many of them are: 1 "Demon", 2 "Demons", 2 "Townsfolk". */
	public String displayName(int count) {
		return count == 1 || this == TOWNSFOLK || !seatable ? displayName() : displayName() + "s";
	}
}
