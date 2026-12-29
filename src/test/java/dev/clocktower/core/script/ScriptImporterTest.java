package dev.clocktower.core.script;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DataValidationException;
import dev.clocktower.core.NightOrderSheet;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.SpecialFeature;
import dev.clocktower.core.SpecialFeature.Kind;
import dev.clocktower.core.SpecialFeature.Time;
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
			  "empath", {"id": "washerwoman"}, "Monk", "poisoner", "imp", "scapegoat", "doomsayer"
			]""");
		assertEquals("Test Town", script.name());
		assertEquals("Sam", script.author());
		assertEquals(List.of("empath", "washerwoman", "monk", "poisoner", "imp", "scapegoat", "doomsayer"),
			script.characters().stream().map(RoleDefinition::id).toList());
		assertEquals(3, script.charactersOfType(CharacterType.TOWNSFOLK).size());
		assertEquals(1, script.charactersOfType(CharacterType.TRAVELLER).size());
		assertTrue(script.warnings().isEmpty(), script.warnings()::toString);
		assertEquals(1, script.jinxes().size(), "the pack's Empath/Poisoner jinx applies");
		assertNull(script.firstNightOrder());

		Script untitled = importer.importScript("[\"empath\", \"washerwoman\", \"monk\", \"poisoner\", \"imp\"]");
		assertEquals("Untitled script", untitled.name(), "without a _meta entry");
		assertEquals("", untitled.author());
	}

	@Test
	void importsCustomCharacterDefinitions() {
		Script script = importer.importScript("""
			[
			  "empath", "washerwoman", "monk", "poisoner", "imp",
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
			  "washerwoman", "monk", "poisoner", "imp"
			]""");
		assertEquals("Empath (variant)", script.find("empath").orElseThrow().name());
		assertTrue(script.warnings().getFirst().contains("defines its own version of \"empath\""));
		assertTrue(script.jinxes().isEmpty(), "the replaced character doesn't keep the pack's jinxes");
	}

	@Test
	void scriptJinxesApplyWhenBothCharactersAreOnTheScript() {
		Script script = importer.importScript("""
			[
			  "empath", "washerwoman", "monk", "poisoner", "imp",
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
			  {"id": "_meta", "name": "Ordered", "firstNight": ["washerwoman", "empath"],
			   "otherNight": ["imp", "dawn", "empath"]},
			  "empath", "washerwoman", "monk", "poisoner", "imp"
			]""");
		assertEquals(List.of("dusk", "minioninfo", "demoninfo", "washerwoman", "empath", "dawn"), script.firstNightOrder());
		assertEquals(List.of("dusk", "imp", "dawn", "empath"), script.otherNightOrder());
		assertTrue(script.warnings().stream().anyMatch(w -> w.contains("\"firstNight\" had no dusk")));
		assertTrue(script.warnings().stream().anyMatch(w -> w.contains("\"otherNight\" had no dusk")));
	}

	@Test
	void scriptNightOrderOverridesTheServerDefaultOnlyWhereGiven() {
		NightOrderSheet server = new NightOrderSheet(List.of("dusk", "minioninfo", "demoninfo", "dawn"),
			List.of("dusk", "monk", "dawn"));
		Script script = importer.importScript("""
			[
			  {"id": "_meta", "firstNight": ["dusk", "minioninfo", "demoninfo", "empath", "dawn"]},
			  "empath", "washerwoman", "monk", "poisoner", "imp"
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
			  "empath", "washerwoman", "monk", "poisoner", "imp"
			]""");
		assertEquals(List.of("dusk", "imp", "dawn"), script.otherNightOrder());
		assertTrue(script.warnings().getFirst().contains("only happens on the first night"));
	}

	@Test
	void readsExtraRules() {
		Script script = importer.importScript("""
			[
			  {"id": "_meta", "bootlegger": ["Rule one.", "Rule two."]},
			  "empath", "washerwoman", "monk", "poisoner", "imp"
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

	@Test
	void theSpecialFeaturesOfACharacterAreRead() {
		Script script = importer.importScript(SCRIPT_WITH_AN_EMPATH.formatted("""
			[{"type": "signal", "name": "card", "value": "Count your neighbours", "time": "firstNight"},
			 {"type": "signal", "name": "player", "value": " Ask me again "},
			 {"type": "signal", "name": "grimoire", "time": "night"},
			 {"type": "vote", "name": "multiplier", "value": -1}, {"type": "vote", "name": "multiplier", "value": "3"}]"""));
		assertEquals(List.of(new SpecialFeature(Kind.CARD, "Count your neighbours", Time.FIRST_NIGHT),
			new SpecialFeature(Kind.ANSWER, "Ask me again", Time.ANY), new SpecialFeature(Kind.GRIMOIRE, "", Time.NIGHT),
			new SpecialFeature(Kind.VOTE_COUNTS_AS, "-1", Time.ANY), new SpecialFeature(Kind.VOTE_COUNTS_AS, "3", Time.ANY)),
			script.find("empath").orElseThrow().specials());
	}

	@Test
	void aSpecialFeatureTheModCantMakeOutIsLeftOutWithANote() {
		Script script = importer.importScript(SCRIPT_WITH_AN_EMPATH.formatted("""
			[{"type": "signal", "name": "gong"}, "grimoire", {"type": "signal", "name": "card"},
			 {"type": "vote", "name": "multiplier", "value": "twice"}, {"type": "signal", "name": "grimoire", "time": "teatime"},
			 {"type": "vote", "name": "hidden"}]"""));
		assertEquals(List.of(new SpecialFeature(Kind.HIDDEN_VOTE, "", Time.ANY)), script.find("empath").orElseThrow().specials());
		List<String> notes = script.warnings().stream().filter(note -> note.contains("special feature")).toList();
		assertEquals(5, notes.size(), notes::toString);
		assertEquals("Entry 1 (\"empath\"): a special feature the mod doesn't know was ignored: {\"type\":\"signal\",\"name\":\"gong\"}",
			notes.getFirst());

		Script notAList = importer.importScript(SCRIPT_WITH_AN_EMPATH.formatted("\"grimoire\""));
		assertEquals(List.of(), notAList.find("empath").orElseThrow().specials());
		assertTrue(notAList.warnings().contains("Entry 1 (\"empath\"): \"special\" isn't a list; it was ignored."));
	}

	/** A script with an Empath of its own, whose special features are to be filled in. */
	private static final String SCRIPT_WITH_AN_EMPATH = """
		[{"id": "empath", "name": "Empath", "team": "townsfolk", "ability": "How many?", "special": %s},
		 "washerwoman", "monk", "poisoner", "imp"]""";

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
			() -> importer.importScript("[\"empath\", \"washerwoman\", \"monk\", \"poisoner\"]"));
		assertEquals(List.of("The script has no Demon, so no game can be set up from it."), e.problems());
	}

	@Test
	void badMetaNightOrderIsAProblem() {
		DataValidationException e = assertThrows(DataValidationException.class, () -> importer.importScript("""
			[
			  {"id": "_meta", "firstNight": ["dusk", "minioninfo", "demoninfo", "washerwoman", "washerwoman", "dawn"]},
			  "empath", "washerwoman", "monk", "poisoner", "imp"
			]"""));
		assertEquals(List.of("Entry 1 (\"_meta\") night order: \"firstNight\" lists \"washerwoman\" more than once."),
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
