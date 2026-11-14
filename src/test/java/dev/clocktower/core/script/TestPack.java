package dev.clocktower.core.script;

/** A small role pack of made-up characters, in the role pack JSON format. */
final class TestPack {
	static final String JSON = """
		[
		  {"id": "empath", "name": "Empath", "team": "townsfolk", "ability": "Each night, learn something.",
		   "firstNight": 30, "otherNight": 40, "firstNightReminder": "Show a number.", "reminders": ["Lit"],
		   "jinxes": [{"id": "poisoner", "reason": "The Poisoner can't target the Empath on the first night."}]},
		  {"id": "beekeeper", "name": "Beekeeper", "team": "townsfolk", "ability": "Learn a player.", "firstNight": 20},
		  {"id": "chef", "name": "Chef", "team": "townsfolk", "ability": "Choose a player.", "otherNight": 10},
		  {"id": "drunk", "name": "Drunk", "team": "outsider", "ability": "You might wander."},
		  {"id": "poisoner", "name": "Poisoner", "team": "minion", "ability": "Poison someone.",
		   "firstNight": 15, "otherNight": 15, "reminders": ["Poisoned"]},
		  {"id": "imp", "name": "Imp", "team": "demon", "ability": "Kill someone.", "otherNight": 25},
		  {"id": "scapegoat", "name": "Scapegoat", "team": "traveller", "ability": "Wander in."},
		  {"id": "almanac", "name": "Almanac", "team": "fabled", "ability": "Weather.", "firstNight": 1}
		]""";

	private TestPack() {
	}

	static CharacterRegistry registry() {
		CharacterRegistry registry = new CharacterRegistry();
		registry.loadPack(JSON, "test pack");
		return registry;
	}
}
