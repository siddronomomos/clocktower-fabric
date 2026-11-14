package dev.clocktower.core;

import static dev.clocktower.core.TestRoles.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SetupTest {
	@ParameterizedTest
	@CsvSource({
		"5, 3, 0, 1, 1", "6, 3, 1, 1, 1", "7, 5, 0, 1, 1", "8, 5, 1, 1, 1", "9, 5, 2, 1, 1",
		"10, 7, 0, 2, 1", "11, 7, 1, 2, 1", "12, 7, 2, 2, 1", "13, 9, 0, 3, 1", "14, 9, 1, 3, 1", "15, 9, 2, 3, 1"
	})
	void distributionMatchesStandardNumbers(int players, int townsfolk, int outsiders, int minions, int demons) {
		Distribution d = Distribution.forPlayerCount(players);
		assertEquals(new Distribution(townsfolk, outsiders, minions, demons), d);
		assertEquals(players, d.total());
	}

	@Test
	void distributionRejectsTooFewOrTooManyPlayers() {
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
	void startRejectsTooFewPlayers() {
		Game game = new Game();
		for (int i = 1; i <= 4; i++) {
			Seat s = game.addPlayer("id" + i, "P" + i);
			game.assignCharacter(s.id(), i == 4 ? IMP : EMPATH);
		}
		GameRuleException e = assertThrows(GameRuleException.class, game::start);
		assertTrue(e.getMessage().contains("5 to 15"));
		assertEquals(Phase.SETUP, game.phase());
	}

	@Test
	void startRejectsPlayerWithoutCharacter() {
		Game game = seatedGame(5);
		game.addPlayer("late", "Late");
		GameRuleException e = assertThrows(GameRuleException.class, game::start);
		assertEquals("Late has not been given a character.", e.getMessage());
	}

	@Test
	void startRejectsGameWithoutDemon() {
		Game game = seatedGame(5);
		game.assignCharacter(5, FORGER);
		assertThrows(GameRuleException.class, game::start);
		assertEquals(Phase.SETUP, game.phase());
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
		assertThrows(GameRuleException.class, () -> game.assignCharacter(1, ALMANAC));
		game.addFabled(ALMANAC);
		assertEquals(List.of(ALMANAC), game.fabled());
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
	void samePlayerCannotSitTwice() {
		Game game = new Game();
		game.addPlayer("same", "A");
		assertThrows(GameRuleException.class, () -> game.addPlayer("same", "B"));
	}

	@Test
	void circleHoldsAtMostTwentySeats() {
		Game game = new Game();
		for (int i = 0; i < Game.MAX_SEATS; i++) {
			game.addPlayer("id" + i, "P" + i);
		}
		assertThrows(GameRuleException.class, () -> game.addPlayer("one-more", "Extra"));
	}

	@Test
	void demonBluffsMustBeGoodAndNotInPlay() {
		Game game = seatedGame(7);
		assertThrows(GameRuleException.class, () -> game.setDemonBluffs(List.of(FORGER)));
		assertThrows(GameRuleException.class, () -> game.setDemonBluffs(List.of(EMPATH)));
		assertThrows(GameRuleException.class, () -> game.setDemonBluffs(List.of(TANNER, TANNER)));
		assertThrows(GameRuleException.class, () -> game.setDemonBluffs(List.of(TANNER, WEAVER, DRUNK, BUTLER)));
		game.setDemonBluffs(List.of(TANNER, WEAVER, DRUNK));
		assertEquals(3, game.demonBluffs().size());
	}

	@Test
	void setupActionsAreRejectedAfterStart() {
		Game game = startedGame(5);
		assertThrows(GameRuleException.class, () -> game.addPlayer("x", "X"));
		assertThrows(GameRuleException.class, () -> game.assignCharacter(1, TANNER));
		assertThrows(GameRuleException.class, game::start);
	}
}
