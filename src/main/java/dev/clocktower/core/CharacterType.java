package dev.clocktower.core;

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

	/** Whether this type counts toward the Townsfolk/Outsider/Minion/Demon setup numbers. */
	public boolean countsTowardDistribution() {
		return seatable && this != TRAVELLER;
	}
}
