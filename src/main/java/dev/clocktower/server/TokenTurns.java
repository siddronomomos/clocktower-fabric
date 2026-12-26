package dev.clocktower.server;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * When each reveal begins, and its token turns over: when its light lands on the seat. Reveals that wait for their turn
 * keep the order they were asked for, one after another ({@link Ending#REVEAL_EVERY} apart). A stage keeps these by its
 * own ticks, whether or not it has a circle to show the reveals on: the grimoires turn each token when its light lands,
 * or would land ({@link Stage#tokensTurned}).
 */
final class TokenTurns {
	/** The seats whose token turns over, by the tick it does. */
	private final TreeMap<Long, List<Integer>> due = new TreeMap<>();
	/** When the last reveal asked for has had its moment ({@link Ending#REVEAL_EVERY}): whoever has to wait begins no sooner. */
	private long nextTurn;

	/**
	 * A run of reveals is asked for at tick {@code now}, and can begin at {@code ready}: at once, if that is now and
	 * nobody else still waits for their turn. A run that has to wait comes after whoever was asked for before it.
	 *
	 * @return when the first of them begins
	 */
	long reveal(long now, long ready, List<Stage.Reveal> reveals) {
		boolean othersWait = nextTurn - Ending.REVEAL_EVERY > now;
		long from = ready > now || othersWait ? Math.max(ready, nextTurn) : now;
		for (int i = 0; i < reveals.size(); i++) {
			due.computeIfAbsent(from + Ending.startsAt(i) + Ending.REVEAL_LAND, tick -> new ArrayList<>()).add(reveals.get(i).seat().seatId());
		}
		nextTurn = from + Ending.startsAt(reveals.size());
		return from;
	}

	/** The seats whose token has turned by tick {@code now}, and that nobody has asked for yet, in the order they turned. */
	List<Integer> turnedBy(long now) {
		List<Integer> turned = new ArrayList<>();
		while (!due.isEmpty() && due.firstKey() <= now) {
			turned.addAll(due.pollFirstEntry().getValue());
		}
		return turned;
	}

	/** The game is closed: its tokens won't turn. */
	void clear() {
		due.clear();
		nextTurn = 0;
	}
}
