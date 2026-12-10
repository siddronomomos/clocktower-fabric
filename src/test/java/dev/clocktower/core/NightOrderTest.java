package dev.clocktower.core;

import static dev.clocktower.core.TestRoles.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class NightOrderTest {
	// 7-player test game: 1 Empath, 2 Washerwoman, 3 Monk, 4 Librarian, 5 Investigator, 6 Poisoner, 7 Imp.

	private static final NightOrderSheet SHEET = new NightOrderSheet(
		List.of("dusk", "doomsayer", "washerwoman", "minioninfo", "poisoner", "demoninfo", "empath", "dawn", "librarian"),
		List.of("dusk", "poisoner", "scapegoat", "imp", "monk", "empath", "dawn", "librarian"));

	@Test
	void firstNightFollowsTheSheetIncludingStepsAfterDawn() {
		Game game = startedGame(7);
		game.setNightOrderSheet(SHEET);
		game.addFabled(DOOMSAYER);
		assertEquals(List.of("Dusk", "Doomsayer", "Washerwoman (P2)", "Minion info", "Poisoner (P6)", "Demon info",
			"Empath (P1)", "Dawn", "Librarian (P4)"), labels(game));
		List<NightStep> steps = NightOrder.tonight(game);
		for (int i = 0; i < steps.size(); i++) {
			assertEquals(i, steps.get(i).position(), "the positions number the list");
		}
	}

	@Test
	void otherNightsUseTheOtherNightList() {
		Game game = startedGame(7);
		game.setNightOrderSheet(SHEET);
		game.advancePhase();
		game.advancePhase();
		assertEquals(List.of("Dusk", "Poisoner (P6)", "Imp (P7)", "Monk (P3)", "Empath (P1)", "Dawn",
			"Librarian (P4)"), labels(game));
	}

	@Test
	void charactersNotOnTheSheetWakeBeforeDawnByTheirOwnNumber() {
		Game game = startedGame(7); // standard sheet: only markers
		game.addFabled(DOOMSAYER); // own first-night number 1
		assertEquals(List.of("Dusk", "Minion info", "Demon info", "Doomsayer", "Poisoner (P6)", "Washerwoman (P2)",
			"Empath (P1)", "Dawn"), labels(game));
	}

	@Test
	void sheetBeatsTheCharactersOwnNumber() {
		Game game = startedGame(7);
		// Empath's own number (30) is after Washerwoman's (20), but the sheet says otherwise.
		game.setNightOrderSheet(new NightOrderSheet(List.of("dusk", "minioninfo", "demoninfo", "empath", "washerwoman", "dawn"),
			List.of("dusk", "dawn")));
		List<String> labels = labels(game);
		assertTrue(labels.indexOf("Empath (P1)") < labels.indexOf("Washerwoman (P2)"), labels::toString);
	}

	@Test
	void noEvilInfoWithFewerThanSevenPlayers() {
		Game game = startedGame(6);
		game.setNightOrderSheet(SHEET);
		assertTrue(NightOrder.tonight(game).stream()
			.noneMatch(s -> s.kind() == NightStep.Kind.MINION_INFO || s.kind() == NightStep.Kind.DEMON_INFO));
		assertThrows(GameRuleException.class, game::giveMinionInfo);
	}

	@Test
	void deadPlayersStayOnTheSheetButAreFlagged() {
		Game game = startedGame(7);
		game.advancePhase();
		game.kill(3, DeathCause.DAY_KILL);
		game.advancePhase();
		NightStep monk = NightOrder.tonight(game).stream().filter(s -> s.seatId() == 3).findFirst().orElseThrow();
		assertTrue(monk.seatDead());
	}

	@Test
	void playerIsWokenAsTheCharacterTheyBelieveTheyAre() {
		Game game = seatedGame(8); // seat 6 is the Drunk (Outsider, never wakes)
		game.setBelievedCharacter(6, EMPATH); // believes they are a waking Townsfolk
		game.start();
		assertTrue(NightOrder.tonight(game).stream().anyMatch(s -> s.seatId() == 6 && s.roleId().equals("empath")));
	}

	@Test
	void aMisledPlayersTrueCharacterGetsNoStep() {
		Game game = seatedGame(7);
		game.setBelievedCharacter(6, SOLDIER); // the Poisoner believes they are the Soldier
		game.start();
		assertEquals(List.of(), labels(game).stream().filter(label -> label.contains("P6")).toList(),
			"the Soldier doesn't wake, and their true character is the Storyteller's to remember");
	}

	@Test
	void sameCharacterTwiceFollowsSeatOrder() {
		Game game = seatedGame(7);
		game.assignCharacter(4, EMPATH);
		game.start();
		game.setNightOrderSheet(SHEET);
		List<Integer> seats = NightOrder.tonight(game).stream()
			.filter(s -> s.roleId().equals("empath")).map(NightStep::seatId).toList();
		assertEquals(List.of(1, 4), seats);
	}

	@Test
	void travellersWakeToo() {
		Game game = startedGame(7);
		game.setNightOrderSheet(SHEET);
		game.addTraveller("t", "Tess", SCAPEGOAT, Team.GOOD);
		game.advancePhase();
		game.advancePhase();
		List<String> labels = labels(game);
		assertEquals(labels.indexOf("Poisoner (P6)") + 1, labels.indexOf("Scapegoat (Tess)"), labels::toString);
	}

	@Test
	void noNightSheetDuringTheDay() {
		assertThrows(GameRuleException.class, () -> NightOrder.tonight(dayOne(7)));
	}

	private static List<String> labels(Game game) {
		return NightOrder.tonight(game).stream().map(NightStep::label).toList();
	}
}
