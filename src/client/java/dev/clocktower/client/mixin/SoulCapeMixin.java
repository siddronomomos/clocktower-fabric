package dev.clocktower.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.clocktower.client.Souls;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * A soul's cape is see-through too, in the soul's own tint (see {@link Souls}). Minecraft draws every cape solid,
 * which would leave a ghost's cape hanging solid behind it.
 */
@Mixin(CapeLayer.class)
abstract class SoulCapeMixin {
	@SuppressWarnings({"rawtypes", "unchecked"})
	@Redirect(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I"
		+ "Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;FF)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;"
			+ "Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;III)V"))
	private void clocktower$seeThroughSoulCapes(SubmitNodeCollector collector, Model model, Object modelState, PoseStack poseStack,
	                                           RenderType type, int light, int overlay, int outline, PoseStack outerPose,
	                                           SubmitNodeCollector outerCollector, int outerLight, AvatarRenderState state, float yRot,
	                                           float xRot) {
		if (state.skin.cape() != null && Souls.isSoul(state)) {
			collector.submitModel(model, modelState, poseStack, RenderTypes.entityTranslucent(state.skin.cape().texturePath()), light, overlay,
				Souls.TINT, null, outline);
		} else {
			collector.submitModel(model, modelState, poseStack, type, light, overlay, outline);
		}
	}
}
