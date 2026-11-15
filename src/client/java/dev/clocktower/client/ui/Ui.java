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
}
