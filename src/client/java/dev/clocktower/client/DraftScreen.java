package dev.clocktower.client;

import dev.clocktower.action.Action;
import dev.clocktower.client.ui.ClickButton;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.grimoire.Draft;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

/**
 * A message being put together on a screen: the Storyteller's for a player, or a player's answer to the Storyteller. Both
 * have what is in it so far, in boxes (a click takes one out, the bin all of them); signs to put in it, a nod, a number,
 * Good and Evil; and a player, a character or any words.
 *
 * <p>What is sent stays on the screen until the server has taken it ({@link #taken}): if it is refused, nothing is lost, and
 * the reason is written over the buttons.
 */
abstract class DraftScreen extends BoxScreen {
	/** A window this tall has the signs half as large again, in two rows as in the app, and a line more of everything. */
	private static final int TALL = 300;
	private static final int LINE_H = CardLook.BOX_H + 2;
	private static final int GAP = 3;
	private static final int BIN = 18;
	/** How long the same message isn't sent again while the server's answer is on its way: a double click sends one. */
	private static final long AGAIN_MILLIS = 1000;

	/** Things to show or answer with: what is written under the sign, its sprite and its tint, and the word it stands for. */
	private record Quick(String words, String sprite, int tint, String word) {
		Quick(String words, String sprite, String word) {
			this(words, sprite, Ui.WHITE, word);
		}
	}

	private static final List<Quick> QUICK = List.of(new Quick("Got it", "q_thumb_up", "Got it"), new Quick("Yes", "q_yes", "Yes"),
		new Quick("No", "q_no", "No"), new Quick("Good", "q_thumb_up", 0xFF7FB4FF, "Good"), new Quick("Evil", "q_thumb_down", 0xFFFF7A6A, "Evil"),
		new Quick("Zero", "q_0", "0"), new Quick("One", "q_1", "1"), new Quick("Two", "q_2", "2"), new Quick("Three", "q_3", "3"),
		new Quick("Four", "q_4", "4"), new Quick("Five", "q_5", "5"));

	protected int left;
	protected int w;
	/** What became of the last thing sent; "" for nothing to say. */
	private String note = "";
	private boolean refused;
	/** The screen whose message or answer is on its way, until the server has taken it; and what it had last said before. */
	private static DraftScreen sending;
	private static ClientState.LogLine saidBefore;
	private static long sentAt;
	/** Where the boxes are, how many lines of them there is room for, and which of them are seen. */
	private int boxesY;
	private int boxesX;
	private int boxLines;
	private final Lines lines = new Lines();
	private int laidOut = -1;
	private final GrimoireKey grimoireKey = new GrimoireKey();

	protected DraftScreen(Screen parent, String title) {
		super(parent, title);
	}

	// ------------------------------------------------------------ what each side says

	/** What has been put together so far. */
	protected abstract Draft draft();

	protected abstract void draft(Draft draft);

	/** The message as it goes to the server. */
	protected abstract Action toSend();

	/** What the line of boxes says once it has been sent. */
	protected abstract String sentWords();

	/** What it says with nothing in it. */
	protected abstract String emptyWords();

	/** Whether there is still someone to put it together for. */
	protected abstract boolean wanted();

	/** Places everything, while there is: {@link #left} and {@link #w} are the room across. */
	protected abstract void layOut();

	// ------------------------------------------------------------ the screen

	protected final boolean tall() {
		return height >= TALL;
	}

	@Override
	protected final void init() {
		Icons.refresh();
		laidOut = ClientState.version();
		w = Math.min(width - 16, 720);
		left = (width - w) / 2;
		if (wanted()) {
			layOut();
		}
	}

	@Override
	protected final boolean isOverTheGrimoire() {
		return false;
	}

	@Override
	public final void added() {
		super.added();
		grimoireKey.shown();
	}

	@Override
	public void tick() {
		super.tick();
		if (!wanted()) {
			onClose();
			return;
		}
		ClientState.LogLine last = ClientState.lastLine();
		if (sending == this && last != null && last != saidBefore && last.kind().equals("error")) {
			sending = null;
			refused = true;
			note = last.text();
		}
		if (ClientState.version() != laidOut) {
			rebuildWidgets();
		}
	}

	/** The server has taken what was sent: the next one begins empty. (Whatever is open by then.) */
	static void taken() {
		if (sending != null) {
			DraftScreen sent = sending;
			sending = null;
			sent.note = sent.sentWords();
			sent.draft(Draft.EMPTY);
			sent.rebuildWidgets();
		}
	}

	/** Something new has come from the other side: what is said of the last thing sent is old by now. */
	protected final void forgetNote() {
		if (!refused) {
			note = "";
		}
	}

