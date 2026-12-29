package dev.clocktower.client.mixin;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A figure wears its skin from the first picture, when the game knows that skin already. Minecraft puts it on in the
 * figure's first tick, and draws it in a default skin until then: at every cut to or from a show the whole circle would
 * be somebody else for a moment.
 */
@Mixin(ClientMannequin.class)
abstract class SkinAtOnceMixin {
	@Shadow
	private CompletableFuture<Optional<PlayerSkin>> skinLookup;
	@Shadow
	private PlayerSkin skin;

	@Inject(method = "updateSkin", at = @At("TAIL"))
	private void clocktower$atOnce(CallbackInfo ci) {
		if (skinLookup.isDone() && !skinLookup.isCompletedExceptionally()) {
			skinLookup.join().ifPresent(known -> skin = known);
		}
	}
}
