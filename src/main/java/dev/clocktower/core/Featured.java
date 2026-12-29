package dev.clocktower.core;

import java.util.List;

/** A character with its special features. */
public interface Featured {
	String id();

	CharacterType type();

	List<SpecialFeature> specials();

	/** Whether it has a special feature of this kind. */
	default boolean has(SpecialFeature.Kind kind) {
		return specials().stream().anyMatch(special -> special.kind() == kind);
	}
}
