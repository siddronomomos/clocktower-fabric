package dev.clocktower.client;

import net.minecraft.client.input.KeyEvent;

/**
 * The key that opens the grimoire, while one of the screens it leads to is open: it goes back, too, once it has been let go
 * and pressed again. (Held down a moment too long as the screen came up, it repeats.)
 */
final class GrimoireKey {
	private boolean stillDown;

	/** The screen has just been put in front. */
	void shown() {
		stillDown = ClocktowerClient.grimoireKeyDown();
	}

	/** Whether pressing it goes back now. */
	boolean closes() {
		return !stillDown;
	}

	void released(KeyEvent event) {
		if (ClocktowerClient.isGrimoireKey(event)) {
			stillDown = false;
		}
	}
}
