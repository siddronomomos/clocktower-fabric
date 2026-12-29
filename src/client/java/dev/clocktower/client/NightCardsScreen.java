package dev.clocktower.client;

import dev.clocktower.action.Action;
import dev.clocktower.client.ui.ClickButton;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.core.InfoCard;
import dev.clocktower.grimoire.Draft;
import dev.clocktower.grimoire.NightInbox;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.NightMessage;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A player's cards of tonight, in a row: what the Storyteller has sent them, oldest first, each card with what is on it
 * under it, and their own answers between. What is new since they last looked is in full colour, and the row opens at the
 * first of it. Under the row is the answer they put together, with the same signs the Storyteller has.
 *
 * <p>It opens by itself when a message comes, unless they are in the middle of something: then once they are back. The
 * Grimoire opens over it, and again with a click on its card. They can close it, and open it again from their grimoire
 * until day comes: then the night's cards are gone, and with them an answer that wasn't sent.
 */
final class NightCardsScreen extends DraftScreen {
	private static final int TOP = 20;
	/** The line over the cards that says whose eyes they have noticed to be open. */
	private static final int NOTICED_H = 9;
	private static final int BETWEEN = 8;
	private static final int PIECE_H = CardLook.BOX_H + 2;
	private static final int LEAST_CARD_H = 34;
	private static final int MOST_CARD_H = 96;
	/** The widest a column is where all of them don't fit side by side: a name of sixteen letters with its face. */
	private static final int MOST_COLUMN_W = 113;
	/** Over an answer, that it is theirs. */
	private static final int YOU_H = 9;

	// What outlives the screen, until the night's messages go.
	private static final NightInbox INBOX = new NightInbox();
	private static Draft answer = Draft.EMPTY;

	/** The newest message in the row, and the last before what is new in it; 0 for none. */
	private int newest;
	private int newFrom;
	/** The first column seen, of all of them. */
	private int first;
	private int columns;
	private int seen;

	NightCardsScreen(Screen parent) {
		super(parent, "Your cards");
	}

	// ------------------------------------------------------------ messages coming

	/** The server says a message has come. */
	static void arrived() {
		INBOX.arrived();
	}

	/** Whether one has come that they haven't been shown. */
	static boolean waiting() {
		return INBOX.isWaiting();
	}

	/**
	 * Each tick: what has come opens once the player is free, in the world, in their grimoire or at their cards; the
	 * Grimoire over their cards. With the night's messages gone, so is the answer they were putting together.
	 *
	 * @param busy whether a show has them: nothing is put over it
	 */
	static void tick(Minecraft client, boolean busy) {
		List<NightMessage> tonight = ClientState.state().nightMessages();
		if (tonight.isEmpty()) {
			answer = Draft.EMPTY;
		}
		Screen open = client.gui.screen();
		boolean free = !busy && (open == null || open instanceof PlayerScreen || open instanceof NightCardsScreen);
		NightInbox.Opens opens = INBOX.next(tonight, free);
		if (opens instanceof NightInbox.Opens.Nothing) {
			return;
		}
		ClientState.clearCard();
		NightCardsScreen cards = open instanceof NightCardsScreen there ? there : new NightCardsScreen(open);
		if (opens instanceof NightInbox.Opens.TheGrimoire(var message)) {
			client.setScreenAndShow(SentGrimoireScreen.toMe(cards, message, true));
		} else if (cards != open) {
			cards.settling.byItself();
			client.setScreenAndShow(cards);
		}
	}

	// ------------------------------------------------------------ the answer

	@Override
	protected Draft draft() {
		return answer;
	}

	@Override
	protected void draft(Draft next) {
		answer = next;
	}

	@Override
	protected Action toSend() {
		return new Action.Answer(answer.toAnswer());
	}

	@Override
	protected String sentWords() {
		return "Sent to the Storyteller.";
	}

	@Override
	protected String emptyWords() {
		return "";
	}

	@Override
	protected boolean wanted() {
		return !ClientState.state().nightMessages().isEmpty();
	}

	// ------------------------------------------------------------ layout

