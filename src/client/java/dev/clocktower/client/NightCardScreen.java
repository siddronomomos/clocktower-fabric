package dev.clocktower.client;

import dev.clocktower.action.Action;
import dev.clocktower.client.ui.ClickButton;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.PieceKind;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * The night card the Storyteller shows a player they have woken: a message being put together.
 * <ul>
 *   <li>the <em>message</em> along the top: the card, then everything added to it, in order. Clicking a box takes it
 *       off again; the bin empties the message.</li>
 *   <li>in gold, what the night sheet says to do with this character tonight.</li>
 *   <li>things to show: Got it, Yes, No, Good, Evil, a number; and a player, a character, or any words.</li>
 *   <li>the cards. Picking one puts it in the message and fills in what the grimoire already knows: "This is the
 *       Demon" brings the Demon, "These are your Minions" the Minions, "You are" the player's own alignment and
 *       character; "This player is" asks for a player and a character, "This character selected you" for a
 *       character.</li>
 * </ul>
 * A "You are" card is also how a player learns of a character or alignment the Storyteller changed quietly.
 */
final class NightCardScreen extends BoxScreen {
	/** The cards, in the order they are laid out: id, the colour of its back, and the sign drawn large on it. */
	private static final String[][] CARDS = {
		{"use_your_ability", "8A5A3A", "?"}, {"make_a_choice", "8A5A3A", "⚖"}, {"not_in_play", "3A6EA8", "✗"},
		{"this_is_the_demon", "A83A3A", "☠"}, {"these_are_your_minions", "A83A3A", "♟"}, {"you_are", "7A4AA0", "☺"},
		{"this_player_is", "7A4AA0", "☞"}, {"this_character_selected_you", "3F8A4A", "✋"}};
	/** Things to show: what it says under the sign, its sprite, its tint, and the word that is sent. */
	private static final String[][] QUICK = {
		{"Got it", "q_thumb_up", "FFFFFF", "Got it"}, {"Yes", "q_yes", "FFFFFF", "Yes"}, {"No", "q_no", "FFFFFF", "No"},
		{"Good", "q_thumb_up", "7FB4FF", "Good"}, {"Evil", "q_thumb_down", "FF7A6A", "Evil"},
		{"Zero", "q_0", "FFFFFF", "0"}, {"One", "q_1", "FFFFFF", "1"}, {"Two", "q_2", "FFFFFF", "2"},
		{"Three", "q_3", "FFFFFF", "3"}, {"Four", "q_4", "FFFFFF", "4"}, {"Five", "q_5", "FFFFFF", "5"}};
	private static final int SIGN = 26;
	private static final int BOX_H = 16;
	private static final int GOOD = 0xFF3A6EA8;
	private static final int EVIL = 0xFFA83A3A;
	private static final int PLAIN = 0xFF3C3A46;

	/**
	 * Something in the message: a player (their seat), a character (its id) or a word.
	 *
	 * @param filledIn true if the card put it there itself (it goes again when another card is picked)
	 */
	private record Piece(PieceKind kind, String value, String label, boolean filledIn) {
	}

	/** A card of one of tonight's messages, and who sent it. */
	private record Said(Snapshot.NightMessage.From from, Snapshot.NightCard card) {
	}

	/** The seat being shown the card. */
	private final int seat;
	private String card;
	private final List<Piece> pieces = new ArrayList<>();
	private String note = "";
	/** How many answers had come when this was last drawn; -1 before that. */
	private int seenAnswers = -1;
	private List<String> reminder = List.of();
	private int queueY;
	private int queueX;
	private int historyY;
	private int historyLines;
	private int lastVersion = -1;

	private NightCardScreen(Screen parent, int seat) {
		super(parent, "Night card");
		this.seat = seat;
	}

	/** The Storyteller's card for the player in this seat. */
	static NightCardScreen forStoryteller(Screen parent, int seat) {
		return new NightCardScreen(parent, seat);
	}

	/**
	 * The Storyteller's card for a player with its message begun: a card, and what the night helper would put on it. The
	 * Storyteller changes what they like before sending it.
	 */
	static NightCardScreen forStoryteller(Screen parent, int seat, String card, List<Snapshot.Shown> parts) {
		NightCardScreen screen = new NightCardScreen(parent, seat);
		screen.card = card;
		for (Snapshot.Shown part : parts) {
			screen.pieces.add(new Piece(part.kind(), part.value(), part.label(), false));
		}
		return screen;
	}

	// ------------------------------------------------------------ what the state says

	private static Snapshot.Character scriptCharacter(String id) {
		for (Snapshot.Character c : ClientState.state().characters()) {
			if (id.equals(c.id())) {
				return c;
			}
		}
		return null;
	}

