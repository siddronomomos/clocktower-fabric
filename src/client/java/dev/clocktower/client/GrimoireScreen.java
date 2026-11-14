package dev.clocktower.client;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Shared layout for both grimoires:
 * <ul>
 *   <li>an optional column on the left (the Storyteller's night sheet),</li>
 *   <li>the circle of seats in the middle, clockwise from the top, sized to fit the number of players,
 *       with the voting clock's hand, raised hands, dead players and the player marked for execution,</li>
 *   <li>a scrollable panel of buttons on the right, with recent messages at its bottom.</li>
 * </ul>
 * Text never runs outside its box: long words are shortened with "…" and the full text shows on hover.
 */
abstract class GrimoireScreen extends Screen {
	protected static final int WHITE = 0xFFFFFFFF;
	protected static final int GREY = 0xFFA0A0A0;
	protected static final int GOLD = 0xFFFFD060;
	protected static final int RED = 0xFFFF6060;
	protected static final int GOOD = 0xFF2E5A9E;
	protected static final int EVIL = 0xFF9E2E2E;
	protected static final int NEUTRAL = 0xFF505050;
	private static final int MARKED = 0xFFFF3030;
	private static final int LOG_LINES = 6;
	/** Text sizes tried, in order, when text doesn't fit its box at full size. */
	private static final float[] SMALLER_SCALES = {0.75f, 0.5f};
	private static final int BUTTON_H = 18;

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

	/** Where the circle is drawn this frame. */
	private record Layout(int cx, int cy, int radius, int seatW, int seatH, float textScale, int chipRoom, int areaW, int chord) {
		/**
		 * A seat's width. Seats at the sides of the circle sit above and below their neighbours, so they can be
		 * wider than seats at the top and bottom, which sit next to theirs.
		 */
		int widthAt(double angle) {
			int dx = (int) (chord * Math.abs(Math.sin(angle)));
			int dy = (int) (chord * Math.abs(Math.cos(angle)));
			int room = 2 * (int) (areaW / 2.0 - Math.abs(radius * Math.cos(angle)) - 3);
			int wanted = dy >= seatH + 10 ? 96 : dx - 4;
			return Math.max(seatW, Math.min(Math.min(96, room), wanted));
		}
	}

	protected Integer selectedSeat;
	private int seenVersion = -1;
	private int panelY;
	private int panelScroll;
	private int sideWidth;
	private float rowScale = 1f;
	private String hoveredRow;
	private final List<PanelText> panelTexts = new ArrayList<>();
	private final List<Button> panelButtons = new ArrayList<>();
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

	/** The text inside the seat's box, under the player's name (usually a character). */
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
		panelButtons.clear();
		rows.clear();
		panelY = 6 - panelScroll;
		buildPanel(ClientState.state());
		int widest = 0;
		for (Row row : rows) {
			widest = Math.max(widest, row.w());
		}
		int sideMax = Math.max(70, width / 6);
		rowScale = widest + 10 <= sideMax ? 1f : (widest * 0.75f) + 10 <= sideMax ? 0.75f : width < 560 ? 0.5f : 0.75f;
		sideWidth = rows.isEmpty() ? 0 : Math.clamp((int) (widest * rowScale) + 10, 70, sideMax);
		int bottom = panelBottom();
		for (Button b : panelButtons) {
			b.visible = b.getY() >= 0 && b.getY() + BUTTON_H <= bottom;
		}
	}

	// ----------------------------------------------------- panel builders

	/** The panel's width: wide enough for two buttons side by side, never more than 40% of the screen. */
	protected int panelW() {
		return Math.clamp((int) (width * 0.36), Math.min(170, width / 2), 250);
	}

	protected int panelX() {
		return width - panelW() + 6;
	}

	protected int panelWidth() {
		return panelW() - 12;
	}

	/** Where the scrolling part of the panel ends and the message log begins. */
	private int panelBottom() {
		int lines = Math.min(logLines(), ClientState.log().size());
		return lines == 0 ? height : height - lines * (font.lineHeight + 1) - 10;
	}

	/** Fewer message lines on small screens, so the panel keeps room for its buttons. */
	private int logLines() {
		return height < 270 ? 2 : height < 400 ? 4 : LOG_LINES;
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

	/** Two buttons side by side, or one under the other if either label wouldn't fit. */
	protected void buttons(String left, Runnable onLeft, String right, Runnable onRight) {
		int half = (panelWidth() - 4) / 2;
		if (font.width(left) + 12 > half || font.width(right) + 12 > half) {
			button(left, onLeft);
			button(right, onRight);
			return;
		}
		addButton(panelX(), half, left, onLeft, false);
		addButton(panelX() + half + 4, half, right, onRight, true);
	}

	private Button addButton(int x, int w, String label, Runnable onPress, boolean advance) {
		String shown = fit(label, w - 8);
		Button b = Button.builder(Component.literal(shown), btn -> onPress.run()).bounds(x, panelY, w, BUTTON_H).build();
		if (!shown.equals(label)) {
			b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(label)));
		}
		addRenderableWidget(b);
		panelButtons.add(b);
		if (advance) {
			panelY += BUTTON_H + 2;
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
		int panelLeft = width - panelW();
		int bottom = panelBottom();
		hoveredRow = null;
		g.fill(0, 0, panelLeft, height, 0x90080810);
		if (sideWidth > 0) {
			g.fill(0, 0, sideWidth, height, 0x60000000);
		}
		g.fill(panelLeft, 0, width, height, 0xD0101018);
		drawCircle(g, mx, my);
		for (Row row : rows) {
			boolean hover = mx >= row.x() && mx < sideWidth && my >= row.y() && my < row.y() + row.h();
			String shown = fit(row.text(), (int) ((sideWidth - row.x() - 4) / rowScale));
			g.pose().pushMatrix();
			g.pose().translate(row.x() + 2, row.y() + 1 + (rowScale < 1f ? 1 : 0));
			g.pose().scale(rowScale, rowScale);
			g.text(font, shown, 0, 0, hover ? WHITE : row.color());
			g.pose().popMatrix();
			if (hover && !shown.equals(row.text())) {
				hoveredRow = row.text();
			}
		}
		g.enableScissor(panelLeft, 0, width, bottom);
		for (PanelText t : panelTexts) {
			int y = t.y();
			for (FormattedCharSequence line : t.lines()) {
				if (y > -10 && y < bottom) {
					g.text(font, line, panelX(), y, t.color());
				}
				y += font.lineHeight + 1;
			}
		}
		super.extractRenderState(g, mx, my, delta);
		if (panelY > bottom) {
			g.fill(panelLeft, bottom - 10, width, bottom, 0xE0101018);
			drawLines(g, List.of("▼ scroll for more"), panelLeft + panelW() / 2, bottom - 8, 0.75f, GREY);
		}
		g.disableScissor();
		drawLog(g, panelLeft, bottom);
		if (dragging != null) {
			Chip c = dragging.chip();
			int w = dragging.w();
			g.fill(mx - w / 2, my - 5, mx + w / 2, my + 6, c.color());
			g.centeredText(font, fit(c.label(), w - 4), mx, my - 4, WHITE);
		} else if (hoveredRow != null) {
			drawTooltip(g, List.of(hoveredRow), mx, my);
		} else {
			drawSeatTooltip(g, mx, my);
		}
	}

	private Layout layout(int seats) {
		int left = sideWidth;
		int areaW = width - panelW() - left;
		int areaH = height;
		int base = Math.max(60, Math.min(areaW, areaH - 30));
		int seatW = Math.clamp((int) (Math.PI * base / Math.max(1, seats) * 0.62), 34, 66);
		int seatH = seatW >= 50 ? 40 : 32;
		int radius = Math.max(30, Math.min((areaW - seatW) / 2 - 6, (areaH - seatH) / 2 - 18));
		int chord = seats > 1 ? (int) (2 * radius * Math.sin(Math.PI / seats)) : 200;
		// Neighbouring seats must not touch, and should leave a line for a token chip.
		seatW = Math.max(28, Math.min(seatW, chord - 6));
		seatH = Math.max(26, Math.min(seatH, chord - 12));
		float scale = seatW >= 44 ? 1.0f : 0.75f;
		int chipRoom = Math.max(9, Math.min(60, chord - seatH - 3));
		return new Layout(left + areaW / 2, areaH / 2 - 6, radius, seatW, seatH, scale, chipRoom, areaW, chord);
	}

	private void drawCircle(GuiGraphicsExtractor g, int mx, int my) {
		seatBoxes.clear();
		placedChips.clear();
		JsonObject state = ClientState.state();
		List<JsonObject> seats = ClientState.objects(state, "seats");
		int n = seats.size();
		Layout l = layout(n);
		if (n == 0) {
			g.centeredText(font, emptyText(), l.cx(), l.cy(), GREY);
			return;
		}
		JsonObject vote = ClientState.obj(state, "vote");
		Set<Integer> hands = new HashSet<>(ClientState.ints(vote, "hands"));
		Set<Integer> locked = new HashSet<>(ClientState.ints(vote, "locked"));
		int marked = ClientState.integer(state, "aboutToDie", -1);
		int nominee = ClientState.integer(vote, "nominee", -1);

		drawCentre(g, l, state, vote, seats);
		drawClockHand(g, l, vote, seats);

		for (int i = 0; i < n; i++) {
			JsonObject seat = seats.get(i);
			int id = ClientState.integer(seat, "id", -1);
			double angle = angle(i, n);
			int w = l.widthAt(angle);
			int sx = l.cx() + (int) Math.round(Math.cos(angle) * l.radius()) - w / 2;
			int sy = l.cy() + (int) Math.round(Math.sin(angle) * l.radius()) - l.seatH() / 2;
			seatBoxes.put(id, new int[] {sx, sy, w, l.seatH()});
			boolean alive = ClientState.bool(seat, "alive");
			int color = alive ? seatColor(seat) : darken(seatColor(seat));
			g.fill(sx, sy, sx + w, sy + l.seatH(), color);

			// Name strip.
			String name = (alive ? "" : "☠ ") + ClientState.str(seat, "name", "?");
			float nameScale = scaleToFit(List.of(name), w - 4, l.textScale());
			int strip = (int) (font.lineHeight * nameScale) + 3;
			g.fill(sx, sy, sx + w, sy + strip, alive ? 0x80000000 : 0xC0000000);
			int nameColor = !ClientState.bool(seat, "connected") ? GREY : alive ? WHITE : 0xFFB0B0B0;
			drawLines(g, List.of(fit(name, (int) ((w - 4) / nameScale))), sx + w / 2, sy + 2, nameScale, nameColor);

			// Character (or guess): normal size if it fits in two lines, else smaller with as many lines as fit.
			String text = seatLabel(seat);
			float labelScale = l.textScale();
			List<String> label = wrap(text, (int) ((w - 4) / labelScale), 2);
			for (float smaller : SMALLER_SCALES) {
				if (smaller >= labelScale || !shortened(label, text)) {
					continue;
				}
				labelScale = smaller;
				int room = Math.max(1, (int) ((l.seatH() - strip - 3) / ((font.lineHeight + 1) * labelScale)));
				label = wrap(text, (int) ((w - 4) / labelScale), Math.min(4, room));
			}
			drawLines(g, label, sx + w / 2, sy + strip + 2, labelScale, alive ? WHITE : 0xFFC0C0C0);

			// Outlines: marked for execution > selected > chosen/awake > hover.
			int outline = seatOutline(seat);
			if (selectedSeat != null && selectedSeat == id) {
				outline = WHITE;
			}
			boolean hover = mx >= sx && mx < sx + w && my >= sy && my < sy + l.seatH();
			g.outline(sx, sy, w, l.seatH(), outline != 0 ? outline : hover ? 0xFFC0C0C0 : 0xFF202020);
			if (id == marked) {
				g.outline(sx - 2, sy - 2, w + 4, l.seatH() + 4, MARKED);
				g.outline(sx - 1, sy - 1, w + 2, l.seatH() + 2, MARKED);
				badge(g, sx - 7, sy - 4, "⚖", MARKED);
			}
			if (!alive && ClientState.bool(seat, "ghost")) {
				badge(g, sx + w - 6, sy + l.seatH() - 6, "v", 0xFF707070);
			}
			if (id == nominee) {
				badge(g, sx - 3, sy + l.seatH() - 6, "N", 0xFF8A6A1A);
			}
			if (locked.contains(id)) {
				badge(g, sx + w - 6, sy - 4, hands.contains(id) ? "✔" : "–", hands.contains(id) ? 0xFF2E8E3E : 0xFF505050);
			} else if (hands.contains(id)) {
				badge(g, sx + w - 6, sy - 4, "✋", 0xFFB08A10);
			}
			String traveller = ClientState.str(seat, "traveller", null);
			if (traveller != null && !roleName().equals("storyteller")) {
				drawLines(g, List.of(fit(traveller, (int) (w / l.textScale()))), sx + w / 2, sy - 9, l.textScale(), 0xFFE0C080);
			}

			// Chips under the seat, as many as fit before the next seat; then "+n" (select the seat to see them all).
			List<Chip> chips = chipsFor(seat);
			int chipY = sy + l.seatH() + 2;
			int chipW = w + 8;
			int fits = Math.max(1, l.chipRoom() / 9);
			for (int c = 0; c < chips.size(); c++) {
				Chip chip = chips.get(c);
				int x = sx + w / 2 - chipW / 2;
				if (c == fits - 1 && chips.size() > fits) {
					g.fill(x, chipY, x + chipW, chipY + 8, 0xC0303030);
					drawLines(g, List.of("+" + (chips.size() - c) + " more"), x + chipW / 2, chipY + 1, 0.75f, GREY);
					break;
				}
				Placed placed = new Placed(chip, x, chipY, chipW, 8);
				placedChips.add(placed);
				if (dragging == null || dragging.chip() != chip) {
					g.fill(x, chipY, x + chipW, chipY + 8, chip.color());
					drawLines(g, List.of(fit(chip.label(), (int) ((chipW - 4) / 0.75f))), x + chipW / 2, chipY + 1, 0.75f, WHITE);
				}
				chipY += 9;
			}
		}
	}

	/** The phase in the middle, plus the vote count or the countdown. */
	private void drawCentre(GuiGraphicsExtractor g, Layout l, JsonObject state, JsonObject vote, List<JsonObject> seats) {
		int y = l.cy() - 20;
		g.centeredText(font, centerText(), l.cx(), y, GREY);
		String timer = dayTimerText();
		if (timer != null) {
			y -= 11;
			int left = ClientState.daySecondsLeft();
			g.centeredText(font, timer, l.cx(), y, left == 0 ? RED : left >= 0 && left <= 10 ? GOLD : 0xFFE0E0E0);
			y += 11;
		}
		int marked = ClientState.integer(state, "aboutToDie", -1);
		if (marked >= 0) {
			drawLines(g, List.of(fit("⚖ " + seatName(marked) + " is marked for execution", (int) ((l.radius() * 1.5) / 0.75f))),
				l.cx(), y + 11, 0.75f, MARKED);
		}
		if (vote == null) {
			return;
		}
		JsonObject clock = ClientState.obj(vote, "clock");
		int countdown = ClientState.integer(clock, "countdown", 0);
		if (countdown > 0) {
			g.pose().pushMatrix();
			g.pose().translate(l.cx(), l.cy() + 14);
			g.pose().scale(3f, 3f);
			g.centeredText(font, String.valueOf(countdown), 0, -4, GOLD);
			g.pose().popMatrix();
			return;
		}
		int votes = 0;
		Set<Integer> locked = new HashSet<>(ClientState.ints(vote, "locked"));
		List<Integer> hands = ClientState.ints(vote, "hands");
		for (int hand : hands) {
			if (clock == null || locked.contains(hand)) {
				votes++;
			}
		}
		String count = (clock == null ? hands.size() + " hand" + (hands.size() == 1 ? "" : "s") + " up" : votes + " vote" + (votes == 1 ? "" : "s"))
			+ " / " + ClientState.integer(state, "threshold", 0) + " needed";
		drawLines(g, List.of("✋ " + count), l.cx(), l.cy() + 26, l.radius() < 100 ? 0.75f : 1f, GOLD);
	}

	/** The voting clock's hand: from the previous voter to the next, moving as the server says. */
	private void drawClockHand(GuiGraphicsExtractor g, Layout l, JsonObject vote, List<JsonObject> seats) {
		JsonObject clock = ClientState.obj(vote, "clock");
		if (clock == null) {
			return;
		}
		int from = indexOf(seats, ClientState.integer(clock, "from", -1));
		int to = indexOf(seats, ClientState.integer(clock, "to", -1));
		if (from < 0 || to < 0) {
			return;
		}
		double a1 = angle(from, seats.size());
		double a2 = angle(to, seats.size());
		double angle = a2;
		if (ClientState.integer(clock, "countdown", 0) == 0 && from != to) {
			if (a2 <= a1) {
				a2 += 2 * Math.PI;
			}
			double ms = Math.max(1, ClientState.integer(clock, "ticks", 20) * 50.0);
			double progress = Math.min(1.0, (System.currentTimeMillis() - ClientState.clockChangedAt()) / ms);
			angle = a1 + (a2 - a1) * progress;
		}
		int length = Math.max(10, l.radius() - l.seatH() / 2 - 6);
		g.pose().pushMatrix();
		g.pose().translate(l.cx(), l.cy());
		g.pose().rotate((float) angle);
		g.fill(0, -1, length, 2, GOLD);
		g.fill(length - 5, -3, length, 4, GOLD);
		g.pose().popMatrix();
		g.fill(l.cx() - 3, l.cy() - 3, l.cx() + 4, l.cy() + 4, GOLD);
	}

	private static int indexOf(List<JsonObject> seats, int seatId) {
		for (int i = 0; i < seats.size(); i++) {
			if (ClientState.integer(seats.get(i), "id", -1) == seatId) {
				return i;
			}
		}
		return -1;
	}

	/** Clockwise from the top, in screen radians. */
	private static double angle(int index, int count) {
		return -Math.PI / 2 + 2 * Math.PI * index / count;
	}

	private void badge(GuiGraphicsExtractor g, int x, int y, String symbol, int color) {
		g.fill(x, y, x + 9, y + 9, color);
		g.outline(x, y, 9, 9, 0xFF000000);
		g.centeredText(font, symbol, x + 5, y + 1, WHITE);
	}

	/** Full name and label of the seat under the mouse, since the box may shorten them. */
	private void drawSeatTooltip(GuiGraphicsExtractor g, int mx, int my) {
		for (Map.Entry<Integer, int[]> e : seatBoxes.entrySet()) {
			int[] b = e.getValue();
			if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
				JsonObject seat = seatJson(e.getKey());
				if (seat == null) {
					return;
				}
				List<String> lines = new ArrayList<>();
				lines.add(ClientState.str(seat, "name", "?") + (ClientState.bool(seat, "connected") ? "" : " (offline)"));
				String label = seatLabel(seat);
				if (label != null && !label.isEmpty()) {
					lines.add(label);
				}
				if (!ClientState.bool(seat, "alive")) {
					lines.add(ClientState.bool(seat, "ghost") ? "Dead, has a ghost vote" : "Dead, ghost vote used");
				}
				if (ClientState.integer(ClientState.state(), "aboutToDie", -1) == e.getKey()) {
					lines.add("Marked for execution");
				}
				drawTooltip(g, lines, mx, my);
				return;
			}
		}
	}

	/** "Discussion 4:31", "Nominations 1:05", "Nominations: time's up", or null outside the day. */
	protected static String dayTimerText() {
		JsonObject day = ClientState.obj(ClientState.state(), "dayTimer");
		if (day == null) {
			return null;
		}
		String part = "discussion".equals(ClientState.str(day, "part", "")) ? "Discussion" : "Nominations";
		int left = ClientState.daySecondsLeft();
		if (left < 0) {
			return part;
		}
		return left == 0 ? part + ": time's up" : part + " " + left / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", left % 60);
	}

	private void drawTooltip(GuiGraphicsExtractor g, List<String> lines, int mx, int my) {
		int w = 0;
		for (String line : lines) {
			w = Math.max(w, font.width(line));
		}
		int h = lines.size() * (font.lineHeight + 1);
		int x = Math.max(4, Math.min(mx + 10, width - w - 8));
		int y = Math.min(my + 10, height - h - 6);
		g.fill(x - 3, y - 3, x + w + 3, y + h + 2, 0xF0100010);
		g.outline(x - 3, y - 3, w + 6, h + 5, 0xFF5000A0);
		for (String line : lines) {
			g.text(font, line, x, y, WHITE);
			y += font.lineHeight + 1;
		}
	}

	/** What the middle says when nobody is seated. */
	protected String emptyText() {
		return "No players yet";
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

	/** Draws centred lines at a scale (1 = normal size). */
	private void drawLines(GuiGraphicsExtractor g, List<String> lines, int centerX, int y, float scale, int color) {
		g.pose().pushMatrix();
		g.pose().translate(centerX, y);
		g.pose().scale(scale, scale);
		for (int i = 0; i < lines.size(); i++) {
			g.centeredText(font, lines.get(i), 0, i * (font.lineHeight + 1), color);
		}
		g.pose().popMatrix();
	}

	/** The largest of {@code preferred}, ¾ and ½ at which every line fits the width (½ if none does). */
	private float scaleToFit(List<String> lines, int maxWidth, float preferred) {
		float scale = preferred;
		for (float smaller : SMALLER_SCALES) {
			boolean fits = true;
			for (String line : lines) {
				fits &= font.width(line) * scale <= maxWidth;
			}
			if (fits) {
				return scale;
			}
			scale = Math.min(scale, smaller);
		}
		return scale;
	}

	/** True if wrapping lost or shortened some of the text. */
	private static boolean shortened(List<String> lines, String text) {
		return text != null && !String.join(" ", lines).equals(text.trim().replaceAll("\\s+", " "));
	}

	/** Shortens text to a width, adding "…". */
	protected String fit(String text, int maxWidth) {
		if (text == null) {
			return "";
		}
		if (font.width(text) <= maxWidth) {
			return text;
		}
		return font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width("…"))) + "…";
	}

	/** Splits text into at most {@code maxLines} lines at spaces, never inside a word. */
	protected List<String> wrap(String text, int maxWidth, int maxLines) {
		List<String> lines = new ArrayList<>();
		if (text == null || text.isBlank()) {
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

	private void drawLog(GuiGraphicsExtractor g, int panelLeft, int top) {
		List<ClientState.LogLine> lines = ClientState.log();
		if (lines.isEmpty()) {
			return;
		}
		lines = lines.subList(Math.max(0, lines.size() - logLines()), lines.size());
		g.fill(panelLeft, top, width, height, 0xF0080810);
		g.fill(panelLeft, top, width, top + 1, 0xFF404050);
		int y = top + 5;
		for (ClientState.LogLine line : lines) {
			int color = switch (line.kind()) {
				case "error" -> RED;
				case "warning" -> GOLD;
				case "private", "card" -> 0xFFE0B0FF;
				case "public" -> 0xFFFFFF90;
				default -> 0xFFC8C8C8;
			};
			g.text(font, fit(line.text(), panelWidth()), panelX(), y, color);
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
		double x = event.x();
		double y = event.y();
		if (x >= width - panelW() && y >= panelBottom()) {
			return true; // the message log
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		for (Row row : rows) {
			if (x >= row.x() && x < sideWidth && y >= row.y() && y < row.y() + row.h()) {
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
		if (x >= width - panelW()) {
			panelScroll = Math.max(0, panelScroll - (int) (scrollY * 20));
			rebuildWidgets();
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	private Integer seatAt(double x, double y) {
		for (Map.Entry<Integer, int[]> e : seatBoxes.entrySet()) {
			int[] b = e.getValue();
			if (x >= b[0] && x < b[0] + b[2] && y >= b[1] && y < b[1] + b[3]) {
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
