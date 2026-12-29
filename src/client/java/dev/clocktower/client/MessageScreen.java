package dev.clocktower.client;

import dev.clocktower.action.Action;
import dev.clocktower.client.ui.ClickButton;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.core.SpecialCards;
import dev.clocktower.grimoire.Draft;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.NightMessage;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The message the Storyteller puts together for a player, or for several. From the top down:
 * <ul>
 *   <li>whom it wakes, and the sign that sends it to more players;</li>
 *   <li>what is in it so far: each card with what is on it, in order;</li>
 *   <li>in gold, what may change what they are told (they are poisoned); under it, what the night sheet says to do;</li>
 *   <li>the signs to show, and a player, a character or any words to add;</li>
 *   <li>in orange, what only this player's character is shown: the Grimoire, and a script's own cards;</li>
 *   <li>the cards. Picking one puts it in the message with what the grimoire knows for it: "This is the Demon" brings the
 *       Demon, "You are" the player's own side and character; "This player is" asks for the player and the character.
 *       Picked again, it is taken out;</li>
 *   <li>what has passed between them tonight. The Grimoire among it can be opened again.</li>
 * </ul>
 * With several players there is only what goes for all of them. Nothing moves while the message grows.
 *
 * <p>A "You are" card is also how a player learns of a character or a side the Storyteller changed quietly.
 */
final class MessageScreen extends DraftScreen {
	/** The cards everyone is shown, in the order they are laid out. */
	private static final List<InfoCard> USUAL = List.of(InfoCard.USE_YOUR_ABILITY, InfoCard.MAKE_A_CHOICE, InfoCard.NOT_IN_PLAY,
		InfoCard.THIS_IS_THE_DEMON, InfoCard.THESE_ARE_YOUR_MINIONS, InfoCard.YOU_ARE, InfoCard.THIS_PLAYER_IS, InfoCard.THIS_CHARACTER_SELECTED_YOU);
	private static final String GRIMOIRE = InfoCard.GRIMOIRE.id();
	/** What the signs are drawn as that only some characters are shown; any other has the one for words. */
	private static final Map<String, String> OWN_SIGNS = Map.of("Clockwise", "q_clockwise", "Anticlockwise", "q_anticlockwise", "Neutral", "q_neutral");
	private static final int HEAD_H = 22;
	private static final int LINE_H = 10;
	private static final int BETWEEN = 4;
	private static final int LEAST_CARD_H = 30;
	private static final int MOST_CARD_W = 84;

	private List<Integer> to;
	private Draft draft;
	/** The cards it was begun with that aren't among the usual ones: taken out, they can be put back. */
	private final List<NightCard> begunWith;
	/** What is said of the player, in the lines there is room for; and all of it, where that is less. */
	private List<String> gold = List.of();
	private List<String> sheet = List.of();
	private String wholeText = "";
	private int textY;
	/** What has passed tonight: where its lines are, which of them are seen, and the newest there was. */
	private int saidY;
	private final Lines said = new Lines();
	private int newest;

	/** @param begun the cards in it to begin with, as the night helper would send them; none for an empty message */
	MessageScreen(Screen parent, List<Integer> to, List<NightCard> begun) {
		super(parent, "Message to " + ClientState.seatNames(to));
		this.to = List.copyOf(to);
		this.draft = new Draft(begun);
		this.begunWith = begun.stream().filter(card -> InfoCard.byId(card.card()).filter(USUAL::contains).isEmpty()).toList();
	}

	@Override
	protected Draft draft() {
		return draft;
	}

	@Override
	protected void draft(Draft next) {
		draft = next;
	}

	@Override
	protected Action toSend() {
		return draft.toSend(to);
	}

	@Override
	protected String sentWords() {
		return "Sent to " + ClientState.seatNames(to) + ".";
	}

	@Override
	protected String emptyWords() {
		return "Pick a card, or something to show.";
	}

	@Override
	protected boolean wanted() {
		return ClientState.role() == Snapshot.Role.STORYTELLER && !seats().isEmpty();
	}

	/** Whom it goes to: those who are still in their seats. */
	private List<? extends Snapshot.Seat> seats() {
		return ClientState.state().seats().stream().filter(seat -> to.contains(seat.id()) && !seat.empty()).toList();
	}

	private void sendTo(List<Integer> players) {
		Draft theirs = draft.sentTo(ClientState.state(), to, players);
		to = List.copyOf(players);
		change(theirs);
	}

	// ------------------------------------------------------------ layout

