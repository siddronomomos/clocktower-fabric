package dev.clocktower.grimoire;

import dev.clocktower.snapshot.Snapshot;

/** What the clicks and keys in a grimoire may do, decided from the state it is drawn from. */
public final class Gestures {
	private Gestures() {
	}

	/**
	 * Whether this grimoire is only looked at: the Grimoire the Storyteller is showing a player whose character looks
	 * at it. It is drawn as the Storyteller's own is, but nothing in it answers a click or a key that would change the
	 * game.
	 */
	public static boolean lookOnly(Snapshot state) {
		return state instanceof Snapshot.ShownGrimoire;
	}
}
