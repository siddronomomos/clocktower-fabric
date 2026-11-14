package dev.clocktower.client;

import dev.clocktower.ClocktowerMod;
import net.fabricmc.api.ClientModInitializer;

/**
 * Client-only entry point. Screens such as the Storyteller's grimoire and
 * the player's role card will be registered here in later milestones.
 */
public final class ClocktowerClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClocktowerMod.LOGGER.info("Clocktower client ready");
	}
}
