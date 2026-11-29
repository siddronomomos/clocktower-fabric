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
	private static KeyMapping toggleHud;
	private static KeyMapping toggleNightRow;

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(ClocktowerNetwork.StatePayload.TYPE,
			(payload, context) -> context.client().execute(() -> {
				ClientState.update(payload.json());
				PackCheck.afterState(context.client());
			}));
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> PackCheck.reset());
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
			(payload, context) -> context.client().execute(() -> open(context.client(), payload.screen(), payload.seat())));

		KeyMapping.Category category = KeyMapping.Category.register(ClocktowerMod.id("clocktower"));
		openGrimoire = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.clocktower.grimoire", InputConstants.KEY_G, category));
		toggleHud = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.clocktower.hud", InputConstants.KEY_H, category));
		toggleNightRow = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.clocktower.night_row", InputConstants.KEY_J, category));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openGrimoire.consumeClick()) {
				openGrimoire(client);
			}
			while (toggleHud.consumeClick()) {
				toggleHud("hud");
			}
			while (toggleNightRow.consumeClick()) {
				toggleHud("night");
			}
			TalkingCues.tick(client);
		});

		HudElementRegistry.addLast(ClocktowerMod.id("hud"), HudOverlay::extractRenderState);
		HudElementRegistry.addLast(ClocktowerMod.id("card"), CardOverlay::extractRenderState);
		HudElementRegistry.addLast(ClocktowerMod.id("talking"), TalkingCues::extractRenderState);
		UiScreenshots.registerIfRequested();
		ClocktowerMod.LOGGER.info("Clocktower client ready");
	}

	/** Turns part of the HUD off or on: "hud" (the timer and the count) or "night" (the Storyteller's night row). */
	private static void toggleHud(String part) {
		if (ClientPlayNetworking.canSend(ClocktowerNetwork.ActionPayload.TYPE)) {
			ClientState.act("hud.toggle", "part", part);
		}
	}

	/**
	 * Opens the screen the server asks for: the grimoire, the night card for a seat (the Storyteller clicked [Card] in
	 * the chat), a player's own night cards (one has just come), or the list of players to ping (the ping item).
	 */
	private static void open(Minecraft client, String screen, int seat) {
		switch (screen) {
			case "card" -> client.setScreenAndShow(NightCardScreen.forStoryteller(GrimoireScreen.forRole(), seat));
			case "cards" -> {
				// A night card has come. It is shown at once, unless the player is in the middle of something else:
				// then a line on the screen says it is waiting.
				net.minecraft.client.gui.screens.Screen current = client.gui.screen();
				if (current == null || current instanceof GrimoireScreen) {
					ClientState.clearCard();
					client.setScreenAndShow(NightCardScreen.forPlayer(current));
				} else if (!(current instanceof NightCardScreen)) {
					ClientState.cardArrived();
				}
			}
			case "grimoire" -> {
				// The Storyteller is showing this player the Grimoire (a Spy, a Widow).
				net.minecraft.client.gui.screens.Screen current = client.gui.screen();
				if (current == null || current instanceof GrimoireScreen && !(current instanceof ShownGrimoireScreen)) {
					client.setScreenAndShow(new ShownGrimoireScreen(current));
				}
			}
			case "ping" -> PingScreen.open(client);
			default -> openGrimoire(client);
		}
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
