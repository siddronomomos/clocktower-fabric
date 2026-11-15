package dev.clocktower.client.mixin;

import dev.clocktower.client.ClientState;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The player you follow glows, for you only: the server isn't asked to make them glow, so nobody
 * else sees it (and players without this mod see nothing different).
 */
@Mixin(Minecraft.class)
abstract class FollowGlowMixin {
	@Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
	private void clocktower$glowFollowed(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		UUID followed = ClientState.followed();
		if (followed != null && followed.equals(entity.getUUID())) {
			cir.setReturnValue(true);
		}
	}
}
