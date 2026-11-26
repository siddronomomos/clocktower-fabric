package dev.clocktower.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.clocktower.client.CushionYaw;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.CushionRenderer;
import net.minecraft.client.renderer.entity.state.CushionRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.Cushion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A cushion is drawn turned exactly the way it faces. Minecraft squares every cushion to north, south, east or west as
 * it draws it, which leaves the circle's seats (each facing the middle, at any angle) lying askew in their chairs, their
 * corners through the arms. A cushion a player places is squared when it is placed, so it looks just as before.
 * Players without this mod see the circle's cushions squared.
 */
@Mixin(CushionRenderer.class)
abstract class CushionAngleMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/decoration/Cushion;Lnet/minecraft/client/renderer/entity/state/CushionRenderState;F)V",
		at = @At("TAIL"))
	private void clocktower$keepTheExactAngle(Cushion cushion, CushionRenderState state, float partialTick, CallbackInfo ci) {
		((CushionYaw) (Object) state).clocktower$setYaw(cushion.getYRot());
	}

	@Redirect(method = "submit(Lnet/minecraft/client/renderer/entity/state/CushionRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
		+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Direction;toYRot()F"))
	private float clocktower$turnedExactly(Direction squared, CushionRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
	                                       CameraRenderState camera) {
		return ((CushionYaw) (Object) state).clocktower$yaw();
	}
}
