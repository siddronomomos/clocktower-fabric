package dev.clocktower.core;

import java.util.List;
import java.util.Optional;

/** A character with its special features: what its definition and what a screen is told of it have in common. */
public interface Featured {
	String id();

	CharacterType type();

	List<SpecialFeature> specials();

	/** Whether it has a special feature of this kind. */
	default boolean has(SpecialFeature.Kind kind) {
		return specials().stream().anyMatch(special -> special.kind() == kind);
	}

	/**
	 * For a character that can be chosen for a game but is handed to nobody, the type of the one more that is dealt in its
	 * place: a Townsfolk, who gets its reminder token (the Drunk, the Marionette), or for a Demon a Minion (Lil' Monsta).
	 * Empty for one that is dealt itself.
	 */
	default Optional<CharacterType> dealtInItsPlace() {
		if (!has(SpecialFeature.Kind.NOT_IN_THE_BAG)) {
			return Optional.empty();
		}
		return Optional.of(type() == CharacterType.DEMON ? CharacterType.MINION : CharacterType.TOWNSFOLK);
	}
}