	/** Tonight's cards and answers, oldest first. */
	private List<Said> exchange() {
		Snapshot.Seat theirs = ClientState.seat(seat);
		List<Snapshot.NightMessage> messages = theirs == null ? List.of() : theirs.exchange();
		return messages.stream().flatMap(message -> message.cards().stream().map(card -> new Said(message.from(), card))).toList();
	}

	/** What the night sheet says to do with this player's character tonight; nothing by day, or if they have no line. */
	private String instruction() {
		for (Snapshot.SheetStep step : ClientState.state().nightSheet()) {
			if (step.seat() == seat && step.kind() == NightStep.Kind.CHARACTER) {
				return step.reminder() == null ? "" : step.reminder();
			}
		}
		return "";
	}

	private static String cardTitle(String id) {
		return InfoCard.byId(id).map(InfoCard::title).orElse("");
	}

	private static String[] cardLook(String id) {
		for (String[] c : CARDS) {
			if (c[0].equals(id)) {
				return c;
			}
		}
		return new String[] {id, "8A5A3A", "✉"};
	}

	/** The colour of a box: a player by their alignment in the grimoire, a character by its type, Good and Evil by name. */
	private int colourOf(PieceKind kind, String value) {
		return switch (kind) {
			case PLAYER -> {
				Snapshot.Seat s = ClientState.seat(parse(value));
				Team team = s == null ? null : s.team();
				yield team == Team.EVIL ? EVIL : team == Team.GOOD ? GOOD : PLAIN;
			}
			case CHARACTER -> {
				Snapshot.Character c = scriptCharacter(value);
				yield switch (c == null ? null : c.type()) {
					case TOWNSFOLK -> GOOD;
					case OUTSIDER -> 0xFF3A8FA8;
					case MINION -> 0xFFB0562A;
					case DEMON -> EVIL;
					case TRAVELLER -> 0xFF7A4AA0;
					case null, default -> 0xFF8A6A1A;
				};
			}
			case WORD, GRIMOIRE -> value.equalsIgnoreCase("good") ? GOOD : value.equalsIgnoreCase("evil") ? EVIL : PLAIN;
		};
	}

	/** The character whose icon goes in a box; null if the box has none. */
	private static Snapshot.Character characterOn(PieceKind kind, String value) {
		return kind == PieceKind.CHARACTER ? scriptCharacter(value) : null;
	}

