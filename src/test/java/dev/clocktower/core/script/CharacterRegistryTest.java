package dev.clocktower.core.script;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DataValidationException;
import dev.clocktower.core.RoleDefinition;
import java.util.List;
import org.junit.jupiter.api.Test;

class CharacterRegistryTest {
	@Test
	void loadsAPackOfDefinitions() {
		CharacterRegistry registry = TestPack.registry();
		assertEquals(8, registry.size());
		RoleDefinition empath = registry.find("Lamp_Lighter").orElseThrow();
		assertEquals("Empath", empath.name());
		assertEquals(CharacterType.TOWNSFOLK, empath.type());
		assertEquals(30, empath.firstNight());
		assertEquals(List.of("Lit"), empath.reminders());
		assertEquals(CharacterType.FABLED, registry.find("almanac").orElseThrow().type());
		assertEquals(List.of(new Jinx("empath", "poisoner",
			"The Poisoner can't target the Empath on the first night.")), registry.jinxes());
	}

	@Test
	void packEntriesMustBeFullDefinitions() {
		DataValidationException e = assertThrows(DataValidationException.class,
			() -> new CharacterRegistry().loadPack("[\"empath\", {\"id\": \"beekeeper\"}]", "bad"));
		assertEquals(List.of(
			"Entry 1 must be a full character definition (with id, name and team).",
			"Entry 2 must be a full character definition (with id, name and team)."), e.problems());
	}

	@Test
	void duplicateIdsAreRejectedWithinAndAcrossPacks() {
		CharacterRegistry registry = new CharacterRegistry();
		DataValidationException within = assertThrows(DataValidationException.class, () -> registry.loadPack("""
			[{"id": "x", "name": "X", "team": "townsfolk", "ability": "a"},
			 {"id": "X", "name": "X again", "team": "townsfolk", "ability": "a"}]""", "dupes"));
		assertEquals(List.of("Entry 2: \"x\" is already defined in entry 1."), within.problems());

		registry.loadPack(TestPack.JSON, "first");
		DataValidationException across = assertThrows(DataValidationException.class, () -> registry.loadPack("""
			[{"id": "empath", "name": "Other Empath", "team": "townsfolk", "ability": "a"}]""", "second"));
		assertEquals(List.of("Entry 1: \"empath\" is already defined by \"first\"."), across.problems());
	}

	@Test
	void aPackWithAnyProblemLoadsNothing() {
		CharacterRegistry registry = new CharacterRegistry();
		assertThrows(DataValidationException.class, () -> registry.loadPack("""
			[{"id": "good", "name": "Good", "team": "townsfolk", "ability": "a"},
			 {"id": "bad", "name": "Bad", "team": "nobody"}]""", "mixed"));
		assertEquals(0, registry.size());
		assertTrue(registry.find("good").isEmpty());
	}

	@Test
	void rejectsFilesThatAreNotAList() {
		assertTrue(assertThrows(DataValidationException.class, () -> new CharacterRegistry().loadPack("{}", "obj"))
			.problems().getFirst().startsWith("It must be a JSON list"));
		assertTrue(assertThrows(DataValidationException.class, () -> new CharacterRegistry().loadPack("[{", "broken"))
			.problems().getFirst().startsWith("It is not valid JSON"));
	}

	@Test
	void warnsAboutMissingAbilityAndUnknownFields() {
		List<String> warnings = new CharacterRegistry().loadPack("""
			[{"id": "plain", "name": "Plain", "team": "townsfolk", "colour": "blue"}]""", "warn");
		assertEquals(List.of("Entry 1 (\"plain\") has no ability text.",
			"Entry 1 (\"plain\"): unknown field \"colour\" was ignored."), warnings);
	}
}