	@Override
	protected void layOut() {
		List<? extends Snapshot.Seat> seats = seats();
		to = seats.stream().map(Snapshot.Seat::id).toList();
		int bottom = height - 28;
		int boxes = tall() ? 3 : 2;
		int leastSaid = tall() ? 4 : 1;

		addSign(width / 2 + font.width(head()) / 2 + 4, 3, new SignLook("", "q_more", Ui.WHITE, "Send it to more players",
			() -> minecraft.setScreenAndShow(ChoosePlayerScreen.several(this, this::wanted, to, this::sendTo))));
		addBoxes(left, HEAD_H, boxes);
		textY = HEAD_H + boxesHeight(boxes) + BETWEEN;

		SignRows signs = signs(ownSigns(seats));
		List<Special> specials = specials(seats);
		int specialsH = specials.isEmpty() ? 0 : SpecialButton.H + BETWEEN;
		List<NightCard> cards = Stream.concat(USUAL.stream().map(card -> NightCard.of(card, List.of())), begunWith.stream()).toList();
		int cardW = Math.min(MOST_CARD_W, (w - (cards.size() - 1) * BETWEEN) / cards.size());
		int cardH = cardW * 4 / 3;
		// What is said of the player has the room that is left: a line at least, for which the cards give way.
		int room = bottom - textY - signs.height() - BETWEEN - specialsH - cardH - BETWEEN - leastSaid * LINE_H;
		String about = seats.size() > 1 ? "" : String.join(" · ", seats.getFirst().caveats());
		String toDo = seats.size() > 1 ? "" : toDo(seats.getFirst());
		int least = about.isEmpty() && toDo.isEmpty() ? 0 : LINE_H + 2;
		if (room < least) {
			int less = Math.min(Math.max(0, cardH - LEAST_CARD_H), least - room);
			cardH -= less;
			room += less;
		}
		readUp(about, toDo, Math.max(0, (room - 2) / LINE_H));
		int text = gold.size() + sheet.size();
		int y = textY + text * LINE_H + (text > 0 ? 2 : 0);

		addSigns(signs, y);
		y += signs.height() + BETWEEN;
		addSpecials(y, specials);
		y += specialsH;
		int x = left + (w - (cards.size() * cardW + (cards.size() - 1) * BETWEEN)) / 2;
		for (NightCard card : cards) {
			addRenderableWidget(new CardLook.CardButton(x, y, cardW, cardH, card, draft.has(card.card()) ? CardLook.PICKED : 0, "", () -> pick(card)));
			x += cardW + BETWEEN;
		}
		y += cardH + BETWEEN;
		addSaid(seats, y, Math.clamp((bottom - y) / LINE_H, 1, 8));

		List<CtButton> buttons = new ArrayList<>(List.of(footButton("Send", this::send).style(CtButton.Style.PRIMARY)));
		if (isNight()) {
			// (There all night, greyed while nobody is awake: Send mustn't move from under the mouse as it wakes them.)
			buttons.add(footButton("Put to sleep", seats.stream().noneMatch(Snapshot.Seat::awake) ? null : () -> {
				seats().stream().filter(Snapshot.Seat::awake).forEach(seat -> ClientState.send(new Action.Sleep(seat.id())));
				onClose();
			}));
		}
		buttons.add(footButton("Back", this::onClose));
		addButtons(buttons);
	}

	private static boolean isNight() {
		Phase phase = ClientState.state().phase();
		return phase != null && phase.isNight();
	}

	/** "Wake Ann (Empath)", "Wake Ann (Marionette, believes Chef)"; by day "To Ann (Empath)"; "Wake Ann, Bob +3". */
	private String head() {
		List<? extends Snapshot.Seat> seats = seats();
		String who = ClientState.seatNames(to);
		if (seats.size() == 1 && seats.getFirst().character() != null) {
			Snapshot.Character believes = seats.getFirst().believes();
			who += " (" + seats.getFirst().character().name() + (believes == null ? "" : ", believes " + believes.name()) + ")";
		}
		return Ui.fit((isNight() ? "Wake " : "To ") + who, w - 50);
	}

	/** What the night sheet says to do with this player tonight; nothing by day, or if they have no line. */
	private static String toDo(Snapshot.Seat seat) {
		return ClientState.state().nightSheet().stream().filter(step -> step.seat() == seat.id() && step.kind() == NightStep.Kind.CHARACTER)
			.findFirst().map(step -> EdgeTabs.reminderText(step.reminder())).orElse("");
	}

	private void readUp(String about, String toDo, int lines) {
		gold = Ui.wrap(about, w, lines);
		sheet = Ui.wrap(toDo, w, lines - gold.size());
		boolean cut = Stream.concat(gold.stream(), sheet.stream()).anyMatch(line -> line.endsWith("…")) || sheet.isEmpty() && !toDo.isEmpty();
		wholeText = cut ? (about.isEmpty() ? "" : about + "\n") + toDo : "";
	}

	/** The signs that only this player's character is shown (the Shugenja's Clockwise). */
	private List<SignLook> ownSigns(List<? extends Snapshot.Seat> seats) {
		return seats.getFirst().ownSigns().stream().filter(sign -> seats.stream().allMatch(seat -> seat.ownSigns().contains(sign)))
			.map(sign -> new SignLook(sign, OWN_SIGNS.getOrDefault(sign, "q_custom"), Ui.WHITE, null, () -> add(Shown.word(sign)))).toList();
	}

