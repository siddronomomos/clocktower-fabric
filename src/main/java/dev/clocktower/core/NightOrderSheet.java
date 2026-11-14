package dev.clocktower.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The order characters wake in, as two lists of character ids: one for the
 * first night and one for other nights. Besides character ids, the lists
 * contain four markers:
 * <ul>
 *   <li>{@code dusk} - start of the night (must be first)</li>
 *   <li>{@code minioninfo} and {@code demoninfo} - when the evil team learns each other (first night)</li>
 *   <li>{@code dawn} - when the night ends; ids after it act after dawn</li>
 * </ul>
 *
 * <p>JSON format (the same shape scripts use for a custom night order):
 * <pre>{"firstNight": ["dusk", "...", "minioninfo", "...", "demoninfo", "...", "dawn"],
 *  "otherNight": ["dusk", "...", "dawn"]}</pre>
 *
 * <p>A character that isn't on the sheet but has a night-order number of its
 * own still wakes: it is placed just before dawn, ordered by that number.
 */
public record NightOrderSheet(List<String> firstNight, List<String> otherNight) {
	public static final String DUSK = "dusk";
	public static final String MINION_INFO = "minioninfo";
	public static final String DEMON_INFO = "demoninfo";
	public static final String DAWN = "dawn";

	private static final NightOrderSheet STANDARD = new NightOrderSheet(
		List.of(DUSK, MINION_INFO, DEMON_INFO, DAWN),
		List.of(DUSK, DAWN));

	public NightOrderSheet {
		List<String> problems = new ArrayList<>();
		firstNight = normalizeAndCheck("firstNight", firstNight, true, problems);
		otherNight = normalizeAndCheck("otherNight", otherNight, false, problems);
		if (!problems.isEmpty()) {
			throw new DataValidationException("The night order", problems);
		}
	}

	/** Only the markers: every character is ordered by its own night-order number. */
	public static NightOrderSheet standard() {
		return STANDARD;
	}

	/**
	 * Reads a night sheet from JSON. A missing list falls back to the standard
	 * one for that night.
	 *
	 * @throws DataValidationException listing every problem found
	 */
	public static NightOrderSheet parse(String json) {
		JsonElement root;
		try {
			root = JsonParser.parseString(json);
		} catch (JsonParseException e) {
			throw new DataValidationException("The night order", List.of("It is not valid JSON: " + rootCause(e)));
		}
		if (!root.isJsonObject()) {
			throw new DataValidationException("The night order",
				List.of("It must be a JSON object with \"firstNight\" and \"otherNight\" lists."));
		}
		return fromJson(root.getAsJsonObject(), "The night order");
	}

	/** Reads the {@code firstNight}/{@code otherNight} lists from an object, e.g. a script's meta entry. */
	public static NightOrderSheet fromJson(JsonObject object, String what) {
		List<String> problems = new ArrayList<>();
		List<String> first = readList(object, "firstNight", problems);
		List<String> other = readList(object, "otherNight", problems);
		if (!problems.isEmpty()) {
			throw new DataValidationException(what, problems);
		}
		return new NightOrderSheet(first == null ? STANDARD.firstNight : first, other == null ? STANDARD.otherNight : other);
	}

	public List<String> forNight(boolean first) {
		return first ? firstNight : otherNight;
	}

	/** Position of an id on that night's list, or -1 if it isn't on it. */
	public int indexOf(String id, boolean first) {
		return forNight(first).indexOf(CharacterIds.normalize(id));
	}

	private static List<String> readList(JsonObject object, String key, List<String> problems) {
		if (!object.has(key)) {
			return null;
		}
		JsonElement element = object.get(key);
		if (!element.isJsonArray()) {
			problems.add("\"" + key + "\" must be a list of character ids.");
			return null;
		}
		JsonArray array = element.getAsJsonArray();
		List<String> ids = new ArrayList<>(array.size());
		for (int i = 0; i < array.size(); i++) {
			JsonElement entry = array.get(i);
			if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString()) {
				problems.add("\"" + key + "\" entry " + (i + 1) + " is not a text id: " + entry);
				continue;
			}
			ids.add(entry.getAsString());
		}
		return ids;
	}

	private static List<String> normalizeAndCheck(String key, List<String> raw, boolean first, List<String> problems) {
		if (raw == null) {
			problems.add("\"" + key + "\" is missing.");
			return List.of();
		}
		List<String> ids = new ArrayList<>(raw.size());
		Set<String> seen = new HashSet<>();
		for (int i = 0; i < raw.size(); i++) {
			String id = CharacterIds.normalize(raw.get(i));
			if (id.isEmpty()) {
				problems.add("\"" + key + "\" entry " + (i + 1) + " is empty.");
			} else if (!seen.add(id)) {
				problems.add("\"" + key + "\" lists \"" + id + "\" more than once.");
			} else {
				ids.add(id);
			}
		}
		if (!ids.isEmpty() && !ids.getFirst().equals(DUSK)) {
			problems.add("\"" + key + "\" must start with \"" + DUSK + "\".");
		}
		if (!ids.contains(DAWN)) {
			problems.add("\"" + key + "\" must contain \"" + DAWN + "\".");
		}
		if (first) {
			for (String marker : List.of(MINION_INFO, DEMON_INFO)) {
				if (!ids.contains(marker)) {
					problems.add("\"" + key + "\" must contain \"" + marker + "\".");
				}
			}
		} else {
			for (String marker : List.of(MINION_INFO, DEMON_INFO)) {
				if (ids.contains(marker)) {
					problems.add("\"" + key + "\" can't contain \"" + marker + "\": evil info is only given on the first night.");
				}
			}
		}
		return List.copyOf(ids);
	}

	private static String rootCause(Throwable e) {
		Throwable t = e;
		while (t.getCause() != null) {
			t = t.getCause();
		}
		return t.getMessage();
	}
}
