package dev.clocktower.client;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Shared layout for both grimoires: the circle of seats on the left (one seat
 * per player, clockwise from the top), small reminder chips under each seat that
 * can be dragged to another seat, and a scrollable panel of buttons on the right.
 */
abstract class GrimoireScreen extends Screen {
	protected static final int PANEL = 196;
	protected static final int SEAT = 38;
	protected static final int WHITE = 0xFFFFFFFF;
	protected static final int GREY = 0xFFA0A0A0;
	protected static final int GOLD = 0xFFFFD060;
	protected static final int RED = 0xFFFF6060;
	protected static final int GOOD = 0xFF2E5A9E;
	protected static final int EVIL = 0xFF9E2E2E;
	protected static final int NEUTRAL = 0xFF505050;

	/** A reminder chip drawn under a seat. */
	protected record Chip(String kind, int id, int seatId, String label, int color) {
	}

	/** Text in the side panel. */
	private record PanelText(int y, List<FormattedCharSequence> lines, int color) {
	}

	/** A clickable row of text (e.g. the night sheet). */
	protected record Row(int x, int y, int w, int h, String text, int color, Runnable onClick) {
	}

	private record Placed(Chip chip, int x, int y, int w, int h) {
	}

	protected Integer selectedSeat;
	private int seenVersion = -1;
	private int panelY;
	private int panelScroll;
	private final List<PanelText> panelTexts = new ArrayList<>();
	protected final List<Row> rows = new ArrayList<>();
	private final Map<Integer, int[]> seatBoxes = new HashMap<>();
	private final List<Placed> placedChips = new ArrayList<>();
	private Placed dragging;
	private double mouseX;
	private double mouseY;

	protected GrimoireScreen(String title) {
		super(Component.literal(title));
	}

	/** The role this screen is for ("storyteller", "player" or "none"). */
	protected abstract String roleName();

	/** Adds the side panel's buttons and text for the current state. */
	protected abstract void buildPanel(JsonObject state);

	/** The seat's box colour. */
	protected abstract int seatColor(JsonObject seat);

	/** The text inside the seat's box (usually a character). */
	protected abstract String seatLabel(JsonObject seat);

	/** The chips shown under a seat. */
	protected abstract List<Chip> chipsFor(JsonObject seat);

	/** A seat was clicked. */
	protected abstract void seatClicked(JsonObject seat);

	/** A chip was dropped on a seat. */
	protected abstract void chipMoved(Chip chip, int toSeat);

	/** A chip was right-clicked (or shift-clicked). */
	protected abstract void chipAltClicked(Chip chip, boolean shift);

	/** Extra outline for a seat (e.g. chosen as a target), or 0. */
	protected int seatOutline(JsonObject seat) {
		return 0;
	}

