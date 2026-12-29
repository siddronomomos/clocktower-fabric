package dev.clocktower.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While players point at each other, whom each points at is written over the small hand before their seat, for everyone
 * across the circle to read. From one's own seat it would stand right before one's eyes, larger than all the others, and it
 * says what the line over the hotbar does: it isn't drawn for whoever sits behind it.
 */
@Mixin(EntityRenderer.class)
abstract class OwnFingerNameMixin {
	/** How the names over the hands begin (see PointingHands). */
	@Unique
	private static final String FINGER = "☞ ";
	/** One's own is no further off than this, and straight ahead of the seat. */
	@Unique
	private static final double NEAR = 2.8;
	@Unique
	private static final float AHEAD = 10;

	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void clocktower$notOnesOwn(Entity entity, Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTick,
	                                    CallbackInfoReturnable<Boolean> cir) {
		if (!(entity instanceof Display.TextDisplay name)) {
			return;
		}
		Player me = Minecraft.getInstance().player;
		Entity seat = me == null ? null : me.getVehicle();
		if (seat == null || Math.hypot(name.getX() - seat.getX(), name.getZ() - seat.getZ()) > NEAR || !name.getText().getString().startsWith(FINGER)) {
			return;
		}
		float ahead = (float) Math.toDegrees(Mth.atan2(name.getZ() - seat.getZ(), name.getX() - seat.getX())) - 90;
		if (Math.abs(Mth.wrapDegrees(ahead - seat.getYRot())) < AHEAD) {
			cir.setReturnValue(false);
		}
	}
}
