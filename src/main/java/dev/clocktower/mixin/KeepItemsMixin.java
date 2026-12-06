package dev.clocktower.mixin;

import dev.clocktower.mc.ClocktowerServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The game's shortcut items (the hand, the grimoire, the bell) can't be thrown away. Q is "drop" outside the grimoire
 * and a key of the grimoire inside it, so the slip is easy: the item would lie on the ground for anyone to pick up,
 * and its owner would be without it until the next phase. A throw of one of them puts it straight back in the hand
 * instead (see {@link ClocktowerServer#keepGameItem}); every other item is left to Minecraft.
 */
@Mixin(ServerPlayer.class)
abstract class KeepItemsMixin {
	@Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)Lnet/minecraft/world/entity/item/ItemEntity;",
		at = @At("HEAD"), cancellable = true)
	private void clocktower$gameItemsStay(ItemStack stack, boolean randomly, Prediction prediction, CallbackInfoReturnable<ItemEntity> cir) {
		if (ClocktowerServer.keepGameItem((ServerPlayer) (Object) this, stack)) {
			cir.setReturnValue(null);
		}
	}
}