	protected final void send() {
		long now = System.currentTimeMillis();
		if (draft().isEmpty() || sending == this && now - sentAt < AGAIN_MILLIS) {
			return;
		}
		saidBefore = ClientState.lastLine();
		sending = this;
		sentAt = now;
		refused = false;
		note = "";
		ClientState.send(toSend());
	}

	protected final void change(Draft next) {
		if (next.pieces() > draft().pieces()) {
			// (What was added is in view.)
			lines.toEnd();
		}
		draft(next);
		refused = false;
		note = "";
		rebuildWidgets();
	}

	protected final void add(Shown piece) {
		change(draft().with(piece));
	}

	// ------------------------------------------------------------ the boxes

	/** How tall so many lines of boxes are, with their frame. */
	protected static int boxesHeight(int lines) {
		return lines * LINE_H + 4;
	}

	/** What is in the message, in lines of boxes from {@code x} on to the right edge, and the bin at the end of them. */
	protected final void addBoxes(int x, int y, int roomFor) {
		boxesX = x;
		boxesY = y;
		boxLines = roomFor;
		int room = left + w - x - BIN - 6;
		List<CardLook.Box> boxes = boxes();
		int[] lineOf = new int[boxes.size()];
		int line = 0;
		int at = 0;
		for (int i = 0; i < boxes.size(); i++) {
			CardLook.Box box = boxes.get(i);
			box.setWidth(Math.min(room, box.getWidth()));
			if (at > 0 && at + box.getWidth() > room) {
				line++;
				at = 0;
			}
			lineOf[i] = line;
			box.setX(x + 3 + at);
			at += box.getWidth() + GAP;
		}
		lines.show(line + 1, roomFor);
		for (int i = 0; i < boxes.size(); i++) {
			CardLook.Box box = boxes.get(i);
			box.setY(y + 3 + (lineOf[i] - lines.first()) * LINE_H);
			box.visible = lineOf[i] >= lines.first() && lineOf[i] < lines.first() + lines.seen();
			addRenderableWidget(box);
		}
		if (!boxes.isEmpty()) {
			addSign(left + w - BIN - 1, y + 2, new SignLook("", "q_bin", Ui.WHITE, "Empty the message", () -> change(Draft.EMPTY)));
		}
	}

	private List<CardLook.Box> boxes() {
		List<CardLook.Box> boxes = new ArrayList<>();
		List<NightCard> cards = draft().cards();
		for (int c = 0; c < cards.size(); c++) {
			NightCard card = cards.get(c);
			int index = c;
			if (!card.title().isEmpty()) {
				boxes.add(CardLook.Box.of(card, () -> change(draft().withoutCard(index))));
			}
			for (int p = 0; p < card.items().size(); p++) {
				int piece = p;
				boxes.add(CardLook.Box.of(card.items().get(p), () -> change(draft().without(index, piece))));
			}
		}
		return boxes;
	}

