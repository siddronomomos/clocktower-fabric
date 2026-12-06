package dev.clocktower.client;

import com.google.gson.JsonObject;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The town (key 3 in the Storyteller's grimoire, or the cog): everything that is placed in the world, in one screen.
 *
 * <ul>
 *   <li>the circle;</li>
 *   <li>for each seat, by its number: its own place (when it isn't on the circle), its player's home spot (where they
 *       are sent) and that home's door (walking through it at night is its private voice group);</li>
 *   <li>the public places with a door of their own (a graveyard, a church...).</li>
 * </ul>
 *
 * <p>Each is set where the Storyteller stands when they press its button; a door also takes the way they look as the
 * side the house is on. They are kept with the world, so they are set once and are the same for every Storyteller
 * who runs a game there.
 */
final class TownScreen extends Screen {
	private static final int ROW = 15;
	private static final int BUTTON_H = 13;
	private static final int GREEN = 0xFF7BD88F;
	/** The most seats the world keeps places for. */
	private static final int MAX_SEATS = 30;

	private record Hit(int x, int y, int w, int h, Runnable action, List<String> tip) {
	}

	private final Screen parent;
	private final List<Hit> hits = new ArrayList<>();
	/** How far the list is scrolled, and how many more seats it shows: as they were left, the next time it opens. */
	private static int scroll;
	private static int extraRows;
	private int contentHeight;

	TownScreen(Screen parent) {
		super(Component.literal("The town"));
		this.parent = parent;
	}

	private static JsonObject town() {
		JsonObject town = ClientState.obj(ClientState.state(), "town");
		return town == null ? new JsonObject() : town;
	}

	private int listTop() {
		return 46;
	}

	private int listBottom() {
		return height - 30;
	}

	@Override
	protected void init() {
		int bw = Math.min(112, (width - 24) / 4);
		int x = width / 2 - (4 * bw + 12) / 2;
		int y = height - 24;
		addRenderableWidget(new CtButton(x, y, bw, 20, "Build circle here", () -> here(() -> ClientState.act("place.centre")))
			.tooltip("The middle of the circle of seats is where you stand"));
		addRenderableWidget(new CtButton(x + bw + 4, y, bw, 20, "Add a place here…", () -> minecraft.setScreenAndShow(
			new TextScreen(this, "A place's name (stand in its doorway, looking in)", "Graveyard, Church...", "",
				name -> here(() -> ClientState.act("place.add", "name", name)))))
			.tooltip("A public place with a door: by day, whoever walks in talks privately there. Stand in its doorway and look inside."));
		addRenderableWidget(new CtButton(x + 2 * (bw + 4), y, bw, 20, "Show the doors", () -> {
			ClientState.act("doors.show");
			minecraft.setScreenAndShow(null);
		}).tooltip("Closes this and marks every door in the world for ten seconds"));
		addRenderableWidget(new CtButton(x + 3 * (bw + 4), y, bw, 20, "Back", this::onClose).style(CtButton.Style.PRIMARY));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0xD0080810);
		hits.clear();
		JsonObject town = town();
		int w = Math.min(width - 16, 470);
		int left = (width - w) / 2;
		g.centeredText(font, "The town", width / 2, 6, Ui.GOLD);
		Ui.centred(g, "Kept with this world: the same for every Storyteller here. Stand at a spot, then press its button.",
			width / 2, 18, width < 480 ? 0.5f : 0.75f, Ui.TEXT_DIM, false);
		String circle = ClientState.bool(town, "placed")
			? "Circle: built at " + ClientState.str(ClientState.obj(town, "centre"), "at", "?") + " (" + shortDimension(ClientState.str(town, "dimension", "")) + ")"
			: "Circle: not built yet. Stand in the town square and press \"Build circle here\".";
		g.text(font, Ui.fit(circle, w), left, 31, ClientState.bool(town, "placed") ? Ui.TEXT : Ui.GOLD, false);

		int top = listTop();
		int bottom = listBottom();
		g.fill(left - 4, top - 2, left + w + 4, bottom + 2, 0x60000000);
		g.enableScissor(left - 4, top, left + w + 4, bottom);
		int y = top - scroll;

		// The seats, by number.
		int cell = Math.clamp((w - 96) / 3, 62, 100);
		int nameW = w - 3 * cell;
		int x0 = left + nameW;
		g.text(font, "Seat", left, y + 2, Ui.GOLD, false);
		g.text(font, "Its place", x0, y + 2, Ui.GOLD, false);
		g.text(font, "Home spot", x0 + cell, y + 2, Ui.GOLD, false);
		g.text(font, "Door", x0 + 2 * cell, y + 2, Ui.GOLD, false);
		y += ROW;
		List<JsonObject> rows = ClientState.objects(town, "seats");
		List<JsonObject> seats = ClientState.objects(ClientState.state(), "seats");
		int count = Math.min(MAX_SEATS, Math.max(rows.size(), seats.size()) + extraRows);
		boolean inside = my >= top && my < bottom;
		for (int i = 0; i < count; i++) {
			JsonObject row = i < rows.size() ? rows.get(i) : new JsonObject();
			String who = i < seats.size() && !ClientState.bool(seats.get(i), "empty") ? ClientState.str(seats.get(i), "name", "") : "";
			if (i % 2 == 1) {
				g.fill(left - 2, y - 1, left + w + 2, y + ROW - 1, 0x18FFFFFF);
			}
			g.text(font, Ui.fit((i + 1) + (who.isEmpty() ? "" : "  " + who), nameW - 4), left, y + 2, who.isEmpty() ? Ui.TEXT_DIM : Ui.TEXT, false);
			cell(g, x0, y, cell - 4, mx, my, inside, "seat", i, ClientState.obj(row, "seat"),
				"On the circle", "Seat " + (i + 1) + " sits where you stand, instead of on the circle");
			cell(g, x0 + cell, y, cell - 4, mx, my, inside, "home", i, ClientState.obj(row, "home"),
				"Not set", "Where seat " + (i + 1) + "'s player is sent by \"Everyone home\": where you stand, looking the way you look");
			cell(g, x0 + 2 * cell, y, cell - 4, mx, my, inside, "door", i, ClientState.obj(row, "door"),
				"Not set", "The doorway of seat " + (i + 1) + "'s home: stand in it and look into the house");
			y += ROW;
		}
		if (count < MAX_SEATS) {
			button(g, left, y, 84, mx, my, inside, "More seats", Ui.TEXT, () -> extraRows += 4,
				List.of("Shows more seat numbers, to lay out a town for more players than are seated now"));
			y += ROW;
		}

		// The public places.
		y += 6;
		g.text(font, "Places", left, y + 2, Ui.GOLD, false);
		y += ROW;
		List<JsonObject> places = ClientState.objects(town, "places");
		if (places.isEmpty()) {
			String none = "None yet. Stand in a place's doorway, look in, and press \"Add a place here\".";
			if (font.width(none) <= w) {
				g.text(font, none, left, y + 2, Ui.TEXT_DIM, false);
			} else {
				// (Smaller rather than cut short.)
				g.pose().pushMatrix();
				g.pose().translate(left, y + 3);
				g.pose().scale(0.75f, 0.75f);
				g.text(font, Ui.fit(none, (int) (w / 0.75f)), 0, 0, Ui.TEXT_DIM, false);
				g.pose().popMatrix();
			}
			y += ROW;
		}
		for (JsonObject place : places) {
			String name = ClientState.str(place, "name", "?");
			g.text(font, Ui.fit(name, nameW - 4), left, y + 2, Ui.TEXT, false);
			g.text(font, Ui.fit("door " + ClientState.str(place, "at", "?") + ", in: " + ClientState.str(place, "inside", "?") + wide(place),
				left + w - 126 - x0), x0, y + 2, Ui.TEXT_DIM, false);
			button(g, left + w - 122, y, 70, mx, my, inside, "Door here", Ui.TEXT, () -> here(() -> ClientState.act("place.add", "name", name)),
				List.of("Moves " + name + "'s door to where you stand: in the doorway, looking in"));
			button(g, left + w - 48, y, 48, mx, my, inside, "Remove", 0xFFE08080, () -> ClientState.act("place.remove", "name", name),
				List.of("Removes " + name + " and its door"));
			y += ROW;
		}
		contentHeight = y + scroll - top;
		g.disableScissor();
		scroll = Math.clamp(scroll, 0, Math.max(0, contentHeight - (bottom - top)));

		super.extractRenderState(g, mx, my, delta);
		for (Hit hit : hits) {
			if (Ui.inside(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) {
				tooltip(g, hit.tip(), mx, my);
				break;
			}
		}
	}

	/** A doorway wider than one block says so (a double door: ", 2 wide"). */
	private static String wide(JsonObject door) {
		int width = ClientState.integer(door, "width", 1);
		return width > 1 ? ", " + width + " wide" : "";
	}

	/**
	 * Something is set where the Storyteller stands: the screens close, back to the world, because the next thing is
	 * always to walk on to the next spot. (What was set is said in the chat.)
	 */
	private void here(Runnable set) {
		set.run();
		minecraft.setScreenAndShow(null);
	}

	/**
	 * One of a seat's three spots: a button that sets it where the Storyteller stands (with a green mark and where it
	 * is, once set), and a cross that clears it.
	 */
	private void cell(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my, boolean inside, String what, int index, JsonObject spot,
	                  String unset, String how) {
		boolean set = spot != null;
		int main = set ? w - 14 : w;
		String label = set ? ClientState.str(spot, "at", "set") : "Set here";
		List<String> tip = new ArrayList<>();
		tip.add(how);
		if (set) {
			tip.add("Now: " + ClientState.str(spot, "at", "?") + (spot.has("inside") ? ", the house to the " + ClientState.str(spot, "inside", "?") : "")
				+ (spot.has("looks") ? ", looking " + ClientState.str(spot, "looks", "?") : "") + wide(spot) + ". Click to move it to where you stand.");
		} else {
			tip.add(unset + ". Click to set it where you stand.");
		}
		button(g, x, y, main, mx, my, inside, label, set ? GREEN : Ui.TEXT_DIM,
			() -> here(() -> ClientState.act("town.set", "what", what, "index", index)), tip);
		if (set) {
			button(g, x + main + 2, y, 12, mx, my, inside, "×", 0xFFE08080,
				() -> ClientState.act("town.set", "what", what, "index", index, "clear", true), List.of("Clear it"));
		}
	}

	private void button(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my, boolean inside, String label, int colour, Runnable action,
	                    List<String> tip) {
		boolean hover = inside && Ui.inside(mx, my, x, y, w, BUTTON_H);
		Ui.sprite(g, hover ? "button_hover" : "button", x, y, w, BUTTON_H);
		float scale = font.width(label) > w - 6 ? 0.75f : 1f;
		Ui.centred(g, Ui.fit(label, (int) ((w - 4) / scale)), x + w / 2, y + (scale < 1f ? 4 : 3), scale, hover ? Ui.WHITE : colour, false);
		if (inside || y >= listBottom()) {
			hits.add(new Hit(x, y, w, BUTTON_H, action, tip));
		}
	}

	private static String shortDimension(String id) {
		return id.startsWith("minecraft:") ? id.substring("minecraft:".length()).replace('_', ' ') : id;
	}

	private void tooltip(GuiGraphicsExtractor g, List<String> text, int mx, int my) {
		List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
		text.forEach(line -> lines.addAll(font.split(Component.literal(line), 190)));
		int w = 0;
		for (net.minecraft.util.FormattedCharSequence line : lines) {
			w = Math.max(w, font.width(line));
		}
		int h = lines.size() * 10;
		int x = Math.max(4, Math.min(mx + 10, width - w - 8));
		int y = Math.max(4, Math.min(my + 10, height - h - 6));
		Ui.sprite(g, "menu", x - 4, y - 4, w + 8, h + 7);
		for (int i = 0; i < lines.size(); i++) {
			g.text(font, lines.get(i), x, y + i * 10, i == 0 ? Ui.WHITE : 0xFFC8C0B0);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (event.y() < listTop() || event.y() >= listBottom()) {
			return false;
		}
		for (Hit hit : hits) {
			if (Ui.inside(event.x(), event.y(), hit.x(), hit.y(), hit.w(), hit.h())) {
				hit.action().run();
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		scroll = Math.clamp(scroll - (int) (scrollY * ROW * 2), 0, Math.max(0, contentHeight - (listBottom() - listTop())));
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
