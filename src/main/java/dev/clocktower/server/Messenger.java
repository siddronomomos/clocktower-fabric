package dev.clocktower.server;

import java.util.UUID;

/** Delivers output to one player. Anything for players who aren't online is dropped. */
@FunctionalInterface
public interface Messenger {
	/** A chat line (or card). */
	void send(UUID player, Line line);

	/**
	 * The player's latest grimoire state as JSON (see {@link Snapshots}), for the
	 * grimoire screens. Players without the client mod can ignore it.
	 */
	default void state(UUID player, String json) {
	}
}
