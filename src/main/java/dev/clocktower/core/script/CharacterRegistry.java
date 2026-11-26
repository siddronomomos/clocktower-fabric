package dev.clocktower.core.script;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.DataValidationException;
import dev.clocktower.core.RoleDefinition;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Every character the server knows about, gathered from role packs. Scripts
 * that only name a character (e.g. {@code "empath"}) are resolved here.
 *
 * <p>A role pack is a JSON list of full character definitions (the format
 * {@link CharacterParser} reads). The official characters are loaded as one; server
 * owners can add more.
 */
public final class CharacterRegistry {
	private final Map<String, RoleDefinition> characters = new LinkedHashMap<>();
	private final Map<String, String> sourceOf = new LinkedHashMap<>();
	private final List<Jinx> jinxes = new ArrayList<>();

	/** Adds one character. Ids must be unique across all packs. */
	public void register(RoleDefinition role, String source) {
		String existing = sourceOf.get(role.id());
		if (existing != null) {
			throw new DataValidationException("Role pack \"" + source + "\"",
				List.of("\"" + role.id() + "\" is already defined by \"" + existing + "\"."));
		}
		characters.put(role.id(), role);
		sourceOf.put(role.id(), source);
	}

	/**
	 * Loads a role pack. Either the whole pack loads or none of it does.
	 *
	 * @return warnings (e.g. unknown fields), which don't stop loading
	 * @throws DataValidationException listing every problem in the pack
	 */
	public List<String> loadPack(String json, String packName) {
		return loadPack(json, packName, false);
	}

	/**
	 * Like {@link #loadPack(String, String)}, but with {@code skipDefined} a character whose id another pack
	 * already uses is left out (with a warning) instead of failing the whole pack. Used for large rosters
	 * that may overlap a server's own packs.
	 */
	public List<String> loadPack(String json, String packName, boolean skipDefined) {
		String what = "Role pack \"" + packName + "\"";
		JsonElement root;
		try {
			root = JsonParser.parseString(json);
		} catch (JsonParseException e) {
			throw new DataValidationException(what, List.of("It is not valid JSON: " + ScriptImporter.rootCause(e)));
		}
		if (!root.isJsonArray()) {
			throw new DataValidationException(what, List.of("It must be a JSON list of character definitions."));
		}
		List<String> problems = new ArrayList<>();
		List<String> warnings = new ArrayList<>();
		List<CharacterParser.Parsed> parsed = new ArrayList<>();
		Map<String, Integer> seenAt = new LinkedHashMap<>();
		JsonArray array = root.getAsJsonArray();
		for (int i = 0; i < array.size(); i++) {
			String where = "Entry " + (i + 1);
			JsonElement e = array.get(i);
			if (!e.isJsonObject() || !CharacterParser.isDefinition(e.getAsJsonObject())) {
				problems.add(where + " must be a full character definition (with id, name and team).");
				continue;
			}
			CharacterParser.Parsed p = CharacterParser.parse(e.getAsJsonObject(), where, problems, warnings);
			if (p == null) {
				continue;
			}
			String id = p.role().id();
			Integer first = seenAt.putIfAbsent(id, i + 1);
			if (first != null) {
				problems.add(where + ": \"" + id + "\" is already defined in entry " + first + ".");
			} else if (sourceOf.containsKey(id) && skipDefined) {
				warnings.add("\"" + id + "\" was left out: \"" + sourceOf.get(id) + "\" already defines a character with that id.");
			} else if (sourceOf.containsKey(id)) {
				problems.add(where + ": \"" + id + "\" is already defined by \"" + sourceOf.get(id) + "\".");
			} else {
				parsed.add(p);
			}
		}
		if (!problems.isEmpty()) {
			throw new DataValidationException(what, problems);
		}
		for (CharacterParser.Parsed p : parsed) {
			register(p.role(), packName);
			jinxes.addAll(p.jinxes());
		}
		return List.copyOf(warnings);
	}

	public Optional<RoleDefinition> find(String id) {
		return Optional.ofNullable(characters.get(CharacterIds.normalize(id)));
	}

	public Collection<RoleDefinition> all() {
		return Collections.unmodifiableCollection(characters.values());
	}

	/** Jinxes defined by loaded packs. */
	public List<Jinx> jinxes() {
		return List.copyOf(jinxes);
	}

	public int size() {
		return characters.size();
	}
}
