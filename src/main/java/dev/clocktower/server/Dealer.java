package dev.clocktower.server;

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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Deals a random setup from a script: the standard numbers for the player count,
 * adjusted by setup-changing characters, plus believed characters for drunk
 * characters and three Demon bluffs. The Storyteller can change anything afterwards.
 */
final class Dealer {
	record Deal(Map<Integer, RoleDefinition> characters, Map<Integer, RoleDefinition> believed,
	            List<RoleDefinition> bluffs, List<String> notes) {
	}

	private Dealer() {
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

		Collections.shuffle(picked, random);
		Map<Integer, RoleDefinition> characters = new LinkedHashMap<>();
		for (int i = 0; i < players.size(); i++) {
			characters.put(players.get(i).id(), picked.get(i));
		}

		// Characters that believe they are a Townsfolk get one that isn't in play.
		Map<Integer, RoleDefinition> believed = new LinkedHashMap<>();
		characters.forEach((seatId, role) -> {
			if (role.behaviour() != null && role.behaviour().kind().equals(CharacterIds.normalize("believesTownsfolk"))) {
				if (townsfolk.isEmpty()) {
					notes.add("No spare Townsfolk for the " + role.name() + " to believe in; choose one by hand.");
				} else {
					believed.put(seatId, townsfolk.removeFirst());
				}
			}
		});

		List<RoleDefinition> goodSpares = new ArrayList<>(townsfolk);
		goodSpares.addAll(outsiders);
		Collections.shuffle(goodSpares, random);
		List<RoleDefinition> bluffs = List.copyOf(goodSpares.subList(0, Math.min(3, goodSpares.size())));
		if (bluffs.size() < 3) {
			notes.add("Only " + bluffs.size() + " good characters are left over for Demon bluffs.");
		}
		return new Deal(characters, believed, bluffs, notes);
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
