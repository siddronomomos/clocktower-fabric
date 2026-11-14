package dev.clocktower.core.script;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DataValidationException;
import dev.clocktower.core.NightOrderSheet;
import dev.clocktower.core.RoleDefinition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Imports a script in the standard script JSON format: a list whose entries are
 * <ul>
 *   <li>a character id, e.g. {@code "empath"}</li>
 *   <li>an object naming a character, e.g. {@code {"id": "empath"}}</li>
 *   <li>a full definition of a custom character (see {@link CharacterParser})</li>
 *   <li>at most one {@code {"id": "_meta", ...}} entry with the script's name,
 *       author, custom night order and extra rules</li>
 * </ul>
 *
 * <p>Characters named by id are looked up in a {@link CharacterRegistry}. Every
 * problem in the file is collected and reported together; nothing is imported
 * unless the whole script is valid.
 */
public final class ScriptImporter {
	/** Scripts longer than this are refused, to keep a bad file from slowing the server. */
	public static final int MAX_ENTRIES = 300;

	private static final String META_ID = "_meta";
	private static final Set<String> KNOWN_META_FIELDS = Set.of(
		"id", "name", "author", "logo", "background", "almanac", "hideTitle", "bootlegger", "firstNight", "otherNight");

	private final CharacterRegistry registry;

	public ScriptImporter(CharacterRegistry registry) {
		this.registry = registry;
	}

	/**
	 * @throws DataValidationException listing every problem in the script
	 */
	public Script importScript(String json) {
		JsonElement root;
		try {
			root = JsonParser.parseString(json);
		} catch (JsonParseException e) {
			throw new DataValidationException("The script", List.of("It is not valid JSON: " + rootCause(e)));
		}
		if (root == null || !root.isJsonArray()) {
			throw new DataValidationException("The script",
				List.of("It must be a JSON list of characters (the format the script tool exports)."));
		}
		JsonArray entries = root.getAsJsonArray();
		if (entries.isEmpty()) {
			throw new DataValidationException("The script", List.of("It is empty."));
		}
		if (entries.size() > MAX_ENTRIES) {
			throw new DataValidationException("The script",
				List.of("It has " + entries.size() + " entries; the most allowed is " + MAX_ENTRIES + "."));
		}

		List<String> problems = new ArrayList<>();
		List<String> warnings = new ArrayList<>();
		Map<String, RoleDefinition> characters = new LinkedHashMap<>();
		Map<String, Integer> entryOf = new HashMap<>();
		List<Jinx> scriptJinxes = new ArrayList<>();
		Set<String> definedByScript = new HashSet<>();
		Meta meta = null;

		for (int i = 0; i < entries.size(); i++) {
			String where = "Entry " + (i + 1);
			JsonElement entry = entries.get(i);
			RoleDefinition role = null;

			if (entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()) {
				String raw = entry.getAsString();
				if (raw.equals(META_ID)) {
					warnings.add(where + ": \"_meta\" as plain text has no effect and was ignored.");
					continue;
				}
				role = resolve(raw, where, problems);
			} else if (entry.isJsonObject()) {
				JsonObject object = entry.getAsJsonObject();
				if (isMeta(object)) {
					if (meta != null) {
						problems.add(where + ": the script has more than one \"_meta\" entry.");
					} else {
						meta = parseMeta(object, where, problems, warnings);
					}
					continue;
				}
				if (CharacterParser.isDefinition(object)) {
					CharacterParser.Parsed parsed = CharacterParser.parse(object, where, problems, warnings);
					if (parsed != null) {
						role = parsed.role();
						scriptJinxes.addAll(parsed.jinxes());
						definedByScript.add(role.id());
						if (registry.find(role.id()).isPresent()) {
							warnings.add(where + ": the script defines its own version of \"" + role.id()
								+ "\", which replaces the role pack's version for this script.");
						}
					}
				} else {
					JsonFields f = new JsonFields(object, where, problems);
					String raw = f.string("id", true, "");
					for (String key : object.keySet()) {
						if (!key.equals("id")) {
							warnings.add(where + ": unknown field \"" + key + "\" was ignored.");
						}
					}
					if (!raw.isBlank()) {
						role = resolve(raw, where, problems);
					}
				}
			} else {
				problems.add(where + " must be a character id (text) or an object, not " + entry + ".");
			}

			if (role != null) {
				Integer first = entryOf.putIfAbsent(role.id(), i + 1);
				if (first != null) {
					problems.add(where + ": \"" + role.id() + "\" is already on the script (entry " + first + ").");
				} else {
					characters.put(role.id(), role);
				}
			}
		}

		List<RoleDefinition> list = List.copyOf(characters.values());
		if (problems.isEmpty()) {
			checkComposition(list, problems, warnings);
		}
		List<Jinx> jinxes = applicableJinxes(scriptJinxes, definedByScript, characters, warnings);

		String name = meta != null && !meta.name.isBlank() ? meta.name : "Untitled script";
		if (!problems.isEmpty()) {
			throw new DataValidationException("The script \"" + name + "\"", problems);
		}
		return new Script(name, meta == null ? "" : meta.author, list, jinxes,
			meta == null ? List.of() : meta.extraRules,
			meta == null ? null : meta.firstNight,
			meta == null ? null : meta.otherNight,
			warnings);
	}

	private RoleDefinition resolve(String rawId, String where, List<String> problems) {
		String id = CharacterIds.normalize(rawId);
		if (id.isEmpty()) {
			problems.add(where + ": \"" + rawId + "\" is not a valid character id.");
			return null;
		}
		return registry.find(id).orElseGet(() -> {
			problems.add(where + ": unknown character \"" + id + "\". It isn't in any loaded role pack; add it to one, "
				+ "or put its full definition (id, name, team, ability) in the script.");
			return null;
		});
	}

