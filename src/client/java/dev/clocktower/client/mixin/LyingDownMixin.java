package dev.clocktower.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.clocktower.client.Figures;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The shows' figures lie down and get up smoothly. Minecraft lays a body down (its swimming pose, which the shows use
 * to lay a figure face down) by tipping it over its feet at an even pace, and shifts it a block along itself only
 * while the pose lasts. So a figure getting up first jumps a block, then swings up stiffly from its feet, as if it
 * floated up; and one lying down first sinks into the floor. Here a figure lies exactly where Minecraft lays it, but
 * lying down it falls forward over its feet, faster and faster, and getting up it rises, easing in and out, its feet
 * drawn in under it. A figure laid down just as it is moved is drawn there at once rather than gliding there on its
 * way down. Players without this mod see Minecraft's own.
 */
@Mixin(AvatarRenderer.class)
abstract class LyingDownMixin {
	private static final String SETUP_ROTATIONS = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;"
		+ "Lcom/mojang/blaze3d/vertex/PoseStack;FF)V";
	/** How far behind its feet, and above the floor, Minecraft lays a body down (in blocks). */
	private static final float LAID_BACK = 1.0f;
	private static final float LAID_UP = 0.3f;

	@Inject(method = SETUP_ROTATIONS, at = @At("HEAD"))
	private void clocktower$whereItIsGoing(AvatarRenderState state, PoseStack pose, float bodyRot, float scale, CallbackInfo ci) {
		if (state.isVisuallySwimming && state.swimAmount > 0 && state.swimAmount < 1) {
			Entity figure = Figures.of(state);
			if (figure != null) {
				Vec3 shortOf = Figures.shortOf(figure, state);
				pose.translate(shortOf.x, shortOf.y, shortOf.z);
			}
		}
	}

	@Redirect(method = SETUP_ROTATIONS, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotateDegrees(Lcom/mojang/math/Axis;F)V",
		ordinal = 1))
	private void clocktower$tipSmoothly(PoseStack pose, Axis axis, float degrees, AvatarRenderState state, PoseStack same, float bodyRot, float scale) {
		if (Figures.of(state) == null) {
			pose.rotateDegrees(axis, degrees);
			return;
		}
		float s = state.swimAmount;
		if (state.isVisuallySwimming) {
			// Lying down: it falls forward over its feet (where Minecraft's lying body has them), faster and faster.
			float fallen = s * s;
			pose.translate(0, LAID_UP * fallen, LAID_BACK);
			pose.rotateDegrees(Axis.XP, -90 * fallen);
		} else {
			// Getting up: it rises, easing in and out, drawing its feet in under it.
			float lying = s * s * (3 - 2 * s);
			pose.translate(0, LAID_UP * lying, LAID_BACK * lying);
			pose.rotateDegrees(Axis.XP, -90 * lying);
		}
	}

	@Redirect(method = SETUP_ROTATIONS, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
	private void clocktower$noJump(PoseStack pose, float x, float y, float z, AvatarRenderState state, PoseStack same, float bodyRot, float scale) {
		// The shift that comes and goes with the pose: the figures' own is in the turn above.
		if (Figures.of(state) == null) {
			pose.translate(x, y, z);
		}
	}
}
