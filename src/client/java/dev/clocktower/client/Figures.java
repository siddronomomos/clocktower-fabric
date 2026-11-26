package dev.clocktower.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.phys.Vec3;

/** The figures of the shows: body models (mannequins) the server gives names beginning "ct.". */
public final class Figures {
	/** How the server's names for the shows' figures begin: no player can be called this. */
	private static final String NAME = "ct.";

	private Figures() {
	}

	/** The figure being drawn, if it is one of the shows' figures; otherwise null. */
	public static Entity of(AvatarRenderState state) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) {
			return null;
		}
		Entity entity = client.level.getEntity(state.id);
		return entity instanceof Mannequin && entity.hasCustomName() && entity.getCustomName().getString().startsWith(NAME) ? entity : null;
	}

	/**
	 * How far a figure is drawn short of where the server has just put it: Minecraft glides a moved figure there over a
	 * few ticks. Nothing once it is there.
	 */
	public static Vec3 shortOf(Entity figure, AvatarRenderState state) {
		InterpolationHandler moving = figure.getInterpolation();
		if (moving == null || !moving.hasActiveInterpolation()) {
			return Vec3.ZERO;
		}
		Vec3 there = moving.target().position();
		return new Vec3(there.x - state.x, there.y - state.y, there.z - state.z);
	}
}
