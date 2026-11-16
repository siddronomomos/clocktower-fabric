package dev.clocktower.client;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.server.IconPack;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Character icons for the screens: {@code assets/clocktower/textures/character/<id>_g.png},
 * {@code _e} and {@code _n} (good, evil and neutral). Every icon is 16x16 pixel art; where the
 * screens show one larger, its pixels are simply drawn bigger, never smoothed.
 * They come from the mod's own assets, so any of them can be replaced with a resource pack
 * (or by changing the files in the mod). Reminder tokens show the icon of the character they
 * belong to.
 *
 * <p>A server can also send icons for its own homebrew characters ({@code config/clocktower/icons});
 * they're used where the assets have none.
 */
final class Icons {
	/** Every icon is this many pixels square. Drawn at whole multiples of it, its pixels stay square. */
	static final int SIZE = 16;

	private record Icon(Identifier texture, int width, int height) {
	}

	/** Icons a server sent, for characters the assets have none for. */
	private static final Map<String, Icon> SERVER = new HashMap<>();
	/** Whether an asset exists, looked up once per screen. */
	private static final Map<Identifier, Boolean> EXISTS = new HashMap<>();

	private Icons() {
	}

	/** Forgets which assets exist (resource packs may have changed); called when a screen opens. */
	static void refresh() {
		EXISTS.clear();
	}

	/** Replaces the server's icons with the ones in a packed block from the server. */
	static void receive(byte[] packed) {
		Minecraft client = Minecraft.getInstance();
		SERVER.values().forEach(icon -> client.getTextureManager().release(icon.texture()));
		SERVER.clear();
		IconPack.unpack(packed).forEach((key, png) -> {
			try {
				NativeImage image = NativeImage.read(png);
				Identifier id = ClocktowerMod.id("server_icons/" + key);
				client.getTextureManager().register(id, new DynamicTexture(() -> "Clocktower icon " + key, image));
				SERVER.put(key, new Icon(id, image.getWidth(), image.getHeight()));
			} catch (IOException | RuntimeException e) {
				ClocktowerMod.LOGGER.warn("Clocktower: skipped the icon {} ({})", key, e.getMessage());
			}
		});
		ClocktowerMod.LOGGER.info("Clocktower: {} character icons received from the server", SERVER.size());
	}

	/** The mod always has icons (its own assets). */
	static boolean any() {
		return true;
	}

	/**
	 * Draws a character's icon: its own, or its type's (townsfolk, demon ...) for characters
	 * without one.
	 *
	 * @param character a character from the grimoire state (with "id" and "type"), or null
	 * @param team      "good", "evil", or null for the neutral version
	 * @param tint      0xAARRGGBB multiplied into the icon (white for none)
	 * @return true if something was drawn
	 */
	static boolean draw(GuiGraphicsExtractor g, JsonObject character, String team, int x, int y, int size, int tint) {
		if (character == null) {
			return false;
		}
		for (String key : IconPack.candidates(ClientState.str(character, "id", ""), ClientState.str(character, "type", null), team)) {
			Icon icon = find(key);
			if (icon != null) {
				blit(g, icon, x, y, size, tint);
				return true;
			}
		}
		return false;
	}

	/**
	 * Draws a reminder token: the icon of the character it belongs to, in that character's usual
	 * colours (blue for Townsfolk and Outsiders, red for Minions and Demons).
	 *
	 * @param sourceId the character the token belongs to
	 * @return false if it belongs to no character (a custom note), so nothing was drawn
	 */
	static boolean drawToken(GuiGraphicsExtractor g, String sourceId, int x, int y, int size, int tint) {
		if (sourceId == null || sourceId.isBlank()) {
			return false;
		}
		JsonObject character = characterById(sourceId);
		return draw(g, character, usualTeam(character), x, y, size, tint);
	}

	/** A character from the grimoire state, or just its id if the state doesn't list it (off the script). */
	static JsonObject characterById(String id) {
		for (JsonObject c : ClientState.objects(ClientState.state(), "characters")) {
			if (id.equals(ClientState.str(c, "id", ""))) {
				return c;
			}
		}
		JsonObject unknown = new JsonObject();
		unknown.addProperty("id", id);
		return unknown;
	}

	/** An icon by key from the assets, else from the server. */
	private static Icon find(String key) {
		Icon own = asset("textures/character/" + key + ".png");
		return own != null ? own : SERVER.get(key);
	}

	/**
	 * The largest size up to {@code room} at which an icon's pixels are all the same size on screen: a whole
	 * multiple of 16, or of 8 where the GUI scale is even. At least 8.
	 */
	static int crispSize(int room) {
		int step = Minecraft.getInstance().getWindow().getGuiScale() % 2 == 0 ? SIZE / 2 : SIZE;
		return Math.max(SIZE / 2, room / step * step);
	}

	private static Icon asset(String path) {
		Identifier id = ClocktowerMod.id(path);
		boolean exists = EXISTS.computeIfAbsent(id, i -> Minecraft.getInstance().getResourceManager().getResource(i).isPresent());
		// The whole texture is drawn whatever its real size, so a resource pack may use any size.
		return exists ? new Icon(id, 1, 1) : null;
	}

	private static void blit(GuiGraphicsExtractor g, Icon icon, int x, int y, int size, int tint) {
		g.blit(RenderPipelines.GUI_TEXTURED, icon.texture(), x, y, 0f, 0f, size, size, icon.width(), icon.height(),
			icon.width(), icon.height(), tint);
	}



	/** The alignment a character type normally has: used to colour icons in lists. */
	static String usualTeam(JsonObject character) {
		return switch (ClientState.str(character, "type", "")) {
			case "townsfolk", "outsider" -> "good";
			case "minion", "demon" -> "evil";
			default -> null;
		};
	}
}
