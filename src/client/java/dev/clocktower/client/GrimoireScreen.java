package dev.clocktower.client;

import com.google.gson.JsonObject;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.CtMenu;
import dev.clocktower.client.ui.Ui;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * Shared layout for both grimoires, laid out like a real grimoire on a table:
 * <ul>
 *   <li>the circle of round tokens fills the screen, clockwise from the top: each token shows the character,
 *       the player's face and name on a banner below, and a shroud over its top when the player is dead;</li>
 *   <li>the voting clock's two hands and the phase in the middle;</li>
 *   <li>a drawer on the right with everything else (prompts, information, the vote, the game's buttons and the
 *       latest messages). It folds away to a tab, and opens by itself when something needs attention;</li>
 *   <li>a bar of the most-used buttons under the circle (Dawn, Dusk, Start the clock...);</li>
 *   <li>the Storyteller's night sheet in a column on the left at night, and the settings gear in the corner.</li>
 * </ul>
 * Mouse: left click, right click (a menu) and middle click on a token do what each grimoire says. Tokens can be
 * dragged between players. Text never runs outside its box: long words are shortened with "…" and the full text
 * shows on hover.
 */
abstract class GrimoireScreen extends Screen {
	protected static final int WHITE = 0xFFFFFFFF;
	protected static final int GREY = 0xFFA0A0A0;
	protected static final int GOLD = 0xFFFFD060;
	protected static final int RED = 0xFFFF6060;
	protected static final int GOOD = 0xFF3A7ADE;
	protected static final int EVIL = 0xFFD83A32;
	protected static final int NEUTRAL = 0;
	private static final int MARKED = 0xFFFF3030;
	private static final int LOG_LINES = 6;
	private static final int BUTTON_H = 18;
	private static final int TAB_W = 12;
	private static final int BANNER_H = 11;
	private static final int QUICK_H = 18;

	/**
	 * Something by a seat: a reminder token, shown as the icon of the character it belongs to; a
	 * custom token (it belongs to no character) or a player's note, shown as text.
	 *
	 * @param source the character a token belongs to, or null/empty for a custom token or a note
	 */
	protected record Chip(String kind, int id, int seatId, String label, int color, String source, boolean isPublic) {
		Chip(String kind, int id, int seatId, String label, int color) {
			this(kind, id, seatId, label, color, null, false);
		}

		boolean isToken() {
			return kind.equals("token") || kind.equals("public");
		}

		/** A token (the Storyteller's, a public one, or a player's own) that belongs to a character: drawn as its icon. */
		boolean hasIcon() {
			return (isToken() || kind.equals("note")) && source != null && !source.isBlank();
		}
	}

	/** Text in the drawer. */
	private record PanelText(int y, List<FormattedCharSequence> lines, int color) {
	}

	/** A character icon in the drawer. */
	private record PanelIcon(int y, JsonObject character, String team, int size) {
	}

	/** A clickable row of text (e.g. the night sheet); {@code onRightClick} may be null. */
	protected record Row(int x, int y, int w, int h, String text, int color, Runnable onClick, Runnable onRightClick) {
	}

	private record Placed(Chip chip, int x, int y, int w, int h) {
	}

	/** A button in the bar under the circle. */
	private record Quick(String label, CtButton.Style style, Runnable onPress) {
	}

	/** Where a seat's token was drawn this frame: its centre, its size, and its name banner. */
	private record SeatSpot(int cx, int cy, int size, int bannerX, int bannerY, int bannerW) {
		boolean onToken(double mx, double my) {
			double dx = mx - cx;
			double dy = my - cy;
			return dx * dx + dy * dy <= size * size / 4.0;
		}

		boolean onBanner(double mx, double my) {
			return mx >= bannerX && mx < bannerX + bannerW && my >= bannerY && my < bannerY + BANNER_H;
		}

		/** The top quarter of the token, where the shroud goes. */
		boolean onTop(double mx, double my) {
			return onToken(mx, my) && my < cy - size / 4.0;
		}
	}

	/**
	 * Where the circle is drawn this frame: an oval like a table, wider than tall when the screen is, so the
	 * seats use the room at the sides.
	 *
	 * @param token the tokens' size
	 * @param chord the distance between neighbouring seats (the closest pair)
	 */
	private record Layout(int cx, int cy, int rx, int ry, int token, int chord) {
		/** The smaller radius, for sizing things in the middle. */
		int radius() {
			return Math.min(rx, ry);
		}

		/** A point at angle {@code a} (from the centre, clockwise from the top), {@code inset} pixels in from the seats. */
		int x(double a, double inset) {
			return cx + (int) Math.round(Math.cos(a) * (rx - inset));
		}

		int y(double a, double inset) {
			return cy + (int) Math.round(Math.sin(a) * (ry - inset));
		}

		/** How far the seat at angle {@code a} is from the centre. */
		double reach(double a) {
			return Math.hypot(rx * Math.cos(a), ry * Math.sin(a));
		}

		/** The screen direction from the centre to the seat at angle {@code a}. */
		double direction(double a) {
			return Math.atan2(ry * Math.sin(a), rx * Math.cos(a));
		}
	}

	/** Open or folded away; kept while the screen is reopened. */
	private static boolean drawerOpen = true;
	/** What needed attention when the screen was last built ("" for nothing); with the news, when the drawer last opened. */
	private static String seenAttention = "";
	private static String seenNews = "";

	protected Integer selectedSeat;
	private int seenVersion = -1;
	private int panelY;
	private int panelScroll;
	private int sideWidth;
	private float rowScale = 1f;
	private String hoveredRow;
	private final List<PanelText> panelTexts = new ArrayList<>();
	private final List<PanelIcon> panelIcons = new ArrayList<>();
	private final List<CtButton> panelButtons = new ArrayList<>();
	private final List<Quick> quick = new ArrayList<>();
	protected final List<Row> rows = new ArrayList<>();
	private final Map<Integer, SeatSpot> spots = new LinkedHashMap<>();
	private final List<Placed> placedChips = new ArrayList<>();
	private Placed dragging;
	private CtMenu menu;
	private double mouseX;
	private double mouseY;

