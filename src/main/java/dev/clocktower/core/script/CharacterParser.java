package dev.clocktower.core.script;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.clocktower.core.BehaviourSpec;
import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.SpecialFeature;
import dev.clocktower.core.ability.Abilities;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reads one full character definition, in the same shape scripts use for
 * custom characters:
 * <pre>{"id": "beekeeper", "name": "Beekeeper", "team": "townsfolk",
 *  "ability": "...", "firstNight": 30, "otherNight": 40,
 *  "firstNightReminder": "...", "otherNightReminder": "...",
 *  "reminders": ["..."], "remindersGlobal": ["..."], "setup": false,
 *  "jinxes": [{"id": "other", "reason": "..."}],
 *  "special": [{"type": "signal", "name": "card", "value": "...", "time": "night"}]}</pre>
 */
final class CharacterParser {
	static final Map<String, CharacterType> TEAMS = Map.of(
		"townsfolk", CharacterType.TOWNSFOLK,
		"outsider", CharacterType.OUTSIDER,
		"minion", CharacterType.MINION,
		"demon", CharacterType.DEMON,
		"traveller", CharacterType.TRAVELLER,
		"traveler", CharacterType.TRAVELLER,
		"fabled", CharacterType.FABLED,
		"loric", CharacterType.LORIC);

	/** Fields that are understood, or safely ignored (art and app-specific extras). */
	private static final Set<String> KNOWN_FIELDS = Set.of(
		"id", "name", "team", "ability", "firstNight", "otherNight", "firstNightReminder", "otherNightReminder",
		"reminders", "remindersGlobal", "setup", "jinxes", "image", "edition", "flavor", "special", "author",
		"behaviour", "behavior");

	record Parsed(RoleDefinition role, List<Jinx> jinxes) {
	}

	private CharacterParser() {
	}

	/** True if an object carries a definition rather than just naming a character. */
	static boolean isDefinition(JsonObject object) {
		return object.has("name") || object.has("team") || object.has("ability");
	}

	/**
	 * @return the character, or null if it had problems (they are added to {@code problems})
	 */
	static Parsed parse(JsonObject object, String where, List<String> problems, List<String> warnings) {
		int before = problems.size();
		JsonFields f = new JsonFields(object, where, problems);

		String rawId = f.string("id", true, "");
		String id = CharacterIds.normalize(rawId);
		if (!rawId.isBlank() && id.isEmpty()) {
			problems.add(where + ": id \"" + rawId + "\" has no letters or digits.");
		}
		String label = id.isEmpty() ? where : where + " (\"" + id + "\")";
		f = new JsonFields(object, label, problems);

		String name = f.string("name", true, "");
		String teamText = f.string("team", true, "");
		CharacterType type = TEAMS.get(teamText.toLowerCase(Locale.ROOT));
		if (!teamText.isBlank() && type == null) {
			problems.add(label + ": unknown team \"" + teamText + "\". Use one of: townsfolk, outsider, minion, demon, "
				+ "traveller, fabled, loric.");
		}
		String ability = f.string("ability", false, "");
		if (ability.isBlank() && problems.size() == before) {
			warnings.add(label + " has no ability text.");
		}
		double firstNight = f.nonNegativeNumber("firstNight");
		double otherNight = f.nonNegativeNumber("otherNight");
		String firstNightReminder = f.string("firstNightReminder", false, "");
		String otherNightReminder = f.string("otherNightReminder", false, "");
		List<String> reminders = f.stringList("reminders");
		List<String> globalReminders = f.stringList("remindersGlobal");
		boolean setup = f.bool("setup");
		List<Jinx> jinxes = parseJinxes(f.array("jinxes"), id, label, problems);
		String behaviourKey = object.has("behaviour") ? "behaviour" : "behavior";
		BehaviourSpec behaviour = parseBehaviour(object.get(behaviourKey), label, problems);
		List<SpecialFeature> specials = parseSpecials(object.get("special"), label, warnings);

		for (String key : object.keySet()) {
			if (!KNOWN_FIELDS.contains(key)) {
				warnings.add(label + ": unknown field \"" + key + "\" was ignored.");
			}
		}

		if (problems.size() > before) {
			return null;
		}
		RoleDefinition role = new RoleDefinition(id, name, type, ability, firstNight, otherNight,
			firstNightReminder, otherNightReminder, reminders, globalReminders, setup, behaviour, specials);
		return new Parsed(role, jinxes);
	}

