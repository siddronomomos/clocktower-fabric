package dev.clocktower.client.mixin;

import dev.clocktower.mc.ClocktowerNetwork;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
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
}
