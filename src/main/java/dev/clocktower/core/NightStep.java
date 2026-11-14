package dev.clocktower.core;

/**
 * One line of the Storyteller's night sheet.
 *
 * @param position 0-based place in tonight's list
 * @param kind     what kind of step this is
 * @param label    what to show the Storyteller, e.g. "Empath (Alex)"
 * @param roleId   the character that acts, or the marker id for structural steps
 * @param seatId   the seat that wakes, or -1 for steps with no player (Fabled, Dusk, Dawn)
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
}
