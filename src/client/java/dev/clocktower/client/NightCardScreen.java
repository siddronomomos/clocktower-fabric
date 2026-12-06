package dev.clocktower.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/**
 * The night card, from both sides.
 *
 * <p><b>The Storyteller's</b> (for one player they have woken) is a message being put together:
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
 *
 * <p><b>The player's</b> shows the card the Storyteller sent, with tonight's earlier cards and answers under it, and
 * the same things to answer with. It opens when a card arrives, the player closes it when they like, and they can
 * bring it back all night from their grimoire. When day comes the night's cards are gone.
 */
final class NightCardScreen extends Screen {
	/** The cards, in the order they are laid out: id, the colour of its back, and the sign drawn large on it. */
	private static final String[][] CARDS = {
		{"use_your_ability", "8A5A3A", "?"}, {"make_a_choice", "8A5A3A", "⚖"}, {"not_in_play", "3A6EA8", "✗"},
		{"this_is_the_demon", "A83A3A", "☠"}, {"these_are_your_minions", "A83A3A", "♟"}, {"you_are", "7A4AA0", "☺"},
		{"this_player_is", "7A4AA0", "☞"}, {"this_character_selected_you", "3F8A4A", "✋"}};
	/** Things to show or answer with: what it says under the sign, its sprite, its tint, and the word that is sent. */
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
	private record Piece(String kind, String value, String label, boolean filledIn) {
	}

	private final Screen parent;
	private final boolean storyteller;
	/** The Storyteller's: the seat being shown the card. */
	private final int seat;
	private String card;
	private final List<Piece> pieces = new ArrayList<>();
	private String note = "";
	/** How many cards (the player's screen) or answers (the Storyteller's) had come when this was last drawn; -1 before that. */
	private int seenFromOther = -1;
	private List<String> reminder = List.of();
	private int queueY;
	private int queueX;
	private int historyY;
	private int historyLines;
	private int shownCardY;
	private int shownCardH;
	private int lastVersion = -1;

	private NightCardScreen(Screen parent, boolean storyteller, int seat) {
		super(Component.literal("Night card"));
		this.parent = parent;
		this.storyteller = storyteller;
		this.seat = seat;
	}

	/** The Storyteller's card for the player in this seat. */
	static NightCardScreen forStoryteller(Screen parent, int seat) {
		return new NightCardScreen(parent, true, seat);
	}

	/**
	 * The Storyteller's card for a player with its message begun: a card, and what the night helper would put on it
	 * (each a "kind", a "value" and a "label"). The Storyteller changes what they like before sending it.
	 */
	static NightCardScreen forStoryteller(Screen parent, int seat, String card, List<JsonObject> parts) {
		NightCardScreen screen = new NightCardScreen(parent, true, seat);
		screen.card = card;
		for (JsonObject part : parts) {
			screen.pieces.add(new Piece(ClientState.str(part, "kind", "word"), ClientState.str(part, "value", ""), ClientState.str(part, "label", ""), false));
		}
		return screen;
	}

	/** A player's own: what the Storyteller has shown them tonight, and what to answer with. */
	static NightCardScreen forPlayer(Screen parent) {
		return new NightCardScreen(parent, false, -1);
	}

	// ------------------------------------------------------------ what the state says

	private static JsonObject seatJson(int id) {
		for (JsonObject s : ClientState.objects(ClientState.state(), "seats")) {
			if (ClientState.integer(s, "id", -1) == id) {
				return s;
			}
		}
		return new JsonObject();
	}

	private static JsonObject characterJson(String id) {
		for (JsonObject c : ClientState.objects(ClientState.state(), "characters")) {
			if (id.equals(ClientState.str(c, "id", ""))) {
				return c;
			}
		}
		return null;
	}

	/** Tonight's cards and answers, oldest first. */
	private List<JsonObject> exchange() {
		return storyteller ? ClientState.objects(seatJson(seat), "exchange") : ClientState.objects(ClientState.state(), "nightCards");
	}

	/** What the night sheet says to do with this player's character tonight; nothing by day, or if they have no line. */
	private String instruction() {
		for (JsonObject step : ClientState.objects(ClientState.state(), "nightSheet")) {
			if (ClientState.integer(step, "seat", -1) == seat && "character".equals(ClientState.str(step, "kind", ""))) {
				return ClientState.str(step, "reminder", "");
			}
		}
		return "";
	}

