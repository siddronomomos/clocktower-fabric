package dev.clocktower.mc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.server.Actor;
import dev.clocktower.server.Controller;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;

/**
 * The messages between the server and the Clocktower client mod.
 *
 * <ul>
 *   <li>{@link StatePayload} (server to client): the player's grimoire state as JSON.</li>
 *   <li>{@link CardPayload} (server to client): an info card to show on screen.</li>
 *   <li>{@link LinePayload} (server to client): a feedback line, shown inside open screens.</li>
 *   <li>{@link ActionPayload} (client to server): something done in a screen.</li>
 * </ul>
 *
 * Players without the client mod simply never receive these; they get chat instead.
 */
public final class ClocktowerNetwork {
	private static final int MAX_STATE_BYTES = 1 << 20;

	public record StatePayload(String json) implements CustomPacketPayload {
		public static final Type<StatePayload> TYPE = new Type<>(ClocktowerMod.id("state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC =
			StreamCodec.composite(ByteBufCodecs.stringUtf8(MAX_STATE_BYTES), StatePayload::json, StatePayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record CardPayload(String title, String detail) implements CustomPacketPayload {
		public static final Type<CardPayload> TYPE = new Type<>(ClocktowerMod.id("card"));
		public static final StreamCodec<RegistryFriendlyByteBuf, CardPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(512), CardPayload::title, ByteBufCodecs.stringUtf8(2048), CardPayload::detail, CardPayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record LinePayload(String kind, String text) implements CustomPacketPayload {
		public static final Type<LinePayload> TYPE = new Type<>(ClocktowerMod.id("line"));
		public static final StreamCodec<RegistryFriendlyByteBuf, LinePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(32), LinePayload::kind, ByteBufCodecs.stringUtf8(4096), LinePayload::text, LinePayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record ActionPayload(String json) implements CustomPacketPayload {
		public static final Type<ActionPayload> TYPE = new Type<>(ClocktowerMod.id("action"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ActionPayload> CODEC =
			StreamCodec.composite(ByteBufCodecs.stringUtf8(8192), ActionPayload::json, ActionPayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	private ClocktowerNetwork() {
	}

	/** Registers the payload types (both sides) and the server's action handler. */
	public static void register() {
		PayloadTypeRegistry.clientboundPlay().registerLarge(StatePayload.TYPE, StatePayload.CODEC, MAX_STATE_BYTES + 16);
		PayloadTypeRegistry.clientboundPlay().register(CardPayload.TYPE, CardPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LinePayload.TYPE, LinePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ActionPayload.TYPE, ActionPayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(ActionPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> handleAction(player, payload.json()));
		});
	}

	static boolean hasClientMod(ServerPlayer player) {
		return ServerPlayNetworking.canSend(player, StatePayload.TYPE);
	}

	static Actor actor(ServerPlayer player) {
		boolean canHost = player.checkPermission(ClocktowerCommands.STORYTELLER, PermissionLevel.GAMEMASTERS);
		return new Actor(player.getUUID(), player.getScoreboardName(), canHost);
	}

	private static void handleAction(ServerPlayer player, String json) {
		Controller controller = ClocktowerServer.controller();
		if (controller == null) {
			return;
		}
		Actor actor = actor(player);
		// A few actions need the server's player list, so they're handled here.
		try {
			JsonElement parsed = JsonParser.parseString(json);
			if (parsed.isJsonObject()) {
				JsonObject o = parsed.getAsJsonObject();
				String action = o.has("a") ? o.get("a").getAsString() : "";
				switch (action) {
					case "addall" -> {
						for (ServerPlayer online : player.level().getServer().getPlayerList().getPlayers()) {
							boolean seated = controller.seatNames().stream().anyMatch(n -> n.equalsIgnoreCase(online.getScoreboardName()));
							if (!online.getUUID().equals(player.getUUID()) && !seated) {
								controller.addPlayer(actor, online.getUUID(), online.getScoreboardName());
							}
						}
						return;
					}
					case "circle.here" -> {
						controller.setCircle(actor, player.level().dimension().identifier().toString(),
							player.getX(), player.getY(), player.getZ());
						return;
					}
					case "add", "traveller" -> {
						String name = o.get("player").getAsString();
						ServerPlayer target = player.level().getServer().getPlayerList().getPlayerByName(name);
						if (target == null) {
							controller.error(actor, name + " isn't online.");
							return;
						}
						if (action.equals("add")) {
							controller.addPlayer(actor, target.getUUID(), target.getScoreboardName());
						} else {
							controller.addTraveller(actor, target.getUUID(), target.getScoreboardName(),
								o.get("character").getAsString(), o.get("team").getAsString());
						}
						return;
					}
					default -> {
					}
				}
			}
		} catch (RuntimeException e) {
			// Fall through: the controller reports unreadable actions to the player.
		}
		controller.handleAction(actor, json);
	}
}
