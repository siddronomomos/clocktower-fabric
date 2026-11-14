package dev.clocktower.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/**
 * The clock hand that counts a vote. After a countdown, the hand starts at the
 * nominee and moves clockwise from player to player, ending back at the nominee.
 * When it reaches a player, their hand as it is then is locked in.
 *
 * <p>It runs on server ticks (20 per second): call {@link #tick} once per tick and
 * act on the events it returns.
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

		/** The hand reached a voter; {@code counted} is true if their hand was up. */
		record Locked(int seatId, boolean counted) implements Event {
		}

		/** The hand is back at the nominee: count the vote. */
		record Finished() implements Event {
		}
	}

	private final List<Integer> order;
	private final int ticksPerVoter;
	private final int countdownSeconds;
	private int ticks;
	private int index = -1;
	private boolean finished;
	private final List<Integer> counted = new ArrayList<>();

	/**
	 * @param order            the voting order, ending with the nominee ({@link Game#votingOrder()})
	 * @param ticksPerVoter    how long the hand takes from one player to the next
	 * @param countdownSeconds seconds of countdown before the hand moves (0 for none)
	 */
	public VoteClock(List<Integer> order, int ticksPerVoter, int countdownSeconds) {
		if (order.isEmpty()) {
			throw new IllegalArgumentException("Nobody to count.");
		}
		this.order = List.copyOf(order);
		this.ticksPerVoter = Math.max(1, ticksPerVoter);
		this.countdownSeconds = Math.max(0, countdownSeconds);
	}

	/**
	 * Advances one tick.
	 *
	 * @param handRaised whether a seat's hand is up right now
	 */
	public List<Event> tick(IntPredicate handRaised) {
		if (finished) {
			return List.of();
		}
		List<Event> events = new ArrayList<>();
		int countdownTicks = countdownSeconds * TICKS_PER_SECOND;
		if (ticks < countdownTicks) {
			if (ticks % TICKS_PER_SECOND == 0) {
				events.add(new Event.Countdown(countdownSeconds - ticks / TICKS_PER_SECOND));
			}
		} else {
			int sinceStart = ticks - countdownTicks;
			if (sinceStart % ticksPerVoter == 0) {
				if (index >= 0) {
					int seat = order.get(index);
					boolean up = handRaised.test(seat);
					if (up) {
						counted.add(seat);
					}
					events.add(new Event.Locked(seat, up));
				}
				index++;
				if (index < order.size()) {
					events.add(new Event.Moving(index, order.get(index)));
				} else {
					finished = true;
					events.add(new Event.Finished());
				}
			}
		}
		ticks++;
		return events;
	}

	public List<Integer> order() {
		return order;
	}

	public int ticksPerVoter() {
		return ticksPerVoter;
	}

	/** Seconds of countdown left, or 0 once the hand is moving. */
	public int countdownLeft() {
		int countdownTicks = countdownSeconds * TICKS_PER_SECOND;
		return ticks >= countdownTicks ? 0 : (countdownTicks - ticks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND;
	}

	/** The voter the hand is moving towards, as an index into {@link #order()}; -1 during the countdown. */
	public int index() {
		return finished ? order.size() : index;
	}

	/** The seat the hand left from: the previous voter, or the nominee at the start. */
	public int fromSeat() {
		return index <= 0 ? order.getLast() : order.get(Math.min(index, order.size()) - 1);
	}

	/** The seat the hand is moving towards (the nominee once finished). */
	public int toSeat() {
		return index < 0 || index >= order.size() ? order.getLast() : order.get(index);
	}

	/** Voters whose raised hand has been counted so far. */
	public List<Integer> counted() {
		return List.copyOf(counted);
	}

	public boolean isFinished() {
		return finished;
	}
}