	private static int parse(String number) {
		try {
			return Integer.parseInt(number);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	// ------------------------------------------------------------ layout

	@Override
	protected void init() {
		Icons.refresh();
		lastVersion = ClientState.version();
		int w = Math.min(width - 16, 720);
		int left = (width - w) / 2;
		int bottom = height - 28;
		int signs = QUICK.length + 3;
		// With room, the signs are drawn half as large again, in two rows as in the app.
		boolean roomy = height >= 300 && QUICK.length * 38 + (QUICK.length - 1) * 2 <= w;
		int sw = roomy ? 38 : SIGN;
		int sh = roomy ? 36 : SIGN;
		boolean oneRow = !roomy && signs * sw + (signs - 1) * 2 <= w;
		int y = 22;

		// The message being put together: its boxes, and the bin.
		queueY = y;
		queueX = left + font.width("Message:") + 6;
		int x = queueX;
		int maxBox = Math.max(40, (w - (queueX - left) - 22) / Math.max(1, pieces.size() + (card == null ? 0 : 1)));
		if (card != null) {
			String[] look = cardLook(card);
			Box box = new Box(x, y, Math.min(maxBox, boxWidth(cardTitle(card), false)), cardTitle(card), 0xFF000000 | Integer.parseInt(look[1], 16), null,
				() -> pickCard(card));
			addRenderableWidget(box);
			x += box.getWidth() + 3;
		}
		for (Piece piece : List.copyOf(pieces)) {
			Snapshot.Character character = characterOn(piece.kind(), piece.value());
			Box box = new Box(x, y, Math.min(maxBox, boxWidth(piece.label(), character != null)), piece.label(), colourOf(piece.kind(), piece.value()),
				character, () -> {
					pieces.remove(piece);
					note = "";
					rebuildWidgets();
				});
			addRenderableWidget(box);
			x += box.getWidth() + 3;
		}
		if (card != null || !pieces.isEmpty()) {
			addRenderableWidget(new Sign(left + w - 18, y - 1, 18, 18, "q_bin", "", Ui.WHITE, this::clear).saying("Empty the message"));
		}
		y += BOX_H + 4;

		// The night sheet marks the words to point at with stars (*KNOW*): they are capitals already.
		reminder = wrap(EdgeTabs.reminderText(instruction()), w);
		y += reminder.size() * (font.lineHeight + 1) + (reminder.isEmpty() ? 0 : 3);

		// Things to show, then the three ways to add something of one's own.
		int firstRow = oneRow ? signs : QUICK.length;
		x = left + (w - (firstRow * sw + (firstRow - 1) * 2)) / 2;
		for (String[] quick : QUICK) {
			addRenderableWidget(new Sign(x, y, sw, sh, quick[1], quick[0], 0xFF000000 | Integer.parseInt(quick[2], 16),
				() -> add(new Piece(PieceKind.WORD, quick[3], quick[3], false))));
			x += sw + 2;
		}
		if (!oneRow) {
			y += sh + 2;
			x = left + (w - (3 * (sw + 8) + 2 * 2)) / 2;
		}
		int addW = oneRow ? sw : sw + 8;
		addRenderableWidget(new Sign(x, y, addW, sh, "q_player", "Player", Ui.WHITE, () -> pickPlayer(this::addPlayer)).saying("Add a player"));
		x += addW + 2;
		addRenderableWidget(new Sign(x, y, addW, sh, "q_character", oneRow ? "Char." : "Character", Ui.WHITE,
			() -> pickCharacter("A character", this::addCharacter)).saying("Add a character"));
		x += addW + 2;
		addRenderableWidget(new Sign(x, y, addW, sh, "q_custom", "Custom", Ui.WHITE, () -> minecraft.setScreenAndShow(new TextScreen(this,
			"On the card", "Any words", "", text -> add(new Piece(PieceKind.WORD, text, text, false))))).saying("Add any words"));
		y += sh + 4;

		// The cards; under them, as many lines of tonight's exchange as fit.
		int cw = Math.min(84, (w - (CARDS.length - 1) * 4) / CARDS.length);
		int ch = Math.max(30, Math.min(cw * 4 / 3, bottom - y - 14));
		x = left + (w - (CARDS.length * cw + (CARDS.length - 1) * 4)) / 2;
		for (String[] c : CARDS) {
			addRenderableWidget(new CardButton(x, y, cw, ch, c[0], cardTitle(c[0]), 0xFF000000 | Integer.parseInt(c[1], 16), c[2]));
			x += cw + 4;
		}
		y += ch + 4;
		historyY = y;
		historyLines = Math.max(0, Math.min(4, (bottom - y) / 10));

		int by = height - 24;
		Snapshot.Seat theirs = ClientState.seat(seat);
		boolean awake = theirs != null && theirs.awake();
		int count = awake ? 3 : 2;
		int bx = width / 2 - (count * 104 - 4) / 2;
		addRenderableWidget(new CtButton(bx, by, 100, 20, "Send", this::send).style(CtButton.Style.PRIMARY));
		bx += 104;
		if (awake) {
			addRenderableWidget(new CtButton(bx, by, 100, 20, "Put to sleep", () -> {
				ClientState.send(new Action.Sleep(seat));
				onClose();
			}));
			bx += 104;
		}
		addRenderableWidget(new CtButton(bx, by, 100, 20, "Back", this::onClose));
	}

	private int boxWidth(String label, boolean icon) {
		return font.width(label) + 8 + (icon ? 12 : 0);
	}

	// ------------------------------------------------------------ putting the message together

	private void add(Piece piece) {
		pieces.add(piece);
		note = "";
		rebuildWidgets();
	}

	private void addPlayer(Snapshot.Seat player) {
		add(new Piece(PieceKind.PLAYER, String.valueOf(player.id()), player.name(), false));
	}

	private void addCharacter(PickerScreen.Option option) {
		add(new Piece(PieceKind.CHARACTER, option.id(), option.label(), false));
	}

	private void clear() {
		pieces.clear();
		card = null;
		note = "";
		rebuildWidgets();
	}

	/**
	 * A card is picked (or, picked again, put back). It goes in the message, with what the grimoire can fill in for
	 * it; what an earlier card filled in goes.
	 */
	private void pickCard(String id) {
		pieces.removeIf(Piece::filledIn);
		note = "";
		if (id.equals(card)) {
			card = null;
			rebuildWidgets();
			return;
		}
		card = id;
		switch (id) {
			case "this_is_the_demon" -> seatsOfType(CharacterType.DEMON).forEach(this::fillInPlayer);
			case "these_are_your_minions" -> seatsOfType(CharacterType.MINION).forEach(this::fillInPlayer);
			case "you_are" -> {
				Snapshot.Seat s = ClientState.seat(seat);
				Team team = s == null ? null : s.sideToTell();
				if (team != null) {
					String word = GrimoireScreen.capital(team.displayName());
					pieces.add(new Piece(PieceKind.WORD, word, word, true));
				}
				Snapshot.Character character = s == null ? null : s.character();
				if (character != null) {
					pieces.add(new Piece(PieceKind.CHARACTER, character.id(), character.name(), true));
				}
			}
			case "this_player_is" -> {
				rebuildWidgets();
				pickPlayer(player -> {
					addPlayer(player);
					pickCharacter(player.name() + " is…", this::addCharacter);
				});
				return;
			}
			case "this_character_selected_you" -> {
				rebuildWidgets();
				pickCharacter("This character selected you…", this::addCharacter);
				return;
			}
			default -> {
			}
		}
		rebuildWidgets();
	}

	private List<? extends Snapshot.Seat> seatsOfType(CharacterType type) {
		return ClientState.state().seats().stream().filter(s -> s.character() != null && s.character().type() == type).toList();
	}

	private void fillInPlayer(Snapshot.Seat s) {
		pieces.add(new Piece(PieceKind.PLAYER, String.valueOf(s.id()), s.name(), true));
	}

	/** Asks for a player: by a click on them at the table. */
	private void pickPlayer(Consumer<Snapshot.Seat> then) {
		minecraft.setScreenAndShow(ChoosePlayerScreen.one(this, () -> true, then));
	}

	private void pickCharacter(String title, Consumer<PickerScreen.Option> then) {
		List<PickerScreen.Option> options = ClientState.state().characters().stream()
			.map(c -> PickerScreen.Option.character(c, c.ability()))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, title, options, then));
	}