	/** The wheel over the boxes: a line up or down. */
	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (Ui.inside(x, y, boxesX, boxesY, left + w - boxesX, boxesHeight(boxLines)) && lines.wheel(scrollY)) {
			rebuildWidgets();
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	/** Lines of which only some are seen at a time: which is the first of those, and whether there are more either way. */
	protected static final class Lines {
		private int first;
		private int seen;
		private int all;

		/** There are this many, with room for so many of them: they stay where they were scrolled to, as far as they reach. */
		void show(int lines, int room) {
			all = lines;
			seen = Math.min(room, lines);
			first = Math.clamp(first, 0, all - seen);
		}

		void toEnd() {
			first = Integer.MAX_VALUE;
		}

		int first() {
			return first;
		}

		int seen() {
			return seen;
		}

		/** The wheel: a line up or down. Nothing where all of them are seen. */
		boolean wheel(double scrollY) {
			first = Math.clamp(first - (int) Math.signum(scrollY), 0, all - seen);
			return all > seen;
		}

		String arrows() {
			return (first > 0 ? "▲" : "") + (first + seen < all ? "▼" : "");
		}
	}

	/** Everything on the screen; what a screen writes on it itself comes after. */
	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0xD0080810);
		if (wanted()) {
			drawBoxes(g);
			super.extractRenderState(g, mx, my, delta);
			drawRefusal(g);
		}
	}

	/** The frame of the boxes, what it says with none in it, and that there are more lines than are seen. */
	private void drawBoxes(GuiGraphicsExtractor g) {
		int h = boxesHeight(boxLines);
		int right = left + w;
		g.fill(boxesX, boxesY, right, boxesY + h, 0x70000000);
		g.outline(boxesX, boxesY, right - boxesX, h, 0xFF4A4048);
		if (draft().isEmpty()) {
			g.text(font, Ui.fit(note.isEmpty() ? emptyWords() : note, right - boxesX - 12), boxesX + 6, boxesY + 7, Ui.TEXT_DIM, false);
		}
		Ui.centred(g, lines.arrows(), right - BIN / 2 - 1, boxesY + BIN + 4, 0.75f, Ui.GREY, false);
	}

	/** Why the server didn't take the last thing sent: over the buttons, until something is changed. */
	private void drawRefusal(GuiGraphicsExtractor g) {
		if (refused) {
			String why = Ui.fit(note, w - 8);
			int half = font.width(why) / 2 + 4;
			g.fill(width / 2 - half, height - 39, width / 2 + half, height - 27, 0xF0180808);
			g.centeredText(font, why, width / 2, height - 37, GrimoireScreen.RED);
		}
	}

	// ------------------------------------------------------------ the signs

	/** A sign: what is written under it, its sprite and its tint, what it says under the mouse, and what a click does. */
	protected record SignLook(String words, String sprite, int tint, String tip, Runnable onPress) {
	}

	/** Rows of signs, all of one height: each as wide as its words, and at least {@code least}. */
	protected record SignRows(List<List<SignLook>> rows, int least, int h, float scale) {
		private static final int BETWEEN = 2;

		int height() {
			return rows.size() * h + (rows.size() - 1) * BETWEEN;
		}

		private int width(SignLook sign) {
			return Math.max(least, (int) Math.ceil(Ui.font().width(sign.words()) * scale) + 4);
		}

		private int width(List<SignLook> row) {
			return row.stream().mapToInt(this::width).sum() + (row.size() - 1) * BETWEEN;
		}

		boolean fits(int room) {
			return rows.stream().allMatch(row -> width(row) <= room);
		}
	}

	private static final int LARGE = 38;
	private static final int LARGE_H = 36;
	private static final int SMALL = 26;
	private static final int SMALLEST = 22;

	/**
	 * The signs everyone has, then this player's own, then the ways to add something: in a tall window large and in two
	 * rows; else in one row, if they fit when all of them give way a little; else in two.
	 */
	protected final SignRows signs(List<SignLook> own) {
		List<SignLook> usual = QUICK.stream().map(quick -> new SignLook(quick.words(), quick.sprite(), quick.tint(), null, () -> add(Shown.word(quick.word())))).toList();
		List<SignLook> rest = Stream.concat(own.stream(), adding().stream()).toList();
		SignRows large = new SignRows(List.of(usual, rest), LARGE, LARGE_H, 0.75f);
		if (tall() && large.fits(w)) {
			return large;
		}
		List<SignLook> all = Stream.concat(usual.stream(), rest.stream()).toList();
		return Stream.of(List.of(all), List.of(usual, rest)).flatMap(rows -> Stream.iterate(SMALL, least -> least >= SMALLEST, least -> least - 1)
			.map(least -> new SignRows(rows, least, SMALL, 0.5f))).filter(rows -> rows.fits(w)).findFirst()
			.orElseGet(() -> new SignRows(List.of(usual, rest), SMALLEST, SMALL, 0.5f));
	}

	private List<SignLook> adding() {
		return List.of(new SignLook("Player", "q_player", Ui.WHITE, "Add a player", () -> choosePlayer(seat -> add(Shown.player(seat)))),
			new SignLook("Character", "q_character", Ui.WHITE, "Add a character", () -> chooseCharacter("A character", picked -> add(Shown.character(picked)))),
			new SignLook("Custom", "q_custom", Ui.WHITE, "Add any words", () -> minecraft.setScreenAndShow(
				new TextScreen(this, "In your own words", "", "", Shown.WORD_LIMIT, words -> add(Shown.word(words))))));
	}

	protected final void addSigns(SignRows signs, int y) {
		for (List<SignLook> row : signs.rows()) {
			int x = left + (w - signs.width(row)) / 2;
			for (SignLook look : row) {
				addRenderableWidget(new Sign(x, y, signs.width(look), signs.h(), look, signs.scale()));
				x += signs.width(look) + SignRows.BETWEEN;
			}
			y += signs.h() + SignRows.BETWEEN;
		}
	}

	/** One sign by itself, with no words under it. */
	protected final void addSign(int x, int y, SignLook look) {
		addRenderableWidget(new Sign(x, y, BIN, BIN - 1, look, 1f));
	}

	/** Asks for a player: by a click on them at the table. */
	protected final void choosePlayer(Consumer<Snapshot.Seat> then) {
		minecraft.setScreenAndShow(ChoosePlayerScreen.one(this, this::wanted, then));
	}

	protected final void chooseCharacter(String title, Consumer<Snapshot.Character> then) {
		minecraft.setScreenAndShow(new PickerScreen(this, title, PickerScreen.characters(ClientState.state()), picked -> then.accept(picked.character())));
	}

	/** A sign to click, with what it is in small letters under it: a thumb, a die, "Player"... */
	private static final class Sign extends ClickButton {
		private final SignLook look;
		private final float scale;

		Sign(int x, int y, int w, int h, SignLook look, float scale) {
			super(x, y, w, h, look.words().isEmpty() ? look.tip() : look.words(), look.onPress());
			this.look = look;
			this.scale = scale;
			if (look.tip() != null) {
				tip(look.tip());
			}
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			if (isHoveredOrFocused()) {
				g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0x40FFFFFF);
			}
			int size = getHeight() >= LARGE_H ? 24 : 16;
			boolean alone = look.words().isEmpty();
			Ui.sprite(g, look.sprite(), getX() + (getWidth() - size) / 2, getY() + (alone ? (getHeight() - size) / 2 : 1), size, size, look.tint());
			if (!alone) {
				Ui.centred(g, look.words(), getX() + getWidth() / 2, getY() + size + 3, scale, Ui.TEXT, false);
			}
		}
	}

	/**
	 * Something only one character brings, to click: its words, whose icon it has (null for the Grimoire's book), and whether
	 * it is in the message already.
	 */
	protected record Special(String words, Snapshot.Character character, boolean lit, Runnable onPress) {
	}

	/** One of those as a button: its words in orange, with the icon before them. */
	protected static final class SpecialButton extends ClickButton {
		static final int H = 18;
		private static final float SCALE = 0.75f;
		private static final int PICTURE = 12;

		private final Special special;

		SpecialButton(int x, int y, int w, Special special) {
			super(x, y, w, H, special.words(), special.onPress());
			this.special = special;
			if (width(special) > w) {
				tip(special.words());
			}
		}

		/** How wide it is with all of its words. */
		static int width(Special special) {
			return (int) Math.ceil(Ui.font().width(special.words()) * SCALE) + PICTURE + 12;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			int x = getX();
			int y = getY();
			g.fill(x, y, x + getWidth(), y + H, special.lit() ? CardLook.SPECIAL : 0xFF3A2414);
			g.outline(x, y, getWidth(), H, isHoveredOrFocused() ? Ui.WHITE : CardLook.brighter(CardLook.SPECIAL));
			if (special.character() == null) {
				Ui.sprite(g, "q_grimoire", x + 3, y + 1, 16, 16);
			} else {
				Icons.draw(g, special.character(), Icons.usualTeam(special.character()), x + 4, y + 3, PICTURE, Ui.WHITE);
			}
			int room = getWidth() - PICTURE - 10;
			Ui.centred(g, Ui.fit(special.words(), (int) (room / SCALE)), x + PICTURE + 6 + room / 2, y + 6, SCALE, Ui.WHITE, true);
		}
	}

	/** These in a line in the middle: each as wide as its words, and where they don't fit the longest give way. */
	protected final void addSpecials(int y, List<Special> specials) {
		int gaps = (specials.size() - 1) * GAP;
		int[] widths = Ui.givingWay(specials.stream().mapToInt(SpecialButton::width).toArray(), w - gaps);
		int x = left + (w - Arrays.stream(widths).sum() - gaps) / 2;
		for (int i = 0; i < widths.length; i++) {
			addRenderableWidget(new SpecialButton(x, y, widths[i], specials.get(i)));
			x += widths[i] + GAP;
		}
	}

	/** The buttons at the foot, in the middle: the first is what the screen is for. */
	protected final void addButtons(List<CtButton> buttons) {
		int x = width / 2 - (buttons.size() * 104 - 4) / 2;
		for (CtButton button : buttons) {
			button.setX(x);
			addRenderableWidget(button);
			x += 104;
		}
	}

	protected final CtButton footButton(String label, Runnable onPress) {
		return new CtButton(0, height - 24, 100, 20, label, onPress);
	}

	/** Esc, and the key that opens the grimoire: back to where this was opened from. */
	@Override
	public final boolean keyPressed(KeyEvent event) {
		if (ClocktowerClient.isGrimoireKey(event)) {
			if (grimoireKey.closes()) {
				onClose();
			}
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public final boolean keyReleased(KeyEvent event) {
		grimoireKey.released(event);
		return super.keyReleased(event);
	}
}
