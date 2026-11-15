package dev.clocktower.mc;

import dev.clocktower.core.Distribution;
import dev.clocktower.server.Controller;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;

/**
 * The timer at the top of the screen: a boss bar, shown only while a timer runs (the day's discussion or
 * nominations, or the voting clock), to everyone in the game who hasn't turned it off.
 *
 * <p>There are two bars with the same timer: one for players with the client mod, who see the setup count
 * (T : O : M : D) drawn under it, and one for players without it, whose bar has the count in its title.
 */
final class HudBars {
	private static final int EVERY_TICKS = 5;

	private final ServerBossEvent modded = new ServerBossEvent(UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.GREEN,
		BossEvent.BossBarOverlay.PROGRESS);
	private final ServerBossEvent plain = new ServerBossEvent(UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.GREEN,
		BossEvent.BossBarOverlay.PROGRESS);
	private int ticks;

	void tick(MinecraftServer server, Controller controller) {
		if (++ticks % EVERY_TICKS != 0) {
			return;
		}
		Controller.Bar bar = controller.timerBar();
		Set<UUID> viewers = bar == null ? Set.of() : controller.hudViewers();
		if (bar != null) {
			BossEvent.BossBarColor colour = switch (bar.kind()) {
				case "vote" -> BossEvent.BossBarColor.RED;
				case "nominations" -> BossEvent.BossBarColor.YELLOW;
				default -> BossEvent.BossBarColor.GREEN;
			};
			for (ServerBossEvent event : new ServerBossEvent[] {modded, plain}) {
				event.setColor(colour);
				event.setProgress(Math.clamp(bar.progress(), 0f, 1f));
			}
			modded.setName(Component.literal(bar.title()));
			Distribution count = controller.setupCount();
			plain.setName(Component.literal(bar.title() + (count == null ? "" : "   " + countText(count))));
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean wanted = viewers.contains(player.getUUID());
			boolean hasMod = ServerPlayNetworking.canSend(player, ClocktowerNetwork.StatePayload.TYPE);
			show(modded, player, wanted && hasMod);
			show(plain, player, wanted && !hasMod);
		}
		// Players who left keep no bar.
		for (ServerBossEvent event : new ServerBossEvent[] {modded, plain}) {
			for (ServerPlayer player : new ArrayList<>(event.getPlayers())) {
				if (player.hasDisconnected()) {
					event.removePlayer(player);
				}
			}
		}
	}

	private static void show(ServerBossEvent event, ServerPlayer player, boolean shown) {
		if (shown && !event.getPlayers().contains(player)) {
			event.addPlayer(player);
		} else if (!shown && event.getPlayers().contains(player)) {
			event.removePlayer(player);
		}
	}

	/** "7 : 2 : 1 : 1" (Townsfolk : Outsiders : Minions : Demons). */
	static String countText(Distribution count) {
		return count.townsfolk() + " : " + count.outsiders() + " : " + count.minions() + " : " + count.demons();
	}

	/** Who sees each bar now (for the world check): the names in the client-mod bar, then in the plain one. */
	List<List<String>> viewers() {
		return List.of(modded.getPlayers().stream().map(ServerPlayer::getScoreboardName).toList(),
			plain.getPlayers().stream().map(ServerPlayer::getScoreboardName).toList());
	}

	void clear() {
		modded.removeAllPlayers();
		plain.removeAllPlayers();
	}
}
