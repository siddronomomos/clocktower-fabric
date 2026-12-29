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

	// On other nights dawn comes second, far earlier in the list than on the first night.
	private static final NightOrderSheet EARLY_DAWN = new NightOrderSheet(SHEET.firstNight(), List.of("dusk", "dawn", "monk"));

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
	void otherNightsEndAtTheirOwnDawn() {
		Game game = startedGame(7);
		game.setNightOrderSheet(EARLY_DAWN);
		game.advancePhase();
		game.advancePhase();
		assertEquals(List.of("Dusk", "Poisoner (P6)", "Imp (P7)", "Empath (P1)", "Dawn", "Monk (P3)"), labels(game));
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
		assertEquals(List.of("Minion and Demon info is normally only given with 7 or more players."), game.evilInfo().warnings(NightStep.Kind.MINION_INFO));
	}

	@Test
	void travellersDontCountForEvilInfo() {
		Game game = startedGame(6);
		game.addTraveller("t", "Tess", SCAPEGOAT, Team.GOOD);
		assertTrue(NightOrder.tonight(game).stream()
			.noneMatch(s -> s.kind() == NightStep.Kind.MINION_INFO || s.kind() == NightStep.Kind.DEMON_INFO));
	}

	@Test
	void eachStepCarriesItsIdSeatAndWords() {
		assertEquals(List.of(
			new NightStep(0, NightStep.Kind.DUSK, "Dusk", "dusk", -1, false, "Everyone closes their eyes."),
			new NightStep(1, NightStep.Kind.MINION_INFO, "Minion info", "minioninfo", -1, false,
				"Wake the Minions together. Show them who the Demon is and each other."),
			new NightStep(2, NightStep.Kind.DEMON_INFO, "Demon info", "demoninfo", -1, false,
				"Wake the Demon. Show them their Minions and three good characters not in play."),
			new NightStep(3, NightStep.Kind.CHARACTER, "Poisoner (P6)", "poisoner", 6, false, "Choose a player to poison."),
			new NightStep(4, NightStep.Kind.CHARACTER, "Washerwoman (P2)", "washerwoman", 2, false, "Show a player."),
			new NightStep(5, NightStep.Kind.CHARACTER, "Empath (P1)", "empath", 1, false, "Show a number."),
			new NightStep(6, NightStep.Kind.DAWN, "Dawn", "dawn", -1, false, "Wait a few seconds, then call for eyes open.")),
			NightOrder.tonight(startedGame(7)), "standard sheet: only markers");
	}

	@Test
	void otherNightsGiveEachStepThatNightsWords() {
		Game game = startedGame(7);
		game.addFabled(TOYMAKER);
		game.advancePhase();
		game.advancePhase();
		assertEquals(List.of(
			new NightStep(0, NightStep.Kind.DUSK, "Dusk", "dusk", -1, false, "Everyone closes their eyes."),
			new NightStep(1, NightStep.Kind.CHARACTER, "Monk (P3)", "monk", 3, false, "Choose a player."),
			new NightStep(2, NightStep.Kind.CHARACTER, "Poisoner (P6)", "poisoner", 6, false, "Choose a player to poison."),
			new NightStep(3, NightStep.Kind.CHARACTER, "Imp (P7)", "imp", 7, false, "Choose a player to kill."),
			new NightStep(4, NightStep.Kind.CHARACTER, "Empath (P1)", "empath", 1, false, "Show a number."),
			new NightStep(5, NightStep.Kind.CHARACTER, "Toymaker", "toymaker", -1, false, "Remind the Demon."),
			new NightStep(6, NightStep.Kind.DAWN, "Dawn", "dawn", -1, false, "Wait a few seconds, then call for eyes open.")),
			NightOrder.tonight(game));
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
		game.tellCharacter(6, EMPATH); // believes they are a waking Townsfolk
		game.start();
		assertEquals(new NightStep(6, NightStep.Kind.CHARACTER, "Empath (P6)", "empath", 6, false, "Show a number."),
			NightOrder.tonight(game).get(6), "the Empath's name and words, not the Drunk's");
	}

	@Test
	void aMisledPlayersTrueCharacterGetsNoStep() {
		Game game = seatedGame(7);
		game.tellCharacter(6, SOLDIER); // the Poisoner believes they are the Soldier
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
	void equalNumbersBeforeDawnWakeTheFabledFirstThenInSeatOrder() {
		Game game = seatedGame(7);
		game.assignCharacter(4, EMPATH);
		game.start();
		game.addFabled(TOYMAKER);
		assertEquals(List.of("Dusk", "Minion info", "Demon info", "Poisoner (P6)", "Washerwoman (P2)", "Toymaker",
			"Empath (P1)", "Empath (P4)", "Dawn"), labels(game));
		assertEquals(new NightStep(5, NightStep.Kind.CHARACTER, "Toymaker", "toymaker", -1, false, "Remind everyone."),
			NightOrder.tonight(game).get(5));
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
	void aLoricInPlayWakesToo() {
		Game game = startedGame(7); // standard sheet: only markers
		game.addFabled(RoleDefinition.builder("tor", "Tor", CharacterType.LORIC).firstNight(18, "Remind everyone.").build());
		assertEquals(List.of("Dusk", "Minion info", "Demon info", "Poisoner (P6)", "Tor", "Washerwoman (P2)", "Empath (P1)",
			"Dawn"), labels(game));
	}

	@Test
	void anExiledTravellerGetsNoStep() {
		Game game = dayOne(7);
		game.setNightOrderSheet(SHEET);
		Seat traveller = game.addTraveller("t", "Tess", SCAPEGOAT, Team.GOOD);
		game.callForExile(1, traveller.id());
		for (int voter = 1; voter <= 4; voter++) {
			game.setHand(voter, true);
		}
		assertEquals(VoteResult.Outcome.EXILED, game.closeVote().outcome());
		game.advancePhase();
		assertEquals(List.of("Dusk", "Poisoner (P6)", "Imp (P7)", "Monk (P3)", "Empath (P1)", "Dawn", "Librarian (P4)"),
			labels(game), "no Scapegoat (Tess)");
	}

	@Test
	void noNightSheetDuringTheDay() {
		assertThrows(GameRuleException.class, () -> NightOrder.tonight(dayOne(7)));
	}

	@Test
	void aScriptsCharactersWakeAtTheirPlaceOnTheSheetEachOnce() {
		List<NightOrder.Entry> first = NightOrder.forCharacters(SHEET,
			List.of(DOOMSAYER, EMPATH, WASHERWOMAN, MONK, LIBRARIAN, SOLDIER, POISONER, IMP, EMPATH), true);
		assertEquals(List.of("Dusk", "Doomsayer", "Washerwoman", "Minion info", "Poisoner", "Demon info", "Empath", "Dawn",
			"Librarian"), names(first), "the Empath once, and no Soldier or Imp");
		assertEquals(new NightOrder.Entry(NightStep.Kind.CHARACTER, "washerwoman", "Washerwoman", CharacterType.TOWNSFOLK,
			"Show a player."), first.get(2));
	}

	@Test
	void aCharacterGivenTwiceIsTakenAsItWasFirstGiven() {
		RoleDefinition otherEmpath = RoleDefinition.builder("empath", "Empath", CharacterType.OUTSIDER)
			.firstNight(30, "Point at someone.").build();
		RoleDefinition wakingMonk = RoleDefinition.builder("monk", "Monk", CharacterType.TOWNSFOLK)
			.firstNight(5, "Choose a player.").build();
		List<NightOrder.Entry> first = NightOrder.forCharacters(SHEET, List.of(EMPATH, MONK, otherEmpath, wakingMonk), true);
		assertEquals(List.of("Dusk", "Minion info", "Demon info", "Empath", "Dawn"), names(first),
			"one Empath, and no Monk: the Monk given first doesn't wake on the first night");
		assertEquals(new NightOrder.Entry(NightStep.Kind.CHARACTER, "empath", "Empath", CharacterType.TOWNSFOLK,
			"Show a number."), first.get(3));
	}

	@Test
	void aScriptsOtherNightsFollowTheOtherList() {
		List<NightOrder.Entry> other = NightOrder.forCharacters(SHEET,
			List.of(EMPATH, WASHERWOMAN, MONK, POISONER, IMP, SCAPEGOAT), false);
		assertEquals(List.of("Dusk", "Poisoner", "Scapegoat", "Imp", "Monk", "Empath", "Dawn"), names(other));
		assertEquals(new NightOrder.Entry(NightStep.Kind.CHARACTER, "monk", "Monk", CharacterType.TOWNSFOLK,
			"Choose a player."), other.get(4));
	}

	@Test
	void aScriptsOtherNightsEndAtTheirOwnDawn() {
		assertEquals(List.of("Dusk", "Poisoner", "Empath", "Dawn", "Monk"),
			names(NightOrder.forCharacters(EARLY_DAWN, List.of(EMPATH, MONK, POISONER), false)));
	}

	@Test
	void aScriptsCharactersOffTheSheetWakeBeforeDawnByTheirOwnNumber() {
		RoleDefinition chef = RoleDefinition.builder("chef", "Chef", CharacterType.TOWNSFOLK)
			.firstNight(20.5, "Show a number.").build();
		List<RoleDefinition> characters = List.of(TOYMAKER, EMPATH, chef, WASHERWOMAN, POISONER, MONK, DOOMSAYER);
		assertEquals(List.of("Dusk", "Minion info", "Demon info", "Doomsayer", "Poisoner", "Washerwoman", "Chef", "Toymaker",
			"Empath", "Dawn"), names(NightOrder.forCharacters(NightOrderSheet.standard(), characters, true)),
			"by their own numbers, halves too; the Toymaker and the Empath share one and keep the order they were given in");
		assertEquals(List.of("Dusk", "Monk", "Poisoner", "Empath", "Toymaker", "Dawn"),
			names(NightOrder.forCharacters(NightOrderSheet.standard(), characters, false)));
	}

	@Test
	void aScriptsListHasMinionAndDemonInfoOnEveryFirstNightAndSaysWhen() {
		assertEquals(List.of(
			new NightOrder.Entry(NightStep.Kind.DUSK, null, "Dusk", null, "Everyone closes their eyes."),
			new NightOrder.Entry(NightStep.Kind.MINION_INFO, null, "Minion info", null,
				"With 7 or more players, wake the Minions together. Show them who the Demon is and each other."),
			new NightOrder.Entry(NightStep.Kind.DEMON_INFO, null, "Demon info", null,
				"With 7 or more players, wake the Demon. Show them their Minions and three good characters not in play."),
			new NightOrder.Entry(NightStep.Kind.DAWN, null, "Dawn", null, "Wait a few seconds, then call for eyes open.")),
			NightOrder.forCharacters(NightOrderSheet.standard(), List.of(), true), "whatever the number of players");
		assertEquals(List.of("Dusk", "Dawn"), names(NightOrder.forCharacters(NightOrderSheet.standard(), List.of(), false)));
	}

	private static List<String> labels(Game game) {
		return NightOrder.tonight(game).stream().map(NightStep::label).toList();
	}

	private static List<String> names(List<NightOrder.Entry> night) {
		return night.stream().map(NightOrder.Entry::name).toList();
	}
}
