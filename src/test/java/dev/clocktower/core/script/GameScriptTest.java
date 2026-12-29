package dev.clocktower.core.script;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.NightOrder;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.server.ServerData;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Using an imported script for a game. */
class GameScriptTest {
	private final CharacterRegistry registry = TestPack.registry();

	private Script script() {
		return new ScriptImporter(registry).importScript("""
			[
			  {"id": "_meta", "name": "Lamps", "firstNight": ["dusk", "minioninfo", "demoninfo", "empath", "poisoner", "dawn"]},
			  "empath", "monk", "drunk", "poisoner", "imp", "doomsayer"
			]""");
	}

	/** Five players: Empath, Washerwoman (not on the script), Monk, Poisoner, Imp. */
	private Game seatedGame() {
		Game game = new Game();
		List<String> ids = List.of("empath", "washerwoman", "monk", "poisoner", "imp");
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
		assertEquals(List.of("doomsayer"), game.fabled().stream().map(RoleDefinition::id).toList());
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
		RoleDefinition offScript = RoleDefinition.builder("chef", "Chef", CharacterType.TOWNSFOLK).build();
		game.setDemonBluffs(List.of(role("drunk"), offScript));
		List<String> warnings = game.start();
		assertEquals(List.of("P2's character Washerwoman is not on the script \"Lamps\".",
			"The bluff Chef is not on the script \"Lamps\"."), notOnTheScript(warnings));
		assertTrue(warnings.stream().noneMatch(w -> w.contains("Drunk")), "the Drunk bluff is on the script");
	}

	@Test
	void misledPlayerBelievingAnOffScriptCharacterIsWarned() {
		Game game = seatedGame();
		game.useScript(script());
		game.assignCharacter(2, role("drunk"));
		game.tellCharacter(2, role("washerwoman"));
		List<String> warnings = game.start();
		assertEquals(List.of("P2 believes they are the Washerwoman, which is not on the script \"Lamps\"."),
			notOnTheScript(warnings), "the Drunk they truly are is on the script");
	}

	@Test
	void activeJinxesAreToldToTheStorytellerOnly() {
		Game game = seatedGame();
		game.useScript(script());
		game.start();
		List<String> storyteller = game.drainOutbox().stream()
			.filter(m -> m.audience().equals(Audience.storyteller())).map(m -> m.text()).toList();
		assertTrue(storyteller.contains(
			"Jinx in play (Empath + Poisoner): The Poisoner can't target the Empath on the first night."),
			storyteller::toString);
		assertEquals(1, game.activeJinxes().size());
	}

	/** The Drunk is in play by its token: the player holds a Townsfolk. */
	@Test
	void aJinxWithTheDrunkIsActive() {
		CharacterRegistry official = ServerData.builtInOnly().registry();
		Game game = seatedGame();
		game.useScript(new ScriptImporter(official).importScript("[\"mathematician\", \"drunk\", \"chef\", \"poisoner\", \"imp\"]"));
		game.assignCharacter(1, official.find("mathematician").orElseThrow());
		game.assignCharacter(2, official.find("chef").orElseThrow());
		assertEquals(List.of(), game.activeJinxes());
		game.makeSecretly(2, official.find("drunk").orElseThrow());
		assertEquals(List.of("mathematician + drunk"), game.activeJinxes().stream().map(j -> j.characterId() + " + " + j.otherId()).toList());
	}

	@Test
	void scriptCanOnlyBeChosenDuringSetup() {
		Game game = seatedGame();
		game.start();
		assertThrows(GameRuleException.class, () -> game.useScript(script()));
	}

	private RoleDefinition role(String id) {
		return registry.find(id).orElseThrow();
	}

	/** The warnings about characters that are not on the script, in the order they were given. */
	private static List<String> notOnTheScript(List<String> warnings) {
		return warnings.stream().filter(w -> w.contains("not on the script")).toList();
	}
}