	/** What only this player's character is shown: the Grimoire, and the cards a script gives them. */
	private List<Special> specials(List<? extends Snapshot.Seat> seats) {
		List<Special> specials = new ArrayList<>();
		if (seats.stream().allMatch(Snapshot.Seat::seesGrimoire)) {
			specials.add(new Special(InfoCard.GRIMOIRE.title() + "…", null, draft.has(GRIMOIRE), this::makeGrimoire));
		}
		seats.getFirst().specialCards().stream().filter(card -> seats.stream().allMatch(seat -> seat.specialCards().contains(card)))
			.forEach(card -> specials.add(new Special(card.title(), SpecialCards.characterOf(card.card()).map(Icons::characterById).orElse(null),
				draft.has(card.card()), () -> pick(card))));
		return specials;
	}

	/** The copy that goes in the message, to change first: as it was left, or a new one. */
	private void makeGrimoire() {
		minecraft.setScreenAndShow(GrimoireEditScreen.forMessage(this, to, draft.grimoire(), copy -> change(draft.withGrimoire(copy))));
	}

	/** A card is picked: it goes in the message, with what the grimoire can fill in for it; or, picked again, out of it. */
	private void pick(NightCard card) {
		int in = draft.indexOf(card.card());
		if (in >= 0) {
			change(draft.withoutCard(in));
			return;
		}
		InfoCard usual = InfoCard.byId(card.card()).filter(USUAL::contains).orElse(null);
		change(draft.withCard(usual == null ? card : card.with(Draft.filledIn(ClientState.state(), to, usual))));
		if (usual == InfoCard.THIS_PLAYER_IS) {
			choosePlayer(seat -> {
				add(Shown.player(seat));
				chooseCharacter(seat.name() + " is…", character -> add(Shown.character(character)));
			});
		} else if (usual == InfoCard.THIS_CHARACTER_SELECTED_YOU) {
			chooseCharacter("This character selected you…", character -> add(Shown.character(character)));
		}
	}

	// ------------------------------------------------------------ what has passed tonight

	/** Tonight's messages to and from the one player it goes to, a line each, the newest last. */
	private void addSaid(List<? extends Snapshot.Seat> seats, int y, int room) {
		List<NightMessage> exchange = seats.size() > 1 ? List.of() : seats.getFirst().exchange();
		int last = exchange.isEmpty() ? 0 : exchange.getLast().id();
		if (last != newest) {
			newest = last;
			said.toEnd();
			if (!exchange.isEmpty() && exchange.getLast().from() == NightMessage.From.PLAYER) {
				forgetNote();
			}
		}
		saidY = y;
		said.show(exchange.size(), room);
		for (int i = 0; i < said.seen(); i++) {
			addRenderableWidget(new Said(y + i * LINE_H, seats.getFirst(), exchange.get(said.first() + i)));
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (Ui.inside(x, y, left, saidY, w, said.seen() * LINE_H) && said.wheel(scrollY)) {
			rebuildWidgets();
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	// ------------------------------------------------------------ drawing

	@Override
	public Component getNarrationMessage() {
		return Component.literal(head());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		if (!wanted()) {
			return;
		}
		g.centeredText(font, head(), width / 2, 8, Ui.WHITE);
		int y = textY;
		for (String line : gold) {
			g.centeredText(font, line, width / 2, y, Ui.GOLD);
			y += LINE_H;
		}
		for (String line : sheet) {
			g.centeredText(font, line, width / 2, y, Ui.GREY);
			y += LINE_H;
		}
		Ui.centred(g, said.arrows(), left + w - 8, saidY + 2, 0.75f, Ui.GREY, false);
		if (!wholeText.isEmpty() && Ui.inside(mx, my, left, textY, w, y - textY)) {
			Ui.tooltip(g, List.of(wholeText.split("\n")), 240, mx, my, width, height);
		}
	}

	/** A line of what has passed: what they were shown, or what they answered. The Grimoire opens again. */
	private final class Said extends ClickButton {
		private final String words;
		private final int colour;

		Said(int y, Snapshot.Seat seat, NightMessage message) {
			this(y, (message.from() == NightMessage.From.PLAYER ? seat.name() + " answered: " : "Shown: ") + message.words()
				+ (message.grimoire() == null ? "" : "…"), message.from() == NightMessage.From.PLAYER ? CardLook.ANSWER : Ui.TEXT_DIM,
				message.grimoire() == null ? null : () -> minecraft.setScreenAndShow(SentGrimoireScreen.to(MessageScreen.this, seat.id(), message)));
		}

		private Said(int y, String words, int colour, Runnable onPress) {
			super(MessageScreen.this.left, y, MessageScreen.this.w - 16, LINE_H, words, onPress);
			this.words = words;
			this.colour = colour;
			if (font.width(words) > getWidth()) {
				tip(words);
			}
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			g.centeredText(font, Ui.fit(words, getWidth()), MessageScreen.this.width / 2, getY() + 1,
				!active ? colour : isHoveredOrFocused() ? Ui.GOLD : Ui.TEXT);
		}
	}
}
