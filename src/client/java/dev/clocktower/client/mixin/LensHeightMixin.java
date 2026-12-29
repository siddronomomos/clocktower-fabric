package dev.clocktower.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Through a show's own lens (a display that everyone spectates, as the clock's hand goes round) a player's eyes are where
 * it is at once, and back at their own height at once. Minecraft lets them sink to it, or rise from it, over half a
 * second: the picture would start too high, and drop while the lens already moves.
 */
@Mixin(Camera.class)
abstract class LensHeightMixin {
	@Shadow
	private Entity entity;
	@Shadow
	private float eyeHeight;
	@Shadow
	private float eyeHeightOld;

	@Inject(method = "setEntity", at = @At("HEAD"))
	private void clocktower$atOnce(Entity now, CallbackInfo ci) {
		if (now != null && now != entity && (now instanceof Display || entity instanceof Display)) {
			eyeHeight = now.getEyeHeight();
			eyeHeightOld = eyeHeight;
		}
	}
}
