package dev.clocktower.server;

import java.util.UUID;

/** Delivers lines to one player. Lines for players who aren't online are dropped. */
@FunctionalInterface
public interface Messenger {
	void send(UUID player, Line line);
}
