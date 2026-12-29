package dev.clocktower.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/**
 * The clock hand that counts a vote. After a countdown, the hand starts at the
 * nominee and moves clockwise from player to player, ending back at the nominee.
 * For each player the hand first moves there ({@code moveTicks}), then stops there
 * ({@code pauseTicks}). When it arrives, that player's hand as it is then is locked in.
 *
 * <p>It runs on server ticks (20 per second): call {@link #tick} once per tick and
 * act on the events it returns. The timing can change while it runs ({@link #setTiming});
 * the new timing applies from the hand's next move or stop.
 */
public final class VoteClock {
	public static final int TICKS_PER_SECOND = 20;

	/** Something that happened this tick. */
	public sealed interface Event {
		/** A countdown second begins: {@code secondsLeft} is 3, 2, 1, ... */
		record Countdown(int secondsLeft) implements Event {
		}

		/** The hand starts moving towards the voter at {@code index} in the voting order. */
		record Moving(int index, int seatId) implements Event {
		}

		/** The hand reached a voter and stops there; {@code counted} is true if their hand was up. */
		record Locked(int seatId, boolean counted) implements Event {
		}

		/** The hand has stopped at the nominee and moves no further: count the vote. */
		record Finished() implements Event {
		}
	}

	private enum State {
		COUNTDOWN,
		MOVING,
		STOPPED,
		DONE
	}

	private final List<Integer> order;
	private final int countdownSeconds;
	private int moveTicks;
	private int pauseTicks;
	private State state = State.COUNTDOWN;
	/** Ticks since the current countdown, move or stop began. */
	private int phaseTick;
	/** How long the current move or stop lasts (fixed when it begins). */
	private int phaseLength;
	private int index = -1;
	private final List<Integer> counted = new ArrayList<>();

	/**
	 * @param order            the voting order, ending with the nominee ({@link Game#votingOrder()})
	 * @param moveTicks        how long the hand takes to move from one player to the next (at least 1)
	 * @param pauseTicks       how long it stops at each player (0 for not at all)
	 * @param countdownSeconds seconds of countdown before the hand moves (0 for none)
	 */
	public VoteClock(List<Integer> order, int moveTicks, int pauseTicks, int countdownSeconds) {
		if (order.isEmpty()) {
			throw new IllegalArgumentException("Nobody to count.");
		}
		this.order = new ArrayList<>(order);
		this.countdownSeconds = Math.max(0, countdownSeconds);
		setTiming(moveTicks, pauseTicks);
	}

	/** Changes how fast the hand goes; it applies from the hand's next move or stop. */
	public void setTiming(int newMoveTicks, int newPauseTicks) {
		this.moveTicks = Math.max(1, newMoveTicks);
		this.pauseTicks = Math.max(0, newPauseTicks);
	}

	/**
	 * Someone has left the game in the middle of the vote: the hand goes on past where they were. (Never the nominee, with
	 * whom the count ends.)
	 */
	public void remove(int seatId) {
		int at = order.indexOf(seatId);
		if (at < 0 || state == State.DONE) {
			return;
		}
		order.remove(at);
		counted.remove(Integer.valueOf(seatId));
		if (at == index) {
			// The hand was on its way to them, or at them: on to the next.
			state = State.STOPPED;
			phaseTick = 0;
			phaseLength = 0;
		}
		if (at <= index) {
			index--;
		}
	}

	/**
	 * Advances one tick.
	 *
	 * @param handRaised whether a seat's hand is up right now
	 */
	public List<Event> tick(IntPredicate handRaised) {
		if (state == State.DONE) {
			return List.of();
		}
		List<Event> events = new ArrayList<>();
		switch (state) {
			case COUNTDOWN -> {
				int countdownTicks = countdownSeconds * TICKS_PER_SECOND;
				if (phaseTick < countdownTicks) {
					if (phaseTick % TICKS_PER_SECOND == 0) {
						events.add(new Event.Countdown(countdownSeconds - phaseTick / TICKS_PER_SECOND));
					}
				} else {
					startMoving(0, events);
				}
			}
			case MOVING -> {
				if (phaseTick >= phaseLength) {
					int seat = order.get(index);
					boolean up = handRaised.test(seat);
					if (up) {
						counted.add(seat);
					}
					events.add(new Event.Locked(seat, up));
					state = State.STOPPED;
					phaseTick = 0;
					phaseLength = pauseTicks;
					if (phaseLength == 0) {
						next(events);
					}
				}
			}
			case STOPPED -> {
				if (phaseTick >= phaseLength) {
					next(events);
				}
			}
			default -> {
			}
		}
		phaseTick++;
		return events;
	}

	/** After stopping at a player: on to the next, or finished after the nominee. */
	private void next(List<Event> events) {
		if (index + 1 < order.size()) {
			startMoving(index + 1, events);
		} else {
			state = State.DONE;
			index = order.size();
			events.add(new Event.Finished());
		}
	}

	private void startMoving(int to, List<Event> events) {
		state = State.MOVING;
		index = to;
		phaseTick = 0;
		phaseLength = moveTicks;
		events.add(new Event.Moving(index, order.get(index)));
	}

	public List<Integer> order() {
		return List.copyOf(order);
	}

	/** How long the hand takes to move to a player (the current move, or the next one if it is stopped). */
	public int moveTicks() {
		return state == State.MOVING ? phaseLength : moveTicks;
	}

	/** How long the hand stops at each player. */
	public int pauseTicks() {
		return pauseTicks;
	}

	/** Seconds of countdown left, or 0 once the hand is moving. */
	public int countdownLeft() {
		if (state != State.COUNTDOWN) {
			return 0;
		}
		int countdownTicks = countdownSeconds * TICKS_PER_SECOND;
		return Math.max(0, (countdownTicks - phaseTick + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND);
	}

	/** The voter the hand is moving towards or stopped at, as an index into {@link #order()}; -1 during the countdown. */
	public int index() {
		return index;
	}

	/** The seat the hand left from: the previous voter, or the nominee at the start. */
	public int fromSeat() {
		return index <= 0 ? order.getLast() : order.get(Math.min(index, order.size()) - 1);
	}

	/** The seat the hand is moving towards or stopped at (the nominee once finished). */
	public int toSeat() {
		return index < 0 || index >= order.size() ? order.getLast() : order.get(index);
	}

	/** Voters whose raised hand has been counted so far. */
	public List<Integer> counted() {
		return List.copyOf(counted);
	}

	public boolean isFinished() {
		return state == State.DONE;
	}
}
