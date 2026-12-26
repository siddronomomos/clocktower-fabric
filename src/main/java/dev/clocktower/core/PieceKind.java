package dev.clocktower.core;

/** What one piece of a night card is: something an ability tells, the Storyteller shows or a player answers. */
public enum PieceKind {
	/** A player, by their seat's id. */
	PLAYER,
	/** A character, by its id. */
	CHARACTER,
	/** A word or a few. */
	WORD,
	/** The Grimoire itself, for a character that looks at it. */
	GRIMOIRE
}