	private static String cardTitle(String id) {
		for (JsonObject c : ClientState.objects(ClientState.state(), "cards")) {
			if (id.equals(ClientState.str(c, "id", ""))) {
				return ClientState.str(c, "title", id);
			}
		}
		return id.replace('_', ' ');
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
	private int colourOf(String kind, String value) {
		switch (kind) {
			case "player" -> {
				// Only the Storyteller's grimoire knows: a player's own screen shows every player alike.
				String team = ClientState.str(seatJson(parse(value)), "team", "");
				return team.equals("evil") ? EVIL : team.equals("good") ? GOOD : PLAIN;
			}
			case "character" -> {
				JsonObject c = characterJson(value);
				return switch (c == null ? "" : ClientState.str(c, "type", "")) {
					case "townsfolk" -> GOOD;
					case "outsider" -> 0xFF3A8FA8;
					case "minion" -> 0xFFB0562A;
					case "demon" -> EVIL;
					case "traveller" -> 0xFF7A4AA0;
					default -> 0xFF8A6A1A;
				};
			}
			default -> {
				return value.equalsIgnoreCase("good") ? GOOD : value.equalsIgnoreCase("evil") ? EVIL : PLAIN;
			}
		}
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
		if (!storyteller) {
			ClientState.readCards();
		}
		int w = Math.min(width - 16, 720);
		int left = (width - w) / 2;
		int bottom = height - 28;
		int signs = QUICK.length + 3;
		// With room, the signs are drawn half as large again, in two rows as in the app.
		boolean roomy = height >= 300 && QUICK.length * 38 + (QUICK.length - 1) * 2 <= w;
		int sw = roomy ? 38 : SIGN;
		int sh = roomy ? 36 : SIGN;
		boolean oneRow = !roomy && signs * sw + (signs - 1) * 2 <= w;
		int signRows = oneRow ? 1 : 2;
		int y = 22;

		if (!storyteller) {
			// The card the Storyteller sent, as large as there is room for; what is on it goes under it.
			int fixed = y + (BOX_H + 4) + (BOX_H + 6) + signRows * (sh + 2) + 10;
			shownCardH = Math.max(40, Math.min(96, bottom - fixed - 12));
			shownCardY = y;
			y += shownCardH + 4 + BOX_H + 4;
			int room = bottom - y - (BOX_H + 6) - signRows * (sh + 2) - 4;
			historyLines = Math.max(0, Math.min(6, room / 10));
			historyY = y;
			y += historyLines * 10 + (historyLines > 0 ? 4 : 0);
		}

		// The message being put together: its boxes, and the bin.
		queueY = y;
		String label = storyteller ? "Message:" : "Your answer:";
		queueX = left + font.width(label) + 6;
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
			JsonObject character = piece.kind().equals("character") ? characterJson(piece.value()) : null;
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
			addRenderableWidget(new Sign(left + w - 18, y - 1, 18, 18, "q_bin", "", 0xFFFFFFFF, this::clear).tip("Empty the message"));
		}
		y += BOX_H + 4;

		if (storyteller) {
			// The night sheet marks the words to point at with stars (*KNOW*): they are capitals already.
			reminder = wrap(EdgeTabs.reminderText(instruction()), w);
			y += reminder.size() * (font.lineHeight + 1) + (reminder.isEmpty() ? 0 : 3);
		}

		// Things to show, then the three ways to add something of one's own.
		int firstRow = oneRow ? signs : QUICK.length;
		x = left + (w - (firstRow * sw + (firstRow - 1) * 2)) / 2;
		for (String[] quick : QUICK) {
			addRenderableWidget(new Sign(x, y, sw, sh, quick[1], quick[0], 0xFF000000 | Integer.parseInt(quick[2], 16),
				() -> add(new Piece("word", quick[3], quick[3], false))));
			x += sw + 2;
		}
		if (!oneRow) {
			y += sh + 2;
			x = left + (w - (3 * (sw + 8) + 2 * 2)) / 2;
		}
		int addW = oneRow ? sw : sw + 8;
		addRenderableWidget(new Sign(x, y, addW, sh, "q_player", "Player", 0xFFFFFFFF, () -> pickPlayer("A player", this::addPlayer)).tip("Add a player"));
		x += addW + 2;
		addRenderableWidget(new Sign(x, y, addW, sh, "q_character", oneRow ? "Char." : "Character", 0xFFFFFFFF,
			() -> pickCharacter("A character", this::addCharacter)).tip("Add a character"));
		x += addW + 2;
		addRenderableWidget(new Sign(x, y, addW, sh, "q_custom", "Custom", 0xFFFFFFFF, () -> minecraft.setScreenAndShow(new TextScreen(this,
			storyteller ? "On the card" : "Your answer", "Any words", "", text -> add(new Piece("word", text, text, false))))).tip("Add any words"));
		y += sh + 4;

		if (storyteller) {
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
		}

		int by = height - 24;
		if (storyteller) {
			boolean awake = ClientState.bool(seatJson(seat), "awake");
			int count = awake ? 3 : 2;
			int bx = width / 2 - (count * 104 - 4) / 2;
			addRenderableWidget(new CtButton(bx, by, 100, 20, "Send", this::send).style(CtButton.Style.PRIMARY));
			bx += 104;
			if (awake) {
				addRenderableWidget(new CtButton(bx, by, 100, 20, "Put to sleep", () -> {
					ClientState.act("sleep", "seat", seat);
					onClose();
				}));
				bx += 104;
			}
			addRenderableWidget(new CtButton(bx, by, 100, 20, "Back", this::onClose));
		} else {
			addRenderableWidget(new CtButton(width / 2 - 102, by, 100, 20, "Send answer", this::send).style(CtButton.Style.PRIMARY));
			addRenderableWidget(new CtButton(width / 2 + 2, by, 100, 20, "Close", this::onClose));
		}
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

	private void addPlayer(PickerScreen.Option option) {
		add(new Piece("player", option.id(), option.label(), false));
	}

	private void addCharacter(PickerScreen.Option option) {
		add(new Piece("character", option.id(), option.label(), false));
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
			case "this_is_the_demon" -> seatsOfType("demon").forEach(this::fillInPlayer);
			case "these_are_your_minions" -> seatsOfType("minion").forEach(this::fillInPlayer);
			case "you_are" -> {
				JsonObject s = seatJson(seat);
				String team = ClientState.str(s, "team", "");
				if (!team.isEmpty()) {
					String word = team.substring(0, 1).toUpperCase(Locale.ROOT) + team.substring(1);
					pieces.add(new Piece("word", word, word, true));
				}
				JsonObject character = ClientState.obj(s, "char");
				if (character != null) {
					pieces.add(new Piece("character", ClientState.str(character, "id", ""), ClientState.str(character, "name", "?"), true));
				}
			}
			case "this_player_is" -> {
				rebuildWidgets();
				pickPlayer("This player is…", player -> {
					addPlayer(player);
					pickCharacter(player.label() + " is…", this::addCharacter);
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

	private List<JsonObject> seatsOfType(String type) {
		return ClientState.objects(ClientState.state(), "seats").stream()
			.filter(s -> type.equals(ClientState.str(ClientState.obj(s, "char"), "type", ""))).toList();
	}

	private void fillInPlayer(JsonObject s) {
		pieces.add(new Piece("player", String.valueOf(ClientState.integer(s, "id", -1)), ClientState.str(s, "name", "?"), true));
	}

	private void pickPlayer(String title, Consumer<PickerScreen.Option> then) {
		List<PickerScreen.Option> options = ClientState.objects(ClientState.state(), "seats").stream()
			.map(s -> new PickerScreen.Option(String.valueOf(ClientState.integer(s, "id", -1)), ClientState.str(s, "name", "?"), null,
				ClientState.obj(s, "char")))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, title, options, then));
	}

	private void pickCharacter(String title, Consumer<PickerScreen.Option> then) {
		List<PickerScreen.Option> options = ClientState.objects(ClientState.state(), "characters").stream()
			.map(c -> PickerScreen.Option.character(c, ClientState.str(c, "ability", "")))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, title, options, then));
	}

	/** Sends the message: the Storyteller's card to the player, or the player's answer to the Storyteller. */
	private void send() {
		if (card == null && pieces.isEmpty()) {
			note = storyteller ? "Pick a card, or add something to show." : "Pick something to answer with.";
			return;
		}
		JsonArray items = new JsonArray();
		for (Piece piece : pieces) {
			JsonObject item = new JsonObject();
			item.addProperty("k", piece.kind());
			item.addProperty("v", piece.value());
			items.add(item);
		}
		if (storyteller) {
			// With no card, the first thing added is the card's own words.
			ClientState.act("card", "seat", seat, "card", card == null ? "custom" : card, "items", items);
			note = "Sent to " + ClientState.str(seatJson(seat), "name", "?") + ".";
		} else {
			ClientState.act("card.reply", "items", items);
			note = "Sent to the Storyteller.";
		}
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

	/** A player's own screen has had a card on it. */
	private boolean hadCards;

	/** When day comes the night's cards are gone, and a player's screen that was showing them closes with them. */
	@Override
	public void tick() {
		super.tick();
		if (storyteller) {
			return;
		}
		boolean cards = !exchange().isEmpty();
		if (hadCards && !cards) {
			onClose();
			return;
		}
		hadCards = cards;
	}

	// ------------------------------------------------------------ drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		if (ClientState.version() != lastVersion) {
			// A new card, an answer, or day has come: lay the screen out again.
			rebuildWidgets();
		}
		g.fill(0, 0, width, height, 0xD0080810);
		int w = Math.min(width - 16, 720);
		int left = (width - w) / 2;
		List<JsonObject> exchange = exchange();
		// Something new from the other side (a new card; the player's answer): "Sent" was about the one before it.
		String other = storyteller ? "player" : "storyteller";
		int fromOther = (int) exchange.stream().filter(entry -> other.equals(ClientState.str(entry, "from", ""))).count();
		if (fromOther != seenFromOther) {
			if (seenFromOther >= 0 && fromOther > seenFromOther) {
				note = "";
			}
			seenFromOther = fromOther;
		}
		if (storyteller) {
			JsonObject s = seatJson(seat);
			JsonObject character = ClientState.obj(s, "char");
			String who = "Wake " + ClientState.str(s, "name", "?") + (character == null ? "" : "  (" + ClientState.str(character, "name", "") + ")");
			g.centeredText(font, Ui.fit(who, width - 20), width / 2, 8, Ui.WHITE);
			int y = queueY + BOX_H + 4;
			for (String line : reminder) {
				g.centeredText(font, line, width / 2, y, Ui.GOLD);
				y += font.lineHeight + 1;
			}
		} else {
			g.centeredText(font, "From the Storyteller", width / 2, 8, Ui.GOLD);
			JsonObject latest = null;
			for (JsonObject entry : exchange) {
				if ("storyteller".equals(ClientState.str(entry, "from", ""))) {
					latest = entry;
				}
			}
			if (latest == null) {
				g.centeredText(font, "Nothing tonight yet.", width / 2, shownCardY + shownCardH / 2 - 4, Ui.TEXT_DIM);
			} else {
				drawShownCard(g, latest);
				exchange = new ArrayList<>(exchange);
				exchange.remove(latest);
			}
		}
		g.text(font, storyteller ? "Message:" : "Your answer:", left, queueY + 4, Ui.TEXT, false);
		if (card == null && pieces.isEmpty() && !note.isEmpty()) {
			g.text(font, Ui.fit(note, w - (queueX - left)), queueX, queueY + 4, Ui.TEXT_DIM, false);
		}
		// Tonight so far, newest last.
		int from = Math.max(0, exchange.size() - historyLines);
		int y = historyY;
		for (JsonObject entry : exchange.subList(from, exchange.size())) {
			boolean theirs = "player".equals(ClientState.str(entry, "from", ""));
			String who = theirs ? (storyteller ? ClientState.str(seatJson(seat), "name", "?") : "You") + " answered: " : storyteller ? "Shown: " : "Earlier: ";
			g.centeredText(font, Ui.fit(who + words(entry), w), width / 2, y, theirs ? 0xFF9FE0A0 : Ui.TEXT_DIM);
			y += 10;
		}
		super.extractRenderState(g, mx, my, delta);
	}

