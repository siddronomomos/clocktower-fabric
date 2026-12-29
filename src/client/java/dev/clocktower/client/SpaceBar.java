package dev.clocktower.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;

/**
 * The space bar on a screen that does something with it: a press does one thing, once. Held down it repeats, and held down
 * as the screen came up (a jump, say) it was meant for the world: neither is a press. And after one, nothing more until
 * the server's answer is on screen, or a second has passed (a refusal brings none).
 */
final class SpaceBar {
	/** How long it waits for that answer. */
	private static final long ANSWER_MILLIS = 1000;

	private boolean stillDown;
	/** What was on screen when it was last pressed, and when that was. */
	private Object pressedOn;
	private long pressedAt;

	/** The screen has just been put in front. */
	void shown() {
		stillDown = InputConstants.isKeyDown(InputConstants.KEY_SPACE);
	}

	/**
	 * Whether this is a press to act on. (To be asked of each: the key is down from then on.)
	 *
	 * @param on    the state on screen: each the server sends is a new one
	 * @param ready whether there is something for it to do that takes a press by now: a press that comes too early does
	 *              nothing, and there is no answer to it that the next would have to wait for
	 */
	boolean presses(Object on, boolean ready) {
		boolean held = stillDown;
		stillDown = true;
		long now = System.currentTimeMillis();
		if (held || !ready || pressedOn == on && now - pressedAt < ANSWER_MILLIS) {
			return false;
		}
		pressedOn = on;
		pressedAt = now;
		return true;
	}

	void released(KeyEvent event) {
		if (event.input() == InputConstants.KEY_SPACE) {
			stillDown = false;
		}
	}
}
