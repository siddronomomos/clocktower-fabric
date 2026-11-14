package dev.clocktower.mc;

import dev.clocktower.ClocktowerMod;
import dev.clocktower.server.Controller;
import dev.clocktower.server.ServerData;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Connects the controller to a running Minecraft server: loads the config when
 * the server starts, delivers chat, and reports joins and disconnects.
 */
public final class ClocktowerServer {
	private static MinecraftServer server;
	private static Controller controller;

	private ClocktowerServer() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(ClocktowerServer::onStarted);
		ServerLifecycleEvents.SERVER_STOPPING.register(ClocktowerServer::onStopping);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, srv) -> {
			ServerPlayer player = handler.getPlayer();
			if (controller != null) {
				controller.playerJoined(player.getUUID(), player.getScoreboardName());
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, srv) -> {
			if (controller != null) {
				controller.playerLeft(handler.getPlayer().getUUID());
			}
		});
	}

	/** The controller, or null before the server has started. */
	public static Controller controller() {
		return controller;
	}

	public static MinecraftServer server() {
		return server;
	}

	public static Path configDir() {
		return FabricLoader.getInstance().getConfigDir().resolve(ClocktowerMod.MOD_ID);
	}

	public static ServerData loadData() {
		ServerData data = ServerData.load(configDir());
		data.problems().forEach(p -> ClocktowerMod.LOGGER.warn("Clocktower: {}", p));
		data.notes().forEach(n -> ClocktowerMod.LOGGER.info("Clocktower: {}", n));
		ClocktowerMod.LOGGER.info("Clocktower loaded {} characters and {} scripts from {}",
			data.registry().size(), data.scripts().size(), configDir());
		return data;
	}

	public static boolean isOnline(UUID playerId) {
		return server != null && server.getPlayerList().getPlayer(playerId) != null;
	}

	private static void onStarted(MinecraftServer started) {
		server = started;
		controller = new Controller(loadData(), ClocktowerServer::send, new SecureRandom(),
			(message, error) -> ClocktowerMod.LOGGER.error(message, error));
	}

	private static void onStopping(MinecraftServer stopping) {
		if (controller != null && controller.storyteller().isPresent()) {
			ClocktowerMod.LOGGER.warn("Clocktower: the server is stopping with a game in progress; it will not be resumed.");
		}
		controller = null;
		server = null;
	}

	private static void send(UUID playerId, dev.clocktower.server.Line line) {
		if (server == null) {
			return;
		}
		ServerPlayer player = server.getPlayerList().getPlayer(playerId);
		if (player == null) {
			return;
		}
		if (line.kind() == dev.clocktower.server.Line.Kind.CARD) {
			// Until the client screens exist, cards are shown as an on-screen title.
			player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 100, 20));
			player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(line.text()).withStyle(ChatFormatting.LIGHT_PURPLE)));
			player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(line.detail() == null ? "" : line.detail())));
		}
		player.sendSystemMessage(ChatFormat.toComponent(line));
	}
}
