package dev.clocktower;

import dev.clocktower.core.Phase;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point that runs on both the dedicated server and the client.
 * Game logic lives in {@code dev.clocktower.core}, which has no Minecraft
 * imports so it can be unit tested on its own.
 */
public final class ClocktowerMod implements ModInitializer {
	public static final String MOD_ID = "clocktower";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		registerCommands();
		LOGGER.info("Clocktower loaded (version {})", version());
	}

	private static void registerCommands() {
		// "/clocktower" is namespaced on purpose so it can't collide with
		// commands from other mods (e.g. /vote, /night, /role are left alone).
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
			dispatcher.register(Commands.literal(MOD_ID)
				.executes(context -> {
					context.getSource().sendSuccess(() -> Component.literal(
						"Clocktower " + version() + " is installed. Game phases: " + Phase.describeCycle()), false);
					return 1;
				})));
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
