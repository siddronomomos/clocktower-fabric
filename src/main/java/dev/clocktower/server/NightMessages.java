package dev.clocktower.server;

import dev.clocktower.action.Action;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PhaseChange;
import dev.clocktower.core.PieceKind;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.NightMessage;
import dev.clocktower.snapshot.Snapshot.NightMessage.From;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The night's messages between the Storyteller and the players. It reads what a screen put in one and checks all of it
 * before any of it is sent, puts it before its player (in their chat, and on their screen), and keeps it until day comes.
 * What follows for the night's steps (an answer told, a step done) is the {@link NightHelper}'s.
 */
final class NightMessages {
	/** The most a message holds, each card and each thing on one counted; and the most an answer does. */
	private static final int MOST_PIECES = 40;
	private static final int MOST_IN_AN_ANSWER = 12;

	private final Game game;
	private final NightHelper helper;
	/** A character by its id or name; refuses one it doesn't know. */
	private final Function<String, RoleDefinition> characters;
	/** Puts something before a player, once a show they are in, or that tells them it is night, lets it. */
	private final BiConsumer<Seat, Runnable> putBefore;
	/** Opens a message on a player's screen. */
	private final BiConsumer<Seat, NightMessage> open;
	/** The number of each player's last message or answer, by seat. */
	private final Map<Integer, Integer> lastId = new HashMap<>();

	/** The messages since dawn, by seat, oldest first. */
	private Map<Integer, List<NightMessage>> kept = new HashMap<>();
	/**
	 * Those from before that dawn, until the town knows of it ({@link #changeSeen}): that is at once, or once it has seen
	 * how the last day's execution ended, as their going would tell of it.
	 */
	private Map<Integer, List<NightMessage>> stillThere = Map.of();

	NightMessages(Game game, NightHelper helper, Function<String, RoleDefinition> characters, BiConsumer<Seat, Runnable> putBefore,
		BiConsumer<Seat, NightMessage> open) {
		this.game = game;
		this.helper = helper;
		this.characters = characters;
		this.putBefore = putBefore;
		this.open = open;
	}

	// ======================================================= tonight's

	/** Tonight's messages to a player, and their answers, in order. */
	List<NightMessage> of(int seatId) {
		return Stream.of(stillThere, kept).flatMap(messages -> messages.getOrDefault(seatId, List.of()).stream()).toList();
	}

	/** Dawn or dusk. At dawn the night's messages go. (Not at a dusk that a win keeps day: their going would tell of it.) */
	void newPhase(PhaseChange change) {
		if (change instanceof PhaseChange.Dawn) {
			if (stillThere.isEmpty()) {
				stillThere = kept;
			}
			kept = new HashMap<>();
		}
	}

	/** The town knows what phase it is by now. */
	void changeSeen() {
		stillThere = Map.of();
	}

	/** Keeps a message with tonight's. */
	NightMessage keep(Seat seat, From from, List<NightCard> cards) {
		// (The night as the town has it: an answer during the show that ends the day is of the day.)
		NightMessage message = new NightMessage(lastId.merge(seat.id(), 1, Integer::sum), game.publicPhase().isNight() ? game.night() : 0, from, cards);
		kept.computeIfAbsent(seat.id(), id -> new ArrayList<>()).add(message);
		return message;
	}

	// ======================================================= what the Storyteller sends

	/** One card, with these on it. */
	static NightMessage message(InfoCard card, List<Shown> items) {
		return NightMessage.unsent(List.of(NightCard.of(card, items)));
	}

	/** Who a player is: their side, where they are told of it (else null), and their character. */
	static NightMessage youAre(Team side, RoleDefinition character) {
		return message(InfoCard.YOU_ARE, Stream.concat(Stream.ofNullable(side).map(Shown::side), Stream.of(shown(character))).toList());
	}

	static Shown shown(Seat seat) {
		return Shown.player(seat.id(), seat.name());
	}

	static Shown shown(RoleDefinition role) {
		return Shown.character(role.id(), role.name());
	}

	/**
	 * What the Storyteller put together on their screen, read and checked: all of it can be read, and may be sent to each
	 * of these players.
	 */
	NightMessage read(List<Seat> to, List<Action.Card> cards) {
		if (to.isEmpty()) {
			throw new GameRuleException("Nobody is to get it.");
		}
		to.stream().filter(Seat::isEmpty).findFirst().ifPresent(seat -> {
			throw new GameRuleException(seat.name() + " is empty.");
		});
		List<NightCard> read = cards.stream().map(this::card).filter(card -> !(card.title().isEmpty() && card.items().isEmpty())).toList();
		int pieces = read.stream().mapToInt(NightCard::pieces).sum();
		if (pieces == 0) {
			throw new GameRuleException("There is nothing on it yet.");
		}
		if (pieces > MOST_PIECES) {
			throw new GameRuleException("That is too much for one message.");
		}
		saysTheyAre(read).ifPresent(Game::requireSeatable);
		return NightMessage.unsent(read);
	}

