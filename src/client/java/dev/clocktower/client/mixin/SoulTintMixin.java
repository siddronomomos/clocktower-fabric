package dev.clocktower.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A soul is drawn see-through. In the shows, a player's soul is their own body model again (a mannequin with their
 * skin) that the server names "ct.soul"; here it is tinted pale blue and made half transparent, so it reads as a
 * ghost beside the body it left. Players without this mod see the soul solid.
 */
@Mixin(LivingEntityRenderer.class)
abstract class SoulTintMixin {
	/** The name the server gives a soul (CircleStage.SOUL_NAME): no player can be called this. */
	@Unique
	private static final String SOUL = "ct.soul";
	/** Pale blue, and a little more than half there (alpha, red, green, blue). */
	@Unique
	private static final int TINT = 0x99D4ECFF;

	@Inject(method = "getModelTint", at = @At("HEAD"), cancellable = true)
	private void clocktower$seeThroughSouls(LivingEntityRenderState state, CallbackInfoReturnable<Integer> cir) {
		Minecraft client = Minecraft.getInstance();
		if (state instanceof AvatarRenderState avatar && client.level != null) {
			Entity entity = client.level.getEntity(avatar.id);
			if (entity != null && entity.hasCustomName() && SOUL.equals(entity.getCustomName().getString())) {
				cir.setReturnValue(TINT);
			}
		}
	}
}
