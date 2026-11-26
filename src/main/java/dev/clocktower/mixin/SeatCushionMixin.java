package dev.clocktower.mixin;

import dev.clocktower.server.CircleStage;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.Cushion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The circle's cushions stay on their chairs. Minecraft treats a cushion like a painting: one with no block right under
 * it drops as an item. The circle's lie on the seats of chairs the mod draws (display entities, not blocks), at a
 * chair's height, so the mod holds them up there. Only the cushions it tagged as its seats
 * ({@link CircleStage#SEAT_TAG}): every other cushion is left to Minecraft. (Checked on the server, where tags are.)
 */
@Mixin(Cushion.class)
abstract class SeatCushionMixin {
	@Inject(method = "survives", at = @At("HEAD"), cancellable = true)
	private void clocktower$heldUpByTheirChair(CallbackInfoReturnable<Boolean> cir) {
		if (((Entity) (Object) this).entityTags().contains(CircleStage.SEAT_TAG)) {
			cir.setReturnValue(true);
		}
	}
}
