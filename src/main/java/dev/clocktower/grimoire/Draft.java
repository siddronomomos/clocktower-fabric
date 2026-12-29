package dev.clocktower.grimoire;

import dev.clocktower.action.Action;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * A message being put together: by the Storyteller for a player, or by a player for the Storyteller. It is cards in order,
 * each with what is on it; signs and words picked before any card are on a first one with no title. Each step gives a new
 * draft.
 */
public record Draft(List<NightCard> cards) {
	public static final Draft EMPTY = new Draft(List.of());

	public Draft {
		cards = List.copyOf(cards);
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
			return new Draft(List.of(NightCard.loose(List.of(piece))));
		}
		List<NightCard> more = new ArrayList<>(cards);
		more.set(more.size() - 1, cards.getLast().with(joined(cards.getLast().items(), List.of(piece))));
		return new Draft(more);
	}

	/** One card more, with what the grimoire filled in for it on it. The first card takes what was picked before it. */
	public Draft withCard(NightCard card) {
		boolean first = cards.size() == 1 && cards.getFirst().title().isEmpty();
		List<Shown> before = first ? cards.getFirst().items() : List.of();
		return new Draft(joined(first ? List.of() : cards, List.of(card.with(joined(card.items(), before)))));
	}

	/** Without that card, and without all that is on it. */
	public Draft withoutCard(int index) {
		List<NightCard> left = new ArrayList<>(cards);
		left.remove(index);
		return new Draft(left);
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
		return new Draft(fewer);
	}

	private static <T> List<T> joined(List<T> some, List<T> more) {
		return Stream.concat(some.stream(), more.stream()).toList();
	}

	/** What is on it, as a player answers with it. */
	public List<Action.CardItem> toAnswer() {
		return cards.stream().flatMap(card -> items(card).stream()).toList();
	}

	private static List<Action.CardItem> items(NightCard card) {
		return card.items().stream().map(item -> Action.CardItem.of(item.kind(), item.value())).toList();
	}
}