	/** Sends the message to the player. */
	private void send() {
		if (card == null && pieces.isEmpty()) {
			note = "Pick a card, or add something to show.";
			return;
		}
		List<Action.CardItem> items = pieces.stream().map(piece -> Action.CardItem.of(piece.kind(), piece.value())).toList();
		ClientState.send(Action.SendMessage.to(seat, new Action.Card(card == null ? "" : card, items)));
		note = "Sent to " + ClientState.seatName(seat) + ".";
		pieces.clear();
		card = null;
		rebuildWidgets();
	}

	private List<String> wrap(String text, int maxWidth) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.trim().split("\\s+")) {
			if (word.isEmpty()) {
				continue;
			}
			String candidate = line.isEmpty() ? word : line + " " + word;
			if (font.width(candidate) > maxWidth && !line.isEmpty()) {
				lines.add(line.toString());
				line.setLength(0);
				line.append(word);
			} else {
				line.setLength(0);
				line.append(candidate);
			}
		}
		if (!line.isEmpty()) {
			lines.add(line.toString());
		}
		return lines;
	}

	// ------------------------------------------------------------ drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		if (ClientState.version() != lastVersion) {
			// An answer, or day, has come: lay the screen out again.
			rebuildWidgets();
		}
		g.fill(0, 0, width, height, 0xD0080810);
		int w = Math.min(width - 16, 720);
		int left = (width - w) / 2;
		List<Said> exchange = exchange();
		// They have answered: "Sent" was about the card before that.
		int answers = (int) exchange.stream().filter(entry -> entry.from() == Snapshot.NightMessage.From.PLAYER).count();
		if (answers != seenAnswers) {
			if (seenAnswers >= 0 && answers > seenAnswers) {
				note = "";
			}
			seenAnswers = answers;
		}
		Snapshot.Seat s = ClientState.seat(seat);
		Snapshot.Character character = s == null ? null : s.character();
		String who = "Wake " + ClientState.seatName(seat) + (character == null ? "" : "  (" + character.name() + ")");
		g.centeredText(font, Ui.fit(who, width - 20), width / 2, 8, Ui.WHITE);
		int y = queueY + BOX_H + 4;
		for (String line : reminder) {
			g.centeredText(font, line, width / 2, y, Ui.GOLD);
			y += font.lineHeight + 1;
		}
		g.text(font, "Message:", left, queueY + 4, Ui.TEXT, false);
		if (card == null && pieces.isEmpty() && !note.isEmpty()) {
			g.text(font, Ui.fit(note, w - (queueX - left)), queueX, queueY + 4, Ui.TEXT_DIM, false);
		}
		// Tonight so far, newest last.
		int from = Math.max(0, exchange.size() - historyLines);
		y = historyY;
		for (Said entry : exchange.subList(from, exchange.size())) {
			boolean theirs = entry.from() == Snapshot.NightMessage.From.PLAYER;
			String said = (theirs ? ClientState.seatName(seat) + " answered: " : "Shown: ") + entry.card().words();
			g.centeredText(font, Ui.fit(said, w), width / 2, y, theirs ? 0xFF9FE0A0 : Ui.TEXT_DIM);
			y += 10;
		}
		super.extractRenderState(g, mx, my, delta);
	}

	private void drawBox(GuiGraphicsExtractor g, int x, int y, int w, String label, int colour, Snapshot.Character character, boolean hovered) {
		g.fill(x, y, x + w, y + BOX_H, colour);
		g.outline(x, y, w, BOX_H, hovered ? Ui.WHITE : brighter(colour));
		int tx = x + 4;
		if (character != null) {
			Icons.draw(g, character, null, x + 2, y + 2, 12, Ui.WHITE);
			tx += 12;
		}
		g.text(font, Ui.fit(label, w - (tx - x) - 3), tx, y + 4, Ui.WHITE, true);
	}

	private void drawCard(GuiGraphicsExtractor g, int x, int y, int w, int h, String words, int colour, String sign) {
		Ui.sprite(g, "card", x, y, w, h, colour);
		// Its sign, large and pale, in the upper part of the card.
		float big = Math.max(2f, w / 16f);
		Ui.centred(g, sign, x + w / 2, y + (int) (h * 0.36f - 4 * big), big, 0xD8FFFFFF, false);
		// The words, small and in capitals, along the bottom of the card.
		float scale = w >= 60 ? 0.75f : 0.5f;
		int lineH = scale > 0.5f ? 8 : 6;
		List<String> lines = wrap(words.toUpperCase(Locale.ROOT), (int) ((w - 6) / scale));
		int ly = y + h - 5 - lines.size() * lineH;
		for (String line : lines) {
			Ui.centred(g, line, x + w / 2, ly, scale, Ui.WHITE, true);
			ly += lineH;
		}
	}

	private static int brighter(int argb) {
		int r = Math.min(255, (argb >> 16 & 0xFF) + 40);
		int gr = Math.min(255, (argb >> 8 & 0xFF) + 40);
		int b = Math.min(255, (argb & 0xFF) + 40);
		return 0xFF000000 | r << 16 | gr << 8 | b;
	}

	@Override
	protected boolean isOverTheGrimoire() {
		return false;
	}

	// ------------------------------------------------------------ widgets

	/** A box of the message. Clicking it takes it out. */
	private final class Box extends ClickButton {
		private final String label;
		private final int colour;
		private final Snapshot.Character character;

		Box(int x, int y, int w, String label, int colour, Snapshot.Character character, Runnable remove) {
			super(x, y, w, BOX_H, label, remove);
			this.label = label;
			this.colour = colour;
			this.character = character;
			tip(label + " (click to take it off)");
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			drawBox(g, getX(), getY(), getWidth(), label, colour, character, isHoveredOrFocused());
		}
	}

	/** A sign to click, with what it is in small letters under it: a thumb, a die, "Player"... */
	private final class Sign extends ClickButton {
		private final String sprite;
		private final String words;
		private final int tint;

		Sign(int x, int y, int w, int h, String sprite, String words, int tint, Runnable onPress) {
			super(x, y, w, h, words, onPress);
			this.sprite = sprite;
			this.words = words;
			this.tint = tint;
		}

		Sign saying(String text) {
			tip(text);
			return this;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			if (isHoveredOrFocused()) {
				g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0x40FFFFFF);
			}
			int size = getHeight() >= 36 ? 24 : 16;
			Ui.sprite(g, sprite, getX() + (getWidth() - size) / 2, getY() + (words.isEmpty() ? (getHeight() - size) / 2 : 1), size, size, tint);
			if (!words.isEmpty()) {
				Ui.centred(g, words, getX() + getWidth() / 2, getY() + size + 3, size > 16 ? 0.75f : 0.5f, Ui.TEXT, false);
			}
		}
	}

	/** A card to pick: its back in its own colour, its words on it; greyed once it is in the message. */
	private final class CardButton extends ClickButton {
		private final String id;
		private final String words;
		private final int colour;
		private final String sign;

		CardButton(int x, int y, int w, int h, String id, String words, int colour, String sign) {
			super(x, y, w, h, words, () -> pickCard(id));
			this.id = id;
			this.words = words;
			this.colour = colour;
			this.sign = sign;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			boolean picked = id.equals(card);
			drawCard(g, getX(), getY(), getWidth(), getHeight(), words, isHoveredOrFocused() && !picked ? brighter(colour) : colour, sign);
			if (picked) {
				// In the message already: greyed, as a card that has been dealt.
				g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xA0101014);
			}
		}
	}
}
