package dev.clocktower.client;

import dev.clocktower.client.ui.ClickButton;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.PieceKind;
import dev.clocktower.core.SpecialCards;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * How the night's cards look, and what is on them: the same in the message the Storyteller puts together and on the player's
 * screen. A card has a back of its own colour with a large sign on it and its words along the bottom; what is on it is in
 * boxes: a player with their face, a character with its icon, a word.
 */
final class CardLook {
	static final int BOX_H = 16;
	/** What only one character brings is in orange, as in the app. */
	static final int SPECIAL = 0xFFB0622A;
	/** What a player has answered. */
	static final int ANSWER = 0xFF9FE0A0;
	/** Laid over what isn't new any more. */
	static final int OLD = 0x78080810;
	/** Laid over a card that is in the message already. */
	static final int PICKED = 0xA0101014;
	/** The least height a card has its sign at: under it there is only room for its words. */
	private static final int SIGN_FROM = 62;
	private static final int GOOD = 0xFF3A6EA8;
	private static final int EVIL = 0xFFA83A3A;
	private static final int PLAIN = 0xFF3C3A46;
	private static final int PICTURE = 12;
	private static final int FACE = 8;

	/** A card's back: its colour, and the sign drawn large on it. */
	private record Back(int colour, String sign) {
	}

	private static final Back OTHER = new Back(0xFF8A5A3A, "✉");
	private static final Map<InfoCard, Back> BACKS = Map.ofEntries(Map.entry(InfoCard.USE_YOUR_ABILITY, new Back(0xFF8A5A3A, "?")),
		Map.entry(InfoCard.MAKE_A_CHOICE, new Back(0xFF8A5A3A, "⚖")), Map.entry(InfoCard.NOT_IN_PLAY, new Back(0xFF3A6EA8, "✗")),
		Map.entry(InfoCard.THIS_IS_THE_DEMON, new Back(0xFFA83A3A, "☠")), Map.entry(InfoCard.THESE_ARE_YOUR_MINIONS, new Back(0xFFA83A3A, "♟")),
		Map.entry(InfoCard.THE_OTHER_MINIONS, new Back(0xFFA83A3A, "♟")), Map.entry(InfoCard.YOU_ARE, new Back(0xFF7A4AA0, "☺")),
		Map.entry(InfoCard.THIS_PLAYER_IS, new Back(0xFF7A4AA0, "☞")), Map.entry(InfoCard.THIS_CHARACTER_SELECTED_YOU, new Back(0xFF3F8A4A, "✋")));

	private CardLook() {
	}

	/** The colour of a card's back. */
	static int colour(String card) {
		return special(card) ? SPECIAL : back(card).colour();
	}

	private static Back back(String card) {
		return InfoCard.byId(card).map(known -> BACKS.getOrDefault(known, OTHER)).orElse(OTHER);
	}

	/** Whether only one character brings it: the Grimoire, or a card a script gives a character of its own. */
	private static boolean special(String card) {
		return card.equals(InfoCard.GRIMOIRE.id()) || SpecialCards.characterOf(card).isPresent();
	}

	/** A card: its back, its sign, and its words small and in capitals along the bottom. */
	private static void draw(GuiGraphicsExtractor g, String card, String title, int x, int y, int w, int h, boolean lit) {
		Ui.sprite(g, "card", x, y, w, h, lit ? brighter(colour(card)) : colour(card));
		boolean sign = h >= SIGN_FROM;
		float scale = scale(w);
		int lineH = lineHeight(w);
		List<String> lines = words(title, w, h);
		if (sign) {
			drawSign(g, card, x + w / 2, y + (int) (h * 0.36f), w);
		}
		int top = sign ? y + h - 5 - lines.size() * lineH : y + (h - lines.size() * lineH) / 2;
		for (String line : lines) {
			Ui.centred(g, line, x + w / 2, top, scale, Ui.WHITE, true);
			top += lineH;
		}
	}

	private static float scale(int w) {
		return w >= 60 ? 0.75f : 0.5f;
	}

	private static int lineHeight(int w) {
		return w >= 60 ? 8 : 6;
	}

	/** A card's words, in the lines a card this large has for them. */
	private static List<String> words(String title, int w, int h) {
		return Ui.wrap(title.toUpperCase(Locale.ROOT), (int) ((w - 4) / scale(w)), Math.max(1, (h >= SIGN_FROM ? h / 2 : h - 6) / lineHeight(w)));
	}

	/** Whether a card this large has room for all of its words. */
	private static boolean isWhole(String title, int w, int h) {
		return words(title, w, h).stream().noneMatch(line -> line.endsWith("…"));
	}

	/** The large sign in the upper part of a card this wide: whose card it is, the Grimoire's book, or the card's own. */
	private static void drawSign(GuiGraphicsExtractor g, String card, int cx, int cy, int w) {
		Optional<String> whose = SpecialCards.characterOf(card);
		int picture = Icons.crispSize(w * 5 / 8);
		if (whose.isPresent()) {
			Snapshot.Character character = Icons.characterById(whose.get());
			Icons.draw(g, character, Icons.usualTeam(character), cx - picture / 2, cy - picture / 2, picture, Ui.WHITE);
		} else if (card.equals(InfoCard.GRIMOIRE.id())) {
			Ui.sprite(g, "q_grimoire", cx - picture / 2, cy - picture / 2, picture, picture);
		} else {
			float big = Math.max(2f, w / 16f);
			Ui.centred(g, back(card).sign(), cx, (int) (cy - 4 * big), big, 0xD8FFFFFF, false);
		}
	}

