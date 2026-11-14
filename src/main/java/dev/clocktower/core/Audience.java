package dev.clocktower.core;

/**
 * Who is allowed to see a {@link Message}. The Minecraft layer delivers each
 * message only to its audience; the Storyteller additionally sees everything.
 */
public record Audience(Kind kind, int seatId) {
	public enum Kind {
		/** Everyone in the game, including spectators. */
		EVERYONE,
		/** The Storyteller only. */
		STORYTELLER,
		/** One player (and the Storyteller). */
		PLAYER
	}

	private static final Audience EVERYONE = new Audience(Kind.EVERYONE, -1);
	private static final Audience STORYTELLER = new Audience(Kind.STORYTELLER, -1);

	public static Audience everyone() {
		return EVERYONE;
	}

	public static Audience storyteller() {
		return STORYTELLER;
	}

	public static Audience player(int seatId) {
		return new Audience(Kind.PLAYER, seatId);
	}

	/** Whether the player in {@code seatId} may see a message sent to this audience. */
	public boolean includesPlayer(int seatId) {
		return kind == Kind.EVERYONE || (kind == Kind.PLAYER && this.seatId == seatId);
	}
}
