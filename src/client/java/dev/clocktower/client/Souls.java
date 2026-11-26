package dev.clocktower.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;

/**
 * A soul in the shows: a player's own body model again (a mannequin with their skin) that the server names
 * "ct.soul" (leaving the body) or "ct.soul.return" (coming back to it). This mod draws it see-through, tinted pale
 * blue, and its cape with it, so it reads as a ghost beside the body it left. Players without the mod see it solid.
 */
public final class Souls {
	/** How the server's names for a soul begin (CircleStage.SOUL_NAME): no player can be called this. */
	private static final String NAME = "ct.soul";
	/** Pale blue, and a little more than half there (alpha, red, green, blue). */
	public static final int TINT = 0x99D4ECFF;

	private Souls() {
	}

	/** Whether this is a soul being drawn. */
	public static boolean isSoul(AvatarRenderState state) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) {
			return false;
		}
		Entity entity = client.level.getEntity(state.id);
		return entity != null && entity.hasCustomName() && entity.getCustomName().getString().startsWith(NAME);
	}
}
