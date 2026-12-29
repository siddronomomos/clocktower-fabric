package dev.clocktower.client;

import dev.clocktower.client.ui.Ui;
import dev.clocktower.snapshot.Snapshot;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Players' faces, as their skins have them, and a seat's picture in a grimoire. A face is 8 pixels wide: at multiples of
 * that its pixels stay square.
 */
final class Faces {
	private Faces() {
	}

	/** Draws a player's face: their skin's while they are on the server, else the one the game gives their id. */
	static void draw(GuiGraphicsExtractor g, UUID uuid, int x, int y, int size, int tint) {
		Minecraft client = Minecraft.getInstance();
		PlayerInfo info = client.getConnection() == null ? null : client.getConnection().getPlayerInfo(uuid);
		PlayerSkin skin = info == null ? null : info.getSkin();
		PlayerFaceExtractor.extractRenderState(g, skin != null ? skin : DefaultPlayerSkin.get(uuid), x, y, size, tint);
	}

	/** An empty seat's picture: Minecraft's cushion, like the ones of the circle in the world. */
	private static ItemStack cushion;

	/** The cushion item, or null while there is none to draw (no world is loaded yet: the item isn't made then). */
	private static ItemStack cushion() {
		if (cushion == null && Minecraft.getInstance().level != null) {
			cushion = new ItemStack(Items.CUSHION.red());
		}
		return cushion;
	}

	/** A cushion as rows of pixels, for when the item can't be drawn: '#' red, '+' its light top, '-' its shadow, 'o' the button. */
	private static final String[] CUSHION_PIXELS = {
		"..++++++++..",
		".++++++++++.",
		"############",
		"#####oo#####",
		"############",
		"------------",
		".----------.",
	};

	private static void drawCushionPixels(GuiGraphicsExtractor g, int cx, int cy, int scale) {
		int x0 = cx - CUSHION_PIXELS[0].length() * scale / 2;
		int y0 = cy - CUSHION_PIXELS.length * scale / 2;
		for (int row = 0; row < CUSHION_PIXELS.length; row++) {
			for (int col = 0; col < CUSHION_PIXELS[row].length(); col++) {
				int colour = switch (CUSHION_PIXELS[row].charAt(col)) {
					case '#' -> 0xFFA82A22;
					case '+' -> 0xFFCC4A3C;
					case '-' -> 0xFF6E1812;
					case 'o' -> 0xFF4A0E0A;
					default -> 0;
				};
				if (colour != 0) {
					g.fill(x0 + col * scale, y0 + row * scale, x0 + (col + 1) * scale, y0 + (row + 1) * scale, colour);
				}
			}
		}
	}

	/**
	 * A seat's picture, where the app shows each player's camera or avatar: the player's face in a dark frame, greyed
	 * when they are dead and dim while they are away. An empty seat shows a cushion, waiting to be sat on.
	 */
	static void picture(GuiGraphicsExtractor g, Snapshot.Seat seat, int x, int y, int size, boolean alive, boolean hover) {
		g.fill(x, y, x + size, y + size, 0xC0140E18);
		g.outline(x - 1, y - 1, size + 2, size + 2, 0xC0000000);
		g.outline(x, y, size, size, hover ? 0xFFD0B4F4 : 0xFF8A62C0);
		if (seat.empty()) {
			ItemStack item = cushion();
			if (item == null) {
				drawCushionPixels(g, x + size / 2, y + size / 2, Math.max(1, (size - 8) / 12));
				return;
			}
			float scale = Math.max(1f, (size - 8) / 16f);
			g.pose().pushMatrix();
			g.pose().translate(x + size / 2f - 8 * scale, y + size / 2f - 8 * scale);
			g.pose().scale(scale, scale);
			g.fakeItem(item, 0, 0);
			g.pose().popMatrix();
			return;
		}
		// Whole pixels of the skin: the face is 8 pixels wide.
		int face = Math.max(8, (size - 4) / 8 * 8);
		int fx = x + (size - face) / 2;
		int fy = y + (size - face) / 2;
		// Both at once when both: a dead player's plate can't show that they are away.
		boolean away = !seat.connected();
		int tint = !alive ? (away ? 0xFF424242 : 0xFF6E6E6E) : away ? 0xFF9A9A9A : Ui.WHITE;
		if (!draw(g, seat, fx, fy, face, tint)) {
			g.fill(fx, fy, fx + face, fy + face, 0xFF3A3040);
			Ui.centred(g, "?", x + size / 2, y + size / 2 - 4, 1f, 0xFF8A7AA0, false);
		}
		// Whoever is talking: the app's orange ring round their picture.
		TalkingCues.ring(g, x, y, size, TalkingCues.level(seat));
	}

	/** The player's face from their skin, if the seat has a real Minecraft player; false if there's none. */
	static boolean draw(GuiGraphicsExtractor g, Snapshot.Seat seat, int x, int y, int size, int tint) {
		UUID uuid = ClientState.uuid(seat.uuid());
		if (uuid == null) {
			return false;
		}
		draw(g, uuid, x, y, size, tint);
		return true;
	}
}