	/**
	 * A column of the row: a card with what is on it, or one answer.
	 *
	 * @param boxes what is on it, box under box; where some have no room, the last says how many
	 */
	private record Column(NightMessage message, NightCard card, List<CardLook.Box> boxes) {
		static Column of(NightMessage message, NightCard card, int most) {
			List<Shown> on = card.items();
			int seen = on.size() > most ? most - 1 : on.size();
			List<CardLook.Box> boxes = new ArrayList<>(on.stream().limit(seen).map(piece -> CardLook.Box.of(piece, null)).toList());
			if (seen < on.size()) {
				boxes.add(CardLook.Box.more(on.subList(seen, on.size())));
			}
			return new Column(message, card, boxes);
		}

		boolean answer() {
			return message.from() == NightMessage.From.PLAYER;
		}

		/** What goes with no card. */
		boolean loose() {
			return card.title().isEmpty();
		}

		/** As wide as its card or the widest thing under it, but no wider than {@code most}. */
		int width(int cardH, int most) {
			return Math.min(Math.max(24, most), Math.max(24, Math.max(loose() ? 0 : cardH * 3 / 4,
				boxes.stream().mapToInt(CardLook.Box::getWidth).max().orElse(0))));
		}
	}

	@Override
	protected void layOut() {
		SignRows signs = signs(List.of());
		int boxes = tall() ? 2 : 1;
		int y = height - 28 - signs.height();
		addSigns(signs, y);
		List<Special> own = ownAnswers();
		if (!own.isEmpty()) {
			y -= SpecialButton.H + 4;
			addSpecials(y, own);
		}
		y -= boxesHeight(boxes) + 4;
		addBoxes(left + font.width("Your answer:") + 6, y, boxes);
		answerY = y;
		addRow(ClientState.state().nightMessages(), y - 6);
		addButtons(List.of(footButton("Send answer", this::send).style(CtButton.Style.PRIMARY), footButton("Close", this::onClose)));
	}

	private int answerY;

	/** What only this player's character answers with. */
	private List<Special> ownAnswers() {
		Snapshot.Character me = ClientState.state().me() == null ? null : ClientState.state().me().character();
		return ClientState.state().ownAnswers().stream().map(words -> new Special(words, me, false, () -> add(Shown.word(words)))).toList();
	}

	/** The row, from the top down to {@code bottom}: as many columns as fit, from the first one seen. */
	private void addRow(List<NightMessage> messages, int bottom) {
		// The card and what is under it share the height: the card gives way, but not to less than its words need.
		int above = ClientState.state().noticed().isEmpty() ? TOP : TOP + NOTICED_H;
		int room = bottom - above;
		int most = Math.max(1, (room - LEAST_CARD_H - 2) / PIECE_H);
		List<Column> row = messages.stream().flatMap(message -> message.cards().stream().map(card -> Column.of(message, card, most))).toList();
		int deepest = row.stream().mapToInt(column -> column.boxes().size()).max().orElse(0);
		int cardH = Math.clamp(room - 2 - deepest * PIECE_H, LEAST_CARD_H, MOST_CARD_H);
		int top = above + Math.max(0, (room - cardH - 2 - deepest * PIECE_H) / 2);

		if (messages.getLast().id() > newest) {
			// Opened, or something has come: the row begins with the first that is new to them.
			newest = messages.getLast().id();
			newFrom = INBOX.read(messages);
			first = 0;
			while (first < row.size() - 1 && (row.get(first).answer() || row.get(first).message().id() <= newFrom)) {
				first++;
			}
			if (messages.stream().anyMatch(message -> message.id() > newFrom && message.from() == NightMessage.From.STORYTELLER)) {
				// (Not by their own answer, which comes with the word that it was sent.)
				forgetNote();
			}
		}
		int[] whole = row.stream().mapToInt(column -> column.width(cardH, w)).toArray();
		int[] widths = Arrays.stream(whole).sum() + (whole.length - 1) * BETWEEN <= w ? whole
			: row.stream().mapToInt(column -> column.width(cardH, Math.min(w, MOST_COLUMN_W))).toArray();
		// (No emptier than it has to be: the last column stands at the end of the row, or all of them in the middle.)
		int lastFirst = row.size() - 1;
		int fromThere = widths[lastFirst];
		while (lastFirst > 0 && fromThere + BETWEEN + widths[lastFirst - 1] <= w) {
			fromThere += BETWEEN + widths[--lastFirst];
		}
		first = Math.clamp(first, 0, lastFirst);
		seen = 0;
		int total = -BETWEEN;
		while (first + seen < row.size() && (seen == 0 || total + BETWEEN + widths[first + seen] <= w)) {
			total += BETWEEN + widths[first + seen++];
		}
		columns = row.size();
		int x = left + (w - total) / 2;
		for (int i = first; i < first + seen; i++) {
			addColumn(row.get(i), x, top, widths[i], cardH);
			x += widths[i] + BETWEEN;
		}
		if (first > 0) {
			addCue("◀ " + first + " earlier", left, () -> scroll(-1));
		}
		int later = columns - first - seen;
		if (later > 0) {
			String words = later + " later ▶";
			addCue(words, left + w - cueWidth(words), () -> scroll(1));
		}
	}

