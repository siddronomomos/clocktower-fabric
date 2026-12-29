package dev.clocktower.mc;

import dev.clocktower.ClocktowerMod;
import dev.clocktower.server.Actor;
import dev.clocktower.server.Controller;
import dev.clocktower.server.IconPack;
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
 *   <li>{@link StatePayload} (server to client): the player's state, as {@link dev.clocktower.snapshot.SnapshotJson} writes it.</li>
 *   <li>{@link CardPayload} (server to client): an info card to show on screen.</li>
 *   <li>{@link LinePayload} (server to client): a feedback line, shown inside open screens.</li>
 *   <li>{@link OpenPayload} (server to client): open the grimoire (sent by {@code /clocktower} and the grimoire item),
 *       the message to a player, a player's own night cards, the Grimoire being shown to a player, or the list of
 *       players to ping; or that what was put together in one of them has been taken.</li>
 *   <li>{@link IconsPayload} (server to client): the server's character icons, once per player.</li>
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
		private static final int MOST_IN_TITLE = 512;
		private static final int MOST_IN_DETAIL = 2048;
		public static final Type<CardPayload> TYPE = new Type<>(ClocktowerMod.id("card"));
		public static final StreamCodec<RegistryFriendlyByteBuf, CardPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(MOST_IN_TITLE), CardPayload::title, ByteBufCodecs.stringUtf8(MOST_IN_DETAIL), CardPayload::detail, CardPayload::new);

		public CardPayload {
			title = cut(title, MOST_IN_TITLE);
			detail = cut(detail, MOST_IN_DETAIL);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record LinePayload(String kind, String text) implements CustomPacketPayload {
		private static final int MOST_LETTERS = 4096;
		public static final Type<LinePayload> TYPE = new Type<>(ClocktowerMod.id("line"));
		public static final StreamCodec<RegistryFriendlyByteBuf, LinePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(32), LinePayload::kind, ByteBufCodecs.stringUtf8(MOST_LETTERS), LinePayload::text, LinePayload::new);

		public LinePayload {
			text = cut(text, MOST_LETTERS);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Every character icon the server has, packed by {@code IconPack}. */
	public record IconsPayload(byte[] packed) implements CustomPacketPayload {
		public static final Type<IconsPayload> TYPE = new Type<>(ClocktowerMod.id("icons"));
		public static final StreamCodec<RegistryFriendlyByteBuf, IconsPayload> CODEC =
			StreamCodec.composite(ByteBufCodecs.byteArray(IconPack.MAX_PACKED_BYTES), IconsPayload::packed, IconsPayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/**
	 * Opens one of the mod's screens: {@code screen} "" is the grimoire, "message" the message to the player in {@code seat}
	 * (the Storyteller's), "cards" the player's own night cards, "grimoire" the Grimoire being shown to them, "ping" the
	 * list of players to ping. "sent" opens nothing: it says that the message or the answer just sent has been taken.
	 */
	public record OpenPayload(String screen, int seat) implements CustomPacketPayload {
		public static final Type<OpenPayload> TYPE = new Type<>(ClocktowerMod.id("open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(32), OpenPayload::screen, ByteBufCodecs.VAR_INT, OpenPayload::seat, OpenPayload::new);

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

	/** Text no longer than this: a message with much in it is cut short where it is only a notice. (The state has all of it.) */
	static String cut(String text, int most) {
		return text.length() <= most ? text : text.substring(0, most - 1) + "…";
	}

	/** Registers the payload types (both sides) and the server's action handler. */
	public static void register() {
		PayloadTypeRegistry.clientboundPlay().registerLarge(StatePayload.TYPE, StatePayload.CODEC, MAX_STATE_BYTES + 16);
		PayloadTypeRegistry.clientboundPlay().register(CardPayload.TYPE, CardPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LinePayload.TYPE, LinePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OpenPayload.TYPE, OpenPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().registerLarge(IconsPayload.TYPE, IconsPayload.CODEC, IconPack.MAX_PACKED_BYTES + 16);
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
		if (controller != null) {
			controller.handleAction(actor(player), json);
		}
	}
}