	/** Sends a player what the Storyteller has for them: at night it wakes them. */
	void send(Seat seat, NightMessage message) {
		wake(seat);
		put(seat, message);
	}

	/** Sends players a message of the Storyteller's own; the night helper sees whether that was tonight's step. */
	void send(List<Seat> to, NightMessage message) {
		to.forEach(this::wake);
		helper.sends(to, message);
		to.forEach(seat -> put(seat, message));
	}

	private void wake(Seat seat) {
		if (game.phase().isNight()) {
			helper.wake(seat.id());
		}
	}

	/**
	 * Puts it before a player: in their chat, on their screen, and with tonight's messages. From then on they are who it
	 * says they are. It doesn't wake them.
	 */
	void put(Seat seat, NightMessage message) {
		putBefore.accept(seat, () -> {
			NightMessage sent = keep(seat, From.STORYTELLER, message.cards());
			game.sendPrivate(seat.id(), sent.words());
			open.accept(seat, sent);
			tellThemWhoTheyAre(seat, message);
		});
	}

	/**
	 * A card that says who they are is how a player learns of a change the Storyteller made quietly: from now on their own
	 * screen shows what the card said. (Not whoever babysits Lil' Monsta tonight: they are shown its token, and keep their
	 * own character.)
	 */
	void tellThemWhoTheyAre(Seat seat, NightMessage message) {
		saysTheyAre(message.cards()).filter(said -> !game.isNobodys(said.id())).ifPresent(said -> helper.tellCharacter(seat, said));
		message.cards().stream().filter(card -> card.is(InfoCard.YOU_ARE)).flatMap(card -> card.items().stream())
			.filter(item -> item.kind() == PieceKind.WORD).map(item -> alignmentIn(item.label())).flatMap(Optional::stream).findFirst()
			.ifPresent(said -> game.tellAlignment(seat.id(), said));
	}

	/** The one character on a "You are" card: with none, or a choice of them, it doesn't say who they are. */
	private Optional<RoleDefinition> saysTheyAre(List<NightCard> cards) {
		List<String> named = cards.stream().filter(card -> card.is(InfoCard.YOU_ARE)).flatMap(card -> card.items().stream())
			.filter(item -> item.kind() == PieceKind.CHARACTER).map(Shown::value).toList();
		return named.size() == 1 ? Optional.of(characters.apply(named.getFirst())) : Optional.empty();
	}

	/** "Good" or "Evil" among the words, if either is there. */
	private static Optional<Team> alignmentIn(String text) {
		for (String word : text.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
			if (word.equals("good")) {
				return Optional.of(Team.GOOD);
			}
			if (word.equals("evil")) {
				return Optional.of(Team.EVIL);
			}
		}
		return Optional.empty();
	}

	// ======================================================= what a player answers

	/** Keeps what a player answers, once it is read and checked. Only when the Storyteller has sent them something. */
	NightMessage answer(Seat seat, List<Action.CardItem> items) {
		if (game.publicPhase() == Phase.ENDED || of(seat.id()).isEmpty()) {
			throw new GameRuleException("The Storyteller hasn't sent you a message tonight.");
		}
		List<Shown> answer = items(items);
		if (answer.isEmpty()) {
			throw new GameRuleException("Pick something to answer with.");
		}
		if (answer.size() > MOST_IN_AN_ANSWER) {
			throw new GameRuleException("That answer is too long.");
		}
		return keep(seat, From.PLAYER, List.of(NightCard.loose(answer)));
	}

	// ======================================================= reading what a screen sent

	private NightCard card(Action.Card card) {
		List<Shown> items = items(card.items());
		if (card.card().isEmpty()) {
			return NightCard.loose(items);
		}
		return NightCard.of(InfoCard.byId(card.card()).orElseThrow(() -> new GameRuleException("Unknown card \"" + card.card() + "\".")), items);
	}

	/** What was put on a card, in the order it was put there. */
	private List<Shown> items(List<Action.CardItem> items) {
		return items.stream().map(this::item).flatMap(Optional::stream).toList();
	}

	/** One thing put on a card; nothing for a blank word. */
	private Optional<Shown> item(Action.CardItem item) {
		return switch (item.pieceKind()) {
			case PLAYER -> {
				try {
					yield Optional.of(shown(game.seat(Integer.parseInt(item.value()))));
				} catch (NumberFormatException e) {
					throw new GameRuleException("A player on a card is given by seat number.");
				}
			}
			case CHARACTER -> Optional.of(shown(characters.apply(item.value())));
			case WORD, GRIMOIRE -> {
				String word = item.value().strip();
				yield word.isEmpty() ? Optional.empty() : Optional.of(Shown.word(word));
			}
		};
	}
}
