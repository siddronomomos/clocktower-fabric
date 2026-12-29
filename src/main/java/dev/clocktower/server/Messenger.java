package dev.clocktower.server;

import dev.clocktower.snapshot.Snapshot;
import java.util.UUID;

/** Delivers output to one player. Anything for players who aren't online is dropped. */
@FunctionalInterface
public interface Messenger {
	/** A chat line (or card). */
	void send(UUID player, Line line);

	/**
	 * Puts a card on a player's screen for something they have been told in the chat already, so that it isn't
	 * written there a second time. With nothing better to show it with, it is a card's line.
	 */
	default void card(UUID player, String title, String detail) {
		send(player, Line.card(title, detail));
	}

	/**
	 * The player's latest state (see {@link Snapshots}), for the grimoire screens. Players without the client mod can
	 * ignore it.
	 */
	default void state(UUID player, Snapshot state) {
	}

	/**
	 * Opens one of the mod's screens for a player who has the client mod: "" their grimoire, "message" the message to the
	 * player in a seat (the Storyteller's), "cards" the player's own night cards, "ping" the list of players to ping.
	 * "sent" opens none: the message or answer they put together has been taken. Players without the mod can ignore it.
	 */
	default void open(UUID player, String screen, int seat) {
	}

	/** Whether a player's game has the mod, and so its screens. */
	default boolean hasScreens(UUID player) {
		return true;
	}

	/**
	 * The sky as this player is to see it: the time of day, in ticks of the overworld's clock (6000 is noon, 18000
	 * midnight), and how far it goes each tick. The world's own time stays as it is.
	 */
	default void sky(UUID player, double time, double perTick) {
	}

	/** The player sees the world's own sky again. */
	default void worldSky(UUID player) {
	}

	/** The server's character icons, packed by {@link IconPack#pack}. Sent once to each client with the mod. */
	default void icons(UUID player, byte[] packed) {
	}
}
