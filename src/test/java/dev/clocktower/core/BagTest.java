package dev.clocktower.core;

import static dev.clocktower.core.CharacterType.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.ability.Abilities;
import dev.clocktower.server.ServerData;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The characters chosen for a game: how many of each type it asks for, and which can be in it more than once. */
class BagTest {
	private static final List<RoleDefinition> SCRIPT = characters("chef", "empath", "washerwoman", "librarian", "investigator", "monk",
		"soldier", "mayor", "virgin", "slayer", "ravenkeeper", "villageidiot", "atheist", "butler", "drunk", "saint", "recluse",
		"poisoner", "spy", "baron", "marionette", "imp", "legion", "lilmonsta");

	private static List<RoleDefinition> characters(String... ids) {
		return Arrays.stream(ids).map(id -> ServerData.builtInOnly().registry().find(id).orElseThrow()).toList();
	}

	private static Bag bag(int players, List<RoleDefinition> npcs, String... chosen) {
		Bag bag = new Bag(SCRIPT, npcs, Abilities.outsidersAdded(SCRIPT), players);
		List.of(chosen).forEach(bag::add);
		return bag;
	}

	private static void assertNeeds(int townsfolk, int outsiders, int minions, int demons, Bag bag) {
		assertEquals(List.of(townsfolk, outsiders, minions, demons),
			List.of(bag.needed(TOWNSFOLK), bag.needed(OUTSIDER), bag.needed(MINION), bag.needed(DEMON)));
	}

	private static RoleDefinition character(String id) {
		return characters(id).getFirst();
	}

	@Test
	void theCharactersInItChangeWhatItNeeds() {
		assertNeeds(5, 1, 1, 1, bag(8, List.of()));
		assertNeeds(3, 3, 1, 1, bag(8, List.of(), "baron"));
		assertNeeds(6, 1, 1, 1, bag(8, List.of(), "drunk"));
		assertNeeds(6, 1, 1, 1, bag(8, List.of(), "marionette"));
		assertNeeds(5, 1, 2, 1, bag(8, List.of(), "lilmonsta"));
		assertNeeds(5, 3, 2, 1, bag(8, List.of(), "baron", "drunk", "marionette", "lilmonsta"));
		assertNeeds(0, 0, 0, 0, bag(4, List.of(), "drunk"));
	}

	@Test
	void theOnesNobodyIsHandedAreChosenOnTopOfOneForEachPlayer() {
		Bag bag = bag(7, List.of(), "chef", "empath", "washerwoman", "librarian", "monk", "poisoner", "lilmonsta");
		assertEquals(6, bag.dealt());
		assertFalse(bag.isFull());
		bag.add("spy");
		assertTrue(bag.isFull());
		assertEquals(1, bag.count(DEMON));
		assertEquals(2, bag.count(MINION));
	}

	@Test
	void aClickPutsOneInAndTakesItOutAgain() {
		Bag bag = bag(7, List.of());
		bag.click(character("chef"));
		assertEquals(1, bag.count("chef"));
		bag.click(character("chef"));
		assertEquals(0, bag.count("chef"));
		assertEquals(List.of(), bag.ids());
	}

	@Test
	void oneThatCanBeThereMoreOftenGoesInOnceMoreWithEveryClick() {
		Bag bag = bag(7, List.of());
		for (int i = 0; i < 3; i++) {
			bag.click(character("villageidiot"));
		}
		bag.click(character("legion"));
		bag.click(character("legion"));
		assertEquals(3, bag.count("villageidiot"));
		assertEquals(2, bag.count("legion"));
		assertEquals(3, bag.count(TOWNSFOLK));
		assertEquals(List.of("villageidiot", "villageidiot", "villageidiot", "legion", "legion"), bag.ids());
		bag.takeOut("villageidiot");
		assertEquals(2, bag.count("villageidiot"));
		bag.takeOut("chef");
		assertEquals(4, bag.ids().size(), "there was none to take out");
	}

	@Test
	void withTheAtheistOrThePopeAnyCanAndWithoutThemItComesOut() {
		Bag bag = bag(7, List.of(), "chef", "atheist");
		bag.click(character("chef"));
		bag.click(character("saint"));
		bag.click(character("saint"));
		assertEquals(2, bag.count("chef"));
		assertEquals(2, bag.count("saint"));
		bag.click(character("atheist"));
		assertEquals(2, bag.count("atheist"), "even the Atheist");
		bag.takeOut("atheist");
		bag.takeOut("atheist");
		assertFalse(bag.canRepeat(character("chef")));
		bag.click(character("chef"));
		assertEquals(0, bag.count("chef"), "both of them");

		Bag withThePope = bag(7, characters("pope"), "chef");
		withThePope.click(character("chef"));
		withThePope.click(character("poisoner"));
		withThePope.click(character("poisoner"));
		assertEquals(2, withThePope.count("chef"));
		assertEquals(2, withThePope.count("poisoner"));
	}

	@Test
	void aRandomSetHasTheRightNumbersWhateverComesUp() {
		HashSet<String> cameUp = new HashSet<>();
		Random random = new Random(1);
		for (int players = 5; players <= 15; players++) {
			for (int time = 0; time < 60; time++) {
				Bag bag = bag(players, List.of());
				bag.shuffle(random);
				String what = players + " players, time " + time + ": " + bag.ids();
				assertTrue(bag.isFull(), what);
				for (CharacterType type : List.of(MINION, DEMON, OUTSIDER)) {
					assertEquals(Math.min(bag.needed(type), 4), bag.count(type), what);
				}
				assertEquals(bag.ids().size(), new HashSet<>(bag.ids()).size(), what);
				cameUp.addAll(bag.ids());
			}
		}
		HashSet<String> all = new HashSet<>(SCRIPT.stream().map(RoleDefinition::id).toList());
		all.removeAll(List.of("atheist", "legion"));
		assertEquals(all, cameUp, "every one of them comes up in some, but those with whom the numbers are never the usual ones");
	}

	@Test
	void aTableOfTheWrongSizeGetsNoRandomSet() {
		for (int players : new int[] {0, 4, 16}) {
			Bag bag = bag(players, List.of());
			bag.shuffle(new Random(1));
			assertEquals(List.of(), bag.ids(), players + " players");
		}
	}

	@Test
	void moreTownsfolkMakeUpForTooFewOfAnotherType() {
		List<RoleDefinition> few = characters("chef", "empath", "washerwoman", "librarian", "investigator", "monk", "soldier", "baron", "imp");
		Bag bag = new Bag(few, List.of(), Abilities.outsidersAdded(few), 8);
		bag.shuffle(new Random(1));
		assertTrue(bag.isFull());
		assertEquals(0, bag.count(OUTSIDER));
		assertEquals(6, bag.count(TOWNSFOLK));
		Bag tooFew = new Bag(few, List.of(), Abilities.outsidersAdded(few), 12);
		tooFew.shuffle(new Random(1));
		assertFalse(tooFew.isFull());
	}
}
