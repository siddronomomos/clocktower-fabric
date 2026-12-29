package dev.clocktower.core;

/**
 * What a reminder token means to the engine. Most tokens are plain notes for the
 * Storyteller ({@link #NONE}); a few change how abilities resolve.
 */
public enum TokenEffect {
	/** A note only, e.g. "Chosen" or "Used". */
	NONE,
	/** The player's ability doesn't work, and their information may be false. */
	POISONED,
	/** As poisoned, but caused by drunkenness. Kept separate so abilities that care can tell them apart. */
	DRUNK,
	/** As drunk: the player is really the Marionette, and the ability they think they have isn't theirs. */
	MARIONETTE,
	/** The player has no ability while it lies there (the Preacher's "No Ability"; anyone else's says that theirs is used up). */
	NO_ABILITY,
	/** The player keeps their ability though they are dead (the Vigormortis's "Has Ability"). */
	KEEPS_ABILITY,
	/** Protected from death (how depends on the character that placed it). */
	PROTECTED,
	/** Everyone else, but for Travellers, is drunk while this token is in the grimoire (the Minstrel's "Everyone Is Drunk"). */
	OTHERS_DRUNK;

	public boolean breaksAbility() {
		return this == POISONED || this == DRUNK || this == MARIONETTE || this == NO_ABILITY;
	}
}