	private static boolean isMeta(JsonObject object) {
		JsonElement id = object.get("id");
		return id != null && id.isJsonPrimitive() && META_ID.equals(id.getAsString());
	}

	private record Meta(String name, String author, List<String> extraRules, List<String> firstNight, List<String> otherNight) {
	}

	private static Meta parseMeta(JsonObject object, String where, List<String> problems, List<String> warnings) {
		String label = where + " (\"_meta\")";
		JsonFields f = new JsonFields(object, label, problems);
		String name = f.string("name", false, "");
		String author = f.string("author", false, "");
		List<String> extraRules = f.stringList("bootlegger");
		List<String> first = f.has("firstNight") ? completeNightList(f.stringList("firstNight"), true, label, warnings) : null;
		List<String> other = f.has("otherNight") ? completeNightList(f.stringList("otherNight"), false, label, warnings) : null;
		for (String key : object.keySet()) {
			if (!KNOWN_META_FIELDS.contains(key)) {
				warnings.add(label + ": unknown field \"" + key + "\" was ignored.");
			}
		}
		if (first != null || other != null) {
			try {
				NightOrderSheet standard = NightOrderSheet.standard();
				new NightOrderSheet(first != null ? first : standard.firstNight(), other != null ? other : standard.otherNight());
			} catch (DataValidationException e) {
				e.problems().forEach(p -> problems.add(label + " night order: " + p));
			}
		}
		return new Meta(name, author, extraRules, first, other);
	}

	/**
	 * Scripts often list only characters in their night order. Adds the markers
	 * a night sheet needs where they're missing, and drops evil-info markers from
	 * other nights.
	 */
	private static List<String> completeNightList(List<String> raw, boolean first, String label, List<String> warnings) {
		String key = first ? "firstNight" : "otherNight";
		List<String> ids = new ArrayList<>(raw.stream().map(CharacterIds::normalize).toList());
		List<String> added = new ArrayList<>();
		if (!ids.contains(NightOrderSheet.DUSK)) {
			ids.addFirst(NightOrderSheet.DUSK);
			added.add(NightOrderSheet.DUSK);
		}
		if (first) {
			int afterDusk = ids.indexOf(NightOrderSheet.DUSK) + 1;
			if (!ids.contains(NightOrderSheet.DEMON_INFO)) {
				ids.add(afterDusk, NightOrderSheet.DEMON_INFO);
				added.add(NightOrderSheet.DEMON_INFO);
			}
			if (!ids.contains(NightOrderSheet.MINION_INFO)) {
				ids.add(afterDusk, NightOrderSheet.MINION_INFO);
				added.add(NightOrderSheet.MINION_INFO);
			}
		} else if (ids.removeAll(List.of(NightOrderSheet.MINION_INFO, NightOrderSheet.DEMON_INFO))) {
			warnings.add(label + ": \"" + key + "\" listed Minion/Demon info, which only happens on the first night; removed.");
		}
		if (!ids.contains(NightOrderSheet.DAWN)) {
			ids.add(NightOrderSheet.DAWN);
			added.add(NightOrderSheet.DAWN);
		}
		if (!added.isEmpty()) {
			warnings.add(label + ": \"" + key + "\" had no " + String.join(", ", added) + "; added "
				+ (first ? "(dusk first, Minion and Demon info straight after it, dawn last)." : "(dusk first, dawn last)."));
		}
		return ids;
	}

	private static void checkComposition(List<RoleDefinition> characters, List<String> problems, List<String> warnings) {
		if (characters.stream().noneMatch(c -> c.type() == CharacterType.DEMON)) {
			problems.add("The script has no Demon, so no game can be set up from it.");
		}
		if (characters.stream().noneMatch(c -> c.type() == CharacterType.MINION)) {
			warnings.add("The script has no Minions.");
		}
		long townsfolk = characters.stream().filter(c -> c.type() == CharacterType.TOWNSFOLK).count();
		if (townsfolk < 3) {
			warnings.add("The script has only " + townsfolk + " Townsfolk; even a 5-player game needs 3.");
		}
	}

	/** Jinxes from the script and the role packs that involve two characters on the script. */
	private List<Jinx> applicableJinxes(List<Jinx> scriptJinxes, Set<String> definedByScript,
	                                    Map<String, RoleDefinition> onScript, List<String> warnings) {
		List<Jinx> result = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (Jinx jinx : scriptJinxes) {
			if (!onScript.containsKey(jinx.otherId())) {
				warnings.add("The jinx between \"" + jinx.characterId() + "\" and \"" + jinx.otherId()
					+ "\" was ignored: \"" + jinx.otherId() + "\" isn't on the script.");
			} else if (seen.add(jinx.characterId() + "/" + jinx.otherId())) {
				result.add(jinx);
			}
		}
		for (Jinx jinx : registry.jinxes()) {
			// A script's own version of a character replaces the pack's jinxes for it.
			if (!definedByScript.contains(jinx.characterId()) && onScript.containsKey(jinx.characterId()) && onScript.containsKey(jinx.otherId())
				&& seen.add(jinx.characterId() + "/" + jinx.otherId())) {
				result.add(jinx);
			}
		}
		return result;
	}

	static String rootCause(Throwable e) {
		Throwable t = e;
		while (t.getCause() != null) {
			t = t.getCause();
		}
		return t.getMessage();
	}
}
