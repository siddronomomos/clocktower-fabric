package dev.clocktower.client;

import dev.clocktower.client.ui.Ui;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Team;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The tabs down both edges of a grimoire, and the panel the open one shows.
 *
 * <ul>
 *   <li>Left: <b>TEXT</b> (what was said to you), <b>NPCS</b> (the Fabled and Loric in play; hover one to read it),
 *       <b>BLUFFS</b> (three character tokens that only the one looking sees).</li>
 *   <li>Right: <b>INFO</b> (what needs doing now, and the selected player: only there when it has something),
 *       <b>CHARACTERS</b> (the script), <b>FIRST NIGHT</b> and <b>OTHER NIGHTS</b> (the order characters wake in:
 *       one click shows the order, a second also what to do at each step, a third closes it).</li>
 * </ul>
 * At most one panel is open on each side ({@link Open}). As in the app they lie over the table: a left panel is a box
 * beside its tab, as tall as what is in it; the right ones are parchment sheets with a red strip down their left side
 * (the types' names, or a dot for each character in play). Only INFO keeps its own room.
 */
final class EdgeTabs {
	static final int TAB_W = 12;
	static final String INFO = "info";
	private static final String[][] LEFT = {{"text", "TEXT"}, {"npcs", "NPCS"}, {"bluffs", "BLUFFS"}};
	private static final String[][] RIGHT = {{INFO, "INFO"}, {"characters", "CHARACTERS"}, {"first", "FIRST NIGHT"}, {"other", "OTHER NIGHTS"}};
	private static final List<CharacterType> TYPES = List.of(CharacterType.TOWNSFOLK, CharacterType.OUTSIDER, CharacterType.MINION,
		CharacterType.DEMON, CharacterType.TRAVELLER);
	/** The players who have a character, under its name on a night sheet: purple ink. */
	private static final int IN_PLAY = 0xFF6A2AA0;

	/**
	 * Which panels are open, how far each is scrolled, and what the INFO panel last opened by itself for. Whoever plays
	 * here has one, {@link #OWN}: it is remembered while their grimoire is closed and reopened. A copy of the Grimoire has
	 * one of its own, so that nothing of theirs changes by looking at it.
	 */
	static final class Open {
		static final Open OWN = new Open();
		private String left = "";
		private String right = "";
		private boolean nightWide;
		private int scrollLeft;
		private int scrollRight;
		/** How tall what is in the left panel was when it was last drawn. */
		private int leftContent = 60;
		/** The last line of the text when it was last drawn: opened, and with a new one, the panel is at its end. */
		private ClientState.LogLine lastRead;
		private String attention = "";
		private String news = "";

		/** With the INFO panel open. */
		static Open withInfo() {
			Open open = new Open();
			open.openRight(INFO);
			return open;
		}

		boolean infoOpen() {
			return right.equals(INFO);
		}

		void openRight(String id) {
			right = id;
			nightWide = false;
			scrollRight = 0;
		}

		void closeRight() {
			right = "";
			nightWide = false;
		}

		void openLeft(String id) {
			left = id;
			scrollLeft = 0;
			lastRead = null;
		}

		/** Closes the sheets that lie over the table (every panel but INFO); true if one was open. */
		boolean closeSheets() {
			boolean open = !left.isEmpty() || !(right.isEmpty() || infoOpen());
			left = "";
			if (!infoOpen()) {
				closeRight();
			}
			return open;
		}

		String rightOpen() {
			return right;
		}

		/** For the screenshots: a night tab, opened wide or not. */
		void openNight(String id, boolean wide) {
			openRight(id);
			nightWide = wide;
		}

		/**
		 * What needs attention now ("" for nothing), and what is new to read: when either changes to something else, the
		 * INFO panel opens by itself. (Not for the news while {@code newsWaits}: it is read when the panel is next opened.)
		 */
		void heed(String attentionNow, String newsNow, boolean newsWaits) {
			if (!attentionNow.isEmpty() && !attentionNow.equals(attention) || !newsWaits && !newsNow.isEmpty() && !newsNow.equals(news)) {
				openRight(INFO);
			}
			attention = attentionNow;
			news = newsNow;
		}

		boolean needsAttention() {
			return !attention.isEmpty();
		}
	}

	private record Tab(String id, boolean leftSide, int x, int y, int h) {
	}

	/** Something in a panel that can be hovered or clicked. */
	record Hit(int x, int y, int w, int h, Runnable onClick, Runnable onRightClick, List<String> tip, Snapshot.Character tipCharacter) {
		boolean over(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private final GrimoireScreen host;
	private final Open open;
	private final List<Tab> tabs = new ArrayList<>();
	private final List<Hit> hits = new ArrayList<>();

	EdgeTabs(GrimoireScreen host, Open open) {
		this.host = host;
		this.open = open;
	}

	// ------------------------------------------------------------ the room they take

	/** How much of the left edge the open panel takes (without the tabs). */
	int leftPanelWidth() {
		return open.left.isEmpty() || !host.hasLeftSheets() || host.tabsHidden() ? 0 : Math.clamp(host.width * 28 / 100, 110, 180);
	}

	/** How much of the right edge the open panel takes (without the tabs). */
	int rightPanelWidth() {
		if (host.tabsHidden()) {
			return 0;
		}
		return switch (open.right) {
			case "" -> 0;
			case INFO -> host.hasInfo() ? host.panelW() : 0;
			case "characters" -> Math.clamp(host.width * 26 / 100, 110, 170);
			default -> open.nightWide ? Math.clamp(host.width * 6 / 10, 220, 430) : Math.clamp(host.width * 24 / 100, 104, 150);
		};
	}

	/**
	 * Where the circle's room begins and ends. As in the app, the panels lie over the table instead of pushing it
	 * aside; only INFO, with the Storyteller's buttons, keeps its own room.
	 */
	int leftEdge() {
		return host.tabsHidden() ? 2 : TAB_W;
	}

	int rightEdge() {
		// (While the grimoire is revealed the tabs are away, as in the app: the table has the whole screen.)
		return host.tabsHidden() ? host.width - 2 : host.width - (open.infoOpen() ? rightPanelWidth() : 0) - TAB_W;
	}

	/** Where the left tabs begin: under the picture in the top left corner. */
	private static final int LEFT_TABS = GrimoireScreen.SELF + 18;
	/** Where the right tabs and the sheets begin: under the cog. */
	private static final int RIGHT_TOP = 16;
	/** The red strip down the left of a parchment sheet. */
	private static final int STRIP = 11;
	private static final int STRIP_RED = 0xFF7A1A1A;
	/** Ink on parchment, faded (a step that is done, a player who sleeps). */
	private static final int FADED = 0xFF685941;

	/** The open left panel's box, as drawn last: x, y, w, h. The box is as tall as what is in it (last frame's). */
	private int[] leftBox = {0, 0, 0, 0};

	private static float tabScale(int screenHeight) {
		// Full-size letters where the screen is tall enough for all the tabs; smaller ones otherwise.
		return screenHeight >= 300 ? 1f : 0.75f;
	}

	private static int tabH(Font font, String label, float scale) {
		return (int) (font.width(label) * scale) + 10;
	}

	// ------------------------------------------------------------ drawing

	/** How tall the open panel on the left is: as tall as what is in it, which is known once it has been drawn. */
	private int leftBoxHeight(int bottom) {
		return Math.clamp(open.leftContent + 12, 40, Math.max(40, bottom - LEFT_TABS + 4));
	}

	void draw(GuiGraphicsExtractor g, int mx, int my) {
		tabs.clear();
		hits.clear();
		if (host.tabsHidden()) {
			leftBox = new int[] {0, 0, 0, 0};
			return;
		}
		Font font = Ui.font();
		float scale = tabScale(host.height);
		// Where each left tab is: the open panel is a box beside its own tab, as tall as what is in it.
		int openTabY = LEFT_TABS;
		int ty = LEFT_TABS;
		for (String[] tab : LEFT) {
			if (tab[0].equals(open.left)) {
				openTabY = ty;
			}
			ty += tabH(font, tab[1], scale) + 2;
		}
		int lw = leftPanelWidth();
		leftBox = new int[] {0, 0, 0, 0};
		if (lw > 0) {
			int bottom = host.tableBottom();
			int boxH = leftBoxHeight(bottom);
			int top = Math.clamp(openTabY - 8, LEFT_TABS - 4, Math.max(LEFT_TABS - 4, bottom - boxH));
			leftBox = new int[] {0, top, lw, boxH};
			g.fill(0, top, lw, top + boxH, 0xF0120E0C);
			Ui.panel(g, 0, top, lw, boxH);
			g.enableScissor(3, top + 3, lw - 3, top + boxH - 3);
			int start = top + 6 - open.scrollLeft;
			int end = switch (open.left) {
				case "text" -> drawText(g, 6, start, lw - 12);
				case "npcs" -> drawNpcs(g, 6, start, lw - 12);
				default -> drawBluffs(g, 6, start, lw - 12);
			};
			g.disableScissor();
			open.leftContent = end - start;
			if (open.left.equals("text") && !ClientState.log().isEmpty() && ClientState.log().getLast() != open.lastRead) {
				// (From the next picture on it is at its end: until it has been drawn, where that is isn't known.)
				open.lastRead = ClientState.log().getLast();
				open.scrollLeft = open.leftContent;
			}
			// (By the box of the next picture, which has grown with what came: this one's would leave the words too high in it.)
			open.scrollLeft = Math.clamp(open.scrollLeft, 0, Math.max(0, open.leftContent - (leftBoxHeight(bottom) - 12)));
		}
		int rw = rightPanelWidth();
		if (rw > 0 && !open.infoOpen()) {
			// A sheet of parchment laid over the table, as the app's character and night sheets are.
			int x0 = host.width - rw;
			int bottom = host.height - 2;
			Ui.sprite(g, "banner", x0, RIGHT_TOP, rw, bottom - RIGHT_TOP);
			g.fill(x0 + 3, RIGHT_TOP + 3, x0 + 3 + STRIP, bottom - 3, STRIP_RED);
			g.fill(x0 + 3 + STRIP, RIGHT_TOP + 3, x0 + 4 + STRIP, bottom - 3, 0xFF4A0E0E);
			g.enableScissor(x0 + 3, RIGHT_TOP + 3, host.width - 3, bottom - 3);
			int x = x0 + 6 + STRIP;
			int start = RIGHT_TOP + 6 - open.scrollRight;
			int end = open.right.equals("characters") ? drawCharacters(g, x, start, rw - 12 - STRIP)
				: drawNight(g, x, start, rw - 12 - STRIP, open.right.equals("first"));
			g.disableScissor();
			open.scrollRight = Math.clamp(open.scrollRight, 0, Math.max(0, end - start - (bottom - RIGHT_TOP - 12)));
		}
		// The tabs: down the screen's edges; the open one sticks out of its panel's inner side, and so does any other
		// that would lie over the panel's words (as on the right, where they all go beside the sheet). One that only
		// meets the panel's frame, just over its own tab, stays at the edge.
		int y = LEFT_TABS;
		for (String[] tab : LEFT) {
			if (host.hasLeftSheets()) {
				boolean beside = tab[0].equals(open.left)
					|| y < leftBox[1] + leftBox[3] - 6 && y + tabH(font, tab[1], scale) > leftBox[1] + 6;
				y = tab(g, font, tab, true, beside ? lw : 0, y, mx, my);
			}
		}
		y = RIGHT_TOP + 4;
		for (String[] tab : RIGHT) {
			if (tab[0].equals(INFO) ? !host.hasInfo() : !host.hasSheets()) {
				continue;
			}
			y = tab(g, font, tab, false, host.width - rw - TAB_W, y, mx, my);
		}
	}

	private int tab(GuiGraphicsExtractor g, Font font, String[] tab, boolean leftSide, int x, int y, int mx, int my) {
		String label = tab[1];
		float scale = tabScale(host.height);
		int h = tabH(font, label, scale);
		boolean isOpen = (leftSide ? open.left : open.right).equals(tab[0]);
		boolean hover = Ui.inside(mx, my, x, y, TAB_W, h);
		// Something waits in the panel: the tab itself turns red (a flag beside it would lie over the names by it).
		boolean waiting = tab[0].equals(INFO) && !isOpen && open.needsAttention();
		Ui.sprite(g, "tab", x, y, TAB_W, h, isOpen ? Ui.WHITE : 0xFFD0D0D0);
		if (waiting) {
			g.fill(x + 1, y + 1, x + TAB_W - 1, y + h - 1, 0xFFB03020);
		}
		// The label reads down the tab.
		g.pose().pushMatrix();
		g.pose().translate(x + TAB_W / 2f + 4 * scale, y + h / 2f);
		g.pose().rotate((float) (Math.PI / 2));
		g.pose().scale(scale, scale);
		g.text(font, label, -font.width(label) / 2, 0, isOpen ? Ui.GOLD : hover || waiting ? Ui.WHITE : 0xFFC0B090, false);
		g.pose().popMatrix();
		tabs.add(new Tab(tab[0], leftSide, x, y, h));
		return y + h + 2;
	}

	private static int heading(GuiGraphicsExtractor g, String text, int x, int y, int colour) {
		g.text(Ui.font(), text, x, y, colour, false);
		return y + 12;
	}

	/** Small text that wraps; returns where the next line goes. */
	private static int small(GuiGraphicsExtractor g, String text, int x, int y, int w, int colour) {
		Font font = Ui.font();
		for (FormattedCharSequence line : font.split(Component.literal(text), (int) (w / 0.75f))) {
			g.pose().pushMatrix();
			g.pose().translate(x, y);
			g.pose().scale(0.75f, 0.75f);
			g.text(font, line, 0, 0, colour, false);
			g.pose().popMatrix();
			y += 8;
		}
		return y;
	}

	private int drawText(GuiGraphicsExtractor g, int x, int y, int w) {
		y = heading(g, "Text", x, y, Ui.GOLD);
		List<ClientState.LogLine> lines = ClientState.log();
		if (lines.isEmpty()) {
			return small(g, "Nothing has been said to you yet.", x, y, w, Ui.TEXT_DIM);
		}
		for (ClientState.LogLine line : lines) {
			y = small(g, line.text(), x, y, w, GrimoireScreen.logColour(line.kind())) + 3;
		}
		return y;
	}

	private int drawNpcs(GuiGraphicsExtractor g, int x, int y, int w) {
		y = heading(g, "Fabled and Loric", x, y, Ui.GOLD);
		List<Snapshot.Character> npcs = host.state().fabled();
		int tile = 30;
		int columns = Math.max(1, (w + 4) / (tile + 4));
		boolean canAdd = host.canAddNpc();
		int shown = npcs.size() + (canAdd ? 1 : 0);
		if (shown == 0) {
			return small(g, "None in play.", x, y, w, Ui.TEXT_DIM);
		}
		for (int i = 0; i < shown; i++) {
			int tx = x + (i % columns) * (tile + 4);
			int ty = y + (i / columns) * (tile + 12);
			if (i == npcs.size()) {
				// The Storyteller's way to add one.
				Ui.sprite(g, "seat", tx, ty, tile, tile, 0xFF808080);
				g.centeredText(Ui.font(), "+", tx + tile / 2, ty + tile / 2 - 4, Ui.WHITE);
				hits.add(new Hit(tx, ty, tile, tile, () -> host.perform(new Gestures.Does.AddNpc()), null, List.of("Add a Fabled or Loric"), null));
				continue;
			}
			Snapshot.Character npc = npcs.get(i);
			token(g, npc, null, tx, ty, tile);
			Ui.centred(g, Ui.fit(npc.name(), (int) ((tile + 2) / 0.5f)), tx + tile / 2, ty + tile + 2, 0.5f, Ui.TEXT, false);
			List<String> tip = new ArrayList<>(List.of(npc.name(), npc.ability()));
			if (canAdd) {
				tip.add("Click for what to do");
			}
			hits.add(new Hit(tx, ty, tile, tile + 8, canAdd ? () -> host.npcClicked(npc) : null, null, tip, npc));
		}
		return y + ((shown - 1) / columns + 1) * (tile + 12);
	}

	private int drawBluffs(GuiGraphicsExtractor g, int x, int y, int w) {
		y = heading(g, host.bluffsTitle(), x, y, Ui.GOLD);
		int tile = Math.min(36, (w - 8) / 3);
		for (int i = 0; i < 3; i++) {
			int slot = i;
			int tx = x + i * (tile + 4);
			Snapshot.Character character = host.bluffAt(i);
			if (character == null) {
				Ui.sprite(g, "seat", tx, y, tile, tile, 0xFF8A8A8A);
				g.centeredText(Ui.font(), "?", tx + tile / 2, y + tile / 2 - 4, 0xFF4A3A2A);
			} else {
				token(g, character, Icons.usualTeam(character), tx, y, tile);
				Ui.centred(g, Ui.fit(character.name(), (int) ((tile + 2) / 0.5f)), tx + tile / 2, y + tile + 2, 0.5f, Ui.TEXT, false);
			}
			List<String> tip = character == null ? List.of("Click to choose a character")
				: List.of(character.name(), character.ability(), "Click to change it; right-click to empty it");
			hits.add(new Hit(tx, y, tile, tile + 8, () -> host.bluffClicked(slot, false), () -> host.bluffClicked(slot, true), tip, character));
		}
		y += tile + 12;
		return small(g, host.bluffsNote(), x, y, w, Ui.TEXT_DIM);
	}

	/** A character token: the square tile with the character's icon on it. */
	private static void token(GuiGraphicsExtractor g, Snapshot.Character character, Team team, int x, int y, int size) {
		Ui.sprite(g, "seat", x, y, size, size);
		int icon = Icons.crispSize((int) (size * 0.6));
		Icons.draw(g, character, team, x + (size - icon) / 2, y + (size - icon) / 2, icon, Ui.WHITE);
	}

	/**
	 * The script's characters on a parchment sheet, as the app's: a group for each type, its name down the red strip
	 * beside it, and each character's icon and name in its team's colour.
	 */
	private int drawCharacters(GuiGraphicsExtractor g, int x, int y, int w) {
		String script = host.state().script();
		y = heading(g, Ui.fit(script == null ? "Characters" : script, w), x, y, 0xFF8E1E1E);
		List<Snapshot.Character> all = host.state().characters();
		int stripX = x - 3 - STRIP;
		for (CharacterType type : TYPES) {
			List<Snapshot.Character> ofType = all.stream().filter(c -> c.type() == type).toList();
			if (ofType.isEmpty()) {
				continue;
			}
			int groupTop = y;
			for (Snapshot.Character character : ofType) {
				Icons.draw(g, character, Icons.usualTeam(character), x, y, 12, Ui.WHITE);
				g.text(Ui.font(), Ui.fit(character.name(), w - 16), x + 15, y + 2, GrimoireScreen.typeColor(type), false);
				hits.add(new Hit(x, y, w, 13, null, null,
					List.of(character.name(), character.ability()), character));
				y += 14;
			}
			// One of a type is named as one ("Demon"); and a group is at least as tall as its name is long, so that
			// the name is never cut short.
			String label = type.displayName(ofType.size()).toUpperCase(Locale.ROOT);
			y = Math.max(y, groupTop + (int) Math.ceil(Ui.font().width(label) * 0.5f) + 2);
			upward(g, label, stripX, groupTop, y - groupTop);
			g.fill(stripX, y + 1, stripX + STRIP, y + 2, 0xFF4A0E0E);
			y += 4;
		}
		return y;
	}

	/** A team's name reading up the red strip, in the middle of the stretch of the sheet it names. */
	private static void upward(GuiGraphicsExtractor g, String label, int stripX, int top, int h) {
		Font font = Ui.font();
		float scale = font.width(label) * 0.75f <= h - 2 ? 0.75f : 0.5f;
		String shown = Ui.fit(label, (int) ((h - 2) / scale));
		g.pose().pushMatrix();
		g.pose().translate(stripX + (STRIP - 8 * scale) / 2f + 0.5f, top + h / 2f);
		g.pose().rotate((float) (-Math.PI / 2));
		g.pose().scale(scale, scale);
		g.text(font, shown, -font.width(shown) / 2, 0, Ui.TEXT, false);
		g.pose().popMatrix();
	}

	/**
	 * A night's order. Every character of the script that wakes is listed; for the Storyteller, the ones in play
	 * are marked in purple with their players' names, and on the night itself the steps that are done are ticked
	 * and the players who won't wake are greyed (the night helper).
	 */
	private int drawNight(GuiGraphicsExtractor g, int x, int y, int w, boolean first) {
		Font font = Ui.font();
		y = heading(g, first ? "First night" : "Other nights", x, y, 0xFF8E1E1E);
		int stripX = x - 3 - STRIP;
		int nameW = open.nightWide ? Math.min(96, w / 3) : w - 16;
		for (Gestures.NightLine night : Gestures.nightLines(host.state(), first)) {
			Snapshot.NightOrderEntry entry = night.entry();
			NightStep.Kind kind = entry.kind();
			String id = entry.id();
			String name = entry.name();
			String reminder = reminderText(entry.reminder());
			List<Snapshot.Seat> players = night.players();
			boolean done = night.done();
			boolean sleeps = night.asleep();
			boolean marked = night.inPlay();
			List<FormattedCharSequence> text = open.nightWide && !reminder.isEmpty()
				? font.split(Component.literal(reminder), (int) ((w - nameW - 20) / 0.75f)) : List.of();
			List<String> who = players.stream().map(p -> p.name()).toList();
			int rowH = Math.max(14 + (open.nightWide && !who.isEmpty() ? 6 : 0), text.size() * 8 + 4);

			int top = y;
			if (marked) {
				// In play: a pale dot on the red strip, as the app marks it.
				g.fill(stripX + 3, y + 4, stripX + STRIP - 3, y + 9, Ui.TEXT);
				g.fill(stripX + 4, y + 3, stripX + STRIP - 4, y + 10, Ui.TEXT);
			}
			int colour = done || sleeps ? FADED : kind == NightStep.Kind.CHARACTER ? GrimoireScreen.typeColor(entry.type()) : Ui.INK;
			if (kind == NightStep.Kind.CHARACTER) {
				Snapshot.Character character = Icons.characterById(id);
				Icons.draw(g, character, Icons.usualTeam(character), x + 1, y + 1, 12, done || sleeps ? 0xFFA09888 : Ui.WHITE);
			} else {
				g.centeredText(font, switch (kind) {
					case DUSK -> "☾";
					case DAWN -> "☀";
					case MINION_INFO -> "M";
					default -> "D";
				}, x + 7, y + 3, colour);
			}
			g.text(font, Ui.fit((done ? "✔ " : "") + name, nameW), x + 16, y + 3, colour, false);
			if (open.nightWide && !who.isEmpty()) {
				small(g, Ui.fit(String.join(", ", who), (int) (nameW / 0.75f)), x + 16, y + 13, nameW, IN_PLAY);
			}
			int ty = y + 3;
			for (FormattedCharSequence line : text) {
				g.pose().pushMatrix();
				g.pose().translate(x + 20 + nameW, ty);
				g.pose().scale(0.75f, 0.75f);
				g.text(font, line, 0, 0, done || sleeps ? FADED : Ui.INK, false);
				g.pose().popMatrix();
				ty += 8;
			}
			y += rowH;

			List<String> tip = new ArrayList<>();
			tip.add(name + (who.isEmpty() ? "" : " (" + String.join(", ", who) + ")"));
			if (!reminder.isEmpty()) {
				tip.add(reminder);
			}
			for (Snapshot.SheetStep step : night.steps()) {
				if (!step.wakes() && !step.why().isEmpty()) {
					tip.add("Won't wake: " + step.why());
				}
			}
			Runnable click = null;
			if (!night.menu().isEmpty()) {
				tip.add("Click for what to do");
				click = () -> host.openMenu(host.menuOf(name, night.menu()));
			}
			hits.add(new Hit(x, top, w, rowH, click, null, tip, kind == NightStep.Kind.CHARACTER ? Icons.characterById(id) : null));
		}
		return y;
	}

	/**
	 * A night sheet's line as plain words: its stars (round the words to point at, which are capitals already) taken
	 * out, and its "place a reminder token" mark shown as a dot.
	 */
	static String reminderText(String raw) {
		return raw == null ? "" : raw.replace("*", "").replace(":reminder:", "●").replaceAll("\\s+", " ").trim();
	}

	// ------------------------------------------------------------ input

	/** What the mouse is over in a panel, if anything. */
	Hit hovered(double mx, double my) {
		if (!overPanel(mx, my)) {
			return null;
		}
		for (Hit hit : hits) {
			if (hit.over(mx, my)) {
				return hit;
			}
		}
		return null;
	}

	/** Whether the mouse is over an open panel (so the circle under it isn't clicked). */
	boolean overPanel(double mx, double my) {
		int rw = rightPanelWidth();
		return Ui.inside(mx, my, leftBox[0], leftBox[1], leftBox[2], leftBox[3])
			|| (rw > 0 && !open.infoOpen() && mx >= host.width - rw && my >= RIGHT_TOP);
	}

	private Tab tabAt(double mx, double my) {
		for (Tab tab : tabs) {
			if (Ui.inside(mx, my, tab.x(), tab.y(), TAB_W, tab.h())) {
				return tab;
			}
		}
		return null;
	}

	/** A tooltip for a tab under the mouse, or null. */
	String tabTip(double mx, double my) {
		Tab tab = tabAt(mx, my);
		if (tab == null) {
			return null;
		}
		return switch (tab.id()) {
			case "text" -> "What has been said to you";
			case "npcs" -> "The Fabled and Loric in play";
			case "bluffs" -> "Three bluffs that only you see";
			case INFO -> "What needs doing, and the selected player";
			case "characters" -> "The script's characters";
			case "first" -> "The first night's order (click again for what to do)";
			default -> "The other nights' order (click again for what to do)";
		};
	}

	/** True if the click was on a tab or in a panel. */
	boolean click(double mx, double my, int button) {
		Tab tab = tabAt(mx, my);
		if (tab != null) {
			if (tab.leftSide()) {
				open.openLeft(open.left.equals(tab.id()) ? "" : tab.id());
			} else if (tab.id().equals("first") || tab.id().equals("other")) {
				// Closed, then the order, then the order with what to do, then closed again.
				if (!open.right.equals(tab.id())) {
					open.openRight(tab.id());
				} else if (!open.nightWide) {
					open.nightWide = true;
				} else {
					open.closeRight();
				}
			} else if (open.right.equals(tab.id())) {
				open.closeRight();
			} else {
				open.openRight(tab.id());
			}
			host.relayout();
			return true;
		}
		if (!overPanel(mx, my)) {
			return false;
		}
		Hit hit = hovered(mx, my);
		if (hit != null) {
			Runnable action = button == GrimoireScreen.RIGHT ? hit.onRightClick() : hit.onClick();
			if (action != null) {
				action.run();
			}
		}
		return true;
	}

	boolean scroll(double mx, double my, double amount) {
		if (Ui.inside(mx, my, leftBox[0], leftBox[1], leftBox[2], leftBox[3])) {
			open.scrollLeft = Math.max(0, open.scrollLeft - (int) (amount * 20));
			return true;
		}
		int rw = rightPanelWidth();
		if (rw > 0 && !open.infoOpen() && mx >= host.width - rw && my >= RIGHT_TOP) {
			open.scrollRight = Math.max(0, open.scrollRight - (int) (amount * 20));
			return true;
		}
		return false;
	}
}
