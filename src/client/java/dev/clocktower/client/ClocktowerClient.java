package dev.clocktower.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.action.Action;
import dev.clocktower.mc.ClocktowerNetwork;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * Client entry point: receives grimoire state from the server, opens the
 * grimoire with a key (G by default), and shows info cards on screen.
 */
public final class ClocktowerClient implements ClientModInitializer {
	private static KeyMapping openGrimoire;
	private static boolean wasInAShow;
	/** The Storyteller is showing this player the Grimoire, and they were busy when it came: it opens once they aren't. */
	private static boolean grimoireWaiting;
	private static KeyMapping toggleHud;
	private static KeyMapping toggleNightRow;

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(ClocktowerNetwork.StatePayload.TYPE,
			(payload, context) -> context.client().execute(() -> {
				ClientState.update(payload.json());
				PackCheck.afterState(context.client());
			}));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> PackCheck.reset());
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
		toggleHud = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.clocktower.hud", InputConstants.KEY_Y, category));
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
			// A show has begun for this player (they are in its audience, or it is about them): it is the thing to look
			// at, so their grimoire gets out of its way. Once, as it begins: they can open it again while it plays.
			boolean inAShow = ClientState.inAShow();
			if (inAShow && !wasInAShow && client.gui.screen() instanceof PlayerScreen) {
				client.setScreenAndShow(null);
			}
			wasInAShow = inAShow;
			if (grimoireWaiting) {
				Screen current = client.gui.screen();
				if (ClientState.state().grimoire() == null || current instanceof ShownGrimoireScreen) {
					// Taken away again before they were free to look, or opened by themselves meanwhile.
					grimoireWaiting = false;
				} else if (!inAShow && (current == null || current instanceof GrimoireScreen)) {
					grimoireWaiting = false;
					client.setScreenAndShow(new ShownGrimoireScreen(current));
				}
			}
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
			ClientState.send(new Action.ToggleHud(part));
		}
	}

	/**
	 * Opens the screen the server asks for: the grimoire, the night card for a seat (the Storyteller clicked [Card] in
	 * the chat), a player's own night cards (one has just come), the Grimoire as the Storyteller shows it to them, or the
	 * list of players to ping (the ping item). "sent" opens none: what the open card screen sent has been taken.
	 */
	private static void open(Minecraft client, String screen, int seat) {
		Screen current = client.gui.screen();
		switch (screen) {
			case "card" -> {
				// "Back" goes to where the Storyteller was: their grimoire if it was open, the world if they clicked [Card]
				// in the chat while walking the town.
				client.setScreenAndShow(NightCardScreen.forStoryteller(current instanceof GrimoireScreen ? current : null, seat));
			}
			case "cards" -> {
				// A night card has come. It is shown at once, unless the player is in the middle of something else:
				// then a line on the screen says it is waiting.
				if (current == null || current instanceof GrimoireScreen) {
					ClientState.clearCard();
					client.setScreenAndShow(new NightCardsScreen(current));
				} else if (current instanceof NightCardsScreen) {
					// They are looking at their cards: the new one is there already, so no notice behind it.
					ClientState.clearCard();
				} else {
					ClientState.cardArrived();
				}
			}
			case "grimoire" -> {
				// The Storyteller is showing this player the Grimoire (a Spy, a Widow).
				if (current == null || current instanceof GrimoireScreen && !(current instanceof ShownGrimoireScreen)) {
					client.setScreenAndShow(new ShownGrimoireScreen(current));
				} else if (!(current instanceof ShownGrimoireScreen)) {
					// In the middle of something else (reading a night card, say): it opens when they are done.
					grimoireWaiting = true;
				}
			}
			case "sent" -> DraftScreen.taken();
			case "ping" -> PingScreen.open(client);
			default -> openGrimoire(client);
		}
	}

	/** Whether this key press is the key that opens the grimoire (G, unless the player changed it). */
	static boolean isGrimoireKey(KeyEvent event) {
		return openGrimoire.matches(event);
	}

	/** Whether that key is held down right now. (On the keyboard: the game lets go of every key it knows when a screen opens.) */
	static boolean grimoireKeyDown() {
		InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(openGrimoire);
		return key.getType() == InputConstants.Type.KEYBOARD && !key.equals(InputConstants.UNKNOWN) && InputConstants.isKeyDown(key.getValue());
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
		ClientState.send(new Action.RequestState());
		client.setScreenAndShow(GrimoireScreen.forRole());
	}
}
