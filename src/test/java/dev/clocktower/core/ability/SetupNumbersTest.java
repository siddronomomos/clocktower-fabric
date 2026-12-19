package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Distribution;
import dev.clocktower.core.RoleDefinition;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The setup's numbers with the characters that change them in play: what they come to, and what the start of a game
 * says of them.
 */
class SetupNumbersTest {
	private static final String FINE = ". This is fine only if a character in play changes the setup.";

	/** What the start check says of a table seated with these characters. */
	private static List<String> said(String... characters) {
		return Table.of(characters).game().startWarnings();
	}

	@Test
	void theUsualNumbersStayWithNoCharacterThatChangesThem() {
		for (int players = Distribution.MIN_PLAYERS; players <= Distribution.MAX_PLAYERS; players++) {
			Distribution usual = Distribution.forPlayerCount(players);
			assertEquals(usual, Abilities.setupWith(usual, List.of()));
			// (The Recluse has no behaviour; the Imp's and the Poisoner's leave the numbers alone.)
			assertEquals(usual, Abilities.setupWith(usual, List.of(Table.role("imp"), Table.role("poisoner"), Table.role("recluse"))));
		}
	}

	@Test
	void eachCharacterChangesTheUsualNumbersByItsOwn() {
		for (int players = Distribution.MIN_PLAYERS; players <= Distribution.MAX_PLAYERS; players++) {
			Distribution usual = Distribution.forPlayerCount(players);
			int townsfolk = usual.townsfolk();
			int outsiders = usual.outsiders();
			assertEquals(new Distribution(townsfolk - 2, outsiders + 2, usual.minions(), usual.demons()),
				Abilities.setupWith(usual, List.of(Table.role("baron"))), players + " players");
			assertEquals(new Distribution(townsfolk - 1, outsiders + 1, usual.minions(), usual.demons()),
				Abilities.setupWith(usual, List.of(Table.role("fanggu"))), players + " players");
			if (outsiders > 0) {
				assertEquals(new Distribution(townsfolk + 1, outsiders - 1, usual.minions(), usual.demons()),
					Abilities.setupWith(usual, List.of(Table.role("vigormortis"))), players + " players");
			}
		}
	}

	@Test
	void charactersAddUpInAnyOrderAndOneGivenTwiceCountsTwice() {
		Distribution usual = Distribution.forPlayerCount(9);
		RoleDefinition baron = Table.role("baron");
		RoleDefinition fangGu = Table.role("fanggu");
		assertEquals(new Distribution(2, 5, 1, 1), Abilities.setupWith(usual, List.of(baron, fangGu)));
		assertEquals(new Distribution(2, 5, 1, 1), Abilities.setupWith(usual, List.of(fangGu, baron)));
		assertEquals(new Distribution(1, 6, 1, 1), Abilities.setupWith(usual, List.of(baron, baron)));
	}

	@Test
	void theFangGuAsksForOneMoreOutsider() {
		assertEquals(List.of(), said("clockmaker", "dreamer", "sweetheart", "klutz", "witch", "fanggu"));
		assertEquals(List.of("Expected 2 Townsfolk for 6 players, found 3" + FINE, "Expected 2 Outsiders for 6 players, found 1" + FINE),
			said("clockmaker", "dreamer", "snakecharmer", "sweetheart", "witch", "fanggu"));
	}

	@Test
	void theVigormortisAsksForOneFewerOutsider() {
		assertEquals(List.of(), said("clockmaker", "dreamer", "snakecharmer", "mathematician", "witch", "vigormortis"));
		assertEquals(List.of("Expected 4 Townsfolk for 6 players, found 3" + FINE, "Expected 0 Outsiders for 6 players, found 1" + FINE),
			said("clockmaker", "dreamer", "snakecharmer", "sweetheart", "witch", "vigormortis"));
	}

	@Test
	void theVigormortisAtATableWithNoOutsiders() {
		// There is no Outsider to take away: the usual numbers stand.
		assertEquals(List.of(), said("clockmaker", "dreamer", "snakecharmer", "witch", "vigormortis"));
		for (int players : List.of(5, 7, 10, 13)) {
			Distribution usual = Distribution.forPlayerCount(players);
			assertEquals(usual, Abilities.setupWith(usual, List.of(Table.role("vigormortis"))), players + " players");
		}
	}

	@Test
	void oneThatAddsOutsidersMeetsOneThatTakesOneAway() {
		Distribution five = Distribution.forPlayerCount(5);
		RoleDefinition vigormortis = Table.role("vigormortis");
		RoleDefinition baron = Table.role("baron");
		assertEquals(new Distribution(2, 1, 1, 1), Abilities.setupWith(five, List.of(vigormortis, baron)));
		assertEquals(new Distribution(2, 1, 1, 1), Abilities.setupWith(five, List.of(baron, vigormortis)));
		assertEquals(List.of(), said("vigormortis", "baron", "clockmaker", "dreamer", "sweetheart"));
	}

	@Test
	void theBaronAndTheFangGuAddUp() {
		assertEquals(List.of(), said("clockmaker", "dreamer", "sweetheart", "klutz", "barber", "baron", "fanggu"));
	}

	@Test
	void aCharacterHeldTwiceChangesTheNumbersTwice() {
		assertEquals(List.of("The character 'baron' is held by 2 players."),
			said("chef", "empath", "monk", "butler", "recluse", "saint", "sweetheart", "baron", "baron", "imp"));
	}

	@Test
	void aPlayerWhoOnlyBelievesTheyAreTheFangGuChangesNothing() {
		Table t = Table.of("clockmaker", "dreamer", "snakecharmer", "lunatic", "witch", "nodashii");
		t.game().tellCharacter(4, Table.role("fanggu"));
		assertEquals(List.of(), t.game().startWarnings());
	}
}
