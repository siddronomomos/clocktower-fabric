package dev.clocktower.core;

import java.util.Locale;

/**
 * One line of the Storyteller's night sheet.
 *
 * @param position 0-based place in tonight's list
 * @param kind     what kind of step this is
 * @param label    what to show the Storyteller, e.g. "Empath (Alex)"
 * @param roleId   the character that acts, or the marker id for structural steps
 * @param seatId   the seat that wakes, or -1 for steps with no player (Fabled, Lil' Monsta, Dusk, Dawn)
 * @param seatDead true if that seat's player is dead; the Storyteller decides whether they still act
 * @param reminder the Storyteller prompt for this step
 */
public record NightStep(int position, Kind kind, String label, String roleId, int seatId, boolean seatDead, String reminder) {
	public enum Kind {
		DUSK,
		MINION_INFO,
		DEMON_INFO,
		CHARACTER,
		DAWN
	}

	/**
	 * The step's id tonight, the same each time tonight's order is built: its kind, seat and character
	 * ("character:3:imp"). No two steps share one, not even two Fabled; a player told a new character in the night has
	 * a new step.
	 */
	public String key() {
		return key(kind, seatId, roleId);
	}

	/** The id of a player's step as this character (see {@link #key()}). */
	public static String characterKey(int seatId, String roleId) {
		return key(Kind.CHARACTER, seatId, roleId);
	}

	/** The character in a character's step's id (see {@link #key()}). */
	public static String characterIn(String key) {
		return key.substring(key.lastIndexOf(':') + 1);
	}

	private static String key(Kind kind, int seatId, String roleId) {
		return kind.name().toLowerCase(Locale.ROOT) + ":" + seatId + ":" + roleId;
	}
}