	/** A card or an answer in words: "You are: Good, Empath". */
	private static String words(JsonObject entry) {
		List<String> parts = new ArrayList<>();
		for (JsonObject item : ClientState.objects(entry, "items")) {
			parts.add(ClientState.str(item, "label", ""));
		}
		String title = ClientState.str(entry, "title", "");
		String on = String.join(", ", parts);
		return title.isEmpty() ? on : on.isEmpty() ? title : title + ": " + on;
	}

	/** The player's view of the card they were sent: the card itself, and under it what is on it. */
	private void drawShownCard(GuiGraphicsExtractor g, JsonObject entry) {
		String id = ClientState.str(entry, "card", "");
		List<JsonObject> items = ClientState.objects(entry, "items");
		int y = shownCardY;
		if (!id.isEmpty()) {
			String[] look = cardLook(id);
			int ch = shownCardH;
			int cw = ch * 3 / 4;
			drawCard(g, width / 2 - cw / 2, y, cw, ch, ClientState.str(entry, "title", ""), 0xFF000000 | Integer.parseInt(look[1], 16), look[2]);
		} else if (items.isEmpty()) {
			return;
		}
		// What is on it, in a row under the card (or, with words alone, in its place).
		int total = -3;
		for (JsonObject item : items) {
			total += boxWidth(ClientState.str(item, "label", ""), characterJson(ClientState.str(item, "v", "")) != null && isCharacter(item)) + 3;
		}
		int x = width / 2 - total / 2;
		int by = id.isEmpty() ? y + shownCardH / 2 - BOX_H / 2 : y + shownCardH + 4;
		for (JsonObject item : items) {
			String label = ClientState.str(item, "label", "");
			JsonObject character = isCharacter(item) ? characterJson(ClientState.str(item, "v", "")) : null;
			int bw = boxWidth(label, character != null);
			drawBox(g, x, by, bw, label, colourOf(ClientState.str(item, "k", "word"), ClientState.str(item, "v", "")), character, false);
			x += bw + 3;
		}
	}

