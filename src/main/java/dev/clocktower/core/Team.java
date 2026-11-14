package dev.clocktower.core;

/** A player's alignment. */
public enum Team {
	GOOD,
	EVIL;

	public String displayName() {
		return this == GOOD ? "good" : "evil";
	}
}
