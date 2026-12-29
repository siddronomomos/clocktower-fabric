package dev.clocktower.grimoire;

import dev.clocktower.action.Action;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.GrimoireCopy;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * A message being put together: by the Storyteller for a player, or by a player for the Storyteller. It is cards in order,
 * each with what is on it; signs and words picked before any card are on a first one with no title. Each step gives a new
 * draft.
 *
 * @param grimoire the copy of the Grimoire that goes with its card; null for none. Without the card it is forgotten: the
 *                 next one begins with the Grimoire as it is then
 */
public record Draft(List<NightCard> cards, GrimoireCopy grimoire) {
	public static final Draft EMPTY = new Draft(List.of());

	public Draft {
		cards = List.copyOf(cards);
		grimoire = cards.stream().anyMatch(card -> card.is(InfoCard.GRIMOIRE)) ? grimoire : null;
	}

	public Draft(List<NightCard> cards) {
		this(cards, null);
	}

	private Draft now(List<NightCard> others) {
		return new Draft(others, grimoire);
	}

	public boolean isEmpty() {
		return cards.isEmpty();
	}

	/** How much is in it: each card, and each thing on one. */
	public int pieces() {
		return cards.stream().mapToInt(NightCard::pieces).sum();
	}

	/** Where that card is in it, counted from 0; -1 if it isn't. */
	public int indexOf(String card) {
		return cards.stream().map(NightCard::card).toList().indexOf(card);
	}

	public boolean has(String card) {
		return indexOf(card) >= 0;
	}

	/** One thing more, on the last card. */
	public Draft with(Shown piece) {
		if (cards.isEmpty()) {
			return now(List.of(NightCard.loose(List.of(piece))));
		}
		List<NightCard> more = new ArrayList<>(cards);
		more.set(more.size() - 1, cards.getLast().with(joined(cards.getLast().items(), List.of(piece))));
		return now(more);
	}

	/** One card more, with what the grimoire filled in for it on it. The first card takes what was picked before it. */
	public Draft withCard(NightCard card) {
		boolean first = cards.size() == 1 && cards.getFirst().title().isEmpty();
		List<Shown> before = first ? cards.getFirst().items() : List.of();
		return now(joined(first ? List.of() : cards, List.of(card.with(joined(card.items(), before)))));
	}

	/** With this copy of the Grimoire, on its card. */
	public Draft withGrimoire(GrimoireCopy copy) {
		List<NightCard> with = has(InfoCard.GRIMOIRE.id()) ? cards : withCard(NightCard.of(InfoCard.GRIMOIRE, List.of())).cards();
		return new Draft(with, copy);
	}

	/** Without that card, and without all that is on it. */
	public Draft withoutCard(int index) {
		List<NightCard> left = new ArrayList<>(cards);
		left.remove(index);
		return now(left);
	}

	/** Without one thing on one of its cards, both counted from 0. */
	public Draft without(int index, int piece) {
		NightCard card = cards.get(index);
		List<Shown> items = new ArrayList<>(card.items());
		items.remove(piece);
		if (items.isEmpty() && card.title().isEmpty()) {
			return withoutCard(index);
		}
		List<NightCard> fewer = new ArrayList<>(cards);
		fewer.set(index, card.with(items));
		return now(fewer);
	}

	/**
	 * The same for other players. A card with no more on it than was filled in for the ones before has what is filled in for
	 * these: who Ann is doesn't go to Bob. The Grimoire goes, unless all of them look at it.
	 */
	public Draft sentTo(Snapshot own, List<Integer> before, List<Integer> players) {
		boolean allLook = own.seats().stream().filter(seat -> players.contains(seat.id())).allMatch(Snapshot.Seat::seesGrimoire);
		return now(cards.stream().filter(card -> allLook || !card.is(InfoCard.GRIMOIRE)).map(card -> InfoCard.byId(card.card())
			.filter(known -> card.items().equals(filledIn(own, before, known))).map(known -> card.with(filledIn(own, players, known))).orElse(card)).toList());
	}

	private static <T> List<T> joined(List<T> some, List<T> more) {
		return Stream.concat(some.stream(), more.stream()).toList();
	}

	/** The message as the Storyteller sends it to these players. */
	public Action.SendMessage toSend(List<Integer> players) {
		return new Action.SendMessage(players, cards.stream().map(card -> new Action.Card(card.card(), items(card))).toList(),
			grimoire == null ? null : GrimoireCopies.toSend(grimoire));
	}

	/** What is on it, as a player answers with it. */
	public List<Action.CardItem> toAnswer() {
		return cards.stream().flatMap(card -> items(card).stream()).toList();
	}

	private static List<Action.CardItem> items(NightCard card) {
		return card.items().stream().map(item -> Action.CardItem.of(item.kind(), item.value())).toList();
	}

	/**
	 * What the Storyteller's grimoire fills in for a card shown to the players in these seats. The Demon and the Minions only
	 * for those who are to learn of them: the Demon also for a Traveller on their side, but not for a Lunatic. Who they are
	 * only for one player.
	 */
	public static List<Shown> filledIn(Snapshot own, List<Integer> seats, InfoCard card) {
		Snapshot.Told minions = own.evilInfo().minions();
		Snapshot.Told demons = own.evilInfo().demons();
		return switch (card) {
			// (Among Legion each learns who the others are.)
			case THIS_IS_THE_DEMON -> demons.seats().containsAll(seats) ? demons.on(card)
				: seats.stream().allMatch(seat -> minions.seats().contains(seat) || isEvilTraveller(own, seat)) ? minions.on(card) : List.of();
			case THE_OTHER_MINIONS -> minions.seats().containsAll(seats) ? minions.on(card) : List.of();
			case THESE_ARE_YOUR_MINIONS -> demons.seats().containsAll(seats) ? demons.on(card) : List.of();
			case NOT_IN_PLAY -> seats.stream().allMatch(seat -> isMisledDemon(own, seat)) ? List.of()
				: own.bluffs().stream().map(Shown::character).toList();
			case YOU_ARE -> seats.size() > 1 ? List.of()
				: own.seats().stream().filter(seat -> seat.id() == seats.getFirst()).findFirst().map(Draft::whoTheyAre).orElse(List.of());
			default -> List.of();
		};
	}

	private static boolean isEvilTraveller(Snapshot own, int id) {
		return own.seats().stream().anyMatch(seat -> seat.id() == id && seat.traveller() != null && seat.team() == Team.EVIL);
	}

	/** Someone who thinks they are the Demon, and isn't (the Lunatic): what they are told is made up. */
	private static boolean isMisledDemon(Snapshot own, int id) {
		return own.seats().stream().filter(seat -> seat.id() == id).anyMatch(seat -> seat.believes() != null
			&& seat.believes().type() == CharacterType.DEMON && !own.evilInfo().demons().seats().contains(id));
	}

	private static List<Shown> whoTheyAre(Snapshot.Seat seat) {
		return Stream.concat(Stream.ofNullable(seat.sideToTell()).map(Shown::side), Stream.ofNullable(seat.character()).map(Shown::character)).toList();
	}
}
