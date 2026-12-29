package dev.clocktower.mixin;

import dev.clocktower.mc.ClocktowerServer;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.commands.MsgCommand;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Whispers during a game of Clocktower ({@code /msg}, {@code /tell}, {@code /w}): a player may only whisper to the
 * player on either side of them, and only while both sit in their seats (or with their eyes open at night, to anyone).
 * Anything else is refused, with the reason.
 * The rule itself is {@link dev.clocktower.server.Controller#whisperRefusal}; outside a game nothing changes.
 */
@Mixin(MsgCommand.class)
abstract class MsgCommandMixin {
	@Inject(method = "sendMessage", at = @At("HEAD"), cancellable = true)
	private static void clocktower$neighboursOnly(CommandSourceStack source, Collection<ServerPlayer> targets, PlayerChatMessage message,
	                                              CallbackInfo ci) {
		ServerPlayer sender = source.getPlayer();
		if (sender == null) {
			return; // the console, a command block
		}
		String refusal = ClocktowerServer.whisperRefusal(sender, targets);
		if (refusal != null) {
			source.sendFailure(Component.literal(refusal));
			ci.cancel();
		} else {
			ClocktowerServer.whispered(sender, targets);
		}
	}
}
