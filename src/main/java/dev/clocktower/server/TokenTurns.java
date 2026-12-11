package dev.clocktower.server;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * When each revealed token turns over: when its reveal's light lands on the seat, the reveals of a run one after
 * another ({@link Ending#REVEAL_EVERY} apart). A stage keeps these by its own ticks, whether or not it has a circle to
 * show the reveals on, so the grimoires turn the tokens at the same moments either way ({@link Stage#tokensTurned}).
 */
final class TokenTurns {
	/** The seats whose token turns over, by the tick it does. */
	private final TreeMap<Long, List<Integer>> due = new TreeMap<>();

	/** A run of reveals begins at tick {@code now}: each token turns when its light lands. */
	void reveal(long now, List<Stage.Reveal> reveals) {
		for (int i = 0; i < reveals.size(); i++) {
			due.computeIfAbsent(now + Ending.startsAt(i) + Ending.REVEAL_LAND, tick -> new ArrayList<>()).add(reveals.get(i).seat().seatId());
		}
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
	}
}
