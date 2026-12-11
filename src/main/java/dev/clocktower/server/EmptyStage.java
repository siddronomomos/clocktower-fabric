package dev.clocktower.server;

import java.util.List;

/**
 * A stage with no world: it shows nothing, but keeps the reveals' time, so a revealed token still turns over in the
 * grimoires when its reveal's light would have landed on the seat. The controller's stage until a world is attached.
 * A test can make its own stage from it, to record what it likes: what keeps the time can't be overridden.
 */
class EmptyStage implements Stage {
	private long now;
	private final TokenTurns turns = new TokenTurns();

	@Override
	public final void reveal(List<Reveal> reveals) {
		turns.reveal(now, reveals);
	}

	@Override
	public final List<Integer> tokensTurned() {
		return turns.turnedBy(now);
	}

	@Override
	public final void clear() {
		turns.clear();
	}

	@Override
	public final void tick() {
		now++;
	}
}
