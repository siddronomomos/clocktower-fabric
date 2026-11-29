package dev.clocktower.client.mixin;

import dev.clocktower.client.ShowLens;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A show is seen through its own lens: the field of view it was staged for, whatever the player's own is. */
@Mixin(Camera.class)
abstract class ShowLensMixin {
	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void clocktower$throughTheShowsLens(float partialTick, CallbackInfoReturnable<Float> cir) {
		cir.setReturnValue(ShowLens.through(cir.getReturnValue()));
	}
}
