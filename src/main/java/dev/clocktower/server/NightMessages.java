package dev.clocktower.server;

import dev.clocktower.action.Action;
import dev.clocktower.core.EvilInfo;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PhaseChange;
import dev.clocktower.core.PieceKind;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.SpecialCards;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.GrimoireCopy;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.NightMessage;
import dev.clocktower.snapshot.Snapshot.NightMessage.From;
import dev.clocktower.snapshot.Snapshot.Shown;
import dev.clocktower.snapshot.Snapshot.Told;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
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
	/** Whoever sees it pass. */
	private final OpenEyes eyes;
	/** The number of each player's last message or answer, by seat. */
	private final Map<Integer, Integer> lastId = new HashMap<>();

	/** The messages since dawn, by seat, oldest first. */
	private Map<Integer, List<NightMessage>> kept = new HashMap<>();
	/**
	 * Those from before that dawn, until the town knows of it ({@link #changeSeen}): that is at once, or once it has seen
	 * how the last day's execution ended, as their going would tell of it.
	 */
	private Map<Integer, List<NightMessage>> stillThere = Map.of();
	/** Whoever has been sent something while they were away. */
	private final Set<Integer> away = new HashSet<>();

	NightMessages(Game game, NightHelper helper, Function<String, RoleDefinition> characters, BiConsumer<Seat, Runnable> putBefore,
		BiConsumer<Seat, NightMessage> open, OpenEyes eyes) {
		this.game = game;
		this.helper = helper;
		this.characters = characters;
		this.putBefore = putBefore;
		this.open = open;
		this.eyes = eyes;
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

	/** Someone is back: what was sent them while they were away opens now, if it still stands. */
	void cameBack(Seat seat) {
		List<NightMessage> tonight = of(seat.id());
		if (away.remove(seat.id()) && !tonight.isEmpty()) {
			open.accept(seat, tonight.getLast());
		}
	}

	private NightMessage keep(Seat seat, From from, List<NightCard> cards, GrimoireCopy grimoire) {
		// (The night as the town has it: an answer during the show that ends the day is of the day.)
		NightMessage message = new NightMessage(lastId.merge(seat.id(), 1, Integer::sum), game.publicPhase().isNight() ? game.night() : 0, from,
			cards, grimoire);
		kept.computeIfAbsent(seat.id(), id -> new ArrayList<>()).add(message);
		return message;
	}

	// ======================================================= what the Storyteller sends

	/** One card, with these on it. */
	static NightMessage message(InfoCard card, List<Shown> items) {
		return NightMessage.unsent(List.of(NightCard.of(card, items)), null);
	}

	static NightMessage message(GrimoireCopy grimoire) {
		return NightMessage.unsent(List.of(NightCard.of(InfoCard.GRIMOIRE, List.of())), grimoire);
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
	 *
	 * @param copy the copy of the Grimoire, if one is to go with it
	 */
	NightMessage read(List<Seat> to, List<Action.Card> cards, Supplier<GrimoireCopy> copy) {
		if (to.isEmpty()) {
			throw new GameRuleException("Nobody is to get it.");
		}
		to.stream().filter(Seat::isEmpty).findFirst().ifPresent(seat -> {
			throw new GameRuleException(seat.name() + " is empty.");
		});
		List<NightCard> read = cards.stream().map(card -> card(card, to)).filter(card -> !(card.title().isEmpty() && card.items().isEmpty())).toList();
		int pieces = read.stream().mapToInt(NightCard::pieces).sum();
		if (pieces == 0) {
			throw new GameRuleException("There is nothing on it yet.");
		}
		if (pieces > MOST_PIECES) {
			throw new GameRuleException("That is too much for one message.");
		}
		saysTheyAre(read).ifPresent(Game::requireSeatable);
		long grimoires = read.stream().filter(card -> card.is(InfoCard.GRIMOIRE)).count();
		if (grimoires > 1) {
			throw new GameRuleException("The Grimoire goes in a message once.");
		}
		if (grimoires == 0) {
			return NightMessage.unsent(read, null);
		}
		to.stream().filter(seat -> !SpecialCards.looksAtGrimoire(game, seat)).findFirst().ifPresent(seat -> {
			throw new GameRuleException(seat.name() + "'s character doesn't look at the Grimoire.");
		});
		return NightMessage.unsent(read, copy.get());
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
		List<NightCard> theirs = message.cards().stream().map(card -> forThem(seat, card)).flatMap(Optional::stream).toList();
		if (theirs.isEmpty()) {
			return;
		}
		putBefore.accept(seat, () -> {
			NightMessage sent = keep(seat, From.STORYTELLER, theirs, message.grimoire());
			game.sendPrivate(seat.id(), sent.words());
			if (!seat.isConnected()) {
				away.add(seat.id());
			}
			open.accept(seat, sent);
			tellThemWhoTheyAre(seat, message);
			eyes.shown(seat, sent.words());
		});
	}

	/** Tells a player something in words alone, with no card. It doesn't wake them. */
	void tell(Seat seat, String words) {
		putBefore.accept(seat, () -> {
			game.sendPrivate(seat.id(), words);
			eyes.shown(seat, words);
		});
	}

	/**
	 * A card as one player gets it. Nobody is among "the other Minions" to themself. And a character's own card has that
	 * character's name on it only for whoever believes they are it: to anyone else it is the words alone.
	 */
	private Optional<NightCard> forThem(Seat seat, NightCard card) {
		if (card.is(InfoCard.THE_OTHER_MINIONS)) {
			List<Shown> others = card.items().stream()
				.filter(item -> !(item.kind() == PieceKind.PLAYER && item.value().equals(String.valueOf(seat.id())))).toList();
			return others.isEmpty() ? Optional.empty() : Optional.of(card.with(others));
		}
		boolean anothers = SpecialCards.characterOf(card.card()).filter(of -> seat.shownRole() == null || !of.equals(seat.shownRole().id())).isPresent();
		return Optional.of(anothers ? new NightCard("", card.title(), card.items()) : card);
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

	// ======================================================= what evil learns of each other

	/** What the evil players learn of each other, as the circle stands now: who is told, and the cards for them. */
	Snapshot.EvilInfo evilInfo() {
		EvilInfo evil = game.evilInfo();
		List<Seat> minions = evil.toTell(NightStep.Kind.MINION_INFO);
		List<NightCard> toMinions = new ArrayList<>();
		add(toMinions, InfoCard.THIS_IS_THE_DEMON, players(evil.asDemons()));
		if (minions.size() > 1) {
			add(toMinions, InfoCard.THE_OTHER_MINIONS, players(minions));
		}
		List<NightCard> toDemons = new ArrayList<>();
		if (!evil.isOnlyWhoIsApart()) {
			if (evil.isTheDemonMany()) {
				add(toDemons, InfoCard.THIS_IS_THE_DEMON, players(evil.asDemons()));
			}
			add(toDemons, InfoCard.THESE_ARE_YOUR_MINIONS, players(evil.asMinions()));
			add(toDemons, InfoCard.NOT_IN_PLAY, game.demonBluffs().stream().map(NightMessages::shown).toList());
		}
		evil.apartToTheDemon().forEach(seat -> add(toDemons, InfoCard.THIS_PLAYER_IS, List.of(shown(seat), shown(game.characterOf(seat)))));
		return new Snapshot.EvilInfo(told(minions, toMinions), told(evil.toTell(NightStep.Kind.DEMON_INFO), toDemons));
	}

	private static Told told(List<Seat> seats, List<NightCard> cards) {
		return new Told(seats.stream().map(Seat::id).toList(), cards);
	}

	/** One card more, unless there is nothing on it. */
	private static void add(List<NightCard> cards, InfoCard card, List<Shown> items) {
		if (!items.isEmpty()) {
			cards.add(NightCard.of(card, items));
		}
	}

	private static List<Shown> players(List<Seat> seats) {
		return seats.stream().map(NightMessages::shown).toList();
	}

	/**
	 * Gives the Minions, or the Demon, what they learn at this step, and says to whom. (It doesn't count as waking them:
	 * nobody has to put them to sleep again.)
	 */
	List<Seat> giveEvilInfo(NightStep.Kind step) {
		Told told = evilInfo().at(step);
		List<Seat> to = told.cards().isEmpty() ? List.of() : told.seats().stream().map(game::seat).toList();
		to.forEach(seat -> put(seat, NightMessage.unsent(told.cards(), null)));
		return to;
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
		NightMessage said = keep(seat, From.PLAYER, List.of(NightCard.loose(answer)), null);
		eyes.answered(seat, said.words());
		return said;
	}

	/** The copy of the Grimoire that went with this message to a player. */
	GrimoireCopy grimoire(Seat seat, int messageId) {
		return of(seat.id()).stream().filter(message -> message.id() == messageId && message.grimoire() != null).findFirst()
			.map(NightMessage::grimoire).orElseThrow(() -> new GameRuleException("That Grimoire is gone."));
	}

	// ======================================================= reading what a screen sent

	private NightCard card(Action.Card card, List<Seat> to) {
		List<Shown> items = items(card.items());
		if (card.card().isEmpty()) {
			return NightCard.loose(items);
		}
		Optional<String> own = SpecialCards.characterOf(card.card());
		if (own.isPresent()) {
			// (As the character of whoever it is for has it: the server's files may have changed since the game began.)
			RoleDefinition role = to.stream().map(Seat::shownRole).filter(is -> is != null && is.id().equals(own.get())).findFirst()
				.orElseGet(() -> characters.apply(own.get()));
			SpecialCards.Card special = SpecialCards.find(card.card(), role).orElseThrow(() -> unknown(card));
			return new NightCard(special.id(), Shown.word(special.title()).label(), items);
		}
		return NightCard.of(InfoCard.byId(card.card()).orElseThrow(() -> unknown(card)), items);
	}

	private static GameRuleException unknown(Action.Card card) {
		return new GameRuleException("Unknown card \"" + card.card() + "\".");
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
