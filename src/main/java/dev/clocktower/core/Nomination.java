package dev.clocktower.core;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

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
	private boolean closed;
	private int voteCount;
	private int threshold;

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

	public boolean isClosed() {
		return closed;
	}

	/** Final number of votes; only meaningful once closed. */
	public int voteCount() {
		return voteCount;
	}

	/** Votes that were needed; only meaningful once closed. */
	public int threshold() {
		return threshold;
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

	void close(int voteCount, int threshold) {
		this.closed = true;
		this.voteCount = voteCount;
		this.threshold = threshold;
	}
}
