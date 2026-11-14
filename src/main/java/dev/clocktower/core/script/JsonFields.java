package dev.clocktower.core.script;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/**
 * Typed reads from a JSON object that record a readable problem instead of
 * throwing, so one pass over a file can report everything wrong with it.
 */
final class JsonFields {
	private final JsonObject object;
	private final String where;
	private final List<String> problems;

	JsonFields(JsonObject object, String where, List<String> problems) {
		this.object = object;
		this.where = where;
		this.problems = problems;
	}

	boolean has(String key) {
		return object.has(key) && !object.get(key).isJsonNull();
	}

	/** A text field, or {@code fallback} if absent. Records a problem if present but not text, or required and missing. */
	String string(String key, boolean required, String fallback) {
		if (!has(key)) {
			if (required) {
				problems.add(where + ": \"" + key + "\" is missing.");
			}
			return fallback;
		}
		JsonElement e = object.get(key);
		if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
			problems.add(where + ": \"" + key + "\" must be text.");
			return fallback;
		}
		String value = e.getAsString();
		if (required && value.isBlank()) {
			problems.add(where + ": \"" + key + "\" is empty.");
		}
		return value;
	}

	/** A number of 0 or more, or 0 if absent. */
	double nonNegativeNumber(String key) {
		if (!has(key)) {
			return 0;
		}
		JsonElement e = object.get(key);
		if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
			problems.add(where + ": \"" + key + "\" must be a number.");
			return 0;
		}
		double value = e.getAsDouble();
		if (value < 0 || Double.isNaN(value) || Double.isInfinite(value)) {
			problems.add(where + ": \"" + key + "\" must be 0 or more, not " + e.getAsString() + ".");
			return 0;
		}
		return value;
	}

	boolean bool(String key) {
		if (!has(key)) {
			return false;
		}
		JsonElement e = object.get(key);
		if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) {
			problems.add(where + ": \"" + key + "\" must be true or false.");
			return false;
		}
		return e.getAsBoolean();
	}

	/** A list of text values, or an empty list if absent. */
	List<String> stringList(String key) {
		if (!has(key)) {
			return List.of();
		}
		JsonElement e = object.get(key);
		if (!e.isJsonArray()) {
			problems.add(where + ": \"" + key + "\" must be a list of text.");
			return List.of();
		}
		List<String> out = new ArrayList<>();
		JsonArray array = e.getAsJsonArray();
		for (int i = 0; i < array.size(); i++) {
			JsonElement item = array.get(i);
			if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
				problems.add(where + ": \"" + key + "\" item " + (i + 1) + " must be text.");
			} else {
				out.add(item.getAsString());
			}
		}
		return out;
	}

	/** The array at {@code key}, or null (recording a problem) if present but not an array. */
	JsonArray array(String key) {
		if (!has(key)) {
			return null;
		}
		JsonElement e = object.get(key);
		if (!e.isJsonArray()) {
			problems.add(where + ": \"" + key + "\" must be a list.");
			return null;
		}
		return e.getAsJsonArray();
	}
}
