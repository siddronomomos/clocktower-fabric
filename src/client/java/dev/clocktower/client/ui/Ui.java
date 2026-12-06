package dev.clocktower.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * Drawing the grimoire's own widgets. The pictures are GUI sprites in
 * {@code assets/clocktower/textures/gui/sprites/}; buttons, panels and
 * banners are nine-slice, so they stretch to any size. A resource pack can replace them.
 */
public final class Ui {
	public static final int WHITE = 0xFFFFFFFF;
	public static final int TEXT = 0xFFF2E6CC;
	public static final int TEXT_DIM = 0xFF9A8E7A;
	public static final int GOLD = 0xFFFFD060;
	/** Dark ink, for text on parchment. */
	public static final int INK = 0xFF2A1C10;

	private Ui() {
	}

	public static Identifier sprite(String name) {
		return Identifier.fromNamespaceAndPath("clocktower", name);
	}

	public static void sprite(GuiGraphicsExtractor g, String name, int x, int y, int w, int h) {
		g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite(name), x, y, w, h);
	}

	/** A sprite multiplied by a colour (ARGB): the seat rim in the team's colour, a dead player's greyed token. */
	public static void sprite(GuiGraphicsExtractor g, String name, int x, int y, int w, int h, int tint) {
		g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite(name), x, y, w, h, tint);
	}

	/** The dark leather panel used by the drawer and the cards. */
	public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		sprite(g, "panel", x, y, w, h);
	}

	public static Font font() {
		return Minecraft.getInstance().font;
	}

	/** Shortens text to a width, adding "…". */
	public static String fit(String text, int maxWidth) {
		Font font = font();
		if (text == null) {
			return "";
		}
		if (font.width(text) <= maxWidth) {
			return text;
		}
		return font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width("…"))) + "…";
	}

	/**
	 * A name under a token: on one line where it fits, on two where it has two words or more (broken at the space
	 * nearest its middle), and cut short only when a single word is too long.
	 */
	public static java.util.List<String> nameLines(String name, int maxWidth) {
		Font font = font();
		if (name == null) {
			return java.util.List.of("");
		}
		if (font.width(name) <= maxWidth) {
			return java.util.List.of(name);
		}
		int best = -1;
		for (int i = name.indexOf(' '); i >= 0; i = name.indexOf(' ', i + 1)) {
			if (best < 0 || Math.abs(2 * i - name.length()) < Math.abs(2 * best - name.length())) {
				best = i;
			}
		}
		if (best <= 0 || best >= name.length() - 1) {
			return java.util.List.of(fit(name, maxWidth));
		}
		return java.util.List.of(fit(name.substring(0, best), maxWidth), fit(name.substring(best + 1), maxWidth));
	}

	/** Centred text at a scale (1 = normal). */
	public static void centred(GuiGraphicsExtractor g, String text, int centreX, int y, float scale, int colour, boolean shadow) {
		g.pose().pushMatrix();
		g.pose().translate(centreX, y);
		g.pose().scale(scale, scale);
		g.text(font(), text, -font().width(text) / 2, 0, colour, shadow);
		g.pose().popMatrix();
	}

	public static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	/**
	 * Under a box opened from the grimoire: the grimoire itself, dimmed, as the app shows its boxes over the table.
	 * False if {@code under} is no grimoire (the box then has the usual background).
	 */
	public static boolean backdrop(GuiGraphicsExtractor g, net.minecraft.client.gui.screens.Screen under, int width, int height, float delta) {
		if (!(under instanceof Backdrop)) {
			return false;
		}
		if (under.width != width || under.height != height) {
			under.resize(width, height);
		}
		under.extractRenderState(g, -1, -1, delta);
		g.nextStratum();
		g.fill(0, 0, width, height, 0xA0000000);
		return true;
	}

	/** A screen that boxes opened from it are drawn over (the grimoires). */
	public interface Backdrop {
	}

	/** A dark box with a title along its top, as the app's boxes: returns where its inside begins. */
	public static int box(GuiGraphicsExtractor g, int x, int y, int w, int h, String title) {
		sprite(g, "menu", x, y, w, h);
		if (title == null || title.isEmpty()) {
			return y + 6;
		}
		centred(g, fit(title, w - 12), x + w / 2, y + 5, 1f, GOLD, false);
		g.fill(x + 6, y + 16, x + w - 6, y + 17, 0xFF6A5030);
		return y + 21;
	}
}
