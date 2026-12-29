package dev.clocktower.mc;

import dev.clocktower.ClocktowerMod;
import dev.clocktower.server.CircleStage;
import dev.clocktower.server.Controller;
import dev.clocktower.server.Line;
import dev.clocktower.server.Messenger;
import dev.clocktower.server.Players;
import dev.clocktower.server.ServerData;
import dev.clocktower.server.Settings;
import dev.clocktower.server.VoiceGroups;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/**
 * Connects the controller to a running Minecraft server: loads the config when
 * the server starts, delivers chat, and reports joins and disconnects.
 */
public final class ClocktowerServer {
	private static final int MAX_REMEMBERED_FAILURES = 300;
	private static final List<String> COMMAND_FAILURES = Collections.synchronizedList(new ArrayList<>());
	private static final Set<String> LOGGED_FAILURES = Collections.synchronizedSet(new HashSet<>());
	private static MinecraftServer server;
	private static Controller controller;
	private static final HudBars HUD_BARS = new HudBars();
	/** Simple Voice Chat's groups, set by {@link VoiceChat} when voice chat is installed. */
	private static VoiceGroups voice = VoiceGroups.NONE;

	private ClocktowerServer() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(ClocktowerServer::onStarted);
		ServerLifecycleEvents.SERVER_STOPPING.register(ClocktowerServer::onStopping);
		ServerTickEvents.END_SERVER_TICK.register(srv -> {
			if (controller != null) {
				controller.tick();
				HUD_BARS.tick(srv, controller);
			}
		});
		// Once they are in the world, not when their connection opens: until then no command and no line reaches them.
		ServerPlayerEvents.JOIN.register(player -> {
			if (controller != null) {
				controller.playerJoined(player.getUUID(), player.getScoreboardName());
			}
		});
		// While they are still in the world, and by the server's own doing: a connection is told of its end by another thread.
		ServerPlayerEvents.LEAVE.register(player -> {
			if (controller != null) {
				controller.playerLeft(player.getUUID());
			}
		});
		// The shortcut items in everyone's hotbar: using one raises a hand, opens the grimoire or the list of players to ping.
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level.isClientSide() || controller == null || !(player instanceof ServerPlayer user)) {
				return InteractionResult.PASS;
			}
			String item = gameItem(player.getItemInHand(hand));
			if (item.isEmpty()) {
				return InteractionResult.PASS;
			}
			controller.useItem(ClocktowerNetwork.actor(user), item);
			// (Used up with no swing of the arm: everyone near would see that, and who raises their hand can be secret.)
			return InteractionResult.CONSUME;
		});
		// An empty cushion is within reach from the next chair, and Minecraft would sit whoever uses an item on it down there.
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!entity.entityTags().contains(CircleStage.SEAT_TAG) || gameItem(player.getItemInHand(hand)).isEmpty()) {
				return InteractionResult.PASS;
			}
			if (controller != null && player instanceof ServerPlayer user) {
				controller.useItem(ClocktowerNetwork.actor(user), gameItem(player.getItemInHand(hand)));
			}
			return InteractionResult.CONSUME;
		});
	}

	/**
	 * Why this whisper isn't allowed during the game, or null if it is (see {@link Controller#whisperRefusal}). A
	 * player counts as seated while they ride their cushion.
	 */
	public static String whisperRefusal(ServerPlayer sender, Collection<ServerPlayer> targets) {
		if (controller == null) {
			return null;
		}
		Predicate<UUID> seated = id -> {
			ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(id);
			return player != null && player.getVehicle() != null && player.getVehicle().entityTags().contains(CircleStage.SEAT_TAG);
		};
		for (ServerPlayer target : targets) {
			String refusal = controller.whisperRefusal(sender.getUUID(), target.getUUID(), seated);
			if (refusal != null) {
				return refusal;
			}
		}
		return null;
	}

	/** A whisper goes to these players: it wasn't refused. */
	public static void whispered(ServerPlayer sender, Collection<ServerPlayer> targets) {
		if (controller != null) {
			targets.forEach(target -> controller.whispered(sender.getUUID(), target.getUUID()));
		}
	}

	/** The controller, or null before the server has started. */
	public static Controller controller() {
		return controller;
	}

	/** Development: who sees the boss-bar timer (client-mod bar, plain bar), for the world check. */
	public static List<List<String>> timerBarViewers() {
		return HUD_BARS.viewers();
	}

	public static MinecraftServer server() {
		return server;
	}

	/** The world's own Clocktower file, in its save folder: what is placed in this world. */
	public static Path worldFile() {
		return server.getWorldPath(LevelResource.ROOT).resolve(Settings.WORLD_FILE_NAME).normalize();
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

	private static void onStarted(MinecraftServer started) {
		server = started;
		COMMAND_FAILURES.clear();
		LOGGED_FAILURES.clear();
		controller = new Controller(loadData(), new Messenger() {
			@Override
			public void send(UUID player, Line line) {
				ClocktowerServer.send(player, line);
			}

			@Override
			public void card(UUID player, String title, String detail) {
				ClocktowerServer.showCard(player, title, detail);
			}

			@Override
			public void open(UUID player, String screen, int seat) {
				ServerPlayer online = server == null ? null : server.getPlayerList().getPlayer(player);
				if (online != null && ClocktowerNetwork.hasClientMod(online)) {
					ServerPlayNetworking.send(online, new ClocktowerNetwork.OpenPayload(screen, seat));
				}
			}

			@Override
			public boolean hasScreens(UUID player) {
				ServerPlayer online = server == null ? null : server.getPlayerList().getPlayer(player);
				return online != null && ClocktowerNetwork.hasClientMod(online);
			}

			@Override
			public void icons(UUID player, byte[] packed) {
				ServerPlayer online = server == null ? null : server.getPlayerList().getPlayer(player);
				if (online != null && ClocktowerNetwork.hasClientMod(online)) {
					ServerPlayNetworking.send(online, new ClocktowerNetwork.IconsPayload(packed));
				}
			}

			@Override
			public void sky(UUID player, double time, double perTick) {
				ServerPlayer online = server == null ? null : server.getPlayerList().getPlayer(player);
				if (online != null) {
					long ticks = (long) Math.floor(time);
					Holder<WorldClock> clock = server.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD);
					online.connection.send(new ClientboundSetTimePacket(server.overworld().getGameTime(),
						Map.of(clock, new ClockNetworkState(ticks, (float) (time - ticks), (float) perTick))));
				}
			}

			@Override
			public void worldSky(UUID player) {
				ServerPlayer online = server == null ? null : server.getPlayerList().getPlayer(player);
				if (online != null) {
					online.connection.send(server.clockManager().createFullSyncPacket());
				}
			}

			@Override
			public void state(UUID player, Snapshot state) {
				ServerPlayer online = server == null ? null : server.getPlayerList().getPlayer(player);
				if (online != null && ClocktowerNetwork.hasClientMod(online)) {
					ServerPlayNetworking.send(online, new ClocktowerNetwork.StatePayload(SnapshotJson.write(state)));
				}
			}
		}, new SecureRandom(), (message, error) -> ClocktowerMod.LOGGER.error(message, error));
		// The stage is made from the config folder's settings, before the world's part is read: a circle kept with the
		// world comes to it as a change, and it clears away what the last game left in the square.
		controller.attachStage(new CircleStage(controller.settings(), ClocktowerServer::runCommand));
		controller.attachFiles(configDir().resolve(Settings.FILE_NAME), worldFile());
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return server == null ? List.of() : server.getPlayerList().getPlayers().stream()
					.map(p -> new Person(p.getUUID(), p.getScoreboardName())).toList();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(id);
				return player == null ? Optional.empty() : Optional.of(new Location(
					player.level().dimension().identifier().toString(), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(),
					player.getEyeY() - player.getY()));
			}

			@Override
			public boolean fits(String dimension, double x, double y, double z) {
				// A person is 0.6 wide and 1.8 high; standing on something isn't being in it.
				ServerLevel level = levelOf(dimension);
				return level == null || level.noBlockCollision(null, new AABB(x - 0.3, y + 0.001, z - 0.3, x + 0.3, y + 1.8, z + 0.3));
			}

			@Override
			public boolean hasFloor(String dimension, double x, double y, double z) {
				// Something solid within half a block under their feet.
				ServerLevel level = levelOf(dimension);
				return level == null || !level.noBlockCollision(null, new AABB(x - 0.3, y - 0.5, z - 0.3, x + 0.3, y - 0.001, z + 0.3));
			}

			@Override
			public boolean solidAt(String dimension, double x, double y, double z) {
				ServerLevel level = levelOf(dimension);
				return level != null && !level.noBlockCollision(null, new AABB(x - 0.1, y - 0.1, z - 0.1, x + 0.1, y + 0.1, z + 0.1));
			}

			@Override
			public long worldTime() {
				return server == null ? Players.super.worldTime() : server.overworld().getOverworldClockTime();
			}

			@Override
			public boolean locatorBarOn() {
				return server != null && server.getGlobalGameRules().get(GameRules.LOCATOR_BAR);
			}
		}, ClocktowerServer::loadData);
		controller.attachVoice(voice);
	}

	/** Which of the game's shortcut items this is ("hand", "grimoire", "ping"), or "" for anything else. */
	public static String gameItem(ItemStack stack) {
		CustomData data = stack.isEmpty() ? null : stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? "" : data.copyTag().getStringOr(CircleStage.ITEM_DATA, "");
	}

	/**
	 * A player is throwing this item away: if it is one of the game's, it goes back into their inventory instead (the
	 * hand they threw it from, if that is free) and this says so. Anything else, or no room for it: false.
	 */
	public static boolean keepGameItem(ServerPlayer player, ItemStack stack) {
		if (gameItem(stack).isEmpty()) {
			return false;
		}
		Inventory inventory = player.getInventory();
		if (inventory.getSelectedItem().isEmpty()) {
			inventory.setSelectedItem(stack.copyAndClear());
		} else if (!inventory.add(stack)) {
			return false;
		}
		// Their own game has already taken it out of their hand: it is told what they really hold.
		player.inventoryMenu.sendAllDataToRemote();
		return true;
	}

	/** The world with this name ("minecraft:overworld"), if the server has it. */
	private static ServerLevel levelOf(String dimension) {
		if (server == null) {
			return null;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.dimension().identifier().toString().equals(dimension)) {
				return level;
			}
		}
		return null;
	}

	/** Development: is voice chat running, and which group a player is in (for the world check). */
	public static boolean voiceAvailable() {
		return voice.available();
	}

	public static Optional<UUID> voiceGroupOf(UUID player) {
		return voice.groupOf(player);
	}

	/** Called by the voice chat plugin: Clocktower can use Simple Voice Chat's groups. */
	static void useVoice(VoiceGroups groups) {
		voice = groups;
		if (controller != null) {
			controller.attachVoice(groups);
		}
	}

	/** Runs something on the server thread (voice chat's events may come from elsewhere). */
	static void onServerThread(Runnable task) {
		MinecraftServer current = server;
		if (current != null) {
			current.execute(task);
		}
	}

	/**
	 * Runs one of the circle's commands as the server. The circle is built from vanilla
	 * display entities this way, so it needs no extra code on players' clients.
	 *
	 * <p>Nothing is printed when a command works. A command that fails (a syntax error, or no
	 * such entity because the circle's chunks aren't loaded) is remembered in
	 * {@link #commandFailures()} and logged once per kind of failure.
	 */
	private static void runCommand(String command) {
		if (server == null) {
			return;
		}
		try {
			CommandSourceStack source = server.createCommandSourceStack().withSource(new CommandSource() {
				@Override
				public void sendSystemMessage(Component message) {
					commandFailed(command, message.getString());
				}

				@Override
				public boolean acceptsSuccess() {
					return false;
				}

				@Override
				public boolean acceptsFailure() {
					return true;
				}

				@Override
				public boolean shouldInformAdmins() {
					return false;
				}
			});
			server.getCommands().performPrefixedCommand(source, command);
		} catch (RuntimeException e) {
			commandFailed(command, String.valueOf(e));
		}
	}

	private static void commandFailed(String command, String why) {
		if (isExpectedFailure(command, why)) {
			return;
		}
		if (COMMAND_FAILURES.size() < MAX_REMEMBERED_FAILURES) {
			COMMAND_FAILURES.add(command + "  ->  " + why);
		}
		String kind = command.split(" ", 2)[0] + ": " + why;
		if (LOGGED_FAILURES.size() < 30 && LOGGED_FAILURES.add(kind)) {
			ClocktowerMod.LOGGER.warn("Clocktower: a circle command failed (this kind is logged once): {} -> {}", command, why);
		}
	}

	/**
	 * Commands that are allowed to do nothing: removing a circle that isn't there, standing up a
	 * player who isn't sitting, clearing a tag that isn't set, or setting a value that is already set.
	 */
	static boolean isExpectedFailure(String command, String why) {
		return why.startsWith("Nothing changed")
			|| command.startsWith("kill @e[") && why.startsWith("No entity was found")
			|| command.startsWith("team add ") && why.contains("already exists")
			|| command.contains(" run clear @s ") && why.contains("No items were found")
			|| command.endsWith(" dismount") && why.contains("is not riding")
			|| command.startsWith("tag ") && command.contains(" remove ") && why.contains("does not have this tag");
	}

	/** Circle commands that failed since the server started (at most a few hundred are kept). */
	public static List<String> commandFailures() {
		synchronized (COMMAND_FAILURES) {
			return List.copyOf(COMMAND_FAILURES);
		}
	}

	private static void onStopping(MinecraftServer stopping) {
		HUD_BARS.clear();
		if (controller != null && controller.storyteller().isPresent()) {
			ClocktowerMod.LOGGER.warn("Clocktower: the server is stopping with a game in progress; it will not be resumed.");
		}
		controller = null;
		server = null;
	}

	/** The most of a card's words that fit on a screen as the game's own title and subtitle. */
	private static final int TITLE_LETTERS = 30;
	private static final int SUBTITLE_LETTERS = 60;

	/** Puts a card on a player's screen: the mod's own notice, or without the client mod a title. Nothing is written in the chat. */
	private static void showCard(UUID playerId, String title, String detail) {
		ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(playerId);
		if (player == null) {
			return;
		}
		if (ClocktowerNetwork.hasClientMod(player)) {
			ServerPlayNetworking.send(player, new ClocktowerNetwork.CardPayload(title, detail == null ? "" : detail));
		} else {
			player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 100, 20));
			player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(ClocktowerNetwork.cut(title, TITLE_LETTERS))
				.withStyle(ChatFormatting.LIGHT_PURPLE)));
			player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(detail == null ? "" : ClocktowerNetwork.cut(detail, SUBTITLE_LETTERS))));
		}
	}

	private static void send(UUID playerId, Line line) {
		if (server == null) {
			return;
		}
		ServerPlayer player = server.getPlayerList().getPlayer(playerId);
		if (player == null) {
			return;
		}
		boolean modded = ClocktowerNetwork.hasClientMod(player);
		if (line.kind() == Line.Kind.CARD) {
			showCard(playerId, line.text(), line.detail());
		}
		if (modded && line.clickCommand() == null) {
			ServerPlayNetworking.send(player, new ClocktowerNetwork.LinePayload(line.kind().name().toLowerCase(Locale.ROOT), line.text()));
		}
		player.sendSystemMessage(ChatFormat.toComponent(line));
	}
}
