package dev.clocktower.core.script;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DataValidationException;
import dev.clocktower.core.NightOrderSheet;
import dev.clocktower.core.RoleDefinition;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScriptImporterTest {
	private final CharacterRegistry registry = TestPack.registry();
	private final ScriptImporter importer = new ScriptImporter(registry);

	// ------------------------------------------------------------ valid

	@Test
	void importsIdsAndIdObjectsWithMeta() {
		Script script = importer.importScript("""
			[
			  {"id": "_meta", "name": "Test Town", "author": "Sam"},
			  "empath", {"id": "beekeeper"}, "Chef", "poisoner", "imp", "scapegoat", "almanac"
			]""");
		assertEquals("Test Town", script.name());
		assertEquals("Sam", script.author());
		assertEquals(List.of("empath", "beekeeper", "chef", "poisoner", "imp", "scapegoat", "almanac"),
			script.characters().stream().map(RoleDefinition::id).toList());
		assertEquals(3, script.charactersOfType(CharacterType.TOWNSFOLK).size());
		assertEquals(1, script.charactersOfType(CharacterType.TRAVELLER).size());
		assertTrue(script.warnings().isEmpty(), script.warnings()::toString);
		assertEquals(1, script.jinxes().size(), "the pack's Empath/Poisoner jinx applies");
		assertNull(script.firstNightOrder());
	}

	@Test
	void scriptWithoutMetaIsUntitled() {
		Script script = importer.importScript("[\"empath\", \"beekeeper\", \"chef\", \"poisoner\", \"imp\"]");
		assertEquals("Untitled script", script.name());
		assertEquals("", script.author());
	}

	@Test
	void importsCustomCharacterDefinitions() {
		Script script = importer.importScript("""
			[
			  "empath", "beekeeper", "chef", "poisoner", "imp",
			  {"id": "wayfarer", "name": "Wayfarer", "team": "traveler", "ability": "Pass through.",
			   "otherNight": 12.5, "otherNightReminder": "Wake them.", "reminders": ["Visited"],
			   "remindersGlobal": ["Marked"], "setup": true, "image": "https://example.invalid/w.png"}
			]""");
		RoleDefinition wayfarer = script.find("wayfarer").orElseThrow();
		assertEquals(CharacterType.TRAVELLER, wayfarer.type(), "the American spelling 'traveler' is accepted");
		assertEquals(12.5, wayfarer.otherNight());
		assertEquals("Wake them.", wayfarer.otherNightReminder());
		assertEquals(List.of("Visited"), wayfarer.reminders());
		assertEquals(List.of("Marked"), wayfarer.globalReminders());
		assertTrue(wayfarer.setup());
		assertTrue(script.warnings().isEmpty(), "known extra fields like image are ignored quietly");
	}

	@Test
	void scriptCanReplaceAPackCharacter() {
		Script script = importer.importScript("""
			[
			  {"id": "empath", "name": "Empath (variant)", "team": "townsfolk", "ability": "Something else."},
			  "beekeeper", "chef", "poisoner", "imp"
			]""");
		assertEquals("Empath (variant)", script.find("empath").orElseThrow().name());
		assertTrue(script.warnings().getFirst().contains("defines its own version of \"empath\""));
		assertTrue(script.jinxes().isEmpty(), "the replaced character doesn't keep the pack's jinxes");
	}

	@Test
	void scriptJinxesApplyWhenBothCharactersAreOnTheScript() {
		Script script = importer.importScript("""
			[
			  "empath", "beekeeper", "chef", "poisoner", "imp",
			  {"id": "mirror", "name": "Mirror", "team": "outsider", "ability": "Reflect.",
			   "jinxes": [{"id": "imp", "reason": "Special rule."}, {"id": "nowhere", "reason": "Off script."}]}
			]""");
		assertTrue(script.jinxes().contains(new Jinx("mirror", "imp", "Special rule.")));
		assertTrue(script.jinxes().stream().noneMatch(j -> j.otherId().equals("nowhere")));
		assertTrue(script.warnings().stream().anyMatch(w -> w.contains("\"nowhere\" isn't on the script")));
	}

	@Test
	void metaNightOrderGetsMissingMarkersAdded() {
		Script script = importer.importScript("""
			[
			  {"id": "_meta", "name": "Ordered", "firstNight": ["beekeeper", "empath"],
			   "otherNight": ["imp", "dawn", "empath"]},
			  "empath", "beekeeper", "chef", "poisoner", "imp"
			]""");
		assertEquals(List.of("dusk", "minioninfo", "demoninfo", "beekeeper", "empath", "dawn"), script.firstNightOrder());
		assertEquals(List.of("dusk", "imp", "dawn", "empath"), script.otherNightOrder());
		assertTrue(script.warnings().stream().anyMatch(w -> w.contains("\"firstNight\" had no dusk")));
		assertTrue(script.warnings().stream().anyMatch(w -> w.contains("\"otherNight\" had no dusk")));
	}

	@Test
	void scriptNightOrderOverridesTheServerDefaultOnlyWhereGiven() {
		NightOrderSheet server = new NightOrderSheet(List.of("dusk", "minioninfo", "demoninfo", "dawn"),
			List.of("dusk", "chef", "dawn"));
		Script script = importer.importScript("""
			[
			  {"id": "_meta", "firstNight": ["dusk", "minioninfo", "demoninfo", "empath", "dawn"]},
			  "empath", "beekeeper", "chef", "poisoner", "imp"
			]""");
		NightOrderSheet sheet = script.nightOrderSheet(server);
		assertEquals(List.of("dusk", "minioninfo", "demoninfo", "empath", "dawn"), sheet.firstNight());
		assertEquals(server.otherNight(), sheet.otherNight());
		assertTrue(script.warnings().isEmpty(), script.warnings()::toString);
	}

	@Test
	void evilInfoIsRemovedFromOtherNights() {
		Script script = importer.importScript("""
			[
			  {"id": "_meta", "otherNight": ["dusk", "minioninfo", "imp", "dawn"]},
			  "empath", "beekeeper", "chef", "poisoner", "imp"
			]""");
		assertEquals(List.of("dusk", "imp", "dawn"), script.otherNightOrder());
		assertTrue(script.warnings().getFirst().contains("only happens on the first night"));
	}

	@Test
	void readsExtraRules() {
		Script script = importer.importScript("""
			[
			  {"id": "_meta", "bootlegger": ["Rule one.", "Rule two."]},
			  "empath", "beekeeper", "chef", "poisoner", "imp"
			]""");
		assertEquals(List.of("Rule one.", "Rule two."), script.extraRules());
	}

	@Test
	void warnsAboutUnknownFieldsAndThinScripts() {
		Script script = importer.importScript("""
			[
			  {"id": "_meta", "name": "Thin", "colour": "red"},
			  {"id": "empath", "note": "x"}, "imp"
			]""");
		assertEquals(List.of(
			"Entry 1 (\"_meta\"): unknown field \"colour\" was ignored.",
			"Entry 2: unknown field \"note\" was ignored.",
			"The script has no Minions.",
			"The script has only 1 Townsfolk; even a 5-player game needs 3."), script.warnings());
	}

	// ---------------------------------------------------------- invalid

	@Test
	void reportsEveryProblemInOnePass() {
		DataValidationException e = assertThrows(DataValidationException.class, () -> importer.importScript("""
			[
			  "empath",
			  "ghost",
			  "empath",
			  {"id": "oddity", "name": "Oddity", "team": "wizard"},
			  {"id": "noname", "team": "townsfolk"},
			  {"id": "negative", "name": "Negative", "team": "minion", "firstNight": -1},
			  {"id": "badreminders", "name": "Bad", "team": "outsider", "reminders": "Poisoned"},
			  42,
			  {"id": "_meta", "name": "Broken"},
			  {"id": "_meta", "name": "Again"}
			]"""));
		List<String> problems = e.problems();
		assertEquals(8, problems.size(), problems::toString);
		assertTrue(problems.get(0).startsWith("Entry 2: unknown character \"ghost\"."));
		assertEquals("Entry 3: \"empath\" is already on the script (entry 1).", problems.get(1));
		assertTrue(problems.get(2).startsWith("Entry 4 (\"oddity\"): unknown team \"wizard\"."));
		assertEquals("Entry 5 (\"noname\"): \"name\" is missing.", problems.get(3));
		assertEquals("Entry 6 (\"negative\"): \"firstNight\" must be 0 or more, not -1.", problems.get(4));
		assertEquals("Entry 7 (\"badreminders\"): \"reminders\" must be a list of text.", problems.get(5));
		assertEquals("Entry 8 must be a character id (text) or an object, not 42.", problems.get(6));
		assertEquals("Entry 10: the script has more than one \"_meta\" entry.", problems.get(7));
		assertTrue(e.getMessage().startsWith("The script \"Broken\" has 8 problems:"));
	}

	@Test
	void scriptWithoutADemonIsRefused() {
		DataValidationException e = assertThrows(DataValidationException.class,
			() -> importer.importScript("[\"empath\", \"beekeeper\", \"chef\", \"poisoner\"]"));
		assertEquals(List.of("The script has no Demon, so no game can be set up from it."), e.problems());
	}

	@Test
	void badMetaNightOrderIsAProblem() {
		DataValidationException e = assertThrows(DataValidationException.class, () -> importer.importScript("""
			[
			  {"id": "_meta", "firstNight": ["dusk", "minioninfo", "demoninfo", "beekeeper", "beekeeper", "dawn"]},
			  "empath", "beekeeper", "chef", "poisoner", "imp"
			]"""));
		assertEquals(List.of("Entry 1 (\"_meta\") night order: \"firstNight\" lists \"beekeeper\" more than once."),
			e.problems());
	}

	@Test
	void rejectsFilesThatAreNotScripts() {
		assertFirstProblem("{\"name\": \"not a list\"}", "It must be a JSON list");
		assertFirstProblem("", "It must be a JSON list");
		assertFirstProblem("[\"empath\",", "It is not valid JSON");
		assertFirstProblem("[]", "It is empty.");
		String huge = "[" + "\"empath\",".repeat(ScriptImporter.MAX_ENTRIES) + "\"imp\"]";
		assertFirstProblem(huge, "It has 301 entries");
	}

	@Test
	void entryWithOnlyABlankIdIsAProblem() {
		DataValidationException e = assertThrows(DataValidationException.class,
			() -> importer.importScript("[{\"id\": \"\"}, \"imp\"]"));
		assertEquals(List.of("Entry 1: \"id\" is empty."), e.problems());
	}

	private void assertFirstProblem(String json, String expectedStart) {
		DataValidationException e = assertThrows(DataValidationException.class, () -> importer.importScript(json));
		assertTrue(e.problems().getFirst().startsWith(expectedStart), e.problems()::toString);
	}
}
