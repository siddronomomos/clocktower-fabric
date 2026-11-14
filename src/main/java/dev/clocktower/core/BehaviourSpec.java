package dev.clocktower.core;

import java.util.Map;
import java.util.TreeMap;

/**
 * Which built-in ability behaviour a character uses, and its settings, as read
 * from a role pack: {@code "behaviour": {"kind": "oneOfTwo", "type": "minion"}}.
 * Kind and parameter names are normalised like character ids. The available
 * kinds live in {@code dev.clocktower.core.ability.Abilities}.
 *
 * @param kind   normalised kind name, e.g. {@code "oneoftwo"}
 * @param params normalised parameter name to value (as text)
 */
public record BehaviourSpec(String kind, Map<String, String> params) {
	public BehaviourSpec {
		kind = CharacterIds.normalize(kind);
		Map<String, String> normalized = new TreeMap<>();
		if (params != null) {
			params.forEach((k, v) -> normalized.put(CharacterIds.normalize(k), v));
		}
		params = Map.copyOf(normalized);
	}

	public static BehaviourSpec of(String kind, String... keyValues) {
		if (keyValues.length % 2 != 0) {
			throw new IllegalArgumentException("Parameters must be key/value pairs");
		}
		Map<String, String> params = new TreeMap<>();
		for (int i = 0; i < keyValues.length; i += 2) {
			params.put(keyValues[i], keyValues[i + 1]);
		}
		return new BehaviourSpec(kind, params);
	}
}
