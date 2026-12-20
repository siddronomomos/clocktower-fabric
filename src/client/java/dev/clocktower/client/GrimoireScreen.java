package dev.clocktower.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.CtMenu;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Shared layout for both grimoires, laid out like the table of the game and the online app for it:
 * <ul>
 *   <li>the table fills the screen, on a block of the game for each edition. Round it, clockwise from the top, each
 *       player has their picture (their face; a cushion while the seat is empty) with a name plate across its outer
 *       edge, and further in, over the picture's inner side, a square token: the character's icon, its name along the
 *       bottom, a frame in the alignment's colour, and a shroud over its top when the player is dead, with their vote
 *       token on it until they have used their vote. Reminder tokens and notes go further in still;</li>
 *   <li>the voting clock's two hands, the script and the phase in the middle;</li>
 *   <li>tabs down both edges ({@link EdgeTabs}): TEXT, NPCS and BLUFFS on the left; INFO (what needs doing now and
 *       the selected player: it opens by itself when something needs attention), CHARACTERS and the two nights'
 *       orders on the right;</li>
 *   <li>in the top left corner whose grimoire this is (their picture and plate); in the top right the cog with the
 *       game's menu, and the latest message;</li>
 *   <li>a bar of the most-used buttons under the table (Dawn, Dusk, Start the clock...).</li>
 * </ul>
 * Mouse: left click, right click (a menu) and middle click on a token do what each grimoire says. Tokens can be
 * dragged between players. In a grimoire that is only looked at ({@link Gestures#lookOnly}) the clicks, drags and
 * keys that would change the game are off, and it is not asked what it may do with the shroud, the vote token,
 * reminder tokens, the Fabled and Loric or the seats. Text never runs outside its box: long words are shortened with
 * "…" and the full text shows on hover.
 */
abstract class GrimoireScreen extends Screen implements Ui.Backdrop {
	protected static final int WHITE = Ui.WHITE;
	protected static final int GREY = Ui.GREY;
	protected static final int GOLD = Ui.GOLD;
	protected static final int RED = 0xFFFF6060;
	/** What is said to one player alone: an answer, a night card, a private message. */
	protected static final int PRIVATE = 0xFFE0B0FF;
	protected static final int GOOD = 0xFF3A7ADE;
	protected static final int EVIL = 0xFFD83A32;
	protected static final int NEUTRAL = 0;
	/** The mouse's buttons, by the game's own numbers (they aren't 0, 1 and 2: left is 1, middle 2, right 3). */
	static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;
	static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
	static final int MIDDLE = InputConstants.MOUSE_BUTTON_MIDDLE;
	private static final int MARKED = 0xFFFF3030;
	private static final int BUTTON_H = 18;
	private static final int BANNER_H = 11;
	/** A name plate with a small second line under the name (an empty seat's "Click to claim", the corner's title). */
	private static final int BANNER_TWO_H = BANNER_H + 4;
	/** Small words on a name plate: lighter than its name, and still 4.5:1 on the plate's darker parchment. */
	private static final int PLATE_HINT = 0xFF6B563A;
	private static final int QUICK_H = 18;
	/** The height of the strip along the bottom of a token where the character's name is written. */
	private static final int NAME_STRIP = 7;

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

		/**
		 * Whether it can be picked up and dragged to another seat: not a public token in a player's grimoire, which
		 * is the Storyteller's to move.
		 */
		boolean lifts() {
			return !kind.equals("public");
		}
	}

	/** Text in the drawer. */
	private record PanelText(int y, List<FormattedCharSequence> lines, int color, int scale) {
	}

	/** A character icon in the drawer. */
	private record PanelIcon(int y, Snapshot.Character character, Team team, int size) {
	}

	/** A clickable row of text (e.g. the night sheet); {@code onRightClick} may be null. */
	protected record Row(int x, int y, int w, int h, String text, int color, Runnable onClick, Runnable onRightClick) {
	}

	private record Placed(Chip chip, int x, int y, int w, int h) {
		Area area() {
			return new Area(x, y, w, h);
		}
	}

	/** Where something was drawn on the table: x, y, width and height. */
	private record Area(int x, int y, int w, int h) {
	}

	/** A button in the bar under the circle. */
	private record Quick(String label, CtButton.Style style, Runnable onPress, String tip) {
		/** The same button without the key in brackets after its words ("Edition (2)": "Edition"); the key is in its tooltip then. */
		Quick withoutKey() {
			Matcher key = KEY_IN_BRACKETS.matcher(label);
			return key.matches() ? new Quick(key.group(1), style, onPress, tip == null ? label : tip) : this;
		}

		/** The button of this: greyed, and doing nothing, when it has nothing to do. */
		CtButton button(int x, int y, int w, int h) {
			CtButton button = new CtButton(x, y, w, h, label, onPress == null ? () -> { } : onPress).style(style);
			button.active = onPress != null;
			return tip == null ? button : button.tooltip(tip);
		}
	}

	private static final Pattern KEY_IN_BRACKETS = Pattern.compile("(.+) \\(\\S{1,6}\\)");

	/**
	 * Where a seat was drawn this frame: its token's centre and size, the size of its icon, its name plate, and its
	 * picture (x, y, size).
	 */
	private record SeatSpot(int cx, int cy, int size, int icon, int bannerX, int bannerY, int bannerW, int bannerH, int ax, int ay,
		int avatar) {
		boolean onToken(double mx, double my) {
			return Math.abs(mx - cx) <= size / 2.0 && Math.abs(my - cy) <= size / 2.0;
		}

		boolean onBanner(double mx, double my) {
			return mx >= bannerX && mx < bannerX + bannerW && my >= bannerY && my < bannerY + bannerH;
		}

		boolean onAvatar(double mx, double my) {
			return mx >= ax && mx < ax + avatar && my >= ay && my < ay + avatar;
		}

		/** Anywhere on the seat: its picture, its plate or its token. */
		boolean on(double mx, double my) {
			return onToken(mx, my) || onBanner(mx, my) || onAvatar(mx, my);
		}

		/** The top quarter of the token, where the shroud goes. */
		boolean onTop(double mx, double my) {
			return onToken(mx, my) && my < cy - size / 4.0;
		}

		/** On the vote token's place in the shroud's middle, or the pixel round it (never less than 8 across, to aim at). */
		boolean onVoteToken(double mx, double my) {
			int aim = Math.max(8, icon / 2);
			return Ui.inside(mx, my, cx - aim / 2, cy - size / 2 + icon / 16, aim, aim);
		}
	}

	/** Whether the character's name runs along the bottom of a token this size: there is one, and room for it. */
	private static boolean nameStrip(Snapshot.Character character, int size) {
		return character != null && character.name() != null && size >= 26;
	}

	/** How big a token's icon is drawn: its 16 by 16 pixels each whole on screen, smaller over the character's name. */
	private static int iconSize(int size, Snapshot.Character character) {
		return Icons.crispSize((int) (size * (nameStrip(character, size) ? 0.56 : 0.66)));
	}

	/**
	 * Where the circle is drawn this frame: an oval like a table, wider than tall when the screen is, so the
	 * seats use the room at the sides. As in the app, each seat is two rings deep: the player's picture on the outer
	 * ring, with their name plate across its outer edge, and their character token on the inner ring, over the
	 * picture's inner side. {@code rx} and {@code ry} are the tokens' ring; the pictures are {@code pull} further out.
	 *
	 * @param token the tokens' size
	 * @param chord the distance between neighbouring tokens (the closest pair)
	 * @param avatar the pictures' size
	 * @param pull how much further out than its token a seat's picture is
	 * @param ring the distance between neighbouring pictures (the closest pair)
	 */
	private record Layout(int cx, int cy, int rx, int ry, int token, int chord, int avatar, int pull, int ring) {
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

	/** The tabs down both edges, and the panel the open one shows. */
	private final EdgeTabs edge = new EdgeTabs(this);
	/** Whether the INFO panel has anything in it this frame; with nothing, it and its tab aren't there. */
	private boolean infoContent;
	/** The strip along the top: who you are, the latest message, the cog. */
	private static final int TOP_BAR = 14;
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
	private final List<Quick> centreButtons = new ArrayList<>();
	/** The seat being dragged to another place (seats mode), and where the drag began. */
	private Integer movingSeat;
	private double movingFromX;
	private double movingFromY;
	protected final List<Row> rows = new ArrayList<>();
	private final Map<Integer, SeatSpot> spots = new LinkedHashMap<>();
	private final List<Placed> placedChips = new ArrayList<>();
	/** Where a seat's "+N more" (the notes that didn't fit) was drawn. */
	private final List<Area> moreMarks = new ArrayList<>();
	/** Where the reminders and their "+N more" were when the table was last drawn: the words in the middle keep out of their way. */
	private final List<Area> tokensBefore = new ArrayList<>();
	/** How many seats the table being drawn has. */
	private int seatsShown;
	/** The box of the vote that is on, over the middle of the table; null with no vote. */
	private CentreBox voteBox;
	private Placed dragging;
	private CtMenu menu;
	private double mouseX;
	private double mouseY;

	protected GrimoireScreen(String title) {
		super(Component.literal(title));
	}

	/** The role this screen is for. */
	protected abstract Snapshot.Role role();

	/** Adds the drawer's buttons and text, and the bar's buttons, for the current state. */
	protected abstract void buildPanel(Snapshot state);

	/** The colour of the ring round a seat's token (the alignment shown), or 0 for none. */
	protected abstract int seatColor(Snapshot.Seat seat);

	/** The seat's character (or guess) as text: shown in the tooltip, and on the token when there's no icon. */
	protected abstract String seatLabel(Snapshot.Seat seat);

	/** The chips shown by a seat. */
	protected abstract List<Chip> chipsFor(Snapshot.Seat seat);

	/**
	 * A left click on a seat.
	 *
	 * @param onTop true if the click was on the top quarter of the token, where the shroud goes
	 */
	protected abstract void seatClicked(Snapshot.Seat seat, boolean onTop);

	/** A right click on a seat: fills its menu. */
	protected abstract void seatMenu(Snapshot.Seat seat, CtMenu menu);

	/** A middle click on a seat. */
	protected void seatMiddleClicked(Snapshot.Seat seat) {
	}

	/** A chip was dropped on a seat. */
	protected abstract void chipMoved(Chip chip, int toSeat);

	/** Whether Shift was held for the click being handled (see {@link #seatClicked}). */
	protected boolean shiftHeld;

	/** The vote token's place on a dead player's shroud was clicked. True if that did something. */
	protected boolean voteTokenClicked(Snapshot.Seat seat) {
		return false;
	}

	/**
	 * What a click on the vote token's place on a dead player's shroud does, as a line of their tooltip; null where it
	 * does nothing (and no faint vote token shows there then).
	 */
	protected String voteTokenHint(Snapshot.Seat seat) {
		return null;
	}

	/** A chip was right-clicked (or shift-clicked). */
	protected abstract void chipAltClicked(Chip chip, boolean shift);

	/**
	 * What needs attention now (a prompt, information to send, a vote...), as text that changes when something new
	 * comes up; "" for nothing. When it changes, the drawer opens by itself.
	 */
	protected String attention(Snapshot state) {
		return "";
	}

	/** Something new to read but nothing to do (a message from the Storyteller): opens the drawer, no "!" on its tab. */
	protected String news(Snapshot state) {
		return "";
	}

	/**
	 * The character whose icon a seat shows (from the grimoire state), or null for none.
	 * The Storyteller sees the true character; a player sees their own, and their guesses for others.
	 */
	protected Snapshot.Character seatCharacter(Snapshot.Seat seat) {
		return null;
	}

	/** A second, smaller icon on the token: the character the player believes they are, for the Storyteller. */
	protected Snapshot.Character seatSecondCharacter(Snapshot.Seat seat) {
		return null;
	}

	/** Which version of the seat's icon to show: the good one, the evil one, or (null) the neutral one. */
	protected Team seatTeam(Snapshot.Seat seat) {
		return null;
	}

	/** True if hovering the top quarter of a living player's token should preview the shroud (the Storyteller). */
	protected boolean canShroud() {
		return false;
	}

	// ------------------------------------------------------------ the grimoire's reveal

	/**
	 * True while the grimoire is being revealed (the game has ended). As in the app, the table then shows only its
	 * tokens: the tabs down both edges are away, every token lies face down until the Storyteller turns it over, and
	 * the middle is kept for who won.
	 */
	protected static boolean revealing() {
		return ClientState.state().phase() == Phase.ENDED;
	}

	/** True while the tabs down both edges are away. */
	boolean tabsHidden() {
		return revealing();
	}

	/** Whether this grimoire has the sheets down its edges (the text, the characters, the night orders...) besides INFO. */
	protected boolean hasSheets() {
		return true;
	}

	/** Whether a seat's token lies face down: during the reveal, until the Storyteller turns it over. */
	protected boolean faceDown(Snapshot.Seat seat) {
		return false;
	}

	/** Whether the mouse over a face-down token shows what it is: the Storyteller's, as in the app. */
	protected boolean peeks() {
		return false;
	}

	/** Who won, once everyone has been shown. Null until then. */
	protected Team shownResult() {
		return null;
	}

	/** The box in the middle of the table during the reveal (the Storyteller's): its heading, what it says, and a note. */
	private String revealHeading;
	private String revealText;
	private String revealNote;

	/** Puts the reveal's box in the middle of the table; the buttons added with {@link #centre} are its buttons. */
	protected void revealBox(String heading, String text, String note) {
		revealHeading = heading;
		revealText = text;
		revealNote = note;
	}

	/**
	 * Whether the reveal's box, where it would be in the middle of the table, lies clear of every seat's token (and
	 * the winner's name over it, of the tokens above). On a small screen the tokens leave no room for it there: its
	 * buttons then go in the bar under the table, and the box isn't drawn.
	 */
	private boolean revealBoxFits(Layout l, int seats) {
		RevealBox box = revealBoxAt(l);
		int top = box.slim() ? resultTop(l, box.h()) : box.y();
		int half = box.slim() ? Math.max(box.w() / 2, (int) Math.ceil(font.width("GOOD") * resultScale(l) / 2)) : box.w() / 2;
		int reach = l.token() / 2 + 2;
		for (int i = 0; i < seats; i++) {
			double angle = angle(i, seats);
			boolean aside = Math.abs(l.x(angle, 0) - l.cx()) >= half + reach;
			boolean above = l.y(angle, 0) + reach <= top;
			boolean below = l.y(angle, 0) - reach >= box.y() + box.h();
			if (!aside && !above && !below) {
				return false;
			}
		}
		return true;
	}

	/** Where the reveal's box is, its lines of text (none once it is slim), and where each of its buttons goes (x, y, width). */
	private record RevealBox(int x, int y, int w, int h, List<String> lines, List<int[]> buttons, boolean slim) {
	}

	private static final float REVEAL_TEXT = 0.75f;
	private static final int REVEAL_BUTTON_H = 15;

	/**
	 * The reveal's box. Until the result is shown it is in the middle of the table, with what to do written in it. Once
	 * the winner's name has the middle, it is only its row of buttons, under the name (the app's box moves down out of
	 * the name's way too; here there is less room, and it would lie over the tokens at the bottom of the table).
	 */
	private RevealBox revealBoxAt(Layout l) {
		boolean slim = shownResult() != null;
		int room = Math.max(120, Math.min(circleRight() - circleLeft() - 8, 250));
		// The buttons are as wide as their words, side by side; whatever doesn't fit goes on the next row.
		int gap = 2;
		List<List<Integer>> rows = new ArrayList<>();
		List<Integer> widths = new ArrayList<>();
		int inRow = 0;
		for (int i = 0; i < centreButtons.size(); i++) {
			int w = Math.min(font.width(centreButtons.get(i).label()) + 10, room - 10);
			widths.add(w);
			if (rows.isEmpty() || inRow + gap + w > room - 10) {
				rows.add(new ArrayList<>());
				inRow = 0;
			}
			inRow += (rows.getLast().isEmpty() ? 0 : gap) + w;
			rows.getLast().add(i);
		}
		int widest = 0;
		for (List<Integer> row : rows) {
			widest = Math.max(widest, row.stream().mapToInt(widths::get).sum() + gap * (row.size() - 1));
		}
		int w = Math.min(room, Math.max(widest + 10, slim ? 0 : 170));
		List<String> lines = slim ? List.of() : wrap(revealText, (int) ((w - 12) / REVEAL_TEXT), 6);
		int textH = slim ? 0 : lines.size() * 8 + (revealNote == null ? 0 : 8);
		int buttonsH = rows.size() * (REVEAL_BUTTON_H + 2);
		int h = slim ? 4 + buttonsH + 2 : 5 + 10 + 2 + textH + 4 + buttonsH + 3;
		int y = slim ? resultTop(l, h) + resultHeight(l) + 5 : l.cy() - h / 2;
		y = Math.max(2, Math.min(y, height - h - 3));
		int by = y + (slim ? 4 : 5 + 10 + 2 + textH + 4);
		List<int[]> buttons = new ArrayList<>();
		for (int i = 0; i < centreButtons.size(); i++) {
			buttons.add(null);
		}
		for (List<Integer> row : rows) {
			int total = row.stream().mapToInt(widths::get).sum() + gap * (row.size() - 1);
			int bx = l.cx() - total / 2;
			for (int i : row) {
				buttons.set(i, new int[] {bx, by, widths.get(i)});
				bx += widths.get(i) + gap;
			}
			by += REVEAL_BUTTON_H + 2;
		}
		return new RevealBox(l.cx() - w / 2, y, w, h, lines, buttons, slim);
	}

	/** How large the winner's side is written in the middle of the table, and how tall it is with "HAS WON!" under it. */
	private float resultScale(Layout l) {
		return Math.clamp(l.radius() * 1.15f / Math.max(1, font.width("GOOD")), 2f, 6f);
	}

	private float resultSmall(Layout l) {
		return Math.max(1f, resultScale(l) / 2.6f);
	}

	private int resultHeight(Layout l) {
		return (int) Math.ceil(8 * resultScale(l) + 2 + 8 * resultSmall(l));
	}

	/** Where the winner's name begins: it and what is under it (a box {@code under} tall, or nothing) are in the middle together. */
	private int resultTop(Layout l, int under) {
		return Math.max(2, l.cy() - (resultHeight(l) + (under > 0 ? 5 + under : 0)) / 2);
	}

	/** A colour part of the way from one to another. */
	private static int blend(int from, int to, float part) {
		int out = 0xFF000000;
		for (int shift = 0; shift <= 16; shift += 8) {
			int a = from >> shift & 0xFF;
			int b = to >> shift & 0xFF;
			out |= Math.round(a + (b - a) * part) << shift;
		}
		return out;
	}

	/**
	 * The middle of the table during the reveal. Once everyone has been shown who won: the side, in great letters of
	 * its colour (the app's blue, or its orange-red, lighter at the top of the letters), over "HAS WON!" in white. And
	 * the Storyteller's box.
	 */
	private void drawReveal(GuiGraphicsExtractor g, Layout l) {
		RevealBox box = revealHeading == null ? null : revealBoxAt(l);
		Team won = shownResult();
		if (won != null) {
			boolean evil = won == Team.EVIL;
			String side = evil ? "EVIL" : "GOOD";
			float big = resultScale(l);
			int top = resultTop(l, box == null ? 0 : box.h());
			int half = (int) Math.ceil(font.width(side) * big / 2) + 4;
			int from = evil ? 0xFFFF6900 : 0xFF46D5FF;
			int to = evil ? 0xFFCE0100 : 0xFF1F65FF;
			// It is written over whatever is in the middle of the table. Where that is tokens (a small screen), a shade
			// behind it keeps it readable.
			int wide = Math.max(half, (int) Math.ceil(font.width("HAS WON!") * resultSmall(l) / 2) + 4);
			int x0 = l.cx() - wide - 4;
			int x1 = l.cx() + wide + 4;
			int y0 = top - 4;
			int y1 = top + resultHeight(l) + 3;
			if (spots.values().stream().anyMatch(spot -> spot.cx() + spot.size() / 2 > x0 && spot.cx() - spot.size() / 2 < x1
				&& spot.cy() + spot.size() / 2 > y0 && spot.cy() - spot.size() / 2 < y1)) {
				g.fill(x0, y0, x1, y1, 0xB008060C);
			}
			// Its shadow, once; then the letters row by row of their pixels, each row its own shade.
			drawLines(g, List.of(side), l.cx(), top, big, 0xFF000000 | blend(from, to, 1f) & 0x3F3F3F, true);
			int rows = 7;
			for (int row = 0; row < rows; row++) {
				g.enableScissor(l.cx() - half, top + Math.round(row * big), l.cx() + half, top + Math.round((row + 1) * big));
				drawLines(g, List.of(side), l.cx(), top, big, blend(from, to, row / (float) (rows - 1)), false);
				g.disableScissor();
			}
			drawLines(g, List.of("HAS WON!"), l.cx(), top + (int) Math.ceil(8 * big) + 2, resultSmall(l), WHITE, true);
		}
		if (box == null) {
			return;
		}
		g.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), 0xE0100C0A);
		g.outline(box.x(), box.y(), box.w(), box.h(), 0xFF6A5030);
		if (box.slim()) {
			return;
		}
		drawLines(g, List.of(revealHeading.toUpperCase(Locale.ROOT)), l.cx(), box.y() + 5, 1f, WHITE, true);
		int y = box.y() + 5 + 10 + 2;
		drawLines(g, box.lines(), l.cx(), y, REVEAL_TEXT, 0xFFE8E0D0, false);
		if (revealNote != null) {
			drawLines(g, List.of(fit(revealNote, (int) ((box.w() - 12) / REVEAL_TEXT))), l.cx(), y + box.lines().size() * 8, REVEAL_TEXT, GREY, false);
		}
	}

	/** The colour of a token's back, and of the rim round it. */
	private static final int TOKEN_BACK = 0xFF54466E;
	private static final int TOKEN_BACK_RIM = 0xFF241C34;
	/** A dead player's name plate: greyed, but no further than the ink of their name can still be read on it. */
	private static final int DEAD_PLATE = 0xFFA1A1A1;

	/** Extra ring colour for a seat (e.g. chosen as a target, awake), or 0. */
	protected int seatOutline(Snapshot.Seat seat) {
		return 0;
	}

	static Screen forRole() {
		return switch (ClientState.role()) {
			case STORYTELLER -> new StorytellerScreen();
			case PLAYER -> new PlayerScreen();
			case NONE -> new LobbyScreen();
		};
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void tick() {
		if (ClientState.role() != role()) {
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
		Snapshot state = ClientState.state();
		String attention = attention(state);
		String news = news(state);
		if (!attention.isEmpty() && !attention.equals(seenAttention) || !news.isEmpty() && !news.equals(seenNews)) {
			// Something to do, or something new to read: the INFO panel opens by itself.
			EdgeTabs.openRight(EdgeTabs.INFO);
		}
		seenAttention = attention;
		seenNews = news;
		panelTexts.clear();
		panelIcons.clear();
		panelButtons.clear();
		quick.clear();
		centreButtons.clear();
		rows.clear();
		panelY = 6 - panelScroll;
		revealHeading = null;
		revealText = null;
		revealNote = null;
		buildPanel(state);
		int seatCount = state.seats().size();
		if (revealHeading != null && !revealBoxFits(layout(seatCount), seatCount)) {
			// No room for the reveal's box among the tokens: its buttons go under the table.
			quick.addAll(centreButtons);
			centreButtons.clear();
			revealHeading = null;
		}
		Snapshot.Vote vote = state.vote();
		if (vote != null && revealHeading == null && !centreButtons.isEmpty() && voteButtonsBelow(state, vote, seatCount)) {
			// No room for the vote's buttons among the tokens (a small window, a large GUI scale): they go under the
			// table, whole, and the box in the middle keeps its two lines.
			quick.addAll(centreButtons);
			centreButtons.clear();
		}
		infoContent = !panelTexts.isEmpty() || !panelButtons.isEmpty() || !panelIcons.isEmpty();
		int widest = 0;
		for (Row row : rows) {
			widest = Math.max(widest, row.x() + row.w());
		}
		int sideMax = Math.max(70, width / 6);
		rowScale = widest + 10 <= sideMax ? 1f : (widest * 0.75f) + 10 <= sideMax ? 0.75f : width < 560 ? 0.5f : 0.75f;
		sideWidth = rows.isEmpty() ? 0 : Math.clamp((int) (widest * rowScale) + 10, 70, sideMax);
		int bottom = panelBottom();
		for (CtButton b : panelButtons) {
			b.visible = infoOpen() && b.getY() >= 0 && b.getY() + BUTTON_H <= bottom;
		}
		addQuickBar();
		addCentreButtons();
	}

	/** The buttons in the middle of the table, two to a row, under the phase. */
	private void addCentreButtons() {
		if (centreButtons.isEmpty()) {
			return;
		}
		Layout l = layout(ClientState.state().seats().size());
		if (revealHeading != null) {
			// The reveal's buttons, in its box. (What has been done already stays where it was, greyed, as in the app.)
			RevealBox box = revealBoxAt(l);
			for (int i = 0; i < centreButtons.size(); i++) {
				int[] at = box.buttons().get(i);
				addRenderableWidget(centreButtons.get(i).button(at[0], at[1], at[2], REVEAL_BUTTON_H));
			}
			return;
		}
		CentreBox box = centreBoxAt(l, ClientState.state());
		for (int i = 0; i < centreButtons.size(); i++) {
			int[] at = box.buttons().get(i);
			addRenderableWidget(centreButtons.get(i).button(at[0], at[1], at[2], CENTRE_BUTTON_H));
		}
	}

	/** Where the buttons in the middle of the table go (x, y and width of each), and the box round a vote's. */
	private record CentreBox(int x, int y, int w, int h, List<int[]> buttons) {
	}

	private static final int CENTRE_BUTTON_H = 16;
	/** The two lines of a vote's box (the majority; who nominated whom), over its buttons. */
	private static final int VOTE_LINES_H = 25;

	/**
	 * The buttons in the middle of the table: a vote's, in its box under the hub, or the seats', in setup, by the
	 * phase. They are as wide as their words wherever the tokens leave the room: all in one row or two to a row,
	 * whichever lies clear of every token (a vote's box is better short, so its row is tried first; the seats' four
	 * are better two to a row, all alike, or else each as wide as its own words). On a table too crowded for any of
	 * those they are two to a row and as narrow as they must be; and of the ways that all lie over a token, the one
	 * that covers the least is taken.
	 */
	private CentreBox centreBoxAt(Layout l, Snapshot state) {
		Snapshot.Vote vote = state.vote();
		int seats = state.seats().size();
		int words = 0;
		for (Quick q : centreButtons) {
			words = Math.max(words, font.width(q.label()) + 10);
		}
		int narrow = Math.min(Math.max(words, 42), centreButtonWidth(l));
		List<CentreBox> ways = new ArrayList<>();
		if (vote != null) {
			VoteLines lines = voteLines(state, vote);
			int text = Math.max(font.width(lines.majority()), (int) Math.ceil(font.width(lines.nomination()) * 0.75f)) + 8;
			// (Tight: the box as narrow as it was before the words had their room, its lines cut to fit.)
			int tight = Math.min(text, 2 * narrow + 10);
			ways.add(centreBox(l, true, Math.max(1, centreButtons.size()), 0, text));
			if (!centreButtons.isEmpty()) {
				// (With no buttons in it, its two lines are all there is: as wide as they are.)
				ways.add(centreBox(l, true, 2, words, text));
				ways.add(centreBox(l, true, 2, words, tight));
				ways.add(centreBox(l, true, 2, narrow, tight));
			}
		} else {
			ways.add(centreBox(l, false, 2, words, 0));
			ways.add(centreBox(l, false, Math.max(1, centreButtons.size()), 0, 0));
			ways.add(centreBox(l, false, 2, 0, 0));
			ways.add(centreBox(l, false, 2, narrow, 0));
		}
		CentreBox best = ways.getFirst();
		int least = Integer.MAX_VALUE;
		for (CentreBox way : ways) {
			int covered = coveredTokens(l, seats, way);
			if (covered < least) {
				best = way;
				least = covered;
			}
		}
		return best;
	}

	/**
	 * One way to lay the middle's buttons out: {@code perRow} to a row, each {@code width} wide (0: each as wide as its
	 * own words), every row centred; in a vote under its two lines, in a box at least {@code text} wide.
	 */
	private CentreBox centreBox(Layout l, boolean vote, int perRow, int width, int text) {
		int gap = 2;
		int top = vote ? l.cy() + VOTE_BOX : l.cy() - 8;
		int by = top + (vote ? VOTE_LINES_H : 0);
		int widest = 0;
		List<int[]> buttons = new ArrayList<>();
		for (int from = 0; from < centreButtons.size(); from += perRow) {
			int to = Math.min(centreButtons.size(), from + perRow);
			int[] widths = new int[to - from];
			int total = -gap;
			for (int i = from; i < to; i++) {
				widths[i - from] = width > 0 ? width : Math.max(30, font.width(centreButtons.get(i).label()) + 10);
				total += widths[i - from] + gap;
			}
			int bx = l.cx() - total / 2;
			for (int w : widths) {
				buttons.add(new int[] {bx, by, w});
				bx += w + gap;
			}
			widest = Math.max(widest, total);
			by += CENTRE_BUTTON_H + 2;
		}
		if (!vote) {
			// No box: only the buttons themselves.
			return new CentreBox(l.cx() - widest / 2, top, widest, Math.max(0, by - 2 - top), buttons);
		}
		int w = Math.max(widest + 10, text);
		return new CentreBox(l.cx() - w / 2, top, w, by - top + (buttons.isEmpty() ? 0 : 2), buttons);
	}

	/** How much of the seats' tokens a box in the middle lies over, in pixels: 0 when it is clear of them all. */
	private static int coveredTokens(Layout l, int seats, CentreBox box) {
		int half = l.token() / 2 + 2;
		int covered = 0;
		for (int i = 0; i < seats; i++) {
			double angle = angle(i, seats);
			int across = Math.min(box.x() + box.w(), l.x(angle, 0) + half) - Math.max(box.x(), l.x(angle, 0) - half);
			int down = Math.min(box.y() + box.h(), l.y(angle, 0) + half) - Math.max(box.y(), l.y(angle, 0) - half);
			if (across > 0 && down > 0) {
				covered += across * down;
			}
		}
		return covered;
	}

	/**
	 * A vote's two lines: the majority it needs, and who nominated whom with the hands that count so far, kept in its
	 * parts (where the line is too long, it is the names that are cut: see nominationLine).
	 */
	private record VoteLines(String majority, String nominator, String verb, String nominee, String hands) {
		/** The second line, whole. */
		String nomination() {
			return nominator + verb + nominee + hands;
		}
	}

	private VoteLines voteLines(Snapshot state, Snapshot.Vote vote) {
		int threshold = state.threshold();
		Snapshot.Clock clock = vote.clock();
		boolean exile = vote.kind() == Nomination.Kind.EXILE;
		int votes = 0;
		Set<Integer> locked = new HashSet<>(vote.locked());
		List<Integer> hands = vote.hands();
		for (int raised : hands) {
			if (clock == null || locked.contains(raised)) {
				votes++;
			}
		}
		return new VoteLines("Majority is " + threshold + " vote" + (threshold == 1 ? "" : "s"),
			seatName(vote.nominator()),
			exile ? " exiles " : " nominated ",
			seatName(vote.nominee()),
			"  ✋ " + (clock == null ? hands.size() : votes));
	}

	/**
	 * Who nominated whom and the count, within {@code room}: the nominator's name gives way first, so the one on trial
	 * is still read; with both names long, each keeps half of what is left.
	 */
	private String nominationLine(VoteLines lines, int room) {
		int names = room - font.width(lines.verb()) - font.width(lines.hands());
		String nominee = fit(lines.nominee(), Math.max(names / 2, names - font.width(lines.nominator())));
		return fit(lines.nominator(), names - font.width(nominee)) + lines.verb() + nominee + lines.hands();
	}

	/** The buttons under the circle, centred, in one row. */
	private void addQuickBar() {
		if (quick.isEmpty()) {
			return;
		}
		int left = circleLeft();
		int right = circleRight();
		int gap = 4;
		int count = quick.size();
		int room = right - left - 8 - gap * (count - 1);
		int each = Math.min(120, room / count);
		// All the same width while every button's words fit in it. Where they don't (the INFO panel open beside a
		// row of six), each is as wide as its own words and what is left over is shared out; a little short of that,
		// the room round the words gives way first. With too little room even for that, the keys in brackets go
		// (each is in its button's tooltip then); and then the longest give way.
		int ease = EASE * count;
		List<Quick> bar = quick;
		int[] widths = wordWidths(bar);
		if (sum(widths) - ease > room) {
			bar = quick.stream().map(Quick::withoutKey).toList();
			widths = wordWidths(bar);
		}
		int words = sum(widths);
		int longest = 0;
		for (int w : widths) {
			longest = Math.max(longest, w);
		}
		if (longest <= each) {
			Arrays.fill(widths, each);
		} else if (words - ease <= room) {
			int spare = Math.floorDiv(room - words, count);
			for (int i = 0; i < count; i++) {
				widths[i] += spare;
			}
		} else {
			int cap = each;
			for (int c = longest; c > each; c--) {
				int capped = 0;
				for (int w : widths) {
					capped += Math.min(w, c);
				}
				if (capped <= room) {
					cap = c;
					break;
				}
			}
			for (int i = 0; i < count; i++) {
				widths[i] = Math.min(widths[i], cap);
			}
		}
		int x = left + (right - left - sum(widths) - gap * (count - 1)) / 2;
		int y = height - QUICK_H - 4;
		for (int i = 0; i < count; i++) {
			addRenderableWidget(bar.get(i).button(x, y, widths[i], QUICK_H));
			x += widths[i] + gap;
		}
	}

	/** A little more room round a button's words than they need, where the bar has it (see addQuickBar). */
	private static final int EASE = 2;

	/** How wide each button has to be for its words, with that little more room round them. */
	private int[] wordWidths(List<Quick> buttons) {
		int[] widths = new int[buttons.size()];
		for (int i = 0; i < widths.length; i++) {
			widths[i] = font.width(buttons.get(i).label()) + CtButton.MARGIN + EASE;
		}
		return widths;
	}

	private static int sum(int[] numbers) {
		int sum = 0;
		for (int n : numbers) {
			sum += n;
		}
		return sum;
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
		return edge.leftEdge();
	}

	private int circleRight() {
		return edge.rightEdge();
	}

	/** True while the INFO panel is showing (it is open, and has something in it). */
	private boolean infoOpen() {
		return !tabsHidden() && EdgeTabs.infoOpen() && infoContent;
	}

	// What the edge tabs ask of the screen they are on.

	boolean hasInfo() {
		return infoContent;
	}

	boolean needsAttention() {
		return !seenAttention.isEmpty();
	}

	void relayout() {
		rebuildWidgets();
	}

	/** True if this grimoire may add a Fabled or Loric (the Storyteller's). */
	boolean canAddNpc() {
		return false;
	}

	void addNpc() {
	}

	/** A Fabled or Loric in the NPCS tab was clicked by someone who may add them. */
	void npcClicked(Snapshot.Character npc) {
	}

	/** The character in one of this grimoire's three bluff places, or null. */
	Snapshot.Character bluffAt(int slot) {
		return null;
	}

	/** A bluff place was clicked: choose a character for it, or with {@code clear} empty it. */
	void bluffClicked(int slot, boolean clear) {
	}

	String bluffsTitle() {
		return "Bluffs";
	}

	String bluffsNote() {
		return "Only you see these.";
	}

	/** True if the night tabs should mark the characters in play (the Storyteller's grimoire knows them). */
	boolean marksInPlay() {
		return false;
	}

	/** Fills the menu of a line of tonight's order: {@code steps} are tonight's steps for that line. */
	void nightRowMenu(List<Snapshot.SheetStep> steps, CtMenu menu) {
	}

	/** A key pressed in the grimoire (no text box has the focus): its own shortcuts. True if it did something. */
	protected boolean hotkey(int key) {
		return false;
	}

	/** True while seats can be dragged to another place in the circle, and removed with the cross on their plate. */
	protected boolean canMoveSeats() {
		return false;
	}

	/** Whether seats can be moved, as {@link #canMoveSeats} says, but never in a grimoire that is only looked at. */
	private boolean movesSeats() {
		return !Gestures.lookOnly(ClientState.state()) && canMoveSeats();
	}

	/** A seat was dragged onto another: it takes that place ({@code toIndex} counts from 0). */
	protected void seatMoved(int seatId, int toIndex) {
	}

	/** The cross on a seat's plate was clicked. */
	protected void seatRemoved(int seatId) {
	}

	/** What an empty seat's token says. */
	protected String emptySeatText() {
		return "Click to claim";
	}

	/** A button in the middle of the table (the seat buttons, in setup; the vote's). */
	protected void centre(String label, CtButton.Style style, Runnable onPress) {
		centreButtons.add(new Quick(label, style, onPress, null));
	}

	/** As above, with what it does for its tooltip. With nothing to do ({@code onPress} null) it is there, greyed. */
	protected void centre(String label, CtButton.Style style, Runnable onPress, String tip) {
		centreButtons.add(new Quick(label, style, onPress, tip));
	}

	/** Fills the cog's menu (top right). With nothing in it, there is no cog. */
	protected void cogMenu(CtMenu menu) {
	}

	/** What is written under the name in the top-left corner: "Storyteller". */
	protected String selfTitle() {
		return "";
	}

	/**
	 * Whose picture is in the top-left corner: the Storyteller's, as in the app (in the Storyteller's own grimoire that
	 * is whose grimoire it is). Null: nobody's.
	 */
	protected UUID cornerPlayer() {
		return minecraft.player == null ? null : minecraft.player.getUUID();
	}

	protected String cornerName() {
		return minecraft.getUser().getName();
	}

	/** Where the scrolling part of the INFO panel ends. */
	private int panelBottom() {
		return height - 6;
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
		panelTexts.add(new PanelText(panelY, lines, color, 1));
		panelY += lines.size() * (font.lineHeight + 1) + 2;
	}

	/** A line of the drawer written twice as large: the one thing on it to read first (an answer). */
	protected void bigText(String text, int color) {
		if (text == null || text.isEmpty()) {
			return;
		}
		List<FormattedCharSequence> lines = font.split(Component.literal(text), panelWidth() / 2);
		panelTexts.add(new PanelText(panelY, lines, color, 2));
		panelY += lines.size() * (2 * font.lineHeight + 1) + 3;
	}

	protected void gap(int pixels) {
		panelY += pixels;
	}

	/** A large character icon in the drawer, if the server has icons (takes no room otherwise). */
	protected void icon(Snapshot.Character character, Team team) {
		if (character != null && Icons.any()) {
			panelIcons.add(new PanelIcon(panelY, character, team, 2 * Icons.SIZE));
			panelY += 2 * Icons.SIZE + 3;
		}
	}

	protected void button(String label, Runnable onPress) {
		addButton(panelX(), panelWidth(), label, onPress, true, CtButton.Style.NORMAL);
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

	/** Two buttons side by side, the left one the thing to do next (in the colour of the step that moves the game on). */
	protected void mainButtons(String left, Runnable onLeft, String right, Runnable onRight) {
		int half = (panelWidth() - 4) / 2;
		addButton(panelX(), half, left, onLeft, false, CtButton.Style.PRIMARY);
		addButton(panelX() + half + 4, half, right, onRight, true, CtButton.Style.NORMAL);
	}

	/** A row of a list in the drawer: words to click. */
	protected void listRow(String label, int colour, Runnable onPress) {
		CtButton b = new CtButton(panelX(), panelY, panelWidth(), font.lineHeight + 3, label, onPress).row(colour);
		addRenderableWidget(b);
		panelButtons.add(b);
		panelY += font.lineHeight + 3;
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
		quick.add(new Quick(label, style, onPress, null));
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
		drawBackground(g);
		drawCircle(g, mx, my);
		drawTopBar(g, mx, my);
		drawStatus(g);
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
		edge.draw(g, mx, my);
		if (infoOpen()) {
			drawDrawer(g);
		}
		super.extractRenderState(g, mx, my, delta);
		if (infoOpen() && panelY > panelBottom()) {
			Ui.moreBelow(g, width - panelW() + 3, width - 3, panelBottom());
		}
		if (menu != null) {
			menu.draw(g, mx, my);
			return;
		}
		if (movingSeat != null && Math.hypot(mx - movingFromX, my - movingFromY) > 4) {
			drawTooltip(g, List.of("Drop " + seatName(movingSeat) + " on the seat whose place it takes"), mx, my, null, null);
		} else if (dragging != null) {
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
			drawTooltip(g, List.of("Game menu"), mx - 60, my, null, null);
		} else if (edge.tabTip(mx, my) != null) {
			drawTooltip(g, List.of(edge.tabTip(mx, my)), mx, my, null, null);
		} else if (edge.hovered(mx, my) != null) {
			EdgeTabs.Hit hit = edge.hovered(mx, my);
			List<String> lines = new ArrayList<>();
			for (int i = 0; i < hit.tip().size(); i++) {
				lines.addAll(i == 0 ? List.of(hit.tip().get(i)) : wrap(hit.tip().get(i), 190, 8));
			}
			// Under what it describes (or over it, at the foot of the screen), not on top of it.
			int tipH = Math.max(hit.tipCharacter() != null && Icons.any() ? 2 * Icons.SIZE : 0, lines.size() * (font.lineHeight + 1));
			int below = hit.y() + hit.h() + 6;
			int tipY = below + tipH + 6 <= height ? below : Math.max(4, hit.y() - tipH - 7);
			drawTooltip(g, lines, hit.x() - 10, tipY - 10, hit.tipCharacter(), hit.tipCharacter() == null ? null : Icons.usualTeam(hit.tipCharacter()));
		} else if (edge.overPanel(mx, my) || infoOpen() && mx >= width - panelW()) {
			// Over a panel: nothing of the circle underneath to describe.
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
				if (y > -10 * t.scale() && y < bottom) {
					if (t.scale() == 1) {
						g.text(font, line, panelX(), y, t.color());
					} else {
						g.pose().pushMatrix();
						g.pose().translate(panelX(), y);
						g.pose().scale(t.scale(), t.scale());
						g.text(font, line, 0, 0, t.color());
						g.pose().popMatrix();
					}
				}
				y += t.scale() * font.lineHeight + 1;
			}
		}
		g.disableScissor();
	}

	private void toggleDrawer() {
		if (EdgeTabs.infoOpen()) {
			EdgeTabs.closeRight();
		} else {
			EdgeTabs.openRight(EdgeTabs.INFO);
		}
		rebuildWidgets();
	}

	/** For the screenshots: the INFO panel open, or folded away. */
	static void setDrawerOpen(boolean open) {
		if (open) {
			EdgeTabs.openRight(EdgeTabs.INFO);
		} else {
			EdgeTabs.closeRight();
		}
	}

	/** The vote whose buttons were last placed, on which table, and whether they went under it. */
	private String placedVote = "";
	private boolean placedBelow;

	/**
	 * Whether a vote's buttons go under the table: when no way of laying them out in the middle lies clear of every
	 * token. Decided once for a vote on a table, so that they stay where they are while the hands go up.
	 */
	private boolean voteButtonsBelow(Snapshot state, Snapshot.Vote vote, int seats) {
		String key = vote.nominator() + ">" + vote.nominee() + " " + seats
			+ " " + width + "x" + height + " " + circleLeft() + "-" + circleRight();
		if (!key.equals(placedVote)) {
			placedVote = key;
			Layout l = layout(seats);
			placedBelow = coveredTokens(l, seats, centreBoxAt(l, state)) > 0;
		}
		return placedBelow;
	}

	// ------------------------------------------------------------ the circle

	private Layout layout(int seats) {
		int left = circleLeft();
		int right = circleRight();
		// The table reaches the top of the screen, as in the app: the corners keep the Storyteller's picture and the cog.
		int top = 2;
		int bottom = height - (quick.isEmpty() ? 4 : QUICK_H + 8);
		int areaW = right - left;
		int areaH = bottom - top;
		int cx = left + areaW / 2;
		int cy = top + areaH / 2;
		// The largest pictures that fit: the pictures may not touch, and the tokens (four fifths of a picture) may not
		// either. (Smaller pictures leave a wider table, so the first size that fits, coming down, is the largest.)
		// A few players in a small window would have tokens so large that they lie over the phase in the middle of the
		// table: there the pictures are smaller still, as small as leaves the phase its line, but never under half.
		int room = (int) Math.ceil(font.width(WIDEST_PHASE) * 0.75f / 2) + 1;
		Layout largest = null;
		for (int avatar = 64; avatar > 16; avatar--) {
			Layout l = ring(cx, cy, areaW, areaH, avatar, seats);
			if (avatar > Math.min(l.ring() - 3, (int) ((l.chord() - 2) / 0.8))) {
				continue;
			}
			if (largest == null) {
				largest = l;
			}
			if (2 * avatar < largest.avatar()) {
				break;
			}
			if (clearOfSeats(l, seats, l.cy() - PHASE_ABOVE, l.cy() - PHASE_ABOVE + 8) >= room) {
				return l;
			}
		}
		return largest != null ? largest : ring(cx, cy, areaW, areaH, 16, seats);
	}

	/** How far above the middle of the table the phase is written. */
	private static final int PHASE_ABOVE = 22;
	/** The longest the phase's line gets: the day and its part together, where the timer has no line of its own. */
	private static final String WIDEST_PHASE = "Day 9  Nominations";

	/** The table for pictures of a size: each name plate lies across the outer edge of its picture, half off it. */
	private static Layout ring(int cx, int cy, int areaW, int areaH, int avatar, int seats) {
		int pull = (int) Math.round(avatar * 0.72);
		int ary = Math.max(30, areaH / 2 - avatar / 2 - BANNER_H / 2 - 1);
		// Wider than tall, but not so flat that the seats at the ends crowd together.
		int arx = Math.max(30, Math.min(areaW / 2 - avatar / 2 - 2, (int) (ary * 1.5)));
		int ry = Math.max(16, ary - pull);
		int rx = Math.max(16, arx - pull);
		return new Layout(cx, cy, rx, ry, Math.max(14, (int) Math.round(avatar * 0.8)), closest(rx, ry, seats), avatar, pull,
			closest(arx, ary, seats));
	}

	/**
	 * How far apart the closest two neighbours of {@code seats} round an oval are, for squares: across or down,
	 * whichever is more (two squares that far apart just don't overlap).
	 */
	private static int closest(int rx, int ry, int seats) {
		int chord = 200;
		for (int i = 0; seats > 1 && i < seats; i++) {
			double a1 = angle(i, seats);
			double a2 = angle(i + 1, seats);
			chord = Math.min(chord, (int) Math.max(Math.abs(rx * (Math.cos(a1) - Math.cos(a2))), Math.abs(ry * (Math.sin(a1) - Math.sin(a2)))));
		}
		return chord;
	}

	private void drawCircle(GuiGraphicsExtractor g, int mx, int my) {
		spots.clear();
		tokensBefore.clear();
		for (Placed p : placedChips) {
			tokensBefore.add(p.area());
		}
		tokensBefore.addAll(moreMarks);
		placedChips.clear();
		moreMarks.clear();
		addSpots.clear();
		voteBox = null;
		Snapshot state = ClientState.state();
		List<? extends Snapshot.Seat> seats = state.seats();
		int n = seats.size();
		seatsShown = n;
		Layout l = layout(n);
		if (n == 0) {
			// (Over the seats' buttons, when they are in the middle.)
			g.centeredText(font, emptyText(), l.cx(), centreButtons.isEmpty() ? l.cy() : l.cy() - 22, GREY);
			return;
		}
		Snapshot.Vote vote = state.vote();
		Set<Integer> hands = vote == null ? Set.of() : new HashSet<>(vote.hands());
		Set<Integer> locked = vote == null ? Set.of() : new HashSet<>(vote.locked());
		int marked = Objects.requireNonNullElse(state.aboutToDie(), -1);
		int nominee = vote == null ? -1 : vote.nominee();
		int following = Objects.requireNonNullElse(state.following(), -1);

		boolean reveal = revealing();
		boolean lookOnly = Gestures.lookOnly(state);
		if (!reveal) {
			// The clock first, so the words in the middle and the vote's box are read over its hands. (The reveal has the
			// table to itself: no clock, only who won and the Storyteller's box, drawn last, over everything.)
			drawClockHands(g, l, vote, seats);
			voteBox = vote == null ? null : centreBoxAt(l, state);
			drawCentre(g, l, state, vote != null);
		}
		// The Storyteller's tokens carry their place in each night's order, counted among the characters in play.
		Snapshot.NightOrder order = marksInPlay() && !reveal ? state.nightOrder() : null;
		Map<String, Integer> firstRank = order == null ? Map.of() : nightRanks(order.first(), seats);
		Map<String, Integer> otherRank = order == null ? Map.of() : nightRanks(order.other(), seats);

		for (int i = 0; i < n; i++) {
			Snapshot.Seat seat = seats.get(i);
			int id = seat.id();
			double angle = angle(i, n);
			int size = l.token();
			int cx = l.x(angle, 0);
			int cy = l.y(angle, 0);
			int x = cx - size / 2;
			int y = cy - size / 2;
			boolean alive = seat.alive();

			// The player's picture, on the outer ring: their face (or, for an empty seat, a cushion), in a frame.
			int av = l.avatar();
			int acx = l.x(angle, -l.pull());
			int acy = l.y(angle, -l.pull());
			int ax = acx - av / 2;
			int ay = acy - av / 2;
			// The name plate lies across the picture's outer edge: over it at the top of the table, under it below.
			String name = seat.name();
			double direction = l.direction(angle);
			boolean above = Math.sin(direction) < -0.05;
			// In seats mode each plate also carries the cross that removes the seat.
			int cross = movesSeats() ? 9 : 0;
			int bannerW = Math.clamp(font.width(name) + 8 + cross, av - 4, Math.max(av - 4, Math.min(l.ring() - 4, av + 24)));
			int bannerX = acx - bannerW / 2;
			// An empty seat's plate says so under its name, small, as the app's says "Click to claim": a line taller.
			boolean empty = seat.empty();
			int bannerH = empty ? BANNER_TWO_H : BANNER_H;
			int bannerY = above ? ay - bannerH / 2 - 1 : ay + av - bannerH / 2 + 1;
			SeatSpot spot = new SeatSpot(cx, cy, size, iconSize(size, seatCharacter(seat)), bannerX, bannerY, bannerW, bannerH, ax,
				ay, av);
			spots.put(id, spot);
			drawAvatar(g, seat, ax, ay, av, alive, menu == null && spot.on(mx, my));

			if (id == marked) {
				Ui.sprite(g, "seat_rim", x - 4, y - 4, size + 8, size + 8, MARKED);
			}
			boolean hover = menu == null && spot.on(mx, my);
			// During the reveal a token lies face down until the Storyteller turns it over: its back, with the mod's mark
			// on it. (Under the Storyteller's mouse it shows what it is: a peek, as in the app.)
			boolean down = faceDown(seat) && !(peeks() && hover);
			if (down) {
				Ui.sprite(g, "seat", x, y, size, size, TOKEN_BACK);
				Ui.sprite(g, "seat_rim", x, y, size, size, hover ? 0xFFC8B890 : TOKEN_BACK_RIM);
				int mark = Math.max(8, size * 5 / 8);
				g.blit(RenderPipelines.GUI_TEXTURED, HUB, cx - mark / 2, cy - mark / 2, 0f, 0f, mark, mark, 1, 1, 1, 1, 0xFFD8B860);
			} else {
				Ui.sprite(g, "seat", x, y, size, size, alive || reveal ? WHITE : 0xFF8C8C8C);
				int ring = seatOutline(seat);
				if (selectedSeat != null && selectedSeat == id) {
					ring = WHITE;
				}
				if (ring == 0) {
					ring = seatColor(seat);
				}
				if (ring == 0 && hover) {
					ring = 0xFFC8B890;
				}
				if (ring != 0) {
					Ui.sprite(g, "seat_rim", x, y, size, size, ring);
				}
			}

			// The character's icon in the middle, a little low so the shroud doesn't hide it.
			Snapshot.Character character = down ? null : seatCharacter(seat);
			// Icons are 16x16 pixel art: drawn at a size where every one of their pixels is the same size on screen.
			// The character's name runs along the bottom of the token, as on the tokens of the game.
			String written = character == null ? null : character.name();
			boolean strip = nameStrip(character, size);
			int iconSize = iconSize(size, character);
			int iconY = strip ? y + (size - NAME_STRIP - iconSize) / 2 + 1 : cy - iconSize / 2 + size / 14;
			boolean drawn = character != null && Icons.draw(g, character, seatTeam(seat), cx - iconSize / 2, iconY, iconSize,
				alive || reveal ? WHITE : 0xFF9A9A9A);
			if (down) {
				// Face down: nothing of its face.
			} else if (!drawn && seat.empty()) {
				// Nobody sits here yet: a blank token (the picture says so).
			} else if (!drawn && (seatLabel(seat) == null || seatLabel(seat).isBlank())) {
				// Nothing known about this player: a faint question mark, as on a blank token.
				float scale = Math.max(1f, size / 20f);
				drawLines(g, List.of("?"), cx, (int) (cy - 4 * scale + size / 14), scale, 0x60402A14, false);
			} else if (!drawn) {
				String text = seatLabel(seat);
				List<String> lines = wrap(text, (int) ((size - 8) / 0.5f), 3);
				drawLines(g, lines, cx, cy - lines.size() * 2 - 1 + size / 14, 0.5f, Ui.INK, false);
			}
			if (strip) {
				g.fill(x + 2, y + size - NAME_STRIP - 1, x + size - 2, y + size - 2, 0xC0241A10);
				drawLines(g, List.of(fit(written, (int) ((size - 6) / 0.5f))), cx, y + size - NAME_STRIP + 1, 0.5f, alive ? Ui.TEXT : 0xFFB0A898, false);
			}
			Snapshot.Character second = down ? null : seatSecondCharacter(seat);
			if (second != null) {
				int small = Icons.crispSize(Math.max(8, (int) (size * 0.4)));
				Icons.draw(g, second, null, x + size - small, y + size - small - NAME_STRIP - 1, small, alive ? WHITE : 0xFF9A9A9A);
			}

			// The shroud: on the dead, and as a faint preview where the Storyteller would click to put it on. (Not during
			// the reveal: the tokens are laid bare, as in the app.) It hangs from the middle of the token's top, as big as
			// the icon, and the vote token on it half as big, so their pixels are the icon's.
			int shroud = spot.icon();
			if (reveal) {
				// Nothing over a token.
			} else if (!alive) {
				Ui.sprite(g, "shroud", cx - shroud / 2, y, shroud, shroud);
			} else if (!lookOnly && canShroud() && menu == null && dragging == null && spot.onTop(mx, my) && !pointedAt(seat)) {
				Ui.sprite(g, "shroud", cx - shroud / 2, y, shroud, shroud, 0x70FFFFFF);
			}
			// A vote token on the shroud, its centre piece: the dead player's ghost vote is spent. Where it is still theirs,
			// pointing there shows the Storyteller where a click puts it (faintly), as with the shroud.
			boolean votePreview = !lookOnly && seat.ghost() && menu == null && dragging == null && spot.onVoteToken(mx, my)
				&& voteTokenHint(seat) != null;
			if (!reveal && !alive && (!seat.ghost() || votePreview)) {
				Ui.sprite(g, "vote_token", cx - shroud / 4, y + shroud / 8, shroud / 2, shroud / 2, votePreview ? 0x70FFFFFF : WHITE);
			}

			Ui.sprite(g, "banner", bannerX, bannerY, bannerW, bannerH, alive ? WHITE : DEAD_PLATE);
			int textX = bannerX + 3;
			int nameRoom = bannerX + bannerW - 3 - textX - cross;
			float nameScale = !empty && font.width(name) <= nameRoom ? 1f : 0.75f;
			String shownName = fit(name, (int) (nameRoom / nameScale));
			// (Dim while they are away; but on a dead player's greyed plate no dimmer ink could be read.)
			int nameColour = empty ? 0xFF5A4630 : alive && !seat.connected() ? 0xFF7A6A5A : Ui.INK;
			// ...and their name in orange.
			nameColour = TalkingCues.nameColour(nameColour, TalkingCues.level(seat));
			g.pose().pushMatrix();
			g.pose().translate(textX + (nameRoom - font.width(shownName) * nameScale) / 2f, bannerY + (nameScale < 1 && !empty ? 3 : 2));
			g.pose().scale(nameScale, nameScale);
			g.text(font, shownName, 0, 0, nameColour, false);
			g.pose().popMatrix();
			if (empty) {
				drawLines(g, List.of(fit(emptySeatText(), (int) (nameRoom / 0.5f))), textX + nameRoom / 2, bannerY + 9, 0.5f, PLATE_HINT, false);
			}
			if (!reveal) {
				drawIndoors(g, seat, i, seats, ax, ay, av, direction);
			}

			if (character != null && size >= 24) {
				String characterId = character.id();
				nightNumber(g, x - 3, cy - 6, firstRank.get(characterId), Ui.GOLD_FILL);
				nightNumber(g, x + size - 6, cy - 6, otherRank.get(characterId), 0xFF7A3AC8);
			}
			if (pointedAt(seat)) {
				// A pointing hand: clicking this player nominates them.
				g.fill(cx - 7, cy - 7, cx + 8, cy + 8, 0xD0201810);
				g.outline(cx - 7, cy - 7, 15, 15, GOLD);
				g.centeredText(font, "☞", cx + 1, cy - 4, WHITE);
			}
			if (movesSeats()) {
				// The cross that takes the seat away.
				boolean over = Ui.inside(mx, my, bannerX + bannerW - 9, bannerY, 9, bannerH);
				g.fill(bannerX + bannerW - 9, bannerY + 1, bannerX + bannerW - 1, bannerY + bannerH - 1, over ? 0xFFB03020 : 0xFF5A2A20);
				drawLines(g, List.of("×"), bannerX + bannerW - 5, bannerY + (bannerH - 7) / 2, 1f, WHITE, false);
			}
			if (movingSeat != null && movingSeat == id) {
				g.outline(ax - 2, ay - 2, av + 4, av + 4, GOLD);
				g.outline(x - 2, y - 2, size + 4, size + 4, GOLD);
			}
			if (id == following) {
				badge(g, x + size - 9, y + size / 2 + 5, "◎", 0xFF2A7A8A);
			}
			if (id == marked) {
				badge(g, x - 3, y - 3, "⚖", MARKED);
			}
			if (id == nominee) {
				// The one on trial: a skull on their token.
				g.fill(x - 4, y + size - 14, x + 10, y + size, Ui.EDGE);
				g.fill(x - 3, y + size - 13, x + 9, y + size - 1, 0xFF8E1E1E);
				g.centeredText(font, "☠", x + 3, y + size - 11, WHITE);
			}
			// The clock's count: the number it reached with each voter, kept until the next nomination.
			int number = state.voteCounts().getOrDefault(id, 0);
			// (These are on the token's top right corner. On a table so small that the vote's box lies over that
			// corner, they are on the top left one, or, with the box over both, on the bottom right one: whose hand
			// is up is never under the box.)
			int vx = x + size - 10;
			int vy = y - 4;
			if (underVote(vx - 1, vy - 1, 15, 15)) {
				int leftY = id == marked ? y + 8 : y - 4;
				if (underVote(x - 4, leftY - 1, 15, 15)) {
					vy = y + size - 9;
				} else {
					vx = x - 3;
					vy = leftY;
				}
			}
			if (number > 0) {
				countBadge(g, vx + 2, vy, number);
			} else if (locked.contains(id)) {
				badge(g, vx + 3, vy + 2, "–", 0xFF505050);
			} else if (hands.contains(id)) {
				// A hand up: the hand of the hotbar item, on the corner of their token.
				g.fill(vx - 1, vy - 1, vx + 14, vy + 14, Ui.EDGE);
				g.fill(vx, vy, vx + 13, vy + 13, 0xFF3A2C10);
				g.blit(RenderPipelines.GUI_TEXTURED, HAND_UP, vx, vy, 0f, 0f, 13, 13, 1, 1, 1, 1, WHITE);
			}
			String traveller = seat.traveller();
			if (traveller != null && role() != Snapshot.Role.STORYTELLER) {
				drawLines(g, List.of(fit(traveller, (int) ((av + 20) / 0.75f))), acx, above ? bannerY - 8 : bannerY + bannerH + 1, 0.75f, 0xFFE0C080, true);
			}

			// Reminder tokens: their character's icon, on the inner side of the seat towards the middle of the
			// circle, like tokens laid in a grimoire. Custom tokens and notes go under the banner as text.
			List<Chip> chips = down ? List.of() : chipsFor(seat);
			int arcs = drawTokenRing(g, l, chips.stream().filter(Chip::hasIcon).toList(), angle, n);
			boolean addsTokens = !reveal && !lookOnly && canAddTokens(seat);
			if (addsTokens) {
				// As in the app: on the inner side of a player's token, just past their reminder tokens, a faint purple
				// token shows while the mouse is by that player. Clicking it adds a reminder token.
				int addSize = Icons.SIZE;
				int addInset = tokenInset(l, angle, addSize) + arcs * (addSize + 2);
				int px = l.x(angle, addInset) - addSize / 2;
				int py = l.y(angle, addInset) - addSize / 2;
				if (!underVote(px, py, addSize, addSize)) {
					addSpots.put(id, new int[] {px, py, addSize});
				}
				boolean onSpot = addSpots.containsKey(id) && Ui.inside(mx, my, px, py, addSize, addSize);
				boolean near = onSpot || spot.on(mx, my)
					|| placedChips.stream().anyMatch(p -> p.chip().seatId() == id && Ui.inside(mx, my, p.x(), p.y(), p.w(), p.h()));
				if (near && menu == null && dragging == null && addSpots.containsKey(id)) {
					g.fill(px, py, px + addSize, py + addSize, onSpot ? 0xFF7A4AC8 : 0xA05A3A98);
					g.outline(px, py, addSize, addSize, onSpot ? WHITE : 0xFF2A1A48);
					g.centeredText(font, "+", px + addSize / 2 + 1, py + addSize / 2 - 4, onSpot ? WHITE : 0xFFD8C8F0);
				}
			}
			// Custom tokens and notes (text): further in still, past the reminder tokens, going towards the middle.
			List<Chip> notes = chips.stream().filter(ch -> !ch.hasIcon()).toList();
			if (!notes.isEmpty()) {
				int noteInset = (int) (l.token() / 2.0 + 4) + arcs * (Icons.SIZE + 2) + (addsTokens ? Icons.SIZE + 2 : 0) + 4;
				int room = (int) Math.max(9, l.reach(angle) - noteInset - Math.max(30, l.radius() * 0.42));
				boolean downwards = Math.sin(direction) < 0.3;
				int ny = l.y(angle, noteInset) - (downwards ? 0 : 8);
				drawNotes(g, notes, l.x(angle, noteInset), ny, downwards ? 9 : -9, Math.max(40, av), Math.clamp(room / 9, 1, 4));
			}
		}
		if (reveal) {
			drawReveal(g, l);
		} else {
			drawVoteBox(g, l, state, vote);
		}
	}

	/** A small house: 'r' its roof, 'w' its wall, 'd' its door. */
	private static final String[] HOUSE = {
		"....r....",
		"...rrr...",
		"..rrrrr..",
		".rrrrrrr.",
		"rrrrrrrrr",
		".wwwwwww.",
		".wwdddww.",
		".wwdddww.",
		".wwdddww.",
	};
	/** A house with a window of 8 by 8 under its roof ('o': filled in by whoever draws it): for a face, or a letter. */
	private static final String[] HOUSE_WITH_WINDOW = {
		"....rrrr....",
		"..rrrrrrrr..",
		"rrrrrrrrrrrr",
		".wwwwwwwwww.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".wwwwwwwwww.",
	};
	private static final int HOUSE_EDGE = Ui.EDGE;
	private static final int HOUSE_DARK = 0xFF1C1826;
	/** At home: quiet. */
	private static final int HOME_ROOF = 0xFF9494BE;
	private static final int HOME_WALL = 0xFF64648C;
	/** In someone else's home, or a public place: that is what the Storyteller looks for. */
	private static final int AWAY_ROOF = GOLD;
	private static final int AWAY_WALL = 0xFF9A7420;

	/**
	 * The Storyteller's grimoire: where a player is, while that is somewhere private (a home at night, a public place
	 * by day), as a little house on the edge of their picture. At home it is a quiet one. In someone else's home it is
	 * a gold one with that player's face under its roof; in a public place, with the place's first letter.
	 */
	private void drawIndoors(GuiGraphicsExtractor g, Snapshot.Seat seat, int index, List<? extends Snapshot.Seat> seats, int ax, int ay, int av, double direction) {
		String inside = seat.inside();
		if (inside == null || !seat.isPrivate()) {
			return;
		}
		// On the picture's outer edge, half-way up: clear of the name plate (along its top or bottom) and of the token
		// (which lies over its inner side); never under the tabs down the screen's edges.
		int edge = Math.clamp(Math.cos(direction) > 0.2 ? ax + av : ax, circleLeft() + 7, circleRight() - 7);
		int middle = ay + av / 2;
		if (inside.equals("home:" + (index + 1))) {
			pixels(g, HOUSE, edge - 4, middle - 4, HOME_ROOF, HOME_WALL);
			return;
		}
		Snapshot.Seat host = homeSeat(inside, seats);
		boolean nobodys = inside.startsWith("home:") && (host == null || host.empty());
		if (av < 22 || nobodys) {
			// A picture too small to carry more, or the home of a seat nobody sits in: the gold house says "not at
			// home", the tooltip says where.
			pixels(g, HOUSE, edge - 4, middle - 4, AWAY_ROOF, AWAY_WALL);
			return;
		}
		int x = edge - 6;
		int y = middle - 6;
		pixels(g, HOUSE_WITH_WINDOW, x, y, AWAY_ROOF, AWAY_WALL);
		if (host == null || !drawFace(g, host, x + 2, y + 4, 8, WHITE)) {
			// In the window: a public place's first letter (or the host's, where they have no face to show).
			String name = host == null ? placeName(inside) : host.name();
			String letter = name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
			g.centeredText(font, letter, x + 6, y + 4, WHITE);
		}
	}

	/** Rows of pixels, one screen pixel each, with a dark edge round them: 'r' and 'w' in the two colours, 'd' and 'o' dark. */
	private static void pixels(GuiGraphicsExtractor g, String[] rows, int x, int y, int roof, int wall) {
		for (int pass = 0; pass < 2; pass++) {
			for (int row = 0; row < rows.length; row++) {
				String line = rows[row];
				for (int start = 0; start < line.length(); ) {
					char c = line.charAt(start);
					int end = start + 1;
					while (end < line.length() && line.charAt(end) == c) {
						end++;
					}
					if (c != '.' && pass == 0) {
						g.fill(x + start - 1, y + row - 1, x + end + 1, y + row + 2, HOUSE_EDGE);
					} else if (c != '.') {
						g.fill(x + start, y + row, x + end, y + row + 1, c == 'r' ? roof : c == 'w' ? wall : HOUSE_DARK);
					}
					start = end;
				}
			}
		}
	}

	/** The seat whose home this is ("home:3" is the third seat's), or null: a public place, or no such seat. */
	private static Snapshot.Seat homeSeat(String place, List<? extends Snapshot.Seat> seats) {
		if (!place.startsWith("home:")) {
			return null;
		}
		int number = Integer.parseInt(place.substring(5));
		return number >= 1 && number <= seats.size() ? seats.get(number - 1) : null;
	}

	/** A place as it is called: "seat 3's home", or a public place by the name the Storyteller gave it. */
	protected static String placeName(String key) {
		if (key.startsWith("home:")) {
			return "seat " + key.substring(5) + "'s home";
		}
		String wanted = key.substring(key.indexOf(':') + 1);
		return ClientState.state().places().stream().filter(name -> name.equalsIgnoreCase(wanted)).findFirst().orElse(wanted);
	}

	/**
	 * Where a player is, in a few words, while it is somewhere private: "At home", "Inside Kat's home", "Inside
	 * Graveyard". Null otherwise, and in every grimoire but the Storyteller's (nobody else is told).
	 */
	private static String whereabouts(Snapshot.Seat seat) {
		String inside = seat.inside();
		if (inside == null || !seat.isPrivate()) {
			return null;
		}
		List<? extends Snapshot.Seat> seats = ClientState.state().seats();
		if (inside.equals("home:" + (seats.indexOf(seat) + 1))) {
			return "At home";
		}
		Snapshot.Seat host = homeSeat(inside, seats);
		return host != null && !host.empty() ? "Inside " + host.name() + "'s home" : "Inside " + placeName(inside);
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
	private void drawAvatar(GuiGraphicsExtractor g, Snapshot.Seat seat, int x, int y, int size, boolean alive, boolean hover) {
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
		int tint = !alive ? (away ? 0xFF424242 : 0xFF6E6E6E) : away ? 0xFF9A9A9A : WHITE;
		if (!drawFace(g, seat, fx, fy, face, tint)) {
			g.fill(fx, fy, fx + face, fy + face, 0xFF3A3040);
			drawLines(g, List.of("?"), x + size / 2, y + size / 2 - 4, 1f, 0xFF8A7AA0, false);
		}
		// Whoever is talking: the app's orange ring round their picture.
		TalkingCues.ring(g, x, y, size, TalkingCues.level(seat));
	}

	/** The player's face from their skin, if the seat has a real Minecraft player; false if there's none. */
	private boolean drawFace(GuiGraphicsExtractor g, Snapshot.Seat seat, int x, int y, int size, int tint) {
		UUID uuid = ClientState.uuid(seat.uuid());
		if (uuid == null) {
			return false;
		}
		drawFace(g, uuid, x, y, size, tint);
		return true;
	}

	private void drawFace(GuiGraphicsExtractor g, UUID uuid, int x, int y, int size, int tint) {
		PlayerSkin skin = null;
		if (minecraft.getConnection() != null) {
			PlayerInfo info = minecraft.getConnection().getPlayerInfo(uuid);
			if (info != null) {
				skin = info.getSkin();
			}
		}
		PlayerFaceExtractor.extractRenderState(g, skin != null ? skin : DefaultPlayerSkin.get(uuid), x, y, size, tint);
	}

	// ------------------------------------------------------------ the table, the top bar, the corner

	/** The block each edition's table is laid with; any other script gets the first. */
	private static final String[][] TABLES = {{"", "dark_prismarine"}, {"trouble brewing", "red_nether_bricks"},
		{"bad moon rising", "honeycomb_block"}, {"sects", "purpur_block"}};

	/** The block a grimoire's table is laid with: the one the Storyteller chose, else the script's own. */
	static String tableBlock(String chosen, String script) {
		if (chosen != null && chosen.matches("[a-z_]+")) {
			return chosen;
		}
		String name = script == null ? "" : script.toLowerCase(Locale.ROOT);
		String block = TABLES[0][1];
		for (String[] table : TABLES) {
			if (!table[0].isEmpty() && name.contains(table[0])) {
				block = table[1];
			}
		}
		return block;
	}

	/** The table under the tokens: a block of the game, darkened, a different one for each edition. */
	private void drawBackground(GuiGraphicsExtractor g) {
		Snapshot state = ClientState.state();
		// (Someone looking on from outside a game is told its script with the game, not with their own state.)
		String block = tableBlock(state.table(), state.game() != null ? state.game().script() : state.script());
		Identifier texture = Identifier.withDefaultNamespace("textures/block/" + block + ".png");
		int tile = 32;
		for (int y = 0; y < height; y += tile) {
			for (int x = 0; x < width; x += tile) {
				g.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0f, 0f, tile, tile, 1, 1, 1, 1, 0xFF6A6A6A);
			}
		}
		// Darker towards the bottom, so the tokens stand out and the buttons sit in shadow.
		g.fillGradient(0, 0, width, height, 0x30000000, 0x80000000);
		if (revealing()) {
			// The reveal's own dusk over the table, as the app's has.
			g.fillGradient(0, 0, width, height, 0x700A1030, 0x90060818);
		}
	}

	/** The picture of whose grimoire this is, in the top left corner (the tabs down the left edge begin under it). */
	static final int SELF = 28;

	/**
	 * The corners along the top, as in the app: in the left one the Storyteller (their picture, in an orange ring while
	 * they talk, and a plate with their name); in the right one the cog, and beside it the latest thing said to whoever's
	 * grimoire this is.
	 */
	private void drawTopBar(GuiGraphicsExtractor g, int mx, int my) {
		int x = 3;
		int y = 2;
		g.fill(x, y, x + SELF, y + SELF, 0xC0140E18);
		g.outline(x - 1, y - 1, SELF + 2, SELF + 2, 0xC0000000);
		g.outline(x, y, SELF, SELF, 0xFF8A62C0);
		UUID corner = cornerPlayer();
		if (corner != null) {
			drawFace(g, corner, x + 2, y + 2, SELF - 4, WHITE);
			TalkingCues.ring(g, x, y, SELF, TalkingCues.level(corner));
		}
		String who = cornerName();
		String title = selfTitle();
		int plateW = Math.clamp((int) Math.max(font.width(who) * 0.75f, font.width(title) * 0.5f) + 8, SELF + 8, 84);
		int px = Math.max(1, x + SELF / 2 - plateW / 2);
		int py = y + SELF - 3;
		Ui.sprite(g, "banner", px, py, plateW, title.isEmpty() ? BANNER_H : BANNER_TWO_H);
		drawLines(g, List.of(fit(who, (int) ((plateW - 6) / 0.75f))), px + plateW / 2, py + (title.isEmpty() ? 1 : 2), 0.75f, Ui.INK, false);
		if (!title.isEmpty()) {
			drawLines(g, List.of(fit(title, (int) ((plateW - 6) / 0.5f))), px + plateW / 2, py + 9, 0.5f, 0xFF8E1E1E, false);
		}
		boolean cog = !cog().isEmpty();
		int end = circleRight() - (cog ? GEAR_SIZE + 6 : 2);
		int start = Math.max(px + plateW + 8, (int) (width * 0.62));
		List<ClientState.LogLine> lines = ClientState.log();
		if (!lines.isEmpty() && end - start > 40) {
			ClientState.LogLine last = lines.getLast();
			String text = fit(last.text(), (int) ((end - start) / 0.75f));
			int w = (int) Math.ceil(font.width(text) * 0.75f);
			g.fill(end - w - 3, 1, end + 1, 11, 0xA0000000);
			g.pose().pushMatrix();
			g.pose().translate(end - w - 1, 3);
			g.pose().scale(0.75f, 0.75f);
			g.text(font, text, 0, 0, logColour(last.kind()), false);
			g.pose().popMatrix();
		}
		if (cog) {
			drawGear(g, overGear(mx, my));
		}
	}

	/** In the bottom right corner of the table: the phase, how many are alive, and how many votes there are. */
	private void drawStatus(GuiGraphicsExtractor g) {
		List<? extends Snapshot.Seat> seats = ClientState.state().seats();
		if (seats.isEmpty()) {
			return;
		}
		// Players only, as in the app: an empty seat is nobody alive and nobody's vote.
		List<? extends Snapshot.Seat> players = seats.stream().filter(s -> !s.empty()).toList();
		int alive = (int) players.stream().filter(s -> s.alive()).count();
		int votes = alive + (int) players.stream().filter(s -> !s.alive() && s.ghost()).count();
		List<String> lines = List.of(centerText(), alive + " / " + players.size() + " alive", votes + " vote" + (votes == 1 ? "" : "s"));
		int right = circleRight() - 4;
		int y = height - (quick.isEmpty() ? 4 : QUICK_H + 8) - lines.size() * 8;
		for (String line : lines) {
			g.pose().pushMatrix();
			g.pose().translate(right - font.width(line) * 0.75f, y);
			g.pose().scale(0.75f, 0.75f);
			g.text(font, line, 0, 0, 0xFFD8CCB0, true);
			g.pose().popMatrix();
			y += 8;
		}
	}

	/** Custom tokens and notes: short text chips inside a seat's tokens, going towards the middle ({@code step} up or down). */
	private void drawNotes(GuiGraphicsExtractor g, List<Chip> notes, int cx, int top, int step, int chipW, int fits) {
		int y = top;
		for (int c = 0; c < notes.size(); c++) {
			Chip chip = notes.get(c);
			int x = cx - chipW / 2;
			if (c == fits - 1 && notes.size() > fits) {
				moreMarks.add(new Area(x, y, chipW, 8));
				g.fill(x, y, x + chipW, y + 8, 0xC0303030);
				drawLines(g, List.of("+" + (notes.size() - c) + " more"), cx, y + 1, 0.75f, GREY, true);
				break;
			}
			if (underVote(x, y, chipW, 8)) {
				y += step;
				continue;
			}
			placedChips.add(new Placed(chip, x, y, chipW, 8));
			if (dragging == null || dragging.chip() != chip) {
				g.fill(x, y, x + chipW, y + 8, chip.color());
				String shownLabel = (chip.isToken() && chip.isPublic() && chip.kind().equals("token") ? "★ " : "") + chip.label();
				drawLines(g, List.of(fit(shownLabel, (int) ((chipW - 4) / 0.75f))), cx, y + 1, 0.75f, WHITE, true);
			}
			y += step;
		}
	}

	/**
	 * A seat's tokens in arcs between the seat and the middle of the circle: the first arc just
	 * inside the seat, then further in. What doesn't fit shows as "+n".
	 */
	private int drawTokenRing(GuiGraphicsExtractor g, Layout l, List<Chip> tokens, double angle, int seats) {
		if (tokens.isEmpty()) {
			return 0;
		}
		int arcs = 0;
		int size = Icons.SIZE;
		int step = size + 2;
		// How far in from the seat each arc of tokens is.
		int inset = tokenInset(l, angle, size);
		// Keep clear of the text in the middle (the phase, the timer, the vote count).
		int innermost = Math.max(30, (int) (l.radius() * 0.42));
		int placed = 0;
		for (int arc = 0; arc < 3 && placed < tokens.size() && fromCentre(l, angle, inset) >= innermost; arc++, inset += step) {
			double ring = Math.max(step, l.reach(angle) - inset);
			int perArc = Math.max(1, (int) ((2 * Math.PI * ring / seats - 2) / step));
			int left = tokens.size() - placed;
			boolean last = arc == 2 || fromCentre(l, angle, inset + step) < innermost;
			int here = Math.min(perArc, left);
			boolean overflow = last && left > perArc;
			arcs++;
			for (int k = 0; k < here; k++) {
				double a = angle + (k - (here - 1) / 2.0) * step / ring;
				int x = l.x(a, inset) - size / 2;
				int y = l.y(a, inset) - size / 2;
				boolean hidden = underVote(x - 1, y - 1, size + 2, size + 2);
				if (overflow && k == here - 1) {
					if (!hidden) {
						g.fill(x, y, x + size, y + size, 0xC0303030);
						drawLines(g, List.of("+" + (tokens.size() - placed)), x + size / 2, y + size / 2 - 3, 0.75f, WHITE, true);
					}
					placed = tokens.size();
					break;
				}
				Chip chip = tokens.get(placed++);
				if (hidden) {
					continue;
				}
				placedChips.add(new Placed(chip, x, y, size, size));
				if (dragging == null || dragging.chip() != chip) {
					drawTokenChip(g, chip, x, y, size);
				}
			}
		}
		return arcs;
	}

	/**
	 * How far in from a seat its first reminder tokens are: just clear of the seat's own token. That token is square,
	 * so on the way to the middle from a seat at a slant its corner reaches further than its sides do.
	 */
	private static int tokenInset(Layout l, double angle, int size) {
		double along = Math.max(Math.abs(Math.cos(angle)), Math.abs(Math.sin(angle)));
		return (int) Math.ceil((l.token() / 2.0 + size / 2.0 + 4) / along);
	}

	/**
	 * How far from the middle of the table the point {@code inset} in from the seat at {@code angle} is; nothing, once
	 * that is past the middle.
	 */
	private static double fromCentre(Layout l, double angle, int inset) {
		if (inset >= l.radius()) {
			return 0;
		}
		return Math.hypot(Math.cos(angle) * (l.rx() - inset), Math.sin(angle) * (l.ry() - inset));
	}

	/**
	 * Whether the box of the vote that is on lies over this place. The reminders under it are put away until the vote
	 * is over: neither drawn in pieces round its buttons, nor picked up by a click meant for the box.
	 */
	private boolean underVote(int x, int y, int w, int h) {
		return voteBox != null && x < voteBox.x() + voteBox.w() && x + w > voteBox.x()
			&& y < voteBox.y() + voteBox.h() && y + h > voteBox.y();
	}

	/**
	 * How far to each side of the middle a line of words may reach in the rows from {@code top} to {@code bottom}:
	 * up to the nearest token lying in them, a seat's or a reminder. (Less than nothing where one lies across the
	 * middle itself: in a small window the top seat's token reaches down to the words.)
	 */
	private int clearOfTokens(Layout l, int top, int bottom) {
		int clear = clearOfSeats(l, seatsShown, top, bottom);
		for (Area a : tokensBefore) {
			clear = Math.min(clear, clearOf(l, top, bottom, a.x(), a.y(), a.w(), a.h()));
		}
		return clear;
	}

	/** The same for the seats' tokens alone, on a table of {@code seats}: what its size decides, before anything is on it. */
	private static int clearOfSeats(Layout l, int seats, int top, int bottom) {
		int clear = 10000;
		int half = l.token() / 2;
		for (int i = 0; i < seats; i++) {
			double angle = angle(i, seats);
			clear = Math.min(clear, clearOf(l, top, bottom, l.x(angle, 0) - half, l.y(angle, 0) - half, l.token(), l.token()));
		}
		return clear;
	}

	/** How far from the middle one token leaves a line of words in those rows; no limit where it isn't in them. */
	private static int clearOf(Layout l, int top, int bottom, int x, int y, int w, int h) {
		if (y - 1 >= bottom || y + h + 1 <= top) {
			return 10000;
		}
		int gap = x - 1 >= l.cx() ? x - 1 - l.cx() : x + w + 1 <= l.cx() ? l.cx() - x - w - 1 : 0;
		return gap - 1;
	}

	/** Whether a line of words is clear of every token in its rows in one of these ways, at full size or smaller. */
	private boolean clearFor(Layout l, int y, String... ways) {
		int clear = clearOfTokens(l, y, y + 8);
		for (String way : ways) {
			if (font.width(way) * 0.75f / 2 + 1 <= clear) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A line of the words in the middle, in the first way that is clear of the tokens in its rows: each of
	 * {@code ways} in turn (the whole words first, then shorter ones), at full size and then smaller. With no way
	 * clear, the last of them, small.
	 */
	private void centreLine(GuiGraphicsExtractor g, Layout l, int y, int color, boolean halo, String... ways) {
		int clear = clearOfTokens(l, y, y + 8);
		for (String way : ways) {
			if (font.width(way) / 2 + 1 <= clear) {
				middleText(g, way, l.cx(), y, 1f, color, halo);
				return;
			}
			if (font.width(way) * 0.75f / 2 + 1 <= clear) {
				middleText(g, way, l.cx(), y + 1, 0.75f, color, halo);
				return;
			}
		}
		middleText(g, ways[ways.length - 1], l.cx(), y + 1, 0.75f, color, halo);
	}

	/** The eight ways round a letter: a dark copy of the words a pixel off each way is the halo they are read by. */
	private static final int[][] HALO = {{-1, -1}, {0, -1}, {1, -1}, {-1, 0}, {1, 0}, {-1, 1}, {0, 1}, {1, 1}};

	/**
	 * Words in the middle of the table. While a vote is on, the clock's hands cross them: then they have a dark halo
	 * (as the app's vote words have, and the game's glowing sign text) to be read over the hands.
	 */
	private void middleText(GuiGraphicsExtractor g, String text, int cx, int y, float scale, int color, boolean halo) {
		if (halo) {
			for (int[] d : HALO) {
				drawLines(g, List.of(text), cx + d[0], y + d[1], scale, Ui.EDGE, false);
			}
		}
		drawLines(g, List.of(text), cx, y, scale, color, !halo);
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
		return circleRight() - GEAR_SIZE - 3;
	}

	private int gearY() {
		return 0;
	}

	/** The cog's menu for this grimoire; empty if it has none. It opens on the page it was last left on this phase. */
	private CtMenu cog() {
		CtMenu m = new CtMenu("Game");
		if (!Gestures.lookOnly(ClientState.state())) {
			cogMenu(m);
		}
		Phase phase = ClientState.state().phase();
		if (phase != cogPhase) {
			cogPhase = phase;
			cogPage = -1;
		}
		return m.show(cogPage >= 0 ? cogPage : cogDefaultPage());
	}

	/** The cog's menu as it was last opened (so a click on one of its tabs is remembered), and the page it was left on. */
	private CtMenu cogMenuOpen;
	private static int cogPage = -1;
	private static Phase cogPhase;

	/** The page of the cog's menu it opens on when none was chosen this phase. */
	protected int cogDefaultPage() {
		return 0;
	}

	private void openCog() {
		cogMenuOpen = cog();
		openMenu(cogMenuOpen);
	}

	private boolean overGear(double mx, double my) {
		return mx >= gearX() && mx < gearX() + GEAR_SIZE && my >= gearY() && my < gearY() + GEAR_SIZE && !cog().isEmpty();
	}

	/** The cog in the top right corner: the game's menu. */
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

	/** The phase in the middle, plus the vote count or the countdown: with a {@code halo} while a vote is on (see middleText). */
	private void drawCentre(GuiGraphicsExtractor g, Layout l, Snapshot state, boolean halo) {
		int y = l.cy() - PHASE_ABOVE;
		// (Each line gives way to a token lying in its rows: it is smaller there, or says less.)
		String timer = dayTimerText();
		int left = ClientState.daySecondsLeft();
		int timerColor = left == 0 ? RED : left >= 0 && left <= 10 ? GOLD : 0xFFE0E0E0;
		// The day's timer has the line over the phase, where that is clear. Where it isn't (a small window: the top
		// seat's token reaches down to it), one line says both.
		boolean timerLine = timer != null && clearFor(l, y - 11, timer, shortTimerText());
		if (timer != null && !timerLine) {
			centreLine(g, l, y, left >= 0 && left <= 10 ? timerColor : 0xFFD8CCB0, halo, centerText() + "  " + shortTimerText());
		} else {
			centreLine(g, l, y, 0xFFD8CCB0, halo, centerText());
		}
		String script = state.script();
		if (script != null) {
			// The script's name, where the edition's logo is on the table of the game: only where all of it is clear.
			String name = fit(script, (int) (l.radius() * 1.6 / 0.75f));
			int top = y - (timerLine ? 20 : 9);
			if (font.width(name) * 0.75f / 2 + 1 <= clearOfTokens(l, top, top + 7)) {
				middleText(g, name, l.cx(), top, 0.75f, 0xFFC8A860, halo);
			}
		}
		if (timerLine) {
			centreLine(g, l, y - 11, timerColor, halo, timer, shortTimerText());
		}
		int marked = Objects.requireNonNullElse(state.aboutToDie(), -1);
		if (marked >= 0) {
			// (As wide as the table is between the tokens at its sides: a long name isn't cut short.)
			int room = Math.max((int) (l.radius() * 1.5), 2 * (int) (l.rx() * 0.85 - l.token() / 2.0) - 6);
			room = Math.max(24, Math.min(room, 2 * clearOfTokens(l, y + 11, y + 18)));
			String whole = "⚖ " + seatName(marked) + " is marked for execution";
			String shorter = "⚖ " + seatName(marked) + " is marked";
			String shown = font.width(whole) * 0.75f <= room || font.width(shorter) * 0.75f > room ? whole : shorter;
			middleText(g, fit(shown, (int) (room / 0.75f)), l.cx(), y + 11, 0.75f, MARKED, halo);
		}
	}

	/**
	 * The vote, in a box under the hub as in the app: the majority, who nominated whom and the hands so far, and
	 * under them the buttons of whoever's grimoire this is (see centreBoxAt). Drawn after the seats: on a table too
	 * small to leave it room, it is the tokens that are covered, not what the vote says.
	 */
	private void drawVoteBox(GuiGraphicsExtractor g, Layout l, Snapshot state, Snapshot.Vote vote) {
		if (voteBox == null) {
			return;
		}
		CentreBox box = voteBox;
		int top = box.y();
		g.fill(box.x(), top, box.x() + box.w(), top + box.h(), 0xD0100C0A);
		g.outline(box.x(), top, box.w(), box.h(), 0xFF6A5030);
		Snapshot.Clock clock = vote.clock();
		int countdown = clock == null ? 0 : clock.countdown();
		if (countdown > 0) {
			g.pose().pushMatrix();
			g.pose().translate(l.cx(), top + 13);
			g.pose().scale(2.5f, 2.5f);
			g.centeredText(font, String.valueOf(countdown), 0, -4, GOLD);
			g.pose().popMatrix();
			return;
		}
		VoteLines lines = voteLines(state, vote);
		float scale = font.width(lines.majority()) <= box.w() - 6 ? 1f : 0.75f;
		drawLines(g, List.of(lines.majority()), l.cx(), top + 4, scale, GOLD, true);
		// Who nominated whom, and the count so far.
		drawLines(g, List.of(nominationLine(lines, (int) ((box.w() - 6) / 0.75f))), l.cx(), top + 15, 0.75f, WHITE, true);
	}

	/** How far under the middle of the table the vote's box begins. */
	private static final int VOTE_BOX = 9;

	/** How wide a button in the middle of the table is. */
	private static int centreButtonWidth(Layout l) {
		return Math.clamp((int) (l.radius() * 0.6), 42, 96);
	}

	/**
	 * The clock in the middle, like the one in the world: while someone is nominated, the short hand
	 * points at the nominator and the long hand at the nominee. While the votes are counted, the long
	 * hand moves from player to player and stops at each, in step with the server.
	 */
	private void drawClockHands(GuiGraphicsExtractor g, Layout l, Snapshot.Vote vote, List<? extends Snapshot.Seat> seats) {
		if (vote != null) {
			int nominator = indexOf(seats, vote.nominator());
			if (nominator >= 0) {
				double a = angle(nominator, seats.size());
				// The nominator's hand: grey, and nearly as long as the gold one that points at the nominee.
				hand(g, l, l.direction(a), Math.max(8, (int) ((l.reach(a) - l.token() / 2.0 - 6) * 0.9)), SHORT_HAND);
			}
			Double minute = minuteAngle(vote, seats);
			if (minute != null) {
				hand(g, l, l.direction(minute), Math.max(10, (int) (l.reach(minute) - l.token() / 2.0 - 6)), LONG_HAND);
			}
		}
		if (vote == null && !centreButtons.isEmpty()) {
			// (The seats' buttons, in setup, lie over the middle: the hub would show between them.)
			return;
		}
		// The hub: the small gear the hands turn on.
		int hub = Math.clamp(l.radius() / 7, 11, 17);
		g.blit(RenderPipelines.GUI_TEXTURED, HUB, l.cx() - hub / 2, l.cy() - hub / 2, 0f, 0f, hub, hub, 1, 1, 1, 1, WHITE);
	}

	/** The clock's pictures: the same slender hands and gear as the clock in the world. */
	private static final Identifier LONG_HAND = Identifier.fromNamespaceAndPath("clocktower", "textures/item/clock_hand_long.png");
	private static final Identifier SHORT_HAND = Identifier.fromNamespaceAndPath("clocktower", "textures/item/clock_hand_short.png");
	private static final Identifier HUB = Identifier.fromNamespaceAndPath("clocktower", "textures/item/clock_hub.png");
	private static final Identifier HAND_UP = Identifier.fromNamespaceAndPath("clocktower", "textures/item/ui_hand.png");

	/** Where the long hand points: at the nominee, or on its way round while the votes are counted. */
	private Double minuteAngle(Snapshot.Vote vote, List<? extends Snapshot.Seat> seats) {
		Snapshot.Clock clock = vote.clock();
		if (clock == null) {
			int nominee = indexOf(seats, vote.nominee());
			return nominee < 0 ? null : angle(nominee, seats.size());
		}
		int from = indexOf(seats, clock.from());
		int to = indexOf(seats, clock.to());
		if (from < 0 || to < 0) {
			return null;
		}
		double a1 = angle(from, seats.size());
		double a2 = angle(to, seats.size());
		if (clock.countdown() > 0 || from == to) {
			return a2;
		}
		if (a2 <= a1) {
			a2 += 2 * Math.PI;
		}
		// The hand moves over "move" ticks, then stays on the player until the next step.
		double ms = Math.max(1, clock.move() * 50.0);
		double progress = Math.min(1.0, (System.currentTimeMillis() - ClientState.clockChangedAt()) / ms);
		return a1 + (a2 - a1) * progress;
	}

	/** A hand of the clock: its picture, from the hub out to {@code length}, turned to point along {@code angle}. */
	private static void hand(GuiGraphicsExtractor g, Layout l, double angle, int length, Identifier picture) {
		g.pose().pushMatrix();
		g.pose().translate(l.cx(), l.cy());
		g.pose().rotate((float) angle);
		// The picture is square, with the hand along its middle row.
		g.blit(RenderPipelines.GUI_TEXTURED, picture, 0, -length / 2, 0f, 0f, length, length, 1, 1, 1, 1, WHITE);
		g.pose().popMatrix();
	}

	/**
	 * Each character in play's place in a night's order: 1 for the first of them to wake, and so on. Characters that
	 * don't wake that night aren't in it.
	 */
	private static Map<String, Integer> nightRanks(List<Snapshot.NightOrderEntry> night, List<? extends Snapshot.Seat> seats) {
		Set<String> inPlay = new HashSet<>();
		for (Snapshot.Seat seat : seats) {
			Snapshot.Character character = seat.character();
			if (character != null) {
				inPlay.add(character.id());
			}
		}
		Map<String, Integer> ranks = new LinkedHashMap<>();
		for (Snapshot.NightOrderEntry entry : night) {
			String id = entry.id();
			if (entry.kind() == NightStep.Kind.CHARACTER && inPlay.contains(id)) {
				ranks.put(id, ranks.size() + 1);
			}
		}
		return ranks;
	}

	/** A small round number on the edge of a token: its place in a night's order. Nothing for null. */
	private void nightNumber(GuiGraphicsExtractor g, int x, int y, Integer number, int colour) {
		if (number == null) {
			return;
		}
		g.fill(x + 1, y, x + 8, y + 9, Ui.EDGE);
		g.fill(x, y + 1, x + 9, y + 8, Ui.EDGE);
		g.fill(x + 1, y + 1, x + 8, y + 8, colour);
		drawLines(g, List.of(String.valueOf(number)), x + 5, y + 2, 0.75f, WHITE, false);
	}

	/** A green badge with the count the clock reached with this voter. */
	private void countBadge(GuiGraphicsExtractor g, int x, int y, int number) {
		String text = String.valueOf(number);
		int w = Math.max(11, font.width(text) + 4);
		g.fill(x, y, x + w, y + 11, 0xFF2E8E3E);
		g.outline(x, y, w, 11, 0xFF0E2E12);
		g.centeredText(font, text, x + w / 2 + 1, y + 2, WHITE);
	}

	private static int indexOf(List<? extends Snapshot.Seat> seats, int seatId) {
		for (int i = 0; i < seats.size(); i++) {
			if (seats.get(i).id() == seatId) {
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
		for (Snapshot.Character c : ClientState.state().characters()) {
			if (id.equals(c.id())) {
				return c.name();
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
		Snapshot.Seat seat = seatById(id);
		if (seat == null) {
			return;
		}
		List<String> lines = new ArrayList<>();
		lines.add(seat.name() + (seat.connected() ? "" : " (offline)"));
		// A token that lies face down says nothing of itself (but to whoever may peek).
		boolean down = faceDown(seat) && !peeks();
		String label = down ? null : seatLabel(seat);
		if (label != null && !label.isEmpty()) {
			lines.add(label);
		}
		if (down) {
			lines.addAll(seatHints(seat, false));
			drawTooltip(g, lines, mx, my, null, null);
			return;
		}
		if (!seat.alive()) {
			lines.add(seat.ghost() ? "Dead, has a ghost vote" : "Dead, ghost vote used");
		}
		if (Objects.equals(ClientState.state().aboutToDie(), id)) {
			lines.add("Marked for execution");
		}
		String where = whereabouts(seat);
		if (where != null) {
			lines.add(where);
		}
		if (!Gestures.lookOnly(ClientState.state())) {
			SeatSpot spot = spots.get(id);
			String onVoteToken = !seat.alive() && spot.onVoteToken(mx, my) ? voteTokenHint(seat) : null;
			lines.addAll(onVoteToken == null ? seatHints(seat, spot.onTop(mx, my)) : List.of(onVoteToken));
		}
		drawTooltip(g, lines, mx, my, seatCharacter(seat), seatTeam(seat));
	}

	/** Grey lines at the end of a seat's tooltip saying what the mouse buttons do. */
	protected List<String> seatHints(Snapshot.Seat seat, boolean onTop) {
		return List.of();
	}

	/** "Discussion 4:31", "Nominations 1:05", "Nominations: time's up", or null outside the day. */
	protected static String dayTimerText() {
		Snapshot.DayTimer day = ClientState.state().dayTimer();
		if (day == null) {
			return null;
		}
		String part = day.part() == Snapshot.DayTimer.Part.DISCUSSION ? "Discussion" : "Nominations";
		int left = ClientState.daySecondsLeft();
		if (left < 0) {
			return part;
		}
		return left == 0 ? part + ": time's up" : part + " " + left / 60 + ":" + String.format(Locale.ROOT, "%02d", left % 60);
	}

	/** With its first letter a capital: "good" as "Good". */
	protected static String capital(String s) {
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	/** A type of character as a word: "Townsfolk", "Demon"; "" for none. */
	protected static String typeName(CharacterType type) {
		return type == null ? "" : capital(type.name().toLowerCase(Locale.ROOT));
	}

	/** "1 hand up", "3 hands up". */
	protected static String handsUp(int hands) {
		return hands + (hands == 1 ? " hand up" : " hands up");
	}

	/** The day's timer in as few words as say it: the time left alone, for where a reminder token is in the way. */
	protected static String shortTimerText() {
		String whole = dayTimerText();
		int left = ClientState.daySecondsLeft();
		if (whole == null || left < 0) {
			return whole;
		}
		return left == 0 ? "Time's up" : left / 60 + ":" + String.format(Locale.ROOT, "%02d", left % 60);
	}

	/** A tooltip box; with a character, its large icon is drawn to the left of the text. */
	private void drawTooltip(GuiGraphicsExtractor g, List<String> lines, int mx, int my, Snapshot.Character character, Team team) {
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
		Snapshot s = ClientState.state();
		return switch (s.phase()) {
			case SETUP -> "Setting up";
			case FIRST_NIGHT, NIGHT -> "Night " + s.night();
			case DAY -> "Day " + s.day();
			case ENDED -> "Grimoire reveal";
			case null -> "";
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

	static int logColour(String kind) {
		return switch (kind) {
			case "error" -> RED;
			case "warning" -> GOLD;
			case "private", "card" -> PRIVATE;
			case "public" -> 0xFFFFFF90;
			default -> 0xFFC8C8C8;
		};
	}

	// ------------------------------------------------------------- input

	/** Opens a right-click menu at the mouse. */
	protected void openMenu(CtMenu newMenu) {
		menu = newMenu.isEmpty() ? null : newMenu.openAt((int) mouseX, (int) mouseY, width, height);
		menuLetsClicksThrough = false;
	}

	/**
	 * Opens a menu in the middle of the table (the menu of a player who was clicked). A click beside it isn't
	 * swallowed: it closes the menu and lands on what was clicked, so another player can be clicked straight away.
	 */
	protected void openMenuInTheMiddle(CtMenu newMenu) {
		if (newMenu.isEmpty()) {
			menu = null;
			return;
		}
		Layout l = layout(ClientState.state().seats().size());
		newMenu.openAt(0, 0, width, height);
		int w = newMenu.width();
		int h = newMenu.height();
		// In the middle if it covers nobody there; otherwise a little higher or lower, or in a corner of the table:
		// the first place where it lies over no player's token or name. (A click on a player goes to the player
		// even so: see mouseClicked.)
		int left = circleLeft() + 2;
		int right = circleRight() - w - 2;
		int bottom = height - h - (quick.isEmpty() ? 4 : QUICK_H + 8);
		int[][] places = {{l.cx() - w / 2, l.cy() - h / 2}, {l.cx() - w / 2, l.cy() + 8}, {l.cx() - w / 2, l.cy() - h - 8},
			{left, TOP_BAR + 2}, {right, TOP_BAR + 2}, {left, bottom}, {right, bottom}};
		int[] best = places[0];
		int fewest = Integer.MAX_VALUE;
		for (int[] place : places) {
			int covered = 0;
			for (SeatSpot spot : spots.values()) {
				int half = spot.size() / 2;
				if (place[0] < spot.cx() + half && place[0] + w > spot.cx() - half && place[1] < spot.cy() + half && place[1] + h > spot.cy() - half
					|| place[0] < spot.bannerX() + spot.bannerW() && place[0] + w > spot.bannerX() && place[1] < spot.bannerY() + spot.bannerH()
					&& place[1] + h > spot.bannerY()
					|| place[0] < spot.ax() + spot.avatar() && place[0] + w > spot.ax() && place[1] < spot.ay() + spot.avatar() && place[1] + h > spot.ay()) {
					covered++;
				}
			}
			if (covered < fewest) {
				fewest = covered;
				best = place;
			}
		}
		menu = newMenu.openAt(best[0], best[1], width, height);
		menuLetsClicksThrough = true;
	}

	private boolean menuLetsClicksThrough;

	/** True if this grimoire can put reminder tokens by this seat (the Storyteller's tokens, a player's own notes). */
	protected boolean canAddTokens(Snapshot.Seat seat) {
		return false;
	}

	/** The faint token on the inner side of a seat was clicked: choose a reminder token to put there. */
	protected void addTokenClicked(Snapshot.Seat seat) {
	}

	/** Where the "add a reminder token" spot of each seat was drawn this frame: x, y, size. */
	private final Map<Integer, int[]> addSpots = new LinkedHashMap<>();

	/** True for a seat that should carry a pointing hand (it can be clicked to be nominated). */
	protected boolean pointedAt(Snapshot.Seat seat) {
		return false;
	}

	/** For the screenshots: the cog's menu, opened under the cog. */
	void openCogMenu() {
		mouseX = gearX();
		mouseY = gearY() + GEAR_SIZE;
		openCog();
	}

	/** For the screenshots: opens a seat's menu as if it had been right-clicked. */
	void openSeatMenu(int seatId) {
		Snapshot.Seat seat = seatById(seatId);
		if (seat != null) {
			CtMenu m = new CtMenu(seat.name());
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
			boolean through = menuLetsClicksThrough;
			menu = null;
			menuLetsClicksThrough = false;
			// The menu of a clicked player lets a click on another player through, even where it lies over them: so
			// someone can always be nominated.
			boolean onAPlayer = through && seatAt(x, y) != null && !edge.overPanel(x, y);
			if (open.contains(x, y) && !onAPlayer) {
				if (open.click(x, y)) {
					// A tab of the menu: it stays open on that page.
					menu = open;
					menuLetsClicksThrough = through;
					cogPage = open == cogMenuOpen ? open.shownPage() : cogPage;
					return true;
				}
				rebuildWidgets();
				return true;
			}
			if (!through) {
				rebuildWidgets();
				return true;
			}
		}
		if (edge.click(x, y, event.button())) {
			return true;
		}
		if (overGear(x, y)) {
			openCog();
			return true;
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (infoOpen() && x >= width - panelW()) {
			return true;
		}
		for (Row row : rows) {
			if (overRow(row, x, y)) {
				if (event.button() == RIGHT && row.onRightClick() != null) {
					row.onRightClick().run();
				} else {
					row.onClick().run();
				}
				return true;
			}
		}
		int button = event.button();
		boolean lookOnly = Gestures.lookOnly(ClientState.state());
		if (button == LEFT) {
			for (Map.Entry<Integer, int[]> add : addSpots.entrySet()) {
				int[] at = add.getValue();
				Snapshot.Seat seat = seatById(add.getKey());
				if (seat != null && Ui.inside(x, y, at[0], at[1], at[2], at[2])) {
					addTokenClicked(seat);
					return true;
				}
			}
		}
		for (Placed p : placedChips) {
			if (x >= p.x() && x < p.x() + p.w() && y >= p.y() && y < p.y() + p.h()) {
				boolean shift = event.hasShiftDown();
				if (!lookOnly) {
					if (button == RIGHT || shift) {
						chipAltClicked(p.chip(), shift);
					} else if (button == LEFT && p.chip().lifts()) {
						dragging = p;
					}
				}
				return true;
			}
		}
		Integer seatId = seatAt(x, y);
		if (seatId != null && movesSeats() && button == LEFT) {
			SeatSpot spot = spots.get(seatId);
			if (Ui.inside(x, y, spot.bannerX() + spot.bannerW() - 9, spot.bannerY(), 9, spot.bannerH())) {
				seatRemoved(seatId);
				return true;
			}
			// Held and dragged onto another seat, it moves there; let go where it was, it is a click.
			movingSeat = seatId;
			movingFromX = x;
			movingFromY = y;
			return true;
		}
		if (seatId != null) {
			Snapshot.Seat seat = seatById(seatId);
			if (seat != null) {
				shiftHeld = event.hasShiftDown();
				if (!lookOnly) {
					// A click on the vote token's place on a dead player's shroud is for it, not for the shroud under it.
					if (button == LEFT && !seat.alive() && spots.get(seatId).onVoteToken(x, y) && voteTokenClicked(seat)) {
						return true;
					}
					switch (button) {
						case LEFT -> seatClicked(seat, spots.get(seatId).onTop(x, y));
						case RIGHT -> {
							CtMenu m = new CtMenu(seat.name());
							seatMenu(seat, m);
							openMenu(m);
						}
						case MIDDLE -> seatMiddleClicked(seat);
						default -> {
						}
					}
				}
				rebuildWidgets();
			}
			return true;
		}
		if (button == LEFT && selectedSeat != null) {
			selectedSeat = null; // a click on the table puts the selection down
			rebuildWidgets();
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (movingSeat != null) {
			int moved = movingSeat;
			movingSeat = null;
			Integer target = seatAt(event.x(), event.y());
			List<? extends Snapshot.Seat> seats = ClientState.state().seats();
			if (target != null && target != moved) {
				seatMoved(moved, indexOf(seats, target));
			} else if (target != null && seatById(moved) != null) {
				seatClicked(seatById(moved), spots.get(moved).onTop(event.x(), event.y()));
			}
			rebuildWidgets();
			return true;
		}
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
		if (edge.scroll(x, y, scrollY)) {
			return true;
		}
		if (infoOpen() && x >= width - panelW()) {
			panelScroll = Math.max(0, panelScroll - (int) (scrollY * 20));
			rebuildWidgets();
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	/** Tab folds the drawer away or opens it. */
	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.input() == InputConstants.KEY_TAB && !(getFocused() instanceof EditBox)) {
			toggleDrawer();
			return true;
		}
		if (menu == null && !(getFocused() instanceof EditBox)) {
			if (!Gestures.lookOnly(ClientState.state()) && hotkey(event.input())) {
				return true;
			}
			if (ClocktowerClient.isGrimoireKey(event)) {
				// The key that opens the grimoire closes it again, sheets and all: once it has been let go and pressed
				// again (held down a moment too long as it opened, it repeats).
				if (!openingKeyDown) {
					super.onClose();
				}
				return true;
			}
		}
		return super.keyPressed(event);
	}

	/** Whether the key that opened this grimoire is still down from opening it. */
	private boolean openingKeyDown = ClocktowerClient.grimoireKeyDown();

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (ClocktowerClient.isGrimoireKey(event)) {
			openingKeyDown = false;
		}
		return super.keyReleased(event);
	}

	/** Esc: an open menu closes first, then a sheet lying over the table (the characters, a night order...), then the grimoire. */
	@Override
	public void onClose() {
		if (menu != null) {
			menu = null;
			return;
		}
		if (hasSheets() && EdgeTabs.closeSheets()) {
			relayout();
			return;
		}
		super.onClose();
	}

	private Integer seatAt(double x, double y) {
		for (Map.Entry<Integer, SeatSpot> e : spots.entrySet()) {
			if (e.getValue().on(x, y)) {
				return e.getKey();
			}
		}
		return null;
	}

	protected static Snapshot.Seat seatById(int seatId) {
		for (Snapshot.Seat seat : ClientState.state().seats()) {
			if (seat.id() == seatId) {
				return seat;
			}
		}
		return null;
	}

	protected static String seatName(int seatId) {
		Snapshot.Seat seat = seatById(seatId);
		return seat == null ? "?" : seat.name();
	}

	/** A type's colour, as ink on the parchment sheets. */
	protected static int typeColor(CharacterType type) {
		return switch (type) {
			case TOWNSFOLK -> 0xFF2E6FB0;
			case OUTSIDER -> 0xFF00647D;
			case MINION -> 0xFFA8442E;
			case DEMON -> 0xFF8E1E1E;
			case TRAVELLER -> 0xFF7A5AA8;
			case null, default -> 0xFF6A5B17;
		};
	}
}
