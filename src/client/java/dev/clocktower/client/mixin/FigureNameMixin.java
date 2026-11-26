package dev.clocktower.client.mixin;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.decoration.Mannequin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The figures of the shows never show their names. The server names each figure for the part the animation pack
 * makes it act ("ct.body.guillotine.dies", "Executioner.rope.survives", "ct.reaper"...), and Minecraft draws a named
 * figure's name over it when someone looks straight at it from close by: a spectator who flew up to a show would read
 * "ct.body.hang.dies" over the condemned. No player can have a name with a dot in it, so only the shows' own figures
 * are hidden. The crows too: they are parrots called "Crow" (so the pack paints them black) that do nothing by
 * themselves; a pet parrot someone calls "Crow" goes about by itself, and keeps its name. Players without this mod
 * still see the names.
 */
@Mixin(LivingEntityRenderer.class)
abstract class FigureNameMixin {
	/** How the names of the shows' figures begin (see CircleStage and Shows). */
	@Unique
	private static final String[] FIGURE_NAMES = {"ct.", "Executioner."};
	/** The shows' crows' name (CircleStage.CROW_NAME). */
	@Unique
	private static final String CROW = "Crow";

	@Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At("HEAD"), cancellable = true)
	private void clocktower$hideFigureNames(LivingEntity entity, double distanceSquared, CallbackInfoReturnable<Boolean> cir) {
		if (!entity.hasCustomName()) {
			return;
		}
		String name = entity.getCustomName().getString();
		if (entity instanceof Mannequin) {
			for (String figure : FIGURE_NAMES) {
				if (name.startsWith(figure)) {
					cir.setReturnValue(false);
					return;
				}
			}
		} else if (entity instanceof Parrot parrot && parrot.isNoAi() && name.equals(CROW)) {
			cir.setReturnValue(false);
		}
	}
}
