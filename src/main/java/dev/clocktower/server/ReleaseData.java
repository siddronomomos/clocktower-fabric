package dev.clocktower.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.clocktower.core.CharacterIds;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the toolmaker data files The Pandemonium Institute publishes at
 * release.botc.app/resources (the {@code botc-release} repository): {@code roles.json},
 * {@code jinxes.json} and {@code nightsheet.json}.
 *
 * <p>A copy of them comes with the mod; a server owner can put newer ones in
 * {@code config/clocktower/botc/}. This class turns them into a role pack plus one
 * script per base edition.
 */
final class ReleaseData {
	/** The base editions that become scripts: edition id, script key, script name. */
	static final List<String[]> EDITIONS = List.of(
		new String[] {"tb", "tb", "Trouble Brewing"},
		new String[] {"snv", "snv", "Sects & Violets"},
		new String[] {"bmr", "bmr", "Bad Moon Rising"});

	/** The mod's own mapping of official characters to built-in behaviours (for the night helper). */
	static final String OFFICIAL_BEHAVIOURS = "/clocktower/official-behaviours.json";

	/** Teams that are never part of an edition's script (they are added separately). */
	private static final Set<String> NOT_ON_SCRIPTS = Set.of("fabled", "loric");

	private ReleaseData() {
	}

	/**
	 * Adds each character's jinxes from {@code jinxes.json} ({@code [{"id": "a", "jinx": [{"id": "b", "reason": ".."}]}]})
	 * to its entry in {@code roles.json}, the shape role packs use.
	 *
	 * @param jinxesJson may be null when there is no jinx file
	 * @return the merged role pack JSON, or null if {@code roles.json} couldn't be read (see {@code problems})
	 */
	static JsonArray rolesWithJinxes(String rolesJson, String jinxesJson, List<String> problems) {
		JsonArray roles = parseArray(rolesJson, "botc/roles.json", problems);
		if (roles == null) {
			return null;
		}
		Map<String, JsonArray> jinxes = new LinkedHashMap<>();
		JsonArray jinxList = jinxesJson == null ? null : parseArray(jinxesJson, "botc/jinxes.json", problems);
		if (jinxList != null) {
			for (JsonElement e : jinxList) {
				if (e.isJsonObject() && e.getAsJsonObject().has("id") && e.getAsJsonObject().get("jinx") instanceof JsonArray list) {
					jinxes.put(CharacterIds.normalize(e.getAsJsonObject().get("id").getAsString()), list);
				} else {
					problems.add("botc/jinxes.json: an entry isn't {\"id\": ..., \"jinx\": [...]} and was skipped.");
				}
			}
		}
		JsonArray merged = new JsonArray();
		for (JsonElement e : roles) {
			if (e.isJsonObject() && e.getAsJsonObject().has("id")) {
				JsonObject role = e.getAsJsonObject().deepCopy();
				String id = CharacterIds.normalize(role.get("id").getAsString());
				JsonArray own = jinxes.get(id);
				if (own != null && !role.has("jinxes")) {
					role.add("jinxes", own);
				}
				JsonObject behaviour = OfficialBehaviours.MAP.get(id);
				if (behaviour != null && !role.has("behaviour")) {
					role.add("behaviour", behaviour.deepCopy());
				}
				merged.add(role);
			} else {
				merged.add(e);
			}
		}
		return merged;
	}

	/** One script (as script JSON) per base edition, listing that edition's characters that loaded. */
	static Map<String, String> editionScripts(JsonArray roles, Set<String> loadedIds) {
		Map<String, String> scripts = new LinkedHashMap<>();
		for (String[] edition : EDITIONS) {
			JsonArray script = new JsonArray();
			JsonObject meta = new JsonObject();
			meta.addProperty("id", "_meta");
			meta.addProperty("name", edition[2]);
			meta.addProperty("author", "The Pandemonium Institute");
			script.add(meta);
			List<String> ids = new ArrayList<>();
			for (JsonElement e : roles) {
				if (!e.isJsonObject()) {
					continue;
				}
				JsonObject role = e.getAsJsonObject();
				String id = CharacterIds.normalize(string(role, "id"));
				if (edition[0].equals(string(role, "edition")) && !NOT_ON_SCRIPTS.contains(string(role, "team"))
					&& loadedIds.contains(id)) {
					ids.add(id);
				}
			}
			if (!ids.isEmpty()) {
				ids.forEach(script::add);
				scripts.put(edition[1], script.toString());
			}
		}
		return scripts;
	}

	/** The built-in mapping, read once from the mod's jar. */
	static final class OfficialBehaviours {
		static final Map<String, JsonObject> MAP = load();

		private OfficialBehaviours() {
		}

		private static Map<String, JsonObject> load() {
			Map<String, JsonObject> map = new LinkedHashMap<>();
			try (var in = ReleaseData.class.getResourceAsStream(OFFICIAL_BEHAVIOURS)) {
				if (in == null) {
					return map;
				}
				JsonObject root = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
				for (var entry : root.entrySet()) {
					if (!entry.getKey().startsWith("_") && entry.getValue().isJsonObject()) {
						map.put(CharacterIds.normalize(entry.getKey()), entry.getValue().getAsJsonObject());
					}
				}
			} catch (IOException | RuntimeException e) {
				throw new IllegalStateException("The mod's " + OFFICIAL_BEHAVIOURS + " couldn't be read", e);
			}
			return map;
		}
	}

	private static String string(JsonObject object, String key) {
		JsonElement e = object.get(key);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
	}

	private static JsonArray parseArray(String json, String file, List<String> problems) {
		try {
			JsonElement root = JsonParser.parseString(json);
			if (root.isJsonArray()) {
				return root.getAsJsonArray();
			}
			problems.add(file + " must be a JSON list.");
		} catch (JsonParseException e) {
			problems.add(file + " is not valid JSON: " + e.getMessage());
		}
		return null;
	}
}