	static Screen forRole() {
		return switch (ClientState.role()) {
			case "storyteller" -> new StorytellerScreen();
			case "player" -> new PlayerScreen();
			default -> new LobbyScreen();
		};
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void tick() {
		if (!ClientState.role().equals(roleName())) {
			minecraft.setScreenAndShow(forRole());
			return;
		}
		if (ClientState.version() != seenVersion) {
			rebuildWidgets();
		}
	}

	@Override
	protected void init() {
		seenVersion = ClientState.version();
		panelTexts.clear();
		rows.clear();
		panelY = 6 - panelScroll;
		buildPanel(ClientState.state());
	}

	// ----------------------------------------------------- panel builders

	protected int panelX() {
		return width - PANEL + 6;
	}

	protected int panelWidth() {
		return PANEL - 12;
	}

	protected void heading(String text) {
		gap(4);
		text(text, GOLD);
	}

	protected void text(String text, int color) {
		if (text == null || text.isEmpty()) {
			return;
		}
		List<FormattedCharSequence> lines = font.split(Component.literal(text), panelWidth());
		panelTexts.add(new PanelText(panelY, lines, color));
		panelY += lines.size() * (font.lineHeight + 1) + 2;
	}

	protected void gap(int pixels) {
		panelY += pixels;
	}

	protected Button button(String label, Runnable onPress) {
		return addButton(panelX(), panelWidth(), label, onPress, true);
	}

	/** Two buttons side by side. */
	protected void buttons(String left, Runnable onLeft, String right, Runnable onRight) {
		int half = (panelWidth() - 4) / 2;
		addButton(panelX(), half, left, onLeft, false);
		addButton(panelX() + half + 4, half, right, onRight, true);
	}

	private Button addButton(int x, int w, String label, Runnable onPress, boolean advance) {
		String shown = font.width(label) > w - 8 ? font.plainSubstrByWidth(label, w - 14) + "…" : label;
		Button b = Button.builder(Component.literal(shown), btn -> onPress.run()).bounds(x, panelY, w, 18).build();
		if (!shown.equals(label)) {
			b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(label)));
		}
		b.visible = panelY > -18 && panelY < height;
		addRenderableWidget(b);
		if (advance) {
			panelY += 20;
		}
		return b;
	}

	protected void row(int x, int y, String text, int color, Runnable onClick) {
		rows.add(new Row(x, y, font.width(text) + 4, font.lineHeight + 2, text, color, onClick));
	}

	// -------------------------------------------------------------- draw

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		mouseX = mx;
		mouseY = my;
		g.fill(0, 0, width - PANEL, height, 0x90080810);
		g.fill(width - PANEL, 0, width, height, 0xD0101018);
		drawCircle(g, mx, my);
		for (Row row : rows) {
			boolean hover = mx >= row.x() && mx < row.x() + row.w() && my >= row.y() && my < row.y() + row.h();
			g.text(font, row.text(), row.x() + 2, row.y() + 1, hover ? WHITE : row.color());
		}
		for (PanelText t : panelTexts) {
			int y = t.y();
			for (FormattedCharSequence line : t.lines()) {
				if (y > -10 && y < height) {
					g.text(font, line, panelX(), y, t.color());
				}
				y += font.lineHeight + 1;
			}
		}
		super.extractRenderState(g, mx, my, delta);
		drawLog(g);
		if (dragging != null) {
			Chip c = dragging.chip();
			int w = dragging.w();
			g.fill(mx - w / 2, my - 5, mx + w / 2, my + 6, c.color());
			g.centeredText(font, c.label(), mx, my - 4, WHITE);
		}
	}

	private void drawCircle(GuiGraphicsExtractor g, int mx, int my) {
		seatBoxes.clear();
		placedChips.clear();
		List<JsonObject> seats = ClientState.objects(ClientState.state(), "seats");
		int areaW = width - PANEL;
		int cx = areaW / 2;
		int cy = height / 2;
		int radius = Math.max(40, Math.min(areaW, height) / 2 - SEAT);
		int n = seats.size();
		if (n == 0) {
			g.centeredText(font, "No players yet", cx, cy, GREY);
			return;
		}
		g.centeredText(font, centerText(), cx, cy - 4, GREY);
		for (int i = 0; i < n; i++) {
			JsonObject seat = seats.get(i);
			double angle = -Math.PI / 2 + 2 * Math.PI * i / n;
			int sx = cx + (int) Math.round(Math.cos(angle) * radius) - SEAT / 2;
			int sy = cy + (int) Math.round(Math.sin(angle) * radius) - SEAT / 2;
			int id = ClientState.integer(seat, "id", -1);
			seatBoxes.put(id, new int[] {sx, sy});
			boolean alive = ClientState.bool(seat, "alive");
			int color = seatColor(seat);
			if (!alive) {
				color = darken(color);
			}
			g.fill(sx, sy, sx + SEAT, sy + SEAT, color);
			int outline = seatOutline(seat);
			if (selectedSeat != null && selectedSeat == id) {
				outline = WHITE;
			}
			boolean hover = mx >= sx && mx < sx + SEAT && my >= sy && my < sy + SEAT;
			g.outline(sx, sy, SEAT, SEAT, outline != 0 ? outline : hover ? 0xFFC0C0C0 : 0xFF202020);
			String label = seatLabel(seat);
			drawWrapped(g, label, sx + SEAT / 2, sy + 6, SEAT - 4, WHITE);
			if (!alive) {
				g.centeredText(font, ClientState.bool(seat, "ghost") ? "☠ vote" : "☠", sx + SEAT / 2, sy + SEAT - 10, 0xFFE0E0E0);
			}
			String name = ClientState.str(seat, "name", "?") + (ClientState.bool(seat, "connected") ? "" : " (off)");
			g.centeredText(font, name, sx + SEAT / 2, sy + SEAT + 2, ClientState.bool(seat, "connected") ? WHITE : GREY);
			String traveller = ClientState.str(seat, "traveller", null);
			if (traveller != null && !roleName().equals("storyteller")) {
				g.centeredText(font, traveller, sx + SEAT / 2, sy - 10, 0xFFE0C080);
			}
			int chipY = sy + SEAT + 12;
			for (Chip chip : chipsFor(seat)) {
				int w = Math.min(SEAT + 30, font.width(chip.label()) + 6);
				int x = sx + SEAT / 2 - w / 2;
				Placed placed = new Placed(chip, x, chipY, w, 11);
				placedChips.add(placed);
				if (dragging == null || dragging.chip() != chip) {
					g.fill(x, chipY, x + w, chipY + 11, chip.color());
					String shown = font.width(chip.label()) > w - 4 ? font.plainSubstrByWidth(chip.label(), w - 6) : chip.label();
					g.centeredText(font, shown, x + w / 2, chipY + 2, WHITE);
				}
				chipY += 12;
			}
		}
	}

	/** Text in the middle of the circle. */
	protected String centerText() {
		JsonObject s = ClientState.state();
		String phase = ClientState.str(s, "phase", "");
		return switch (phase) {
			case "setup" -> "Setting up";
			case "first_night", "night" -> "Night " + ClientState.integer(s, "night", 0);
			case "day" -> "Day " + ClientState.integer(s, "day", 0);
			case "ended" -> "Game over";
			default -> "";
		};
	}

	private void drawWrapped(GuiGraphicsExtractor g, String text, int centerX, int y, int maxWidth, int color) {
		if (text == null) {
			return;
		}
		List<FormattedCharSequence> lines = font.split(Component.literal(text), maxWidth);
		for (int i = 0; i < Math.min(2, lines.size()); i++) {
			g.centeredText(font, lines.get(i), centerX, y + i * (font.lineHeight + 1), color);
		}
	}

	private void drawLog(GuiGraphicsExtractor g) {
		List<ClientState.LogLine> lines = ClientState.log();
		int y = height - 6 - lines.size() * (font.lineHeight + 1);
		for (ClientState.LogLine line : lines) {
			int color = switch (line.kind()) {
				case "error" -> RED;
				case "warning" -> GOLD;
				case "private", "card" -> 0xFFE0B0FF;
				case "public" -> 0xFFFFFF90;
				default -> 0xFFC8C8C8;
			};
			String text = font.width(line.text()) > width - PANEL - 12 ? font.plainSubstrByWidth(line.text(), width - PANEL - 20) + "…" : line.text();
			g.text(font, text, 6, y, color);
			y += font.lineHeight + 1;
		}
	}

	private static int darken(int argb) {
		int r = ((argb >> 16) & 0xFF) / 3;
		int gr = ((argb >> 8) & 0xFF) / 3;
		int b = (argb & 0xFF) / 3;
		return 0xFF000000 | (r << 16) | (gr << 8) | b;
	}

	// ------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		double x = event.x();
		double y = event.y();
		for (Row row : rows) {
			if (x >= row.x() && x < row.x() + row.w() && y >= row.y() && y < row.y() + row.h()) {
				row.onClick().run();
				return true;
			}
		}
		for (Placed p : placedChips) {
			if (x >= p.x() && x < p.x() + p.w() && y >= p.y() && y < p.y() + p.h()) {
				boolean shift = event.hasShiftDown();
				if (event.isRight() || shift) {
					chipAltClicked(p.chip(), shift);
				} else {
					dragging = p;
				}
				return true;
			}
		}
		Integer seat = seatAt(x, y);
		if (seat != null) {
			JsonObject s = seatJson(seat);
			if (s != null) {
				seatClicked(s);
				rebuildWidgets();
			}
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != null) {
			Integer seat = seatAt(event.x(), event.y());
			Chip chip = dragging.chip();
			dragging = null;
			if (seat != null && seat != chip.seatId()) {
				chipMoved(chip, seat);
			}
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (x >= width - PANEL) {
			panelScroll = Math.max(0, panelScroll - (int) (scrollY * 20));
			rebuildWidgets();
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	private Integer seatAt(double x, double y) {
		for (Map.Entry<Integer, int[]> e : seatBoxes.entrySet()) {
			int[] box = e.getValue();
			if (x >= box[0] && x < box[0] + SEAT && y >= box[1] && y < box[1] + SEAT) {
				return e.getKey();
			}
		}
		return null;
	}

	protected static JsonObject seatJson(int seatId) {
		for (JsonObject seat : ClientState.objects(ClientState.state(), "seats")) {
			if (ClientState.integer(seat, "id", -1) == seatId) {
				return seat;
			}
		}
		return null;
	}

	protected static String seatName(int seatId) {
		JsonObject seat = seatJson(seatId);
		return seat == null ? "?" : ClientState.str(seat, "name", "?");
	}

	protected static int typeColor(String type) {
		return switch (type == null ? "" : type) {
			case "townsfolk" -> 0xFF2E6FB0;
			case "outsider" -> 0xFF3E8EA8;
			case "minion" -> 0xFFA8442E;
			case "demon" -> 0xFF8E1E1E;
			case "traveller" -> 0xFF7A5AA8;
			default -> 0xFF8A7A3A;
		};
	}

	protected double mouseXNow() {
		return mouseX;
	}

	protected double mouseYNow() {
		return mouseY;
	}
}