	/**
	 * Reads the special features. The list is the official app's and grows with it, so what the mod can't make out is
	 * left out with a note: a script is never refused for it.
	 */
	private static List<SpecialFeature> parseSpecials(JsonElement element, String label, List<String> warnings) {
		if (element == null || element.isJsonNull()) {
			return List.of();
		}
		if (!element.isJsonArray()) {
			warnings.add(label + ": \"special\" isn't a list; it was ignored.");
			return List.of();
		}
		List<SpecialFeature> specials = new ArrayList<>();
		for (JsonElement entry : element.getAsJsonArray()) {
			parseSpecial(entry).ifPresentOrElse(specials::add,
				() -> warnings.add(label + ": a special feature the mod doesn't know was ignored: " + entry));
		}
		return specials;
	}

	private static Optional<SpecialFeature> parseSpecial(JsonElement entry) {
		if (!entry.isJsonObject()) {
			return Optional.empty();
		}
		JsonObject object = entry.getAsJsonObject();
		Optional<SpecialFeature.Kind> known = SpecialFeature.Kind.of(word(object, "type"), word(object, "name"));
		// (Whose it is to point is a word of its own. Of any other type's, nobody would learn that they are asked to.)
		String value = known.filter(kind -> kind == SpecialFeature.Kind.POINTING).isPresent() ? word(object, "global") : word(object, "value").strip();
		return known.filter(kind -> switch (kind) {
				case CARD, ANSWER -> !value.isEmpty();
				case VOTE_COUNTS_AS -> value.matches("-?\\d{1,3}");
				case POINTING -> value.isEmpty() || value.equals(SpecialFeature.THE_MINIONS);
				default -> true;
			})
			.flatMap(kind -> SpecialFeature.Time.of(word(object, "time")).map(time -> new SpecialFeature(kind, value, time)));
	}

	/** A text or a number as it is written; "" for neither. */
	private static String word(JsonObject object, String key) {
		JsonElement element = object.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
	}

	/**
	 * Reads {@code {"kind": "oneOfTwo", "type": "minion"}}: a kind plus settings,
	 * checked against the built-in catalogue.
	 */
	private static BehaviourSpec parseBehaviour(JsonElement element, String label, List<String> problems) {
		if (element == null || element.isJsonNull()) {
			return null;
		}
		if (!element.isJsonObject()) {
			problems.add(label + ": \"behaviour\" must be an object like {\"kind\": \"poison\"}.");
			return null;
		}
		JsonObject object = element.getAsJsonObject();
		String kind = new JsonFields(object, label + " behaviour", problems).string("kind", true, "");
		Map<String, String> params = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
			if (entry.getKey().equals("kind")) {
				continue;
			}
			if (!entry.getValue().isJsonPrimitive()) {
				problems.add(label + ": behaviour setting \"" + entry.getKey() + "\" must be text, a number or true/false.");
				continue;
			}
			params.put(entry.getKey(), entry.getValue().getAsString());
		}
		if (kind.isBlank()) {
			return null;
		}
		BehaviourSpec spec = new BehaviourSpec(kind, params);
		List<String> found = Abilities.validate(spec);
		found.forEach(p -> problems.add(label + ": " + p));
		return found.isEmpty() ? spec : null;
	}

	private static List<Jinx> parseJinxes(JsonArray array, String id, String label, List<String> problems) {
		if (array == null) {
			return List.of();
		}
		List<Jinx> jinxes = new ArrayList<>();
		for (int i = 0; i < array.size(); i++) {
			JsonElement e = array.get(i);
			String where = label + " jinx " + (i + 1);
			if (!e.isJsonObject()) {
				problems.add(where + " must be an object with \"id\" and \"reason\".");
				continue;
			}
			JsonFields f = new JsonFields(e.getAsJsonObject(), where, problems);
			String other = CharacterIds.normalize(f.string("id", true, ""));
			String reason = f.string("reason", true, "");
			if (!other.isEmpty() && !reason.isBlank()) {
				jinxes.add(new Jinx(id, other, reason));
			}
		}
		return jinxes;
	}
}
