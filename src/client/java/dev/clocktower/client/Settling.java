package dev.clocktower.client;

/**
 * The moment after a screen has been put in front, in which it takes no click: the second of a double click on the screen
 * before it would land on whatever is under the mouse now (Dawn, say).
 */
final class Settling {
	private static final long MILLIS = 250;
	/** One that opens by itself needs longer: a click may be on its way to what was there. */
	private static final long BY_ITSELF_MILLIS = 500;

	private long until;
	private boolean byItself;

	/** Said before it is put in front: it opens by itself, and not because of a click. */
	void byItself() {
		byItself = true;
	}

	void shown() {
		until = System.currentTimeMillis() + (byItself ? BY_ITSELF_MILLIS : MILLIS);
		byItself = false;
	}

	boolean isOver() {
		return System.currentTimeMillis() >= until;
	}
}
