package dev.clocktower.client;

/**
 * The moment after a screen has been put in front, in which it takes no click: the second of a double click on the screen
 * before it would land on whatever is under the mouse now (Dawn, say).
 */
final class Settling {
	private static final long MILLIS = 250;

	private long until;

	void shown() {
		until = System.currentTimeMillis() + MILLIS;
	}

	boolean isOver() {
		return System.currentTimeMillis() >= until;
	}
}
