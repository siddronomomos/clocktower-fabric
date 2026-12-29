package dev.clocktower.core;

/** Why a player died. Some characters react differently depending on the cause. */
public enum DeathCause {
	/** Executed after a vote, or by an ability that executes. */
	EXECUTION,
	/** Killed at night (by the Demon or another ability). */
	NIGHT_KILL,
	/** Killed during the day by an ability. */
	DAY_KILL,
	/** Of a Boomdandy's explosion: in the blast, or pointed at after it. Not an execution. */
	EXPLOSION,
	/** A Traveller who was exiled. Not an execution. */
	EXILE,
	/** The Storyteller decided, e.g. to resolve a rule edge case. */
	STORYTELLER
}
