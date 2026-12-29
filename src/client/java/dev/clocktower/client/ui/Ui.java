package dev.clocktower.client.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * Drawing the grimoire's own widgets. The pictures are GUI sprites in
 * {@code assets/clocktower/textures/gui/sprites/}; buttons, panels and
 * banners are nine-slice, so they stretch to any size. A resource pack can replace them.
 */
public final class Ui {
	public static final int WHITE = 0xFFFFFFFF;
	public static final int TEXT = 0xFFF2E6CC;
	/** A box's or a button's own dim words: a greyed button, what to type, a few words about a row. */
	public static final int TEXT_DIM = 0xFF9A8E7A;
	/** Words that matter less than those beside them, in the grimoire's panel and on its table. */
	public static final int GREY = 0xFFA0A0A0;
	public static final int GOLD = 0xFFFFD060;
	/** Gold with white words on it (a first night's number, the title bar of the cog menu): dark enough to read them. */
	public static final int GOLD_FILL = 0xFF967105;
	/** Dark ink, for text on parchment. */
	public static final int INK = 0xFF2A1C10;
	/** The dark edge round a small picture: a badge on a token, a night's number, a tile, a house. */
	public static final int EDGE = 0xFF14100C;
	/**
	 * The character types' colours for words on a dark ground: the app's team colours (#1f65ff, #46d5ff, #ff6900,
	 * #ce0100), each at its own hue and light enough to be read there. (Their ink on parchment is
	 * GrimoireScreen.typeColor.)
	 */
	public static final int TOWNSFOLK = 0xFF6AAEFF;
	public static final int OUTSIDER = 0xFF7ADCEB;
	public static final int MINION = 0xFFFF8A5A;
	public static final int DEMON = 0xFFFF3A3A;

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
	 * Splits text into at most {@code maxLines} lines at spaces, never inside a word: what is too long, a word or the rest
	 * of the text, ends in "…".
	 */
	public static List<String> wrap(String text, int maxWidth, int maxLines) {
		Font font = font();
		List<String> lines = new ArrayList<>();
		if (text == null || text.isBlank() || maxLines <= 0) {
			return lines;
		}
		StringBuilder line = new StringBuilder();
		for (String word : text.trim().split("\\s+")) {
			String candidate = line.isEmpty() ? word : line + " " + word;
			if (font.width(candidate) <= maxWidth) {
				line.setLength(0);
				line.append(candidate);
			} else {
				if (!line.isEmpty()) {
					lines.add(line.toString());
				}
				line.setLength(0);
				line.append(word);
			}
		}
		if (!line.isEmpty()) {
			lines.add(line.toString());
		}
		if (lines.size() > maxLines) {
			List<String> kept = new ArrayList<>(lines.subList(0, maxLines));
			kept.set(maxLines - 1, kept.get(maxLines - 1) + " " + String.join(" ", lines.subList(maxLines, lines.size())));
			lines = kept;
		}
		lines.replaceAll(l -> fit(l, maxWidth));
		return lines;
	}

	/** These widths where all of them fit in the room; where they don't, the longest give way, as little as it takes. */
	public static int[] givingWay(int[] widths, int room) {
		int most = Arrays.stream(widths).max().orElse(0);
		while (most > 0 && capped(widths, most) > room) {
			most--;
		}
		int cap = most;
		return Arrays.stream(widths).map(width -> Math.min(width, cap)).toArray();
	}

	private static int capped(int[] widths, int cap) {
		return Arrays.stream(widths).map(width -> Math.min(width, cap)).sum();
	}

	/**
	 * A name under a token: on one line where it fits, on two where it has two words or more (broken at the space
	 * nearest its middle), and cut short only when a single word is too long.
	 */
	public static List<String> nameLines(String name, int maxWidth) {
		Font font = font();
		if (name == null) {
			return List.of("");
		}
		if (font.width(name) <= maxWidth) {
			return List.of(name);
		}
		int best = -1;
		for (int i = name.indexOf(' '); i >= 0; i = name.indexOf(' ', i + 1)) {
			if (best < 0 || Math.abs(2 * i - name.length()) < Math.abs(2 * best - name.length())) {
				best = i;
			}
		}
		if (best <= 0 || best >= name.length() - 1) {
			return List.of(fit(name, maxWidth));
		}
		return List.of(fit(name.substring(0, best), maxWidth), fit(name.substring(best + 1), maxWidth));
	}

	/** Centred text at a scale (1 = normal). */
	public static void centred(GuiGraphicsExtractor g, String text, int centreX, int y, float scale, int colour, boolean shadow) {
		g.pose().pushMatrix();
		g.pose().translate(centreX, y);
		g.pose().scale(scale, scale);
		g.text(font(), text, -font().width(text) / 2, 0, colour, shadow);
		g.pose().popMatrix();
	}

	/** What every list that goes on below what is shown says, in small grey words. */
	public static final String MORE_BELOW = "▼ scroll for more";

	/**
	 * A list that is cut off at its bottom edge says that it goes on: a dark strip over its last rows, from
	 * {@code left} to {@code right} and ending at {@code bottom}, with {@link #MORE_BELOW} on it.
	 */
	public static void moreBelow(GuiGraphicsExtractor g, int left, int right, int bottom) {
		g.fill(left, bottom - 10, right, bottom, 0xE0141014);
		centred(g, MORE_BELOW, (left + right) / 2, bottom - 8, 0.75f, GREY, true);
	}

	/**
	 * The same for a list that only ever shows whole rows, so has nothing cut off to hint with: the words alone, ending
	 * at {@code right} on the row under the list (beside its Back), or only their arrow where there is less room than
	 * {@code room} for them.
	 */
	public static void moreBeside(GuiGraphicsExtractor g, int right, int y, int room) {
		String cue = font().width(MORE_BELOW) * 0.75f <= room ? MORE_BELOW : MORE_BELOW.substring(0, 1);
		centred(g, cue, right - (int) Math.ceil(font().width(cue) * 0.75f / 2), y, 0.75f, GREY, true);
	}

	public static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	/**
	 * Under a box opened from the grimoire: the grimoire itself, dimmed, as the app shows its boxes over the table.
	 * False if {@code under} is no grimoire (the box then has the usual background).
	 */
	public static boolean backdrop(GuiGraphicsExtractor g, Screen under, int width, int height, float delta) {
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

	/**
	 * A tooltip beside the mouse, kept on a screen this large: its lines wrapped at {@code wrapAt}, the first of them
	 * white and the rest dimmer.
	 */
	public static void tooltip(GuiGraphicsExtractor g, List<String> text, int wrapAt, int mx, int my, int width, int height) {
		Font font = font();
		List<FormattedCharSequence> lines = new ArrayList<>();
		text.forEach(line -> lines.addAll(font.split(Component.literal(line), wrapAt)));
		int w = 0;
		for (FormattedCharSequence line : lines) {
			w = Math.max(w, font.width(line));
		}
		int h = lines.size() * 10;
		int x = Math.max(4, Math.min(mx + 10, width - w - 8));
		int y = Math.max(4, Math.min(my + 10, height - h - 6));
		sprite(g, "menu", x - 4, y - 4, w + 8, h + 7);
		for (int i = 0; i < lines.size(); i++) {
			g.text(font, lines.get(i), x, y + i * 10, i == 0 ? WHITE : 0xFFC8C0B0);
		}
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
