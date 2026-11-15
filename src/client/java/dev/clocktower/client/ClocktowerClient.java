package dev.clocktower.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.mc.ClocktowerNetwork;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Client entry point: receives grimoire state from the server, opens the
 * grimoire with a key (G by default), and shows info cards on screen.
 */
public final class ClocktowerClient implements ClientModInitializer {
	private static KeyMapping openGrimoire;

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(ClocktowerNetwork.StatePayload.TYPE,
			(payload, context) -> context.client().execute(() -> ClientState.update(payload.json())));
		ClientPlayNetworking.registerGlobalReceiver(ClocktowerNetwork.CardPayload.TYPE,
			(payload, context) -> context.client().execute(() -> ClientState.showCard(payload.title(), payload.detail())));
		ClientPlayNetworking.registerGlobalReceiver(ClocktowerNetwork.LinePayload.TYPE,
			(payload, context) -> context.client().execute(() -> ClientState.log(payload.kind(), payload.text())));

		ClientPlayNetworking.registerGlobalReceiver(ClocktowerNetwork.IconsPayload.TYPE,
			(payload, context) -> context.client().execute(() -> {
				Icons.receive(payload.packed());
				ClientState.changed();
			}));
		ClientPlayNetworking.registerGlobalReceiver(ClocktowerNetwork.OpenPayload.TYPE,
			(payload, context) -> context.client().execute(() -> openGrimoire(context.client())));

		KeyMapping.Category category = KeyMapping.Category.register(ClocktowerMod.id("clocktower"));
		openGrimoire = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.clocktower.grimoire", InputConstants.KEY_G, category));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openGrimoire.consumeClick()) {
				openGrimoire(client);
			}
		});

		HudElementRegistry.addLast(ClocktowerMod.id("card"), CardOverlay::extractRenderState);
		UiScreenshots.registerIfRequested();
		ClocktowerMod.LOGGER.info("Clocktower client ready");
	}

	/** Opens the right grimoire for this player: the Storyteller's, or their own. */
	public static void openGrimoire(Minecraft client) {
		if (client.player == null) {
			return;
		}
		if (!ClientPlayNetworking.canSend(ClocktowerNetwork.ActionPayload.TYPE)) {
			client.player.sendSystemMessage(Component.literal("[Clocktower] This server doesn't have Clocktower installed."));
			return;
		}
		// Ask for fresh state; the screen switches itself if the role turns out different.
		ClientState.act("state");
		client.setScreenAndShow(GrimoireScreen.forRole());
	}
}
