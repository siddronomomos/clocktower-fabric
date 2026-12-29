package dev.clocktower.client;

import net.minecraft.client.Minecraft;

/**
 * The shows' lens. Every show is staged for one field of view, Minecraft's own "normal": that is how close its camera
 * stands, and what it keeps out of the picture. Someone who plays with a wider one would see the show small in the
 * middle of the screen, between the stand-ins in the seats beside the camera. So while the server has someone in a
 * show (in its audience, or as the one it is about) and they are a spectator, the picture narrows to the shows' own
 * field of view, and widens back to theirs when it is over.
 */
public final class ShowLens {
	private ShowLens() {
	}

	/** The field of view the shows are staged for, in degrees. */
	public static final float FOV = 70;
	/** How long the picture takes to narrow, or to widen back, in seconds. */
	private static final double EASE = 0.5;

	/** How far the lens is on: 0 is the player's own field of view, 1 the shows'. */
	private static double on;
	private static long last;

	/** Whether a show has begun for this player: from then until it is over they are a spectator, at its camera. */
	static boolean watching(Minecraft client) {
		return client.player != null && client.player.isSpectator() && ClientState.inAShow();
	}

	/** The field of view to draw with, given the player's own. */
	public static float through(float own) {
		Minecraft client = Minecraft.getInstance();
		long now = System.nanoTime();
		double passed = last == 0 ? 0 : Math.min(0.25, (now - last) / 1e9);
		last = now;
		on = Math.clamp(on + (watching(client) ? passed : -passed) / EASE, 0, 1);
		if (on <= 0) {
			return own;
		}
		double eased = on * on * (3 - 2 * on);
		return (float) (own + (FOV - own) * eased);
	}
}
