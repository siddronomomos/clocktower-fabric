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

	/**
	 * Opens one of the mod's screens for a player who has the client mod: "" their grimoire, "card" the night card
	 * for a seat (the Storyteller's), "ping" the list of players to ping. Players without the mod can ignore it.
	 */
	default void open(UUID player, String screen, int seat) {
	}

	/** The server's character icons, packed by {@link IconPack#pack}. Sent once to each client with the mod. */
	default void icons(UUID player, byte[] packed) {
	}
}
