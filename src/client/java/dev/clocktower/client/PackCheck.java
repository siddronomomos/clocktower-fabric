package dev.clocktower.client;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * The shows (executions, deaths in the night, revivals) are acted by the animation pack, which needs two other mods.
 * Without all three, figures stand stiff: the angel has no wings and a beheaded head stays on. Nothing says so by
 * itself, so the first time a player is in a game after joining a world, this tells them what is missing.
 */
final class PackCheck {
	/** A picture only the animation pack has. */
	private static final Identifier PACK_FILE = Identifier.withDefaultNamespace("textures/entity/clocktower/angel_wings.png");
	private static boolean told;

	private PackCheck() {
	}

	/** A new world or server: check again there. */
	static void reset() {
		told = false;
	}

	/** Called with every state from the server. Speaks once, and only to someone who is in a game. */
	static void afterState(Minecraft client) {
		String role = ClientState.role();
		if (told || client.player == null || !(role.equals("storyteller") || role.equals("player"))) {
			return;
		}
		told = true;
		List<String> missing = missing(client);
		if (!missing.isEmpty()) {
			client.player.sendSystemMessage(Component.literal("[Clocktower] The executions, deaths and revivals won't look right here: "
				+ String.join("; ", missing) + "."));
		}
	}

	/** What the shows need that this computer doesn't have; empty when everything is there. */
	static List<String> missing(Minecraft client) {
		List<String> missing = new ArrayList<>();
		if (!FabricLoader.getInstance().isModLoaded("entity_model_features")) {
			missing.add("the mod Entity Model Features isn't installed");
		}
		if (!FabricLoader.getInstance().isModLoaded("entity_texture_features")) {
			missing.add("the mod Entity Texture Features isn't installed");
		}
		if (client.getResourceManager().getResource(PACK_FILE).isEmpty()) {
			missing.add("the resource pack clocktower-animations isn't switched on (Options, Resource Packs)");
		}
		return missing;
	}
}