	protected GrimoireScreen(String title) {
		super(Component.literal(title));
	}

	/** The role this screen is for ("storyteller", "player" or "none"). */
	protected abstract String roleName();

	/** Adds the drawer's buttons and text, and the bar's buttons, for the current state. */
	protected abstract void buildPanel(JsonObject state);

	/** The colour of the ring round a seat's token (the alignment shown), or 0 for none. */
	protected abstract int seatColor(JsonObject seat);

	/** The seat's character (or guess) as text: shown in the tooltip, and on the token when there's no icon. */
	protected abstract String seatLabel(JsonObject seat);

	/** The chips shown by a seat. */
	protected abstract List<Chip> chipsFor(JsonObject seat);

	/**
	 * A left click on a seat.
	 *
	 * @param onTop true if the click was on the top quarter of the token, where the shroud goes
	 */
	protected abstract void seatClicked(JsonObject seat, boolean onTop);

	/** A right click on a seat: fills its menu. */
	protected abstract void seatMenu(JsonObject seat, CtMenu menu);

	/** A middle click on a seat. */
	protected void seatMiddleClicked(JsonObject seat) {
	}

	/** A chip was dropped on a seat. */
	protected abstract void chipMoved(Chip chip, int toSeat);

	/** A chip was right-clicked (or shift-clicked). */
	protected abstract void chipAltClicked(Chip chip, boolean shift);

	/**
	 * What needs attention now (a prompt, information to send, a vote...), as text that changes when something new
	 * comes up; "" for nothing. When it changes, the drawer opens by itself.
	 */
	protected String attention(JsonObject state) {
		return "";
	}

	/** Something new to read but nothing to do (a message from the Storyteller): opens the drawer, no "!" on its tab. */
	protected String news(JsonObject state) {
		return "";
	}

	/**
	 * The character whose icon a seat shows (from the grimoire state), or null for none.
	 * The Storyteller sees the true character; a player sees their own, and their guesses for others.
	 */
	protected JsonObject seatCharacter(JsonObject seat) {
		return null;
	}

	/** A second, smaller icon on the token: the character the player believes they are, for the Storyteller. */
	protected JsonObject seatSecondCharacter(JsonObject seat) {
		return null;
	}

	/** "good", "evil" or null (neutral): which version of the seat's icon to show. */
	protected String seatTeam(JsonObject seat) {
		return null;
	}

	/** True to show the small settings gear in the bottom-left corner (the Storyteller's grimoire). */
	protected boolean hasSettingsGear() {
		return false;
	}

	/** True if hovering the top quarter of a living player's token should preview the shroud (the Storyteller). */
	protected boolean canShroud() {
		return false;
	}

