package dev.clocktower;

import dev.clocktower.mc.ClocktowerCommands;
import dev.clocktower.mc.ClocktowerNetwork;
import dev.clocktower.mc.ClocktowerServer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point that runs on both the dedicated server and the client.
 *
 * <ul>
 *   <li>{@code dev.clocktower.core} - the game engine (no Minecraft code)</li>
 *   <li>{@code dev.clocktower.server} - the server's game controller (no Minecraft code)</li>
 *   <li>{@code dev.clocktower.mc} - the Minecraft glue: commands, chat, events</li>
 * </ul>
 */
public final class ClocktowerMod implements ModInitializer {
	public static final String MOD_ID = "clocktower";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
			ClocktowerCommands.register(dispatcher));
		ClocktowerNetwork.register();
		ClocktowerServer.register();
		LOGGER.info("Clocktower loaded (version {})", version());
	}

	public static String version() {
		return FabricLoader.getInstance().getModContainer(MOD_ID)
			.map(container -> container.getMetadata().getVersion().getFriendlyString())
			.orElse("unknown");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
