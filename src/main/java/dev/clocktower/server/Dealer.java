package dev.clocktower.server;

import dev.clocktower.core.Bag;
import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.ability.Abilities;
import dev.clocktower.core.script.Script;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Deals a setup from a script: a random {@link Bag}, or the characters the Storyteller chose, one to each player at
 * random. The Storyteller can change anything afterwards.
 *
 * <p>Some characters are chosen but handed to nobody: one more of another type is dealt in their place. The Drunk's and
 * the Marionette's reminder tokens go beside a player who holds another character; Lil' Monsta is nobody's.
 *
 * <p>The Demon's bluffs are never chosen here: they are the Storyteller's to pick.
 */
final class Dealer {
	/**
	 * @param characters the character each seat is dealt
	 * @param secretly   for each seat that is secretly a character that isn't dealt (the Drunk): that character
	 * @param nobodys    the characters in the game that no player has (Lil' Monsta)
	 */
	record Deal(Map<Integer, RoleDefinition> characters, Map<Integer, RoleDefinition> secretly, List<RoleDefinition> nobodys,
	            List<String> notes) {
	}

	private Dealer() {
	}

	static Deal deal(Game game, Script script, Random random) {
		// (Refuses a table of the wrong size.)
		Distribution.forPlayerCount(players(game).size());
		Bag bag = bag(game, script.characters());
		bag.shuffle(random);
		if (!bag.isFull()) {
			throw new GameRuleException("The script has too few characters for " + players(game).size() + " players.");
		}
		List<String> notes = List.of(CharacterType.DEMON, CharacterType.MINION, CharacterType.OUTSIDER).stream()
			.filter(type -> bag.count(type) < bag.needed(type))
			.map(type -> "Only " + bag.count(type) + " of " + bag.needed(type) + " " + type.displayName(bag.needed(type))
				+ ": the script has no more to deal at random. There are more Townsfolk instead.").toList();
		return assign(game, bag, bag.ids().stream().map(id -> script.find(id).orElseThrow()).toList(), random, notes);
	}

	/**
	 * Deals the characters the Storyteller chose, one to each player at random. A character that isn't dealt (the
	 * Drunk) is chosen on top of one for each player.
	 */
	static Deal dealChosen(Game game, Random random, List<RoleDefinition> chosen) {
		int players = players(game).size();
		long dealt = chosen.stream().filter(role -> role.dealtInItsPlace().isEmpty()).count();
		if (dealt != players) {
			String notDealt = chosen.stream().flatMap(role -> role.dealtInItsPlace().stream().map(type -> role.name() + " (one more "
				+ type.displayName() + " in its place)")).collect(Collectors.joining(", "));
			throw new GameRuleException(dealt + " characters were chosen to deal to " + players + " players."
				+ (notDealt.isEmpty() ? "" : " Not dealt: " + notDealt + "."));
		}
		Bag bag = bag(game, chosen.stream().distinct().toList());
		chosen.forEach(role -> bag.add(role.id()));
		return assign(game, bag, chosen, random, List.of());
	}

	private static Bag bag(Game game, List<RoleDefinition> characters) {
		return new Bag(characters, game.fabled(), Abilities.outsidersAdded(characters), players(game).size());
	}

	private static List<Seat> players(Game game) {
		return game.seats().stream().filter(seat -> !seat.isTraveller()).toList();
	}

	/** Hands the chosen characters out at random, and then finds a player for each that isn't handed out itself. */
	private static Deal assign(Game game, Bag bag, List<RoleDefinition> chosen, Random random, List<String> notes) {
		List<Seat> players = players(game);
		List<RoleDefinition> dealt = shuffled(chosen.stream().filter(role -> role.dealtInItsPlace().isEmpty()).toList(), random);
		Map<Integer, RoleDefinition> characters = new LinkedHashMap<>();
		for (int i = 0; i < players.size(); i++) {
			characters.put(players.get(i).id(), dealt.get(i));
		}
		Map<Integer, RoleDefinition> secretly = new LinkedHashMap<>();
		List<RoleDefinition> nobodys = new ArrayList<>();
		List<String> said = new ArrayList<>(notes);
		// Whoever is secretly another holds one of what there is one too many of, so that the numbers come out right: a
		// Townsfolk, or the Outsider the Storyteller chose instead.
		CharacterType spare = bag.count(CharacterType.OUTSIDER) > bag.needed(CharacterType.OUTSIDER) ? CharacterType.OUTSIDER : CharacterType.TOWNSFOLK;
		// With somebody evil in the game no one can really be the Atheist: whoever holds it comes first. With nobody evil the
		// Atheist is to be true.
		boolean evil = bag.count(CharacterType.MINION) + bag.count(CharacterType.DEMON) > 0;
		// (The Marionette first: it has the fewest seats to go to.)
		chosen.stream().filter(role -> role.dealtInItsPlace().isPresent())
			.sorted(Comparator.comparing(role -> !role.id().equals(CharacterIds.MARIONETTE))).forEach(role -> {
				if (!role.isAToken()) {
					nobodys.add(role);
					return;
				}
				IntPredicate atheist = seat -> characters.get(seat).id().equals(CharacterIds.ATHEIST);
				List<Integer> can = shuffled(characters.keySet().stream().filter(seat -> !secretly.containsKey(seat)
					&& Game.canBeSecretly(role, characters.get(seat).type()) && (evil || !atheist.test(seat))).toList(), random);
				List<Integer> able = Stream.<IntPredicate>of(atheist, seat -> characters.get(seat).type() == spare, seat -> true)
					.map(first -> can.stream().filter(first::test).toList()).filter(some -> !some.isEmpty()).findFirst().orElse(List.of());
				if (able.isEmpty()) {
					said.add("No player is left to be the " + role.name() + "; put its token on someone by hand.");
				} else if (role.id().equals(CharacterIds.MARIONETTE)) {
					secretly.put(besideTheDemon(game, characters, secretly.keySet(), able, random), role);
				} else {
					secretly.put(able.getFirst(), role);
				}
			});
		return new Deal(characters, secretly, nobodys, said);
	}

	/**
	 * A seat next to the Demon's for the Marionette: one of those {@code able} to be it if there is one there; otherwise
	 * one of them swaps characters with a player beside the Demon. With no Demon dealt, or its neighbours {@code taken} (by
	 * another Marionette), any of them.
	 */
	private static int besideTheDemon(Game game, Map<Integer, RoleDefinition> characters, Set<Integer> taken, List<Integer> able, Random random) {
		List<Integer> circle = game.seats().stream().map(Seat::id).toList();
		List<Integer> beside = shuffled(characters.keySet().stream().filter(seat -> characters.get(seat).type() == CharacterType.DEMON)
			.map(circle::indexOf).flatMap(at -> Stream.of(at + 1, at - 1)).map(at -> circle.get(Math.floorMod(at, circle.size())))
			.filter(seat -> characters.containsKey(seat) && characters.get(seat).type() != CharacterType.DEMON && !taken.contains(seat)).toList(), random);
		if (beside.isEmpty()) {
			return able.getFirst();
		}
		return beside.stream().filter(able::contains).findFirst().orElseGet(() -> {
			int there = beside.getFirst();
			characters.put(able.getFirst(), characters.put(there, characters.get(able.getFirst())));
			return there;
		});
	}

	private static <T> List<T> shuffled(Collection<T> all, Random random) {
		List<T> copy = new ArrayList<>(all);
		Collections.shuffle(copy, random);
		return copy;
	}
}
