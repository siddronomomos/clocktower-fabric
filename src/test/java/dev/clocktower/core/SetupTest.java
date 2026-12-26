package dev.clocktower.core;

import static dev.clocktower.core.TestRoles.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class SetupTest {
	@Test
	void distributionMatchesStandardNumbersFromFiveToFifteenPlayers() {
		int[][] standard = {
			{5, 3, 0, 1, 1}, {6, 3, 1, 1, 1}, {7, 5, 0, 1, 1}, {8, 5, 1, 1, 1}, {9, 5, 2, 1, 1},
			{10, 7, 0, 2, 1}, {11, 7, 1, 2, 1}, {12, 7, 2, 2, 1}, {13, 9, 0, 3, 1}, {14, 9, 1, 3, 1}, {15, 9, 2, 3, 1}};
		for (int[] row : standard) {
			Distribution d = Distribution.forPlayerCount(row[0]);
			assertEquals(new Distribution(row[1], row[2], row[3], row[4]), d, row[0] + " players");
			assertEquals(row[0], d.total());
		}
		assertThrows(GameRuleException.class, () -> Distribution.forPlayerCount(4));
		assertThrows(GameRuleException.class, () -> Distribution.forPlayerCount(16));
	}

	@Test
	void startMovesToFirstNightWithNoWarningsForStandardSetup() {
		Game game = seatedGame(7);
		List<String> warnings = game.start();
		assertEquals(Phase.FIRST_NIGHT, game.phase());
		assertEquals(1, game.night());
		assertTrue(warnings.isEmpty(), warnings::toString);
	}

	@Test
	void startRefusesTooFewPlayersAPlayerWithoutACharacterAndNoDemon() {
		Game four = new Game();
		for (int i = 1; i <= 4; i++) {
			Seat s = four.addPlayer("id" + i, "P" + i);
			four.assignCharacter(s.id(), i == 4 ? IMP : EMPATH);
		}
		assertTrue(assertThrows(GameRuleException.class, four::start).getMessage().contains("5 to 15"));
		assertEquals(Phase.SETUP, four.phase());

		Game late = seatedGame(5);
		late.addPlayer("late", "Late");
		assertEquals("Late has not been given a character.", assertThrows(GameRuleException.class, late::start).getMessage());

		Game noDemon = seatedGame(5);
		noDemon.assignCharacter(5, SPY);
		assertThrows(GameRuleException.class, noDemon::start);
		assertEquals(Phase.SETUP, noDemon.phase());
	}

	@Test
	void startWarnsWhenNumbersDifferFromStandard() {
		Game game = seatedGame(7);
		game.assignCharacter(1, DRUNK); // 4 Townsfolk + 1 Outsider instead of 5 + 0
		List<String> warnings = game.start();
		assertEquals(2, warnings.size());
		assertTrue(warnings.get(0).contains("Expected 5 Townsfolk"));
		assertTrue(warnings.get(1).contains("Expected 0 Outsiders"));
	}

	@Test
	void startWarnsAboutDuplicateCharacters() {
		Game game = seatedGame(5);
		game.assignCharacter(2, EMPATH);
		List<String> warnings = game.start();
		assertTrue(warnings.stream().anyMatch(w -> w.contains("'empath' is held by 2 players")));
	}

	@Test
	void fabledCannotBeGivenToAPlayer() {
		Game game = seatedGame(5);
		assertThrows(GameRuleException.class, () -> game.assignCharacter(1, DOOMSAYER));
		game.addFabled(DOOMSAYER);
		assertEquals(List.of(DOOMSAYER), game.fabled());
	}

	@Test
	void travellerNeedsTravellerCharacterAndDoesNotCountTowardSetup() {
		Game game = seatedGame(5);
		assertThrows(GameRuleException.class, () -> game.addTraveller("t", "Tess", EMPATH, Team.GOOD));
		game.addTraveller("t", "Tess", SCAPEGOAT, Team.EVIL);
		assertEquals(5, game.nonTravellerCount());
		assertTrue(game.start().isEmpty());
	}

	@Test
	void nobodySitsTwiceAndTheCircleHoldsAtMostTwentySeats() {
		Game same = new Game();
		same.addPlayer("same", "A");
		assertThrows(GameRuleException.class, () -> same.addPlayer("same", "B"));

		Game game = new Game();
		for (int i = 0; i < Game.MAX_SEATS; i++) {
			game.addPlayer("id" + i, "P" + i);
		}
		assertThrows(GameRuleException.class, () -> game.addPlayer("one-more", "Extra"));
	}

	@Test
	void demonBluffsMustBeGoodAndNotInPlay() {
		Game game = seatedGame(7);
		assertThrows(GameRuleException.class, () -> game.setDemonBluffs(List.of(SPY)));
		assertThrows(GameRuleException.class, () -> game.setDemonBluffs(List.of(EMPATH)));
		assertThrows(GameRuleException.class, () -> game.setDemonBluffs(List.of(SOLDIER, SOLDIER)));
		assertThrows(GameRuleException.class, () -> game.setDemonBluffs(List.of(SOLDIER, MAYOR, DRUNK, RECLUSE)));
		game.setDemonBluffs(List.of(SOLDIER, MAYOR, DRUNK));
		assertEquals(3, game.demonBluffs().size());
	}

	@Test
	void aCharacterAPlayerOnlyBelievesTheyAreIsNoBluffEither() {
		Game game = seatedGame(7);
		game.tellCharacter(2, SOLDIER);
		for (RoleDefinition claimed : List.of(SOLDIER, WASHERWOMAN)) {
			RuleWarning warning = assertThrows(RuleWarning.class, () -> game.setDemonBluffs(List.of(claimed, MAYOR)));
			assertEquals(List.of(claimed.name() + " is in play."), warning.warnings(), "what they think they are, and what they are");
		}
	}

	@Test
	void setupActionsAreRejectedAfterStart() {
		Game game = startedGame(5);
		assertThrows(GameRuleException.class, () -> game.addPlayer("x", "X"));
		assertThrows(GameRuleException.class, () -> game.assignCharacter(1, SOLDIER));
		assertThrows(GameRuleException.class, game::start);
	}
}
