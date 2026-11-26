package dev.clocktower.client.mixin;

import dev.clocktower.client.Souls;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A soul is drawn see-through: tinted pale blue and made half transparent (see {@link Souls}; its cape too, in
 * {@link SoulCapeMixin}). Players without this mod see the soul solid.
 */
@Mixin(LivingEntityRenderer.class)
abstract class SoulTintMixin {
	@Inject(method = "getModelTint", at = @At("HEAD"), cancellable = true)
	private void clocktower$seeThroughSouls(LivingEntityRenderState state, CallbackInfoReturnable<Integer> cir) {
		if (state instanceof AvatarRenderState avatar && Souls.isSoul(avatar)) {
			cir.setReturnValue(Souls.TINT);
		}
	}
}
