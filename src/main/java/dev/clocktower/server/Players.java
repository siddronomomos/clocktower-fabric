package dev.clocktower.server;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Who is on the server and where they stand. The Minecraft side provides the
 * real one; tests use a list.
 */
public interface Players {
	/** Nobody is online. */
	Players NONE = new Players() {
		@Override
		public List<Person> online() {
			return List.of();
		}

		@Override
		public Optional<Location> locationOf(UUID id) {
			return Optional.empty();
		}
	};

	record Person(UUID id, String name) {
	}

	record Location(String dimension, double x, double y, double z) {
	}

	/** Everyone online right now. */
	List<Person> online();

	/** Where an online player is standing. */
	Optional<Location> locationOf(UUID id);

	/** The online player with this name, ignoring case. */
	default Optional<Person> named(String name) {
		String wanted = name == null ? "" : name.trim();
		return online().stream().filter(p -> p.name().equalsIgnoreCase(wanted)).findFirst();
	}
}
