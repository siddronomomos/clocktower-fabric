package dev.clocktower.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.CtMenu;
import dev.clocktower.client.ui.CtTick;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Eyes;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.grimoire.Fingers;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.grimoire.MiddleBox;
import dev.clocktower.grimoire.PointingGestures;
import dev.clocktower.grimoire.SteadyButtons;
import dev.clocktower.grimoire.TableLayout;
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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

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
 *   <li>a bar of the most-used buttons under the table (Dawn, Dusk, Send characters...).</li>
 * </ul>
 * Mouse: what a left click on a seat does, the last lines of its tooltip and what it shows the mouse are one decision
 * ({@link Gestures#seatClick}), and what the menu of a right click offers is another ({@link Gestures#seatMenu}); a
 * middle click on a token does what each grimoire says. Where reminder tokens are changed ({@link #changesTokens}) they
 * can be dragged between players. What a grimoire doesn't say it does (its own keys, a cog's menu, moving seats...) isn't
 * there in it. Text never runs outside its box: long words are shortened with "…" and the full text shows on hover.
 *
 * <p>Where the seats, the box in the middle and a menu are is worked out by {@link TableLayout}, for what is painted
 * and for the clicks alike.
 */
abstract class GrimoireScreen extends Screen implements Ui.Backdrop {
	protected static final int WHITE = Ui.WHITE;
	protected static final int GREY = Ui.GREY;
	protected static final int GOLD = Ui.GOLD;
	protected static final int RED = 0xFFFF6060;
	/** What is said to one player alone: an answer, a night card, a private message. */
	protected static final int PRIVATE = 0xFFE0B0FF;
	/** The mouse's buttons, by the game's own numbers (they aren't 0, 1 and 2: left is 1, middle 2, right 3). */
	static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;
	static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
	static final int MIDDLE = InputConstants.MOUSE_BUTTON_MIDDLE;
	private static final int MARKED = 0xFFFF3030;
	private static final int BUTTON_H = 18;
	/** Small words on a name plate: lighter than its name, and still 4.5:1 on the plate's darker parchment. */
	private static final int PLATE_HINT = 0xFF6B563A;
	private static final int QUICK_H = 18;
	/** The height of the strip along the bottom of a token where the character's name is written. */
	private static final int NAME_STRIP = 7;

	/** Text in the drawer. */
	private record PanelText(int y, List<FormattedCharSequence> lines, int color, int scale) {
	}

	/** A character icon in the drawer. */
	private record PanelIcon(int y, Snapshot.Character character, Team team, int size) {
	}

	private record Placed(SeatLook.Chip chip, int x, int y, int w, int h) {
		TableLayout.Area area() {
			return new TableLayout.Area(x, y, w, h);
		}

		boolean under(double mx, double my) {
			return Ui.inside(mx, my, x, y, w, h);
		}
	}

	/**
	 * A button in the bar under the circle, or in the middle of the table.
	 *
	 * @param widest the longest words its place will hold: it has room for them from the start
	 */
	private record Quick(String label, CtButton.Style style, Runnable onPress, String tip, String widest) {
		Quick(String label, CtButton.Style style, Runnable onPress, String tip) {
			this(label, style, onPress, tip, label);
		}

		/** The same button without the key in brackets after its words ("Edition (2)": "Edition"); the key is in its tooltip then. */
		Quick withoutKey() {
			Matcher key = KEY_IN_BRACKETS.matcher(label);
			return key.matches() ? new Quick(key.group(1), style, onPress, tip == null ? label : tip) : this;
		}

		/** The button of this: greyed, and doing nothing, when it has nothing to do. */
		CtButton button(int x, int y, int w, int h) {
			return new CtButton(x, y, w, h, label, onPress).style(style).tooltip(tip);
		}
	}

	private static final Pattern KEY_IN_BRACKETS = Pattern.compile("(.+) \\(\\S{1,6}\\)");

	/** Which of the tabs down both edges are open, and the tabs themselves with the panel the open one shows. */
	protected final EdgeTabs.Open tabs;
	private final EdgeTabs edge;
	private final GrimoireKey grimoireKey = new GrimoireKey();
	private final SpaceBar spaceBar = new SpaceBar();
	protected final Settling settling = new Settling();
	/** The box in the middle of the table while the town decides something together, as the screen was last built; else null. */
	private MiddleBox deciding;
	/** Its buttons: what each place says, and since when. */
	private final SteadyButtons decidingButtons = new SteadyButtons(System::currentTimeMillis);
	/** Whether the INFO panel has anything in it this frame; with nothing, it and its tab aren't there. */
	private boolean infoContent;

	protected Integer selectedSeat;
	private int seenVersion = -1;
	/** The state the screen was last built for: each the server sends is a new one. */
	private Snapshot built;
	private int panelY;
	private int panelScroll;
	private final List<PanelText> panelTexts = new ArrayList<>();
	private final List<PanelIcon> panelIcons = new ArrayList<>();
	private final List<AbstractWidget> panelButtons = new ArrayList<>();
	private final List<Quick> quick = new ArrayList<>();
	private final List<Quick> centreButtons = new ArrayList<>();
	/** The seat being dragged to another place (seats mode), and where the drag began. */
	private Integer movingSeat;
	private double movingFromX;
	private double movingFromY;
	private final List<Placed> placedChips = new ArrayList<>();
	/** Where a seat's "+N more" (the notes that didn't fit) was drawn. */
	private final List<TableLayout.Area> moreMarks = new ArrayList<>();
	/** Where the reminders and their "+N more" were when the table was last drawn: the words in the middle keep out of their way. */
	private final List<TableLayout.Area> tokensBefore = new ArrayList<>();
	/** The table as it was last drawn: the mouse, a click and a tooltip find a seat where it was seen. */
	private TableLayout asDrawn;
	/** What the table makes room for: words in the game's font, and icons whose pixels are whole on screen. */
	private final TableLayout.Measure measure = new TableLayout.Measure() {
		@Override
		public int width(String words) {
			return font.width(words);
		}

		@Override
		public int crisp(int room) {
			return Icons.crispSize(room);
		}
	};
	private Placed dragging;
	private CtMenu menu;
	private double mouseX;
	private double mouseY;

	/** The grimoire of whoever plays here: its open tabs are as they were left. */
	protected GrimoireScreen(String title) {
		this(title, EdgeTabs.Open.OWN);
	}

	protected GrimoireScreen(String title, EdgeTabs.Open tabs) {
		super(Component.literal(title));
		this.tabs = tabs;
		this.edge = new EdgeTabs(this, tabs);
	}

	/** What this grimoire is drawn from: the game as this player knows it; or a copy of the Grimoire. */
	protected Snapshot state() {
		return ClientState.state();
	}

	/** The role this screen is for. */
	protected abstract Snapshot.Role role();

	/** Adds the drawer's buttons and text, and the bar's buttons, for the current state. */
	protected abstract void buildPanel(Snapshot state);

	/** What this seat's token shows here. */
	protected abstract SeatLook look(Snapshot.Seat seat);

	/** What this grimoire holds that a click on a seat reads: the player picked up. */
	protected Gestures.Held held() {
		return new Gestures.Held(selectedSeat, null, List.of());
	}

	/** What a left click on this seat would do with the mouse there, with its tooltip's last lines and its offer. */
	protected Gestures.SeatClick seatClick(Snapshot.Seat seat, double x, double y, boolean shift) {
		TableLayout.SeatSpot spot = asDrawn.spots().get(seat.id());
		return Gestures.seatClick(state(), role(), seat, held(), spot.onTop(x, y), spot.onVoteToken(x, y), shift);
	}

	/** The entries of a right click on a seat, as {@link Gestures} decides them; none for no menu. */
	protected List<Gestures.Entry> seatMenu(Snapshot.Seat seat) {
		return Gestures.seatMenu(state(), role(), seat);
	}

	/** A menu with these entries: a click on one does what it does. */
	CtMenu menuOf(String title, List<Gestures.Entry> entries) {
		CtMenu made = new CtMenu(title);
		for (Gestures.Entry entry : entries) {
			Gestures.Does does = entry.does();
			if (does == null) {
				made.heading(entry.words());
			} else if (entry.drastic()) {
				made.danger(entry.words(), () -> perform(does));
			} else {
				made.add(entry.words(), () -> perform(does));
			}
		}
		return made;
	}

	/** Does what a click or an entry of a menu does: here, only what it sends to the game. */
	protected void perform(Gestures.Does does) {
		if (does instanceof Gestures.Does.Send(var action)) {
			ClientState.send(action);
		}
	}

	/** A middle click on a seat. */
	protected void seatMiddleClicked(Snapshot.Seat seat) {
	}

	/** Whether reminder tokens are added, moved and taken off here. */
	protected boolean changesTokens() {
		return false;
	}

	/** A chip was dropped on a seat. */
	protected void chipMoved(SeatLook.Chip chip, int toSeat) {
	}

	/** A chip was right-clicked (or shift-clicked). */
	protected void chipAltClicked(SeatLook.Chip chip, boolean shift) {
	}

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

	// ------------------------------------------------------------ the grimoire's reveal

	/**
	 * True while the grimoire is being revealed (the game has ended). As in the app, the table then shows only its
	 * tokens: the tabs down both edges are away, every token lies face down until the Storyteller turns it over, and
	 * the middle is kept for who won.
	 */
	protected final boolean revealing() {
		return state().phase() == Phase.ENDED;
	}

	/** True while the tabs down both edges are away. */
	boolean tabsHidden() {
		return revealing();
	}

	/** Whether this grimoire has the sheets down its edges (the text, the characters, the night orders...) besides INFO. */
	protected boolean hasSheets() {
		return true;
	}

	/** Whether it has those of the left edge, which are its owner's: what was said to them, their bluffs. */
	protected boolean hasLeftSheets() {
		return hasSheets();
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

	private static final float REVEAL_TEXT = 0.75f;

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
	private void drawReveal(GuiGraphicsExtractor g) {
		TableLayout.Ring l = asDrawn.ring();
		Team won = shownResult();
		if (won != null) {
			boolean evil = won == Team.EVIL;
			String side = evil ? "EVIL" : "GOOD";
			TableLayout.Result result = asDrawn.result();
			float big = result.scale();
			int top = result.top();
			int half = (int) Math.ceil(font.width(side) * big / 2) + 4;
			int from = evil ? 0xFFFF6900 : 0xFF46D5FF;
			int to = evil ? 0xFFCE0100 : 0xFF1F65FF;
			// It is written over whatever is in the middle of the table. Where that is tokens (a small screen), a shade
			// behind it keeps it readable.
			int wide = Math.max(half, (int) Math.ceil(font.width("HAS WON!") * result.small() / 2) + 4);
			TableLayout.Area shade = new TableLayout.Area(l.cx() - wide - 4, top - 4, 2 * wide + 8, result.height() + 7);
			if (asDrawn.spots().values().stream().anyMatch(spot -> shade.over(spot.token()))) {
				g.fill(shade.x(), shade.y(), shade.x() + shade.w(), shade.y() + shade.h(), 0xB008060C);
			}
			// Its shadow, once; then the letters row by row of their pixels, each row its own shade.
			drawLines(g, List.of(side), l.cx(), top, big, 0xFF000000 | blend(from, to, 1f) & 0x3F3F3F, true);
			int rows = 7;
			for (int row = 0; row < rows; row++) {
				g.enableScissor(l.cx() - half, top + Math.round(row * big), l.cx() + half, top + Math.round((row + 1) * big));
				drawLines(g, List.of(side), l.cx(), top, big, blend(from, to, row / (float) (rows - 1)), false);
				g.disableScissor();
			}
			drawLines(g, List.of("HAS WON!"), l.cx(), top + (int) Math.ceil(8 * big) + 2, result.small(), WHITE, true);
		}
		if (revealHeading == null) {
			return;
		}
		TableLayout.Area box = asDrawn.box().area();
		g.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), 0xE0100C0A);
		g.outline(box.x(), box.y(), box.w(), box.h(), 0xFF6A5030);
		if (won != null) {
			return;
		}
		drawLines(g, List.of(revealHeading.toUpperCase(Locale.ROOT)), l.cx(), box.y() + 5, 1f, WHITE, true);
		int y = box.y() + TableLayout.REVEAL_HEADING_H;
		List<String> lines = asDrawn.box().lines();
		drawLines(g, lines, l.cx(), y, REVEAL_TEXT, 0xFFE8E0D0, false);
		if (revealNote != null) {
			drawLines(g, List.of(fit(revealNote, (int) ((box.w() - 12) / REVEAL_TEXT))), l.cx(), y + lines.size() * TableLayout.REVEAL_LINE_H,
				REVEAL_TEXT, GREY, false);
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

	/** Whether this player would die of what is about to happen, as it is chosen so far: the shroud lies on them, faintly. */
	protected boolean wouldDie(Snapshot.Seat seat) {
		return false;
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
	public void added() {
		super.added();
		grimoireKey.shown();
		spaceBar.shown();
		settling.shown();
	}

	@Override
	public void tick() {
		if (state().role() != role()) {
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
		Snapshot state = state();
		built = state;
		tabs.heed(attention(state), news(state), newsWaits(state));
		panelTexts.clear();
		panelIcons.clear();
		panelButtons.clear();
		quick.clear();
		centreButtons.clear();
		panelY = 6 - panelScroll;
		revealHeading = null;
		revealText = null;
		revealNote = null;
		deciding = middleWords() == null ? MiddleBox.of(state).orElse(null) : null;
		addDecidingButtons();
		buildPanel(state);
		if (revealHeading != null && !table().fits()) {
			// No room for the reveal's box among the tokens: its buttons go under the table.
			quick.addAll(centreButtons);
			centreButtons.clear();
			revealHeading = null;
		}
		if (deciding != null && !centreButtons.isEmpty() && decidingButtonsBelow(state)) {
			// No room for the box's buttons among the tokens (a small window, a large GUI scale): they go under the
			// table, whole, and the box in the middle keeps its two lines.
			quick.addAll(centreButtons);
			centreButtons.clear();
		}
		infoContent = !panelTexts.isEmpty() || !panelButtons.isEmpty() || !panelIcons.isEmpty();
		int bottom = panelBottom();
		for (AbstractWidget b : panelButtons) {
			b.visible = infoOpen() && b.getY() >= 0 && b.getY() + b.getHeight() <= bottom;
		}
		addQuickBar();
		addCentreButtons();
	}

	/** Whether the town is deciding something together: the box for it has the middle of the table, and the game goes no further meanwhile. */
	protected final boolean deciding() {
		return deciding != null;
	}

	/** That box's buttons, in their places. A press counts once what its button says has stood there for a moment. */
	private void addDecidingButtons() {
		List<MiddleBox.Button> buttons = deciding == null ? List.of() : deciding.buttons();
		decidingButtons.show(buttons.stream().map(MiddleBox.Button::words).toList());
		for (int i = 0; i < buttons.size(); i++) {
			MiddleBox.Button button = buttons.get(i);
			int place = i;
			CtButton.Style style = switch (button.look()) {
				case MAIN -> CtButton.Style.PRIMARY;
				case PLAIN -> CtButton.Style.NORMAL;
				case DANGER -> CtButton.Style.DANGER;
			};
			centreButtons.add(new Quick(button.words(), style, button.does() == null ? null : () -> {
				if (decidingButtons.takes(place)) {
					perform(button.does());
				}
			}, button.tip(), button.widest()));
		}
	}

	/**
	 * The buttons in the middle of the table: the seats', the reveal's or those of what the town decides together, each where
	 * the table has it. (What has been done already in the reveal stays where it was, greyed, as in the app.)
	 */
	private void addCentreButtons() {
		TableLayout.Box box = table().box();
		for (int i = 0; i < centreButtons.size(); i++) {
			TableLayout.Area at = box.buttons().get(i);
			addRenderableWidget(centreButtons.get(i).button(at.x(), at.y(), at.w(), at.h()));
		}
		if (deciding != null && deciding.tick() != null && deciding.countdown() == 0) {
			MiddleBox.Tick tick = deciding.tick();
			FirstLine line = firstLine(box.area());
			addRenderableWidget(new CtTick(line.x() + Math.round((font.width(deciding.title()) + 2 * font.width(" ")) * line.scale()), box.area().y() + 3,
				tick.words(), tick.on(), line.scale(), () -> ClientState.send(tick.action())).tooltip(tick.tip()));
		}
	}

	/** The table for the state on screen: the seats, the room the tabs and the bar of buttons leave it, and what is in the middle. */
	private TableLayout table() {
		Snapshot state = state();
		return new TableLayout(measure, new TableLayout.Room(circleLeft(), circleRight(), tableBottom()), state.seats(),
			seat -> look(seat).character(), canMoveSeats(), middle());
	}

	/** Where the table ends: just over the bar of buttons, or at the foot of the screen without one. */
	int tableBottom() {
		return height - (quick.isEmpty() ? 4 : QUICK_H + 8);
	}

	/** The open vote, where it is shown on the table; null for none. */
	private Snapshot.Vote vote() {
		return middleWords() == null ? state().vote() : null;
	}

	/** Whom players point at, where it is shown on the table. */
	private Fingers fingers() {
		return middleWords() == null ? Fingers.of(state()) : Fingers.NONE;
	}

	/**
	 * Words that have the middle of the table to themselves ("Click a player"): the phase, the timer, the vote and the
	 * clock's hands aren't there then. Null for a grimoire as it is played with.
	 */
	protected String middleWords() {
		return null;
	}

	/** What is in the middle of the table: the reveal's box, that of what the town decides together, or only buttons. */
	private TableLayout.Middle middle() {
		List<String> buttons = centreButtons.stream().map(Quick::widest).toList();
		if (revealHeading != null) {
			return shownResult() != null ? new TableLayout.Middle.Won(buttons)
				: new TableLayout.Middle.Reveal(w -> Ui.wrap(revealText, (int) ((w - 12) / REVEAL_TEXT), 6), revealNote != null, buttons);
		}
		if (deciding == null) {
			return new TableLayout.Middle.Buttons(buttons);
		}
		return new TableLayout.Middle.Box(firstLineWords(), deciding.line().whole(), buttons, deciding.givesWay());
	}

	/** Room for the square of the box's tick, between the words before it and its own: five spaces, as wide as that is. */
	private static final String TICK_ROOM = "     ";

	/** The box's first line, with what is to tick at its end. */
	private String firstLineWords() {
		return deciding.tick() == null ? deciding.title() : deciding.title() + TICK_ROOM + deciding.tick().words();
	}

	/** Where the box's first line begins, centred with what is at its end, and how large it is written. */
	private record FirstLine(int x, float scale) {
	}

	private FirstLine firstLine(TableLayout.Area box) {
		int words = font.width(firstLineWords());
		float scale = words <= box.w() - 6 ? 1f : 0.75f;
		return new FirstLine(middleOf(box) - (int) (words * scale / 2), scale);
	}

	private static int middleOf(TableLayout.Area box) {
		return box.x() + box.w() / 2;
	}

	/**
	 * A line that names two players, within {@code room}: the first name gives way first, so the one on trial is still
	 * read; with both names long, each keeps half of what is left.
	 */
	private String fit(MiddleBox.Line line, int room) {
		int names = room - font.width(line.verb()) - font.width(line.end());
		String second = fit(line.second(), Math.max(names / 2, names - font.width(line.first())));
		return fit(line.first(), names - font.width(second)) + line.verb() + second + line.end();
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
			widths = Ui.givingWay(widths, room);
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
			widths[i] = Math.max(font.width(buttons.get(i).label()), font.width(buttons.get(i).widest())) + CtButton.MARGIN + EASE;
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
		return !tabsHidden() && tabs.infoOpen() && infoContent;
	}

	// What the edge tabs ask of the screen they are on.

	boolean hasInfo() {
		return infoContent;
	}

	void relayout() {
		rebuildWidgets();
	}

	/** True if this grimoire may add a Fabled or Loric (the Storyteller's). */
	boolean canAddNpc() {
		return false;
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

	/** What the space bar does, as the screen was last built: what one of the buttons of the box in the middle does; null for nothing. */
	protected Runnable spaceBar() {
		return deciding == null || deciding.space() == null ? null : () -> perform(deciding.space());
	}

	/** Whether that takes a press by now, as a click on that button would. */
	protected boolean spaceBarIsReady() {
		if (deciding == null || deciding.space() == null) {
			return true;
		}
		int button = deciding.buttons().stream().map(MiddleBox.Button::does).toList().indexOf(deciding.space());
		return button < 0 || decidingButtons.takes(button);
	}

	/** Whether what is new to read waits: the INFO panel doesn't open for it now, and the table stays where it is. */
	protected boolean newsWaits(Snapshot s) {
		return false;
	}

	/** A key pressed with no menu open: this grimoire's own shortcuts. True if it did something. */
	protected boolean hotkey(int key) {
		return false;
	}

	/** True while seats can be dragged to another place in the circle, and removed with the cross on their plate. */
	protected boolean canMoveSeats() {
		return false;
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

	/** A button in the middle of the table (the seats', in setup; the reveal's). */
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
	protected CtButton buttons(String left, Runnable onLeft, String right, Runnable onRight) {
		return buttons(left, onLeft, CtButton.Style.NORMAL, right, onRight);
	}

	/** As above, the left one in a style of its own. Returns that one. */
	protected CtButton buttons(String left, Runnable onLeft, CtButton.Style style, String right, Runnable onRight) {
		int half = (panelWidth() - 4) / 2;
		boolean sideBySide = font.width(left) + 12 <= half && font.width(right) + 12 <= half;
		CtButton first = addButton(panelX(), sideBySide ? half : panelWidth(), left, onLeft, !sideBySide, style);
		addButton(sideBySide ? panelX() + half + 4 : panelX(), sideBySide ? half : panelWidth(), right, onRight, true, CtButton.Style.NORMAL);
		return first;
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

	private CtButton addButton(int x, int w, String label, Runnable onPress, boolean advance, CtButton.Style style) {
		CtButton b = new CtButton(x, panelY, w, BUTTON_H, label, onPress).style(style);
		addRenderableWidget(b);
		panelButtons.add(b);
		if (advance) {
			panelY += BUTTON_H + 2;
		}
		return b;
	}

	/** Character tokens side by side in the drawer: as many places as fit three in a row. */
	protected void tokens(List<TokenButton.Token> tokens) {
		int each = panelWidth() / TOKENS_IN_A_ROW;
		int size = Math.min(TokenButton.SIZE, each - 4);
		for (int i = 0; i < tokens.size(); i++) {
			TokenButton token = new TokenButton(panelX() + i * each, panelY, each - 2, size, tokens.get(i));
			addRenderableWidget(token);
			panelButtons.add(token);
		}
		panelY += TokenButton.height(size) + 2;
	}

	private static final int TOKENS_IN_A_ROW = 3;

	/** A button in the bar under the circle, always visible: the next step of the game. With nothing to do it is greyed. */
	protected void quick(String label, CtButton.Style style, Runnable onPress) {
		quick(label, style, onPress, null);
	}

	/** As above, with its tooltip. */
	protected void quick(String label, CtButton.Style style, Runnable onPress, String tip) {
		quick.add(new Quick(label, style, onPress, tip));
	}

	// -------------------------------------------------------------- draw

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		mouseX = mx;
		mouseY = my;
		drawBackground(g);
		drawCircle(g, mx, my);
		drawTopBar(g, mx, my);
		drawStatus(g);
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
			SeatLook.Chip c = dragging.chip();
			int w = dragging.w();
			if (c.hasIcon()) {
				drawTokenChip(g, c, mx - w / 2, my - w / 2, w);
			} else {
				g.fill(mx - w / 2, my - 5, mx + w / 2, my + 6, c.colour());
				g.centeredText(font, fit(c.label(), w - 4), mx, my - 4, WHITE);
			}
		} else if (overGear(mx, my)) {
			drawTooltip(g, List.of("Game menu"), mx - 60, my, null, null);
		} else if (edge.tabTip(mx, my) != null) {
			drawTooltip(g, List.of(edge.tabTip(mx, my)), mx, my, null, null);
		} else if (edge.hovered(mx, my) != null) {
			EdgeTabs.Hit hit = edge.hovered(mx, my);
			List<String> lines = new ArrayList<>();
			for (int i = 0; i < hit.tip().size(); i++) {
				lines.addAll(i == 0 ? List.of(hit.tip().get(i)) : Ui.wrap(hit.tip().get(i), 190, 8));
			}
			// Under what it describes (or over it, at the foot of the screen), not on top of it.
			int tipH = Math.max(hit.tipCharacter() != null && Icons.any() ? 2 * Icons.SIZE : 0, lines.size() * (font.lineHeight + 1));
			int below = hit.y() + hit.h() + 6;
			int tipY = below + tipH + 6 <= height ? below : Math.max(4, hit.y() - tipH - 7);
			drawTooltip(g, lines, hit.x() - 10, tipY - 10, hit.tipCharacter(), hit.tipCharacter() == null ? null : Icons.usualTeam(hit.tipCharacter()));
		} else if (edge.overPanel(mx, my) || infoOpen() && mx >= width - panelW()) {
			// Over a panel: nothing of the circle underneath to describe.
		} else if (cutLine(mx, my) != null) {
			drawTooltip(g, List.of(cutLine(mx, my)), mx, my, null, null);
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
		if (tabs.infoOpen()) {
			tabs.closeRight();
		} else {
			tabs.openRight(EdgeTabs.INFO);
		}
		rebuildWidgets();
	}

	/** What was being decided when the box's buttons were last placed, on which table, and whether they went under it. */
	private String placed = "";
	private boolean placedBelow;

	/**
	 * Whether the box's buttons go under the table: when no way of laying them out in the middle lies clear of every
	 * token. Decided once for a vote or a pointing on a table, so that they stay where they are while the hands go up.
	 */
	private boolean decidingButtonsBelow(Snapshot state) {
		String what = state.vote() == null ? "pointing" : state.vote().nominator() + ">" + state.vote().nominee();
		String key = what + " " + state.seats().size() + " " + width + "x" + height + " " + circleLeft() + "-" + circleRight();
		if (!key.equals(placed)) {
			placed = key;
			placedBelow = !table().fits();
		}
		return placedBelow;
	}

	// ------------------------------------------------------------ the circle

	private void drawCircle(GuiGraphicsExtractor g, int mx, int my) {
		tokensBefore.clear();
		for (Placed p : placedChips) {
			tokensBefore.add(p.area());
		}
		tokensBefore.addAll(moreMarks);
		placedChips.clear();
		moreMarks.clear();
		addSpots.clear();
		Snapshot state = state();
		List<? extends Snapshot.Seat> seats = state.seats();
		int n = seats.size();
		asDrawn = table();
		TableLayout.Ring l = asDrawn.ring();
		if (n == 0) {
			// (Over the seats' buttons, when they are in the middle.)
			g.centeredText(font, emptyText(), l.cx(), centreButtons.isEmpty() ? l.cy() : l.cy() - 22, GREY);
			return;
		}
		Snapshot.Vote vote = vote();
		Set<Integer> hands = vote == null ? Set.of() : new HashSet<>(vote.hands());
		Set<Integer> locked = vote == null ? Set.of() : new HashSet<>(vote.locked());
		Fingers fingers = fingers();
		// (A player who points clicks the others for nothing else: what lies between the tokens is put away.)
		boolean onlyPoints = middleWords() == null && PointingGestures.onlyPoints(state);
		// Whom each points at is what everyone looks for just now: it is written larger where every name has the room.
		boolean largeFingers = fingers.fitIn((l.token() - 6) / 0.75f, font::width);
		int marked = Objects.requireNonNullElse(state.aboutToDie(), -1);
		int nominee = vote == null ? -1 : vote.nominee();
		int following = Objects.requireNonNullElse(state.following(), -1);

		boolean reveal = revealing();
		if (middleWords() != null) {
			centreLine(g, l.cy() - 4, GOLD, false, middleWords());
		} else if (!reveal) {
			// The clock first, so the words in the middle and the vote's box are read over its hands. (The reveal has the
			// table to itself: no clock, only who won and the Storyteller's box, drawn last, over everything.)
			drawClockHands(g, vote);
			drawCentre(g, state, vote != null);
		}
		// The Storyteller's tokens carry their place in each night's order, counted among the characters in play. (A player's
		// and an onlooker's seats have no character.)
		Snapshot.NightOrder order = reveal ? null : state.nightOrder();
		Map<String, Integer> firstRank = order == null ? Map.of() : nightRanks(order.first(), seats);
		Map<String, Integer> otherRank = order == null ? Map.of() : nightRanks(order.other(), seats);

		for (int i = 0; i < n; i++) {
			Snapshot.Seat seat = seats.get(i);
			int id = seat.id();
			SeatLook look = look(seat);
			TableLayout.SeatSpot spot = asDrawn.spots().get(id);
			double angle = spot.angle();
			int size = spot.size();
			int cx = spot.cx();
			int cy = spot.cy();
			int x = cx - size / 2;
			int y = cy - size / 2;
			boolean alive = seat.alive();

			// The player's picture, on the outer ring: their face (or, for an empty seat, a cushion), in a frame.
			int av = spot.picture().w();
			int ax = spot.picture().x();
			int ay = spot.picture().y();
			String name = seat.name();
			double direction = l.direction(angle);
			// In seats mode each plate also carries the cross that removes the seat.
			int cross = canMoveSeats() ? TableLayout.CROSS_W : 0;
			int bannerX = spot.plate().x();
			int bannerY = spot.plate().y();
			int bannerW = spot.plate().w();
			int bannerH = spot.plate().h();
			// An empty seat's plate says so under its name, small, as the app's says "Click to claim".
			boolean empty = seat.empty();
			Faces.picture(g, seat, ax, ay, av, alive, menu == null && spot.on(mx, my));
			// Whoever can't be pointed at (all but two, in a contest) lies in the shade.
			boolean shaded = fingers.isShaded(id);
			if (shaded) {
				g.fill(ax, ay, ax + av, ay + av, SHADE);
			}

			if (id == marked) {
				Ui.sprite(g, "seat_rim", x - 4, y - 4, size + 8, size + 8, MARKED);
			}
			boolean hover = menu == null && spot.on(mx, my);
			// During the reveal a token lies face down until the Storyteller turns it over: its back, with the mod's mark
			// on it. (Under the Storyteller's mouse it shows what it is: a peek, as in the app.)
			boolean down = look.faceDown() && !(peeks() && hover);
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
					ring = look.ring();
				}
				if (ring == 0 && hover) {
					ring = 0xFFC8B890;
				}
				if (ring != 0) {
					Ui.sprite(g, "seat_rim", x, y, size, size, ring);
				}
			}

			// The character's icon in the middle, a little low so the shroud doesn't hide it.
			Snapshot.Character character = down ? null : look.character();
			// Icons are 16x16 pixel art: drawn at a size where every one of their pixels is the same size on screen.
			// The character's name runs along the bottom of the token, as on the tokens of the game.
			// (While players point, whom each points at is written there; by the plate, where the token is too small for it.)
			String finger = fingers.words().get(id);
			boolean fingerStrip = finger != null && size >= TableLayout.NAMED;
			boolean strip = fingerStrip || !down && spot.named();
			int iconSize = spot.icon();
			int iconY = strip ? y + (size - NAME_STRIP - iconSize) / 2 + 1 : cy - iconSize / 2 + size / 14;
			boolean drawn = character != null && Icons.draw(g, character, look.team(), cx - iconSize / 2, iconY, iconSize,
				alive || reveal ? WHITE : 0xFF9A9A9A);
			if (down) {
				// Face down: nothing of its face.
			} else if (!drawn && seat.empty()) {
				// Nobody sits here yet: a blank token (the picture says so).
			} else if (!drawn && look.label().isBlank()) {
				// Nothing known about this player: a faint question mark, as on a blank token.
				float scale = Math.max(1f, size / 20f);
				drawLines(g, List.of("?"), cx, (int) (cy - 4 * scale + size / 14), scale, 0x60402A14, false);
			} else if (!drawn) {
				List<String> lines = Ui.wrap(look.label(), (int) ((size - 8) / 0.5f), 3);
				drawLines(g, lines, cx, cy - lines.size() * 2 - 1 + size / 14, 0.5f, Ui.INK, false);
			}
			if (shaded) {
				g.fill(x, y, x + size, y + size, SHADE);
			}
			if (fingerStrip) {
				drawStrip(g, x, y, size, finger, GOLD, largeFingers);
			} else if (strip) {
				drawStrip(g, x, y, size, character.name(), alive ? Ui.TEXT : 0xFFB0A898, false);
			}
			Snapshot.Character second = down ? null : look.second();
			if (second != null) {
				int small = Icons.crispSize(Math.max(8, (int) (size * 0.4)));
				Icons.draw(g, second, null, x + size - small, y + size - small - NAME_STRIP - 1, small, alive ? WHITE : 0xFF9A9A9A);
			}

			// The shroud: on the dead, and as a faint preview where the Storyteller would click to put it on. (Not during
			// the reveal: the tokens are laid bare, as in the app.) It hangs from the middle of the token's top, as big as
			// the icon, and the vote token on it half as big, so their pixels are the icon's.
			int shroud = spot.icon();
			Gestures.Offer offer = seatClick(seat, mx, my, false).offer();
			if (reveal) {
				// Nothing over a token.
			} else if (!alive) {
				Ui.sprite(g, "shroud", cx - shroud / 2, y, shroud, shroud);
			} else if (wouldDie(seat) || offer == Gestures.Offer.SHROUD && menu == null && dragging == null) {
				Ui.sprite(g, "shroud", cx - shroud / 2, y, shroud, shroud, 0x70FFFFFF);
			}
			// A vote token on the shroud, its centre piece: the dead player's ghost vote is spent. Where it is still theirs,
			// pointing there shows the Storyteller where a click puts it (faintly), as with the shroud.
			boolean votePreview = offer == Gestures.Offer.VOTE_TOKEN && menu == null && dragging == null;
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
				// On the picture's outer edge, half-way up: clear of the name plate (along its top or bottom) and of the token
				// (which lies over its inner side); never under the tabs down the screen's edges.
				int edgeX = Math.clamp(Math.cos(direction) > 0.2 ? ax + av : ax, circleLeft() + 7, circleRight() - 7);
				Houses.draw(g, state, seat, edgeX, ay + av / 2, av >= 22);
			}

			if (character != null && size >= 24) {
				String characterId = character.id();
				nightNumber(g, x - 3, cy - 6, firstRank.get(characterId), Ui.GOLD_FILL);
				nightNumber(g, x + size - 6, cy - 6, otherRank.get(characterId), 0xFF7A3AC8);
			}
			if (offer == Gestures.Offer.HAND) {
				// A pointing hand: clicking this player nominates them.
				g.fill(cx - 7, cy - 7, cx + 8, cy + 8, 0xD0201810);
				g.outline(cx - 7, cy - 7, 15, 15, GOLD);
				g.centeredText(font, "☞", cx + 1, cy - 4, WHITE);
			}
			if (canMoveSeats()) {
				// The cross that takes the seat away.
				boolean over = spot.onCross(mx, my);
				g.fill(bannerX + bannerW - cross, bannerY + 1, bannerX + bannerW - 1, bannerY + bannerH - 1, over ? 0xFFB03020 : 0xFF5A2A20);
				drawLines(g, List.of("×"), bannerX + bannerW - 5, bannerY + (bannerH - 7) / 2, 1f, WHITE, false);
			}
			if (movingSeat != null && movingSeat == id) {
				g.outline(ax - 2, ay - 2, av + 4, av + 4, GOLD);
				g.outline(x - 2, y - 2, size + 4, size + 4, GOLD);
			}
			if (seat.eyes() != null && seat.eyes() != Eyes.CLOSED) {
				// The Storyteller sees whose eyes are open.
				int eye = Math.min(16, size / 2);
				Ui.sprite(g, HudOverlay.eye(seat.eyes()), x - 4, y + size - eye - 1, eye, eye);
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
			drawCorner(g, id, x, y, size, id == marked, fingers.count().get(id), locked.contains(id), hands.contains(id));
			String traveller = role() == Snapshot.Role.STORYTELLER ? null : seat.traveller();
			String byThePlate = finger != null && !fingerStrip ? finger : traveller;
			if (byThePlate != null) {
				drawLines(g, List.of(fit(byThePlate, (int) ((av + 20) / 0.75f))), ax + av / 2, asDrawn.lineByThePlate(spot), 0.75f,
					byThePlate.equals(finger) ? GOLD : 0xFFE0C080, true);
			}

			// Reminder tokens: their character's icon, on the inner side of the seat towards the middle of the
			// circle, like tokens laid in a grimoire. Custom tokens and notes go under the banner as text.
			List<SeatLook.Chip> chips = down || onlyPoints ? List.of() : look.chips();
			int arcs = drawTokenRing(g, chips.stream().filter(SeatLook.Chip::hasIcon).toList(), angle, n);
			boolean addsTokens = !reveal && !onlyPoints && changesTokens();
			if (addsTokens) {
				// As in the app: on the inner side of a player's token, just past their reminder tokens, a faint purple
				// token shows while the mouse is by that player. Clicking it adds a reminder token.
				int addSize = Icons.SIZE;
				int addInset = l.tokenInset(angle, addSize) + arcs * (addSize + 2);
				int px = l.x(angle, addInset) - addSize / 2;
				int py = l.y(angle, addInset) - addSize / 2;
				if (!asDrawn.underBox(px, py, addSize, addSize)) {
					addSpots.put(id, new int[] {px, py, addSize});
				}
				boolean onSpot = addSpots.containsKey(id) && Ui.inside(mx, my, px, py, addSize, addSize);
				boolean near = onSpot || spot.on(mx, my)
					|| placedChips.stream().anyMatch(p -> p.chip().seatId() == id && p.under(mx, my));
				if (near && menu == null && dragging == null && addSpots.containsKey(id)) {
					g.fill(px, py, px + addSize, py + addSize, onSpot ? 0xFF7A4AC8 : 0xA05A3A98);
					g.outline(px, py, addSize, addSize, onSpot ? WHITE : 0xFF2A1A48);
					g.centeredText(font, "+", px + addSize / 2 + 1, py + addSize / 2 - 4, onSpot ? WHITE : 0xFFD8C8F0);
				}
			}
			// Custom tokens and notes (text): further in still, past the reminder tokens, going towards the middle.
			List<SeatLook.Chip> notes = chips.stream().filter(ch -> !ch.hasIcon()).toList();
			if (!notes.isEmpty()) {
				int noteInset = (int) (l.token() / 2.0 + 4) + arcs * (Icons.SIZE + 2) + (addsTokens ? Icons.SIZE + 2 : 0) + 4;
				int room = (int) Math.max(9, l.reach(angle) - noteInset - Math.max(30, l.radius() * 0.42));
				boolean downwards = Math.sin(direction) < 0.3;
				int ny = l.y(angle, noteInset) - (downwards ? 0 : 8);
				drawNotes(g, notes, l.x(angle, noteInset), ny, downwards ? 9 : -9, Math.max(40, av), Math.clamp(room / 9, 1, 4));
			}
		}
		if (reveal) {
			drawReveal(g);
		} else if (deciding != null) {
			drawDeciding(g);
		}
	}

	private static final int SHADE = 0x90100C0A;

	/** Words along the bottom of a token, on a dark strip: a character's name; or, larger where there is the room, whom a player points at. */
	private void drawStrip(GuiGraphicsExtractor g, int x, int y, int size, String words, int colour, boolean large) {
		int bottom = y + size;
		if (large) {
			g.fill(x + 2, bottom - NAME_STRIP - 3, x + size - 2, bottom - 2, 0xE0241A10);
			drawLines(g, List.of(words), x + size / 2, bottom - NAME_STRIP - 1, 0.75f, colour, false);
		} else {
			g.fill(x + 2, bottom - NAME_STRIP - 1, x + size - 2, bottom - 2, 0xC0241A10);
			drawLines(g, List.of(fit(words, (int) ((size - 6) / 0.5f))), x + size / 2, bottom - NAME_STRIP + 1, 0.5f, colour, false);
		}
	}

	/**
	 * What a token has on its corner: how many point at them; the number the clock reached with them, kept until the next
	 * nomination; a dash, where it passed them with their hand down; or their hand, while it is up.
	 */
	private void drawCorner(GuiGraphicsExtractor g, int seat, int x, int y, int size, boolean marked, Integer pointAtThem, boolean passed, boolean handUp) {
		// (On the token's top right corner. On a table so small that the vote's box lies over that corner, on the top left
		// one, or, with the box over both, on the bottom right one: whose hand is up is never under the box.)
		int vx = x + size - 10;
		int vy = y - 4;
		if (asDrawn.underBox(vx - 1, vy - 1, 15, 15)) {
			int leftY = marked ? y + 8 : y - 4;
			if (asDrawn.underBox(x - 4, leftY - 1, 15, 15)) {
				vy = y + size - 9;
			} else {
				vx = x - 3;
				vy = leftY;
			}
		}
		Integer number = state().voteCounts().get(seat);
		if (pointAtThem != null) {
			countBadge(g, vx + 2, vy, pointAtThem, Ui.GOLD_FILL, 0xFF2E2204);
		} else if (number != null) {
			countBadge(g, vx + 2, vy, number, 0xFF2E8E3E, 0xFF0E2E12);
		} else if (passed) {
			badge(g, vx + 3, vy + 2, "–", 0xFF505050);
		} else if (handUp) {
			// The hand of the hotbar item.
			g.fill(vx - 1, vy - 1, vx + 14, vy + 14, Ui.EDGE);
			g.fill(vx, vy, vx + 13, vy + 13, 0xFF3A2C10);
			g.blit(RenderPipelines.GUI_TEXTURED, HAND_UP, vx, vy, 0f, 0f, 13, 13, 1, 1, 1, 1, WHITE);
		}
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
		Snapshot state = state();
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
		} else if (state instanceof Snapshot.GrimoireCopy) {
			// A copy of the Grimoire lies in a light of its own: nobody takes it for the one the game is played on.
			g.fillGradient(0, 0, width, height, 0x60401868, 0x80200C38);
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
			Faces.draw(g, corner, x + 2, y + 2, SELF - 4, WHITE);
			TalkingCues.ring(g, x, y, SELF, TalkingCues.level(corner));
		}
		String who = cornerName();
		String title = selfTitle();
		int plateW = Math.clamp((int) Math.max(font.width(who) * 0.75f, font.width(title) * 0.5f) + 8, SELF + 8, 84);
		int px = Math.max(1, x + SELF / 2 - plateW / 2);
		int py = y + SELF - 3;
		boolean both = !who.isEmpty() && !title.isEmpty();
		Ui.sprite(g, "banner", px, py, plateW, both ? TableLayout.BANNER_TWO_H : TableLayout.BANNER_H);
		drawLines(g, List.of(fit(who, (int) ((plateW - 6) / 0.75f))), px + plateW / 2, py + (both ? 2 : 1), 0.75f, Ui.INK, false);
		drawLines(g, List.of(fit(title, (int) ((plateW - 6) / 0.5f))), px + plateW / 2, py + (both ? 9 : 3), 0.5f, 0xFF8E1E1E, false);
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
		List<? extends Snapshot.Seat> seats = state().seats();
		if (seats.isEmpty()) {
			return;
		}
		// Players only, as in the app: an empty seat is nobody alive and nobody's vote.
		List<? extends Snapshot.Seat> players = seats.stream().filter(s -> !s.empty()).toList();
		int alive = (int) players.stream().filter(s -> s.alive()).count();
		int votes = alive + (int) players.stream().filter(s -> !s.alive() && s.ghost()).count();
		List<String> lines = List.of(centerText(), alive + " / " + players.size() + " alive", votes + " vote" + (votes == 1 ? "" : "s"));
		int right = circleRight() - 4;
		int y = tableBottom() - lines.size() * 8;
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
	private void drawNotes(GuiGraphicsExtractor g, List<SeatLook.Chip> notes, int cx, int top, int step, int chipW, int fits) {
		int y = top;
		for (int c = 0; c < notes.size(); c++) {
			SeatLook.Chip chip = notes.get(c);
			int x = cx - chipW / 2;
			if (c == fits - 1 && notes.size() > fits) {
				moreMarks.add(new TableLayout.Area(x, y, chipW, 8));
				g.fill(x, y, x + chipW, y + 8, 0xC0303030);
				drawLines(g, List.of("+" + (notes.size() - c) + " more"), cx, y + 1, 0.75f, GREY, true);
				break;
			}
			if (asDrawn.underBox(x, y, chipW, 8)) {
				y += step;
				continue;
			}
			placedChips.add(new Placed(chip, x, y, chipW, 8));
			if (dragging == null || dragging.chip() != chip) {
				g.fill(x, y, x + chipW, y + 8, chip.colour());
				String shownLabel = (chip.marked() ? "★ " : "") + chip.label();
				drawLines(g, List.of(fit(shownLabel, (int) ((chipW - 4) / 0.75f))), cx, y + 1, 0.75f, WHITE, true);
			}
			y += step;
		}
	}

	/**
	 * A seat's tokens in arcs between the seat and the middle of the circle: the first arc just
	 * inside the seat, then further in. What doesn't fit shows as "+n".
	 */
	private int drawTokenRing(GuiGraphicsExtractor g, List<SeatLook.Chip> tokens, double angle, int seats) {
		if (tokens.isEmpty()) {
			return 0;
		}
		TableLayout.Ring l = asDrawn.ring();
		int arcs = 0;
		int size = Icons.SIZE;
		int step = size + 2;
		// How far in from the seat each arc of tokens is.
		int inset = l.tokenInset(angle, size);
		// Keep clear of the text in the middle (the phase, the timer, the vote count).
		int innermost = Math.max(30, (int) (l.radius() * 0.42));
		int placed = 0;
		for (int arc = 0; arc < 3 && placed < tokens.size() && l.fromCentre(angle, inset) >= innermost; arc++, inset += step) {
			double ring = Math.max(step, l.reach(angle) - inset);
			int perArc = Math.max(1, (int) ((2 * Math.PI * ring / seats - 2) / step));
			int left = tokens.size() - placed;
			boolean last = arc == 2 || l.fromCentre(angle, inset + step) < innermost;
			int here = Math.min(perArc, left);
			boolean overflow = last && left > perArc;
			arcs++;
			for (int k = 0; k < here; k++) {
				double a = angle + (k - (here - 1) / 2.0) * step / ring;
				int x = l.x(a, inset) - size / 2;
				int y = l.y(a, inset) - size / 2;
				boolean hidden = asDrawn.underBox(x - 1, y - 1, size + 2, size + 2);
				if (overflow && k == here - 1) {
					if (!hidden) {
						g.fill(x, y, x + size, y + size, 0xC0303030);
						drawLines(g, List.of("+" + (tokens.size() - placed)), x + size / 2, y + size / 2 - 3, 0.75f, WHITE, true);
					}
					placed = tokens.size();
					break;
				}
				SeatLook.Chip chip = tokens.get(placed++);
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

	/** Whether a line of words is clear of every token in its rows in one of these ways, at full size or smaller. */
	private boolean clearFor(int y, String... ways) {
		int clear = asDrawn.clear(y, y + 8, tokensBefore);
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
	private void centreLine(GuiGraphicsExtractor g, int y, int color, boolean halo, String... ways) {
		int cx = asDrawn.ring().cx();
		int clear = asDrawn.clear(y, y + 8, tokensBefore);
		for (String way : ways) {
			if (font.width(way) / 2 + 1 <= clear) {
				middleText(g, way, cx, y, 1f, color, halo);
				return;
			}
			if (font.width(way) * 0.75f / 2 + 1 <= clear) {
				middleText(g, way, cx, y + 1, 0.75f, color, halo);
				return;
			}
		}
		middleText(g, ways[ways.length - 1], cx, y + 1, 0.75f, color, halo);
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
	private void drawTokenChip(GuiGraphicsExtractor g, SeatLook.Chip chip, int x, int y, int size) {
		Ui.sprite(g, "seat", x - 1, y - 1, size + 2, size + 2);
		if (!Icons.drawToken(g, chip.source(), x, y, size, WHITE)) {
			g.fill(x, y, x + size, y + size, chip.colour());
		}
		if (chip.marked()) {
			g.fill(x + size - 4, y, x + size, y + 4, 0xFF1A1408);
			g.fill(x + size - 3, y + 1, x + size - 1, y + 3, GOLD);
		}
	}

	// ------------------------------------------------------------ the cog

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
		cogMenu(m);
		Phase phase = state().phase();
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
	private void drawCentre(GuiGraphicsExtractor g, Snapshot state, boolean halo) {
		TableLayout.Ring l = asDrawn.ring();
		int y = l.cy() - TableLayout.PHASE_ABOVE;
		// (Each line gives way to a token lying in its rows: it is smaller there, or says less.)
		String timer = dayTimerText();
		int left = ClientState.daySecondsLeft();
		int timerColor = left == 0 ? RED : left >= 0 && left <= 10 ? GOLD : 0xFFE0E0E0;
		// The day's timer has the line over the phase, where that is clear. Where it isn't (a small window: the top
		// seat's token reaches down to it), one line says both.
		boolean timerLine = timer != null && clearFor(y - 11, timer, shortTimerText());
		if (timer != null && !timerLine) {
			centreLine(g, y, left >= 0 && left <= 10 ? timerColor : 0xFFD8CCB0, halo, centerText() + "  " + shortTimerText());
		} else {
			centreLine(g, y, 0xFFD8CCB0, halo, centerText());
		}
		String script = state.script();
		if (script != null) {
			// The script's name, where the edition's logo is on the table of the game: only where all of it is clear.
			String name = fit(script, (int) (l.radius() * 1.6 / 0.75f));
			int top = y - (timerLine ? 20 : 9);
			if (font.width(name) * 0.75f / 2 + 1 <= asDrawn.clear(top, top + 7, tokensBefore)) {
				middleText(g, name, l.cx(), top, 0.75f, 0xFFC8A860, halo);
			}
		}
		if (timerLine) {
			centreLine(g, y - 11, timerColor, halo, timer, shortTimerText());
		}
		int marked = Objects.requireNonNullElse(state.aboutToDie(), -1);
		if (marked >= 0) {
			// (As wide as the table is between the tokens at its sides: a long name isn't cut short.)
			int room = Math.max((int) (l.radius() * 1.5), 2 * (int) (l.rx() * 0.85 - l.token() / 2.0) - 6);
			room = Math.max(24, Math.min(room, 2 * asDrawn.clear(y + 11, y + 18, tokensBefore)));
			// (Whom a secret vote marked is the Storyteller's alone to know until dusk: their table says so.)
			String secret = state.markIsSecret() ? " (secret)" : "";
			String whole = "⚖ " + seatName(marked) + " is marked for execution" + secret;
			String shorter = "⚖ " + seatName(marked) + " is marked" + secret;
			String shown = font.width(whole) * 0.75f <= room || font.width(shorter) * 0.75f > room ? whole : shorter;
			middleText(g, fit(shown, (int) (room / 0.75f)), l.cx(), y + 11, 0.75f, MARKED, halo);
		}
	}

	/**
	 * What the town decides together, in a box under the hub as the app's vote is: its two lines, and under them the buttons
	 * of whoever's grimoire this is (see {@link MiddleBox}). Drawn after the seats: on a table too small to leave it room, it
	 * is the tokens that are covered, not what it says.
	 */
	private void drawDeciding(GuiGraphicsExtractor g) {
		TableLayout.Area box = asDrawn.box().area();
		int cx = asDrawn.ring().cx();
		int top = box.y();
		g.fill(box.x(), top, box.x() + box.w(), top + box.h(), 0xD0100C0A);
		g.outline(box.x(), top, box.w(), box.h(), 0xFF6A5030);
		int countdown = deciding.countdown();
		if (countdown > 0 && deciding.alone()) {
			drawLines(g, List.of(String.valueOf(countdown)), cx, top + 3, 2.5f, GOLD, true);
			return;
		}
		String line = deciding.line().whole();
		if (countdown > 0) {
			drawLines(g, List.of(String.valueOf(countdown)), cx, top + 2, 1.5f, GOLD, true);
		} else {
			FirstLine first = firstLine(box);
			g.pose().pushMatrix();
			g.pose().translate(first.x(), line.isEmpty() ? top + (box.h() - 7) / 2 : top + 4);
			g.pose().scale(first.scale(), first.scale());
			g.text(font, fit(deciding.title(), (int) ((box.w() - 6) / first.scale())), 0, 0, GOLD, true);
			g.pose().popMatrix();
		}
		drawLines(g, List.of(fit(deciding.line(), lineRoom(box))), cx, top + TableLayout.BOX_LINE, 0.75f, WHITE, true);
	}

	/** How wide the box's second line may be, in the font's own pixels: it is written smaller. */
	private static int lineRoom(TableLayout.Area box) {
		return (int) ((box.w() - 6) / 0.75f);
	}

	/** What the box in the middle says in its second line, for the mouse over it where that was cut short; else null. */
	private String cutLine(int mx, int my) {
		if (deciding == null || deciding.countdown() > 0 && deciding.alone() || !asDrawn.box().area().holds(mx, my)) {
			return null;
		}
		String whole = deciding.line().whole();
		return font.width(whole) > lineRoom(asDrawn.box().area()) ? whole : null;
	}

	/**
	 * The clock in the middle, like the one in the world: while someone is nominated, the short hand
	 * points at the nominator and the long hand at the nominee. While the votes are counted, the long
	 * hand moves from player to player and stops at each, in step with the server.
	 */
	private void drawClockHands(GuiGraphicsExtractor g, Snapshot.Vote vote) {
		TableLayout.Ring l = asDrawn.ring();
		if (vote != null) {
			TableLayout.SeatSpot nominator = asDrawn.spots().get(vote.nominator());
			if (nominator != null) {
				double a = nominator.angle();
				// The nominator's hand: grey, and nearly as long as the gold one that points at the nominee.
				hand(g, l, l.direction(a), Math.max(8, (int) ((l.reach(a) - l.token() / 2.0 - 6) * 0.9)), SHORT_HAND);
			}
			Double minute = minuteAngle(vote);
			if (minute != null) {
				hand(g, l, l.direction(minute), Math.max(10, (int) (l.reach(minute) - l.token() / 2.0 - 6)), LONG_HAND);
			}
		}
		if (deciding == null && !centreButtons.isEmpty()) {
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
	private Double minuteAngle(Snapshot.Vote vote) {
		Snapshot.Clock clock = vote.clock();
		if (clock == null) {
			TableLayout.SeatSpot nominee = asDrawn.spots().get(vote.nominee());
			return nominee == null ? null : nominee.angle();
		}
		TableLayout.SeatSpot from = asDrawn.spots().get(clock.from());
		TableLayout.SeatSpot to = asDrawn.spots().get(clock.to());
		if (from == null || to == null) {
			return null;
		}
		double a1 = from.angle();
		double a2 = to.angle();
		if (clock.countdown() > 0 || clock.from() == clock.to()) {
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
	private static void hand(GuiGraphicsExtractor g, TableLayout.Ring l, double angle, int length, Identifier picture) {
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

	/** A badge with a number: in green the count the clock reached with this voter, in gold how many point at them. */
	private void countBadge(GuiGraphicsExtractor g, int x, int y, int number, int colour, int edge) {
		String text = String.valueOf(number);
		int w = Math.max(11, font.width(text) + 4);
		g.fill(x, y, x + w, y + 11, colour);
		g.outline(x, y, w, 11, edge);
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

	private void badge(GuiGraphicsExtractor g, int x, int y, String symbol, int color) {
		g.fill(x, y, x + 9, y + 9, color);
		g.outline(x, y, 9, 9, 0xFF000000);
		g.centeredText(font, symbol, x + 5, y + 1, WHITE);
	}

	// ------------------------------------------------------------ tooltips

	/** A token's or note's full label under the mouse; false if the mouse isn't over one. */
	private boolean drawChipTooltip(GuiGraphicsExtractor g, int mx, int my) {
		for (Placed p : placedChips) {
			if (p.under(mx, my)) {
				SeatLook.Chip chip = p.chip();
				List<String> lines = new ArrayList<>();
				lines.add(chip.label());
				String owner = chip.source() == null || chip.source().isBlank() ? null : characterName(chip.source());
				if (owner != null) {
					lines.add("From the " + owner);
				}
				if (chip.marked()) {
					lines.add("Public: everyone sees it");
				}
				drawTooltip(g, lines, mx, my, null, null);
				return true;
			}
		}
		return false;
	}

	private String characterName(String id) {
		for (Snapshot.Character c : state().characters()) {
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
		List<String> hints = seatClick(seat, mx, my, false).hints();
		List<String> lines = new ArrayList<>();
		lines.add(seat.name() + (seat.connected() ? "" : " (offline)"));
		SeatLook look = look(seat);
		if (look.faceDown() && !peeks()) {
			// A token that lies face down says nothing of itself (but to whoever may peek).
			lines.addAll(hints);
			drawTooltip(g, lines, mx, my, null, null);
			return;
		}
		if (!look.label().isEmpty()) {
			lines.add(look.label());
		}
		// The reminders there was no room for beside them.
		List<String> unseen = look.chips().stream().filter(chip -> placedChips.stream().noneMatch(placed -> placed.chip().equals(chip)))
			.map(SeatLook.Chip::label).toList();
		if (!unseen.isEmpty()) {
			lines.addAll(Ui.wrap(String.join(", ", unseen), 190, 4));
		}
		if (!seat.alive()) {
			lines.add(seat.ghost() ? "Dead, has a ghost vote" : "Dead, ghost vote used");
		}
		if (Objects.equals(state().aboutToDie(), id)) {
			lines.add("Marked for execution");
		}
		String where = Houses.whereabouts(state(), seat);
		if (where != null) {
			lines.add(where);
		}
		lines.addAll(hints);
		drawTooltip(g, lines, mx, my, look.character(), look.team());
	}

	/** "Discussion 4:31", "Nominations 1:05", "Nominations: time's up", or null outside the day and while nothing is timed after its execution. */
	protected final String dayTimerText() {
		Snapshot.DayTimer day = state().dayTimer();
		int left = ClientState.daySecondsLeft();
		boolean afterwards = day != null && day.part() == Snapshot.DayTimer.Part.AFTERWARDS;
		if (day == null || afterwards && left < 0) {
			return null;
		}
		String part = switch (day.part()) {
			case DISCUSSION -> "Discussion";
			case NOMINATIONS -> "Nominations";
			case AFTERWARDS -> "Time left";
		};
		if (left < 0) {
			return part;
		}
		return left > 0 ? part + " " + left / 60 + ":" + String.format(Locale.ROOT, "%02d", left % 60) : afterwards ? "Time's up" : part + ": time's up";
	}

	/** With its first letter a capital: "good" as "Good". */
	protected static String capital(String s) {
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	/** "1 hand up", "3 hands up". */
	protected static String handsUp(int hands) {
		return hands + (hands == 1 ? " hand up" : " hands up");
	}

	/** The day's timer in as few words as say it: the time left alone, for where a reminder token is in the way. */
	protected final String shortTimerText() {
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
		Snapshot s = state();
		return switch (s.phase()) {
			case SETUP -> "Setting up";
			case FIRST_NIGHT, NIGHT -> "Night " + s.night();
			case DAY -> "Day " + s.day();
			case ENDED -> "Grimoire reveal";
			case null -> "";
		};
	}

	/** Draws centred lines at a scale (1 = normal size). */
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
		// (Opened anywhere first: how large it is.)
		newMenu.openAt(0, 0, width, height);
		TableLayout.Area at = table().menuAt(newMenu.width(), newMenu.height());
		menu = newMenu.openAt(at.x(), at.y(), width, height);
		menuLetsClicksThrough = true;
	}

	private boolean menuLetsClicksThrough;

	/** Where the "add a reminder token" spot of each seat was drawn this frame: x, y, size. */
	private final Map<Integer, int[]> addSpots = new LinkedHashMap<>();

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
			mouseX = width / 3.0;
			mouseY = height / 4.0;
			openMenu(menuOf(seat.name(), seatMenu(seat)));
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!settling.isOver()) {
			return true;
		}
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
		int button = event.button();
		if (button == LEFT) {
			for (Map.Entry<Integer, int[]> add : addSpots.entrySet()) {
				int[] at = add.getValue();
				Snapshot.Seat seat = seatById(add.getKey());
				if (seat != null && Ui.inside(x, y, at[0], at[1], at[2], at[2])) {
					perform(new Gestures.Does.AddToken(seat.id()));
					return true;
				}
			}
		}
		for (Placed p : placedChips) {
			if (p.under(x, y)) {
				boolean shift = event.hasShiftDown();
				if (changesTokens() && p.chip().theirs()) {
					if (button == RIGHT || shift) {
						chipAltClicked(p.chip(), shift);
					} else if (button == LEFT) {
						dragging = p;
					}
				}
				return true;
			}
		}
		Integer seatId = seatAt(x, y);
		if (seatId != null && canMoveSeats() && button == LEFT) {
			if (asDrawn.spots().get(seatId).onCross(x, y)) {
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
				switch (button) {
					case LEFT -> perform(seatClick(seat, x, y, event.hasShiftDown()).does());
					case RIGHT -> openMenu(menuOf(seat.name(), seatMenu(seat)));
					case MIDDLE -> seatMiddleClicked(seat);
					default -> {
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
			List<? extends Snapshot.Seat> seats = state().seats();
			if (target != null && target != moved) {
				seatMoved(moved, indexOf(seats, target));
			} else if (target != null && seatById(moved) != null) {
				perform(seatClick(seatById(moved), event.x(), event.y(), event.hasShiftDown()).does());
			}
			rebuildWidgets();
			return true;
		}
		if (dragging != null) {
			Integer seat = seatAt(event.x(), event.y());
			SeatLook.Chip chip = dragging.chip();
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
		if (event.input() == InputConstants.KEY_TAB) {
			toggleDrawer();
			return true;
		}
		if (event.input() == InputConstants.KEY_SPACE) {
			// (Noted also while there is nothing for it to do: what comes up while it is held wasn't what it was pressed for.)
			Runnable press = menu == null ? spaceBar() : null;
			boolean presses = spaceBar.presses(built, press != null && spaceBarIsReady());
			if (press != null) {
				if (presses) {
					press.run();
				}
				return true;
			}
		}
		if (menu == null) {
			if (hotkey(event.input())) {
				return true;
			}
			if (ClocktowerClient.isGrimoireKey(event)) {
				// The key that opens the grimoire closes it again, sheets and all: once it has been let go and pressed
				// again (held down a moment too long as it opened, it repeats).
				if (grimoireKey.closes()) {
					leave();
				}
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		grimoireKey.released(event);
		spaceBar.released(event);
		return super.keyReleased(event);
	}

	/** Esc: an open menu closes first, then a sheet lying over the table (the characters, a night order...), then the grimoire. */
	@Override
	public final void onClose() {
		if (menu != null) {
			menu = null;
		} else if (hasSheets() && !tabsHidden() && tabs.closeSheets()) {
			relayout();
		} else {
			leave();
		}
	}

	/** The way out of this grimoire: back to the world. (One opened from another screen goes back to that.) */
	protected void leave() {
		super.onClose();
	}

	/** The seat there, as the table was last drawn; null for none, and before anything has been drawn. */
	private Integer seatAt(double x, double y) {
		return asDrawn == null ? null : asDrawn.seatAt(x, y);
	}

	protected final Snapshot.Seat seatById(int seatId) {
		for (Snapshot.Seat seat : state().seats()) {
			if (seat.id() == seatId) {
				return seat;
			}
		}
		return null;
	}

	protected final String seatName(int seatId) {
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
