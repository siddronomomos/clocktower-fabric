package dev.clocktower.client;

import com.google.gson.JsonObject;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * Choosing the edition (key 2 in the Storyteller's grimoire, before the game): the scripts this server has, each with
 * a few words about it and the tables it can be played on. Clicking a script chooses it, with its own table; clicking
 * a table chooses that script on that table. The table is what everyone's grimoire is laid on.
 */
final class EditionScreen extends Screen {
	/** What to say about a script, by a word of its name. The words are the mod's own. */
	private static final String[][] ABOUT = {
		{"trouble brewing", "Beginner. A little of everything: some learn things by themselves, some must act to learn them, and some just hope to be attacked."},
		{"bad moon rising", "Intermediate. Deaths, and many of them: Demons that kill more than once a night, and good players who can be kept alive a long time."},
		{"sects", "Intermediate. The strangest of the three: strong information every night, an evil team that changes sides and characters, and madness."}};
	private static final int ROW = 46;

	private record Swatch(String script, String table, int x, int y) {
	}

	private record Line(String script, int y) {
	}

	private final Screen parent;
	private final List<Swatch> swatches = new ArrayList<>();
	private final List<Line> lines = new ArrayList<>();
	private int scroll;

	EditionScreen(Screen parent) {
		super(Component.literal("Edition"));
		this.parent = parent;
	}

	/** The box, over the grimoire as in the app: x, y, w, h. */
	private int[] box() {
		int w = Math.min(width - 16, 560);
		int rows = Math.max(1, ClientState.objects(ClientState.state(), "scripts").size());
		int h = Math.min(height - 12, 21 + rows * ROW + 26);
		return new int[] {(width - w) / 2, (height - h) / 2, w, h};
	}

	@Override
	protected void init() {
		int[] b = box();
		addRenderableWidget(new CtButton(b[0] + b[2] / 2 - 50, b[1] + b[3] - 22, 100, 18, "Back", this::onClose));
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		if (!Ui.backdrop(g, parent, width, height, delta)) {
			super.extractBackground(g, mx, my, delta);
		}
	}

	private static String about(String name) {
		String lower = name.toLowerCase(Locale.ROOT);
		for (String[] entry : ABOUT) {
			if (lower.contains(entry[0])) {
				return entry[1];
			}
		}
		return "A script from this server's files.";
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		int[] b = box();
		Ui.box(g, b[0], b[1], b[2], b[3], "Select an edition");
		swatches.clear();
		lines.clear();
		JsonObject state = ClientState.state();
		String current = ClientState.str(state, "script", "");
		String table = GrimoireScreen.tableBlock(ClientState.str(state, "table", null), current);
		List<String> tables = ClientState.strings(state, "tables");
		int w = b[2] - 12;
		int left = b[0] + 6;
		int top = listTop();
		int bottom = listBottom();
		List<JsonObject> scripts = ClientState.objects(state, "scripts");
		scroll = Math.clamp(scroll, 0, Math.max(0, scripts.size() * ROW - (bottom - top)));
		g.enableScissor(left, top, left + w, bottom);
		int y = top - scroll;
		for (JsonObject script : scripts) {
			String key = ClientState.str(script, "key", "");
			String name = ClientState.str(script, "name", key);
			boolean playing = name.equals(current);
			boolean hover = my >= top && my < bottom && Ui.inside(mx, my, left, y, w, ROW - 4);
			g.fill(left, y, left + w, y + ROW - 4, playing ? 0x60806020 : hover ? 0x40FFFFFF : 0x30000000);
			if (playing) {
				g.outline(left, y, w, ROW - 4, Ui.GOLD);
			}
			// Its own table, as a picture of the edition.
			tile(g, GrimoireScreen.tableBlock(null, name), left + 4, y + 4, 34, 34);
			g.text(font, Ui.fit(name + (playing ? " (now playing)" : ""), w - 50), left + 44, y + 4, playing ? Ui.GOLD : colour(name), false);
			int ty = y + 15;
			List<FormattedCharSequence> words = font.split(Component.literal(about(name)), (int) ((w - 50) / 0.75f));
			for (FormattedCharSequence line : words.subList(0, Math.min(2, words.size()))) {
				g.pose().pushMatrix();
				g.pose().translate(left + 44, ty);
				g.pose().scale(0.75f, 0.75f);
				// (A shade lighter on the gold-lit row of the edition being played, to stay 4.5:1 there.)
				g.text(font, line, 0, 0, playing ? 0xFFA39783 : Ui.TEXT_DIM, false);
				g.pose().popMatrix();
				ty += 8;
			}
			// The tables it can be played on: its themes, as the app calls them.
			int sx = left + w - 4 - tables.size() * 20;
			int sy = y + ROW - 4 - 13;
			Ui.centred(g, "Theme:", sx - 18, sy + 2, 0.75f, Ui.TEXT, false);
			for (String block : tables) {
				tile(g, block, sx, sy, 18, 10);
				boolean chosen = playing && block.equals(table);
				if (chosen || my >= top && Ui.inside(mx, my, sx, sy, 18, 10)) {
					g.outline(sx - 1, sy - 1, 20, 12, chosen ? Ui.GOLD : Ui.WHITE);
				}
				swatches.add(new Swatch(key, block, sx, sy));
				sx += 20;
			}
			lines.add(new Line(key, y));
			y += ROW;
		}
		g.disableScissor();
		if (scripts.size() * ROW - 4 - scroll > bottom - top) {
			Ui.moreBelow(g, left, left + w, bottom);
		}
		super.extractRenderState(g, mx, my, delta);
	}

	/** Each edition's name in its own colour, as in the app: red, orange, purple; any other script white. */
	private static int colour(String name) {
		String lower = name.toLowerCase(Locale.ROOT);
		return lower.contains("trouble brewing") ? 0xFFE0503C : lower.contains("bad moon rising") ? 0xFFE8962C
			: lower.contains("sects") ? 0xFFB878E8 : Ui.WHITE;
	}

	/** Where the list of scripts begins and ends inside the box. */
	private int listTop() {
		return box()[1] + 21;
	}

	private int listBottom() {
		int[] b = box();
		return b[1] + b[3] - 26;
	}

	/** A piece of a table: the block it is laid with, darkened as it is behind the tokens. */
	private static void tile(GuiGraphicsExtractor g, String block, int x, int y, int w, int h) {
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Ui.EDGE);
		g.blit(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace("textures/block/" + block + ".png"), x, y, 0f, 0f, w, h, 1, 1, 1, 1, 0xFF9A9A9A);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		double x = event.x();
		double y = event.y();
		int[] b = box();
		if (!Ui.inside(x, y, b[0], b[1], b[2], b[3])) {
			// A click beside the box closes it, as in the app.
			onClose();
			return true;
		}
		if (y < listTop() || y >= listBottom()) {
			return false;
		}
		for (Swatch swatch : swatches) {
			if (Ui.inside(x, y, swatch.x(), swatch.y(), 18, 10)) {
				ClientState.act("script", "script", swatch.script());
				ClientState.act("table", "table", swatch.table());
				onClose();
				return true;
			}
		}
		int w = b[2] - 12;
		int left = b[0] + 6;
		for (Line line : lines) {
			if (Ui.inside(x, y, left, line.y(), w, ROW - 4)) {
				// Its own table comes with it.
				ClientState.act("script", "script", line.script());
				ClientState.act("table", "table", null);
				onClose();
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		scroll = Math.max(0, scroll - (int) (scrollY * 20));
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		minecraft.setScreenAndShow(parent);
	}
}
