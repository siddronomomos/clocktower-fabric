package dev.clocktower.client.mixin;

import dev.clocktower.mc.ClocktowerNetwork;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Everyone watching a show is a spectator, and Minecraft shows spectators to each other as faint heads: all round
 * their own eyes, where a show puts them at one camera, and in front of every stand-in's face at the end of the game,
 * where each watches from their own seat. So on a server that runs the game, a spectator isn't shown the others.
 */
@Mixin(EntityRenderer.class)
abstract class SharedCameraMixin {
	/** How the names of the shows' figures of players begin (see Show). */
	@Unique
	private static final String BODY = "ct.body.";

	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void clocktower$notTheOtherSpectators(Entity entity, Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTick,
	                                              CallbackInfoReturnable<Boolean> cir) {
		Player me = Minecraft.getInstance().player;
		if (me == null || entity == me || !(entity instanceof Player other) || !me.isSpectator() || !other.isSpectator()) {
			return;
		}
		if (ClientPlayNetworking.canSend(ClocktowerNetwork.ActionPayload.TYPE)) {
			cir.setReturnValue(false);
		}
	}

	/**
	 * Nobody is shown a figure of a player from the inside. As a show ends everyone looks out of their own eyes again, in
	 * their own seat, a moment before the figure that sat in for them there makes room.
	 */
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void clocktower$notFromTheInside(Entity entity, Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTick,
	                                          CallbackInfoReturnable<Boolean> cir) {
		if (entity instanceof Mannequin && entity.hasCustomName() && entity.getCustomName().getString().startsWith(BODY)
			&& entity.getBoundingBox().contains(cameraX, cameraY, cameraZ)) {
			cir.setReturnValue(false);
		}
	}
}
