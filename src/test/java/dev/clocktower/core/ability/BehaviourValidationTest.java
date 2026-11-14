package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.BehaviourSpec;
import dev.clocktower.core.DataValidationException;
import dev.clocktower.core.script.CharacterRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Behaviours given in role packs are checked against the catalogue. */
class BehaviourValidationTest {
	@Test
	void validSpecsHaveNoProblems() {
		assertEquals(List.of(), Abilities.validate(BehaviourSpec.of("poison")));
		assertEquals(List.of(), Abilities.validate(BehaviourSpec.of("one_of_two", "type", "minion", "nights", "each")));
		assertEquals(List.of(), Abilities.validate(BehaviourSpec.of("demonKill", "poisonNeighbours", "true")));
	}

	@Test
	void reportsUnknownKindsSettingsAndBadValues() {
		assertTrue(Abilities.validate(BehaviourSpec.of("teleport")).getFirst().startsWith("unknown behaviour kind \"teleport\""));
		assertEquals(List.of("behaviour \"oneOfTwo\" needs the setting \"type\"."),
			Abilities.validate(BehaviourSpec.of("oneOfTwo")));
		assertEquals(List.of("behaviour \"oneOfTwo\" setting \"type\" must be \"townsfolk\", \"outsider\", \"minion\" or \"demon\", not \"wizard\"."),
			Abilities.validate(BehaviourSpec.of("oneOfTwo", "type", "wizard")));
		assertEquals(List.of("behaviour \"poison\" setting \"nights\" must be \"first\", \"other\" or \"each\", not \"sometimes\"."),
			Abilities.validate(BehaviourSpec.of("poison", "nights", "sometimes")));
		assertEquals(List.of("behaviour \"inheritDemon\" setting \"minAlive\" must be a whole number, not \"many\"."),
			Abilities.validate(BehaviourSpec.of("inheritDemon", "minAlive", "many")));
		assertTrue(Abilities.validate(BehaviourSpec.of("dayShot", "range", "3")).getFirst()
			.startsWith("behaviour \"dayShot\" has no setting \"range\"."));
	}

	@Test
	void nightsSettingChangesWhenAnAbilityActs() {
		Table t = Table.of("empath", "poisoner", "washerwoman", "imp", "investigator");
		var firstOnly = dev.clocktower.core.RoleDefinition.builder("glimmer", "Glimmer", dev.clocktower.core.CharacterType.TOWNSFOLK)
			.behaviour("neighbourEvil", "nights", "first").build();
		t.game().assignCharacter(1, firstOnly);
		t.start();
		assertTrue(t.runner().nightPrompt(1).isPresent());
		t.next().next();
		assertTrue(t.runner().nightPrompt(1).isEmpty());
	}

	@Test
	void rolePackWithABadBehaviourIsRefused() {
		DataValidationException e = assertThrows(DataValidationException.class, () -> new CharacterRegistry().loadPack("""
			[
			  {"id": "a", "name": "A", "team": "townsfolk", "ability": "x", "behaviour": {"kind": "teleport"}},
			  {"id": "b", "name": "B", "team": "townsfolk", "ability": "x", "behaviour": "poison"},
			  {"id": "c", "name": "C", "team": "townsfolk", "ability": "x", "behaviour": {"type": "minion"}},
			  {"id": "d", "name": "D", "team": "townsfolk", "ability": "x", "behaviour": {"kind": "oneOfTwo", "type": ["minion"]}}
			]""", "bad behaviours"));
		List<String> problems = e.problems();
		assertTrue(problems.get(0).startsWith("Entry 1 (\"a\"): unknown behaviour kind \"teleport\""), problems::toString);
		assertEquals("Entry 2 (\"b\"): \"behaviour\" must be an object like {\"kind\": \"poison\"}.", problems.get(1));
		assertEquals("Entry 3 (\"c\") behaviour: \"kind\" is missing.", problems.get(2));
		assertEquals("Entry 4 (\"d\"): behaviour setting \"type\" must be text, a number or true/false.", problems.get(3));
	}

	@Test
	void americanSpellingIsAccepted() {
		CharacterRegistry registry = new CharacterRegistry();
		registry.loadPack("""
			[{"id": "a", "name": "A", "team": "minion", "ability": "x", "behavior": {"kind": "poison"}}]""", "us");
		assertEquals("poison", registry.find("a").orElseThrow().behaviour().kind());
	}
}