	private void addColumn(Column column, int x, int top, int columnW, int cardH) {
		int middle = x + columnW / 2;
		boolean old = !column.answer() && column.message().id() <= newFrom && newFrom < newest;
		if (!column.loose()) {
			boolean opens = column.message().grimoire() != null && column.card().is(InfoCard.GRIMOIRE);
			addRenderableWidget(new CardLook.CardButton(middle - cardH * 3 / 8, top, cardH * 3 / 4, cardH, column.card(), old ? CardLook.OLD : 0,
				opens ? "Click: look at it again" : "",
				opens ? () -> minecraft.setScreenAndShow(SentGrimoireScreen.toMe(this, column.message(), false)) : null));
		}
		// (What goes with no card stands in the middle of the row, as a card would; an answer under the word that says whose.)
		int y = column.loose() ? Math.max(column.answer() ? top + YOU_H : top, top + (cardH - column.boxes().size() * PIECE_H) / 2) : top + cardH + 2;
		if (column.answer()) {
			addRenderableWidget(new You(x, y - YOU_H, columnW));
		}
		for (CardLook.Box box : column.boxes()) {
			box.setWidth(Math.min(columnW, box.getWidth()));
			box.setX(middle - box.getWidth() / 2);
			box.setY(y);
			box.dim(old);
			addRenderableWidget(box);
			y += PIECE_H;
		}
	}

	private void scroll(int by) {
		first += by;
		rebuildWidgets();
	}

	/** The wheel: over the row, a column earlier or later. */
	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (y < answerY && columns > seen) {
			scroll(-(int) Math.signum(scrollY));
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	// ------------------------------------------------------------ drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		if (wanted()) {
			g.centeredText(font, "From the Storyteller", width / 2, 8, Ui.GOLD);
			// (Read here too: a card that comes at that moment covers the chat.)
			List<String> noticed = ClientState.state().noticed();
			if (!noticed.isEmpty()) {
				Ui.centred(g, noticed.getLast(), width / 2, TOP - 2, 0.75f, Ui.GOLD, false);
			}
			g.text(font, "Your answer:", left, answerY + 7, Ui.TEXT, false);
		}
	}

	@Override
	public Component getNarrationMessage() {
		List<NightMessage> messages = ClientState.state().nightMessages();
		return Component.literal("From the Storyteller. " + messages.stream().filter(message -> message.from() == NightMessage.From.STORYTELLER)
			.reduce((one, later) -> later).map(NightMessage::words).orElse(""));
	}

	private static int cueWidth(String words) {
		return (int) Math.ceil(Ui.font().width(words) * 0.75f) + 6;
	}

	private void addCue(String words, int x, Runnable onPress) {
		addRenderableWidget(new Cue(x, words, onPress));
	}

	/** "◀ 5 earlier": that the row goes on, and a click along it. */
	private static final class Cue extends ClickButton {
		private final String words;

		Cue(int x, String words, Runnable onPress) {
			super(x, 4, cueWidth(words), 14, words, onPress);
			this.words = words;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			Ui.centred(g, words, getX() + getWidth() / 2, getY() + 5, 0.75f, isHoveredOrFocused() ? Ui.WHITE : Ui.GREY, false);
		}
	}

	/** Over an answer: that it is theirs. */
	private static final class You extends ClickButton {
		You(int x, int y, int w) {
			super(x, y, w, YOU_H - 1, "You", null);
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			Ui.centred(g, "You", getX() + getWidth() / 2, getY(), 0.75f, CardLook.ANSWER, false);
		}
	}
}
