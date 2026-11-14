package dev.clocktower.core.script;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.NightOrder;
import dev.clocktower.core.NightOrderSheet;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Using an imported script for a game. */
class GameScriptTest {
	private final CharacterRegistry registry = TestPack.registry();

	private Script script() {
		return new ScriptImporter(registry).importScript("""
			[
			  {"id": "_meta", "name": "Lamps", "firstNight": ["dusk", "minioninfo", "demoninfo", "empath", "poisoner", "dawn"]},
			  "empath", "chef", "drunk", "poisoner", "imp", "almanac"
			]""");
	}

	/** Five players: Empath, Beekeeper (not on the script), Chef, Poisoner, Imp. */
	private Game seatedGame() {
		Game game = new Game();
		List<String> ids = List.of("empath", "beekeeper", "chef", "poisoner", "imp");
		for (int i = 0; i < ids.size(); i++) {
			Seat seat = game.addPlayer("uuid-" + (i + 1), "P" + (i + 1));
			game.assignCharacter(seat.id(), role(ids.get(i)));
		}
		return game;
	}

	@Test
	void scriptBringsItsFabledAndNightOrder() {
		Game game = seatedGame();
		game.useScript(script());
		assertEquals("Lamps", game.script().orElseThrow().name());
		assertEquals(List.of("almanac"), game.fabled().stream().map(RoleDefinition::id).toList());
		assertEquals(List.of("dusk", "minioninfo", "demoninfo", "empath", "poisoner", "dawn"),
			game.nightOrderSheet().firstNight());
		game.start();
		List<String> labels = NightOrder.tonight(game).stream().map(NightStep::label).toList();
		assertTrue(labels.indexOf("Empath (P1)") < labels.indexOf("Poisoner (P4)"),
			"the script's order beats the characters' own numbers: " + labels);
	}

	@Test
	void startWarnsAboutCharactersAndBluffsNotOnTheScript() {
		Game game = seatedGame();
		game.useScript(script());
		RoleDefinition offScript = RoleDefinition.builder("tinkerer", "Tinkerer", CharacterType.TOWNSFOLK).build();
		game.setDemonBluffs(List.of(role("drunk"), offScript));
		List<String> warnings = game.start();
		assertTrue(warnings.contains("P2's character Beekeeper is not on the script \"Lamps\"."), warnings::toString);
		assertTrue(warnings.contains("The bluff Tinkerer is not on the script \"Lamps\"."), warnings::toString);
		assertTrue(warnings.stream().noneMatch(w -> w.contains("Drunk")), "the Drunk bluff is on the script");
	}

	@Test
	void misledPlayerBelievingAnOffScriptCharacterIsWarned() {
		Game game = seatedGame();
		game.useScript(script());
		game.assignCharacter(2, role("drunk"));
		game.setBelievedCharacter(2, role("beekeeper"));
		List<String> warnings = game.start();
		assertTrue(warnings.contains("P2 believes they are the Beekeeper, which is not on the script \"Lamps\"."),
			warnings::toString);
	}

	@Test
	void activeJinxesAreToldToTheStorytellerOnly() {
		Game game = seatedGame();
		game.useScript(script());
		game.start();
		List<String> storyteller = game.drainOutbox().stream()
			.filter(m -> m.audience().equals(Audience.storyteller())).map(m -> m.text()).toList();
		assertTrue(storyteller.contains(
			"Jinx in play (empath + poisoner): The Poisoner can't target the Empath on the first night."),
			storyteller::toString);
		assertEquals(1, game.activeJinxes().size());
	}

	@Test
	void scriptCanOnlyBeChosenDuringSetup() {
		Game game = seatedGame();
		game.start();
		assertThrows(GameRuleException.class, () -> game.useScript(script()));
	}

	@Test
	void serverNightOrderStillAppliesWhereTheScriptHasNone() {
		Game game = seatedGame();
		game.setNightOrderSheet(new NightOrderSheet(List.of("dusk", "minioninfo", "demoninfo", "dawn"),
			List.of("dusk", "chef", "dawn")));
		game.useScript(script());
		assertEquals(List.of("dusk", "chef", "dawn"), game.nightOrderSheet().otherNight());
	}

	private RoleDefinition role(String id) {
		return registry.find(id).orElseThrow();
	}
}