	/** Extra ring colour for a seat (e.g. chosen as a target, awake), or 0. */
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
		Icons.refresh();
		seenVersion = ClientState.version();
		JsonObject state = ClientState.state();
		String attention = attention(state);
		String news = news(state);
		if (!attention.isEmpty() && !attention.equals(seenAttention) || !news.isEmpty() && !news.equals(seenNews)) {
			drawerOpen = true;
		}
		seenAttention = attention;
		seenNews = news;
		panelTexts.clear();
		panelIcons.clear();
		panelButtons.clear();
		quick.clear();
		rows.clear();
		panelY = 6 - panelScroll;
		buildPanel(state);
		int widest = 0;
		for (Row row : rows) {
			widest = Math.max(widest, row.x() + row.w());
		}
		int sideMax = Math.max(70, width / 6);
		rowScale = widest + 10 <= sideMax ? 1f : (widest * 0.75f) + 10 <= sideMax ? 0.75f : width < 560 ? 0.5f : 0.75f;
		sideWidth = rows.isEmpty() ? 0 : Math.clamp((int) (widest * rowScale) + 10, 70, sideMax);
		int bottom = panelBottom();
		for (CtButton b : panelButtons) {
			b.visible = drawerOpen && b.getY() >= 0 && b.getY() + BUTTON_H <= bottom;
		}
		addQuickBar();
	}

	/** The buttons under the circle, centred, in one row. */
	private void addQuickBar() {
		if (quick.isEmpty()) {
			return;
		}
		int left = circleLeft();
		int right = circleRight();
		int gap = 4;
		int room = right - left - 8;
		int each = Math.min(120, (room - gap * (quick.size() - 1)) / quick.size());
		int total = each * quick.size() + gap * (quick.size() - 1);
		int x = left + (right - left - total) / 2;
		int y = height - QUICK_H - 4;
		for (Quick q : quick) {
			addRenderableWidget(new CtButton(x, y, each, QUICK_H, q.label(), q.onPress()).style(q.style()));
			x += each + gap;
		}
	}

	// ----------------------------------------------------- drawer builders

	/** The drawer's width: wide enough for two buttons side by side, never more than 40% of the screen. */
	protected int panelW() {
		return Math.clamp((int) (width * 0.34), Math.min(170, width / 2), 240);
	}

	protected int panelX() {
		return width - panelW() + 8;
	}

	protected int panelWidth() {
		return panelW() - 16;
	}

	private int circleLeft() {
		return sideWidth;
	}

	private int circleRight() {
		return drawerOpen ? width - panelW() : width - TAB_W;
	}

	/** Where the scrolling part of the drawer ends and the message log begins. */
	private int panelBottom() {
		int lines = Math.min(logLines(), ClientState.log().size());
		return lines == 0 ? height - 6 : height - lines * (font.lineHeight + 1) - 12;
	}

	/** Fewer message lines on small screens, so the drawer keeps room for its buttons. */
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

	/** A large character icon in the drawer, if the server has icons (takes no room otherwise). */
	protected void icon(JsonObject character, String team) {
		if (character != null && Icons.any()) {
			panelIcons.add(new PanelIcon(panelY, character, team, 2 * Icons.SIZE));
			panelY += 2 * Icons.SIZE + 3;
		}
	}

	protected void button(String label, Runnable onPress) {
		addButton(panelX(), panelWidth(), label, onPress, true, CtButton.Style.NORMAL);
	}

	/** A drawer button for something drastic (end the game), in red. */
	protected void dangerButton(String label, Runnable onPress) {
		addButton(panelX(), panelWidth(), label, onPress, true, CtButton.Style.DANGER);
	}

	/** Two buttons side by side, or one under the other if either label wouldn't fit. */
	protected void buttons(String left, Runnable onLeft, String right, Runnable onRight) {
		int half = (panelWidth() - 4) / 2;
		if (font.width(left) + 12 > half || font.width(right) + 12 > half) {
			button(left, onLeft);
			button(right, onRight);
			return;
		}
		addButton(panelX(), half, left, onLeft, false, CtButton.Style.NORMAL);
		addButton(panelX() + half + 4, half, right, onRight, true, CtButton.Style.NORMAL);
	}

	private void addButton(int x, int w, String label, Runnable onPress, boolean advance, CtButton.Style style) {
		CtButton b = new CtButton(x, panelY, w, BUTTON_H, label, onPress).style(style);
		addRenderableWidget(b);
		panelButtons.add(b);
		if (advance) {
			panelY += BUTTON_H + 2;
		}
	}

	/** A button in the bar under the circle, always visible: the next step of the game. */
	protected void quick(String label, CtButton.Style style, Runnable onPress) {
		quick.add(new Quick(label, style, onPress));
	}

	/** The mouse is over a row: its text (as drawn, at its scale), up to the next row on the line or the column's edge. */
	private boolean overRow(Row row, double mx, double my) {
		int right = sideWidth;
		for (Row other : rows) {
			if (other.y() == row.y() && other.x() > row.x()) {
				right = Math.min(right, other.x());
			}
		}
		return mx >= row.x() && mx < right && my >= row.y() && my < row.y() + row.h();
	}

	protected void row(int x, int y, String text, int color, Runnable onClick) {
		row(x, y, text, color, onClick, null);
	}

	protected void row(int x, int y, String text, int color, Runnable onClick, Runnable onRightClick) {
		rows.add(new Row(x, y, font.width(text) + 4, font.lineHeight + 2, text, color, onClick, onRightClick));
	}

	// -------------------------------------------------------------- draw

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		mouseX = mx;
		mouseY = my;
		hoveredRow = null;
		g.fill(0, 0, width, height, 0xA0080810);
		if (sideWidth > 0) {
			g.fill(0, 0, sideWidth, height, 0x60000000);
		}
		drawCircle(g, mx, my);
		for (Row row : rows) {
			boolean hover = overRow(row, mx, my);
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
		if (drawerOpen) {
			drawDrawer(g);
		} else {
			drawLogOverCircle(g);
		}
		super.extractRenderState(g, mx, my, delta);
		if (drawerOpen && panelY > panelBottom()) {
			int left = width - panelW();
			g.fill(left + 3, panelBottom() - 10, width - 3, panelBottom(), 0xE0141014);
			drawLines(g, List.of("▼ scroll for more"), left + panelW() / 2, panelBottom() - 8, 0.75f, GREY);
		}
		drawTab(g, mx, my);
		if (hasSettingsGear()) {
			drawGear(g, overGear(mx, my));
		}
		if (menu != null) {
			menu.draw(g, mx, my);
			return;
		}
		if (dragging != null) {
			Chip c = dragging.chip();
			int w = dragging.w();
			if (c.hasIcon()) {
				drawTokenChip(g, c, mx - w / 2, my - w / 2, w);
			} else {
				g.fill(mx - w / 2, my - 5, mx + w / 2, my + 6, c.color());
				g.centeredText(font, fit(c.label(), w - 4), mx, my - 4, WHITE);
			}
		} else if (hoveredRow != null) {
			drawTooltip(g, List.of(hoveredRow), mx, my, null, null);
		} else if (overGear(mx, my)) {
			drawTooltip(g, List.of("Settings"), mx, my - 14, null, null);
		} else if (overTab(mx, my)) {
			drawTooltip(g, List.of(drawerOpen ? "Fold the drawer away" : "Open the drawer"), mx - 90, my, null, null);
		} else if (!drawChipTooltip(g, mx, my)) {
			drawSeatTooltip(g, mx, my);
		}
	}

	private void drawDrawer(GuiGraphicsExtractor g) {
		int left = width - panelW();
		Ui.panel(g, left, 0, panelW(), height);
		int bottom = panelBottom();
		g.enableScissor(left + 3, 3, width - 3, bottom);
		for (PanelIcon i : panelIcons) {
			if (i.y() > -i.size() && i.y() < bottom) {
				Icons.draw(g, i.character(), i.team(), panelX(), i.y(), i.size(), WHITE);
			}
		}
		for (PanelText t : panelTexts) {
			int y = t.y();
			for (FormattedCharSequence line : t.lines()) {
				if (y > -10 && y < bottom) {
					g.text(font, line, panelX(), y, t.color());
				}
				y += font.lineHeight + 1;
			}
		}
		g.disableScissor();
		drawLog(g, left, bottom);
	}

	// ------------------------------------------------------------ the drawer's tab

	private int tabX() {
		return drawerOpen ? width - panelW() - TAB_W + 2 : width - TAB_W;
	}

	private int tabY() {
		return height / 2 - 20;
	}

	private boolean overTab(double mx, double my) {
		return Ui.inside(mx, my, tabX(), tabY(), TAB_W, 40);
	}

	private void drawTab(GuiGraphicsExtractor g, int mx, int my) {
		int x = tabX();
		int y = tabY();
		Ui.sprite(g, "tab", x, y, TAB_W, 40);
		boolean hover = overTab(mx, my);
		g.centeredText(font, drawerOpen ? "▶" : "◀", x + TAB_W / 2 + 1, y + 16, hover ? GOLD : 0xFFC0B090);
		if (!drawerOpen && !seenAttention.isEmpty()) {
			g.fill(x + 2, y + 3, x + TAB_W - 2, y + 12, 0xFFB03020);
			g.centeredText(font, "!", x + TAB_W / 2 + 1, y + 4, WHITE);
		}
	}

	private void toggleDrawer() {
		drawerOpen = !drawerOpen;
		rebuildWidgets();
	}

	/** For the screenshots: the drawer folded away or open. */
	static void setDrawerOpen(boolean open) {
		drawerOpen = open;
	}

	// ------------------------------------------------------------ the circle

	private Layout layout(int seats) {
		int left = circleLeft();
		int right = circleRight();
		int bottom = height - (quick.isEmpty() ? 4 : QUICK_H + 8);
		int areaW = right - left;
		int areaH = bottom;
		int cx = left + areaW / 2;
		int cy = areaH / 2;
		int token = 56;
		int rx = 40;
		int ry = 40;
		int chord = 200;
		for (int pass = 0; pass < 3; pass++) {
			ry = Math.max(30, (areaH - BANNER_H) / 2 - token / 2 - 6);
			// Wider than tall, but not so flat that the seats at the ends crowd together.
			rx = Math.max(30, Math.min(areaW / 2 - token / 2 - 20, (int) (ry * 1.5)));
			chord = 200;
			for (int i = 0; seats > 1 && i < seats; i++) {
				double a1 = angle(i, seats);
				double a2 = angle(i + 1, seats);
				chord = Math.min(chord, (int) Math.hypot(rx * (Math.cos(a1) - Math.cos(a2)), ry * (Math.sin(a1) - Math.sin(a2))));
			}
			token = Math.clamp(chord - 6, 20, 60);
		}
		// The banner sits under the token, so the circle is drawn a little higher.
		return new Layout(cx, cy - BANNER_H / 2, rx, ry, token, chord);
	}

	private void drawCircle(GuiGraphicsExtractor g, int mx, int my) {
		spots.clear();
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
		int following = ClientState.integer(state, "following", -1);

		drawCentre(g, l, state, vote);
		drawClockHands(g, l, vote, seats);

		for (int i = 0; i < n; i++) {
			JsonObject seat = seats.get(i);
			int id = ClientState.integer(seat, "id", -1);
			double angle = angle(i, n);
			int size = l.token();
			int cx = l.x(angle, 0);
			int cy = l.y(angle, 0);
			int x = cx - size / 2;
			int y = cy - size / 2;
			boolean alive = ClientState.bool(seat, "alive");

			// The name banner: the player's face and name, under the token.
			String name = ClientState.str(seat, "name", "?");
			int faceSize = BANNER_H - 3;
			int bannerW = Math.clamp(font.width(name) + faceSize + 10, size, Math.max(size, Math.min(l.chord() - 4, size + 36)));
			int bannerX = cx - bannerW / 2;
			int bannerY = y + size - 3;
			SeatSpot spot = new SeatSpot(cx, cy, size, bannerX, bannerY, bannerW);
			spots.put(id, spot);

			if (id == marked) {
				Ui.sprite(g, "seat_rim", x - 4, y - 4, size + 8, size + 8, MARKED);
			}
			Ui.sprite(g, "seat", x, y, size, size, alive ? WHITE : 0xFF8C8C8C);
			int ring = seatOutline(seat);
			if (selectedSeat != null && selectedSeat == id) {
				ring = WHITE;
			}
			if (ring == 0) {
				ring = seatColor(seat);
			}
			boolean hover = menu == null && (spot.onToken(mx, my) || spot.onBanner(mx, my));
			if (ring == 0 && hover) {
				ring = 0xFFC8B890;
			}
			if (ring != 0) {
				Ui.sprite(g, "seat_rim", x, y, size, size, ring);
			}

			// The character's icon in the middle, a little low so the shroud doesn't hide it.
			JsonObject character = seatCharacter(seat);
			// Icons are 16x16 pixel art: drawn at a size where every one of their pixels is the same size on screen.
			int iconSize = Icons.crispSize((int) (size * 0.66));
			int iconY = cy - iconSize / 2 + size / 14;
			boolean drawn = character != null && Icons.draw(g, character, seatTeam(seat), cx - iconSize / 2, iconY, iconSize,
				alive ? WHITE : 0xFF9A9A9A);
			if (!drawn && (seatLabel(seat) == null || seatLabel(seat).isBlank())) {
				// Nothing known about this player: a faint question mark, as on a blank token.
				float scale = Math.max(1f, size / 20f);
				drawLines(g, List.of("?"), cx, (int) (cy - 4 * scale + size / 14), scale, 0x60402A14, false);
			} else if (!drawn) {
				String text = seatLabel(seat);
				List<String> lines = wrap(text, (int) ((size - 8) / 0.5f), 3);
				drawLines(g, lines, cx, cy - lines.size() * 2 - 1 + size / 14, 0.5f, alive ? 0xFF2A1C10 : 0xFF4A4038, false);
			}
			JsonObject second = seatSecondCharacter(seat);
			if (second != null) {
				int small = Icons.crispSize(Math.max(8, (int) (size * 0.4)));
				Icons.draw(g, second, null, x + size - small, y + size - small - 1, small, alive ? WHITE : 0xFF9A9A9A);
			}

			// The shroud: on the dead, and as a faint preview where the Storyteller would click to put it on.
			if (!alive) {
				Ui.sprite(g, "shroud", x, y, size, size);
			} else if (canShroud() && menu == null && dragging == null && spot.onTop(mx, my)) {
				Ui.sprite(g, "shroud", x, y, size, size, 0x70FFFFFF);
			}
			if (!alive && ClientState.bool(seat, "ghost")) {
				int ghost = Math.max(9, size / 4);
				Ui.sprite(g, "ghost_vote", x - 1, y + size - ghost - 2, ghost, ghost);
			}

			Ui.sprite(g, "banner", bannerX, bannerY, bannerW, BANNER_H, alive ? WHITE : 0xFFA0A0A0);
			int textX = bannerX + 3;
			if (drawFace(g, seat, bannerX + 2, bannerY + 2, faceSize)) {
				textX += faceSize + 2;
			}
			int nameRoom = bannerX + bannerW - 3 - textX;
			float nameScale = font.width(name) <= nameRoom ? 1f : 0.75f;
			String shownName = fit(name, (int) (nameRoom / nameScale));
			int nameColour = !ClientState.bool(seat, "connected") ? 0xFF7A6A5A : alive ? 0xFF2A1C10 : 0xFF4A4038;
			g.pose().pushMatrix();
			g.pose().translate(textX + (nameRoom - font.width(shownName) * nameScale) / 2f, bannerY + (nameScale < 1 ? 3 : 2));
			g.pose().scale(nameScale, nameScale);
			g.text(font, shownName, 0, 0, nameColour, false);
			g.pose().popMatrix();

			if (id == following) {
				badge(g, x + size - 9, y + size / 2 - 4, "◎", 0xFF2A7A8A);
			}
			if (id == marked) {
				badge(g, x - 3, y - 3, "⚖", MARKED);
			}
			if (id == nominee) {
				badge(g, x - 3, y + size - 12, "N", 0xFF8A6A1A);
			}
			// The clock's count: the number it reached with each voter, kept until the next nomination.
			int number = ClientState.integer(ClientState.obj(state, "voteCounts"), String.valueOf(id), 0);
			if (number > 0) {
				countBadge(g, x + size - 8, y - 4, number);
			} else if (locked.contains(id)) {
				badge(g, x + size - 7, y - 2, "–", 0xFF505050);
			} else if (hands.contains(id)) {
				badge(g, x + size - 7, y - 2, "✋", 0xFFB08A10);
			}
			String traveller = ClientState.str(seat, "traveller", null);
			if (traveller != null && !roleName().equals("storyteller")) {
				drawLines(g, List.of(fit(traveller, (int) ((size + 20) / 0.75f))), cx, y - 8, 0.75f, 0xFFE0C080, true);
			}

			// Reminder tokens: their character's icon, on the inner side of the seat towards the middle of the
			// circle, like tokens laid in a grimoire. Custom tokens and notes go under the banner as text.
			List<Chip> chips = chipsFor(seat);
			drawTokenRing(g, l, chips.stream().filter(Chip::hasIcon).toList(), angle, n);
			drawNotes(g, chips.stream().filter(ch -> !ch.hasIcon()).toList(), cx, bannerY + BANNER_H + 1, bannerW, l);
		}
	}

	/** The player's face from their skin, if the seat has a real Minecraft player; false if there's none. */
	private boolean drawFace(GuiGraphicsExtractor g, JsonObject seat, int x, int y, int size) {
		UUID uuid;
		try {
			uuid = UUID.fromString(ClientState.str(seat, "uuid", ""));
		} catch (IllegalArgumentException e) {
			return false;
		}
		PlayerSkin skin = null;
		if (minecraft.getConnection() != null) {
			PlayerInfo info = minecraft.getConnection().getPlayerInfo(uuid);
			if (info != null) {
				skin = info.getSkin();
			}
		}
		PlayerFaceExtractor.extractRenderState(g, skin != null ? skin : DefaultPlayerSkin.get(uuid), x, y, size);
		return true;
	}

	/** Custom tokens and notes: short text chips under the name banner. */
	private void drawNotes(GuiGraphicsExtractor g, List<Chip> notes, int cx, int top, int bannerW, Layout l) {
		int chipW = Math.max(bannerW, 40);
		int room = Math.max(9, Math.min(40, l.chord() - l.token() - BANNER_H));
		int fits = Math.max(1, room / 9);
		int y = top;
		for (int c = 0; c < notes.size(); c++) {
			Chip chip = notes.get(c);
			int x = cx - chipW / 2;
			if (c == fits - 1 && notes.size() > fits) {
				g.fill(x, y, x + chipW, y + 8, 0xC0303030);
				drawLines(g, List.of("+" + (notes.size() - c) + " more"), cx, y + 1, 0.75f, GREY, true);
				break;
			}
			placedChips.add(new Placed(chip, x, y, chipW, 8));
			if (dragging == null || dragging.chip() != chip) {
				g.fill(x, y, x + chipW, y + 8, chip.color());
				String shownLabel = (chip.isToken() && chip.isPublic() && chip.kind().equals("token") ? "★ " : "") + chip.label();
				drawLines(g, List.of(fit(shownLabel, (int) ((chipW - 4) / 0.75f))), cx, y + 1, 0.75f, WHITE, true);
			}
			y += 9;
		}
	}

	/**
	 * A seat's tokens in arcs between the seat and the middle of the circle: the first arc just
	 * inside the seat, then further in. What doesn't fit shows as "+n".
	 */
	private void drawTokenRing(GuiGraphicsExtractor g, Layout l, List<Chip> tokens, double angle, int seats) {
		if (tokens.isEmpty()) {
			return;
		}
		int size = Icons.SIZE;
		int step = size + 2;
		// How far in from the seat each arc of tokens is.
		int inset = (int) (l.token() / 2.0 + size / 2.0 + 4);
		// Keep clear of the text in the middle (the phase, the timer, the vote count).
		int innermost = Math.max(30, (int) (l.radius() * 0.42));
		int placed = 0;
		for (int arc = 0; arc < 3 && placed < tokens.size() && l.radius() - inset >= innermost; arc++, inset += step) {
			double ring = l.reach(angle) - inset;
			int perArc = Math.max(1, (int) ((2 * Math.PI * ring / seats - 2) / step));
			int left = tokens.size() - placed;
			boolean last = arc == 2 || l.radius() - inset - step < innermost;
			int here = Math.min(perArc, left);
			boolean overflow = last && left > perArc;
			for (int k = 0; k < here; k++) {
				double a = angle + (k - (here - 1) / 2.0) * step / ring;
				int x = l.x(a, inset) - size / 2;
				int y = l.y(a, inset) - size / 2;
				if (overflow && k == here - 1) {
					g.fill(x, y, x + size, y + size, 0xC0303030);
					drawLines(g, List.of("+" + (tokens.size() - placed)), x + size / 2, y + size / 2 - 3, 0.75f, WHITE, true);
					placed = tokens.size();
					break;
				}
				Chip chip = tokens.get(placed++);
				placedChips.add(new Placed(chip, x, y, size, size));
				if (dragging == null || dragging.chip() != chip) {
					drawTokenChip(g, chip, x, y, size);
				}
			}
		}
	}

	/** A reminder token: its character's icon on a small disc, with a gold corner when the Storyteller made it public. */
	private void drawTokenChip(GuiGraphicsExtractor g, Chip chip, int x, int y, int size) {
		Ui.sprite(g, "seat", x - 1, y - 1, size + 2, size + 2);
		if (!Icons.drawToken(g, chip.source(), x, y, size, WHITE)) {
			g.fill(x, y, x + size, y + size, chip.color());
		}
		if (chip.isPublic() && chip.kind().equals("token")) {
			g.fill(x + size - 4, y, x + size, y + 4, 0xFF1A1408);
			g.fill(x + size - 3, y + 1, x + size - 1, y + 3, GOLD);
		}
	}

	// ------------------------------------------------------------ settings gear

	/** A 10x10 gear, as rows of pixels ('#' filled). */
	private static final String[] GEAR = {
		"....##....",
		".#.####.#.",
		"..######..",
		".###..###.",
		"####..####",
		"####..####",
		".###..###.",
		"..######..",
		".#.####.#.",
		"....##....",
	};
	private static final int GEAR_SIZE = 14;

	private int gearX() {
		return 4;
	}

	private int gearY() {
		return height - GEAR_SIZE - 4;
	}

	private boolean overGear(double mx, double my) {
		return hasSettingsGear() && mx >= gearX() && mx < gearX() + GEAR_SIZE && my >= gearY() && my < gearY() + GEAR_SIZE;
	}

	/** The settings button: a small gear in the corner, outside the circle and the drawer. */
	private void drawGear(GuiGraphicsExtractor g, boolean hover) {
		int x = gearX();
		int y = gearY();
		Ui.sprite(g, hover ? "button_hover" : "button", x, y, GEAR_SIZE, GEAR_SIZE);
		int colour = hover ? 0xFFFFE090 : 0xFFC0B090;
		for (int row = 0; row < GEAR.length; row++) {
			for (int col = 0; col < GEAR[row].length(); col++) {
				if (GEAR[row].charAt(col) == '#') {
					g.fill(x + 2 + col, y + 2 + row, x + 3 + col, y + 3 + row, colour);
				}
			}
		}
	}

	// ------------------------------------------------------------ the middle

	/** The phase in the middle, plus the vote count or the countdown. */
	private void drawCentre(GuiGraphicsExtractor g, Layout l, JsonObject state, JsonObject vote) {
		int y = l.cy() - 22;
		g.centeredText(font, centerText(), l.cx(), y, 0xFFD8CCB0);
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
				l.cx(), y + 11, 0.75f, MARKED, true);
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
		for (int raised : hands) {
			if (clock == null || locked.contains(raised)) {
				votes++;
			}
		}
		String count = (clock == null ? hands.size() + " hand" + (hands.size() == 1 ? "" : "s") + " up" : votes + " vote" + (votes == 1 ? "" : "s"))
			+ " / " + ClientState.integer(state, "threshold", 0) + " needed";
		drawLines(g, List.of("✋ " + count), l.cx(), l.cy() + 26, l.radius() < 100 ? 0.75f : 1f, GOLD, true);
	}

	/**
	 * The clock in the middle, like the one in the world: while someone is nominated, the short hand
	 * points at the nominator and the long hand at the nominee. While the votes are counted, the long
	 * hand moves from player to player and stops at each, in step with the server.
	 */
	private void drawClockHands(GuiGraphicsExtractor g, Layout l, JsonObject vote, List<JsonObject> seats) {
		if (vote != null) {
			int nominator = indexOf(seats, ClientState.integer(vote, "nominator", -1));
			if (nominator >= 0) {
				double a = angle(nominator, seats.size());
				hand(g, l, l.direction(a), Math.max(8, (int) ((l.reach(a) - l.token() / 2.0 - 6) * 0.55)), 2, 0xFFC89A2E);
			}
			Double minute = minuteAngle(vote, seats);
			if (minute != null) {
				hand(g, l, l.direction(minute), Math.max(10, (int) (l.reach(minute) - l.token() / 2.0 - 6)), 1, GOLD);
			}
		}
		// The netherite hub.
		g.fill(l.cx() - 4, l.cy() - 4, l.cx() + 5, l.cy() + 5, 0xFF2B2628);
		g.fill(l.cx() - 3, l.cy() - 3, l.cx() + 4, l.cy() + 4, 0xFF4A4245);
		g.fill(l.cx() - 3, l.cy() - 3, l.cx() + 1, l.cy() - 2, 0xFF6A6064);
	}

	/** Where the long hand points: at the nominee, or on its way round while the votes are counted. */
	private Double minuteAngle(JsonObject vote, List<JsonObject> seats) {
		JsonObject clock = ClientState.obj(vote, "clock");
		if (clock == null) {
			int nominee = indexOf(seats, ClientState.integer(vote, "nominee", -1));
			return nominee < 0 ? null : angle(nominee, seats.size());
		}
		int from = indexOf(seats, ClientState.integer(clock, "from", -1));
		int to = indexOf(seats, ClientState.integer(clock, "to", -1));
		if (from < 0 || to < 0) {
			return null;
		}
		double a1 = angle(from, seats.size());
		double a2 = angle(to, seats.size());
		if (ClientState.integer(clock, "countdown", 0) > 0 || from == to) {
			return a2;
		}
		if (a2 <= a1) {
			a2 += 2 * Math.PI;
		}
		// The hand moves over "move" ticks, then stays on the player until the next step.
		double ms = Math.max(1, ClientState.integer(clock, "move", ClientState.integer(clock, "ticks", 20)) * 50.0);
		double progress = Math.min(1.0, (System.currentTimeMillis() - ClientState.clockChangedAt()) / ms);
		return a1 + (a2 - a1) * progress;
	}

	private static void hand(GuiGraphicsExtractor g, Layout l, double angle, int length, int halfWidth, int color) {
		g.pose().pushMatrix();
		g.pose().translate(l.cx(), l.cy());
		g.pose().rotate((float) angle);
		g.fill(0, -halfWidth, length, halfWidth + 1, color);
		g.fill(length - 5, -halfWidth - 2, length, halfWidth + 3, color);
		g.pose().popMatrix();
	}

	/** A green badge with the count the clock reached with this voter. */
	private void countBadge(GuiGraphicsExtractor g, int x, int y, int number) {
		String text = String.valueOf(number);
		int w = Math.max(11, font.width(text) + 4);
		g.fill(x, y, x + w, y + 11, 0xFF2E8E3E);
		g.outline(x, y, w, 11, 0xFF0E2E12);
		g.centeredText(font, text, x + w / 2 + 1, y + 2, WHITE);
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

	// ------------------------------------------------------------ tooltips

	/** A token's or note's full label under the mouse; false if the mouse isn't over one. */
	private boolean drawChipTooltip(GuiGraphicsExtractor g, int mx, int my) {
		for (Placed p : placedChips) {
			if (mx >= p.x() && mx < p.x() + p.w() && my >= p.y() && my < p.y() + p.h()) {
				Chip chip = p.chip();
				List<String> lines = new ArrayList<>();
				lines.add(chip.label());
				String owner = chip.source() == null || chip.source().isBlank() ? null : characterName(chip.source());
				if (owner != null) {
					lines.add("From the " + owner);
				}
				if (chip.isPublic() && chip.kind().equals("token")) {
					lines.add("Public: everyone sees it");
				}
				drawTooltip(g, lines, mx, my, null, null);
				return true;
			}
		}
		return false;
	}

	private static String characterName(String id) {
		for (JsonObject c : ClientState.objects(ClientState.state(), "characters")) {
			if (id.equals(ClientState.str(c, "id", ""))) {
				return ClientState.str(c, "name", id);
			}
		}
		return null;
	}

	/** The seat's full name and character under the mouse, since the token may shorten them. */
	private void drawSeatTooltip(GuiGraphicsExtractor g, int mx, int my) {
		Integer id = seatAt(mx, my);
		if (id == null) {
			return;
		}
		JsonObject seat = seatJson(id);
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
		if (ClientState.integer(ClientState.state(), "aboutToDie", -1) == id) {
			lines.add("Marked for execution");
		}
		lines.addAll(seatHints(seat, spots.get(id).onTop(mx, my)));
		drawTooltip(g, lines, mx, my, seatCharacter(seat), seatTeam(seat));
	}

	/** Grey lines at the end of a seat's tooltip saying what the mouse buttons do. */
	protected List<String> seatHints(JsonObject seat, boolean onTop) {
		return List.of();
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

	/** A tooltip box; with a character, its large icon is drawn to the left of the text. */
	private void drawTooltip(GuiGraphicsExtractor g, List<String> lines, int mx, int my, JsonObject character, String team) {
		int textW = 0;
		for (String line : lines) {
			textW = Math.max(textW, font.width(line));
		}
		int icon = character != null && Icons.any() ? 2 * Icons.SIZE : 0;
		int w = textW + (icon > 0 ? icon + 4 : 0);
		int h = Math.max(icon, lines.size() * (font.lineHeight + 1));
		int x = Math.max(4, Math.min(mx + 10, width - w - 8));
		int y = Math.max(4, Math.min(my + 10, height - h - 6));
		Ui.sprite(g, "menu", x - 4, y - 4, w + 8, h + 7);
		if (icon > 0 && Icons.draw(g, character, team, x, y, icon, WHITE)) {
			x += icon + 4;
		}
		for (int i = 0; i < lines.size(); i++) {
			g.text(font, lines.get(i), x, y, i == 0 ? WHITE : 0xFFC8C0B0);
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
		drawLines(g, lines, centerX, y, scale, color, true);
	}

	private void drawLines(GuiGraphicsExtractor g, List<String> lines, int centerX, int y, float scale, int color, boolean shadow) {
		g.pose().pushMatrix();
		g.pose().translate(centerX, y);
		g.pose().scale(scale, scale);
		for (int i = 0; i < lines.size(); i++) {
			g.text(font, lines.get(i), -font.width(lines.get(i)) / 2, i * (font.lineHeight + 1), color, shadow);
		}
		g.pose().popMatrix();
	}

	/** Shortens text to a width, adding "…". */
	protected String fit(String text, int maxWidth) {
		return Ui.fit(text, maxWidth);
	}

	/** Splits text into at most {@code maxLines} lines at spaces, never inside a word. */
	protected List<String> wrap(String text, int maxWidth, int maxLines) {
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

	private int logColour(String kind) {
		return switch (kind) {
			case "error" -> RED;
			case "warning" -> GOLD;
			case "private", "card" -> 0xFFE0B0FF;
			case "public" -> 0xFFFFFF90;
			default -> 0xFFC8C8C8;
		};
	}

	private void drawLog(GuiGraphicsExtractor g, int panelLeft, int top) {
		List<ClientState.LogLine> lines = ClientState.log();
		if (lines.isEmpty()) {
			return;
		}
		lines = lines.subList(Math.max(0, lines.size() - logLines()), lines.size());
		g.fill(panelLeft + 3, top, width - 3, height - 3, 0xC0080608);
		g.fill(panelLeft + 3, top, width - 3, top + 1, 0xFF6A5030);
		int y = top + 5;
		for (ClientState.LogLine line : lines) {
			g.text(font, fit(line.text(), panelWidth()), panelX(), y, logColour(line.kind()));
			y += font.lineHeight + 1;
		}
	}

	/** With the drawer folded away: the last few messages, small, in the top right corner. */
	private void drawLogOverCircle(GuiGraphicsExtractor g) {
		List<ClientState.LogLine> lines = ClientState.log();
		lines = lines.subList(Math.max(0, lines.size() - 3), lines.size());
		int maxW = (int) (Math.min(260, width / 3) / 0.75f);
		int y = 4;
		for (ClientState.LogLine line : lines) {
			String text = fit(line.text(), maxW);
			int w = (int) (font.width(text) * 0.75f);
			g.pose().pushMatrix();
			g.pose().translate(width - TAB_W - 4 - w, y);
			g.pose().scale(0.75f, 0.75f);
			g.text(font, text, 0, 0, logColour(line.kind()));
			g.pose().popMatrix();
			y += 8;
		}
	}

	// ------------------------------------------------------------- input

	/** Opens a right-click menu at the mouse. */
	protected void openMenu(CtMenu newMenu) {
		menu = newMenu.isEmpty() ? null : newMenu.openAt((int) mouseX, (int) mouseY, width, height);
	}

	/** For the screenshots: opens a seat's menu as if it had been right-clicked. */
	void openSeatMenu(int seatId) {
		JsonObject seat = seatJson(seatId);
		if (seat != null) {
			CtMenu m = new CtMenu(ClientState.str(seat, "name", "?"));
			seatMenu(seat, m);
			mouseX = width / 3.0;
			mouseY = height / 4.0;
			openMenu(m);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double x = event.x();
		double y = event.y();
		mouseX = x;
		mouseY = y;
		if (menu != null) {
			CtMenu open = menu;
			menu = null;
			if (open.contains(x, y)) {
				open.click(x, y);
			}
			rebuildWidgets();
			return true;
		}
		if (overTab(x, y)) {
			toggleDrawer();
			return true;
		}
		if (drawerOpen && x >= width - panelW() && y >= panelBottom()) {
			return true; // the message log
		}
		if (overGear(x, y)) {
			SettingsScreen.open(this);
			return true;
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (drawerOpen && x >= width - panelW()) {
			return true;
		}
		for (Row row : rows) {
			if (overRow(row, x, y)) {
				if (event.button() == 1 && row.onRightClick() != null) {
					row.onRightClick().run();
				} else {
					row.onClick().run();
				}
				return true;
			}
		}
		int button = event.button();
		for (Placed p : placedChips) {
			if (x >= p.x() && x < p.x() + p.w() && y >= p.y() && y < p.y() + p.h()) {
				boolean shift = event.hasShiftDown();
				if (button == 1 || shift) {
					chipAltClicked(p.chip(), shift);
				} else if (button == 0) {
					dragging = p;
				}
				return true;
			}
		}
		Integer seatId = seatAt(x, y);
		if (seatId != null) {
			JsonObject seat = seatJson(seatId);
			if (seat != null) {
				switch (button) {
					case 0 -> seatClicked(seat, spots.get(seatId).onTop(x, y));
					case 1 -> {
						CtMenu m = new CtMenu(ClientState.str(seat, "name", "?"));
						seatMenu(seat, m);
						openMenu(m);
					}
					case 2 -> seatMiddleClicked(seat);
					default -> {
					}
				}
				rebuildWidgets();
			}
			return true;
		}
		if (button == 0 && selectedSeat != null) {
			selectedSeat = null; // a click on the table puts the selection down
			rebuildWidgets();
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
		if (drawerOpen && x >= width - panelW()) {
			panelScroll = Math.max(0, panelScroll - (int) (scrollY * 20));
			rebuildWidgets();
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	/** Tab folds the drawer away or opens it. */
	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		if (event.input() == com.mojang.blaze3d.platform.InputConstants.KEY_TAB && !(getFocused() instanceof net.minecraft.client.gui.components.EditBox)) {
			toggleDrawer();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		if (menu != null) {
			menu = null;
			return;
		}
		super.onClose();
	}

	private Integer seatAt(double x, double y) {
		for (Map.Entry<Integer, SeatSpot> e : spots.entrySet()) {
			if (e.getValue().onToken(x, y) || e.getValue().onBanner(x, y)) {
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
