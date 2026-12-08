package dev.clocktower.client;

import com.google.gson.JsonObject;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.mc.Talking;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.player.Player;

/**
 * Showing who is talking (see {@link Talking}: whoever this player hears through Simple Voice Chat).
 *
 * <ul>
 * <li><b>In the grimoire</b>, the app's way: an orange ring round the talker's picture, and their name in orange.</li>
 * <li><b>In the world</b>, a ring of orange glints over the talker's head.</li>
 * <li><b>On the screen</b>, at its left edge: the faces and names of whoever is talking, each in an orange ring. That
 * is how someone behind you, or watching a show with you (a spectator has no head to see), is seen to talk.</li>
 * </ul>
 */
final class TalkingCues {
	private TalkingCues() {
	}

	/** The app's ring: the orange it frames a talker's picture with. */
	static final int ORANGE = 0xFFFFA42E;

	private static int orange(float level, int alpha) {
		return Math.round(Math.clamp(level, 0f, 1f) * alpha) << 24 | ORANGE & 0xFFFFFF;
	}

	/** How plainly a player's talking shows (see {@link Talking#level}): this player's own microphone for themselves. */
	static float level(UUID who) {
		Minecraft client = Minecraft.getInstance();
		return who == null ? 0 : Talking.level(who, client.player != null && who.equals(client.player.getUUID()));
	}

	/** The seat's player's, or 0 for a seat nobody real sits in. */
	static float level(JsonObject seat) {
		try {
			return level(UUID.fromString(ClientState.str(seat, "uuid", "")));
		} catch (IllegalArgumentException e) {
			return 0;
		}
	}

	/** The ring round a picture (x, y, size): two pixels of the app's orange, and a faint glow outside them. */
	static void ring(GuiGraphicsExtractor g, int x, int y, int size, float level) {
		if (level <= 0) {
			return;
		}
		g.outline(x - 3, y - 3, size + 6, size + 6, orange(level, 0x60));
		g.outline(x - 2, y - 2, size + 4, size + 4, orange(level, 0xFF));
		g.outline(x - 1, y - 1, size + 2, size + 2, orange(level, 0xFF));
	}

	/** A talker's name on their plate: a darker orange, to be read on the plate's parchment. */
	private static final int NAME_ORANGE = 0xB85A00;

	/** A name's colour: orange while its player talks, {@code usual} otherwise (and in between as it fades). */
	static int nameColour(int usual, float level) {
		if (level <= 0) {
			return usual;
		}
		int out = 0xFF000000;
		for (int shift = 0; shift <= 16; shift += 8) {
			int from = usual >> shift & 0xFF;
			int to = NAME_ORANGE >> shift & 0xFF;
			out |= Math.round(from + (to - from) * Math.min(1f, level)) << shift;
		}
		return out;
	}

	// ---------------------------------------------------------------- in the world

	/**
	 * The ring over a talker's head: how far over the top of them it is, how wide, and how far round it the next spark
	 * is. Its sparks are the game's own orange glints (the ones of waxed copper): they glow, so the ring shows in the
	 * dark too, and each lasts a second or so.
	 */
	private static final double HALO_UP = 0.4;
	private static final double HALO_RADIUS = 0.36;
	private static final double HALO_STEP = Math.toRadians(77);
	private static final int HALO_EVERY = 2;
	private static long age;

	/**
	 * Every other tick: a spark on the ring over the head of everyone who is talking, a good way further round each
	 * time. A dozen or so are there at once: a thin crown of orange glints, not a blaze.
	 */
	static void tick(Minecraft client) {
		if (client.level == null || client.player == null) {
			Talking.clear();
			return;
		}
		if (client.isPaused()) {
			return;
		}
		age++;
		if (age % HALO_EVERY != 0) {
			return;
		}
		for (Player player : client.level.players()) {
			boolean self = player == client.player;
			// Not round one's own eyes; and not for whoever can't be seen (a spectator watching a show).
			if (self && client.options.getCameraType().isFirstPerson() || player.isSpectator() || player.isInvisible()) {
				continue;
			}
			if (Talking.level(player.getUUID(), self) < 1) {
				continue;
			}
			double angle = age * HALO_STEP + player.getId();
			client.level.addAlwaysVisibleParticle(ParticleTypes.WAX_ON, true,
				player.getX() + Math.cos(angle) * HALO_RADIUS, player.getY() + player.getBbHeight() + HALO_UP,
				player.getZ() + Math.sin(angle) * HALO_RADIUS, 0, 0, 0);
		}
	}

	// ---------------------------------------------------------------- on the screen

	/** The faces down the left edge: how large, how many at most, and how high up the screen they begin. */
	private static final int FACE = 12;
	private static final int MOST = 6;
	private static final float NAME = 0.75f;

	/**
	 * Whoever else is talking, at the left edge of the screen: their face in the app's orange ring, and their name.
	 * Nothing while nobody talks. (Not over the grimoire, which rings their pictures itself.)
	 */
	static void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.gui.screen() instanceof GrimoireScreen) {
			return;
		}
		List<UUID> talking = Talking.others();
		if (talking.isEmpty()) {
			return;
		}
		int shown = Math.min(talking.size(), MOST);
		int step = FACE + 7;
		int y = g.guiHeight() * 2 / 5 - shown * step / 2;
		for (int i = 0; i < shown; i++) {
			UUID who = talking.get(i);
			float level = Talking.level(who, false);
			if (level <= 0) {
				continue;
			}
			String name = name(client, who);
			int nameWidth = (int) Math.ceil(Ui.font().width(name) * NAME);
			int x = 5;
			g.fill(x - 4, y - 4, x + FACE + 6 + nameWidth + 3, y + FACE + 4, Math.round(level * 0x90) << 24);
			PlayerInfo info = client.getConnection() == null ? null : client.getConnection().getPlayerInfo(who);
			int tint = Math.round(level * 255) << 24 | 0xFFFFFF;
			PlayerFaceExtractor.extractRenderState(g, info != null ? info.getSkin() : DefaultPlayerSkin.get(who), x, y, FACE, tint);
			ring(g, x, y, FACE, level);
			g.pose().pushMatrix();
			g.pose().translate(x + FACE + 6, y + (FACE - 8 * NAME) / 2f + 1);
			g.pose().scale(NAME, NAME);
			g.text(Ui.font(), name, 0, 0, Math.round(Math.max(level, 0.05f) * 255) << 24 | 0xFFD9A0, true);
			g.pose().popMatrix();
			y += step;
		}
	}

	/** A talker's name: as the game they are in has it, or as the server lists them. */
	private static String name(Minecraft client, UUID who) {
		String id = who.toString();
		for (JsonObject seat : ClientState.objects(ClientState.ownState(), "seats")) {
			if (id.equals(ClientState.str(seat, "uuid", ""))) {
				return ClientState.str(seat, "name", "?");
			}
		}
		if (id.equals(ClientState.str(ClientState.ownState(), "storytellerId", ""))) {
			return ClientState.str(ClientState.ownState(), "storyteller", "Storyteller");
		}
		PlayerInfo info = client.getConnection() == null ? null : client.getConnection().getPlayerInfo(who);
		return info == null ? "?" : info.getProfile().name();
	}
}
