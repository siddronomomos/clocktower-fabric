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

	/**
	 * Where someone stands, the way they look ({@code yaw}: Minecraft's, 0 south, 90 west, 180 north, 270 east; and
	 * {@code pitch}, how far down), and how high their eyes are over their feet right now (lower when they sneak, crawl or
	 * lie in bed).
	 */
	record Location(String dimension, double x, double y, double z, float yaw, float pitch, double eyes) {
		/** How high a standing person's eyes are. */
		public static final double STANDING_EYES = 1.62;

		public Location(String dimension, double x, double y, double z) {
			this(dimension, x, y, z, 0f);
		}

		public Location(String dimension, double x, double y, double z, float yaw) {
			this(dimension, x, y, z, yaw, 0f, STANDING_EYES);
		}

		/** The middle of the block this is in, at its floor. */
		public Settings.Pos blockMiddle() {
			return new Settings.Pos(Math.floor(x) + 0.5, Math.floor(y), Math.floor(z) + 0.5);
		}
	}

	/** Everyone online right now. */
	List<Person> online();

	/** Where an online player is standing. */
	Optional<Location> locationOf(UUID id);

	/**
	 * Whether a person fits at this spot, their feet at {@code y}: nothing solid is in the way. Without a world to
	 * ask, they do.
	 */
	default boolean fits(String dimension, double x, double y, double z) {
		return true;
	}

	/** Whether there is something to stand on right under this spot. Without a world to ask, there is. */
	default boolean hasFloor(String dimension, double x, double y, double z) {
		return true;
	}

	/** Whether this point is inside something solid (a wall, a roof, the ground). Without a world to ask, it isn't. */
	default boolean solidAt(String dimension, double x, double y, double z) {
		return false;
	}

	/**
	 * Whether Minecraft's locator bar is on in this world: it shows every player which way the others are, through
	 * walls and at any distance. Without a world to ask, it isn't.
	 */
	default boolean locatorBarOn() {
		return false;
	}

	/** The world's own time of day, in ticks of the overworld's clock. Without a world to ask, it is noon. */
	default long worldTime() {
		return Sky.NOON;
	}

	/** The online player with this name, ignoring case. */
	default Optional<Person> named(String name) {
		String wanted = name == null ? "" : name.trim();
		return online().stream().filter(p -> p.name().equalsIgnoreCase(wanted)).findFirst();
	}
}
