package dev.clocktower.core;

/**
 * The outcome of closing a vote.
 *
 * @param nomination the nomination that was voted on
 * @param votes      how many votes the raised hands came to
 * @param threshold  how many were needed (an execution: half the living players, rounded up; an exile: half of all)
 * @param outcome    what the vote did
 */
public record VoteResult(Nomination nomination, int votes, int threshold, Outcome outcome) {
	public enum Outcome {
		/** Not enough votes, or not more than the current leader; nothing changes. */
		NOT_ENOUGH,
		/** The nominee is now about to die (executed at the end of the day). */
		ABOUT_TO_DIE,
		/** Tied with the current leader: nobody is about to die. */
		TIED,
		/** The Traveller was exiled. */
		EXILED
	}
}
