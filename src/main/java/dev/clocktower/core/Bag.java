package dev.clocktower.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The bag: the characters chosen for a game, before they are passed out, and how many of each type a game of this size
 * has beside them.
 *
 * <p>A character is in it once, or more often where its own special feature or another's allows it: the Village Idiot and
 * Legion; any good character with the Atheist. One that is handed to nobody can be chosen too, and then one more is
 * dealt in its place ({@link Featured#dealtInItsPlace}).
 */
public final class Bag {
	/** With one of these the numbers are never the usual ones: no evil at all, or most players Legion. Only the Storyteller chooses them. */
	private static final Set<String> NOT_AT_RANDOM = Set.of(CharacterIds.ATHEIST, "legion");
	/** The Demons and the Minions first: one of them may change how many Outsiders there are, and which others are dealt. */
	private static final List<CharacterType> DRAWN = List.of(CharacterType.DEMON, CharacterType.MINION, CharacterType.OUTSIDER,
		CharacterType.TOWNSFOLK);

	private final List<? extends Featured> characters;
	private final List<? extends Featured> npcs;
	private final Map<String, Integer> outsiders;
	private final int players;
	private final Map<String, Integer> chosen = new LinkedHashMap<>();

	/**
	 * An empty bag.
	 *
	 * @param characters the characters there are to choose from
	 * @param npcs       the Fabled and Loric in the game
	 * @param outsiders  how many more Outsiders a character makes the game have, in place of as many Townsfolk (below 0:
	 *                   fewer), by its id; the others are left out
	 * @param players    how many there are to be dealt a character
	 */
	public Bag(List<? extends Featured> characters, List<? extends Featured> npcs, Map<String, Integer> outsiders, int players) {
		this.characters = characters;
		this.npcs = npcs;
		this.outsiders = outsiders;
		this.players = players;
	}

	/**
	 * Whether a character can be in a game more than once, beside these others: by its own doing (the Village Idiot), or by
	 * that of one of them (the Atheist, the Pope).
	 */
	public static boolean canRepeat(Featured character, Collection<? extends Featured> others) {
		SpecialFeature.Kind all = switch (character.type()) {
			case TOWNSFOLK, OUTSIDER -> SpecialFeature.Kind.MORE_THAN_ONE_GOOD;
			default -> SpecialFeature.Kind.MORE_THAN_ONE_EVIL;
		};
		return character.has(SpecialFeature.Kind.MORE_THAN_ONE) || others.stream().anyMatch(other -> other.has(all));
	}

	/** Whether this one can be in the bag more than once, with what else is in it and the Fabled and Loric in the game. */
	public boolean canRepeat(Featured character) {
		List<Featured> others = new ArrayList<>(npcs);
		characters.stream().filter(other -> count(other.id()) > 0).forEach(others::add);
		return canRepeat(character, others);
	}

	/** How often a character is in it. */
	public int count(String id) {
		return chosen.getOrDefault(id, 0);
	}

	/** Every character in it, each as often as it is. */
	public List<String> ids() {
		List<String> ids = new ArrayList<>();
		chosen.forEach((id, count) -> ids.addAll(Collections.nCopies(count, id)));
		return ids;
	}

	/** One more of a character goes in. */
	public void add(String id) {
		chosen.merge(id, 1, Integer::sum);
	}

	/** One of a character comes out. */
	public void takeOut(String id) {
		chosen.computeIfPresent(id, (key, count) -> count > 1 ? count - 1 : null);
	}

	/** A click on a character: one more goes in, or one that is in it and can't be more than once comes out again. */
	public void click(Featured character) {
		if (count(character.id()) > 0 && !canRepeat(character)) {
			chosen.remove(character.id());
		} else {
			add(character.id());
		}
	}

	public void clear() {
		chosen.clear();
	}

	/** How many characters of a type are in it, those that aren't dealt among them. */
	public int count(CharacterType type) {
		return characters.stream().filter(character -> character.type() == type).mapToInt(character -> count(character.id())).sum();
	}

	/** How many of a type the game needs, with what the characters in it change; 0 of each at a table of the wrong size. */
	public int needed(CharacterType type) {
		if (!Distribution.isFor(players)) {
			return 0;
		}
		int added = chosen.entrySet().stream().mapToInt(entry -> outsiders.getOrDefault(entry.getKey(), 0) * entry.getValue()).sum();
		int inPlaceOfOthers = characters.stream().filter(character -> character.dealtInItsPlace().filter(type::equals).isPresent())
			.mapToInt(character -> count(character.id())).sum();
		return Distribution.forPlayerCount(players).withOutsiders(added).countOf(type) + inPlaceOfOthers;
	}

	/** How many are handed to players. */
	public int dealt() {
		return ids().size() - characters.stream().filter(character -> character.dealtInItsPlace().isPresent())
			.mapToInt(character -> count(character.id())).sum();
	}

	/** Whether there is one for every player. */
	public boolean isFull() {
		return players > 0 && dealt() == players;
	}

	/**
	 * Fills it with a random set of the right numbers, each character once; for a table of the wrong size it stays empty.
	 * Where there are too few of a type, more Townsfolk make up for them. (The Atheist and Legion never come up.)
	 */
	public void shuffle(Random random) {
		clear();
		if (!Distribution.isFor(players)) {
			return;
		}
		for (CharacterType type : DRAWN) {
			List<String> left = new ArrayList<>(characters.stream().filter(character -> character.type() == type).map(Featured::id)
				.filter(id -> !NOT_AT_RANDOM.contains(id)).toList());
			Collections.shuffle(left, random);
			while (!left.isEmpty() && (count(type) < needed(type) || type == CharacterType.TOWNSFOLK && dealt() < players)) {
				add(left.removeFirst());
			}
		}
	}
}
