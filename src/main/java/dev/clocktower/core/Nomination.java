package dev.clocktower.core;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * One nomination and its vote. An {@link Kind#EXECUTION} nomination can put the
 * nominee "about to die"; an {@link Kind#EXILE} call can exile a Traveller.
 */
public final class Nomination {
	public enum Kind {
		EXECUTION,
		EXILE
	}

	private final int id;
	private final Kind kind;
	private final int nominatorSeatId;
	private final int nomineeSeatId;
	private final int day;
	private final Set<Integer> raisedHands = new LinkedHashSet<>();
	private final Set<Integer> lockedHands = new LinkedHashSet<>();
	private final Set<Integer> demonsVotes = new LinkedHashSet<>();
	private int voteCount;
	private int threshold;
	private boolean secret;

	Nomination(int id, Kind kind, int nominatorSeatId, int nomineeSeatId, int day) {
		this.id = id;
		this.kind = kind;
		this.nominatorSeatId = nominatorSeatId;
		this.nomineeSeatId = nomineeSeatId;
		this.day = day;
	}

	public int id() {
		return id;
	}

	public Kind kind() {
		return kind;
	}

	public int nominatorSeatId() {
		return nominatorSeatId;
	}

	public int nomineeSeatId() {
		return nomineeSeatId;
	}

	public int day() {
		return day;
	}

	/** Seats with their hand raised, in the order they raised it. */
	public Set<Integer> raisedHands() {
		return Collections.unmodifiableSet(raisedHands);
	}

	/** Seats the clock hand has passed: their vote can no longer change. */
	public Set<Integer> lockedHands() {
		return Collections.unmodifiableSet(lockedHands);
	}

	public boolean isLocked(int seatId) {
		return lockedHands.contains(seatId);
	}

	/** Whether nobody but the Storyteller sees a hand or the count of it (with an Organ Grinder at work). */
	public boolean isSecret() {
		return secret;
	}

	/**
	 * Whoever had their hand raised and was a Demon as the vote closed. (By the night somebody else may be the Demon: Lil'
	 * Monsta has a new babysitter before the Flowergirl learns whether the Demon voted.)
	 */
	public Set<Integer> demonsVotes() {
		return Collections.unmodifiableSet(demonsVotes);
	}

	/** Final number of votes; only meaningful once closed. */
	public int voteCount() {
		return voteCount;
	}

	/** Votes that were needed; only meaningful once closed. */
	public int threshold() {
		return threshold;
	}

	void setSecret(boolean secret) {
		this.secret = secret;
	}

	void raise(int seatId) {
		raisedHands.add(seatId);
	}

	void lower(int seatId) {
		raisedHands.remove(seatId);
	}

	void lock(int seatId) {
		lockedHands.add(seatId);
	}

	void close(int voteCount, int threshold, Predicate<Integer> isADemon) {
		this.voteCount = voteCount;
		this.threshold = threshold;
		raisedHands.stream().filter(isADemon).forEach(demonsVotes::add);
	}
}