	static int brighter(int argb) {
		int r = Math.min(255, (argb >> 16 & 0xFF) + 40);
		int gr = Math.min(255, (argb >> 8 & 0xFF) + 40);
		int b = Math.min(255, (argb & 0xFF) + 40);
		return 0xFF000000 | r << 16 | gr << 8 | b;
	}

	/** A card on a screen: to pick, or to look at. Words there is no room for are whole under the mouse. */
	static final class CardButton extends ClickButton {
		private final NightCard card;
		private final int over;

		/**
		 * @param over    what is laid over it: {@link #PICKED}, {@link #OLD} (while the mouse isn't on it), or 0 for nothing
		 * @param click   what a click does, in words, for under the mouse; "" where that says itself
		 * @param onPress what a click does; null for one that is only looked at
		 */
		CardButton(int x, int y, int w, int h, NightCard card, int over, String click, Runnable onPress) {
			super(x, y, w, h, card.words(), onPress);
			this.card = card;
			this.over = over;
			if (!click.isEmpty() || !isWhole(card.title(), w, h)) {
				tip(card.title() + (click.isEmpty() ? "" : "\n" + click));
			}
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			boolean lit = active && isHoveredOrFocused() && over != PICKED;
			CardLook.draw(g, card.card(), card.title(), getX(), getY(), getWidth(), getHeight(), lit);
			if (over != 0 && !lit) {
				g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), over);
			}
		}
	}

	/**
	 * A box with something of a message in it: a card's words, or a thing on a card. A click, where it does something, takes
	 * it out. Its words are cut where the box is too narrow for them, and whole under the mouse.
	 */
	static final class Box extends ClickButton {
		private final String words;
		private final int colour;
		private final Snapshot.Character character;
		private final UUID face;
		private boolean old;

		private Box(String words, int colour, Snapshot.Character character, UUID face, Runnable takeOut) {
			super(0, 0, Ui.font().width(words) + 8 + (character != null ? PICTURE : face != null ? FACE + 2 : 0), BOX_H, words, takeOut);
			this.words = words;
			this.colour = colour;
			this.character = character;
			this.face = face;
			tip(takeOut == null ? words : words + "\nClick: take it out");
		}

		/** A card's words, in the colour of its back. */
		static Box of(NightCard card, Runnable takeOut) {
			Snapshot.Character whose = SpecialCards.characterOf(card.card()).map(Icons::characterById).orElse(null);
			return new Box(card.title(), CardLook.colour(card.card()), whose, null, takeOut);
		}

		/** A thing on a card. */
		static Box of(Shown piece, Runnable takeOut) {
			Snapshot.Seat seat = piece.kind() == PieceKind.PLAYER ? ClientState.seat(Integer.parseInt(piece.value())) : null;
			Snapshot.Character character = piece.kind() == PieceKind.CHARACTER ? Icons.characterById(piece.value()) : null;
			return new Box(piece.label(), colourOf(piece, seat, character), character, seat == null ? null : ClientState.uuid(seat.uuid()), takeOut);
		}

		/** How many more there are than there is room for ("+3"): which, under the mouse. */
		static Box more(List<Shown> unseen) {
			Box more = new Box("+" + unseen.size(), PLAIN, null, null, null);
			more.tip(String.join(", ", unseen.stream().map(Shown::label).toList()));
			return more;
		}

		/** A player by their side (which only the Storyteller's grimoire knows), a character by its type, Good and Evil by name. */
		private static int colourOf(Shown piece, Snapshot.Seat seat, Snapshot.Character character) {
			return switch (piece.kind()) {
				case PLAYER -> seat == null || seat.team() == null ? PLAIN : seat.team() == Team.EVIL ? EVIL : GOOD;
				case CHARACTER -> switch (character.type()) {
					case TOWNSFOLK -> GOOD;
					case OUTSIDER -> 0xFF3A8FA8;
					case MINION -> 0xFFB0562A;
					case DEMON -> EVIL;
					case TRAVELLER -> 0xFF7A4AA0;
					case null, default -> 0xFF8A6A1A;
				};
				case WORD, GRIMOIRE -> piece.value().equalsIgnoreCase("good") ? GOOD : piece.value().equalsIgnoreCase("evil") ? EVIL : PLAIN;
			};
		}

		/** Dimmed, for what isn't new any more. */
		void dim(boolean isOld) {
			old = isOld;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			int x = getX();
			int y = getY();
			g.fill(x, y, x + getWidth(), y + BOX_H, colour);
			g.outline(x, y, getWidth(), BOX_H, active && isHoveredOrFocused() ? Ui.WHITE : brighter(colour));
			int tx = x + 4;
			if (character != null) {
				Icons.draw(g, character, null, x + 2, y + 2, PICTURE, Ui.WHITE);
				tx += PICTURE;
			} else if (face != null) {
				Faces.draw(g, face, x + 4, y + 4, FACE, Ui.WHITE);
				tx += FACE + 2;
			}
			g.text(Ui.font(), Ui.fit(words, x + getWidth() - tx - 3), tx, y + 4, Ui.WHITE, true);
			if (old) {
				g.fill(x, y, x + getWidth(), y + BOX_H, OLD);
			}
		}
	}
}