	private static boolean isCharacter(JsonObject item) {
		return "character".equals(ClientState.str(item, "k", ""));
	}

	private void drawBox(GuiGraphicsExtractor g, int x, int y, int w, String label, int colour, JsonObject character, boolean hovered) {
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
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		if (parent == null) {
			super.onClose();
		} else {
			minecraft.setScreenAndShow(parent);
		}
	}

	// ------------------------------------------------------------ widgets

	/** A box of the message. Clicking it takes it out. */
	private final class Box extends AbstractButton {
		private final String label;
		private final int colour;
		private final JsonObject character;
		private final Runnable remove;

		Box(int x, int y, int w, String label, int colour, JsonObject character, Runnable remove) {
			super(x, y, w, BOX_H, Component.literal(label));
			this.label = label;
			this.colour = colour;
			this.character = character;
			this.remove = remove;
			setTooltip(Tooltip.create(Component.literal(label + " (click to take it off)")));
		}

		@Override
		public void onPress(InputWithModifiers input) {
			remove.run();
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			drawBox(g, getX(), getY(), getWidth(), label, colour, character, isHoveredOrFocused());
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}

	/** A sign to click, with what it is in small letters under it: a thumb, a die, "Player"... */
	private final class Sign extends AbstractButton {
		private final String sprite;
		private final String words;
		private final int tint;
		private final Runnable onPress;

		Sign(int x, int y, int w, int h, String sprite, String words, int tint, Runnable onPress) {
			super(x, y, w, h, Component.literal(words));
			this.sprite = sprite;
			this.words = words;
			this.tint = tint;
			this.onPress = onPress;
		}

		Sign tip(String text) {
			setTooltip(Tooltip.create(Component.literal(text)));
			return this;
		}

		@Override
		public void onPress(InputWithModifiers input) {
			onPress.run();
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

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}

	/** A card to pick: its back in its own colour, its words on it; greyed once it is in the message. */
	private final class CardButton extends AbstractButton {
		private final String id;
		private final String words;
		private final int colour;
		private final String sign;

		CardButton(int x, int y, int w, int h, String id, String words, int colour, String sign) {
			super(x, y, w, h, Component.literal(words));
			this.id = id;
			this.words = words;
			this.colour = colour;
			this.sign = sign;
		}

		@Override
		public void onPress(InputWithModifiers input) {
			pickCard(id);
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

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}
}
