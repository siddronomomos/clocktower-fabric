package dev.clocktower.server;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.ability.Abilities;
import dev.clocktower.core.script.Script;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Deals a setup from a script: at random (the standard numbers for the player count, adjusted by setup-changing
 * characters), or the characters the Storyteller chose. The Storyteller can change anything afterwards.
 *
 * <p>A character that only believes it is a Townsfolk (the Drunk) is never dealt: nobody is handed that token. One
 * more Townsfolk is dealt in its place, and one of the Townsfolk gets its reminder token: they are the Drunk.
 *
 * <p>The Demon's bluffs are never chosen here: they are the Storyteller's to pick.
 */
final class Dealer {
	/**
	 * @param characters the character each seat is dealt
	 * @param drunks     for each seat that is secretly a character that isn't dealt (the Drunk): that character
	 */
	record Deal(Map<Integer, RoleDefinition> characters, Map<Integer, RoleDefinition> drunks, List<String> notes) {
	}

	private Dealer() {
	}

	/** True for a character that isn't dealt as a token: it believes it is a Townsfolk, and is a reminder token on one. */
	static boolean notDealt(RoleDefinition role) {
		return role.neverDealt();
	}

	static Deal deal(Game game, Script script, Random random) {
		List<Seat> players = game.seats().stream().filter(s -> !s.isTraveller()).toList();
		Distribution base = Distribution.forPlayerCount(players.size());
		List<String> notes = new ArrayList<>();

		List<RoleDefinition> townsfolk = shuffled(script.charactersOfType(CharacterType.TOWNSFOLK), random);
		List<RoleDefinition> outsiders = shuffled(script.charactersOfType(CharacterType.OUTSIDER), random);
		List<RoleDefinition> minions = shuffled(script.charactersOfType(CharacterType.MINION), random);
		List<RoleDefinition> demons = shuffled(script.charactersOfType(CharacterType.DEMON), random);

		List<RoleDefinition> picked = new ArrayList<>();
		picked.addAll(take(demons, base.demons(), "Demons"));
		picked.addAll(take(minions, base.minions(), "Minions"));

		Distribution adjusted = base;
		for (RoleDefinition role : picked) {
			if (role.behaviour() != null) {
				adjusted = Abilities.create(role.behaviour()).adjustDistribution(adjusted);
			}
		}
		int outsiderCount = Math.max(0, adjusted.outsiders());
		if (outsiderCount > outsiders.size()) {
			notes.add("The script has only " + outsiders.size() + " Outsiders; using more Townsfolk instead.");
			outsiderCount = outsiders.size();
		}
		int townsfolkCount = players.size() - picked.size() - outsiderCount;
		picked.addAll(take(outsiders, outsiderCount, "Outsiders"));
		picked.addAll(take(townsfolk, townsfolkCount, "Townsfolk"));
		return assign(players, picked, townsfolk, random, notes);
	}

	/**
	 * Deals the characters the Storyteller chose, one to each player at random. A character that isn't dealt (the
	 * Drunk) is chosen on top of one for each player.
	 */
	static Deal dealChosen(Game game, Script script, Random random, List<RoleDefinition> chosen) {
		List<Seat> players = game.seats().stream().filter(s -> !s.isTraveller()).toList();
		long dealt = chosen.stream().filter(role -> !notDealt(role)).count();
		if (dealt != players.size()) {
			String drunk = chosen.stream().filter(Dealer::notDealt).map(RoleDefinition::name).findFirst().orElse(null);
			throw new GameRuleException(dealt + " characters were chosen to deal to " + players.size() + " players."
				+ (drunk == null ? "" : " (The " + drunk + " isn't dealt: one more Townsfolk is, and one of the Townsfolk gets its token.)"));
		}
		Set<String> used = new HashSet<>();
		chosen.forEach(role -> used.add(role.id()));
		List<RoleDefinition> spare = shuffled(script.charactersOfType(CharacterType.TOWNSFOLK), random);
		spare.removeIf(role -> used.contains(role.id()));
		return assign(players, new ArrayList<>(chosen), spare, random, new ArrayList<>());
	}

	/**
	 * Hands the picked characters out at random. Each one that isn't dealt (the Drunk) is taken out first: a spare
	 * Townsfolk goes in for it (when the Storyteller chose the set, they chose that Townsfolk already), and one of the
	 * Townsfolk dealt becomes it.
	 */
	private static Deal assign(List<Seat> players, List<RoleDefinition> picked, List<RoleDefinition> spareTownsfolk, Random random,
	                           List<String> notes) {
		List<RoleDefinition> hidden = picked.stream().filter(Dealer::notDealt).toList();
		picked.removeIf(Dealer::notDealt);
		while (picked.size() < players.size()) {
			if (spareTownsfolk.isEmpty()) {
				throw new GameRuleException("The script has no spare Townsfolk to deal in place of the " + hidden.getFirst().name() + ".");
			}
			picked.add(spareTownsfolk.removeFirst());
		}
		Collections.shuffle(picked, random);
		Map<Integer, RoleDefinition> characters = new LinkedHashMap<>();
		for (int i = 0; i < players.size(); i++) {
			characters.put(players.get(i).id(), picked.get(i));
		}
		List<Integer> townsfolkSeats = new ArrayList<>();
		characters.forEach((seatId, role) -> {
			if (role.type() == CharacterType.TOWNSFOLK) {
				townsfolkSeats.add(seatId);
			}
		});
		Collections.shuffle(townsfolkSeats, random);
		Map<Integer, RoleDefinition> drunks = new LinkedHashMap<>();
		for (RoleDefinition role : hidden) {
			if (townsfolkSeats.isEmpty()) {
				notes.add("No Townsfolk is left to be the " + role.name() + "; put its token on someone by hand.");
			} else {
				drunks.put(townsfolkSeats.removeFirst(), role);
			}
		}
		return new Deal(characters, drunks, notes);
	}

	private static List<RoleDefinition> shuffled(List<RoleDefinition> roles, Random random) {
		List<RoleDefinition> copy = new ArrayList<>(roles);
		Collections.shuffle(copy, random);
		return copy;
	}

	private static List<RoleDefinition> take(List<RoleDefinition> pool, int count, String what) {
		if (count < 0) {
			count = 0;
		}
		if (pool.size() < count) {
			throw new GameRuleException("The script has only " + pool.size() + " " + what + ", but " + count
				+ " are needed for this many players.");
		}
		List<RoleDefinition> taken = new ArrayList<>(pool.subList(0, count));
		pool.subList(0, count).clear();
		return taken;
	}
}
